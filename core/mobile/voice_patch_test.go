package mobile

import (
	"math"
	"testing"
)

func tone(from, n int, hz float64) []int16 {
	s := make([]int16, n)
	for i := range s {
		s[i] = int16(12000 * math.Sin(2*math.Pi*hz*float64(from+i)/16000))
	}
	return s
}

func biggestStep(s []int16) int {
	m := 0
	for i := 1; i < len(s); i++ {
		if d := int(s[i]) - int(s[i-1]); d > m {
			m = d
		} else if -d > m {
			m = -d
		}
	}
	return m
}

func TestVoicePatch(t *testing.T) {
	const n = voiceFrame / 2
	for _, hz := range []float64{100, 160, 220, 330} {
		p := &voicePatch{}
		if p.fill() != nil {
			t.Fatal("filled before anything was heard")
		}
		var all []int16
		at := 0
		add := func(b []byte) { all = append(all, pcm(b)...) }
		for i := 0; i < 3; i++ {
			add(p.heard(pcmBytes(tone(at, n, hz))))
			at += n
		}
		smooth := biggestStep(all)
		add(p.fill())
		at += n
		add(p.fill())
		at += n
		add(p.heard(pcmBytes(tone(at, n, hz))))
		if got := biggestStep(all); got > smooth*3/2+400 {
			t.Errorf("%v Hz: a step of %d in the joined sound, %d in the real one", hz, got, smooth)
		}
		// the first filled piece is still clearly there
		var e float64
		for _, x := range all[3*n : 4*n] {
			e += float64(x) * float64(x)
		}
		if math.Sqrt(e/n) < 4000 {
			t.Errorf("%v Hz: the gap is too quiet", hz)
		}
	}
	p := &voicePatch{}
	p.heard(pcmBytes(tone(0, n, 200)))
	for i := 0; i < patchPieces; i++ {
		if p.fill() == nil {
			t.Fatal("stopped too early")
		}
	}
	if p.fill() != nil {
		t.Fatal("goes on for ever")
	}
	// silence stays silence
	q := &voicePatch{}
	q.heard(make([]byte, voiceFrame))
	if s := pcm(q.fill()); biggestStep(s) != 0 {
		t.Fatal("noise out of silence")
	}
}
