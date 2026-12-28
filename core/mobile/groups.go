package mobile

// Group management for WhatsApp and Telegram: rename, description, members, admins, invite links.

import (
	"context"
	"encoding/json"
	"fmt"
	"os"
	"strconv"
	"strings"

	"github.com/gotd/td/telegram/uploader"
	"github.com/gotd/td/tg"
	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/types"
)

type groupPart struct {
	ID    string `json:"id"`
	Name  string `json:"name"`
	Phone string `json:"phone"`
	Admin bool   `json:"admin"`
	Me    bool   `json:"me"`
}

type groupInfo struct {
	Name        string      `json:"name"`
	Description string      `json:"description"`
	People      []groupPart `json:"people"`
	IAmAdmin    bool        `json:"iAmAdmin"`
	Announce    bool        `json:"announce"`
	Locked      bool        `json:"locked"`
}

// ---------- WhatsApp

func (a *waAccount) groupInfoFull(chat string) string {
	if a.init() != nil {
		return "{}"
	}
	jid, err := parseJID(chat)
	if err != nil || jid.Server != types.GroupServer {
		return "{}"
	}
	gi, err := a.client.GetGroupInfo(context.Background(), jid)
	if err != nil {
		return "{}"
	}
	a.learnParticipants(gi)
	out := groupInfo{Name: gi.Name, Description: gi.Topic, Announce: gi.IsAnnounce, Locked: gi.IsLocked}
	var me, meLID string
	if a.client.Store.ID != nil {
		me = a.client.Store.ID.User
	}
	meLID = a.client.Store.LID.User
	for _, p := range gi.Participants {
		name := a.senderName(p.JID, p.PhoneNumber, "")
		phone := p.PhoneNumber.User
		if phone == "" && p.JID.Server == types.DefaultUserServer {
			phone = p.JID.User
		}
		isMe := (me != "" && (p.JID.User == me || p.PhoneNumber.User == me)) || (meLID != "" && p.JID.User == meLID)
		admin := p.IsAdmin || p.IsSuperAdmin
		if isMe && admin {
			out.IAmAdmin = true
		}
		if isMe && a.client.Store.PushName != "" {
			name = a.client.Store.PushName
		}
		out.People = append(out.People, groupPart{ID: p.JID.String(), Name: name, Phone: phone, Admin: admin, Me: isMe})
	}
	b, _ := json.Marshal(out)
	return string(b)
}

func waMember(arg string) (types.JID, error) {
	arg = strings.TrimSpace(arg)
	if strings.Contains(arg, "@") {
		return types.ParseJID(arg)
	}
	d := strings.Map(func(r rune) rune {
		if r >= '0' && r <= '9' {
			return r
		}
		return -1
	}, arg)
	if len(d) < 7 {
		return types.JID{}, fmt.Errorf("invalid number")
	}
	return types.NewJID(d, types.DefaultUserServer), nil
}

func (a *waAccount) groupAction(chat, action, arg string) (string, error) {
	if err := a.init(); err != nil {
		return "", err
	}
	jid, err := parseJID(chat)
	if err != nil {
		return "", err
	}
	ctx := context.Background()
	change := func(c whatsmeow.ParticipantChange) (string, error) {
		var list []types.JID
		for _, x := range strings.Split(arg, ",") {
			if strings.TrimSpace(x) == "" {
				continue
			}
			m, err := waMember(x)
			if err != nil {
				return "", err
			}
			list = append(list, m)
		}
		if len(list) == 0 {
			return "", fmt.Errorf("no members")
		}
		res, err := a.client.UpdateGroupParticipants(ctx, jid, list, c)
		if err != nil {
			return "", err
		}
		// WhatsApp answers "done" even when it left somebody out; why stands with the person
		for _, p := range res {
			switch p.Error {
			case 0, 200:
			case 403:
				return "", fmt.Errorf("Only their contacts can add them; send the invite link")
			case 404:
				return "", fmt.Errorf("Not on WhatsApp")
			case 408:
				return "", fmt.Errorf("They left recently and cannot be added yet")
			case 409:
				return "", fmt.Errorf("Already in the group")
			default:
				return "", fmt.Errorf("WhatsApp: %d", p.Error)
			}
		}
		return "ok", nil
	}
	switch action {
	case "name":
		return "ok", a.client.SetGroupName(ctx, jid, arg)
	case "topic":
		return "ok", a.client.SetGroupTopic(ctx, jid, "", "", arg)
	case "photo":
		// arg is a JPEG file the app made
		b, err := os.ReadFile(arg)
		if err != nil {
			return "", err
		}
		_, err = a.client.SetGroupPhoto(ctx, jid, b)
		return "ok", err
	case "add":
		return change(whatsmeow.ParticipantChangeAdd)
	case "remove":
		return change(whatsmeow.ParticipantChangeRemove)
	case "promote":
		return change(whatsmeow.ParticipantChangePromote)
	case "demote":
		return change(whatsmeow.ParticipantChangeDemote)
	case "invite":
		return a.client.GetGroupInviteLink(ctx, jid, false)
	case "revoke":
		return a.client.GetGroupInviteLink(ctx, jid, true)
	case "announce":
		return "ok", a.client.SetGroupAnnounce(ctx, jid, arg == "1")
	case "locked":
		return "ok", a.client.SetGroupLocked(ctx, jid, arg == "1")
	}
	return "", fmt.Errorf("unsupported")
}

