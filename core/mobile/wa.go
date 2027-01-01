package mobile

import (
	"bytes"
	"context"
	"database/sql"
	"encoding/binary"
	"encoding/json"
	"errors"
	"fmt"
	"go.mau.fi/whatsmeow/proto/waWeb"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"sync"
	"time"

	"booper/core/meowcaller"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/appstate"
	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/proto/waHistorySync"
	"go.mau.fi/whatsmeow/store/sqlstore"
	"go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"
	_ "modernc.org/sqlite"
)

type waAccount struct {
	id      string
	mu      sync.Mutex
	client  *whatsmeow.Client
	db      *sql.DB
	senders map[string]types.JID // msgID -> sender (for reactions / receipts)
	last    map[string][2]string // chat -> {lastIncomingID, senderJID}
	avatars map[string]bool
	lidPN   map[string]types.JID // LID user -> phone JID (from group participant lists)
	lidName map[string]string
	aliased map[string]bool // LID chats already reported to the app as the same person as a phone chat
	learned map[string]bool
	oldest  map[string]types.MessageInfo // chat -> oldest message seen (anchor for on-demand history)

	chanName  map[string]string // channel id -> name
	chanMute  map[string]bool
	serverIDs map[string]types.MessageServerID // channel message id -> its number there

	polls    map[string]*waPoll // message id -> poll and its votes
	pollSave *time.Timer
	calls    map[string]*waCall // calls ringing right now
	caller   *meowcaller.Client
	voices   map[string]*waVoice // calls whose sound can run through Booper
	liveFrom time.Time           // when the live location being shared was started

	rowMu    sync.Mutex // rows waiting to be written together
	rows     []waRow
	rowTimer *time.Timer
	crowds   map[string]waCrowd // group -> its members
	probing  bool
	probed   time.Time
}

func waEnsure(acc string) *waAccount {
	mu.Lock()
	defer mu.Unlock()
	if a, ok := wa[acc]; ok {
		return a
	}
	a := &waAccount{id: acc, senders: map[string]types.JID{}, last: map[string][2]string{}, avatars: map[string]bool{}, lidPN: map[string]types.JID{}, lidName: map[string]string{}, aliased: map[string]bool{}, learned: map[string]bool{}, oldest: map[string]types.MessageInfo{}}
	wa[acc] = a
	return a
}

// probe asks a connection that looks alive for an answer. While the phone slept it may have died without a word, and
// then neither messages nor calls arrive until somebody notices.
func (a *waAccount) probe() {
	a.mu.Lock()
	if a.probing || time.Since(a.probed) < 20*time.Second {
		a.mu.Unlock()
		return
	}
	a.probing = true
	a.mu.Unlock()
	defer func() {
		a.mu.Lock()
		a.probing, a.probed = false, time.Now()
		a.mu.Unlock()
	}()
	for i := 0; i < 2; i++ {
		ctx, stop := context.WithTimeout(context.Background(), 15*time.Second)
		ok, _ := a.client.DangerousInternals().SendKeepAlive(ctx)
		stop()
		if ok || !a.client.IsConnected() {
			return
		}
	}
	a.client.ResetConnection()
}

func (a *waAccount) dbPath() string { return filepath.Join(dataDir, "wa_"+safe(a.id)+".db") }

func (a *waAccount) init() error {
	a.mu.Lock()
	defer a.mu.Unlock()
	if a.client != nil {
		return nil
	}
	ctx := context.Background()
	db, err := sql.Open("sqlite", "file:"+a.dbPath()+"?_pragma=foreign_keys(1)&_pragma=busy_timeout(10000)&_pragma=journal_mode(WAL)")
	if err != nil {
		return err
	}
	container := sqlstore.NewWithDB(db, "sqlite3", nil)
	if err = container.Upgrade(ctx); err != nil {
		return fmt.Errorf("db upgrade: %w", err)
	}
	if _, err = db.ExecContext(ctx, waTables); err != nil {
		return fmt.Errorf("db upgrade: %w", err)
	}
	_, _ = db.ExecContext(ctx, `DELETE FROM booper_quote WHERE rowid < (SELECT MAX(rowid) FROM booper_quote) - 20000`)
	_, _ = db.ExecContext(ctx, `DELETE FROM booper_receipt WHERE MAX(dl, seen) < ?`, time.Now().AddDate(0, -3, 0).UnixMilli())
	_, _ = db.ExecContext(ctx, `DELETE FROM booper_heard WHERE at < ?`, time.Now().AddDate(0, -3, 0).UnixMilli())
	_, _ = db.ExecContext(ctx, `DELETE FROM booper_first WHERE ts < ?`, time.Now().AddDate(0, -1, 0).UnixMilli())
	device, err := container.GetFirstDevice(ctx)
	if err != nil {
		return err
	}
	a.db = db
	a.client = whatsmeow.NewClient(device, nil)
	a.client.EnableAutoReconnect = true
	a.client.AutoReconnectHook = func(error) bool { waitNet(context.Background()); return true }
	// what can not be read is asked of the sender, who may be offline for hours; the own phone has it too
	a.client.AutomaticMessageRerequestFromPhone = true
	a.client.GetClientPayload = a.payload
	a.voiceInit() // before the own handler: it has to know a call before that one shows it
	a.client.AddEventHandler(a.handle)
	return nil
}

func (a *waAccount) connect() error {
	if err := a.init(); err != nil {
		return err
	}
	if a.client.Store.ID == nil {
		state(a.id, false, "Login required", "")
		return nil
	}
	if a.client.IsConnected() {
		a.probe()
		return nil
	}
	state(a.id, true, "Connecting…", "")
	return a.client.Connect()
}

// ---- login (same flow as the official "Link with phone number") ----

// WALoginPhone links this device using a phone number and returns the 8-character pairing code
// the user types into WhatsApp › Linked devices › Link with phone number.
func LoginWhatsAppPhone(acc, phone string) (string, error) {
	a := waEnsure(acc)
	if err := a.init(); err != nil {
		return "", err
	}
	cli := a.client
	if cli.Store.ID != nil {
		return "", fmt.Errorf("already logged in")
	}
	cli.Disconnect()
	ctx := context.Background()
	qr, err := cli.GetQRChannel(ctx)
	if err != nil {
		return "", err
	}
	if err = cli.Connect(); err != nil {
		return "", err
	}
	// wait for the first QR event: the socket is then ready for pairing
	first := make(chan struct{}, 1)
	go func() {
		sent := false
		for item := range qr {
			switch item.Event {
			case "code":
				emit("qr", acc, map[string]any{"code": item.Code})
				if !sent {
					sent = true
					first <- struct{}{}
				}
			case "success":
				emit("paired", acc, nil)
			case "timeout":
				emit("login_error", acc, map[string]any{"error": "Pairing timed out, try again"})
			default:
				if item.Error != nil {
					emit("login_error", acc, map[string]any{"error": item.Error.Error()})
				}
			}
		}
	}()
	select {
	case <-first:
	case <-time.After(25 * time.Second):
		return "", fmt.Errorf("WhatsApp did not respond")
	}
	digits := strings.Map(func(r rune) rune {
		if r >= '0' && r <= '9' {
			return r
		}
		return -1
	}, phone)
	if a.asPhone() {
		// the name has to read "Browser (System)"; a server that takes no Android here is asked as Chrome, the sign-in
		// itself still tells of a phone
		if code, err := cli.PairPhone(ctx, digits, true, whatsmeow.PairClientAndroid, "Chrome (Android)"); err == nil {
			return code, nil
		}
	}
	return cli.PairPhone(ctx, digits, true, whatsmeow.PairClientChrome, "Chrome (Linux)")
}

// WALoginQR starts QR login; codes are emitted as "qr" events (useful with a second screen).
func LoginWhatsAppQR(acc string) error {
	a := waEnsure(acc)
	if err := a.init(); err != nil {
		return err
	}
	cli := a.client
	if cli.Store.ID != nil {
		return nil
	}
	cli.Disconnect()
	qr, err := cli.GetQRChannel(context.Background())
	if err != nil {
		return err
	}
	go func() {
		for item := range qr {
			switch item.Event {
			case "code":
				emit("qr", acc, map[string]any{"code": item.Code})
			case "success":
				emit("paired", acc, nil)
			case "timeout":
				emit("login_error", acc, map[string]any{"error": "QR timed out"})
			}
		}
	}()
	return cli.Connect()
}

// ---- events ----

