package mobile

// What WhatsApp tells besides messages: who came and went in a group, its settings, the timer of disappearing
// messages, a changed security code, and who listened to or opened something.

import (
	"database/sql"
	"time"

	"go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
)

// waNote is one line between the messages. By and names are display names, "" stands for the user.
func (a *waAccount) waNote(chat types.JID, kind string, by *string, names []string, value string, n int64, at time.Time) {
	p := map[string]any{"chat": chat.String(), "kind": kind, "names": names, "value": value, "n": n, "ts": at.UnixMilli()}
	if by != nil {
		p["by"] = *by
	}
	emit("note", a.id, p)
}

func (a *waAccount) isMe(j types.JID) bool {
	return j.User != "" && (j.User == a.client.Store.LID.User || (a.client.Store.ID != nil && j.User == a.client.Store.ID.User))
}

// groupKind says in one word what happened; the people of a list are told apart from who did it.
func leaveKind(by *types.JID, who []types.JID) string {
	if by == nil || (len(who) == 1 && who[0].User == by.User) {
		return "left"
	}
	return "removed"
}

func joinKind(by *types.JID, who []types.JID, reason string) string {
	if reason == "invite" {
		return "link"
	}
	if by == nil || (len(who) == 1 && who[0].User == by.User) {
		return "joined"
	}
	return "added"
}

func (a *waAccount) groupNotes(e *events.GroupInfo) {
	if len(e.Join) > 0 {
		// their names come with the list of members
		a.mu.Lock()
		delete(a.learned, e.JID.User)
		a.mu.Unlock()
		a.learnGroup(e.JID)
	}
	name := func(j, alt types.JID) string {
		if a.isMe(j) || a.isMe(alt) {
			return ""
		}
		return a.senderName(j, alt, "")
	}
	var by *string
	if e.Sender != nil {
		alt := types.EmptyJID
		if e.SenderPN != nil {
			alt = *e.SenderPN
		}
		n := name(*e.Sender, alt)
		by = &n
	}
	names := func(l []types.JID) []string {
		out := []string{}
		for _, j := range l {
			out = append(out, name(j, types.EmptyJID))
		}
		return out
	}
	note := func(kind string, who []types.JID, value string, n int64) {
		a.waNote(e.JID, kind, by, names(who), value, n, e.Timestamp)
	}
	if len(e.Join) > 0 {
		note(joinKind(e.Sender, e.Join, e.JoinReason), e.Join, "", 0)
	}
	if len(e.Leave) > 0 {
		note(leaveKind(e.Sender, e.Leave), e.Leave, "", 0)
	}
	if len(e.Promote) > 0 {
		note("promoted", e.Promote, "", 0)
	}
	if len(e.Demote) > 0 {
		note("demoted", e.Demote, "", 0)
	}
	if e.Name != nil && e.Name.Name != "" {
		note("name", nil, e.Name.Name, 0)
	}
	if e.Topic != nil {
		note("topic", nil, e.Topic.Topic, 0)
	}
	if e.Announce != nil {
		note("announce", nil, "", yesNo(e.Announce.IsAnnounce))
	}
	if e.Locked != nil {
		note("locked", nil, "", yesNo(e.Locked.IsLocked))
	}
	if e.NewInviteLink != nil {
		note("newlink", nil, "", 0)
	}
	if e.Ephemeral != nil {
		n := int64(0)
		if e.Ephemeral.IsEphemeral {
			n = int64(e.Ephemeral.DisappearingTimer)
		}
		note("timer", nil, "", n)
	}
}

func yesNo(b bool) int64 {
	if b {
		return 1
	}
	return 0
}

const putHeard = `INSERT INTO booper_heard(id, who, at) VALUES(?,?,?) ON CONFLICT(id, who) DO UPDATE SET at=MIN(at, excluded.at)`

func readHeard(db *sql.DB, id string) map[string]int64 {
	out := map[string]int64{}
	rows, err := db.Query(`SELECT who, at FROM booper_heard WHERE id=?`, id)
	if err != nil {
		return out
	}
	defer rows.Close()
	for rows.Next() {
		var who string
		var at int64
		if rows.Scan(&who, &at) == nil {
			out[who] = at
		}
	}
	return out
}
