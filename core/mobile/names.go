package mobile

// Naming people in a message: "@Ann" on the screen, an id on the wire.

import (
	"context"
	"encoding/json"
	"regexp"
	"sort"
	"strings"
	"sync"
	"unicode"
	"unicode/utf16"
	"unicode/utf8"

	"github.com/google/uuid"
	"github.com/gotd/td/tg"
	"go.mau.fi/mautrix-signal/pkg/signalmeow/protobuf/signalpb"
	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"
)

var (
	tagMu sync.Mutex
	tags  = map[string]map[string]string{} // account|chat -> name -> id
)

// TagPerson remembers whom "@name" means in the messages written to a chat; id as in GroupDetails.
func TagPerson(acc, chat, name, id string) {
	if name == "" || id == "" {
		return
	}
	tagMu.Lock()
	defer tagMu.Unlock()
	k := acc + "|" + chat
	if tags[k] == nil {
		tags[k] = map[string]string{}
	}
	tags[k][name] = id
}

type tagHit struct {
	at, end int // bytes, the @ included
	id      string
}

// tagsIn finds the people named in a text, in the order of the text; "@Ann Lee" wins over "@Ann".
func tagsIn(acc, chat, text string) []tagHit {
	if !strings.Contains(text, "@") {
		return nil
	}
	tagMu.Lock()
	known := tags[acc+"|"+chat]
	names := make([]string, 0, len(known))
	ids := make(map[string]string, len(known))
	for n, id := range known {
		names, ids[n] = append(names, n), id
	}
	tagMu.Unlock()
	sort.Slice(names, func(i, j int) bool { return len(names[i]) > len(names[j]) })
	var out []tagHit
	for i := 0; i < len(text); i++ {
		if text[i] != '@' {
			continue
		}
		for _, n := range names {
			rest := text[i+1:]
			if !strings.HasPrefix(rest, n) {
				continue
			}
			if r, _ := utf8.DecodeRuneInString(rest[len(n):]); r != utf8.RuneError && (unicode.IsLetter(r) || unicode.IsDigit(r)) {
				continue
			}
			out = append(out, tagHit{i, i + 1 + len(n), ids[n]})
			i += len(n)
			break
		}
	}
	return out
}

func utf16Len(s string) int { return len(utf16.Encode([]rune(s))) }

// ---- WhatsApp ----

// waTagged writes the ids into a text; without people in it the text stays and the context is nil.
func waTagged(acc, chat, text string) (string, *waE2E.ContextInfo) {
	hits := tagsIn(acc, chat, text)
	var b strings.Builder
	var ids []string
	last := 0
	for _, h := range hits {
		j, err := types.ParseJID(h.id)
		if err != nil || j.User == "" {
			continue
		}
		b.WriteString(text[last:h.at] + "@" + j.User)
		last = h.end
		ids = append(ids, j.ToNonAD().String())
	}
	if len(ids) == 0 {
		return text, nil
	}
	b.WriteString(text[last:])
	return b.String(), &waE2E.ContextInfo{MentionedJID: ids}
}

var tagRe = regexp.MustCompile(`@\d{6,20}`)

// named puts names in place of the ids; ids are the people the message says it names, when that is known.
func (a *waAccount) named(text string, ids []string) string {
	if a.client == nil || a.client.Store == nil {
		return text
	}
	return nameTags(text, ids, func(j types.JID, sure bool) string {
		if s := a.client.Store; s.PushName != "" && (j.User == s.LID.User || (s.ID != nil && j.User == s.ID.User)) {
			return s.PushName
		}
		alt := types.EmptyJID
		if j.Server == types.HiddenUserServer {
			a.mu.Lock()
			alt = a.lidPN[j.User]
			a.mu.Unlock()
			if alt.IsEmpty() && a.client.Store.LIDs != nil {
				alt, _ = a.client.Store.LIDs.GetPNForLID(context.Background(), j)
			}
		} else if !sure {
			// digits after an @ that nobody marked: only when it is somebody known
			if c, err := a.client.Store.Contacts.GetContact(context.Background(), j); err != nil || !c.Found {
				return ""
			}
		}
		return a.senderName(j, alt, "")
	})
}

func nameTags(text string, ids []string, name func(j types.JID, sure bool) string) string {
	if !strings.Contains(text, "@") {
		return text
	}
	by := map[string]types.JID{}
	for _, s := range ids {
		if j, err := types.ParseJID(s); err == nil {
			by[j.User] = j
		}
	}
	return tagRe.ReplaceAllStringFunc(text, func(t string) string {
		n := ""
		if j, ok := by[t[1:]]; ok {
			n = name(j, true)
		} else if n = name(types.NewJID(t[1:], types.HiddenUserServer), false); n == "" {
			n = name(types.NewJID(t[1:], types.DefaultUserServer), false)
		}
		if n == "" {
			return t
		}
		return "@" + strings.TrimPrefix(n, "~")
	})
}

