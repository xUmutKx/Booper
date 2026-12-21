package mobile

import (
	"bytes"
	"context"
	"database/sql"
	"encoding/binary"
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"sync"
	"time"

	"go.mau.fi/whatsmeow"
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
	learned map[string]bool
	oldest  map[string]types.MessageInfo // chat -> oldest message seen (anchor for on-demand history)
	texts   map[string]string            // msgID -> short text (to quote it when replying)
	topics  map[string]string            // group -> description (from group events / joined-group list)
}

func waEnsure(acc string) *waAccount {
	mu.Lock()
	defer mu.Unlock()
	if a, ok := wa[acc]; ok {
		return a
	}
	a := &waAccount{id: acc, senders: map[string]types.JID{}, last: map[string][2]string{}, avatars: map[string]bool{}, lidPN: map[string]types.JID{}, lidName: map[string]string{}, learned: map[string]bool{}, oldest: map[string]types.MessageInfo{}, texts: map[string]string{}, topics: map[string]string{}}
	wa[acc] = a
	return a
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
	device, err := container.GetFirstDevice(ctx)
	if err != nil {
		return err
	}
	a.db = db
	a.client = whatsmeow.NewClient(device, nil)
	a.client.EnableAutoReconnect = true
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

func (a *waAccount) handle(evt any) {
	switch e := evt.(type) {
	case *events.Connected:
		name := a.client.Store.PushName
		state(a.id, true, "Connected", name)
		go a.contactsToChats()
	case *events.PairSuccess:
		state(a.id, true, "Syncing chats…", e.BusinessName)
	case *events.LoggedOut:
		state(a.id, false, "Logged out from phone", "")
	case *events.Disconnected:
		emit("status", a.id, map[string]any{"text": "Reconnecting…"})
	case *events.StreamReplaced:
		state(a.id, false, "Session replaced by another client", "")
	case *events.HistorySync:
		a.historySync(e)
	case *events.Message:
		m, ok := a.toMsgX(e, true)
		if !ok {
			return
		}
		chat := a.normChat(e.Info).String()
		emit("message", a.id, map[string]any{"chat": chat, "msg": m})
		c := jChat{ID: chat, Title: a.chatName(a.normChat(e.Info), e.Info.PushName, e.Info.IsFromMe), Preview: a.senderPrefix(e, preview(m)),
			Time: clock(e.Info.Timestamp), Group: e.Info.IsGroup, TS: e.Info.Timestamp.UnixMilli()}
		if !e.Info.IsFromMe {
			c.Unread = -1 // Kotlin: increment
		}
		emit("chat", a.id, map[string]any{"chat": c})
		a.avatarLater(a.normChat(e.Info))
	case *events.GroupInfo:
		if e.Topic != nil {
			a.mu.Lock()
			a.topics[e.JID.User] = e.Topic.Topic
			a.mu.Unlock()
		}
	case *events.ChatPresence:
		emit("typing", a.id, map[string]any{"chat": a.pnChat(e.Chat).String(), "on": e.State == types.ChatPresenceComposing})
	case *events.Receipt:
		switch e.Type {
		case types.ReceiptTypeRead, types.ReceiptTypeReadSelf:
			emit("receipt", a.id, map[string]any{"chat": a.pnChat(e.Chat).String(), "ids": e.MessageIDs, "self": e.Type == types.ReceiptTypeReadSelf, "level": "read"})
		case types.ReceiptTypeDelivered:
			emit("receipt", a.id, map[string]any{"chat": a.pnChat(e.Chat).String(), "ids": e.MessageIDs, "self": false, "level": "delivered"})
		}
	case *events.UndecryptableMessage:
		if e.IsUnavailable && !e.Info.IsFromMe {
			// ask the phone to hand over the content (this is how view-once reaches linked devices)
			go func(info types.MessageInfo) {
				_, err := a.client.SendPeerMessage(context.Background(), a.client.BuildUnavailableMessageRequest(info.Chat, info.Sender, info.ID))
				fail(a.id, "unavailable", err)
			}(e.Info)
		}
		if e.IsUnavailable && e.UnavailableType == events.UnavailableTypeViewOnce && !e.Info.IsFromMe {
			chat := a.normChat(e.Info).String()
			m := jMsg{ID: e.Info.ID, Text: "vo:pending", VO: true, Time: hm(e.Info.Timestamp), Date: dmy(e.Info.Timestamp), TS: e.Info.Timestamp.UnixMilli()}
			emit("message", a.id, map[string]any{"chat": chat, "msg": m})
		}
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
	if jid.Server == types.GroupServer {
		if info, err := a.client.GetGroupInfo(ctx, jid); err == nil && info.Name != "" {
			a.learnParticipants(info)
			return info.Name
		}
		return jid.User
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
		raw, err := types.ParseJID(conv.GetID())
		if err != nil || raw.Server == types.BroadcastServer {
			continue
		}
		jid := a.pnChat(raw)
		if jid != raw {
			emit("lidmap", a.id, map[string]any{"lid": raw.String(), "pn": jid.String()})
		}
		var msgs []jMsg
		for _, hm := range conv.GetMessages() {
			evt, err := a.client.ParseWebMessage(raw, hm.GetMessage())
			if err != nil {
				continue
			}
			if m, ok := a.toMsgX(evt, false); ok {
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
		}
		chats = append(chats, c)
		a.avatarLater(jid)
	}
	// older messages asked for while scrolling up must not rewrite the chat row with an old preview/time
	if len(chats) > 0 && e.Data.GetSyncType() != waHistorySync.HistorySync_ON_DEMAND {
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
			q = quotedText(ci.GetQuotedMessage())
		}
		return x.GetText(), q
	}
	return "", ""
}

// quotedText is a one-line summary of a quoted message (text, or the media kind with its caption).
func quotedText(q *waE2E.Message) string {
	if q == nil {
		return ""
	}
	if t, _ := textOf(q); t != "" {
		return t
	}
	switch {
	case q.GetImageMessage() != nil:
		return strings.TrimSpace("📷 " + q.GetImageMessage().GetCaption())
	case q.GetVideoMessage() != nil:
		return strings.TrimSpace("🎬 " + q.GetVideoMessage().GetCaption())
	case q.GetAudioMessage() != nil:
		return "🎤 Voice message"
	case q.GetStickerMessage() != nil:
		return "🏷 Sticker"
	case q.GetDocumentMessage() != nil:
		return "📄 " + q.GetDocumentMessage().GetFileName()
	case q.GetLocationMessage() != nil || q.GetLiveLocationMessage() != nil:
		return "📍 Location"
	case q.GetContactMessage() != nil:
		return "👤 " + q.GetContactMessage().GetDisplayName()
	case q.GetPollCreationMessage() != nil:
		return "📊 " + q.GetPollCreationMessage().GetName()
	case q.GetPollCreationMessageV3() != nil:
		return "📊 " + q.GetPollCreationMessageV3().GetName()
	}
	return "…"
}

// contextOf returns the reply context of any message type.
func contextOf(m *waE2E.Message) *waE2E.ContextInfo {
	switch {
	case m.GetExtendedTextMessage() != nil:
		return m.GetExtendedTextMessage().GetContextInfo()
	case m.GetImageMessage() != nil:
		return m.GetImageMessage().GetContextInfo()
	case m.GetVideoMessage() != nil:
		return m.GetVideoMessage().GetContextInfo()
	case m.GetAudioMessage() != nil:
		return m.GetAudioMessage().GetContextInfo()
	case m.GetStickerMessage() != nil:
		return m.GetStickerMessage().GetContextInfo()
	case m.GetDocumentMessage() != nil:
		return m.GetDocumentMessage().GetContextInfo()
	}
	return nil
}

// pnChat maps a direct chat addressed by WhatsApp's hidden LID to the contact's phone-number chat,
// so the same person never shows up as two chats.
func (a *waAccount) pnChat(j types.JID) types.JID {
	if j.Server != types.HiddenUserServer || a.client == nil {
		return j
	}
	a.mu.Lock()
	pn, ok := a.lidPN[j.User]
	a.mu.Unlock()
	if ok && !pn.IsEmpty() {
		return types.NewJID(pn.User, types.DefaultUserServer)
	}
	if a.client.Store.LIDs != nil {
		if p, err := a.client.Store.LIDs.GetPNForLID(context.Background(), j); err == nil && !p.IsEmpty() {
			a.mu.Lock()
			a.lidPN[j.User] = p
			a.mu.Unlock()
			return types.NewJID(p.User, types.DefaultUserServer)
		}
	}
	return j
}

// normChat is the chat a message belongs to in the UI (LID direct chats folded into the phone-number chat).
func (a *waAccount) normChat(info types.MessageInfo) types.JID {
	c := info.Chat
	if c.Server != types.HiddenUserServer {
		return c
	}
	alt := info.SenderAlt
	if info.IsFromMe {
		alt = info.RecipientAlt
	}
	if alt.Server == types.DefaultUserServer && alt.User != "" {
		out := types.NewJID(alt.User, types.DefaultUserServer)
		a.mu.Lock()
		old, known := a.lidPN[c.User]
		a.lidPN[c.User] = out
		a.mu.Unlock()
		if !known || old.User != out.User {
			emit("lidmap", a.id, map[string]any{"lid": c.String(), "pn": out.String()})
		}
		return out
	}
	a.mu.Lock()
	_, known := a.lidPN[c.User]
	a.mu.Unlock()
	out := a.pnChat(c)
	if out != c && !known {
		emit("lidmap", a.id, map[string]any{"lid": c.String(), "pn": out.String()})
	}
	return out
}

func (a *waAccount) selfUser() string {
	if a.client != nil && a.client.Store.ID != nil {
		return a.client.Store.ID.User
	}
	return ""
}

func (a *waAccount) toMsg(e *events.Message) (jMsg, bool) { return a.toMsgX(e, true) }

// toMsgX converts a WhatsApp message; live=false for history sync (media is never downloaded automatically then).
// viewOnceFlag catches view-once media that arrives without the wrapper (flag on the media itself).
func viewOnceFlag(m *waE2E.Message) bool {
	if m == nil {
		return false
	}
	return m.GetImageMessage().GetViewOnce() || m.GetVideoMessage().GetViewOnce() || m.GetAudioMessage().GetViewOnce() ||
		m.GetViewOnceMessage() != nil || m.GetViewOnceMessageV2() != nil || m.GetViewOnceMessageV2Extension() != nil
}

func (a *waAccount) toMsgX(e *events.Message, live bool) (jMsg, bool) {
	msg := e.Message
	if msg == nil || msg.GetProtocolMessage() != nil {
		return jMsg{}, false
	}
	chatKey := a.normChat(e.Info).String()
	a.mu.Lock()
	if o, ok := a.oldest[chatKey]; !ok || e.Info.Timestamp.Before(o.Timestamp) {
		a.oldest[chatKey] = e.Info
	}
	a.mu.Unlock()
	if r := msg.GetReactionMessage(); r != nil {
		emit("reaction", a.id, map[string]any{"chat": chatKey, "id": r.GetKey().GetID(), "emoji": r.GetText()})
		return jMsg{}, false
	}
	a.mu.Lock()
	a.senders[e.Info.ID] = e.Info.Sender
	if !e.Info.IsFromMe {
		a.last[chatKey] = [2]string{e.Info.ID, e.Info.Sender.String()}
	}
	a.mu.Unlock()
	text, quote := textOf(msg)
	m := jMsg{ID: e.Info.ID, Out: e.Info.IsFromMe, Text: text, Quote: quote, Time: hm(e.Info.Timestamp), Date: dmy(e.Info.Timestamp), TS: e.Info.Timestamp.UnixMilli()}
	if ci := contextOf(msg); ci != nil && ci.GetQuotedMessage() != nil {
		if m.Quote == "" {
			m.Quote = quotedText(ci.GetQuotedMessage())
		}
		m.QuoteID = ci.GetStanzaID()
		if p := ci.GetParticipant(); p != "" {
			if pj, err := types.ParseJID(p); err == nil {
				self := a.selfUser()
				lid := ""
				if a.client != nil {
					lid = a.client.Store.LID.User
				}
				if pj.User == self || (lid != "" && pj.User == lid) {
					m.QuoteFrom = "me"
				} else {
					m.QuoteFrom = a.senderName(pj, types.EmptyJID, "")
				}
			}
		}
	}
	a.mu.Lock()
	if len(a.texts) > 20000 {
		a.texts = map[string]string{}
	}
	if t := strings.TrimSpace(m.Text); t != "" {
		a.texts[e.Info.ID] = t
	}
	a.mu.Unlock()
	if e.Info.IsGroup && !e.Info.IsFromMe {
		a.learnGroup(e.Info.Chat)
		m.Sender = a.senderName(e.Info.Sender, e.Info.SenderAlt, e.Info.PushName)
		a.senderAvatarLater(e.Info.Sender, m.Sender)
	}
	// media of old (history) messages is never fetched on its own: only the preview, the rest on tap
	auto := live && time.Since(e.Info.Timestamp) < 48*time.Hour && chatAuto(a.id, chatKey)
	force := live && chatForced(a.id, chatKey)
	ok := func(n string) bool { return force || (auto && autoFor(n)) }
	key := "wa_" + safe(e.Info.ID)
	switch {
	case msg.GetImageMessage() != nil:
		im := msg.GetImageMessage()
		m.Text = im.GetCaption()
		m.Media = []jMedia{{Type: "image", Src: "bm:" + key + ".jpg", W: int(im.GetWidth()), H: int(im.GetHeight())}}
		a.fetchA(key+".jpg", im, im.GetJPEGThumbnail(), ok(".jpg"))
	case msg.GetStickerMessage() != nil:
		st := msg.GetStickerMessage()
		m.Media = []jMedia{{Type: "sticker", Src: "bm:" + key + ".webp", W: int(st.GetWidth()), H: int(st.GetHeight())}}
		a.fetchA(key+".webp", st, nil, live || ok(".webp"))
	case msg.GetVideoMessage() != nil:
		v := msg.GetVideoMessage()
		m.Text = v.GetCaption()
		m.Media = []jMedia{{Type: "video", Src: "bm:" + key + ".thumb.jpg", Dur: durStr(int(v.GetSeconds())), W: int(v.GetWidth()), H: int(v.GetHeight())}}
		if th := v.GetJPEGThumbnail(); len(th) > 0 {
			_ = os.WriteFile(mediaPath(key+".thumb.jpg"), th, 0o600)
		}
		if v.GetFileLength() < 100<<20 {
			a.fetchA(key+".mp4", v, nil, ok(".mp4"))
		}
	case msg.GetAudioMessage() != nil:
		au := msg.GetAudioMessage()
		m.Media = []jMedia{{Type: "audio", Src: "bm:" + key + ".ogg", Dur: durStr(int(au.GetSeconds()))}}
		a.fetchA(key+".ogg", au, nil, ok(".ogg"))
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
			tp := mediaPath(key + ext + ".thumb.jpg")
			if _, err := os.Stat(tp); err != nil {
				_ = os.WriteFile(tp, t, 0o600)
			}
		}
		if d.GetFileLength() < 100<<20 {
			a.fetchA(key+ext, d, nil, ok(ext))
		}
	case msg.GetLocationMessage() != nil:
		l := msg.GetLocationMessage()
		m.Text = fmt.Sprintf("📍 https://maps.google.com/?q=%f,%f", l.GetDegreesLatitude(), l.GetDegreesLongitude())
	case msg.GetLiveLocationMessage() != nil:
		l := msg.GetLiveLocationMessage()
		m.Text = fmt.Sprintf("📍 Live location https://maps.google.com/?q=%f,%f", l.GetDegreesLatitude(), l.GetDegreesLongitude())
	case msg.GetContactMessage() != nil:
		m.Text = "👤 " + msg.GetContactMessage().GetDisplayName()
	case msg.GetPollCreationMessage() != nil || msg.GetPollCreationMessageV3() != nil:
		p := msg.GetPollCreationMessage()
		if p == nil {
			p = msg.GetPollCreationMessageV3()
		}
		var b strings.Builder
		b.WriteString("📊 " + p.GetName())
		for _, o := range p.GetOptions() {
			b.WriteString("\n○ " + o.GetOptionName())
		}
		if p.GetSelectableOptionsCount() > 1 {
			b.WriteString("\n(multiple choice)")
		}
		m.Text = b.String()
	}
	if e.IsViewOnce || viewOnceFlag(msg) {
		m.VO = true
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
func (a *waAccount) fetch(name string, dl whatsmeow.DownloadableMessage, thumb []byte) {
	a.fetchA(name, dl, thumb, autoFor(name))
}

// fetchA stores the preview and the download info; the full file is only downloaded when allowed (auto) or on tap.
// "<file>.tonly" marks a file that is only the small preview.
func (a *waAccount) fetchA(name string, dl whatsmeow.DownloadableMessage, thumb []byte, auto bool) {
	p := mediaPath(name)
	if _, err := os.Stat(p); err == nil {
		if _, e2 := os.Stat(p + ".tonly"); e2 != nil || !auto {
			return
		}
	}
	if len(thumb) > 0 {
		if _, err := os.Stat(p); err != nil {
			_ = os.WriteFile(p, thumb, 0o600)
			_ = os.WriteFile(p+".tonly", nil, 0o600)
		}
	}
	if pm, ok := dl.(proto.Message); ok {
		if b, err := proto.Marshal(pm); err == nil {
			_ = os.WriteFile(p+".pb", b, 0o600)
		}
	}
	if !auto {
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
			_ = os.Remove(p + ".tonly")
			emit("media", a.id, map[string]any{"key": name})
		}
	}()
}

func parseJID(chat string) (types.JID, error) { return types.ParseJID(chat) }

func (a *waAccount) sendText(chat, text, replyTo string) (string, error) {
	if err := a.init(); err != nil {
		return "", err
	}
	jid, err := parseJID(chat)
	if err != nil {
		return "", err
	}
	msg := &waE2E.Message{Conversation: proto.String(text)}
	quote := ""
	if replyTo != "" {
		a.mu.Lock()
		sender := a.senders[replyTo]
		quote = a.texts[replyTo]
		a.mu.Unlock()
		if sender.IsEmpty() {
			if jid.Server == types.GroupServer {
				sender = types.EmptyJID
			} else {
				sender = jid
			}
		}
		ci := &waE2E.ContextInfo{StanzaID: proto.String(replyTo), QuotedMessage: &waE2E.Message{Conversation: proto.String(quote)}}
		if !sender.IsEmpty() {
			ci.Participant = proto.String(sender.ToNonAD().String())
		}
		msg = &waE2E.Message{ExtendedTextMessage: &waE2E.ExtendedTextMessage{Text: proto.String(text), ContextInfo: ci}}
	}
	if err := a.ready(); err != nil {
		return "", err
	}
	resp, err := a.client.SendMessage(context.Background(), jid, msg)
	if err != nil {
		// one retry after a reconnect: a half-dead socket is the usual reason a message "doesn't go"
		a.client.Disconnect()
		if e2 := a.ready(); e2 != nil {
			return "", err
		}
		if resp, err = a.client.SendMessage(context.Background(), jid, msg); err != nil {
			return "", err
		}
	}
	a.mu.Lock()
	a.texts[resp.ID] = text
	a.mu.Unlock()
	m := jMsg{ID: resp.ID, Out: true, Text: text, Quote: quote, QuoteID: replyTo, Time: hm(resp.Timestamp), Date: dmy(resp.Timestamp), TS: resp.Timestamp.UnixMilli()}
	emit("message", a.id, map[string]any{"chat": chat, "msg": m})
	emit("chat", a.id, map[string]any{"chat": jChat{ID: chat, Preview: text, Time: clock(resp.Timestamp), TS: m.TS}})
	return resp.ID, nil
}

func (a *waAccount) sendMedia(chat, mime, name string, data []byte, caption string) (string, error) {
	return a.sendMediaVO(chat, mime, name, data, caption, false)
}

func (a *waAccount) sendMediaVO(chat, mime, name string, data []byte, caption string, viewOnce bool) (string, error) {
	return a.sendMediaFull(chat, mime, name, data, caption, viewOnce, nil)
}

// ready makes sure the socket is connected and logged in before sending (waits up to 15 s).
func (a *waAccount) ready() error {
	if err := a.init(); err != nil {
		return err
	}
	if a.client.Store.ID == nil {
		return fmt.Errorf("WhatsApp is not linked")
	}
	if !a.client.IsConnected() {
		if err := a.client.Connect(); err != nil && !errors.Is(err, whatsmeow.ErrAlreadyConnected) {
			return err
		}
	}
	for i := 0; i < 30 && !a.client.IsLoggedIn(); i++ {
		time.Sleep(500 * time.Millisecond)
	}
	if !a.client.IsLoggedIn() {
		return fmt.Errorf("WhatsApp is not connected")
	}
	return nil
}

// voiceMeta: what WhatsApp shows on a voice note (64-step waveform 0..100, length in seconds).
type voiceMeta struct {
	wave []byte
	secs uint32
}

// oggSeconds reads an Ogg Opus file's length from the last page's granule position (48 kHz).
func oggSeconds(b []byte) uint32 {
	i := bytes.LastIndex(b, []byte("OggS"))
	if i < 0 || i+14 > len(b) {
		return 0
	}
	g := binary.LittleEndian.Uint64(b[i+6 : i+14])
	if g == 0 || g > 1<<40 {
		return 0
	}
	return uint32((g + 24000) / 48000)
}

func (a *waAccount) sendMediaFull(chat, mime, name string, data []byte, caption string, viewOnce bool, thumb []byte, voice ...voiceMeta) (string, error) {
	if err := a.ready(); err != nil {
		return "", err
	}
	jid, err := parseJID(chat)
	if err != nil {
		return "", err
	}
	ctx := context.Background()
	var msg *waE2E.Message
	kind := "document"
	switch {
	case strings.HasPrefix(mime, "image/"):
		kind = "image"
	case strings.HasPrefix(mime, "video/"):
		kind = "video"
	case strings.HasPrefix(mime, "audio/"):
		kind = "audio"
	}
	mt := map[string]whatsmeow.MediaType{"image": whatsmeow.MediaImage, "video": whatsmeow.MediaVideo, "audio": whatsmeow.MediaAudio, "document": whatsmeow.MediaDocument}[kind]
	up, err := a.client.Upload(ctx, data, mt)
	if err != nil {
		return "", err
	}
	ln := proto.Uint64(uint64(len(data)))
	switch kind {
	case "image":
		// preview picture + size: without them the receiver sees a grey box until the full image loads
		th, w, h := jpegThumb(data)
		im := &waE2E.ImageMessage{Caption: proto.String(caption), Mimetype: proto.String(mime), URL: &up.URL, DirectPath: &up.DirectPath,
			MediaKey: up.MediaKey, FileEncSHA256: up.FileEncSHA256, FileSHA256: up.FileSHA256, FileLength: ln, ViewOnce: proto.Bool(viewOnce)}
		if len(th) > 0 {
			im.JPEGThumbnail = th
			im.Width, im.Height = proto.Uint32(uint32(w)), proto.Uint32(uint32(h))
		}
		msg = &waE2E.Message{ImageMessage: im}
	case "video":
		vm := &waE2E.VideoMessage{Caption: proto.String(caption), Mimetype: proto.String(mime), URL: &up.URL, DirectPath: &up.DirectPath,
			MediaKey: up.MediaKey, FileEncSHA256: up.FileEncSHA256, FileSHA256: up.FileSHA256, FileLength: ln, ViewOnce: proto.Bool(viewOnce)}
		if len(thumb) > 0 {
			if th, w, h := jpegThumb(thumb); len(th) > 0 {
				vm.JPEGThumbnail = th
				vm.Width, vm.Height = proto.Uint32(uint32(w)), proto.Uint32(uint32(h))
			}
		}
		msg = &waE2E.Message{VideoMessage: vm}
	case "audio":
		// a voice note needs Opus in Ogg, its length and a waveform, or WhatsApp shows it as unavailable
		ogg := bytes.HasPrefix(data, []byte("OggS"))
		if ogg {
			mime = "audio/ogg; codecs=opus"
		} else if strings.Contains(mime, "ogg") {
			mime = "audio/mp4"
		}
		am := &waE2E.AudioMessage{Mimetype: proto.String(mime), PTT: proto.Bool(ogg), URL: &up.URL, DirectPath: &up.DirectPath,
			MediaKey: up.MediaKey, FileEncSHA256: up.FileEncSHA256, FileSHA256: up.FileSHA256, FileLength: ln}
		secs := uint32(0)
		if ogg {
			secs = oggSeconds(data)
		}
		var wave []byte
		if len(voice) > 0 {
			if voice[0].secs > 0 && secs == 0 {
				secs = voice[0].secs
			}
			wave = voice[0].wave
		}
		if secs > 0 {
			am.Seconds = proto.Uint32(secs)
		}
		if ogg {
			if len(wave) != 64 {
				wave = make([]byte, 64)
				for i := range wave {
					wave[i] = byte(20 + (i*37)%50)
				}
			}
			am.Waveform = wave
		}
		msg = &waE2E.Message{AudioMessage: am}
	default:
		msg = &waE2E.Message{DocumentMessage: &waE2E.DocumentMessage{Caption: proto.String(caption), FileName: proto.String(name), Title: proto.String(name), Mimetype: proto.String(mime),
			URL: &up.URL, DirectPath: &up.DirectPath, MediaKey: up.MediaKey, FileEncSHA256: up.FileEncSHA256, FileSHA256: up.FileSHA256, FileLength: ln}}
	}
	resp, err := a.client.SendMessage(ctx, jid, msg)
	if err != nil {
		return "", err
	}
	key := "wa_" + safe(resp.ID)
	if viewOnce {
		caption = strings.TrimSpace("👁 " + caption)
	}
	m := jMsg{ID: resp.ID, Out: true, Text: caption, Time: hm(resp.Timestamp), Date: dmy(resp.Timestamp), TS: resp.Timestamp.UnixMilli()}
	ext := map[string]string{"image": ".jpg", "video": ".mp4", "audio": ".ogg"}[kind]
	if ext != "" {
		_ = os.WriteFile(mediaPath(key+ext), data, 0o600)
		m.Media = []jMedia{{Type: kind, Src: "bm:" + key + ext}}
		if kind == "video" {
			if len(thumb) > 0 {
				_ = os.WriteFile(mediaPath(key+".thumb.jpg"), thumb, 0o600)
			}
			m.Media = []jMedia{{Type: "video", Src: "bm:" + key + ".thumb.jpg"}}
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
	a.mu.Lock()
	sender, ok := a.senders[msgID]
	a.mu.Unlock()
	if !ok {
		sender = jid
	}
	_, err = a.client.SendMessage(context.Background(), jid, a.client.BuildReaction(jid, sender, msgID, emoji))
	fail(a.id, "react", err)
}

// historyFrom asks the phone for messages older than the given one (anchor known by the app, not the core).
func (a *waAccount) historyFrom(chat, msgID string, fromMe bool, tsMillis int64, limit int) {
	if a.init() != nil {
		return
	}
	a.mu.Lock()
	_, ok := a.oldest[chat]
	a.mu.Unlock()
	if ok || msgID == "" {
		a.history(chat, limit)
		return
	}
	jid, err := parseJID(chat)
	if err != nil {
		return
	}
	if limit <= 0 || limit > 50 {
		limit = 50
	}
	info := types.MessageInfo{MessageSource: types.MessageSource{Chat: jid, IsFromMe: fromMe}, ID: msgID, Timestamp: time.UnixMilli(tsMillis)}
	_, err = a.client.SendPeerMessage(context.Background(), a.client.BuildHistorySyncRequest(&info, limit))
	fail(a.id, "history", err)
}

func (a *waAccount) history(chat string, limit int) {
	if a.init() != nil {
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
	_, err = a.client.SendMessage(context.Background(), jid, a.client.BuildEdit(jid, msgID, &waE2E.Message{Conversation: proto.String(text)}))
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
	data, err := a.client.Download(context.Background(), dl)
	if err != nil {
		fail(a.id, "download", err)
		emit("status", a.id, map[string]any{"text": "Download failed (media expired?)"})
		return
	}
	tmp := p + ".part"
	if os.WriteFile(tmp, data, 0o600) == nil {
		_ = os.Rename(tmp, p)
		_ = os.Remove(p + ".tonly")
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
		_ = a.client.SendPresence(ctx, types.PresenceAvailable)
		if jid.Server != types.GroupServer {
			_ = a.client.SubscribePresence(ctx, jid)
		}
	} else {
		// back to offline so the phone keeps getting its own notifications
		_ = a.client.SendPresence(ctx, types.PresenceUnavailable)
	}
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
func (a *waAccount) sendLocation(chat string, lat, lng float64, live bool, seq int64) error {
	if err := a.init(); err != nil {
		return err
	}
	jid, err := parseJID(chat)
	if err != nil {
		return err
	}
	if !live {
		_, err = a.client.SendMessage(context.Background(), jid, &waE2E.Message{LocationMessage: &waE2E.LocationMessage{
			DegreesLatitude: proto.Float64(lat), DegreesLongitude: proto.Float64(lng)}})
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
		a.mu.Unlock()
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
		Width: proto.Uint32(512), Height: proto.Uint32(512), IsAnimated: proto.Bool(bytes.Contains(data[:min(len(data), 64)], []byte("ANIM")) || bytes.Contains(data, []byte("ANMF")))}}
	resp, err := a.client.SendMessage(ctx, jid, msg)
	if err != nil {
		return "", err
	}
	key := "wa_" + safe(resp.ID) + ".webp"
	_ = os.WriteFile(mediaPath(key), data, 0o600)
	m := jMsg{ID: resp.ID, Out: true, Time: hm(resp.Timestamp), Date: dmy(resp.Timestamp), TS: resp.Timestamp.UnixMilli(), Media: []jMedia{{Type: "sticker", Src: "bm:" + key, W: 512, H: 512}}}
	emit("message", a.id, map[string]any{"chat": chat, "msg": m})
	emit("chat", a.id, map[string]any{"chat": jChat{ID: chat, Preview: "🏷 Sticker", Time: clock(resp.Timestamp), TS: m.TS}})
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
