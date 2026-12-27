package mobile

// Who has received and who has read a message in a group, person by person.

import (
	"context"
	"database/sql"
	"encoding/json"
	"fmt"
	"strconv"
	"sync"
	"time"

	"github.com/gotd/td/tg"
	"go.mau.fi/whatsmeow/types"
)

type jReader struct {
	ID    string `json:"id"`
	Name  string `json:"name"`
	Phone string `json:"phone"`
	Dl    int64  `json:"dl"`
	Seen  int64  `json:"seen"`
	Heard int64  `json:"heard,omitempty"` // listened to it, or opened it when it can be seen once
}

type jReaders struct {
	People   []jReader `json:"people"`
	ReadOnly bool      `json:"readOnly"` // the network tells nothing about delivery
}

type members struct {
	list []groupPart
	at   time.Time
}

var (
	membersMu sync.Mutex
	membersOf = map[string]members{}
)

// groupMembers is the member list without oneself, asked for at most every ten minutes.
func groupMembers(acc, network, chat string) []groupPart {
	key := acc + "|" + chat
	membersMu.Lock()
	m, ok := membersOf[key]
	membersMu.Unlock()
	if ok && time.Since(m.at) < 10*time.Minute {
		return m.list
	}
	var g groupInfo
	if json.Unmarshal([]byte(GroupDetails(acc, network, chat)), &g) != nil || len(g.People) == 0 {
		return m.list
	}
	var l []groupPart
	for _, p := range g.People {
		if !p.Me {
			l = append(l, p)
		}
	}
	membersMu.Lock()
	membersOf[key] = members{l, time.Now()}
	membersMu.Unlock()
	return l
}

type times struct{ dl, seen int64 }

// MessageReceipts lists the people of a group with when each of them received and read one of the user's messages.
func MessageReceipts(acc, network, chat, msgID string) (string, error) {
	out := jReaders{People: []jReader{}}
	var known map[string]times
	heard := map[string]int64{}
	key := func(p groupPart) string { return p.ID }
	name := func(id string) string { return "" }
	switch network {
	case "whatsapp":
		a := waEnsure(acc)
		if err := a.init(); err != nil {
			return "", err
		}
		a.flush()
		known = readReceipts(a.db, msgID)
		heard = readHeard(a.db, msgID)
		key = func(p groupPart) string {
			j, err := types.ParseJID(p.ID)
			if err != nil {
				return p.ID
			}
			alt := types.EmptyJID
			if p.Phone != "" {
				alt = types.NewJID(p.Phone, types.DefaultUserServer)
			}
			return a.plain(j, alt).String()
		}
		name = func(id string) string {
			j, _ := types.ParseJID(id)
			return a.senderName(j, types.EmptyJID, "")
		}
	case "signal":
		a := sgEnsure(acc)
		if err := a.open(); err != nil {
			return "", err
		}
		known = readReceipts(a.db, msgID)
		name = a.person
	case "telegram":
		a := tgEnsure(acc)
		l, err := a.readers(chat, msgID)
		if err != nil {
			return "", err
		}
		known, out.ReadOnly = l, true
		name = func(id string) string {
			n, _ := strconv.ParseInt(id[1:], 10, 64)
			return a.userName(n)
		}
	default:
		return "", fmt.Errorf("not supported on %s", network)
	}
	for _, p := range groupMembers(acc, network, chat) {
		k := key(p)
		t := known[k]
		delete(known, k)
		out.People = append(out.People, jReader{p.ID, p.Name, p.Phone, t.dl, t.seen, heard[k]})
	}
	// somebody who has left since, or a group whose list could not be loaded
	for id, t := range known {
		p := jReader{ID: id, Name: name(id), Dl: t.dl, Seen: t.seen, Heard: heard[id]}
		if j, err := types.ParseJID(id); err == nil && j.Server == types.DefaultUserServer {
			p.Phone = j.User
		}
		out.People = append(out.People, p)
	}
	b, err := json.Marshal(out)
	return string(b), err
}

func readReceipts(db *sql.DB, id string) map[string]times {
	out := map[string]times{}
	rows, err := db.Query(`SELECT who, dl, seen FROM booper_receipt WHERE id=?`, id)
	if err != nil {
		return out
	}
	defer rows.Close()
	for rows.Next() {
		var who string
		var t times
		if rows.Scan(&who, &t.dl, &t.seen) == nil {
			out[who] = t
		}
	}
	return out
}

// the first time counts: another device of the same person does not move it
const putReceipt = `INSERT INTO booper_receipt(id, who, dl, seen) VALUES(?,?,?,?) ON CONFLICT(id, who) DO UPDATE SET
	dl=CASE WHEN dl=0 OR (excluded.dl>0 AND excluded.dl<dl) THEN excluded.dl ELSE dl END,
	seen=CASE WHEN seen=0 OR (excluded.seen>0 AND excluded.seen<seen) THEN excluded.seen ELSE seen END`

// plain is one address for a person, whichever of the two WhatsApp used.
func (a *waAccount) plain(j, alt types.JID) types.JID {
	j = j.ToNonAD()
	if j.Server != types.HiddenUserServer {
		return j
	}
	a.mu.Lock()
	pn := a.lidPN[j.User]
	a.mu.Unlock()
	if pn.IsEmpty() && alt.Server == types.DefaultUserServer {
		pn = alt
	}
	if pn.IsEmpty() && a.client.Store.LIDs != nil {
		pn, _ = a.client.Store.LIDs.GetPNForLID(context.Background(), j)
	}
	if pn.User == "" {
		return j
	}
	return types.NewJID(pn.User, types.DefaultUserServer)
}

func (a *waAccount) received(ids []string, who, alt types.JID, dl, seen int64) {
	w := a.plain(who, alt).String()
	for _, id := range ids {
		a.put(putReceipt, id, w, dl, seen)
	}
}

// readers asks Telegram who read a message; it tells for groups of up to a hundred people and for a week.
func (a *tgAccount) readers(chat, msgID string) (map[string]times, error) {
	if err := a.waitReady(); err != nil {
		return nil, err
	}
	peer, err := a.inputPeer(chat)
	if err != nil {
		return nil, err
	}
	id, err := strconv.Atoi(msgID)
	if err != nil {
		return nil, err
	}
	l, err := a.api.MessagesGetMessageReadParticipants(a.ctx, &tg.MessagesGetMessageReadParticipantsRequest{Peer: peer, MsgID: id})
	if err != nil {
		return nil, err
	}
	out := map[string]times{}
	for _, r := range l {
		out["u"+strconv.FormatInt(r.UserID, 10)] = times{seen: int64(r.Date) * 1000}
	}
	return out, nil
}
