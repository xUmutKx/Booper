package mobile

// Answers that carry what they answer: the other side shows the quoted message only when its id, its writer and its
// content travel along. WhatsApp keeps none of this for a linked device, so it is written down here as messages pass.

import (
	"context"
	"sync"
	"time"

	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"
	"google.golang.org/protobuf/reflect/protoreflect"
)

// jReply is the message being answered, as the app shows it. Text and name are used when the core has not kept it.
type jReply struct {
	ID   string
	Text string
	Name string
	Out  bool
}

// SendReply sends a text that answers another message. quoted, name and out tell what the app knows about that one.
func SendReply(acc, network, chat, text, replyTo, quoted, name string, out bool) (string, error) {
	if network == "whatsapp" {
		return waEnsure(acc).sendReply(chat, text, jReply{ID: replyTo, Text: quoted, Name: name, Out: out})
	}
	return SendText(acc, network, chat, text, replyTo)
}

var (
	replyMu sync.Mutex
	replies = map[string]jReply{}
)

// ReplyWith makes the file that SendMediaC sends next with this token an answer to a message.
func ReplyWith(token, replyTo, quoted, name string, out bool) {
	replyMu.Lock()
	replies[token] = jReply{ID: replyTo, Text: quoted, Name: name, Out: out}
	replyMu.Unlock()
}

type replyKey struct{}

func withReply(ctx context.Context, token string) context.Context {
	replyMu.Lock()
	defer replyMu.Unlock()
	r, ok := replies[token]
	if !ok {
		return ctx
	}
	delete(replies, token)
	return context.WithValue(ctx, replyKey{}, r)
}

func replyIn(ctx context.Context) jReply {
	r, _ := ctx.Value(replyKey{}).(jReply)
	return r
}

// ---------- what WhatsApp messages looked like

const waTables = `
CREATE TABLE IF NOT EXISTS booper_quote (id TEXT PRIMARY KEY, sender TEXT NOT NULL, body BLOB);
CREATE TABLE IF NOT EXISTS booper_receipt (id TEXT NOT NULL, who TEXT NOT NULL, dl INTEGER NOT NULL DEFAULT 0, seen INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (id, who));
CREATE TABLE IF NOT EXISTS booper_heard (id TEXT NOT NULL, who TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (id, who));
CREATE TABLE IF NOT EXISTS booper_first (id TEXT PRIMARY KEY, ts INTEGER NOT NULL);
`

type waRow struct {
	sql  string
	args []any
}

// put writes a row a little later, together with the others of that moment: a history of thousands is one piece of work.
func (a *waAccount) put(sql string, args ...any) {
	a.rowMu.Lock()
	defer a.rowMu.Unlock()
	a.rows = append(a.rows, waRow{sql, args})
	if a.rowTimer == nil {
		a.rowTimer = time.AfterFunc(time.Second, a.flush)
	}
}

func (a *waAccount) flush() {
	a.rowMu.Lock()
	defer a.rowMu.Unlock()
	a.rowTimer = nil
	rows := a.rows
	a.rows = nil
	if len(rows) == 0 || a.db == nil {
		return
	}
	tx, err := a.db.Begin()
	if err != nil {
		return
	}
	for _, r := range rows {
		_, _ = tx.Exec(r.sql, r.args...)
	}
	_ = tx.Commit()
}

// bare is a message without what it answered or named itself: a quote does not quote on.
func bare(m *waE2E.Message) *waE2E.Message {
	c := proto.Clone(m).(*waE2E.Message)
	c.MessageContextInfo = nil
	c.ProtoReflect().Range(func(f protoreflect.FieldDescriptor, v protoreflect.Value) bool {
		if f.Message() != nil && !f.IsList() && !f.IsMap() {
			if x := f.Message().Fields().ByName("contextInfo"); x != nil {
				v.Message().Clear(x)
			}
		}
		return true
	})
	return c
}

// keep notes who wrote a message and what was in it. Messages that open once leave no content behind.
func (a *waAccount) keep(id string, sender types.JID, m *waE2E.Message, once bool) {
	var body []byte
	if !once && m != nil {
		if b, err := proto.Marshal(bare(m)); err == nil && len(b) < 64<<10 {
			body, _ = seal(b)
		}
	}
	a.put(`INSERT INTO booper_quote(id, sender, body) VALUES(?,?,?) ON CONFLICT(id) DO UPDATE SET sender=excluded.sender, body=COALESCE(excluded.body, body)`,
		id, sender.ToNonAD().String(), body)
}