// canon turns a one-to-one chat id that is a LID into the person's phone-number id, so what they wrote to me and
// what I wrote to them land in one conversation. The pair is reported to the app so older LID chats get merged too.
func (a *waAccount) canon(j, alt types.JID) types.JID {
	if j.Server != types.HiddenUserServer {
		return j
	}
	var pn types.JID
	a.mu.Lock()
	if p, ok := a.lidPN[j.User]; ok {
		pn = p
	}
	a.mu.Unlock()
	if pn.IsEmpty() && alt.Server == types.DefaultUserServer {
		pn = alt
	}
	if pn.IsEmpty() && a.client.Store.LIDs != nil {
		if p, err := a.client.Store.LIDs.GetPNForLID(context.Background(), j); err == nil && !p.IsEmpty() {
			pn = p
		}
	}
	if pn.IsEmpty() || pn.User == "" {
		return j
	}
	out := types.NewJID(pn.User, types.DefaultUserServer)
	a.mu.Lock()
	seen := a.aliased[j.User]
	a.aliased[j.User] = true
	a.mu.Unlock()
	if !seen {
		emit("alias", a.id, map[string]any{"lid": j.String(), "pn": out.String()})
	}
	return out
}

func (a *waAccount) resolveLids(ids string) string {
	if a.client == nil || a.client.Store == nil {
		return ""
	}
	a.lookupLids(strings.Split(ids, ","))
	var out []string
	for _, id := range strings.Split(ids, ",") {
		j, err := types.ParseJID(strings.TrimSpace(id))
		if err != nil || j.Server != types.HiddenUserServer {
			continue
		}
		if pn := a.canon(j, types.EmptyJID); pn.Server == types.DefaultUserServer {
			out = append(out, j.String()+"="+pn.String())
		}
	}
	return strings.Join(out, ",")
}

// lookupLids asks WhatsApp for the hidden id of numbers it is not known for yet, so that both ids end up in one chat.
func (a *waAccount) lookupLids(ids []string) {
	if a.client.Store.LIDs == nil || !a.client.IsLoggedIn() {
		return
	}
	ctx := context.Background()
	var ask []types.JID
	for _, id := range ids {
		j, err := types.ParseJID(strings.TrimSpace(id))
		if err != nil || j.Server != types.DefaultUserServer {
			continue
		}
		if lid, err := a.client.Store.LIDs.GetLIDForPN(ctx, j); err == nil && !lid.IsEmpty() {
			continue
		}
		a.mu.Lock()
		seen := a.aliased[j.User]
		a.aliased[j.User] = true
		a.mu.Unlock()
		if !seen {
			ask = append(ask, j)
		}
	}
	for len(ask) > 0 {
		n := min(len(ask), 50)
		// the call itself remembers the mappings it gets
		if _, err := a.client.GetUserInfo(ctx, ask[:n]); err != nil {
			return
		}
		ask = ask[n:]
	}
}

// muted reports whether the chat is muted on the phone, under any of its ids.
func (a *waAccount) muted(ids ...types.JID) bool {
	for _, id := range ids {
		s, err := a.client.Store.ChatSettings.GetChatSettings(context.Background(), id)
		if err == nil && s.Found && s.MutedUntil.After(time.Now()) {
			return true
		}
		if id.Server == types.DefaultUserServer {
			if lid, err := a.client.Store.LIDs.GetLIDForPN(context.Background(), id); err == nil && !lid.IsEmpty() {
				if s, err = a.client.Store.ChatSettings.GetChatSettings(context.Background(), lid); err == nil && s.Found && s.MutedUntil.After(time.Now()) {
					return true
				}
			}
		}
	}
	return false
}

func (a *waAccount) handle(evt any) {
	switch e := evt.(type) {
	case *events.Connected:
		name := a.client.Store.PushName
		state(a.id, true, "Connected", name)
		go a.contactsToChats()
		go a.watchAgain()
		go a.channels()
	case *events.Presence:
		p := map[string]any{"chat": a.canon(e.From, types.EmptyJID).String(), "on": !e.Unavailable, "seen": int64(0)}
		if !e.LastSeen.IsZero() {
			p["seen"] = e.LastSeen.UnixMilli()
		}
		emit("presence", a.id, p)
		// a chat may be known by either of the person's two addresses
		if raw := e.From.ToNonAD().String(); raw != p["chat"] {
			emit("presence", a.id, map[string]any{"chat": raw, "on": p["on"], "seen": p["seen"]})
		}
	case *events.PairSuccess:
		state(a.id, true, "Syncing chats…", e.BusinessName)
	case *events.LoggedOut:
		state(a.id, false, "Logged out from phone", "")
	case *events.ConnectFailure:
		if a.asPhone() && a.client.Store.ID == nil {
			_ = os.Remove(a.phoneFlag())
			emit("login_error", a.id, map[string]any{"error": "WhatsApp refused to link as a phone. Turn that option off and try again."})
		}
	case *events.Disconnected:
		emit("status", a.id, map[string]any{"text": "Reconnecting…"})
	case *events.StreamReplaced:
		state(a.id, false, "Session replaced by another client", "")
	case *events.HistorySync:
		a.historySync(e)
	case *events.Message:
		e.Info.Timestamp = firstTime(a.db, e.Info.ID, e.Info.Timestamp)
		asSent := e.Info.Chat
		if !e.Info.IsGroup {
			alt := e.Info.SenderAlt
			if e.Info.IsFromMe {
				alt = e.Info.RecipientAlt // written from another device: the other side's number
			}
			e.Info.Chat = a.canon(e.Info.Chat, alt)
		}
		if e.Message.GetPollUpdateMessage() != nil {
			a.pollVote(e)
			return
		}
		if pm := e.Message.GetProtocolMessage(); pm != nil {
			a.changed(e, pm)
			return
		}
		if e.Message.GetSecretEncryptedMessage() != nil {
			a.sealedEdit(e)
			return
		}
		m, ok := a.toMsg(e)
		if !ok {
			return
		}
		chat := e.Info.Chat.String()
		_, quiet := a.channelInfo(e.Info.Chat)
		emit("message", a.id, map[string]any{"chat": chat, "msg": m, "muted": quiet || a.muted(asSent, e.Info.Chat)})
		c := jChat{ID: chat, Title: a.chatName(e.Info.Chat, e.Info.PushName, e.Info.IsFromMe), Preview: a.senderPrefix(e, preview(m)),
			Time: clock(e.Info.Timestamp), Group: e.Info.IsGroup, TS: e.Info.Timestamp.UnixMilli()}
		if !e.Info.IsFromMe {
			c.Unread = -1 // Kotlin: increment
		}
		emit("chat", a.id, map[string]any{"chat": c})
		a.avatarLater(e.Info.Chat)
	case *events.ChatPresence:
		p := map[string]any{"chat": a.canon(e.Chat, types.EmptyJID).String(), "on": e.State == types.ChatPresenceComposing, "rec": e.Media == types.ChatPresenceMediaAudio}
		if e.Chat.Server == types.GroupServer && !e.Sender.IsEmpty() {
			p["who"] = a.senderName(e.Sender, e.SenderAlt, "")
		}
		emit("typing", a.id, p)
	case *events.Star:
		emit("star", a.id, map[string]any{"chat": a.canon(e.ChatJID, types.EmptyJID).String(), "id": e.MessageID, "on": e.Action.GetStarred()})
	case *events.MarkChatAsRead:
		// marked on the phone; the full list that comes after linking tells about the past
		if !e.FromFullSync && e.Action.GetRead() {
			emit("read", a.id, map[string]any{"chat": a.canon(e.JID, types.EmptyJID).String(), "ts": e.Timestamp.UnixMilli()})
		}
	case *events.Receipt:
		// I read it on another device
		if e.Type == types.ReceiptTypeReadSelf || (e.Type == types.ReceiptTypeRead && e.IsFromMe) {
			emit("read", a.id, map[string]any{"chat": a.canon(e.Chat, types.EmptyJID).String(), "ids": e.MessageIDs, "ts": e.Timestamp.UnixMilli()})
			return
		}
		// in a chat of two the phone number is often only known from the sender's other address
		alt := types.EmptyJID
		if !e.IsGroup {
			alt = e.SenderAlt
		} else if !e.IsFromMe && (e.Type == types.ReceiptTypeRead || e.Type == types.ReceiptTypePlayed) {
			a.received(e.MessageIDs, e.Sender, e.SenderAlt, 0, e.Timestamp.UnixMilli())
		} else if !e.IsFromMe && e.Type == types.ReceiptTypeDelivered {
			a.received(e.MessageIDs, e.Sender, e.SenderAlt, e.Timestamp.UnixMilli(), 0)
		}
		if e.Type == types.ReceiptTypePlayed && !e.IsFromMe {
			who := a.plain(e.Sender, e.SenderAlt).String()
			for _, id := range e.MessageIDs {
				a.put(putHeard, id, who, e.Timestamp.UnixMilli())
			}
			emit("receipt", a.id, map[string]any{"chat": a.canon(e.Chat, alt).String(), "ids": e.MessageIDs, "self": false, "level": "played", "ts": e.Timestamp.UnixMilli()})
			return
		}
		switch e.Type {
		case types.ReceiptTypeRead:
			emit("receipt", a.id, map[string]any{"chat": a.canon(e.Chat, alt).String(), "ids": e.MessageIDs, "self": false, "level": "read", "ts": e.Timestamp.UnixMilli()})
		case types.ReceiptTypeDelivered:
			emit("receipt", a.id, map[string]any{"chat": a.canon(e.Chat, alt).String(), "ids": e.MessageIDs, "self": false, "level": "delivered", "ts": e.Timestamp.UnixMilli()})
		}
	case *events.UndecryptableMessage:
		e.Info.Timestamp = keepTime(a.db, e.Info.ID, e.Info.Timestamp)
		if !e.Info.IsFromMe && (e.UnavailableType == events.UnavailableTypeViewOnce || e.UnavailableType == events.UnavailableTypeSenderDrop) {
			// ask the phone to hand over the content (this is how view-once reaches linked devices); for all others the library does
			go func(info types.MessageInfo) {
				_, err := a.client.SendPeerMessage(context.Background(), a.client.BuildUnavailableMessageRequest(info.Chat, info.Sender, info.ID))
				fail(a.id, "unavailable", err)
			}(e.Info)
		}
		if e.IsUnavailable && e.UnavailableType == events.UnavailableTypeViewOnce {
			chat := a.canon(e.Info.Chat, e.Info.SenderAlt).String()
			m := jMsg{ID: e.Info.ID, Out: e.Info.IsFromMe, Text: "vo:pending", VO: true, Time: hm(e.Info.Timestamp), Date: dmy(e.Info.Timestamp), TS: e.Info.Timestamp.UnixMilli()}
			// whose it is is known even when what is in it is not
			if e.Info.IsGroup && !e.Info.IsFromMe {
				a.learnGroup(e.Info.Chat)
				m.Sender = a.senderName(e.Info.Sender, e.Info.SenderAlt, e.Info.PushName)
				a.senderAvatarLater(e.Info.Sender, m.Sender)
			}
			a.mu.Lock()
			a.senders[e.Info.ID] = e.Info.Sender
			a.mu.Unlock()
			emit("message", a.id, map[string]any{"chat": chat, "msg": m})
		}
	case *events.CallOffer:
		a.callStart(e.BasicCallMeta, e.Data, false)
	case *events.CallOfferNotice:
		a.callStart(e.BasicCallMeta, e.Data, e.Media == "video")
	case *events.CallAccept:
		a.callEnd(e.CallID, false)
	case *events.CallReject:
		a.callEnd(e.CallID, false)
	case *events.CallTerminate:
		a.callEnd(e.CallID, !takenElsewhere(e.Reason))
	case *events.NewsletterJoin:
		n := e.NewsletterMetadata
		a.channel(&n)
		go a.channelHistory(n.ID, 30)
	case *events.IdentityChange:
		if !e.Implicit {
			a.waNote(a.canon(e.JID, types.EmptyJID), "identity", nil, []string{}, "", 0, e.Timestamp)
		}
	case *events.GroupInfo:
		go a.groupNotes(e)
		// who may write changed
		if e.Announce != nil || len(e.Promote) > 0 || len(e.Demote) > 0 {
			go a.posting(e.JID.String())
		}
		// a group renamed on another device: show the new name
		if e.Name != nil && e.Name.Name != "" {
			emit("title", a.id, map[string]any{"chat": e.JID.String(), "title": e.Name.Name})
		}
	case *events.Picture:
		// someone (or a group) has a new picture, or none any more
		a.pictureChanged(e)
	case *events.PushName:
		// contact names update lazily on next message
	}
}

