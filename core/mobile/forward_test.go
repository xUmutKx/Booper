package mobile

import (
	"testing"

	"go.mau.fi/whatsmeow/proto/waE2E"
	"google.golang.org/protobuf/proto"
)

func TestWaStored(t *testing.T) {
	b, _ := proto.Marshal(&waE2E.ImageMessage{MediaKey: []byte{1}, Caption: proto.String("old"), DirectPath: proto.String("/x"), Width: proto.Uint32(7)})
	m, md, err := waStored("wa_1.jpg", b, "new")
	if err != nil || m.GetImageMessage().GetCaption() != "new" || m.GetImageMessage().GetDirectPath() != "/x" || !m.GetImageMessage().GetContextInfo().GetIsForwarded() || md.W != 7 {
		t.Fatal(m, md, err)
	}
	if m, _, _ := waStored("wa_1.jpg", b, ""); m.GetImageMessage().Caption != nil {
		t.Fatal("an empty text must not leave the old caption")
	}
	once, _ := proto.Marshal(&waE2E.VideoMessage{MediaKey: []byte{1}, ViewOnce: proto.Bool(true)})
	if _, _, err := waStored("wa_2.mp4", once, ""); err == nil {
		t.Fatal("view once must not be passed on")
	}
	open, _ := proto.Marshal(&waE2E.DocumentMessage{})
	if _, _, err := waStored("wa_3.pdf", open, ""); err == nil {
		t.Fatal("a channel's file has no key")
	}
}

func TestTgMediaMsg(t *testing.T) {
	if c, id, ok := tgMediaMsg("a_b", "tg_"+safe("a_b")+"_u12_345.jpg"); !ok || c != "u12" || id != 345 {
		t.Fatal(c, id, ok)
	}
	if _, _, ok := tgMediaMsg("a", "wa_1.jpg"); ok {
		t.Fatal("not Telegram's")
	}
}
