package mobile

// WhatsApp channels (newsletters): followed ones are listed, their messages shown, only admins write.

import (
	"context"
	"sort"
	"strings"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
)

const waChannelLink = "whatsapp.com/channel/"

func (a *waAccount) channelInfo(jid types.JID) (name string, muted bool) {
	a.mu.Lock()
	defer a.mu.Unlock()
	return a.chanName[jid.String()], a.chanMute[jid.String()]
}

// channel remembers a channel, shows it in the list and tells whether the user may post in it.
func (a *waAccount) channel(n *types.NewsletterMetadata) {
	chat := n.ID.String()
	name := n.ThreadMeta.Name.Text
	role, muted := types.NewsletterRoleSubscriber, false
	if v := n.ViewerMeta; v != nil {
		role, muted = v.Role, v.Mute == types.NewsletterMuteOn
	}
	a.mu.Lock()
	if a.chanName == nil {
		a.chanName, a.chanMute = map[string]string{}, map[string]bool{}
	}
	a.chanName[chat], a.chanMute[chat] = name, muted
	a.mu.Unlock()
	emit("channel", a.id, map[string]any{"chat": jChat{ID: chat, Title: name, Muted: muted, Group: true}})
	emitPosting(a.id, chat, role == types.NewsletterRoleAdmin || role == types.NewsletterRoleOwner, true)
}

// channels loads the followed channels and their newest messages.
func (a *waAccount) channels() {
	list, err := a.client.GetSubscribedNewsletters(context.Background())
	if err != nil {
		fail(a.id, "channels", err)
		return
	}
	for _, n := range list {
		a.channel(n)
		a.channelHistory(n.ID, 30)
		var pic string
		if p := n.ThreadMeta.Picture; p != nil && p.URL != "" {
			pic = p.URL
		} else if p := n.ThreadMeta.Preview; p.URL != "" {
			pic = p.URL
		} else if p.DirectPath != "" {
			pic = "https://pps.whatsapp.net" + p.DirectPath
		}
		if pic != "" {
			emit("avatar", a.id, map[string]any{"chat": n.ID.String(), "url": pic})
		}
		time.Sleep(200 * time.Millisecond)
	}
}

func (a *waAccount) channelHistory(jid types.JID, limit int) {
	list, err := a.client.GetNewsletterMessages(context.Background(), jid, &whatsmeow.GetNewsletterMessagesParams{Count: limit})
	if err != nil {
		fail(a.id, "channel history", err)
		return
	}
	msgs := a.channelMsgs(jid, list)
	if len(msgs) == 0 {
		return
	}
	sort.Slice(msgs, func(i, j int) bool { return msgs[i].TS < msgs[j].TS })
	chat := jid.String()
	emit("messages", a.id, map[string]any{"chat": chat, "msgs": msgs})
	last := msgs[len(msgs)-1]
	at := time.UnixMilli(last.TS)
	emit("preview", a.id, map[string]any{"chat": jChat{ID: chat, Preview: preview(last), Time: clock(at), TS: last.TS}})
}

func (a *waAccount) channelMsgs(jid types.JID, list []*types.NewsletterMessage) []jMsg {
	var msgs []jMsg
	for _, n := range list {
		if n.Message == nil {
			continue
		}
		e := &events.Message{Info: types.MessageInfo{MessageSource: types.MessageSource{Chat: jid, Sender: jid},
			ID: n.MessageID, ServerID: n.MessageServerID, Timestamp: n.Timestamp}, RawMessage: n.Message}
		if m, ok := a.toMsg(e.UnwrapRaw()); ok {
			msgs = append(msgs, m)
		}
	}
	return msgs
}

// channelServerID is the number a channel message is reacted to with.
func (a *waAccount) channelServerID(id string) types.MessageServerID {
	a.mu.Lock()
	defer a.mu.Unlock()
	return a.serverIDs[id]
}

// followChannel follows the channel of an invite link and returns its id.
func (a *waAccount) followChannel(link string) (string, error) {
	n, err := a.client.GetNewsletterInfoWithInvite(context.Background(), channelCode(link))
	if err != nil {
		return "", err
	}
	if err = a.client.FollowNewsletter(context.Background(), n.ID); err != nil {
		return "", err
	}
	a.channel(n)
	// a channel just followed speaks up: the server starts it muted
	if err := a.client.NewsletterToggleMute(context.Background(), n.ID, false); err == nil {
		a.mu.Lock()
		a.chanMute[n.ID.String()] = false
		a.mu.Unlock()
		emit("channel", a.id, map[string]any{"chat": jChat{ID: n.ID.String(), Title: n.ThreadMeta.Name.Text, Muted: false, Group: true}})
	}
	go a.channelHistory(n.ID, 30)
	return n.ID.String(), nil
}

func channelCode(link string) string {
	code := link[strings.Index(link, waChannelLink)+len(waChannelLink):]
	return strings.TrimSpace(strings.SplitN(strings.SplitN(code, "?", 2)[0], "/", 2)[0])
}

// ChannelMute switches the sound of a followed channel on or off, in the account itself.
func ChannelMute(acc, chat string, mute bool) error {
	a := waEnsure(acc)
	if err := a.init(); err != nil {
		return err
	}
	jid, err := types.ParseJID(chat)
	if err != nil {
		return err
	}
	if err = a.client.NewsletterToggleMute(context.Background(), jid, mute); err != nil {
		return err
	}
	a.mu.Lock()
	if a.chanMute != nil {
		a.chanMute[chat] = mute
	}
	a.mu.Unlock()
	return nil
}