// ---------- Telegram

func (a *tgAccount) groupInfoFull(chat string) string {
	if a.waitReady() != nil {
		return "{}"
	}
	peer, err := a.inputPeer(chat)
	if err != nil {
		return "{}"
	}
	out := groupInfo{}
	out.Name, _ = a.peerTitle(chat)
	type pu struct {
		id    int64
		admin bool
	}
	var ps []pu
	switch p := peer.(type) {
	case *tg.InputPeerChat:
		full, err := a.api.MessagesGetFullChat(a.ctx, p.ChatID)
		if err != nil {
			return "{}"
		}
		a.absorbLists(full.Users, full.Chats)
		if cf, ok := full.FullChat.(*tg.ChatFull); ok {
			out.Description = cf.About
			if list, ok := cf.Participants.(*tg.ChatParticipants); ok {
				for _, x := range list.Participants {
					switch v := x.(type) {
					case *tg.ChatParticipant:
						ps = append(ps, pu{v.UserID, false})
					case *tg.ChatParticipantAdmin:
						ps = append(ps, pu{v.UserID, true})
					case *tg.ChatParticipantCreator:
						ps = append(ps, pu{v.UserID, true})
					}
				}
			}
		}
	case *tg.InputPeerChannel:
		ic := &tg.InputChannel{ChannelID: p.ChannelID, AccessHash: p.AccessHash}
		if full, err := a.api.ChannelsGetFullChannel(a.ctx, ic); err == nil {
			a.absorbLists(full.Users, full.Chats)
			if cf, ok := full.FullChat.(*tg.ChannelFull); ok {
				out.Description = cf.About
			}
		}
		if res, err := a.api.ChannelsGetParticipants(a.ctx, &tg.ChannelsGetParticipantsRequest{Channel: ic, Filter: &tg.ChannelParticipantsRecent{}, Limit: 200}); err == nil {
			if cp, ok := res.(*tg.ChannelsChannelParticipants); ok {
				a.absorbLists(cp.Users, cp.Chats)
				for _, x := range cp.Participants {
					switch v := x.(type) {
					case *tg.ChannelParticipant:
						ps = append(ps, pu{v.UserID, false})
					case *tg.ChannelParticipantSelf:
						ps = append(ps, pu{v.UserID, false})
					case *tg.ChannelParticipantAdmin:
						ps = append(ps, pu{v.UserID, true})
					case *tg.ChannelParticipantCreator:
						ps = append(ps, pu{v.UserID, true})
					}
				}
			}
		}
	default:
		return "{}"
	}
	a.mu.Lock()
	for _, x := range ps {
		gp := groupPart{ID: "u" + strconv.FormatInt(x.id, 10), Admin: x.admin, Me: x.id == a.selfID}
		if u, ok := a.users[x.id]; ok {
			gp.Name = strings.TrimSpace(u.FirstName + " " + u.LastName)
			if gp.Name == "" {
				gp.Name = "@" + u.Username
			}
			gp.Phone = u.Phone
		}
		if gp.Me && x.admin {
			out.IAmAdmin = true
		}
		out.People = append(out.People, gp)
	}
	a.mu.Unlock()
	b, _ := json.Marshal(out)
	return string(b)
}

