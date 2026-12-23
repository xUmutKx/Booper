package mobile

import (
	"fmt"
	"strconv"
	"time"

	"github.com/gotd/td/tg"
)

// ---- polls ----

type tgPoll struct {
	chat   string
	msgID  int
	poll   tg.Poll
	votes  map[string]int
	chosen map[string]bool
}

func (p *tgPoll) take(r tg.PollResults) {
	res, ok := r.GetResults()
	if !ok {
		return
	}
	p.votes = map[string]int{}
	if !r.Min { // a shortened update does not tell what the user chose
		p.chosen = map[string]bool{}
	}
	for _, x := range res {
		p.votes[string(x.Option)] = x.Voters
		if x.Chosen {
			p.chosen[string(x.Option)] = true
		}
	}
}

func (p *tgPoll) options() (names []string, keys [][]byte) {
	for _, c := range p.poll.Answers {
		if o, ok := c.(*tg.PollAnswer); ok {
			names, keys = append(names, o.Text.Text), append(keys, o.Option)
		}
	}
	return
}

func (p *tgPoll) text() string {
	names, keys := p.options()
	opts := make([]pollOption, len(names))
	for i := range names {
		opts[i] = pollOption{name: names[i], votes: -1, chosen: p.chosen[string(keys[i])]}
		if n, ok := p.votes[string(keys[i])]; ok {
			opts[i].votes = n
		} else if len(p.votes) > 0 {
			opts[i].votes = 0
		}
	}
	return pollText(p.poll.Question.Text, opts, p.poll.MultipleChoice, p.poll.Quiz, p.poll.Closed)
}

func (a *tgAccount) learnPoll(chat string, msgID int, poll tg.Poll, res tg.PollResults) string {
	a.mu.Lock()
	defer a.mu.Unlock()
	if a.polls == nil {
		a.polls = map[int64]*tgPoll{}
	}
	p := &tgPoll{chat: chat, msgID: msgID, poll: poll, votes: map[string]int{}, chosen: map[string]bool{}}
	if old := a.polls[poll.ID]; old != nil && res.Min {
		p.chosen = old.chosen
	}
	p.take(res)
	a.polls[poll.ID] = p
	return p.text()
}

func (a *tgAccount) pollUpdate(u *tg.UpdateMessagePoll) {
	a.mu.Lock()
	p := a.polls[u.PollID]
	text := ""
	if p != nil {
		if np, ok := u.GetPoll(); ok {
			p.poll = np
		}
		p.take(u.Results)
		text = p.text()
	}
	a.mu.Unlock()
	if p != nil {
		emit("poll", a.id, map[string]any{"chat": p.chat, "id": strconv.Itoa(p.msgID), "text": text})
	}
}

func (a *tgAccount) findPoll(chat string, msgID int) *tgPoll {
	a.mu.Lock()
	defer a.mu.Unlock()
	for _, p := range a.polls {
		if p.chat == chat && p.msgID == msgID {
			return p
		}
	}
	return nil
}

func (a *tgAccount) votePoll(chat, msgID string, picks []int) error {
	if err := a.waitReady(); err != nil {
		return err
	}
	id, err := strconv.Atoi(msgID)
	if err != nil {
		return err
	}
	peer, err := a.inputPeer(chat)
	if err != nil {
		return err
	}
	p := a.findPoll(chat, id)
	if p == nil { // not read since the app started
		a.history(chat, 100)
		if p = a.findPoll(chat, id); p == nil {
			return fmt.Errorf("poll not found")
		}
	}
	a.mu.Lock()
	_, keys := p.options()
	voted := len(p.chosen) > 0
	a.mu.Unlock()
	opts := [][]byte{}
	for _, i := range picks {
		if i >= 0 && i < len(keys) {
			opts = append(opts, keys[i])
		}
	}
	send := func(o [][]byte) error {
		upd, err := a.api.MessagesSendVote(a.ctx, &tg.MessagesSendVoteRequest{Peer: peer, MsgID: id, Options: o})
		if err != nil {
			return err
		}
		for _, u := range updatesOf(upd) {
			if x, ok := u.(*tg.UpdateMessagePoll); ok {
				a.pollUpdate(x)
			}
		}
		return nil
	}
	// a vote is changed by taking it back first
	if voted && len(opts) > 0 {
		if err := send([][]byte{}); err != nil {
			return err
		}
	}
	return send(opts)
}

