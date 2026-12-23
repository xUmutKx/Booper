package mobile

// Pinned messages (WhatsApp and Telegram pin them for everyone) and staying invisible.

import (
	"context"
	"fmt"
	"strconv"
	"strings"
	"sync/atomic"
	"time"

	"github.com/gotd/td/tg"
	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"
)

var invisible atomic.Bool

// SetInvisible keeps WhatsApp from being told that this phone is online. Others are still subscribed to;
// WhatsApp may hold their presence back from a client that is not online itself.
func SetInvisible(on bool) { invisible.Store(on) }

func (a *waAccount) online(ctx context.Context) {
	p := types.PresenceAvailable
	if invisible.Load() {
		p = types.PresenceUnavailable
	}
	_ = a.client.SendPresence(ctx, p)
}

// PinMessage pins (or unpins) a message of a chat for everyone in it; out: it is one's own.
func PinMessage(acc, network, chat, msgID string, out, on bool) error {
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
		sender := jid
		if out && a.client.Store.ID != nil {
			sender = a.client.Store.ID.ToNonAD()
		} else {
			a.mu.Lock()
			if s, ok := a.senders[msgID]; ok {
				sender = s
			}
			a.mu.Unlock()
		}
		kind, lasts := waE2E.PinInChatMessage_PIN_FOR_ALL, uint32(30*24*3600)
		if !on {
			kind, lasts = waE2E.PinInChatMessage_UNPIN_FOR_ALL, 0
		}
		msg := &waE2E.Message{
			PinInChatMessage:   &waE2E.PinInChatMessage{Key: a.client.BuildMessageKey(jid, sender, msgID), Type: kind.Enum(), SenderTimestampMS: proto.Int64(time.Now().UnixMilli())},
			MessageContextInfo: &waE2E.MessageContextInfo{MessageAddOnDurationInSecs: proto.Uint32(lasts)},
		}
		ctx, cancel := context.WithTimeout(context.Background(), 40*time.Second)
		defer cancel()
		_, err = a.client.SendMessage(ctx, jid, msg)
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
		_, err = a.api.MessagesUpdatePinnedMessage(a.ctx, &tg.MessagesUpdatePinnedMessageRequest{Silent: true, Unpin: !on, Peer: peer, ID: id})
		return err
	}
	return fmt.Errorf("not supported")
}

// PinnedIds lists the pinned messages of a Telegram chat, comma separated. WhatsApp tells of pins as they happen.
func PinnedIds(acc, network, chat string) string {
	if network != "telegram" {
		return ""
	}
	a := tgEnsure(acc)
	if a.waitReady() != nil {
		return ""
	}
	peer, err := a.inputPeer(chat)
	if err != nil {
		return ""
	}
	res, err := a.api.MessagesSearch(a.ctx, &tg.MessagesSearchRequest{Peer: peer, Filter: &tg.InputMessagesFilterPinned{}, Limit: 10})
	if err != nil {
		return ""
	}
	m, ok := res.AsModified()
	if !ok {
		return ""
	}
	var ids []string
	for _, x := range m.GetMessages() {
		ids = append(ids, strconv.Itoa(x.GetID()))
	}
	return strings.Join(ids, ",")
}
