package mobile

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/proto/waWeb"
	"go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
)

// A poll travels to the app as text: the question, one line per option ("○" or "●" when chosen by the user,
// with " · votes" behind it) and its kind in brackets. The app draws it as a card.

type pollOption struct {
	name   string
	votes  int // -1: not known
	chosen bool
}

func pollText(question string, opts []pollOption, multi, quiz, closed bool) string {
	line := func(s string) string { return strings.Join(strings.Fields(s), " ") }
	var b strings.Builder
	b.WriteString("Poll: " + line(question))
	for _, o := range opts {
		mark := "○ "
		if o.chosen {
			mark = "● "
		}
		b.WriteString("\n" + mark + line(o.name))
		if o.votes >= 0 {
			fmt.Fprintf(&b, " · %d", o.votes)
		}
	}
	if multi {
		b.WriteString("\n(multiple choice)")
	}
	if quiz {
		b.WriteString("\n(quiz)")
	}
	if closed {
		b.WriteString("\n(closed)")
	}
	return b.String()
}

type waPoll struct {
	Chat    string           `json:"chat"`
	Sender  string           `json:"sender"`
	FromMe  bool             `json:"me"`
	Name    string           `json:"name"`
	Options []string         `json:"options"`
	Max     int              `json:"max"`
	Votes   map[string][]int `json:"votes"` // voter ("me" is the user) -> chosen options
	TS      int64            `json:"ts"`
}

func (p *waPoll) text() string {
	opts := make([]pollOption, len(p.Options))
	for i, n := range p.Options {
		opts[i].name = n
	}
	for who, v := range p.Votes {
		for _, i := range v {
			if i >= 0 && i < len(opts) {
				opts[i].votes++
				if who == "me" {
					opts[i].chosen = true
				}
			}
		}
	}
	return pollText(p.Name, opts, p.Max != 1, false, false)
}

// pick turns the hashes of a vote back into option numbers.
func (p *waPoll) pick(hashes [][]byte) []int {
	out := []int{}
	for i, h := range whatsmeow.HashPollOptions(p.Options) {
		for _, x := range hashes {
			if bytes.Equal(h, x) {
				out = append(out, i)
			}
		}
	}
	return out
}

func pollOf(m *waE2E.Message) *waE2E.PollCreationMessage {
	if m == nil {
		return nil
	}
	for _, p := range []*waE2E.PollCreationMessage{m.GetPollCreationMessage(), m.GetPollCreationMessageV2(), m.GetPollCreationMessageV3(), m.GetPollCreationMessageV5(), m.GetPollCreationMessageV6()} {
		if p != nil {
			return p
		}
	}
	return pollOf(m.GetPollCreationMessageV4().GetMessage())
}

func (a *waAccount) pollFile() string {
	return filepath.Join(dataDir, "wa_polls_"+safe(a.id)+".json")
}

// pollsLocked returns the known polls; a.mu must be held.
func (a *waAccount) pollsLocked() map[string]*waPoll {
	if a.polls == nil {
		a.polls = map[string]*waPoll{}
		if b, err := os.ReadFile(a.pollFile()); err == nil {
			_ = json.Unmarshal(b, &a.polls)
		}
	}
	return a.polls
}

// pollsChanged writes the polls a moment later, so that a synced history is written once; a.mu must be held.
func (a *waAccount) pollsChanged() {
	if a.pollSave != nil {
		return
	}
	a.pollSave = time.AfterFunc(time.Second, func() {
		a.mu.Lock()
		defer a.mu.Unlock()
		a.pollSave = nil
		for len(a.polls) > 1000 {
			old := ""
			for id, p := range a.polls {
				if old == "" || p.TS < a.polls[old].TS {
					old = id
				}
			}
			delete(a.polls, old)
		}
		if b, err := json.Marshal(a.polls); err == nil {
			tmp := a.pollFile() + ".tmp"
			if os.WriteFile(tmp, b, 0o600) == nil {
				_ = os.Rename(tmp, a.pollFile())
			}
		}
	})
}