// senderOf tells who wrote a message, also when that was before the app was started.
func (a *waAccount) senderOf(id string) (types.JID, bool) {
	a.mu.Lock()
	j, ok := a.senders[id]
	db := a.db
	a.mu.Unlock()
	if ok {
		return j, !j.IsEmpty()
	}
	if db == nil {
		return types.EmptyJID, false
	}
	a.flush()
	var s string
	if db.QueryRow(`SELECT sender FROM booper_quote WHERE id=?`, id).Scan(&s) != nil {
		return types.EmptyJID, false
	}
	j, err := types.ParseJID(s)
	return j, err == nil && !j.IsEmpty()
}

func (a *waAccount) kept(id string) *waE2E.Message {
	a.flush()
	var b []byte
	if a.db.QueryRow(`SELECT body FROM booper_quote WHERE id=?`, id).Scan(&b) != nil || len(b) == 0 {
		return nil
	}
	b, err := unseal(b)
	m := &waE2E.Message{}
	if err != nil || proto.Unmarshal(b, m) != nil {
		return nil
	}
	return m
}

type waCrowd struct {
	info *types.GroupInfo
	at   time.Time
}

// crowd is a group's member list, asked for at most every ten minutes.
func (a *waAccount) crowd(g types.JID) *types.GroupInfo {
	a.mu.Lock()
	c, ok := a.crowds[g.User]
	a.mu.Unlock()
	if ok && time.Since(c.at) < 10*time.Minute {
		return c.info
	}
	ctx, stop := context.WithTimeout(context.Background(), 10*time.Second)
	defer stop()
	gi, err := a.client.GetGroupInfo(ctx, g)
	if err != nil {
		return c.info // an old list is better than none
	}
	a.learnParticipants(gi)
	a.mu.Lock()
	if a.crowds == nil {
		a.crowds = map[string]waCrowd{}
	}
	a.crowds[g.User] = waCrowd{gi, time.Now()}
	a.mu.Unlock()
	return gi
}

// quoteFor builds the part of a message that says what it answers, and the words the app shows for that.
// It is nil when nobody can tell who wrote the other message: a quote without its writer arrives broken.
func (a *waAccount) quoteFor(chat types.JID, r jReply) (*waE2E.ContextInfo, string) {
	if r.ID == "" || chat.Server == types.NewsletterServer {
		return nil, ""
	}
	group := chat.Server == types.GroupServer
	var gi *types.GroupInfo
	if group {
		gi = a.crowd(chat)
	}
	hidden := gi != nil && gi.AddressingMode == types.AddressingModeLID
	store := a.client.Store
	var who types.JID
	if r.Out {
		if store.ID != nil {
			who = store.ID.ToNonAD()
		}
		if (hidden || chat.Server == types.HiddenUserServer) && !store.LID.IsEmpty() {
			who = store.LID.ToNonAD()
		}
	} else {
		who, _ = a.senderOf(r.ID)
		if who.IsEmpty() && !group {
			who = chat
		}
		if who.IsEmpty() && gi != nil {
			// from before this was written down: the one member with that name
			n := 0
			for _, p := range gi.Participants {
				if sameName(a.senderName(p.JID, p.PhoneNumber, ""), r.Name) {
					who = p.JID
					n++
				}
			}
			if n != 1 {
				who = types.EmptyJID
			}
		}
		who = who.ToNonAD()
		// the group knows its members by one kind of address only
		if gi != nil && store.LIDs != nil {
			if hidden && who.Server == types.DefaultUserServer {
				if l, err := store.LIDs.GetLIDForPN(context.Background(), who); err == nil && !l.IsEmpty() {
					who = l.ToNonAD()
				}
			} else if !hidden && who.Server == types.HiddenUserServer {
				if p, err := store.LIDs.GetPNForLID(context.Background(), who); err == nil && !p.IsEmpty() {
					who = p.ToNonAD()
				}
			}
		}
	}
	if who.IsEmpty() {
		return nil, ""
	}
	text := r.Text
	if text == "" {
		text = "Message"
	}
	m := a.kept(r.ID)
	if m == nil {
		m = &waE2E.Message{Conversation: proto.String(text)}
	}
	return &waE2E.ContextInfo{StanzaID: proto.String(r.ID), Participant: proto.String(who.String()), QuotedMessage: m}, text
}

// mine is the address one's own messages carry.
func (a *waAccount) mine() types.JID {
	if a.client.Store.ID == nil {
		return types.EmptyJID
	}
	return a.client.Store.ID.ToNonAD()
}

// sentOut remembers an own message, so that it can be answered too.
func (a *waAccount) sentOut(id string, m *waE2E.Message, once bool) {
	a.mu.Lock()
	a.senders[id] = a.mine()
	a.mu.Unlock()
	a.keep(id, a.mine(), m, once)
}