// learnGroup caches LID -> phone number for a group's participants so senders show names instead of LID digits.
func (a *waAccount) learnGroup(g types.JID) {
	if g.Server != types.GroupServer {
		return
	}
	a.mu.Lock()
	done := a.learned[g.User]
	a.learned[g.User] = true
	a.mu.Unlock()
	if done {
		return
	}
	info, err := a.client.GetGroupInfo(context.Background(), g)
	if err != nil {
		a.mu.Lock()
		delete(a.learned, g.User)
		a.mu.Unlock()
		return
	}
	a.learnParticipants(info)
}

func (a *waAccount) learnParticipants(info *types.GroupInfo) {
	a.mu.Lock()
	defer a.mu.Unlock()
	a.learned[info.JID.User] = true
	for _, p := range info.Participants {
		lid := p.LID
		if lid.IsEmpty() && p.JID.Server == types.HiddenUserServer {
			lid = p.JID
		}
		if lid.IsEmpty() {
			continue
		}
		if !p.PhoneNumber.IsEmpty() {
			a.lidPN[lid.User] = p.PhoneNumber
		}
		if p.DisplayName != "" {
			a.lidName[lid.User] = p.DisplayName
		}
	}
}

func (a *waAccount) senderPrefix(e *events.Message, p string) string {
	if e.Info.IsGroup && !e.Info.IsFromMe {
		a.learnGroup(e.Info.Chat)
		if n := a.senderName(e.Info.Sender, e.Info.SenderAlt, e.Info.PushName); n != "" {
			return n + ": " + p
		}
	}
	return p
}

// senderName resolves a readable name: saved contact > push name > phone number (LID senders are mapped to their phone JID).
func (a *waAccount) senderName(sender, alt types.JID, push string) string {
	ctx := context.Background()
	for _, j := range []types.JID{sender, alt} {
		if j.IsEmpty() {
			continue
		}
		if c, err := a.client.Store.Contacts.GetContact(ctx, j); err == nil && c.Found {
			for _, n := range []string{c.FullName, c.FirstName, c.BusinessName, c.PushName} {
				if n != "" {
					return n
				}
			}
		}
	}
	if sender.Server == types.HiddenUserServer {
		a.mu.Lock()
		pn, ok := a.lidPN[sender.User]
		dn := a.lidName[sender.User]
		a.mu.Unlock()
		if ok {
			if c, err := a.client.Store.Contacts.GetContact(ctx, pn); err == nil && c.Found {
				for _, n := range []string{c.FullName, c.FirstName, c.BusinessName, c.PushName} {
					if n != "" {
						return n
					}
				}
			}
		}
		if push != "" && push != "-" {
			return push
		}
		if dn != "" {
			return dn
		}
		if ok {
			return "+" + pn.User
		}
	}
	if push != "" && push != "-" {
		return push
	}
	if alt.Server == types.DefaultUserServer {
		return "+" + alt.User
	}
	if sender.Server == types.DefaultUserServer {
		return "+" + sender.User
	}
	if sender.Server == types.HiddenUserServer && a.client.Store.LIDs != nil {
		if pn, err := a.client.Store.LIDs.GetPNForLID(ctx, sender); err == nil && !pn.IsEmpty() {
			if c, err := a.client.Store.Contacts.GetContact(ctx, pn); err == nil && c.Found && c.FullName != "" {
				return c.FullName
			}
			return "+" + pn.User
		}
	}
	return ""
}

func (a *waAccount) chatName(jid types.JID, pushName string, fromMe bool) string {
	ctx := context.Background()
	if jid.Server == types.NewsletterServer {
		if n, _ := a.channelInfo(jid); n != "" {
			return n
		}
		if n, err := a.client.GetNewsletterInfo(ctx, jid); err == nil && n != nil {
			a.channel(n)
			return n.ThreadMeta.Name.Text
		}
		return ""
	}
	if jid.Server == types.GroupServer {
		if info, err := a.client.GetGroupInfo(ctx, jid); err == nil && info.Name != "" {
			a.learnParticipants(info)
			return info.Name
		}
		return "" // not its id: that would be read as somebody's hidden number
	}
	// a hidden id is not a phone number: the person behind it is looked up first
	if jid.Server == types.HiddenUserServer {
		jid = a.canon(jid, types.EmptyJID)
	}
	if c, err := a.client.Store.Contacts.GetContact(ctx, jid); err == nil && c.Found {
		for _, n := range []string{c.FullName, c.FirstName, c.BusinessName, c.PushName} {
			if n != "" {
				return n
			}
		}
	}
	if !fromMe && pushName != "" {
		return pushName
	}
	if jid.Server == types.HiddenUserServer {
		return ""
	}
	return "+" + jid.User
}

func (a *waAccount) contactsToChats() {
	// make sure every contact we know about has a name in the UI (chats themselves come from history sync)
	ctx := context.Background()
	contacts, err := a.client.Store.Contacts.GetAllContacts(ctx)
	if err != nil {
		return
	}
	names := map[string]string{}
	for jid, c := range contacts {
		n := c.FullName
		if n == "" {
			n = c.PushName
		}
		if n != "" {
			names[jid.String()] = n
		}
	}
	if gs, err := a.client.GetJoinedGroups(ctx); err == nil {
		for _, g := range gs {
			if g.Name != "" {
				n := g.Name
				if g.IsParent {
					n += " · Community"
				}
				names[g.JID.String()] = n
			}
			a.learnParticipants(g)
			go a.avatarLater(g.JID)
		}
	}
	emit("names", a.id, map[string]any{"names": names})
}

