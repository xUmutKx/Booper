package mobile

import (
	"testing"

	"booper/core/meowcaller"

	"go.mau.fi/whatsmeow/proto/waE2E"
	"google.golang.org/protobuf/proto"
)

func TestVoiceKeepsNewest(t *testing.T) {
	v := newVoice(nil)
	for i := range 20 {
		f := make([]float32, meowcaller.FrameSamples)
		f[0] = float32(i) / 100
		_ = v.WriteFrame(f)
	}
	if len(v.ear) != cap(v.ear) {
		t.Fatalf("%d pieces wait, want %d", len(v.ear), cap(v.ear))
	}
	if b := <-v.ear; len(b) != voiceFrame {
		t.Fatalf("a piece has %d bytes", len(b))
	}
	if f, err := v.ReadFrame(); err != nil || len(f) != meowcaller.FrameSamples {
		t.Fatal("silence is missing", len(f), err)
	}
}

func TestVideoStartsAgainWithWholePicture(t *testing.T) {
	v := newVoice(nil)
	whole, part := []byte{0, 0, 0, 1, 0x65, 1}, []byte{0, 0, 0, 1, 0x41, 1}
	for range cap(v.eye) + 3 {
		_ = v.WriteVideo(part)
	}
	if len(v.eye) != 0 {
		t.Fatalf("%d frames without a start are left", len(v.eye))
	}
	_ = v.WriteVideo(whole)
	_ = v.WriteVideo(part)
	if len(v.eye) != 2 {
		t.Fatalf("%d frames, want 2", len(v.eye))
	}
}

func TestViewOnceText(t *testing.T) {
	if !viewOnceFlag(&waE2E.Message{ExtendedTextMessage: &waE2E.ExtendedTextMessage{Text: proto.String("x"), ViewOnce: proto.Bool(true)}}) {
		t.Fatal("a text that can be read only once was not noticed")
	}
}
