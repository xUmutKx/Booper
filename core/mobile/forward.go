package mobile

// Passing a message on inside one network, without loading its file first.

import (
	"context"
	"fmt"
	"os"
	"strconv"
	"strings"

	"github.com/gotd/td/tg"
	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"
)

// ForwardMessage passes a message with a file on to another chat of the same account. name is the file's name here.
// An error means that nothing was sent, and that the file has to be loaded and sent the ordinary way.
func ForwardMessage(acc, network, from, msgID, to, name, text string) error {
	switch network {
	case "whatsapp":
		return waEnsure(acc).passOn(to, name, text)
	case "telegram":
		return tgEnsure(acc).passOn(from, msgID, to)
	}
	return fmt.Errorf("not supported")
}

// waStored makes a message again from what was kept about its file.
func waStored(name string, b []byte, text string) (*waE2E.Message, *jMedia, error) {
	ci := &waE2E.ContextInfo{IsForwarded: proto.Bool(true), ForwardingScore: proto.Uint32(1)}
	var caption *string
	if text != "" {
		caption = proto.String(text)
	}
	var out *waE2E.Message
	var key []byte
	var once bool
	md := &jMedia{}
	var err error
	switch {
	case strings.HasSuffix(name, ".mp4"):
		m := &waE2E.VideoMessage{}
		err = proto.Unmarshal(b, m)
		key, once = m.MediaKey, m.GetViewOnce()
		m.ContextInfo, m.Caption = ci, caption
		out = &waE2E.Message{VideoMessage: m}
		*md = jMedia{Type: "video", Dur: durStr(int(m.GetSeconds())), W: int(m.GetWidth()), H: int(m.GetHeight())}
	case strings.HasSuffix(name, ".ogg"):
		m := &waE2E.AudioMessage{}
		err = proto.Unmarshal(b, m)
		key, once = m.MediaKey, m.GetViewOnce()
		m.ContextInfo = ci
		out = &waE2E.Message{AudioMessage: m}
		*md = jMedia{Type: "audio", Dur: durStr(int(m.GetSeconds()))}
	case strings.HasSuffix(name, ".webp"):
		m := &waE2E.StickerMessage{}
		err = proto.Unmarshal(b, m)
		key = m.MediaKey
		m.ContextInfo = ci
		out = &waE2E.Message{StickerMessage: m}
		*md = jMedia{Type: "sticker", W: int(m.GetWidth()), H: int(m.GetHeight())}
	case strings.HasSuffix(name, ".jpg"):
		m := &waE2E.ImageMessage{}
		err = proto.Unmarshal(b, m)
		key, once = m.MediaKey, m.GetViewOnce()
		m.ContextInfo, m.Caption = ci, caption
		out = &waE2E.Message{ImageMessage: m}
		*md = jMedia{Type: "image", W: int(m.GetWidth()), H: int(m.GetHeight())}
	default:
		m := &waE2E.DocumentMessage{}
		err = proto.Unmarshal(b, m)
		key = m.MediaKey
		m.ContextInfo, m.Caption = ci, caption
		out = &waE2E.Message{DocumentMessage: m}
		*md = jMedia{Type: "file", Dur: m.GetFileName() + "|" + fileSize(int64(m.GetFileLength()))}
	}
	if err != nil {
		return nil, nil, err
	}
	if once {
		return nil, nil, fmt.Errorf("view once")
	}
	if len(key) == 0 { // files of channels are not encrypted, a chat cannot take them over
		return nil, nil, fmt.Errorf("no key")
	}
	return out, md, nil
}

