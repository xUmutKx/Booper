package mobile

import (
	"context"
	"crypto/rand"
	"encoding/binary"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/gotd/td/telegram"
	"github.com/gotd/td/telegram/auth"
	"github.com/gotd/td/telegram/downloader"
	"github.com/gotd/td/telegram/uploader"
	"github.com/gotd/td/tg"
	"github.com/gotd/td/tgerr"
)

type tgAccount struct {
	id       string
	mu       sync.Mutex
	appID    int
	appHash  string
	client   *telegram.Client
	api      *tg.Client
	ctx      context.Context
	cancel   context.CancelFunc
	ready    chan struct{}
	phone    string
	codeHash string
	users    map[int64]*tg.User
	chats    map[int64]*tg.Chat
	channels map[int64]*tg.Channel
	locs     map[string]tg.InputFileLocationClass
	lastIn   map[string]int
	selfID   int64
	lastErr  error
	resting  bool // paused: the next start makes a new client
	polls    map[int64]*tgPoll
	liveMsg  map[string]int // chat -> the live location being shared there
}

func tgEnsure(acc string) *tgAccount {
	mu.Lock()
	defer mu.Unlock()
	if a, ok := tgs[acc]; ok {
		return a
	}
	a := &tgAccount{id: acc, users: map[int64]*tg.User{}, chats: map[int64]*tg.Chat{}, channels: map[int64]*tg.Channel{}, lastIn: map[string]int{}}
	tgs[acc] = a
	return a
}

func (a *tgAccount) cfgPath() string     { return filepath.Join(dataDir, "tg_"+safe(a.id)+".cfg") }
func (a *tgAccount) sessionPath() string { return filepath.Join(dataDir, "tg_"+safe(a.id)+".session") }

// TGConfigure stores the api_id/api_hash (from my.telegram.org) for an account.
func ConfigureTelegram(acc string, appID int, appHash string) error {
	if appID <= 0 || strings.TrimSpace(appHash) == "" {
		return fmt.Errorf("Telegram API ID/hash missing")
	}
	a := tgEnsure(acc)
	a.mu.Lock()
	changed := a.appID != appID || a.appHash != strings.TrimSpace(appHash)
	if changed && a.client != nil {
		// restart the MTProto client with the new credentials
		a.cancel()
		a.client, a.api, a.ready = nil, nil, nil
	}
	a.mu.Unlock()
	return writeSealed(a.cfgPath(), []byte(strconv.Itoa(appID)+"\n"+strings.TrimSpace(appHash)))
}

func (a *tgAccount) loadCfg() error {
	b, err := readSealed(a.cfgPath())
	if err != nil {
		return fmt.Errorf("Telegram API ID/hash not set")
	}
	parts := strings.SplitN(string(b), "\n", 2)
	if len(parts) != 2 {
		return fmt.Errorf("bad config")
	}
	a.appID, _ = strconv.Atoi(parts[0])
	a.appHash = parts[1]
	return nil
}

// isShut tells whether the channel is closed; nothing is ever sent through it.
func isShut(c chan struct{}) bool {
	select {
	case <-c:
		return true
	default:
		return false
	}
}