func (a *waAccount) historySync(e *events.HistorySync) {
	var chats []jChat
	for _, conv := range e.Data.GetConversations() {
		jid, err := types.ParseJID(conv.GetID())
		if err != nil || jid.Server == types.BroadcastServer {
			continue
		}
		pnJID, _ := types.ParseJID(conv.GetPnJID())
		jid = a.canon(jid, pnJID)
		var msgs []jMsg
		for _, hm := range conv.GetMessages() {
			evt, err := a.client.ParseWebMessage(jid, hm.GetMessage())
			if err != nil {
				continue
			}
			if m, ok := a.toMsg(evt); ok {
				// what the phone already knows about one of your own messages
				if st := hm.GetMessage().GetStatus(); m.Out {
					m.Dl = st >= waWeb.WebMessageInfo_DELIVERY_ACK
					m.Seen = st >= waWeb.WebMessageInfo_READ
					for _, r := range hm.GetMessage().GetUserReceipt() {
						if who, err := types.ParseJID(r.GetUserJID()); err == nil && !who.IsEmpty() && jid.Server == types.GroupServer {
							read := r.GetReadTimestamp()
							if read == 0 {
								read = r.GetPlayedTimestamp()
							}
							if d := r.GetReceiptTimestamp(); d > 0 || read > 0 {
								a.received([]string{m.ID}, who, types.EmptyJID, d*1000, read*1000)
							}
						}
						if t := r.GetReceiptTimestamp() * 1000; t > 0 && (m.DlAt == 0 || t < m.DlAt) {
							m.DlAt = t
						}
						if t := r.GetReadTimestamp() * 1000; t > 0 && (m.SeenAt == 0 || t < m.SeenAt) {
							m.SeenAt = t
						}
					}
				}
				for _, r := range hm.GetMessage().GetReactions() {
					if r.GetText() == "" {
						continue
					}
					one := jReact{E: r.GetText(), M: r.GetKey().GetFromMe()}
					if jid.Server == types.GroupServer && !one.M {
						if who, err := types.ParseJID(r.GetKey().GetParticipant()); err == nil && !who.IsEmpty() {
							one.W = a.senderName(who, types.EmptyJID, "")
						}
					}
					m.Reacts = append(m.Reacts, one)
				}
				if t := a.oldVotes(m.ID, jid, hm.GetMessage()); t != "" {
					m.Text = t
				}
				msgs = append(msgs, m)
			}
		}
		sort.Slice(msgs, func(i, j int) bool { return msgs[i].TS < msgs[j].TS })
		title := conv.GetName()
		if title == "" {
			title = conv.GetDisplayName()
		}
		if title == "" {
			title = a.chatName(jid, "", true)
		}
		ts := time.Unix(int64(conv.GetConversationTimestamp()), 0)
		c := jChat{ID: jid.String(), Title: title, Unread: int(conv.GetUnreadCount()), Group: jid.Server == types.GroupServer,
			Time: clock(ts), TS: ts.UnixMilli()}
		if conv.GetMuteEndTime() > uint64(time.Now().Unix()) {
			c.Muted = true
		}
		if len(msgs) > 0 {
			last := msgs[len(msgs)-1]
			c.Preview = preview(last)
			if c.Group && !last.Out && last.Sender != "" {
				c.Preview = last.Sender + ": " + c.Preview
			}
			if c.TS == 0 {
				c.TS = last.TS
				c.Time = clock(time.UnixMilli(last.TS))
			}
			emit("messages", a.id, map[string]any{"chat": c.ID, "msgs": msgs})
		} else if e.Data.GetSyncType() == waHistorySync.HistorySync_ON_DEMAND {
			// the phone has nothing older
			emit("older", a.id, map[string]any{"chat": c.ID, "n": 0})
			continue
		}
		chats = append(chats, c)
		a.avatarLater(jid)
	}
	if len(chats) > 0 {
		emit("chats", a.id, map[string]any{"chats": chats})
		go a.fetchAvatarsSeq(chatIDs(chats))
	}
}

func (a *waAccount) avatarLater(jid types.JID) {
	a.mu.Lock()
	if a.avatars[jid.String()] {
		a.mu.Unlock()
		return
	}
	a.avatars[jid.String()] = true
	a.mu.Unlock()
	go func() {
		time.Sleep(time.Duration(len(a.avatars)%20) * 300 * time.Millisecond)
		info, err := a.client.GetProfilePictureInfo(context.Background(), jid, &whatsmeow.GetProfilePictureParams{Preview: true})
		if err == nil && info != nil && info.URL != "" {
			emit("avatar", a.id, map[string]any{"chat": jid.String(), "url": info.URL})
		}
	}()
}

func textOf(m *waE2E.Message) (string, string) {
	if m == nil {
		return "", ""
	}
	if t := m.GetConversation(); t != "" {
		return t, ""
	}
	if x := m.GetExtendedTextMessage(); x != nil {
		q := ""
		if ci := x.GetContextInfo(); ci != nil && ci.GetQuotedMessage() != nil {
			q = quoteOf(ci.GetQuotedMessage())
		}
		return x.GetText(), q
	}
	return "", ""
}