func (a *waAccount) passOn(to, name, text string) error {
	if err := a.init(); err != nil {
		return err
	}
	jid, err := parseJID(to)
	if err != nil {
		return err
	}
	if jid.Server == types.NewsletterServer {
		return fmt.Errorf("a channel needs the file")
	}
	b, err := os.ReadFile(mediaPath(name) + ".pb")
	if err != nil {
		return err
	}
	msg, md, err := waStored(name, b, text)
	if err != nil {
		return err
	}
	resp, err := a.client.SendMessage(context.Background(), jid, msg)
	if err != nil {
		return err
	}
	// what is here of the file, all of it or the small preview, belongs to the new message too
	ext := name[strings.LastIndex(name, "."):]
	key := "wa_" + safe(resp.ID)
	for _, part := range []string{ext, ext + ".lq", ext + ".pb", ".thumb.jpg"} {
		if d, err := os.ReadFile(mediaPath(strings.TrimSuffix(name, ext) + part)); err == nil {
			_ = os.WriteFile(mediaPath(key+part), d, 0o600)
		}
	}
	md.Src = "bm:" + key + ext
	if md.Type == "video" {
		md.Src = "bm:" + key + ".thumb.jpg"
	}
	emit("message", a.id, map[string]any{"chat": to, "msg": jMsg{ID: resp.ID, Out: true, Text: text, Time: hm(resp.Timestamp), Date: dmy(resp.Timestamp), TS: resp.Timestamp.UnixMilli(), Media: []jMedia{*md}}})
	return nil
}

func (a *tgAccount) passOn(from, msgID, to string) error {
	if err := a.waitReady(); err != nil {
		return err
	}
	id, err := strconv.Atoi(msgID)
	if err != nil {
		return err
	}
	src, err := a.inputPeer(from)
	if err != nil {
		return err
	}
	dst, err := a.inputPeer(to)
	if err != nil {
		return err
	}
	if _, err = a.api.MessagesForwardMessages(a.ctx, &tg.MessagesForwardMessagesRequest{FromPeer: src, ID: []int{id}, RandomID: []int64{randID()}, ToPeer: dst, DropAuthor: true}); err != nil {
		return err
	}
	a.history(to, 20)
	return nil
}

// tgMediaMsg reads the chat and the message out of a file name made by toMsg.
func tgMediaMsg(acc, name string) (chat string, id int, ok bool) {
	s := strings.TrimPrefix(name, "tg_"+safe(acc)+"_")
	if s == name {
		return "", 0, false
	}
	if i := strings.Index(s, "."); i >= 0 {
		s = s[:i]
	}
	i := strings.LastIndex(s, "_")
	if i < 1 {
		return "", 0, false
	}
	id, err := strconv.Atoi(s[i+1:])
	return s[:i], id, err == nil && id > 0
}

// findLoc asks Telegram again where the file of a message is; those addresses last only for some hours.
func (a *tgAccount) findLoc(name string) tg.InputFileLocationClass {
	chat, id, ok := tgMediaMsg(a.id, name)
	if !ok || a.waitReady() != nil {
		return nil
	}
	peer, err := a.inputPeer(chat)
	if err != nil {
		return nil
	}
	ids := []tg.InputMessageClass{&tg.InputMessageID{ID: id}}
	var r tg.MessagesMessagesClass
	if ch, isCh := peer.(*tg.InputPeerChannel); isCh {
		r, err = a.api.ChannelsGetMessages(a.ctx, &tg.ChannelsGetMessagesRequest{Channel: &tg.InputChannel{ChannelID: ch.ChannelID, AccessHash: ch.AccessHash}, ID: ids})
	} else {
		r, err = a.api.MessagesGetMessages(a.ctx, ids)
	}
	if err != nil {
		return nil
	}
	mod, ok := r.AsModified()
	if !ok {
		return nil
	}
	for _, mc := range mod.GetMessages() {
		if m, ok := mc.(*tg.Message); ok && m.ID == id && peerKey(m.PeerID) == chat {
			a.mu.Lock()
			delete(a.locs, name)
			a.mu.Unlock()
			a.toMsg(m, true)
			a.mu.Lock()
			defer a.mu.Unlock()
			return a.locs[name]
		}
	}
	return nil
}