func (a *waAccount) nameAll(m *jMsg, c *waE2E.ContextInfo) {
	m.Text = a.named(m.Text, c.GetMentionedJID())
	if m.Quote != "" {
		m.Quote = a.named(m.Quote, contextOf(c.GetQuotedMessage()).GetMentionedJID())
	}
}

// NameMentions does the same for texts that were kept before; texts and the answer are JSON lists. WhatsApp only.
func NameMentions(acc, chat, texts string) string {
	var l []string
	a := waEnsure(acc)
	if json.Unmarshal([]byte(texts), &l) != nil || a.init() != nil {
		return texts
	}
	if j, err := parseJID(chat); err == nil {
		a.learnGroup(j)
	}
	for i := range l {
		l[i] = a.named(l[i], nil)
	}
	b, _ := json.Marshal(l)
	return string(b)
}

// ---- Telegram ----

func (a *tgAccount) tagged(chat, text string) []tg.MessageEntityClass {
	var out []tg.MessageEntityClass
	for _, h := range tagsIn(a.id, chat, text) {
		if u, err := a.tgUser(h.id); err == nil {
			out = append(out, &tg.InputMessageEntityMentionName{Offset: utf16Len(text[:h.at]), Length: utf16Len(text[h.at:h.end]), UserID: u})
		}
	}
	return out
}

// ---- Signal ----

// sgTag puts Signal's placeholder and the person behind it where the text names somebody.
func sgTag(acc, chat string, m *signalpb.DataMessage) {
	text := m.GetBody()
	var b strings.Builder
	last, found := 0, false
	for _, h := range tagsIn(acc, chat, text) {
		id, err := uuid.Parse(h.id)
		if err != nil {
			continue
		}
		b.WriteString(text[last:h.at])
		m.BodyRanges = append(m.BodyRanges, &signalpb.BodyRange{Start: proto.Uint32(uint32(utf16Len(b.String()))), Length: proto.Uint32(1), AssociatedValue: &signalpb.BodyRange_MentionAciBinary{MentionAciBinary: id[:]}})
		b.WriteString("\uFFFC")
		last, found = h.end, true
	}
	if found {
		b.WriteString(text[last:])
		m.Body = proto.String(b.String())
		m.RequiredProtocolVersion = proto.Uint32(max(m.GetRequiredProtocolVersion(), uint32(signalpb.DataMessage_MENTIONS)))
	}
}

// ChatNames finds the name of WhatsApp chats that have none to show; [ids] is comma separated, the answer a JSON map.
// What is not known is left out.
func ChatNames(acc, ids string) string {
	a := waEnsure(acc)
	out := map[string]string{}
	if a.client == nil || a.client.Store.ID == nil {
		return "{}"
	}
	ctx := context.Background()
	groups := map[string]string{}
	if strings.Contains(ids, "@g.us") {
		if gs, err := a.client.GetJoinedGroups(ctx); err == nil {
			for _, g := range gs {
				groups[g.JID.String()] = g.Name
			}
		}
	}
	for _, id := range strings.Split(ids, ",") {
		jid, err := types.ParseJID(strings.TrimSpace(id))
		if err != nil || jid.User == "" {
			continue
		}
		name := ""
		switch jid.Server {
		case types.GroupServer:
			name = groups[jid.String()]
			if name == "" {
				// also one that was left: its name may still be told
				if info, err := a.client.GetGroupInfo(ctx, jid); err == nil {
					name = info.Name
				}
			}
		case types.NewsletterServer:
			name = a.chatName(jid, "", true)
		case types.DefaultUserServer, types.HiddenUserServer:
			to := a.canon(jid, types.EmptyJID)
			for _, j := range []types.JID{to, jid} {
				if c, err := a.client.Store.Contacts.GetContact(ctx, j); name == "" && err == nil && c.Found {
					for _, n := range []string{c.FullName, c.FirstName, c.BusinessName, c.PushName} {
						if name == "" {
							name = n
						}
					}
				}
			}
			if name == "" && to.Server == types.DefaultUserServer {
				name = "+" + to.User
			}
		}
		if name != "" {
			out[id] = name
		}
	}
	b, _ := json.Marshal(out)
	return string(b)
}