// start runs the MTProto client in the background (idempotent).
func (a *tgAccount) start() error {
	a.mu.Lock()
	if a.client != nil && !a.resting {
		a.mu.Unlock()
		return nil
	}
	if err := a.loadCfg(); err != nil {
		a.mu.Unlock()
		state(a.id, false, "Login required", "")
		return nil
	}
	d := tg.NewUpdateDispatcher()
	d.OnNewMessage(func(ctx context.Context, e tg.Entities, u *tg.UpdateNewMessage) error {
		a.absorb(e)
		if m, ok := u.Message.(*tg.Message); ok {
			a.incoming(m)
		}
		return nil
	})
	d.OnNewChannelMessage(func(ctx context.Context, e tg.Entities, u *tg.UpdateNewChannelMessage) error {
		a.absorb(e)
		if m, ok := u.Message.(*tg.Message); ok {
			a.incoming(m)
		}
		return nil
	})
	// edited texts, and live locations: those move by editing their message
	d.OnEditMessage(func(ctx context.Context, e tg.Entities, u *tg.UpdateEditMessage) error {
		a.absorb(e)
		if m, ok := u.Message.(*tg.Message); ok {
			a.edited(m)
		}
		return nil
	})
	d.OnEditChannelMessage(func(ctx context.Context, e tg.Entities, u *tg.UpdateEditChannelMessage) error {
		a.absorb(e)
		if m, ok := u.Message.(*tg.Message); ok {
			a.edited(m)
		}
		return nil
	})
	// outside channels only the message numbers are given, they are unique per account
	d.OnDeleteMessages(func(ctx context.Context, e tg.Entities, u *tg.UpdateDeleteMessages) error {
		a.revoked("", u.Messages)
		return nil
	})
	d.OnDeleteChannelMessages(func(ctx context.Context, e tg.Entities, u *tg.UpdateDeleteChannelMessages) error {
		a.revoked("h"+strconv.FormatInt(u.ChannelID, 10), u.Messages)
		return nil
	})
	// read on another device
	d.OnReadHistoryInbox(func(ctx context.Context, e tg.Entities, u *tg.UpdateReadHistoryInbox) error {
		emit("read", a.id, map[string]any{"chat": peerKey(u.Peer), "left": u.StillUnreadCount})
		return nil
	})
	d.OnReadChannelInbox(func(ctx context.Context, e tg.Entities, u *tg.UpdateReadChannelInbox) error {
		emit("read", a.id, map[string]any{"chat": peerKey(&tg.PeerChannel{ChannelID: u.ChannelID}), "left": u.StillUnreadCount})
		return nil
	})
	// the other side read your messages: everything up to the given number
	d.OnReadHistoryOutbox(func(ctx context.Context, e tg.Entities, u *tg.UpdateReadHistoryOutbox) error {
		emit("receipt", a.id, map[string]any{"chat": peerKey(u.Peer), "upto": u.MaxID, "self": false, "level": "read"})
		return nil
	})
	d.OnReadChannelOutbox(func(ctx context.Context, e tg.Entities, u *tg.UpdateReadChannelOutbox) error {
		emit("receipt", a.id, map[string]any{"chat": peerKey(&tg.PeerChannel{ChannelID: u.ChannelID}), "upto": u.MaxID, "self": false, "level": "read"})
		return nil
	})
	d.OnUserStatus(func(ctx context.Context, e tg.Entities, u *tg.UpdateUserStatus) error {
		a.presence(u.UserID, u.Status)
		return nil
	})
	// a person, group or channel changed: perhaps its picture
	d.OnUser(func(ctx context.Context, e tg.Entities, u *tg.UpdateUser) error {
		a.absorb(e)
		go a.avatars([]string{"u" + strconv.FormatInt(u.UserID, 10)})
		return nil
	})
	d.OnChannel(func(ctx context.Context, e tg.Entities, u *tg.UpdateChannel) error {
		a.absorb(e)
		a.posting("h" + strconv.FormatInt(u.ChannelID, 10))
		go a.avatars([]string{"h" + strconv.FormatInt(u.ChannelID, 10)})
		return nil
	})
	d.OnChatDefaultBannedRights(func(ctx context.Context, e tg.Entities, u *tg.UpdateChatDefaultBannedRights) error {
		a.absorb(e)
		a.posting(peerKey(u.Peer))
		return nil
	})
	d.OnMessagePoll(func(ctx context.Context, e tg.Entities, u *tg.UpdateMessagePoll) error {
		a.pollUpdate(u)
		return nil
	})
	a.client = telegram.NewClient(a.appID, a.appHash, telegram.Options{
		SessionStorage: sealedSession(a.sessionPath()),
		Resolver:       countedTelegram(),
		UpdateHandler:  d,
		Device:         telegram.DeviceConfig{DeviceModel: "Booper", SystemVersion: "Android", AppVersion: "0.2", SystemLangCode: "en", LangCode: "en"},
	})
	a.api = a.client.API()
	a.ctx, a.cancel = context.WithCancel(context.Background())
	// who waits for the connection goes on waiting for the new one
	if a.ready == nil || isShut(a.ready) {
		a.ready = make(chan struct{})
	}
	ready := a.ready
	a.resting = false
	client, runCtx := a.client, a.ctx
	a.mu.Unlock()
	go func() {
		err := client.Run(runCtx, func(ctx context.Context) error {
			a.mu.Lock()
			if a.client == client && !isShut(ready) {
				close(ready)
			}
			a.mu.Unlock()
			st, err := client.Auth().Status(ctx)
			if err != nil {
				return err
			}
			if st.Authorized {
				a.onAuthorized(ctx)
			} else {
				state(a.id, false, "Login required", "")
			}
			<-ctx.Done()
			return ctx.Err()
		})
		if runCtx.Err() != nil {
			return
		}
		if err == nil {
			err = fmt.Errorf("connection closed")
		}
		a.mu.Lock()
		if a.client != client {
			a.mu.Unlock()
			return
		}
		a.lastErr = err
		if isShut(a.ready) {
			a.ready = make(chan struct{})
		}
		a.mu.Unlock()
		fail(a.id, "telegram", err)
		time.Sleep(5 * time.Second)
		// a client that has run once is closed for good: the next connection needs a new one
		a.mu.Lock()
		if runCtx.Err() != nil || a.client != client {
			a.mu.Unlock()
			return
		}
		a.cancel()
		a.resting = true
		a.mu.Unlock()
		_ = a.start()
	}()
	return nil
}

func (a *tgAccount) waitReady() error {
	if err := a.start(); err != nil {
		return err
	}
	a.mu.Lock()
	r := a.ready
	a.mu.Unlock()
	if r == nil {
		return fmt.Errorf("Telegram API ID/hash not set")
	}
	select {
	case <-r:
		return nil
	case <-time.After(45 * time.Second):
		if a.lastErr != nil {
			return fmt.Errorf("Telegram: %v", a.lastErr)
		}
		return fmt.Errorf("Telegram connection timeout (check internet / API ID)")
	}
}

// TGSendCode starts phone login; the code arrives in the Telegram app (or SMS).
func TelegramSendCode(acc, phone string) error {
	a := tgEnsure(acc)
	if err := a.waitReady(); err != nil {
		return err
	}
	sent, err := a.client.Auth().SendCode(a.ctx, phone, auth.SendCodeOptions{})
	if err != nil {
		return err
	}
	switch s := sent.(type) {
	case *tg.AuthSentCode:
		a.phone, a.codeHash = phone, s.PhoneCodeHash
		return nil
	case *tg.AuthSentCodeSuccess:
		a.onAuthorized(a.ctx)
		return nil
	}
	if _, paid := sent.(*tg.AuthSentCodePaymentRequired); paid {
		return errors.New("Telegram sends this number its first code only through its own app. Make the account there, then sign in here.")
	}
	return fmt.Errorf("unexpected response %T", sent)
}

// tgOwnApp says in words what Telegram answers when it wants its own app.
func tgOwnApp(err error) error {
	if tgerr.Is(err, "UPDATE_APP_TO_LOGIN", "API_ID_PUBLISHED_FLOOD", "PHONE_NUMBER_APP_SIGNUP_FORBIDDEN") {
		return errors.New("Telegram makes new accounts only in its own app. Make the account there, then sign in here.")
	}
	return err
}

// TelegramSignUp makes an account for the number whose code was just confirmed.
func TelegramSignUp(acc, first, last string) error {
	a := tgEnsure(acc)
	if err := a.waitReady(); err != nil {
		return err
	}
	if _, err := a.client.Auth().SignUp(a.ctx, auth.SignUp{PhoneNumber: a.phone, PhoneCodeHash: a.codeHash, FirstName: first, LastName: last}); err != nil {
		return tgOwnApp(err)
	}
	go a.onAuthorized(a.ctx)
	return nil
}

