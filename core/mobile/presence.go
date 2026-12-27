package mobile

// Who is online, and what a message says about the message it answers.

import (
	"context"
	"net/url"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/gotd/td/tg"
	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/types"
)

var (
	watchMu   sync.Mutex
	watchList = map[string][]string{}
	watchStop = map[string]chan struct{}{}
)

func watched(acc string) []string {
	watchMu.Lock()
	defer watchMu.Unlock()
	return append([]string(nil), watchList[acc]...)
}

// Watch sets the chats (comma separated, "" for none) whose coming online is reported as "presence".
// On WhatsApp this device has to be online itself for that, the network tells nobody else.
func Watch(acc, network, chats string) {
	var l []string
	for _, c := range strings.Split(chats, ",") {
		if c != "" {
			l = append(l, c)
		}
	}
	watchMu.Lock()
	had := len(watchList[acc]) > 0
	watchList[acc] = l
	if s := watchStop[acc]; s != nil {
		close(s)
		delete(watchStop, acc)
	}
	var stop chan struct{}
	if len(l) > 0 {
		stop = make(chan struct{})
		watchStop[acc] = stop
	}
	watchMu.Unlock()
	if stop == nil {
		if had && network == "whatsapp" {
			go func() {
				if a := waEnsure(acc); a.client != nil && a.client.IsLoggedIn() {
					_ = a.client.SendPresence(context.Background(), types.PresenceUnavailable)
				}
			}()
		}
		return
	}
	every := time.Minute
	ask := func() {}
	switch network {
	case "whatsapp": // changes come by themselves; asking again keeps that going
		every, ask = 10*time.Minute, waEnsure(acc).watchAgain
	case "telegram":
		ask = func() { tgEnsure(acc).askPresence(l) }
	case "instagram":
		ask = func() { igEnsure(acc).askPresence(l) }
	default: // Discord reports friends by itself
		return
	}
	go func() {
		ask()
		t := time.NewTicker(every)
		defer t.Stop()
		for {
			select {
			case <-stop:
				return
			case <-t.C:
				ask()
			}
		}
	}()
}

func (a *waAccount) watchAgain() {
	l := watched(a.id)
	if len(l) == 0 || a.client == nil || !a.client.IsLoggedIn() {
		return
	}
	ctx := context.Background()
	a.online(ctx)
	for _, c := range l {
		if jid, err := parseJID(c); err == nil && jid.Server != types.GroupServer {
			_ = a.client.SubscribePresence(ctx, jid)
		}
	}
}

func (a *tgAccount) askPresence(chats []string) {
	if a.waitReady() != nil {
		return
	}
	var in []tg.InputUserClass
	for _, c := range chats {
		if p, err := a.inputPeer(c); err == nil {
			if u, ok := p.(*tg.InputPeerUser); ok {
				in = append(in, &tg.InputUser{UserID: u.UserID, AccessHash: u.AccessHash})
			}
		}
	}
	if len(in) == 0 {
		return
	}
	res, err := a.api.UsersGetUsers(a.ctx, in)
	if err != nil {
		return
	}
	for _, x := range res {
		if u, ok := x.(*tg.User); ok {
			a.presence(u.ID, u.Status)
		}
	}
}

func (a *tgAccount) presence(user int64, s tg.UserStatusClass) {
	on, seen := false, int64(0)
	switch x := s.(type) {
	case *tg.UserStatusOnline:
		on = int64(x.Expires) > time.Now().Unix()
	case *tg.UserStatusOffline:
		seen = int64(x.WasOnline) * 1000
	}
	emit("presence", a.id, map[string]any{"chat": "u" + strconv.FormatInt(user, 10), "on": on, "seen": seen})
}

