package mobile

import (
	"context"
	"net/url"
	"sort"
	"strconv"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/types"
)

// LoadOlder asks for the messages before one the app knows (emitted as "messages"). The app names that message, as what was
// loaded earlier is not known here after a restart. "older" then tells how many came; WhatsApp's come from the phone, or never.
func LoadOlder(acc, network, chat, msgID string, ts int64, out bool, limit int) {
	go func() {
		n := 0
		var err error
		switch network {
		case "telegram":
			n, err = tgEnsure(acc).older(chat, msgID, limit)
		case "instagram":
			n, err = igEnsure(acc).older(chat, msgID, limit)
		case "discord":
			n, err = dcEnsure(acc).older(chat, msgID, limit)
		case "signal":
			n, err = sgEnsure(acc).older(chat, ts, limit)
		case "whatsapp":
			var wait bool
			n, wait, err = waEnsure(acc).older(chat, msgID, ts, out, limit)
			if wait && err == nil {
				return
			}
		}
		fail(acc, "older", err)
		emit("older", acc, map[string]any{"chat": chat, "n": n, "failed": err != nil})
	}()
}

func (a *tgAccount) older(chat, msgID string, limit int) (int, error) {
	id, err := strconv.Atoi(msgID)
	if err != nil {
		return 0, err
	}
	// a page may hold nothing but notes like "joined the group"
	for i := 0; i < 5; i++ {
		msgs, last, err := a.page(chat, id, limit)
		if err != nil {
			return 0, err
		}
		if len(msgs) > 0 {
			emit("messages", a.id, map[string]any{"chat": chat, "msgs": msgs})
			return len(msgs), nil
		}
		if last == 0 || last >= id {
			return 0, nil
		}
		id = last
	}
	return 0, nil
}

func (a *igAccount) older(chat, msgID string, limit int) (int, error) {
	a.mu.Lock()
	cursor := a.cursors[msgID]
	a.mu.Unlock()
	if cursor == "" {
		cursor = msgID
	}
	for i := 0; i < 5; i++ {
		res, _, err := a.do("GET", "direct_v2/threads/"+url.PathEscape(chat)+"/?visual_message_return_type=unseen&direction=older&limit="+strconv.Itoa(max(limit, 20))+"&cursor="+url.QueryEscape(cursor), nil)
		if err != nil {
			return 0, err
		}
		th := obj(res["thread"])
		// the newest message of this page is not the newest of the chat
		a.mu.Lock()
		newest := a.lastIDs[chat]
		a.mu.Unlock()
		_, all, _ := a.thread(th)
		next := str(th["oldest_cursor"])
		var msgs []jMsg
		for _, m := range all {
			if m.ID != msgID {
				msgs = append(msgs, m)
			}
		}
		a.mu.Lock()
		a.lastIDs[chat] = newest
		if len(msgs) > 0 && next != "" {
			if a.cursors == nil {
				a.cursors = map[string]string{}
			}
			a.cursors[msgs[0].ID] = next
		}
		a.mu.Unlock()
		if len(msgs) > 0 {
			emit("messages", a.id, map[string]any{"chat": chat, "msgs": msgs})
			return len(msgs), nil
		}
		if next == "" || next == cursor || th["has_older"] == false {
			return 0, nil
		}
		cursor = next
	}
	return 0, nil
}

func (a *dcAccount) older(chat, msgID string, limit int) (int, error) {
	out, err := a.page(chat, msgID, min(max(limit, 20), 100))
	if len(out) > 0 {
		emit("messages", a.id, map[string]any{"chat": chat, "msgs": out})
	}
	return len(out), err
}

func (a *sgAccount) older(chat string, ts int64, limit int) (int, error) {
	if _, err := a.client(); err != nil {
		return 0, err
	}
	out := a.page(chat, ts, limit)
	if len(out) > 0 {
		emit("messages", a.id, map[string]any{"chat": chat, "msgs": out})
	}
	return len(out), nil
}

// older asks the phone, which answers with a history sync some seconds later if it is reachable; true when that is awaited.
func (a *waAccount) older(chat, msgID string, ts int64, out bool, limit int) (int, bool, error) {
	if err := a.init(); err != nil {
		return 0, false, err
	}
	jid, err := parseJID(chat)
	if err != nil {
		return 0, false, err
	}
	ctx := context.Background()
	if jid.Server == types.NewsletterServer {
		n, err := a.olderInChannel(jid, msgID, ts, limit)
		return n, false, err
	}
	// the phone may keep the chat under the hidden id of the person; the one it does not know stays unanswered
	ids := []types.JID{jid}
	if lids := a.client.Store.LIDs; lids != nil {
		var other types.JID
		if jid.Server == types.DefaultUserServer {
			other, _ = lids.GetLIDForPN(ctx, jid)
		} else if jid.Server == types.HiddenUserServer {
			other, _ = lids.GetPNForLID(ctx, jid)
		}
		if !other.IsEmpty() {
			ids = append(ids, other.ToNonAD())
			if jid.Server == types.HiddenUserServer { // the number is what phones mostly go by
				ids[0], ids[1] = ids[1], ids[0]
			}
		}
	}
	sent := false
	for _, id := range ids {
		if _, e := a.client.SendPeerMessage(ctx, a.client.BuildHistorySyncRequest(anchor(id, msgID, ts, out), min(max(limit, 20), 50))); e != nil {
			err = e
		} else {
			sent = true
		}
	}
	if sent {
		return 0, true, nil
	}
	return 0, false, err
}

// anchor is the oldest known message, in the form a request for what came before it wants.
func anchor(chat types.JID, msgID string, ts int64, out bool) *types.MessageInfo {
	return &types.MessageInfo{MessageSource: types.MessageSource{Chat: chat, IsFromMe: out}, ID: msgID, Timestamp: time.UnixMilli(ts)}
}

func (a *waAccount) olderInChannel(jid types.JID, msgID string, ts int64, limit int) (int, error) {
	before := a.channelServerID(msgID)
	// the numbers are not kept over a restart: go down from the newest until the known message is reached
	var from types.MessageServerID
	for i := 0; i < 5 && before == 0; i++ {
		l, err := a.channelPage(jid, from, 100)
		if err != nil {
			return 0, err
		}
		if before = a.channelServerID(msgID); len(l) == 0 || l[0].TS < ts {
			break
		}
		from = a.channelServerID(l[0].ID)
	}
	if before == 0 {
		return 0, nil
	}
	msgs, err := a.channelPage(jid, before, min(max(limit, 30), 100))
	if len(msgs) > 0 {
		emit("messages", a.id, map[string]any{"chat": jid.String(), "msgs": msgs})
	}
	return len(msgs), err
}

func (a *waAccount) channelPage(jid types.JID, before types.MessageServerID, limit int) ([]jMsg, error) {
	list, err := a.client.GetNewsletterMessages(context.Background(), jid, &whatsmeow.GetNewsletterMessagesParams{Count: limit, Before: before})
	if err != nil {
		return nil, err
	}
	msgs := a.channelMsgs(jid, list)
	sort.Slice(msgs, func(i, j int) bool { return msgs[i].TS < msgs[j].TS })
	return msgs, nil
}
