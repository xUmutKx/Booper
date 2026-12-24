package mobile

// Starred messages: WhatsApp keeps them on the account, so a star set here shows on the phone and the other way round.

import (
	"context"
	"time"

	"go.mau.fi/whatsmeow/appstate"
)

// StarMessage stars (or unstars) a message; out: it is one's own.
func StarMessage(acc, network, chat, msgID string, out, on bool) error {
	if network != "whatsapp" {
		return nil
	}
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
		if s, ok := a.senderOf(msgID); ok {
			sender = s
		}
	}
	ctx, cancel := context.WithTimeout(context.Background(), 40*time.Second)
	defer cancel()
	return a.client.SendAppState(ctx, appstate.BuildStar(jid, sender, msgID, out, on))
}