// TelegramForgot sends a code to the recovery address of a lost second password and returns what of the address may be shown.
func TelegramForgot(acc string) (string, error) {
	a := tgEnsure(acc)
	if err := a.waitReady(); err != nil {
		return "", err
	}
	r, err := a.client.API().AuthRequestPasswordRecovery(a.ctx)
	if tgerr.Is(err, "PASSWORD_RECOVERY_NA") {
		return "", errors.New("This account has no recovery e-mail address. Telegram's own app can reset the password after a waiting time of seven days.")
	}
	if err != nil {
		return "", err
	}
	return r.EmailPattern, nil
}

// TelegramRecover signs in with that code; the second password is gone then.
func TelegramRecover(acc, code string) error {
	a := tgEnsure(acc)
	if err := a.waitReady(); err != nil {
		return err
	}
	if _, err := a.client.API().AuthRecoverPassword(a.ctx, &tg.AuthRecoverPasswordRequest{Code: strings.TrimSpace(code)}); err != nil {
		return err
	}
	go a.onAuthorized(a.ctx)
	return nil
}

// TGSignIn finishes login with the code. Returns "password" when 2FA is needed, "ok" when done.
func TelegramSignIn(acc, code string) (string, error) {
	a := tgEnsure(acc)
	if err := a.waitReady(); err != nil {
		return "", err
	}
	_, err := a.client.Auth().SignIn(a.ctx, a.phone, strings.TrimSpace(code), a.codeHash)
	if errors.Is(err, auth.ErrPasswordAuthNeeded) {
		return "password", nil
	}
	// a number nobody uses yet: with a name an account is made for it
	var none *auth.SignUpRequired
	if errors.As(err, &none) {
		return "name", nil
	}
	if err != nil {
		return "", err
	}
	go a.onAuthorized(a.ctx)
	return "ok", nil
}

// TGPassword completes 2FA.
func TelegramPassword(acc, password string) error {
	a := tgEnsure(acc)
	if err := a.waitReady(); err != nil {
		return err
	}
	if _, err := a.client.Auth().Password(a.ctx, password); err != nil {
		return err
	}
	go a.onAuthorized(a.ctx)
	return nil
}

func (a *tgAccount) onAuthorized(ctx context.Context) {
	self, err := a.client.Self(ctx)
	name := ""
	if err == nil {
		a.selfID = self.ID
		name = strings.TrimSpace(self.FirstName + " " + self.LastName)
	}
	state(a.id, true, "Connected", name)
	a.loadDialogs(ctx)
}

func (a *tgAccount) absorb(e tg.Entities) {
	a.mu.Lock()
	defer a.mu.Unlock()
	for id, u := range e.Users {
		a.users[id] = u
	}
	for id, c := range e.Chats {
		a.chats[id] = c
	}
	for id, c := range e.Channels {
		a.channels[id] = c
	}
}

func (a *tgAccount) absorbLists(users []tg.UserClass, chats []tg.ChatClass) {
	a.mu.Lock()
	defer a.mu.Unlock()
	for _, u := range users {
		if x, ok := u.(*tg.User); ok {
			a.users[x.ID] = x
		}
	}
	for _, c := range chats {
		switch x := c.(type) {
		case *tg.Chat:
			a.chats[x.ID] = x
		case *tg.Channel:
			a.channels[x.ID] = x
		}
	}
}

func peerKey(p tg.PeerClass) string {
	switch x := p.(type) {
	case *tg.PeerUser:
		return "u" + strconv.FormatInt(x.UserID, 10)
	case *tg.PeerChat:
		return "c" + strconv.FormatInt(x.ChatID, 10)
	case *tg.PeerChannel:
		return "h" + strconv.FormatInt(x.ChannelID, 10)
	}
	return ""
}