func (a *waAccount) toMsg(e *events.Message) (jMsg, bool) {
	msg := e.Message
	// the moving part of a motion photo is not a message of its own
	if msg == nil || msg.GetProtocolMessage() != nil || msg.GetMessageContextInfo().GetMessageAssociation().GetAssociationType() == waE2E.MessageAssociation_MOTION_PHOTO {
		return jMsg{}, false
	}
	a.mu.Lock()
	if o, ok := a.oldest[e.Info.Chat.String()]; !ok || e.Info.Timestamp.Before(o.Timestamp) {
		a.oldest[e.Info.Chat.String()] = e.Info
	}
	a.mu.Unlock()
	if p := msg.GetPinInChatMessage(); p != nil {
		alt := types.EmptyJID
		if !e.Info.IsFromMe && !e.Info.IsGroup {
			alt = e.Info.SenderAlt
		}
		emit("pin", a.id, map[string]any{"chat": a.canon(e.Info.Chat, alt).String(), "id": p.GetKey().GetID(), "on": p.GetType() == waE2E.PinInChatMessage_PIN_FOR_ALL})
		return jMsg{}, false
	}
	if r := msg.GetReactionMessage(); r != nil {
		alt := types.EmptyJID
		if !e.Info.IsFromMe && !e.Info.IsGroup {
			alt = e.Info.SenderAlt
		}
		who := ""
		if e.Info.IsGroup && !e.Info.IsFromMe {
			who = a.senderName(e.Info.Sender, e.Info.SenderAlt, e.Info.PushName)
		}
		emit("reaction", a.id, map[string]any{"chat": a.canon(e.Info.Chat, alt).String(), "id": r.GetKey().GetID(), "emoji": r.GetText(),
			"who": who, "mine": e.Info.IsFromMe, "ts": e.Info.Timestamp.UnixMilli()})
		return jMsg{}, false
	}
	a.mu.Lock()
	a.senders[e.Info.ID] = e.Info.Sender
	if e.Info.ServerID != 0 {
		if a.serverIDs == nil {
			a.serverIDs = map[string]types.MessageServerID{}
		}
		a.serverIDs[e.Info.ID] = e.Info.ServerID
	}
	if !e.Info.IsFromMe {
		a.last[e.Info.Chat.String()] = [2]string{e.Info.ID, e.Info.Sender.String()}
	}
	a.mu.Unlock()
	a.keep(e.Info.ID, e.Info.Sender, msg, e.IsViewOnce || viewOnceFlag(msg))
	text, quote := textOf(msg)
	m := jMsg{ID: e.Info.ID, Out: e.Info.IsFromMe, Text: text, Quote: quote, Time: hm(e.Info.Timestamp), Date: dmy(e.Info.Timestamp), TS: e.Info.Timestamp.UnixMilli()}
	if e.Info.IsGroup && !e.Info.IsFromMe {
		a.learnGroup(e.Info.Chat)
		m.Sender = a.senderName(e.Info.Sender, e.Info.SenderAlt, e.Info.PushName)
		a.senderAvatarLater(e.Info.Sender, m.Sender)
	}
	key := "wa_" + safe(e.Info.ID)
	crowd := e.Info.Chat.Server == types.GroupServer || e.Info.Chat.Server == types.NewsletterServer
	switch {
	case msg.GetImageMessage() != nil:
		im := msg.GetImageMessage()
		m.Text = im.GetCaption()
		m.Media = []jMedia{{Type: "image", Src: "bm:" + key + ".jpg", W: int(im.GetWidth()), H: int(im.GetHeight())}}
		if im.GetContextInfo().GetPairedMediaType() == waE2E.ContextInfo_MOTION_PHOTO_PARENT {
			m.Media[0].Dur = liveMark
		}
		a.fetch(key+".jpg", im, im.GetJPEGThumbnail(), crowd)
	case msg.GetStickerMessage() != nil:
		st := msg.GetStickerMessage()
		m.Media = []jMedia{{Type: "sticker", Src: "bm:" + key + ".webp", W: int(st.GetWidth()), H: int(st.GetHeight())}}
		a.fetch(key+".webp", st, nil, crowd)
	case msg.GetVideoMessage() != nil:
		v := msg.GetVideoMessage()
		m.Text = v.GetCaption()
		m.Media = []jMedia{{Type: "video", Src: "bm:" + key + ".thumb.jpg", Dur: durStr(int(v.GetSeconds())), W: int(v.GetWidth()), H: int(v.GetHeight())}}
		if th := v.GetJPEGThumbnail(); len(th) > 0 {
			_ = os.WriteFile(mediaPath(key+".thumb.jpg"), th, 0o600)
		}
		if v.GetFileLength() < 100<<20 {
			a.fetch(key+".mp4", v, nil, crowd)
		}
	case msg.GetAudioMessage() != nil:
		au := msg.GetAudioMessage()
		m.Media = []jMedia{{Type: "audio", Src: "bm:" + key + ".ogg", Dur: durStr(int(au.GetSeconds()))}}
		a.fetch(key+".ogg", au, nil, crowd)
	case msg.GetDocumentMessage() != nil:
		d := msg.GetDocumentMessage()
		nm := d.GetFileName()
		ext := ".bin"
		if i := strings.LastIndex(nm, "."); i >= 0 && len(nm)-i <= 8 {
			ext = strings.ToLower(nm[i:])
		}
		if nm == "" {
			nm = "file" + ext
		}
		m.Text = d.GetCaption()
		m.Media = []jMedia{{Type: "file", Src: "bm:" + key + ext, Dur: nm + "|" + fileSize(int64(d.GetFileLength()))}}
		// first-page preview the sender's phone attached (PDFs, Office files)
		if t := d.GetJPEGThumbnail(); len(t) > 0 {
			if tp := mediaPath(key + ext + ".thumb.jpg"); func() bool { _, err := os.Stat(tp); return err != nil }() {
				_ = os.WriteFile(tp, t, 0o600)
			}
		}
		if d.GetFileLength() < 100<<20 {
			a.fetch(key+ext, d, nil, crowd)
		}
	case msg.GetLocationMessage() != nil:
		l := msg.GetLocationMessage()
		m.Text = fmt.Sprintf("Location https://maps.google.com/?q=%f,%f", l.GetDegreesLatitude(), l.GetDegreesLongitude())
	case msg.GetLiveLocationMessage() != nil:
		l := msg.GetLiveLocationMessage()
		m.Text = liveText(l.GetDegreesLatitude(), l.GetDegreesLongitude(), e.Info.Timestamp, 0)
	case msg.GetContactMessage() != nil:
		m.Text = "Contact: " + msg.GetContactMessage().GetDisplayName()
	case msg.GetEventMessage() != nil:
		m.Text = eventText(msg.GetEventMessage())
	case pollOf(msg) != nil:
		m.Text = a.learnPoll(e.Info, pollOf(msg))
	}
	a.context(&m, contextOf(msg))
	if !m.Out && e.Info.Chat.Server != types.NewsletterServer && (msg.GetConversation() != "" || contextOf(msg) != nil) {
		exp := int64(contextOf(msg).GetExpiration())
		m.Exp = &exp
	}
	if len(contextOf(msg).GetMentionedJID()) > 0 {
		a.learnGroup(e.Info.Chat)
	}
	a.nameAll(&m, contextOf(msg))
	if e.IsViewOnce || viewOnceFlag(msg) {
		m.VO = true
		if len(m.Media) == 0 && m.Text != "" {
			m.Text = "vo:text:" + m.Text // shown only when it is opened
		}
	}
	if m.VO && len(m.Media) > 0 {
		for _, md := range m.Media {
			n := strings.TrimPrefix(md.Src, "bm:")
			n = strings.TrimSuffix(n, ".thumb.jpg")
			if md.Type == "video" {
				n += ".mp4"
			} else if md.Type == "image" {
				n = strings.TrimSuffix(n, ".jpg") + ".jpg"
			}
			go a.downloadStored(n) // view-once media is always fetched right away
		}
	}
	if m.Text == "" && len(m.Media) == 0 {
		return m, false
	}
	return m, true
}

// fetch downloads media in the background; Kotlin re-renders on "media".
func (a *waAccount) fetch(name string, dl whatsmeow.DownloadableMessage, thumb []byte, group bool) {
	p := mediaPath(name)
	if _, err := os.Stat(p); err == nil {
		return
	}
	if len(thumb) > 0 {
		_ = os.WriteFile(lowMark(name), nil, 0o600)
		_ = os.WriteFile(p, thumb, 0o600)
	}
	if pm, ok := dl.(proto.Message); ok {
		if b, err := proto.Marshal(pm); err == nil {
			_ = os.WriteFile(p+".pb", b, 0o600)
		}
	}
	if !autoFor(name) || previewOnly(name, group) {
		return
	}
	go func() {
		var data []byte
		var err error
		// Retry with backoff: right after a message arrives the media server or the connection is often not ready yet.
		for i := 0; i < 4; i++ {
			if data, err = a.client.Download(context.Background(), dl); err == nil {
				break
			}
			time.Sleep(time.Duration(2<<i) * time.Second)
		}
		if err != nil {
			return
		}
		tmp := p + ".part"
		if os.WriteFile(tmp, data, 0o600) == nil {
			_ = os.Rename(tmp, p)
			_ = os.Remove(lowMark(name))
			emit("media", a.id, map[string]any{"key": name})
		}
	}()
}

func parseJID(chat string) (types.JID, error) { return types.ParseJID(chat) }

func (a *waAccount) sendText(chat, text, replyTo string) (string, error) {
	return a.sendReply(chat, text, jReply{ID: replyTo})
}

func (a *waAccount) sendReply(chat, text string, r jReply) (string, error) {
	if err := a.init(); err != nil {
		return "", err
	}
	jid, err := parseJID(chat)
	if err != nil {
		return "", err
	}
	wire, who := waTagged(a.id, chat, text)
	ci, quoted := a.quoteFor(jid, r)
	if ci != nil {
		ci.MentionedJID = who.GetMentionedJID()
		who = ci
	}
	msg := &waE2E.Message{Conversation: proto.String(text)}
	if who != nil {
		msg = &waE2E.Message{ExtendedTextMessage: &waE2E.ExtendedTextMessage{Text: proto.String(wire), ContextInfo: who}}
	}
	resp, err := a.client.SendMessage(context.Background(), jid, msg)
	if err != nil {
		return "", err
	}
	a.sentOut(resp.ID, msg, false)
	m := jMsg{ID: resp.ID, Out: true, Text: text, Quote: quoted, QID: ci.GetStanzaID(), Time: hm(resp.Timestamp), Date: dmy(resp.Timestamp), TS: resp.Timestamp.UnixMilli()}
	emit("message", a.id, map[string]any{"chat": chat, "msg": m})
	emit("chat", a.id, map[string]any{"chat": jChat{ID: chat, Preview: text, Time: clock(resp.Timestamp), TS: m.TS}})
	return resp.ID, nil
}

func (a *waAccount) sendMedia(chat, mime, name string, data []byte, caption string) (string, error) {
	return a.sendMediaVO(chat, mime, name, data, caption, false)
}

func (a *waAccount) sendMediaVO(chat, mime, name string, data []byte, caption string, viewOnce bool) (string, error) {
	return a.sendMediaCtx(context.Background(), chat, mime, name, data, caption, viewOnce)
}

