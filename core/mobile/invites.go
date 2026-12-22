package mobile

// Invite link previews (name, description, member count, photo) before joining, and Instagram group creation.

import (
	"context"
	"encoding/json"
	"fmt"
	"net/url"
	"strings"
	"time"

	"github.com/gotd/td/tg"
)

type invitePreview struct {
	Name        string `json:"name"`
	Description string `json:"description"`
	Members     int    `json:"members"`
	Photo       string `json:"photo"` // local media file name, if any
	Channel     bool   `json:"channel"`
	Joined      bool   `json:"joined"`
}

// InvitePreview returns JSON {name, description, members, photo, channel, joined} for a WhatsApp or Telegram invite link.
func InvitePreview(acc, network, link string) (string, error) {
	var p invitePreview
	var err error
	switch network {
	case "whatsapp":
		p, err = waEnsure(acc).invitePreview(link)
	case "telegram":
		p, err = tgEnsure(acc).invitePreview(link)
	case "discord":
		p, err = dcInvite(link)
	default:
		return "", fmt.Errorf("unsupported network %s", network)
	}
	if err != nil {
		return "", err
	}
	b, _ := json.Marshal(p)
	return string(b), nil
}

func (a *waAccount) invitePreview(link string) (invitePreview, error) {
	if err := a.init(); err != nil {
		return invitePreview{}, err
	}
	if strings.Contains(link, waChannelLink) {
		n, err := a.client.GetNewsletterInfoWithInvite(context.Background(), channelCode(link))
		if err != nil {
			return invitePreview{}, err
		}
		return invitePreview{Name: n.ThreadMeta.Name.Text, Description: n.ThreadMeta.Description.Text, Members: n.ThreadMeta.SubscriberCount, Channel: true}, nil
	}
	code := link
	if i := strings.LastIndex(link, "/"); i >= 0 {
		code = link[i+1:]
	}
	code = strings.TrimSpace(strings.SplitN(code, "?", 2)[0])
	gi, err := a.client.GetGroupInfoFromLink(context.Background(), code)
	if err != nil {
		return invitePreview{}, err
	}
	return invitePreview{Name: gi.Name, Description: gi.Topic, Members: len(gi.Participants)}, nil
}

