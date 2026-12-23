package mobile

import (
	"bytes"
	"encoding/binary"
	"os"
	"testing"
)

func TestVoiceNote(t *testing.T) {
	// what a phone writes: the head inside another box, a page for each packet, times of its own, no end
	var in bytes.Buffer
	head := append([]byte("AOPUSHDR\x13\x00\x00\x00\x00\x00\x00\x00OpusHead\x01\x02"), 0x38, 0x01, 0x80, 0xbb, 0, 0, 0, 0, 0)
	oggPage(&in, 2, 0, 0, [][]byte{head})
	oggPage(&in, 0, 0, 1, [][]byte{[]byte("OpusTags\x00\x00\x00\x00\x00\x00\x00\x00")})
	for i := range 150 {
		oggPage(&in, 0, uint64(1)<<62+uint64(i), uint32(i+2), [][]byte{append([]byte{0x78}, bytes.Repeat([]byte{byte(i)}, 40+3*i)...)})
	}
	out := voiceNote(in.Bytes())
	ps := oggPackets(out)
	if len(ps) != 152 || ps[0][9] != 1 || binary.LittleEndian.Uint16(ps[0][10:]) != 0x138 || len(ps[151]) != 1+40+3*149 {
		t.Fatal(len(ps))
	}
	if s := oggSeconds(out); s != 3 {
		t.Fatal("seconds", s)
	}
	if out[bytes.LastIndex(out, []byte("OggS"))+5] != 4 {
		t.Fatal("not closed")
	}
	if voiceNote([]byte("\x00\x00\x00\x18ftypmp42")) != nil {
		t.Fatal("not ogg")
	}
	if w := waveOf("[0,0.25,0.5]"); len(w) != 64 || w[0] != 0 || w[63] != 100 || w[30] != 50 {
		t.Fatal(w)
	}
	if f := os.Getenv("VOICE_IN"); f != "" { // a real recording, to be looked at with other tools
		b, _ := os.ReadFile(f)
		_ = os.WriteFile(f+".out.ogg", voiceNote(b), 0o600)
	}
}