func (a *tgAccount) inputPeer(key string) (tg.InputPeerClass, error) {
	if len(key) < 2 {
		return nil, fmt.Errorf("bad peer")
	}
	id, err := strconv.ParseInt(key[1:], 10, 64)
	if err != nil {
		return nil, err
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	switch key[0] {
	case 'u':
		if u, ok := a.users[id]; ok {
			return &tg.InputPeerUser{UserID: id, AccessHash: u.AccessHash}, nil
		}
	case 'c':
		// a basic group that was upgraded to a supergroup is dead (PEER_ID_INVALID): talk to its channel instead
		if c, ok := a.chats[id]; ok {
			if mig, ok := c.GetMigratedTo(); ok {
				if ic, ok := mig.(*tg.InputChannel); ok {
					return &tg.InputPeerChannel{ChannelID: ic.ChannelID, AccessHash: ic.AccessHash}, nil
				}
			}
		}
		return &tg.InputPeerChat{ChatID: id}, nil
	case 'h':
		if c, ok := a.channels[id]; ok {
			return &tg.InputPeerChannel{ChannelID: id, AccessHash: c.AccessHash}, nil
		}
	}
	return nil, fmt.Errorf("unknown peer %s (reload dialogs)", key)
}

func (a *tgAccount) peerTitle(key string) (string, bool) {
	id, _ := strconv.ParseInt(key[1:], 10, 64)
	a.mu.Lock()
	defer a.mu.Unlock()
	switch key[0] {
	case 'u':
		if u, ok := a.users[id]; ok {
			n := strings.TrimSpace(u.FirstName + " " + u.LastName)
			if n == "" {
				n = u.Username
			}
			return n, false
		}
	case 'c':
		if c, ok := a.chats[id]; ok {
			return c.Title, true
		}
	case 'h':
		if c, ok := a.channels[id]; ok {
			return c.Title, true
		}
	}
	return key, false
}

func (a *tgAccount) userName(id int64) string {
	a.mu.Lock()
	defer a.mu.Unlock()
	if u, ok := a.users[id]; ok {
		return strings.TrimSpace(u.FirstName + " " + u.LastName)
	}
	return ""
}

func (a *tgAccount) loadDialogs(ctx context.Context) {
	res, err := a.api.MessagesGetDialogs(ctx, &tg.MessagesGetDialogsRequest{OffsetPeer: &tg.InputPeerEmpty{}, Limit: 100})
	if err != nil {
		fail(a.id, "dialogs", err)
		return
	}
	var dialogs []tg.DialogClass
	var msgs []tg.MessageClass
	switch r := res.(type) {
	case *tg.MessagesDialogs:
		a.absorbLists(r.Users, r.Chats)
		dialogs, msgs = r.Dialogs, r.Messages
	case *tg.MessagesDialogsSlice:
		a.absorbLists(r.Users, r.Chats)
		dialogs, msgs = r.Dialogs, r.Messages
	default:
		return
	}
	top := map[string]*tg.Message{}
	for _, m := range msgs {
		if x, ok := m.(*tg.Message); ok {
			top[peerKey(x.PeerID)+"/"+strconv.Itoa(x.ID)] = x
		}
	}
	var chats []jChat
	for _, dc := range dialogs {
		d, ok := dc.(*tg.Dialog)
		if !ok {
			continue
		}
		k := peerKey(d.Peer)
		if k != "" && k[0] == 'c' {
			cid, _ := strconv.ParseInt(k[1:], 10, 64)
			a.mu.Lock()
			old := a.chats[cid]
			a.mu.Unlock()
			if old != nil {
				if _, mig := old.GetMigratedTo(); mig || old.Deactivated {
					continue // replaced by the supergroup's own dialog
				}
			}
		}
		title, group := a.peerTitle(k)
		c := jChat{ID: k, Title: title, Unread: d.UnreadCount, Group: group}
		if ns, ok := d.NotifySettings.GetMuteUntil(); ok && int64(ns) > time.Now().Unix() {
			c.Muted = true
		}
		if m := top[k+"/"+strconv.Itoa(d.TopMessage)]; m != nil {
			jm := a.toMsg(m, false)
			c.Preview = preview(jm)
			if group && !m.Out {
				if n := a.fromName(m); n != "" {
					c.Preview = n + ": " + c.Preview
				}
			}
			t := time.Unix(int64(m.Date), 0)
			c.Time, c.TS = clock(t), t.UnixMilli()
		}
		chats = append(chats, c)
	}
	emit("chats", a.id, map[string]any{"chats": chats})
	keys := make([]string, 0, len(chats))
	for _, c := range chats {
		keys = append(keys, c.ID)
		a.posting(c.ID)
	}
	go a.avatars(keys)
}

// avatars downloads small profile / group photos and hands them to the UI as local media.
func (a *tgAccount) avatars(keys []string) {
	for _, k := range keys {
		if len(k) < 2 {
			continue
		}
		id, err := strconv.ParseInt(k[1:], 10, 64)
		if err != nil {
			continue
		}
		var pid int64
		gone := false // it had a picture and has none now
		a.mu.Lock()
		switch k[0] {
		case 'u':
			if u, ok := a.users[id]; ok {
				if p, ok := u.Photo.(*tg.UserProfilePhoto); ok {
					pid = p.PhotoID
				} else {
					gone = !u.Min
				}
			}
		case 'c':
			if c, ok := a.chats[id]; ok {
				if p, ok := c.Photo.(*tg.ChatPhoto); ok {
					pid = p.PhotoID
				}
			}
		case 'h':
			if c, ok := a.channels[id]; ok {
				if p, ok := c.Photo.(*tg.ChatPhoto); ok {
					pid = p.PhotoID
				}
			}
		}
		a.mu.Unlock()
		if pid == 0 {
			if gone {
				emit("avatar", a.id, map[string]any{"chat": k, "url": ""})
			}
			continue
		}
		peer, err := a.inputPeer(k)
		if err != nil {
			continue
		}
		fname := "tg_av_" + safe(a.id) + "_" + k + "_" + strconv.FormatInt(pid, 10) + ".jpg"
		p := mediaPath(fname)
		if _, err := os.Stat(p); err != nil {
			if _, err := downloader.NewDownloader().Download(a.api, &tg.InputPeerPhotoFileLocation{Peer: peer, PhotoID: pid}).ToPath(a.ctx, p+".part"); err != nil {
				continue
			}
			_ = os.Rename(p+".part", p)
		}
		emit("avatar", a.id, map[string]any{"chat": k, "url": "bm:" + fname})
		if n, _ := a.peerTitle(k); k[0] == 'u' && n != "" { // the same face next to what they write in groups
			emit("senderAvatar", a.id, map[string]any{"name": n, "url": "bm:" + fname})
		}
		time.Sleep(150 * time.Millisecond)
	}
}

func (a *tgAccount) fromName(m *tg.Message) string {
	if p, ok := m.FromID.(*tg.PeerUser); ok {
		return a.userName(p.UserID)
	}
	return ""
}

func (a *tgAccount) toMsg(m *tg.Message, download bool) jMsg {
	t := time.Unix(int64(m.Date), 0)
	k := peerKey(m.PeerID)
	jm := jMsg{ID: strconv.Itoa(m.ID), Out: m.Out, Text: m.Message, Time: hm(t), Date: dmy(t), TS: t.UnixMilli()}
	if _, group := a.peerTitle(k); group && !m.Out {
		jm.Sender = a.fromName(m)
	}
	if r, ok := m.ReplyTo.(*tg.MessageReplyHeader); ok {
		if id, ok := r.GetReplyToMsgID(); ok {
			jm.QID = strconv.Itoa(id)
			jm.Quote, _ = r.GetQuoteText()
		}
	}
	jm.Me = m.Mentioned && !m.Out
	key := "tg_" + safe(a.id) + "_" + k + "_" + jm.ID
	group := !strings.HasPrefix(k, "u")
	switch md := m.Media.(type) {
	case *tg.MessageMediaPhoto:
		if md.TTLSeconds > 0 {
			jm.VO = true
			if _, ok := md.Photo.(*tg.Photo); !ok {
				jm.Text, jm.Media = keptOnce(key)
			}
		}
		if p, ok := md.Photo.(*tg.Photo); ok {
			jm.Media = []jMedia{{Type: "image", Src: "bm:" + key + ".jpg"}}
			if download {
				a.fetch(key+".jpg", &tg.InputPhotoFileLocation{ID: p.ID, AccessHash: p.AccessHash, FileReference: p.FileReference, ThumbSize: bestSize(p)}, group)
			}
		}
	case *tg.MessageMediaDocument:
		if md.TTLSeconds > 0 {
			jm.VO = true
			if _, ok := md.Document.(*tg.Document); !ok {
				jm.Text, jm.Media = keptOnce(key)
			}
		}
		if doc, ok := md.Document.(*tg.Document); ok {
			loc := &tg.InputDocumentFileLocation{ID: doc.ID, AccessHash: doc.AccessHash, FileReference: doc.FileReference}
			kind, dur, name := "document", 0, ""
			for _, at := range doc.Attributes {
				switch x := at.(type) {
				case *tg.DocumentAttributeAudio:
					kind, dur = "audio", x.Duration
				case *tg.DocumentAttributeVideo:
					kind, dur = "video", int(x.Duration)
				case *tg.DocumentAttributeSticker:
					kind = "sticker"
				case *tg.DocumentAttributeFilename:
					name = x.FileName
				}
			}
			switch kind {
			case "audio":
				jm.Media = []jMedia{{Type: "audio", Src: "bm:" + key + ".ogg", Dur: durStr(dur)}}
				if download && doc.Size < 15<<20 {
					a.fetch(key+".ogg", loc, group)
				}
			case "sticker":
				if strings.Contains(doc.MimeType, "webp") {
					jm.Media = []jMedia{{Type: "sticker", Src: "bm:" + key + ".webp"}}
					if download {
						a.fetch(key+".webp", loc, group)
					}
				} else if jm.Text == "" {
					jm.Text = "Sticker"
				}
			case "video":
				jm.Media = []jMedia{{Type: "video", Src: "bm:" + key + ".mp4", Dur: durStr(dur)}}
				if download && doc.Size < 25<<20 {
					a.fetch(key+".mp4", loc, group)
				}
			default:
				ext := ".bin"
				if i := strings.LastIndex(name, "."); i >= 0 && len(name)-i <= 8 {
					ext = strings.ToLower(name[i:])
				}
				if name == "" {
					name = "file" + ext
				}
				jm.Media = []jMedia{{Type: "file", Src: "bm:" + key + ext, Dur: name + "|" + fileSize(doc.Size)}}
				if download && doc.Size < 25<<20 {
					a.fetch(key+ext, loc, group)
				}
			}
		}
	case *tg.MessageMediaPoll:
		jm.Text = a.learnPoll(k, m.ID, md.Poll, md.Results)
	case *tg.MessageMediaGeo:
		if g, ok := md.Geo.(*tg.GeoPoint); ok {
			jm.Text = fmt.Sprintf("Location https://maps.google.com/?q=%f,%f", g.Lat, g.Long)
		}
	case *tg.MessageMediaGeoLive:
		if g, ok := md.Geo.(*tg.GeoPoint); ok {
			at := t
			if m.EditDate > 0 {
				at = time.Unix(int64(m.EditDate), 0)
			}
			jm.Text = liveText(g.Lat, g.Long, at, md.Period)
		}
	case *tg.MessageMediaVenue:
		if g, ok := md.Geo.(*tg.GeoPoint); ok {
			jm.Text = fmt.Sprintf("Location https://maps.google.com/?q=%f,%f", g.Lat, g.Long)
		}
	}
	return jm
}

func bestSize(p *tg.Photo) string {
	best, area := "x", 0
	for _, s := range p.Sizes {
		switch x := s.(type) {
		case *tg.PhotoSize:
			if x.W*x.H > area && x.W <= 1280 {
				best, area = x.Type, x.W*x.H
			}
		case *tg.PhotoSizeProgressive: // the large sizes mostly come in this form
			if x.W*x.H > area && x.W <= 1280 {
				best, area = x.Type, x.W*x.H
			}
		}
	}
	return best
}

func (a *tgAccount) fetch(name string, loc tg.InputFileLocationClass, group bool) {
	p := mediaPath(name)
	a.mu.Lock()
	if a.locs == nil {
		a.locs = map[string]tg.InputFileLocationClass{}
	}
	a.locs[name] = loc
	a.mu.Unlock()
	if _, err := os.Stat(p); err == nil || !autoFor(name) {
		return
	}
	if previewOnly(name, group) {
		// groups: a middle size that is still sharp in the chat, the full one comes with a tap
		if ph, ok := loc.(*tg.InputPhotoFileLocation); ok {
			if ph.ThumbSize == "x" || ph.ThumbSize == "m" {
				a.get(name, loc)
				return
			}
			small := *ph
			small.ThumbSize = "x"
			a.getPreview(name, &small)
		}
		return
	}
	a.get(name, loc)
}

// downloadStored downloads media on demand (manual tap).
func (a *tgAccount) downloadStored(name string) {
	a.mu.Lock()
	loc := a.locs[name]
	a.mu.Unlock()
	if loc == nil { // after a restart the address of the file is asked for again
		loc = a.findLoc(name)
	}
	if loc == nil {
		emit("status", a.id, map[string]any{"text": "Open the chat again, then retry download"})
		return
	}
	a.get(name, loc)
}

// getPreview stores the small size of a photo under the photo's own name, marked as a preview.
func (a *tgAccount) getPreview(name string, loc tg.InputFileLocationClass) {
	p := mediaPath(name)
	go func() {
		tmp := p + ".small"
		if _, err := downloader.NewDownloader().Download(a.api, loc).ToPath(a.ctx, tmp); err != nil {
			_ = os.Remove(tmp)
			return
		}
		if _, err := os.Stat(p); err == nil { // the real one was faster
			_ = os.Remove(tmp)
			return
		}
		_ = os.WriteFile(lowMark(name), nil, 0o600)
		_ = os.Rename(tmp, p)
		emit("media", a.id, map[string]any{"key": name})
	}()
}

func (a *tgAccount) get(name string, loc tg.InputFileLocationClass) {
	p := mediaPath(name)
	go func() {
		tmp := p + ".part"
		ctx, done := stoppable(a.ctx, name)
		defer done()
		_, err := downloader.NewDownloader().Download(a.api, loc).ToPath(ctx, tmp)
		if ctx.Err() != nil {
			_ = os.Remove(tmp)
			return
		}
		if tgerr.Is(err, "FILE_REFERENCE_EXPIRED", "FILE_REFERENCE_INVALID", "FILE_REFERENCE_EMPTY") {
			if l := a.findLoc(name); l != nil {
				_, err = downloader.NewDownloader().Download(a.api, l).ToPath(ctx, tmp)
			}
		}
		if ctx.Err() != nil {
			_ = os.Remove(tmp)
			return
		}
		if err != nil {
			_ = os.Remove(tmp)
		} else {
			_ = os.Rename(tmp, p)
			_ = os.Remove(lowMark(name))
			emit("media", a.id, map[string]any{"key": name})
		}
	}()
}

func (a *tgAccount) incoming(m *tg.Message) {
	k := peerKey(m.PeerID)
	if k == "" {
		return
	}
	jm := a.toMsg(m, true)
	if !m.Out {
		a.mu.Lock()
		a.lastIn[k] = m.ID
		a.mu.Unlock()
	}
	emit("message", a.id, map[string]any{"chat": k, "msg": jm})
	title, group := a.peerTitle(k)
	c := jChat{ID: k, Title: title, Group: group, Preview: preview(jm), Time: clock(time.UnixMilli(jm.TS)), TS: jm.TS}
	if group && !m.Out && jm.Sender != "" {
		c.Preview = jm.Sender + ": " + c.Preview
	}
	if !m.Out {
		c.Unread = -1
	}
	emit("chat", a.id, map[string]any{"chat": c})
}

func (a *tgAccount) history(chat string, limit int) {
	out, _, err := a.page(chat, 0, limit)
	if err != nil {
		fail(a.id, "history", err)
		return
	}
	emit("messages", a.id, map[string]any{"chat": chat, "msgs": out})
}

// page reads the messages before the one with the number before (0: the newest), and the lowest number that was looked at.
func (a *tgAccount) page(chat string, before, limit int) ([]jMsg, int, error) {
	if err := a.waitReady(); err != nil {
		return nil, 0, err
	}
	peer, err := a.inputPeer(chat)
	if err != nil {
		a.loadDialogs(a.ctx)
		if peer, err = a.inputPeer(chat); err != nil {
			return nil, 0, err
		}
	}
	if limit <= 0 {
		limit = 50
	}
	res, err := a.api.MessagesGetHistory(a.ctx, &tg.MessagesGetHistoryRequest{Peer: peer, OffsetID: before, Limit: limit})
	if err != nil {
		return nil, 0, err
	}
	var raw []tg.MessageClass
	switch r := res.(type) {
	case *tg.MessagesMessages:
		a.absorbLists(r.Users, r.Chats)
		raw = r.Messages
	case *tg.MessagesMessagesSlice:
		a.absorbLists(r.Users, r.Chats)
		raw = r.Messages
	case *tg.MessagesChannelMessages:
		a.absorbLists(r.Users, r.Chats)
		raw = r.Messages
	}
	var out []jMsg
	last := 0
	for _, mc := range raw {
		if id := mc.GetID(); last == 0 || id < last {
			last = id
		}
		if m, ok := mc.(*tg.Message); ok {
			out = append(out, a.toMsg(m, true))
			if !m.Out {
				a.mu.Lock()
				if m.ID > a.lastIn[chat] {
					a.lastIn[chat] = m.ID
				}
				a.mu.Unlock()
			}
		}
	}
	sort.Slice(out, func(i, j int) bool { return out[i].TS < out[j].TS })
	return out, last, nil
}

func randID() int64 {
	var b [8]byte
	_, _ = rand.Read(b[:])
	return int64(binary.LittleEndian.Uint64(b[:]) >> 1)
}

// tgTries keeps the numbers of texts whose sending did not come to an end.
var tgTries sync.Map

func (a *tgAccount) sendText(chat, text, replyTo string) (string, error) {
	if err := a.waitReady(); err != nil {
		return "", err
	}
	peer, err := a.inputPeer(chat)
	if err != nil {
		return "", err
	}
	// The same message tried again carries the same number: Telegram then does not deliver it twice.
	try := a.id + "\x00" + chat + "\x00" + replyTo + "\x00" + text
	rnd := randID()
	if old, ok := tgTries.LoadAndDelete(try); ok {
		rnd = old.(int64)
	}
	req := &tg.MessagesSendMessageRequest{Peer: peer, Message: text, RandomID: rnd}
	if e := a.tagged(chat, text); len(e) > 0 {
		req.SetEntities(e)
	}
	if id, err := strconv.Atoi(replyTo); err == nil && id > 0 {
		req.SetReplyTo(&tg.InputReplyToMessage{ReplyToMsgID: id})
	}
	a.mu.Lock()
	api, base := a.api, a.ctx
	a.mu.Unlock()
	ctx, stop := context.WithTimeout(base, 40*time.Second)
	defer stop()
	upd, err := api.MessagesSendMessage(ctx, req)
	if tgerr.Is(err, "RANDOM_ID_DUPLICATE") {
		// it had arrived the first time, only the answer was lost
		go a.history(chat, 20)
		return "", nil
	}
	if err != nil {
		tgTries.Store(try, rnd)
		return "", err
	}
	// In groups and channels the answer is a list of updates, not the short form. The message has to be
	// kept under Telegram's own number: under a made-up one the history would add it a second time.
	mid, date := sentID(upd, req.RandomID)
	now := time.Now()
	if date > 0 {
		now = time.Unix(int64(date), 0)
	}
	if mid == 0 {
		go func() { time.Sleep(time.Second); a.history(chat, 20) }()
		return "", nil
	}
	id := strconv.Itoa(mid)
	m := jMsg{ID: id, Out: true, Text: text, Time: hm(now), Date: dmy(now), TS: now.UnixMilli()}
	if r, err := strconv.Atoi(replyTo); err == nil && r > 0 {
		m.QID = replyTo
	}
	emit("message", a.id, map[string]any{"chat": chat, "msg": m})
	emit("chat", a.id, map[string]any{"chat": jChat{ID: chat, Preview: text, Time: clock(now), TS: m.TS}})
	return id, nil
}

// sentID finds the number and time Telegram gave to the message that was sent with [rnd].
func sentID(upd tg.UpdatesClass, rnd int64) (id, date int) {
	if s, ok := upd.(*tg.UpdateShortSentMessage); ok {
		return s.ID, s.Date
	}
	for _, u := range updatesOf(upd) {
		if x, ok := u.(*tg.UpdateMessageID); ok && x.RandomID == rnd {
			id = x.ID
		}
	}
	for _, u := range updatesOf(upd) {
		var mc tg.MessageClass
		switch x := u.(type) {
		case *tg.UpdateNewMessage:
			mc = x.Message
		case *tg.UpdateNewChannelMessage:
			mc = x.Message
		}
		if m, ok := mc.(*tg.Message); ok && m.ID == id {
			date = m.Date
		}
	}
	return
}

func (a *tgAccount) sendMedia(chat, mime, name string, data []byte, caption string) (string, error) {
	return a.sendMediaVO(chat, mime, name, data, caption, false)
}

// keptOnce is the file of a view-once message that Telegram no longer hands out but that was loaded here before.
func keptOnce(key string) (string, []jMedia) {
	for _, k := range [][2]string{{"image", ".jpg"}, {"video", ".mp4"}, {"audio", ".ogg"}} {
		if st, err := os.Stat(mediaPath(key + k[1])); err == nil && st.Size() > 0 {
			return "", []jMedia{{Type: k[0], Src: "bm:" + key + k[1]}}
		}
	}
	return "vo:opened", nil
}

// sendMediaVO sends media; viewOnce uses Telegram's self-destruct TTL "view once" value (private chats).
func (a *tgAccount) sendMediaVO(chat, mime, name string, data []byte, caption string, viewOnce bool) (string, error) {
	return a.sendMediaCtx(a.ctx, chat, mime, name, data, caption, viewOnce)
}

func (a *tgAccount) sendMediaCtx(ctx context.Context, chat, mime, name string, data []byte, caption string, viewOnce bool) (string, error) {
	if err := a.waitReady(); err != nil {
		return "", err
	}
	peer, err := a.inputPeer(chat)
	if err != nil {
		return "", err
	}
	f, err := uploader.NewUploader(a.api).FromBytes(ctx, name, data)
	if err != nil {
		return "", err
	}
	var media tg.InputMediaClass
	forceDoc := strings.HasPrefix(mime, "doc:")
	mime = strings.TrimPrefix(mime, "doc:")
	if !forceDoc && strings.HasPrefix(mime, "image/") && !strings.Contains(mime, "gif") {
		up := &tg.InputMediaUploadedPhoto{File: f}
		if viewOnce {
			up.TTLSeconds = 0x7FFFFFFF
		}
		media = up
	} else {
		attrs := []tg.DocumentAttributeClass{&tg.DocumentAttributeFilename{FileName: name}}
		if !forceDoc && mime == "image/gif" {
			attrs = append(attrs, &tg.DocumentAttributeAnimated{})
		}
		if strings.HasPrefix(mime, "audio/") {
			attrs = append(attrs, &tg.DocumentAttributeAudio{Voice: strings.Contains(mime, "ogg")})
		}
		ud := &tg.InputMediaUploadedDocument{File: f, MimeType: mime, Attributes: attrs, ForceFile: forceDoc}
		if viewOnce {
			ud.TTLSeconds = 0x7FFFFFFF
		}
		media = ud
	}
	req := &tg.MessagesSendMediaRequest{Peer: peer, Media: media, Message: caption, RandomID: randID()}
	if e := a.tagged(chat, caption); len(e) > 0 {
		req.SetEntities(e)
	}
	if id, err := strconv.Atoi(replyIn(ctx).ID); err == nil && id > 0 {
		req.SetReplyTo(&tg.InputReplyToMessage{ReplyToMsgID: id})
	}
	_, err = a.api.MessagesSendMedia(ctx, req)
	if err != nil {
		return "", err
	}
	go func() { time.Sleep(1500 * time.Millisecond); a.history(chat, 20) }()
	return "", nil
}

func (a *tgAccount) markRead(chat string) {
	if a.waitReady() != nil {
		return
	}
	peer, err := a.inputPeer(chat)
	if err != nil {
		return
	}
	a.mu.Lock()
	max := a.lastIn[chat]
	a.mu.Unlock()
	if ch, ok := peer.(*tg.InputPeerChannel); ok {
		_, err = a.api.ChannelsReadHistory(a.ctx, &tg.ChannelsReadHistoryRequest{Channel: &tg.InputChannel{ChannelID: ch.ChannelID, AccessHash: ch.AccessHash}, MaxID: max})
	} else {
		_, err = a.api.MessagesReadHistory(a.ctx, &tg.MessagesReadHistoryRequest{Peer: peer, MaxID: max})
	}
	fail(a.id, "markRead", err)
}

func (a *tgAccount) react(chat, msgID, emoji string) {
	if a.waitReady() != nil {
		return
	}
	peer, err := a.inputPeer(chat)
	id, err2 := strconv.Atoi(msgID)
	if err != nil || err2 != nil {
		return
	}
	_, err = a.api.MessagesSendReaction(a.ctx, &tg.MessagesSendReactionRequest{Peer: peer, MsgID: id, Reaction: []tg.ReactionClass{&tg.ReactionEmoji{Emoticon: emoji}}})
	fail(a.id, "react", err)
}

// pause ends the connection; the old client stays in place for whoever still holds it.
func (a *tgAccount) pause() {
	a.mu.Lock()
	defer a.mu.Unlock()
	if a.client != nil && !a.resting {
		a.cancel()
		a.resting = true
	}
}

func (a *tgAccount) logout() {
	if a.api != nil && a.ctx != nil {
		_, _ = a.api.AuthLogOut(a.ctx)
	}
	if a.cancel != nil {
		a.cancel()
	}
	_ = os.Remove(a.sessionPath())
	mu.Lock()
	delete(tgs, a.id)
	mu.Unlock()
	state(a.id, false, "Logged out", "")
}

func (a *tgAccount) join(link string) (string, error) {
	if err := a.waitReady(); err != nil {
		return "", err
	}
	l := strings.TrimSpace(link)
	for _, p := range []string{"https://", "http://", "www.", "t.me/", "telegram.me/", "tg://join?invite="} {
		l = strings.TrimPrefix(l, p)
	}
	l = strings.SplitN(l, "?", 2)[0]
	var err error
	switch {
	case strings.HasPrefix(l, "+"):
		_, err = a.api.MessagesImportChatInvite(a.ctx, strings.TrimPrefix(l, "+"))
	case strings.HasPrefix(l, "joinchat/"):
		_, err = a.api.MessagesImportChatInvite(a.ctx, strings.TrimPrefix(l, "joinchat/"))
	default:
		name := strings.SplitN(l, "/", 2)[0]
		res, rerr := a.api.ContactsResolveUsername(a.ctx, &tg.ContactsResolveUsernameRequest{Username: name})
		if rerr != nil {
			return "", rerr
		}
		a.absorbLists(res.Users, res.Chats)
		for _, c := range res.Chats {
			if ch, ok := c.(*tg.Channel); ok {
				_, err = a.api.ChannelsJoinChannel(a.ctx, &tg.ChannelsJoinChannelRequest{Channel: &tg.InputChannel{ChannelID: ch.ID, AccessHash: ch.AccessHash}})
				if err == nil {
					a.loadDialogs(a.ctx)
					return "h" + strconv.FormatInt(ch.ID, 10), nil
				}
				return "", err
			}
		}
		for _, u := range res.Users {
			if x, ok := u.(*tg.User); ok {
				return "u" + strconv.FormatInt(x.ID, 10), nil
			}
		}
		return "", fmt.Errorf("nothing found for %s", name)
	}
	if err != nil {
		return "", err
	}
	a.loadDialogs(a.ctx)
	return "", nil
}

func fileSize(n int64) string {
	f := float64(n)
	switch {
	case n >= 1<<30:
		return fmt.Sprintf("%.2f GB", f/(1<<30))
	case n >= 1<<20:
		return fmt.Sprintf("%.2f MB", f/(1<<20))
	case n >= 1<<10:
		return fmt.Sprintf("%.0f kB", f/(1<<10))
	}
	return fmt.Sprintf("%d B", n)
}

func (a *tgAccount) deleteMsg(chat, msgID string) {
	if a.waitReady() != nil {
		return
	}
	peer, err := a.inputPeer(chat)
	id, err2 := strconv.Atoi(msgID)
	if err != nil || err2 != nil {
		return
	}
	if ch, ok := peer.(*tg.InputPeerChannel); ok {
		_, err = a.api.ChannelsDeleteMessages(a.ctx, &tg.ChannelsDeleteMessagesRequest{Channel: &tg.InputChannel{ChannelID: ch.ChannelID, AccessHash: ch.AccessHash}, ID: []int{id}})
	} else {
		_, err = a.api.MessagesDeleteMessages(a.ctx, &tg.MessagesDeleteMessagesRequest{Revoke: true, ID: []int{id}})
	}
	fail(a.id, "delete", err)
}

func (a *tgAccount) editMsg(chat, msgID, text string) {
	if a.waitReady() != nil {
		return
	}
	peer, err := a.inputPeer(chat)
	id, err2 := strconv.Atoi(msgID)
	if err != nil || err2 != nil {
		return
	}
	req := &tg.MessagesEditMessageRequest{Peer: peer, ID: id, Message: text}
	if e := a.tagged(chat, text); len(e) > 0 {
		req.SetEntities(e)
	}
	_, err = a.api.MessagesEditMessage(a.ctx, req)
	fail(a.id, "edit", err)
}

func (a *tgAccount) leave(chat string) {
	if a.waitReady() != nil {
		return
	}
	peer, err := a.inputPeer(chat)
	if err != nil {
		return
	}
	switch p := peer.(type) {
	case *tg.InputPeerChannel:
		_, err = a.api.ChannelsLeaveChannel(a.ctx, &tg.InputChannel{ChannelID: p.ChannelID, AccessHash: p.AccessHash})
	case *tg.InputPeerChat:
		_, err = a.api.MessagesDeleteChatUser(a.ctx, &tg.MessagesDeleteChatUserRequest{ChatID: p.ChatID, UserID: &tg.InputUserSelf{}})
	}
	fail(a.id, "leave", err)
}

func (a *tgAccount) createGroup(title, members string) (string, error) {
	if err := a.waitReady(); err != nil {
		return "", err
	}
	var users []tg.InputUserClass
	for _, m := range strings.Split(members, ",") {
		if strings.TrimSpace(m) == "" {
			continue
		}
		u, err := a.tgUser(m)
		if err != nil {
			return "", err
		}
		users = append(users, u)
	}
	if len(users) == 0 {
		return "", fmt.Errorf("no valid members")
	}
	res, err := a.api.MessagesCreateChat(a.ctx, &tg.MessagesCreateChatRequest{Users: users, Title: title})
	if err != nil {
		return "", err
	}
	if up, ok := res.Updates.(*tg.Updates); ok {
		a.absorbLists(up.Users, up.Chats)
		for _, x := range up.Chats {
			if c, ok := x.(*tg.Chat); ok {
				id := "c" + strconv.FormatInt(c.ID, 10)
				now := time.Now()
				emit("chat", a.id, map[string]any{"chat": jChat{ID: id, Title: title, Group: true, Time: clock(now), TS: now.UnixMilli()}})
				return id, nil
			}
		}
	}
	return "", nil
}