func (a *waAccount) sendMediaCtx(ctx context.Context, chat, mime, name string, data []byte, caption string, viewOnce bool) (string, error) {
	if err := a.init(); err != nil {
		return "", err
	}
	jid, err := parseJID(chat)
	if err != nil {
		return "", err
	}
	var msg *waE2E.Message
	kind := "document"
	forceDoc := strings.HasPrefix(mime, "doc:")
	mime = strings.TrimPrefix(mime, "doc:")
	// an animation made from a GIF
	gif := strings.HasSuffix(mime, ";gif")
	mime = strings.TrimSuffix(mime, ";gif")
	switch {
	case forceDoc:
	case strings.HasPrefix(mime, "image/"):
		kind = "image"
	case strings.HasPrefix(mime, "video/"):
		kind = "video"
	case strings.HasPrefix(mime, "audio/"):
		kind = "audio"
	}
	var wave []byte
	voice := false // only a real Opus recording may go out as a voice message: WhatsApp calls anything else damaged
	if kind == "audio" {
		if wave = waveOf(caption); wave != nil {
			caption = ""
		}
		if v := voiceNote(data); v != nil {
			data, voice = v, true
		} else if len(data) > 8 && string(data[4:8]) == "ftyp" {
			mime = "audio/mp4" // recorded on an Android that cannot write Opus
		}
	}
	mt := map[string]whatsmeow.MediaType{"image": whatsmeow.MediaImage, "video": whatsmeow.MediaVideo, "audio": whatsmeow.MediaAudio, "document": whatsmeow.MediaDocument}[kind]
	channel := jid.Server == types.NewsletterServer
	// a motion photo goes as the still picture, and its moving part follows as a child of it
	var clip []byte
	if kind == "image" && !viewOnce && !channel {
		if at := motionStart(data); at > 0 {
			clip, data = data[at:], data[:at]
		}
	}
	upload := a.client.Upload
	if channel {
		upload = a.client.UploadNewsletter
	}
	up, err := upload(ctx, data, mt)
	if err != nil {
		return "", err
	}
	ln := proto.Uint64(uint64(len(data)))
	shown := caption
	caption, who := waTagged(a.id, chat, caption)
	ci, quoted := a.quoteFor(jid, replyIn(ctx))
	if ci != nil {
		ci.MentionedJID = who.GetMentionedJID()
		who = ci
	}
	wide, high, small := pictureOf(kind, data)
	if viewOnce {
		small = nil // nothing of it may be seen before it is opened
	}
	switch kind {
	case "image":
		msg = &waE2E.Message{ImageMessage: &waE2E.ImageMessage{ContextInfo: who, Caption: proto.String(caption), Mimetype: proto.String(mime), URL: &up.URL, DirectPath: &up.DirectPath,
			MediaKey: up.MediaKey, FileEncSHA256: up.FileEncSHA256, FileSHA256: up.FileSHA256, FileLength: ln, ViewOnce: proto.Bool(viewOnce), JPEGThumbnail: small}}
		if wide > 0 {
			msg.ImageMessage.Width, msg.ImageMessage.Height = proto.Uint32(uint32(wide)), proto.Uint32(uint32(high))
		}
	case "video":
		msg = &waE2E.Message{VideoMessage: &waE2E.VideoMessage{ContextInfo: who, Caption: proto.String(caption), Mimetype: proto.String(mime), URL: &up.URL, DirectPath: &up.DirectPath,
			MediaKey: up.MediaKey, FileEncSHA256: up.FileEncSHA256, FileSHA256: up.FileSHA256, FileLength: ln, ViewOnce: proto.Bool(viewOnce), GifPlayback: proto.Bool(gif)}}
	case "audio":
		ptt := voice
		am := &waE2E.AudioMessage{ContextInfo: who, Mimetype: proto.String(mime), PTT: proto.Bool(ptt), URL: &up.URL, DirectPath: &up.DirectPath,
			MediaKey: up.MediaKey, FileEncSHA256: up.FileEncSHA256, FileSHA256: up.FileSHA256, FileLength: ln}
		if ptt {
			// WhatsApp refuses to download a voice note without its exact opus mimetype and length
			am.Mimetype = proto.String("audio/ogg; codecs=opus")
			if sec := oggSeconds(data); sec > 0 {
				am.Seconds = proto.Uint32(sec)
			}
			if am.Waveform = wave; wave == nil {
				am.Waveform = fakeWaveform(data)
			}
		}
		msg = &waE2E.Message{AudioMessage: am}
		if viewOnce {
			am.ViewOnce = proto.Bool(true)
			msg = &waE2E.Message{ViewOnceMessageV2Extension: &waE2E.FutureProofMessage{Message: msg}}
		}
	default:
		msg = &waE2E.Message{DocumentMessage: &waE2E.DocumentMessage{ContextInfo: who, Caption: proto.String(caption), FileName: proto.String(name), Title: proto.String(name), Mimetype: proto.String(mime),
			URL: &up.URL, DirectPath: &up.DirectPath, MediaKey: up.MediaKey, FileEncSHA256: up.FileEncSHA256, FileSHA256: up.FileSHA256, FileLength: ln}}
	}
	// a photo or video is opened once only when it travels inside the view-once envelope; the flag alone is not enough
	if viewOnce && (kind == "image" || kind == "video") {
		msg = &waE2E.Message{ViewOnceMessageV2: &waE2E.FutureProofMessage{Message: msg}}
	}
	if !channel {
		at := proto.Int64(time.Now().Unix()) // without it an iPhone may take the file for one that is long gone
		for _, m := range []*waE2E.Message{msg, msg.GetViewOnceMessageV2().GetMessage(), msg.GetViewOnceMessageV2Extension().GetMessage()} {
			switch {
			case m.GetImageMessage() != nil:
				m.ImageMessage.MediaKeyTimestamp = at
			case m.GetVideoMessage() != nil:
				m.VideoMessage.MediaKeyTimestamp = at
			case m.GetAudioMessage() != nil:
				m.AudioMessage.MediaKeyTimestamp = at
			case m.GetDocumentMessage() != nil:
				m.DocumentMessage.MediaKeyTimestamp = at
			}
		}
	}
	if clip != nil {
		if msg.ImageMessage.ContextInfo == nil {
			msg.ImageMessage.ContextInfo = &waE2E.ContextInfo{}
		}
		msg.ImageMessage.ContextInfo.PairedMediaType = waE2E.ContextInfo_MOTION_PHOTO_PARENT.Enum()
	}
	var extra []whatsmeow.SendRequestExtra
	if channel {
		extra = []whatsmeow.SendRequestExtra{{MediaHandle: up.Handle}}
	}
	resp, err := a.client.SendMessage(ctx, jid, msg, extra...)
	if err != nil {
		return "", err
	}
	if clip != nil {
		fail(a.id, "motion photo", a.sendMotion(ctx, jid, resp.ID, clip))
	}
	key := "wa_" + safe(resp.ID)
	caption = shown
	once := viewOnce && (kind == "image" || kind == "video" || kind == "audio")
	a.sentOut(resp.ID, msg, once)
	m := jMsg{ID: resp.ID, Out: true, VO: once, Text: caption, Quote: quoted, QID: ci.GetStanzaID(), Time: hm(resp.Timestamp), Date: dmy(resp.Timestamp), TS: resp.Timestamp.UnixMilli()}
	ext := map[string]string{"image": ".jpg", "video": ".mp4", "audio": ".ogg"}[kind]
	if ext != "" {
		_ = os.WriteFile(mediaPath(key+ext), data, 0o600)
		m.Media = []jMedia{{Type: kind, Src: "bm:" + key + ext, W: wide, H: high}}
		if clip != nil {
			m.Media[0].Dur = liveMark
		}
	} else {
		dext := strings.ToLower(filepath.Ext(name))
		_ = os.WriteFile(mediaPath(key+dext), data, 0o600)
		m.Text = caption
		m.Media = []jMedia{{Type: "file", Src: "bm:" + key + dext, Dur: name + "|" + fileSize(int64(len(data)))}}
	}
	emit("message", a.id, map[string]any{"chat": chat, "msg": m})
	return resp.ID, nil
}

func (a *waAccount) markRead(chat string) {
	if !SendReadReceipts {
		return
	}
	if a.init() != nil {
		return
	}
	a.mu.Lock()
	l, ok := a.last[chat]
	a.mu.Unlock()
	jid, err := parseJID(chat)
	if !ok || err != nil {
		return
	}
	sender, _ := types.ParseJID(l[1])
	fail(a.id, "markRead", a.client.MarkRead(context.Background(), []types.MessageID{l[0]}, time.Now(), jid, sender))
}

func (a *waAccount) react(chat, msgID, emoji string) {
	if a.init() != nil {
		return
	}
	jid, err := parseJID(chat)
	if err != nil {
		return
	}
	if jid.Server == types.NewsletterServer {
		if n := a.channelServerID(msgID); n != 0 {
			fail(a.id, "react", a.client.NewsletterSendReaction(context.Background(), jid, n, emoji, ""))
		}
		return
	}
	sender, ok := a.senderOf(msgID)
	if !ok {
		sender = jid
	}
	_, err = a.client.SendMessage(context.Background(), jid, a.client.BuildReaction(jid, sender, msgID, emoji))
	fail(a.id, "react", err)
}

func (a *waAccount) history(chat string, limit int) {
	if a.init() != nil {
		return
	}
	if jid, err := parseJID(chat); err == nil && jid.Server == types.NewsletterServer {
		a.channelHistory(jid, max(30, min(limit, 100)))
		return
	}
	a.mu.Lock()
	o, ok := a.oldest[chat]
	a.mu.Unlock()
	if !ok {
		return
	}
	if limit <= 0 || limit > 50 {
		limit = 50
	}
	info := o
	_, err := a.client.SendPeerMessage(context.Background(), a.client.BuildHistorySyncRequest(&info, limit))
	fail(a.id, "history", err)
}

