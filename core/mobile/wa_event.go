package mobile

import (
	"context"
	"crypto/rand"
	"fmt"
	"strings"
	"time"

	"go.mau.fi/whatsmeow/proto/waE2E"
	"google.golang.org/protobuf/proto"
)

// eventText is how an event reads in the chat: its name, when and where.
func eventText(e *waE2E.EventMessage) string {
	lines := []string{"Event: " + e.GetName()}
	if e.GetIsCanceled() {
		lines[0] = "Event canceled: " + e.GetName()
	}
	if at := e.GetStartTime(); at > 0 {
		t := time.Unix(at, 0)
		lines = append(lines, dmy(t)+" "+hm(t))
	}
	if place := e.GetLocation().GetName(); place != "" {
		lines = append(lines, place)
	}
	if about := e.GetDescription(); about != "" {
		lines = append(lines, about)
	}
	if link := e.GetJoinLink(); link != "" {
		lines = append(lines, link)
	}
	return strings.Join(lines, "\n")
}

func (a *waAccount) sendEvent(chat, name, about, place string, start int64) error {
	if err := a.init(); err != nil {
		return err
	}
	jid, err := parseJID(chat)
	if err != nil {
		return err
	}
	secret := make([]byte, 32)
	if _, err = rand.Read(secret); err != nil {
		return err
	}
	ev := &waE2E.EventMessage{Name: proto.String(name), StartTime: proto.Int64(start), IsCanceled: proto.Bool(false)}
	if about != "" {
		ev.Description = proto.String(about)
	}
	if place != "" {
		ev.Location = &waE2E.LocationMessage{Name: proto.String(place), DegreesLatitude: proto.Float64(0), DegreesLongitude: proto.Float64(0)}
	}
	// answers to the event are locked with this key, so it goes along
	msg := &waE2E.Message{EventMessage: ev, MessageContextInfo: &waE2E.MessageContextInfo{MessageSecret: secret}}
	ctx, cancel := context.WithTimeout(context.Background(), 40*time.Second)
	defer cancel()
	resp, err := a.client.SendMessage(ctx, jid, msg)
	if err != nil {
		return err
	}
	a.sent(chat, resp, eventText(ev))
	return nil
}

// SendEvent invites a chat to an event starting at [start] (Unix seconds). Only WhatsApp has events of its own.
func SendEvent(acc, network, chat, name, about, place string, start int64) error {
	if network != "whatsapp" {
		return fmt.Errorf("not supported")
	}
	return waEnsure(acc).sendEvent(chat, name, about, place, start)
}
