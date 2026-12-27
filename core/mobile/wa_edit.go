package mobile

import (
	"context"

	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/types/events"
)

// changed handles messages that were edited or taken back.
func (a *waAccount) changed(e *events.Message, pm *waE2E.ProtocolMessage) {
	id, chat := pm.GetKey().GetID(), e.Info.Chat.String()
	if pm.GetType() == waE2E.ProtocolMessage_EPHEMERAL_SETTING {
		by := ""
		if !e.Info.IsFromMe {
			by = a.senderName(e.Info.Sender, e.Info.SenderAlt, e.Info.PushName)
		}
		a.waNote(e.Info.Chat, "timer", &by, []string{}, "", int64(pm.GetEphemeralExpiration()), e.Info.Timestamp)
		return
	}
	if id == "" {
		return
	}
	switch pm.GetType() {
	case waE2E.ProtocolMessage_REVOKE:
		emit("revoked", a.id, map[string]any{"chat": chat, "ids": []string{id}, "mine": e.Info.IsFromMe})
	case waE2E.ProtocolMessage_MESSAGE_EDIT:
		if t := editedText(pm.GetEditedMessage()); t != "" {
			emit("edited", a.id, map[string]any{"chat": chat, "id": id, "text": a.named(t, contextOf(pm.GetEditedMessage()).GetMentionedJID())})
		}
	}
}

// editedText is the new text of an edited message, or the new caption of a photo, video or file.
func editedText(m *waE2E.Message) string {
	if t, _ := textOf(m); t != "" {
		return t
	}
	for _, t := range []string{m.GetImageMessage().GetCaption(), m.GetVideoMessage().GetCaption(), m.GetDocumentMessage().GetCaption(),
		m.GetDocumentWithCaptionMessage().GetMessage().GetDocumentMessage().GetCaption()} {
		if t != "" {
			return t
		}
	}
	return ""
}

// sealedEdit handles the newer form of an edit, which is encrypted with the key of the message it changes.
func (a *waAccount) sealedEdit(e *events.Message) {
	sm := e.Message.GetSecretEncryptedMessage()
	if sm.GetSecretEncType() != waE2E.SecretEncryptedMessage_MESSAGE_EDIT {
		return
	}
	m, err := a.client.DecryptSecretEncryptedMessage(context.Background(), e)
	if err != nil {
		fail(a.id, "edit", err)
		return
	}
	if w := m.GetEditedMessage().GetMessage(); w != nil {
		m = w
	}
	if pm := m.GetProtocolMessage(); pm != nil {
		m = pm.GetEditedMessage()
	}
	if t := editedText(m); t != "" {
		emit("edited", a.id, map[string]any{"chat": e.Info.Chat.String(), "id": sm.GetTargetMessageKey().GetID(), "text": a.named(t, contextOf(m).GetMentionedJID())})
	}
}