// tgUser resolves "u123" (known user) or a @username.
func (a *tgAccount) tgUser(arg string) (*tg.InputUser, error) {
	arg = strings.TrimPrefix(strings.TrimSpace(arg), "@")
	if len(arg) > 1 && arg[0] == 'u' {
		if id, err := strconv.ParseInt(arg[1:], 10, 64); err == nil {
			a.mu.Lock()
			u, ok := a.users[id]
			a.mu.Unlock()
			if ok {
				return &tg.InputUser{UserID: id, AccessHash: u.AccessHash}, nil
			}
		}
	}
	res, err := a.api.ContactsResolveUsername(a.ctx, &tg.ContactsResolveUsernameRequest{Username: arg})
	if err != nil {
		return nil, err
	}
	a.absorbLists(res.Users, res.Chats)
	for _, x := range res.Users {
		if us, ok := x.(*tg.User); ok {
			return &tg.InputUser{UserID: us.ID, AccessHash: us.AccessHash}, nil
		}
	}
	return nil, fmt.Errorf("user not found")
}

func (a *tgAccount) groupAction(chat, action, arg string) (string, error) {
	if err := a.waitReady(); err != nil {
		return "", err
	}
	peer, err := a.inputPeer(chat)
	if err != nil {
		return "", err
	}
	var chatID int64
	var ch *tg.InputChannel
	switch p := peer.(type) {
	case *tg.InputPeerChat:
		chatID = p.ChatID
	case *tg.InputPeerChannel:
		ch = &tg.InputChannel{ChannelID: p.ChannelID, AccessHash: p.AccessHash}
	default:
		return "", fmt.Errorf("not a group")
	}
	switch action {
	case "name":
		if ch != nil {
			_, err = a.api.ChannelsEditTitle(a.ctx, &tg.ChannelsEditTitleRequest{Channel: ch, Title: arg})
		} else {
			_, err = a.api.MessagesEditChatTitle(a.ctx, &tg.MessagesEditChatTitleRequest{ChatID: chatID, Title: arg})
		}
		return "ok", err
	case "topic":
		_, err = a.api.MessagesEditChatAbout(a.ctx, &tg.MessagesEditChatAboutRequest{Peer: peer, About: arg})
		return "ok", err
	case "photo":
		f, err := uploader.NewUploader(a.api).FromPath(a.ctx, arg)
		if err != nil {
			return "", err
		}
		up := &tg.InputChatUploadedPhoto{}
		up.SetFile(f)
		if ch != nil {
			_, err = a.api.ChannelsEditPhoto(a.ctx, &tg.ChannelsEditPhotoRequest{Channel: ch, Photo: up})
		} else {
			_, err = a.api.MessagesEditChatPhoto(a.ctx, &tg.MessagesEditChatPhotoRequest{ChatID: chatID, Photo: up})
		}
		return "ok", err
	case "invite", "revoke":
		inv, err := a.api.MessagesExportChatInvite(a.ctx, &tg.MessagesExportChatInviteRequest{Peer: peer, LegacyRevokePermanent: action == "revoke"})
		if err != nil {
			return "", err
		}
		if x, ok := inv.(*tg.ChatInviteExported); ok {
			return x.Link, nil
		}
		return "", fmt.Errorf("no link")
	}
	u, err := a.tgUser(arg)
	if err != nil {
		return "", err
	}
	switch action {
	case "add":
		if ch != nil {
			_, err = a.api.ChannelsInviteToChannel(a.ctx, &tg.ChannelsInviteToChannelRequest{Channel: ch, Users: []tg.InputUserClass{u}})
		} else {
			_, err = a.api.MessagesAddChatUser(a.ctx, &tg.MessagesAddChatUserRequest{ChatID: chatID, UserID: u, FwdLimit: 50})
		}
	case "remove":
		if ch != nil {
			_, err = a.api.ChannelsEditBanned(a.ctx, &tg.ChannelsEditBannedRequest{Channel: ch, Participant: &tg.InputPeerUser{UserID: u.UserID, AccessHash: u.AccessHash}, BannedRights: tg.ChatBannedRights{ViewMessages: true}})
		} else {
			_, err = a.api.MessagesDeleteChatUser(a.ctx, &tg.MessagesDeleteChatUserRequest{ChatID: chatID, UserID: u})
		}
	case "promote", "demote":
		on := action == "promote"
		if ch != nil {
			rights := tg.ChatAdminRights{}
			if on {
				rights = tg.ChatAdminRights{ChangeInfo: true, DeleteMessages: true, BanUsers: true, InviteUsers: true, PinMessages: true, ManageCall: true}
			}
			_, err = a.api.ChannelsEditAdmin(a.ctx, &tg.ChannelsEditAdminRequest{Channel: ch, UserID: u, AdminRights: rights})
		} else {
			_, err = a.api.MessagesEditChatAdmin(a.ctx, &tg.MessagesEditChatAdminRequest{ChatID: chatID, UserID: u, IsAdmin: on})
		}
	default:
		return "", fmt.Errorf("unsupported")
	}
	return "ok", err
}