func (a *waAccount) deleteMsg(chat, msgID string) {
	if a.init() != nil {
		return
	}
	jid, err := parseJID(chat)
	if err != nil {
		return
	}
	_, err = a.client.SendMessage(context.Background(), jid, a.client.BuildRevoke(jid, types.EmptyJID, msgID))
	fail(a.id, "delete", err)
}

func (a *waAccount) editMsg(chat, msgID, text string) {
	if a.init() != nil {
		return
	}
	jid, err := parseJID(chat)
	if err != nil {
		return
	}
	m := &waE2E.Message{Conversation: proto.String(text)}
	if wire, who := waTagged(a.id, chat, text); who != nil {
		m = &waE2E.Message{ExtendedTextMessage: &waE2E.ExtendedTextMessage{Text: proto.String(wire), ContextInfo: who}}
	}
	_, err = a.client.SendMessage(context.Background(), jid, a.client.BuildEdit(jid, msgID, m))
	fail(a.id, "edit", err)
}

func (a *waAccount) logout() {
	if a.client != nil {
		_ = a.client.Logout(context.Background())
		a.client.Disconnect()
	}
	if a.db != nil {
		_ = a.db.Close()
	}
	_ = os.Remove(a.dbPath())
	mu.Lock()
	delete(wa, a.id)
	mu.Unlock()
	state(a.id, false, "Logged out", "")
}

func (a *waAccount) join(link string) (string, error) {
	if err := a.init(); err != nil {
		return "", err
	}
	if strings.Contains(link, waChannelLink) {
		return a.followChannel(link)
	}
	code := link
	if i := strings.LastIndex(link, "/"); i >= 0 {
		code = link[i+1:]
	}
	code = strings.TrimSpace(strings.SplitN(code, "?", 2)[0])
	jid, err := a.client.JoinGroupWithLink(context.Background(), code)
	if err != nil {
		return "", err
	}
	title := a.chatName(jid, "", true)
	emit("chat", a.id, map[string]any{"chat": jChat{ID: jid.String(), Title: title, Group: true, Time: clock(time.Now()), TS: time.Now().UnixMilli()}})
	a.avatarLater(jid)
	return jid.String(), nil
}

func chatIDs(cs []jChat) []string {
	out := make([]string, 0, len(cs))
	for _, c := range cs {
		out = append(out, c.ID)
	}
	return out
}

// fetchAvatarsSeq fetches profile pictures one by one (gently) for chats that have none yet.
func (a *waAccount) fetchAvatarsSeq(ids []string) {
	for _, id := range ids {
		if a.client == nil {
			return
		}
		jid, err := types.ParseJID(id)
		if err != nil || jid.Server == types.BroadcastServer {
			continue
		}
		a.mu.Lock()
		done := a.avatars[id]
		a.avatars[id] = true
		a.mu.Unlock()
		if done {
			continue
		}
		info, err := a.client.GetProfilePictureInfo(context.Background(), jid, &whatsmeow.GetProfilePictureParams{Preview: true})
		if err == nil && info != nil && info.URL != "" {
			emit("avatar", a.id, map[string]any{"chat": id, "url": info.URL})
		} else if err != nil && !errors.Is(err, whatsmeow.ErrProfilePictureNotSet) && !errors.Is(err, whatsmeow.ErrProfilePictureUnauthorized) {
			a.mu.Lock()
			delete(a.avatars, id) // transient failure: let a later pass retry
			a.mu.Unlock()
		}
		time.Sleep(350 * time.Millisecond)
	}
}

func (a *waAccount) leave(chat string) {
	if a.init() != nil {
		return
	}
	jid, err := parseJID(chat)
	if err != nil {
		return
	}
	if jid.Server == types.NewsletterServer {
		fail(a.id, "leave", a.client.UnfollowNewsletter(context.Background(), jid))
		return
	}
	fail(a.id, "leave", a.client.LeaveGroup(context.Background(), jid))
}

// downloadStored re-downloads media of a message from the stored message proto (manual "download" button).
func (a *waAccount) downloadStored(name string) {
	if a.init() != nil {
		return
	}
	p := mediaPath(name)
	b, err := os.ReadFile(p + ".pb")
	if err != nil {
		fail(a.id, "download", fmt.Errorf("no stored media info"))
		return
	}
	var dl whatsmeow.DownloadableMessage
	switch {
	case strings.HasSuffix(name, ".mp4"):
		m := &waE2E.VideoMessage{}
		if proto.Unmarshal(b, m) == nil {
			dl = m
		}
	case strings.HasSuffix(name, ".ogg"):
		m := &waE2E.AudioMessage{}
		if proto.Unmarshal(b, m) == nil {
			dl = m
		}
	case strings.HasSuffix(name, ".webp"):
		m := &waE2E.StickerMessage{}
		if proto.Unmarshal(b, m) == nil {
			dl = m
		}
	case strings.HasSuffix(name, ".jpg"):
		m := &waE2E.ImageMessage{}
		if proto.Unmarshal(b, m) == nil {
			dl = m
		}
	default:
		m := &waE2E.DocumentMessage{}
		if proto.Unmarshal(b, m) == nil {
			dl = m
		}
	}
	if dl == nil {
		return
	}
	ctx, done := stoppable(context.Background(), name)
	defer done()
	data, err := a.client.Download(ctx, dl)
	if ctx.Err() != nil {
		return
	}
	if err != nil {
		fail(a.id, "download", err)
		emit("status", a.id, map[string]any{"text": "Download failed (media expired?)"})
		return
	}
	tmp := p + ".part"
	if os.WriteFile(tmp, data, 0o600) == nil {
		_ = os.Rename(tmp, p)
		_ = os.Remove(lowMark(name))
		emit("media", a.id, map[string]any{"key": name})
	}
}

func (a *waAccount) createGroup(name, members string) (string, error) {
	if err := a.init(); err != nil {
		return "", err
	}
	var js []types.JID
	for _, m := range strings.Split(members, ",") {
		d := strings.Map(func(r rune) rune {
			if r >= '0' && r <= '9' {
				return r
			}
			return -1
		}, m)
		if d != "" {
			js = append(js, types.NewJID(d, types.DefaultUserServer))
		}
	}
	info, err := a.client.CreateGroup(context.Background(), whatsmeow.ReqCreateGroup{Name: name, Participants: js})
	if err != nil {
		return "", err
	}
	emit("chat", a.id, map[string]any{"chat": jChat{ID: info.JID.String(), Title: name, Group: true, Time: clock(time.Now()), TS: time.Now().UnixMilli()}})
	return info.JID.String(), nil
}

func (a *waAccount) chatOpen(chat string, on bool) {
	if a.init() != nil || a.client == nil || !a.client.IsLoggedIn() {
		return
	}
	jid, err := parseJID(chat)
	if err != nil {
		return
	}
	ctx := context.Background()
	if on {
		a.online(ctx)
		if jid.Server != types.GroupServer {
			_ = a.client.SubscribePresence(ctx, jid)
			// WhatsApp answers for the other address of the person in newer accounts
			if jid.Server == types.DefaultUserServer && a.client.Store.LIDs != nil {
				if lid, e := a.client.Store.LIDs.GetLIDForPN(ctx, jid); e == nil && !lid.IsEmpty() {
					_ = a.client.SubscribePresence(ctx, lid)
				}
			}
		}
	} else {
		// back to offline so the phone keeps getting its own notifications
		if len(watched(a.id)) > 0 {
			return
		}
		_ = a.client.SendPresence(ctx, types.PresenceUnavailable)
	}
}

// viewOnceFlag catches view-once media that arrives without the wrapper (flag on the media itself).
func viewOnceFlag(m *waE2E.Message) bool {
	if m == nil {
		return false
	}
	return m.GetImageMessage().GetViewOnce() || m.GetVideoMessage().GetViewOnce() || m.GetAudioMessage().GetViewOnce() || m.GetExtendedTextMessage().GetViewOnce()
}

func (a *waAccount) typing(chat string, on bool) {
	if a.init() != nil {
		return
	}
	jid, err := parseJID(chat)
	if err != nil {
		return
	}
	st := types.ChatPresencePaused
	if on {
		st = types.ChatPresenceComposing
	}
	_ = a.client.SendChatPresence(context.Background(), jid, st, types.ChatPresenceMediaText)
}

var liveIDs = map[string]string{}

