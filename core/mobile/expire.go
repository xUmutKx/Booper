package mobile

import (
	"context"
	"fmt"
	"strconv"
	"time"

	"github.com/gotd/td/tg"
	"go.mau.fi/whatsmeow/types"
)

// ExpireMessage deletes one's own message for everyone and says whether that worked, so that a message
// sent for a limited time can be tried again later. WhatsApp and Telegram.
func ExpireMessage(acc, network, chat, msgID string) error {
	switch network {
	case "whatsapp":
		a := waEnsure(acc)
		if err := a.init(); err != nil {
			return err
		}
		jid, err := parseJID(chat)
		if err != nil {
			return err
		}
		ctx, cancel := context.WithTimeout(context.Background(), 40*time.Second)
		defer cancel()
		_, err = a.client.SendMessage(ctx, jid, a.client.BuildRevoke(jid, types.EmptyJID, msgID))
		return err
	case "telegram":
		a := tgEnsure(acc)
		if err := a.waitReady(); err != nil {
			return err
		}
		peer, err := a.inputPeer(chat)
		if err != nil {
			return err
		}
		id, err := strconv.Atoi(msgID)
		if err != nil {
			return err
		}
		if ch, ok := peer.(*tg.InputPeerChannel); ok {
			_, err = a.api.ChannelsDeleteMessages(a.ctx, &tg.ChannelsDeleteMessagesRequest{Channel: &tg.InputChannel{ChannelID: ch.ChannelID, AccessHash: ch.AccessHash}, ID: []int{id}})
		} else {
			_, err = a.api.MessagesDeleteMessages(a.ctx, &tg.MessagesDeleteMessagesRequest{Revoke: true, ID: []int{id}})
		}
		return err
	}
	return fmt.Errorf("not supported")
}
