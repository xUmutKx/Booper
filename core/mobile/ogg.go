package mobile

import (
	"bytes"
	"encoding/binary"
	"encoding/json"
)

var oggTable = func() (t [256]uint32) {
	for i := range t {
		r := uint32(i) << 24
		for range 8 {
			if r&(1<<31) != 0 {
				r = r<<1 ^ 0x04c11db7
			} else {
				r <<= 1
			}
		}
		t[i] = r
	}
	return
}()

func oggPage(out *bytes.Buffer, kind byte, granule uint64, seq uint32, packets [][]byte) {
	var lace, body []byte
	for _, p := range packets {
		n := len(p)
		for ; n >= 255; n -= 255 {
			lace = append(lace, 255)
		}
		lace, body = append(lace, byte(n)), append(body, p...)
	}
	h := make([]byte, 27, 27+len(lace)+len(body))
	copy(h, "OggS")
	h[5] = kind
	binary.LittleEndian.PutUint64(h[6:], granule)
	binary.LittleEndian.PutUint32(h[14:], 0x426f6f70)
	binary.LittleEndian.PutUint32(h[18:], seq)
	h[26] = byte(len(lace))
	h = append(append(h, lace...), body...)
	crc := uint32(0)
	for _, b := range h {
		crc = crc<<8 ^ oggTable[byte(crc>>24)^b]
	}
	binary.LittleEndian.PutUint32(h[22:], crc)
	out.Write(h)
}

// oggPackets takes the packets out of the pages of an Ogg file.
func oggPackets(b []byte) (out [][]byte) {
	var cur []byte
	for len(b) >= 27 && string(b[:4]) == "OggS" {
		n := int(b[26])
		if len(b) < 27+n {
			break
		}
		lace := b[27 : 27+n]
		b = b[27+n:]
		for _, l := range lace {
			if len(b) < int(l) {
				return
			}
			cur = append(cur, b[:l]...)
			b = b[l:]
			if l < 255 {
				out, cur = append(out, cur), nil
			}
		}
	}
	return
}

// opusSamples is how long an Opus packet lasts, in samples at 48 kHz; 0 when it is none.
func opusSamples(p []byte) int {
	if len(p) == 0 {
		return 0
	}
	c, n := int(p[0]>>3), 1
	var one int
	switch {
	case c < 12:
		one = []int{480, 960, 1920, 2880}[c&3]
	case c < 16:
		one = []int{480, 960}[c&1]
	default:
		one = 120 << (c & 3)
	}
	switch p[0] & 3 {
	case 1, 2:
		n = 2
	case 3:
		if len(p) < 2 {
			return 0
		}
		n = int(p[1] & 63)
	}
	if one*n > 5760 {
		return 0
	}
	return one * n
}

// voiceNote writes an Opus recording anew the way WhatsApp's own apps do. Android's recorder takes the times from its
// clock and does not close the file, and an iPhone then says the voice message could not be downloaded.
// The sound itself is copied. nil: this is not Ogg/Opus.
func voiceNote(b []byte) []byte {
	ps := oggPackets(b)
	if len(ps) < 2 {
		return nil
	}
	at := bytes.Index(ps[0], []byte("OpusHead"))
	if at < 0 || len(ps[0]) < at+19 {
		return nil
	}
	skip := binary.LittleEndian.Uint16(ps[0][at+10:])
	head := append([]byte("OpusHead"), 1, 1, 0, 0, 0x80, 0xbb, 0, 0, 0, 0, 0) // one channel, 48 kHz
	binary.LittleEndian.PutUint16(head[10:], skip)
	tags := []byte("OpusTags\x06\x00\x00\x00Booper\x00\x00\x00\x00")
	var sound [][]byte
	for _, p := range ps[1:] {
		if !bytes.HasPrefix(p, []byte("OpusTags")) && !bytes.HasPrefix(p, []byte("OpusHead")) && opusSamples(p) > 0 {
			sound = append(sound, p)
		}
	}
	if len(sound) == 0 {
		return nil
	}
	var out bytes.Buffer
	oggPage(&out, 2, 0, 0, [][]byte{head})
	oggPage(&out, 0, 0, 1, [][]byte{tags})
	granule, seq := uint64(0), uint32(2)
	var page [][]byte
	laces, long := 0, 0
	for i, p := range sound {
		page = append(page, p)
		n := opusSamples(p)
		granule, laces, long = granule+uint64(n), laces+len(p)/255+1, long+n
		last := i == len(sound)-1
		// a page holds about a second and at most 255 pieces
		if last || long >= 48000 || laces+len(sound[i+1])/255+1 > 255 {
			kind := byte(0)
			if last {
				kind = 4
			}
			oggPage(&out, kind, granule, seq, page)
			page, laces, long = nil, 0, 0
			seq++
		}
	}
	return out.Bytes()
}

// waveOf makes WhatsApp's 64 bars out of the loudness measured while recording, a JSON list of 0..1.
func waveOf(levels string) []byte {
	var l []float64
	if json.Unmarshal([]byte(levels), &l) != nil || len(l) == 0 {
		return nil
	}
	w, top := make([]float64, 64), 0.01
	for i := range w {
		from := i * len(l) / 64
		for _, v := range l[from:max(from+1, (i+1)*len(l)/64)] {
			w[i] = max(w[i], v)
		}
		top = max(top, w[i])
	}
	out := make([]byte, 64)
	for i, v := range w {
		out[i] = byte(min(100, max(0, v/top*100)))
	}
	return out
}