// sendLocation sends a static location, or starts/updates a live location (same message id, rising sequence).
func (a *waAccount) sendLocation(chat string, lat, lng float64, live bool, seq int64, period int) error {
	if err := a.init(); err != nil {
		return err
	}
	jid, err := parseJID(chat)
	if err != nil {
		return err
	}
	if !live {
		resp, err := a.client.SendMessage(context.Background(), jid, &waE2E.Message{LocationMessage: &waE2E.LocationMessage{
			DegreesLatitude: proto.Float64(lat), DegreesLongitude: proto.Float64(lng)}})
		if err == nil {
			a.sent(chat, resp, fmt.Sprintf("Location https://maps.google.com/?q=%f,%f", lat, lng))
		}
		return err
	}
	lm := &waE2E.Message{LiveLocationMessage: &waE2E.LiveLocationMessage{
		DegreesLatitude: proto.Float64(lat), DegreesLongitude: proto.Float64(lng), SequenceNumber: proto.Int64(seq)}}
	extra := whatsmeow.SendRequestExtra{}
	a.mu.Lock()
	id := liveIDs[chat]
	a.mu.Unlock()
	if seq > 1 && id != "" {
		extra.ID = types.MessageID(id)
	}
	resp, err := a.client.SendMessage(context.Background(), jid, lm, extra)
	if err == nil && seq <= 1 {
		a.mu.Lock()
		liveIDs[chat] = string(resp.ID)
		a.liveFrom = resp.Timestamp
		a.mu.Unlock()
	}
	if err == nil {
		// every update is the same message, so it moves in place; it keeps the time it was first sent
		first := a.liveFrom
		m := jMsg{ID: resp.ID, Out: true, Text: liveText(lat, lng, resp.Timestamp, period), Time: hm(first), Date: dmy(first), TS: first.UnixMilli()}
		emit("message", a.id, map[string]any{"chat": chat, "msg": m})
	}
	return err
}

// groupDetails returns the description and participant list of a group as JSON.
func (a *waAccount) groupDetails(chat string) string {
	if a.init() != nil {
		return "{}"
	}
	jid, err := parseJID(chat)
	if err != nil || jid.Server != types.GroupServer {
		return "{}"
	}
	gi, err := a.client.GetGroupInfo(context.Background(), jid)
	if err != nil {
		return "{}"
	}
	type part struct {
		Name  string `json:"name"`
		Phone string `json:"phone"`
		Admin bool   `json:"admin"`
	}
	out := struct {
		Description string `json:"description"`
		People      []part `json:"people"`
	}{Description: gi.Topic}
	for _, p := range gi.Participants {
		name := a.senderName(p.JID, p.PhoneNumber, "")
		phone := p.PhoneNumber.User
		if phone == "" && p.JID.Server == types.DefaultUserServer {
			phone = p.JID.User
		}
		out.People = append(out.People, part{Name: name, Phone: phone, Admin: p.IsAdmin || p.IsSuperAdmin})
	}
	b, _ := json.Marshal(out)
	return string(b)
}

// sendSticker sends a 512x512 webp as a real WhatsApp sticker.
func (a *waAccount) sendSticker(chat string, data []byte) (string, error) {
	if err := a.init(); err != nil {
		return "", err
	}
	jid, err := parseJID(chat)
	if err != nil {
		return "", err
	}
	ctx := context.Background()
	up, err := a.client.Upload(ctx, data, whatsmeow.MediaImage)
	if err != nil {
		return "", err
	}
	msg := &waE2E.Message{StickerMessage: &waE2E.StickerMessage{Mimetype: proto.String("image/webp"), URL: &up.URL, DirectPath: &up.DirectPath,
		MediaKey: up.MediaKey, FileEncSHA256: up.FileEncSHA256, FileSHA256: up.FileSHA256, FileLength: proto.Uint64(uint64(len(data))),
		Width: proto.Uint32(512), Height: proto.Uint32(512), IsAnimated: proto.Bool(bytes.Contains(data[:min(len(data), 64)], []byte("ANIM")))}}
	resp, err := a.client.SendMessage(ctx, jid, msg)
	if err != nil {
		return "", err
	}
	key := "wa_" + safe(resp.ID) + ".webp"
	_ = os.WriteFile(mediaPath(key), data, 0o600)
	m := jMsg{ID: resp.ID, Out: true, Time: hm(resp.Timestamp), Date: dmy(resp.Timestamp), TS: resp.Timestamp.UnixMilli(), Media: []jMedia{{Type: "sticker", Src: "bm:" + key, W: 512, H: 512}}}
	emit("message", a.id, map[string]any{"chat": chat, "msg": m})
	emit("chat", a.id, map[string]any{"chat": jChat{ID: chat, Preview: "Sticker", Time: clock(resp.Timestamp), TS: m.TS}})
	return resp.ID, nil
}

// senderAvatarLater fetches a group member's profile photo once and tells Kotlin which name it belongs to.
func (a *waAccount) senderAvatarLater(jid types.JID, name string) {
	if jid.IsEmpty() || name == "" {
		return
	}
	k := "s:" + jid.String()
	a.mu.Lock()
	if a.avatars[k] {
		a.mu.Unlock()
		return
	}
	a.avatars[k] = true
	a.mu.Unlock()
	go func() {
		time.Sleep(time.Duration(len(k)%10) * 200 * time.Millisecond)
		info, err := a.client.GetProfilePictureInfo(context.Background(), jid, &whatsmeow.GetProfilePictureParams{Preview: true})
		if err == nil && info != nil && info.URL != "" {
			emit("senderAvatar", a.id, map[string]any{"name": name, "url": info.URL})
		}
	}()
}

// communities lists WhatsApp communities with their linked group JIDs.
func (a *waAccount) communities() string {
	if a.init() != nil {
		return "[]"
	}
	gs, err := a.client.GetJoinedGroups(context.Background())
	if err != nil {
		return "[]"
	}
	type comm struct {
		ID     string   `json:"id"`
		Name   string   `json:"name"`
		Groups []string `json:"groups"`
	}
	by := map[string]*comm{}
	for _, g := range gs {
		if g.IsParent {
			c := by[g.JID.String()]
			if c == nil {
				c = &comm{ID: g.JID.String()}
				by[g.JID.String()] = c
			}
			c.Name = g.Name
		}
		if !g.LinkedParentJID.IsEmpty() {
			p := g.LinkedParentJID.String()
			c := by[p]
			if c == nil {
				c = &comm{ID: p}
				by[p] = c
			}
			c.Groups = append(c.Groups, g.JID.String())
		}
	}
	out := []comm{}
	for _, c := range by {
		out = append(out, *c)
	}
	b, _ := json.Marshal(out)
	return string(b)
}

// oggSeconds reads the duration of an Ogg/Opus file from the last page's granule position (48 kHz).
func oggSeconds(b []byte) uint32 {
	i := bytes.LastIndex(b, []byte("OggS"))
	if i < 0 || i+14 > len(b) {
		return 0
	}
	g := binary.LittleEndian.Uint64(b[i+6 : i+14])
	if g == 0 || g > 1<<40 {
		return 0
	}
	s := uint32((g + 47999) / 48000)
	if s == 0 {
		s = 1
	}
	return s
}

// fakeWaveform builds the 64-sample bar graph WhatsApp draws, from the byte energy of the file.
func fakeWaveform(b []byte) []byte {
	w := make([]byte, 64)
	if len(b) < 64 {
		return w
	}
	step := len(b) / 64
	for i := range w {
		var sum int
		for _, c := range b[i*step : (i+1)*step] {
			sum += int(c)
		}
		v := sum / step
		w[i] = byte(20 + (v*60)/255)
	}
	return w
}

// sharpen fetches a waiting picture beside its tiny preview, so that the preview can be shown clearly. The file
// keeps counting as not loaded; a tap only moves it into place.
func (a *waAccount) sharpen(name string) {
	p := mediaPath(name)
	if _, err := os.Stat(lowMark(name)); err != nil || !strings.HasSuffix(name, ".jpg") {
		return
	}
	if _, err := os.Stat(p + ".full"); err == nil || a.init() != nil {
		return
	}
	b, err := os.ReadFile(p + ".pb")
	m := &waE2E.ImageMessage{}
	if err != nil || proto.Unmarshal(b, m) != nil {
		return
	}
	data, err := a.client.Download(context.Background(), m)
	if err != nil {
		return
	}
	if os.WriteFile(p+".full.part", data, 0o600) == nil && os.Rename(p+".full.part", p+".full") == nil {
		emit("media", a.id, map[string]any{"key": name})
	}
}

// setMyName changes the name other people see for this account, as the phone's profile page does.
func (a *waAccount) setMyName(name string) error {
	if err := a.init(); err != nil {
		return err
	}
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	if err := a.client.SendAppState(ctx, appstate.BuildSettingPushName(name)); err != nil {
		return err
	}
	a.client.Store.PushName = name
	if err := a.client.Store.Save(ctx); err != nil {
		return err
	}
	a.online(ctx)
	return nil
}