// askPresence: Instagram answers for people, a chat is a thread; the other person of each thread is looked up once.
func (a *igAccount) askPresence(chats []string) {
	res, _, err := a.do("GET", "direct_v2/get_presence/", nil)
	if err != nil {
		return
	}
	people := obj(res["user_presence"])
	for _, c := range chats {
		a.mu.Lock()
		who := a.other[c]
		a.mu.Unlock()
		if who == "" {
			r, _, err := a.do("GET", "direct_v2/threads/"+url.PathEscape(c)+"/?limit=1", nil)
			if err != nil {
				continue
			}
			if u := arr(obj(r["thread"])["users"]); len(u) == 1 {
				who = str(obj(u[0])["pk"])
			}
			a.mu.Lock()
			if a.other == nil {
				a.other = map[string]string{}
			}
			a.other[c] = who
			a.mu.Unlock()
		}
		if p := obj(people[who]); p != nil {
			emit("presence", a.id, map[string]any{"chat": c, "on": p["is_active"] == true, "seen": num(p["last_activity_at_ms"])})
		}
	}
}

// ---- answers and mentions ----

// contextOf finds what a WhatsApp message says about the one it answers and whom it names.
func contextOf(m *waE2E.Message) *waE2E.ContextInfo {
	for _, c := range []*waE2E.ContextInfo{
		m.GetExtendedTextMessage().GetContextInfo(), m.GetImageMessage().GetContextInfo(), m.GetVideoMessage().GetContextInfo(),
		m.GetAudioMessage().GetContextInfo(), m.GetDocumentMessage().GetContextInfo(), m.GetStickerMessage().GetContextInfo(),
		m.GetContactMessage().GetContextInfo(), m.GetLocationMessage().GetContextInfo(),
	} {
		if c != nil {
			return c
		}
	}
	return nil
}

func quoteOf(m *waE2E.Message) string {
	if t, _ := textOf(m); t != "" {
		return t
	}
	switch {
	case m.GetImageMessage() != nil:
		if t := m.GetImageMessage().GetCaption(); t != "" {
			return t
		}
		return "Photo"
	case m.GetVideoMessage() != nil:
		if t := m.GetVideoMessage().GetCaption(); t != "" {
			return t
		}
		return "Video"
	case m.GetAudioMessage() != nil:
		return "Voice message"
	case m.GetStickerMessage() != nil:
		return "Sticker"
	case m.GetDocumentMessage() != nil:
		return "File: " + m.GetDocumentMessage().GetFileName()
	}
	return ""
}

// forwarded reads whether a message was passed on, how often, and from which channel.
func forwarded(m *jMsg, c *waE2E.ContextInfo) {
	if m.Fwd = int(c.GetForwardingScore()); m.Fwd == 0 && c.GetIsForwarded() {
		m.Fwd = 1
	}
	if m.Fwd > 0 {
		m.From = c.GetForwardedNewsletterMessageInfo().GetNewsletterName()
	}
}

func (a *waAccount) context(m *jMsg, c *waE2E.ContextInfo) {
	forwarded(m, c)
	if c == nil {
		return
	}
	if q := c.GetQuotedMessage(); q != nil {
		m.QID = c.GetStanzaID()
		if m.Quote == "" {
			m.Quote = quoteOf(q)
		}
	}
	if m.Out {
		return
	}
	mine := func(s string) bool {
		j, err := parseJID(s)
		if err != nil || j.User == "" {
			return false
		}
		return j.User == a.client.Store.LID.User || (a.client.Store.ID != nil && j.User == a.client.Store.ID.User)
	}
	m.Me = c.GetNonJIDMentions() > 0 || (m.QID != "" && mine(c.GetParticipant()))
	for _, j := range c.GetMentionedJID() {
		m.Me = m.Me || mine(j)
	}
}

// namesUser: "@name" stands in the text as a name of its own.
func namesUser(text, name string) bool {
	text, name = strings.ToLower(text), "@"+strings.ToLower(name)
	for {
		i := strings.Index(text, name)
		if i < 0 {
			return false
		}
		text = text[i+len(name):]
		if text == "" || !strings.ContainsAny(text[:1], "abcdefghijklmnopqrstuvwxyz0123456789_") {
			return true
		}
	}
}