func (a *tgAccount) sendPoll(chat, question string, options []string, multi bool) error {
	if err := a.waitReady(); err != nil {
		return err
	}
	peer, err := a.inputPeer(chat)
	if err != nil {
		return err
	}
	poll := tg.Poll{ID: randID(), MultipleChoice: multi, Question: tg.TextWithEntities{Text: question, Entities: []tg.MessageEntityClass{}}}
	for _, o := range options {
		poll.Answers = append(poll.Answers, &tg.InputPollAnswer{Text: tg.TextWithEntities{Text: o, Entities: []tg.MessageEntityClass{}}})
	}
	_, err = a.api.MessagesSendMedia(a.ctx, &tg.MessagesSendMediaRequest{Peer: peer, Media: &tg.InputMediaPoll{Poll: poll}, RandomID: randID()})
	if err == nil {
		go func() { time.Sleep(time.Second); a.history(chat, 20) }()
	}
	return err
}

func updatesOf(u tg.UpdatesClass) []tg.UpdateClass {
	switch x := u.(type) {
	case *tg.Updates:
		return x.Updates
	case *tg.UpdatesCombined:
		return x.Updates
	case *tg.UpdateShort:
		return []tg.UpdateClass{x.Update}
	}
	return nil
}

// ---- edits and live locations ----

func (a *tgAccount) edited(m *tg.Message) {
	k := peerKey(m.PeerID)
	if k == "" {
		return
	}
	jm := a.toMsg(m, true)
	if jm.Text != "" {
		emit("edited", a.id, map[string]any{"chat": k, "id": jm.ID, "text": jm.Text})
	}
}

// sendLocation sends a location; a live one is started with seq 1 and moved by editing its message.
func (a *tgAccount) sendLocation(chat string, lat, lng float64, live bool, seq int64, period int) error {
	if err := a.waitReady(); err != nil {
		return err
	}
	peer, err := a.inputPeer(chat)
	if err != nil {
		return err
	}
	at := &tg.InputGeoPoint{Lat: lat, Long: lng}
	if period < 60 {
		period = 15 * 60 // Telegram takes nothing shorter than a minute
	}
	if period > 86400 {
		period = 86400
	}
	a.mu.Lock()
	id := a.liveMsg[chat]
	a.mu.Unlock()
	if live && seq > 1 && id > 0 {
		req := &tg.MessagesEditMessageRequest{Peer: peer, ID: id}
		req.SetMedia(&tg.InputMediaGeoLive{GeoPoint: at, Period: period})
		if _, err = a.api.MessagesEditMessage(a.ctx, req); err == nil {
			emit("edited", a.id, map[string]any{"chat": chat, "id": strconv.Itoa(id), "text": liveText(lat, lng, time.Now(), period)})
		} else if tg.IsMessageNotModified(err) {
			err = nil // standing still
		}
		return err
	}
	var media tg.InputMediaClass = &tg.InputMediaGeoPoint{GeoPoint: at}
	if live {
		media = &tg.InputMediaGeoLive{GeoPoint: at, Period: period}
	}
	rnd := randID()
	upd, err := a.api.MessagesSendMedia(a.ctx, &tg.MessagesSendMediaRequest{Peer: peer, Media: media, RandomID: rnd})
	if err != nil {
		return err
	}
	for _, u := range updatesOf(upd) {
		if x, ok := u.(*tg.UpdateMessageID); ok && x.RandomID == rnd && live {
			a.mu.Lock()
			if a.liveMsg == nil {
				a.liveMsg = map[string]int{}
			}
			a.liveMsg[chat] = x.ID
			a.mu.Unlock()
		}
	}
	go func() { time.Sleep(time.Second); a.history(chat, 20) }()
	return nil
}

func (a *tgAccount) stopLocation(chat string) error {
	a.mu.Lock()
	id := a.liveMsg[chat]
	delete(a.liveMsg, chat)
	a.mu.Unlock()
	if id == 0 {
		return nil
	}
	if err := a.waitReady(); err != nil {
		return err
	}
	peer, err := a.inputPeer(chat)
	if err != nil {
		return err
	}
	req := &tg.MessagesEditMessageRequest{Peer: peer, ID: id}
	req.SetMedia(&tg.InputMediaGeoLive{Stopped: true, GeoPoint: &tg.InputGeoPointEmpty{}})
	_, err = a.api.MessagesEditMessage(a.ctx, req)
	return err
}

// viewed tells Telegram that a view-once message was opened, so it goes away on both sides.
func (a *tgAccount) viewed(id string) error {
	n, err := strconv.Atoi(id)
	if err != nil {
		return err
	}
	if err := a.waitReady(); err != nil {
		return err
	}
	_, err = a.api.MessagesReadMessageContents(a.ctx, []int{n})
	return err
}

func (a *tgAccount) revoked(chat string, ids []int) {
	l := make([]string, 0, len(ids))
	for _, id := range ids {
		l = append(l, strconv.Itoa(id))
	}
	emit("revoked", a.id, map[string]any{"chat": chat, "ids": l})
}