func (a *tgAccount) invitePreview(link string) (invitePreview, error) {
	if err := a.waitReady(); err != nil {
		return invitePreview{}, err
	}
	l := strings.TrimSpace(link)
	for _, pre := range []string{"https://", "http://", "www.", "t.me/", "telegram.me/", "tg://join?invite="} {
		l = strings.TrimPrefix(l, pre)
	}
	l = strings.SplitN(l, "?", 2)[0]
	hash := ""
	switch {
	case strings.HasPrefix(l, "+"):
		hash = strings.TrimPrefix(l, "+")
	case strings.HasPrefix(l, "joinchat/"):
		hash = strings.TrimPrefix(l, "joinchat/")
	}
	if hash != "" {
		inv, err := a.api.MessagesCheckChatInvite(a.ctx, hash)
		if err != nil {
			return invitePreview{}, err
		}
		switch x := inv.(type) {
		case *tg.ChatInvite:
			p := invitePreview{Name: x.Title, Description: x.About, Members: x.ParticipantsCount, Channel: x.Broadcast}
			if ph, ok := x.Photo.(*tg.Photo); ok {
				name := "tginv_" + safe(hash) + ".jpg"
				a.get(name, &tg.InputPhotoFileLocation{ID: ph.ID, AccessHash: ph.AccessHash, FileReference: ph.FileReference, ThumbSize: bestSize(ph)})
				p.Photo = name
			}
			return p, nil
		case *tg.ChatInviteAlready:
			p := invitePreview{Joined: true}
			if ch, ok := x.Chat.(*tg.Channel); ok {
				p.Name, p.Channel = ch.Title, ch.Broadcast
				p.Members, _ = ch.GetParticipantsCount()
			} else if c, ok := x.Chat.(*tg.Chat); ok {
				p.Name, p.Members = c.Title, c.ParticipantsCount
			}
			return p, nil
		case *tg.ChatInvitePeek:
			p := invitePreview{}
			if ch, ok := x.Chat.(*tg.Channel); ok {
				p.Name, p.Channel = ch.Title, ch.Broadcast
				p.Members, _ = ch.GetParticipantsCount()
			}
			return p, nil
		}
		return invitePreview{}, fmt.Errorf("unknown invite")
	}
	name := strings.SplitN(l, "/", 2)[0]
	res, err := a.api.ContactsResolveUsername(a.ctx, &tg.ContactsResolveUsernameRequest{Username: name})
	if err != nil {
		return invitePreview{}, err
	}
	a.absorbLists(res.Users, res.Chats)
	for _, c := range res.Chats {
		if ch, ok := c.(*tg.Channel); ok {
			p := invitePreview{Name: ch.Title, Channel: ch.Broadcast, Joined: !ch.Left}
			p.Members, _ = ch.GetParticipantsCount()
			if full, err := a.api.ChannelsGetFullChannel(a.ctx, &tg.InputChannel{ChannelID: ch.ID, AccessHash: ch.AccessHash}); err == nil {
				if cf, ok := full.FullChat.(*tg.ChannelFull); ok {
					p.Description = cf.About
					if cf.ParticipantsCount > 0 {
						p.Members = cf.ParticipantsCount
					}
				}
			}
			return p, nil
		}
	}
	for _, u := range res.Users {
		if x, ok := u.(*tg.User); ok {
			return invitePreview{Name: strings.TrimSpace(x.FirstName + " " + x.LastName)}, nil
		}
	}
	return invitePreview{}, fmt.Errorf("nothing found for %s", name)
}

// ---------- Instagram group creation

func (a *igAccount) createGroup(title, members string) (string, error) {
	if a.s.Auth == "" {
		return "", fmt.Errorf("not logged in")
	}
	var ids []string
	for _, u := range strings.Split(members, ",") {
		u = strings.TrimPrefix(strings.TrimSpace(u), "@")
		if u == "" {
			continue
		}
		// a person picked from the private chats: the chat says who it is with
		if t, ok := strings.CutPrefix(u, "thread:"); ok {
			res, _, err := a.do("GET", "direct_v2/threads/"+url.PathEscape(t)+"/?limit=1", nil)
			if err != nil {
				return "", err
			}
			us := arr(obj(res["thread"])["users"])
			if len(us) != 1 || str(obj(us[0])["pk"]) == "" {
				return "", fmt.Errorf("member not found")
			}
			ids = append(ids, str(obj(us[0])["pk"]))
			continue
		}
		res, _, err := a.do("GET", "users/"+url.PathEscape(u)+"/usernameinfo/", nil)
		if err != nil {
			return "", fmt.Errorf("%s: %v", u, err)
		}
		pk := str(obj(res["user"])["pk"])
		if pk == "" {
			pk = str(obj(res["user"])["pk_id"])
		}
		if pk == "" {
			return "", fmt.Errorf("user not found: %s", u)
		}
		ids = append(ids, pk)
	}
	if len(ids) == 0 {
		return "", fmt.Errorf("no valid members")
	}
	form := url.Values{"recipient_users": {`["` + strings.Join(ids, `","`) + `"]`}, "thread_title": {title}, "_uuid": {a.s.UUID}}
	res, _, err := a.do("POST", "direct_v2/create_group_thread/", form)
	if err != nil {
		return "", err
	}
	id := str(res["thread_id"])
	if id == "" {
		id = str(obj(res["thread"])["thread_id"])
	}
	if id == "" {
		return "", fmt.Errorf("instagram: %s", str(res["message"]))
	}
	now := time.Now()
	emit("chat", a.id, map[string]any{"chat": jChat{ID: id, Title: title, Group: true, Time: clock(now), TS: now.UnixMilli()}})
	return id, nil
}
