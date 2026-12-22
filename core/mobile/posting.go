package mobile

// Who may write where: channels and admin-only groups are read-only for everyone else.

import (
	"context"
	"strconv"

	"go.mau.fi/whatsmeow/types"
)

func emitPosting(acc, chat string, can, channel bool) {
	emit("posting", acc, map[string]any{"chat": chat, "can": can, "channel": channel})
}

// CheckPosting looks up whether the user may write in a chat and reports it as a "posting" event.
func CheckPosting(acc, network, chat string) {
	switch network {
	case "whatsapp":
		go waEnsure(acc).posting(chat)
	case "telegram":
		tgEnsure(acc).posting(chat)
	}
}

func (a *tgAccount) posting(chat string) {
	if len(chat) < 2 || chat[0] == 'u' {
		return
	}
	id, err := strconv.ParseInt(chat[1:], 10, 64)
	if err != nil {
		return
	}
	a.mu.Lock()
	can, channel, known := true, false, false
	switch chat[0] {
	case 'c':
		if c, ok := a.chats[id]; ok {
			known = true
			_, admin := c.GetAdminRights()
			if r, ok := c.GetDefaultBannedRights(); ok && !c.Creator && !admin {
				can = !r.SendMessages && !r.SendPlain
			}
		}
	case 'h':
		// a shortened entry does not carry the rights
		if c, ok := a.channels[id]; ok && !c.Min {
			known = true
			rights, admin := c.GetAdminRights()
			switch {
			case c.Creator:
			case c.Broadcast:
				channel = true
				can = admin && rights.PostMessages
			case admin:
			case c.Gigagroup:
				can = false
			default:
				if r, ok := c.GetBannedRights(); ok && (r.SendMessages || r.SendPlain) {
					can = false
				}
				if r, ok := c.GetDefaultBannedRights(); ok && (r.SendMessages || r.SendPlain) {
					can = false
				}
			}
		}
	}
	a.mu.Unlock()
	if known {
		emitPosting(a.id, chat, can, channel)
	}
}

// posting tells about WhatsApp channels and groups where only admins write.
func (a *waAccount) posting(chat string) {
	if a.init() != nil {
		return
	}
	jid, err := parseJID(chat)
	if err != nil {
		return
	}
	ctx := context.Background()
	switch jid.Server {
	case types.NewsletterServer:
		n, err := a.client.GetNewsletterInfo(ctx, jid)
		if err != nil || n == nil {
			return
		}
		a.channel(n)
	case types.GroupServer:
		g, err := a.client.GetGroupInfo(ctx, jid)
		if err != nil {
			return
		}
		a.groupPosting(g)
	}
}

func (a *waAccount) groupPosting(g *types.GroupInfo) {
	// a community itself is not a chat to write in either way; only announcement groups are closed
	can := !g.IsAnnounce
	if !can && a.client.Store.ID != nil {
		me, lid := a.client.Store.ID.User, a.client.Store.LID.User
		for _, p := range g.Participants {
			if (p.JID.User == me || p.PhoneNumber.User == me || (lid != "" && p.JID.User == lid)) && (p.IsAdmin || p.IsSuperAdmin) {
				can = true
			}
		}
	}
	emitPosting(a.id, g.JID.String(), can, false)
}