// learnPoll remembers a poll (keeping the votes known so far) and returns its text.
func (a *waAccount) learnPoll(info types.MessageInfo, c *waE2E.PollCreationMessage) string {
	p := &waPoll{Chat: info.Chat.String(), Sender: info.Sender.String(), FromMe: info.IsFromMe, Name: c.GetName(), Max: int(c.GetSelectableOptionsCount()),
		Votes: map[string][]int{}, TS: info.Timestamp.UnixMilli()}
	for _, o := range c.GetOptions() {
		p.Options = append(p.Options, o.GetOptionName())
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	if old := a.pollsLocked()[info.ID]; old != nil && old.Votes != nil {
		p.Votes = old.Votes
	}
	a.pollsLocked()[info.ID] = p
	a.pollsChanged()
	return p.text()
}

// castVote stores one person's vote and returns the poll's chat and new text.
func (a *waAccount) castVote(id, who string, hashes [][]byte) (chat, text string, ok bool) {
	a.mu.Lock()
	defer a.mu.Unlock()
	p := a.pollsLocked()[id]
	if p == nil {
		return "", "", false
	}
	if p.Votes == nil {
		p.Votes = map[string][]int{}
	}
	if v := p.pick(hashes); len(v) > 0 {
		p.Votes[who] = v
	} else {
		delete(p.Votes, who)
	}
	a.pollsChanged()
	return p.Chat, p.text(), true
}

// voter names a person the same way under both of their ids.
func (a *waAccount) voter(j types.JID, me bool) string {
	if me {
		return "me"
	}
	j = j.ToNonAD()
	if j.Server == types.HiddenUserServer && a.client != nil && a.client.Store.LIDs != nil {
		if pn, err := a.client.Store.LIDs.GetPNForLID(context.Background(), j); err == nil && !pn.IsEmpty() {
			j = pn.ToNonAD()
		}
	}
	return j.String()
}

func (a *waAccount) pollVote(e *events.Message) {
	v, err := a.client.DecryptPollVote(context.Background(), e)
	if err != nil {
		fail(a.id, "poll vote", err)
		return
	}
	id := e.Message.GetPollUpdateMessage().GetPollCreationMessageKey().GetID()
	if chat, text, ok := a.castVote(id, a.voter(e.Info.Sender, e.Info.IsFromMe), v.GetSelectedOptions()); ok {
		emit("poll", a.id, map[string]any{"chat": chat, "id": id, "text": text})
	}
}

// oldVotes adds the votes that a synced history carries next to the poll.
func (a *waAccount) oldVotes(id string, chat types.JID, w *waWeb.WebMessageInfo) string {
	text := ""
	for _, u := range w.GetPollUpdates() {
		k := u.GetPollUpdateMessageKey()
		who := chat
		if j, err := types.ParseJID(k.GetParticipant()); err == nil && !j.IsEmpty() {
			who = j
		}
		if _, t, ok := a.castVote(id, a.voter(who, k.GetFromMe()), u.GetVote().GetSelectedOptions()); ok {
			text = t
		}
	}
	return text
}

func (a *waAccount) votePoll(id string, picks []int) error {
	if err := a.init(); err != nil {
		return err
	}
	a.mu.Lock()
	p := a.pollsLocked()[id]
	a.mu.Unlock()
	if p == nil {
		return fmt.Errorf("this poll arrived before voting was supported; vote on your phone")
	}
	chat, err := types.ParseJID(p.Chat)
	if err != nil {
		return err
	}
	sender, err := types.ParseJID(p.Sender)
	if err != nil {
		return err
	}
	names := []string{}
	for _, i := range picks {
		if i >= 0 && i < len(p.Options) {
			names = append(names, p.Options[i])
		}
	}
	ctx := context.Background()
	msg, err := a.client.BuildPollVote(ctx, &types.MessageInfo{ID: id, MessageSource: types.MessageSource{Chat: chat, Sender: sender, IsFromMe: p.FromMe, IsGroup: chat.Server == types.GroupServer}}, names)
	if err != nil {
		return err
	}
	if _, err = a.client.SendMessage(ctx, chat, msg); err != nil {
		return err
	}
	if c, text, ok := a.castVote(id, "me", whatsmeow.HashPollOptions(names)); ok {
		emit("poll", a.id, map[string]any{"chat": c, "id": id, "text": text})
	}
	return nil
}

func (a *waAccount) sendPoll(chat, question string, options []string, multi bool) error {
	if err := a.init(); err != nil {
		return err
	}
	jid, err := parseJID(chat)
	if err != nil {
		return err
	}
	max := 1
	if multi {
		max = 0
	}
	msg := a.client.BuildPollCreation(question, options, max)
	resp, err := a.client.SendMessage(context.Background(), jid, msg)
	if err != nil {
		return err
	}
	text := a.learnPoll(types.MessageInfo{ID: resp.ID, Timestamp: resp.Timestamp, MessageSource: types.MessageSource{Chat: jid, Sender: resp.Sender, IsFromMe: true}}, msg.GetPollCreationMessage())
	a.sent(chat, resp, text)
	return nil
}

// sent shows a message that this device has just sent.
func (a *waAccount) sent(chat string, resp whatsmeow.SendResponse, text string) {
	m := jMsg{ID: resp.ID, Out: true, Text: text, Time: hm(resp.Timestamp), Date: dmy(resp.Timestamp), TS: resp.Timestamp.UnixMilli()}
	emit("message", a.id, map[string]any{"chat": chat, "msg": m})
	emit("chat", a.id, map[string]any{"chat": jChat{ID: chat, Preview: preview(m), Time: clock(resp.Timestamp), TS: m.TS}})
}

// SendPoll sends a poll; options is a JSON array of texts.
func SendPoll(acc, network, chat, question, options string, multi bool) error {
	var opts []string
	if err := json.Unmarshal([]byte(options), &opts); err != nil || len(opts) < 2 {
		return fmt.Errorf("a poll needs at least two options")
	}
	switch network {
	case "whatsapp":
		return waEnsure(acc).sendPoll(chat, question, opts, multi)
	case "telegram":
		return tgEnsure(acc).sendPoll(chat, question, opts, multi)
	}
	return fmt.Errorf("polls are not supported on this network")
}

// VotePoll votes for the options with these numbers (a JSON array); an empty array takes the vote back.
func VotePoll(acc, network, chat, msgID, picks string) error {
	var p []int
	if err := json.Unmarshal([]byte(picks), &p); err != nil {
		return err
	}
	switch network {
	case "whatsapp":
		return waEnsure(acc).votePoll(msgID, p)
	case "telegram":
		return tgEnsure(acc).votePoll(chat, msgID, p)
	}
	return fmt.Errorf("polls are not supported on this network")
}
