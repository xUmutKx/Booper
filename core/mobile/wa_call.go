package mobile

import (
	"context"
	"fmt"
	"strings"
	"time"

	waBinary "go.mau.fi/whatsmeow/binary"
	"go.mau.fi/whatsmeow/types"
)

// Booper shows who is calling, can decline, and leaves a note in the chat when a call was missed.
// Answering and calling is in wa_voice.go.

type waCall struct {
	from  types.JID
	chat  types.JID
	who   string
	video bool
	at    time.Time
	muted bool
}

func (a *waAccount) callStart(m types.BasicCallMeta, data *waBinary.Node, video bool) {
	if a.client == nil || a.client.Store == nil || a.client.Store.ID == nil {
		return
	}
	by := m.CallCreator
	if by.IsEmpty() {
		by = m.From
	}
	if by.User == a.client.Store.ID.User || by.User == a.client.Store.LID.User {
		return // a call made from the user's own phone
	}
	if data != nil {
		if _, ok := data.GetOptionalChildByTag("video"); ok {
			video = true
		}
	}
	pn := a.canon(by.ToNonAD(), m.CallCreatorAlt)
	c := &waCall{from: by, chat: pn, who: a.chatName(pn, "", true), video: video, at: m.Timestamp}
	if !m.GroupJID.IsEmpty() {
		c.chat = m.GroupJID
	}
	if c.at.IsZero() {
		c.at = time.Now()
	}
	c.muted = a.muted(c.chat)
	a.mu.Lock()
	if a.calls == nil {
		a.calls = map[string]*waCall{}
	}
	_, known := a.calls[m.CallID]
	if !known {
		a.calls[m.CallID] = c
	}
	a.mu.Unlock()
	if known {
		return
	}
	left := 75*time.Second - time.Since(c.at)
	if left > 0 { // otherwise it came in while Booper was offline and has stopped ringing
		emit("call", a.id, map[string]any{"id": m.CallID, "on": true, "chat": c.chat.String(), "who": c.who, "video": c.video, "group": !m.GroupJID.IsEmpty(), "muted": c.muted, "here": a.voice(m.CallID) != nil})
	}
	time.AfterFunc(max(left, 5*time.Second), func() { a.callEnd(m.CallID, true) })
}

// callEnd stops the ringing; a call that nobody took is noted in the chat.
func (a *waAccount) callEnd(id string, missed bool) {
	a.mu.Lock()
	c := a.calls[id]
	delete(a.calls, id)
	a.mu.Unlock()
	if c == nil {
		return
	}
	emit("call", a.id, map[string]any{"id": id, "on": false})
	if !missed {
		return
	}
	m := jMsg{ID: "call_" + id, Text: "Missed voice call", Time: hm(c.at), Date: dmy(c.at), TS: c.at.UnixMilli()}
	if c.video {
		m.Text = "Missed video call"
	}
	jc := jChat{ID: c.chat.String(), Preview: m.Text, Time: clock(c.at), TS: m.TS, Unread: -1}
	if c.chat.Server == types.GroupServer {
		m.Sender = c.who
		jc.Group = true
		jc.Title = a.chatName(c.chat, "", true)
	} else {
		jc.Title = c.who
	}
	emit("message", a.id, map[string]any{"chat": jc.ID, "msg": m, "muted": c.muted})
	emit("chat", a.id, map[string]any{"chat": jc})
}

// takenElsewhere tells whether a call ended because another device of the user took or declined it.
func takenElsewhere(reason string) bool {
	return strings.Contains(reason, "elsewhere") || strings.Contains(reason, "accepted") || strings.Contains(reason, "rejected")
}

// DeclineCall declines a ringing WhatsApp call.
func DeclineCall(acc, id string) error {
	a := waEnsure(acc)
	if err := a.init(); err != nil {
		return err
	}
	a.mu.Lock()
	c := a.calls[id]
	a.mu.Unlock()
	if c == nil {
		return fmt.Errorf("the call has ended")
	}
	if v := a.voice(id); v != nil {
		a.callEnd(id, false)
		return v.call.Reject()
	}
	err := a.client.RejectCall(context.Background(), c.from, id)
	if err == nil {
		a.callEnd(id, false)
	}
	return err
}
