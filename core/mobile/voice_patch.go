package mobile

import "encoding/binary"

// Pieces of the other side's voice get lost or come late. Silence in their place is heard as a click and a hole, so the
// last sound is carried on for a moment, getting quieter, and led over into the voice when it is back.

const (
	patchPieces = 3   // longer than this it would sound like a machine
	patchJoin   = 160 // samples of the way back into the real voice: 10 ms
	patchKeep   = 960 // samples kept of what was last heard
	patchMinLag = 40  // 400 Hz
	patchMaxLag = 320 // 50 Hz
)

type voicePatch struct {
	last  []int16 // what was last heard
	cycle []int16 // one vibration of the voice, repeated during a gap
	at    int     // where in the cycle the gap goes on
	gone  int     // pieces filled in a row
}

func pcm(b []byte) []int16 {
	s := make([]int16, len(b)/2)
	for i := range s {
		s[i] = int16(binary.LittleEndian.Uint16(b[i*2:]))
	}
	return s
}

func pcmBytes(s []int16) []byte {
	b := make([]byte, len(s)*2)
	for i, x := range s {
		binary.LittleEndian.PutUint16(b[i*2:], uint16(x))
	}
	return b
}

// lag finds how long one vibration of the voice is, by where the sound resembles itself most.
func (p *voicePatch) lag() int {
	s := p.last
	n := len(s) - patchMaxLag
	if n > 480 {
		n = 480
	}
	if n < patchMinLag {
		return 0
	}
	tail := s[len(s)-n:]
	like := make([]float64, patchMaxLag+2)
	best := 0.0
	for lag := patchMinLag; lag <= patchMaxLag; lag++ {
		var c, e float64
		before := s[len(s)-n-lag:]
		for i := range tail {
			a, b := float64(tail[i]), float64(before[i])
			c += a * b
			e += b * b
		}
		if c > 0 && e > 0 {
			like[lag] = c * c / e
			best = max(best, like[lag])
		}
	}
	// twice the vibration resembles it as well: the shortest good one is taken
	for lag := patchMinLag; best > 0 && lag <= patchMaxLag; lag++ {
		if like[lag] >= best*0.9 && like[lag] >= like[lag-1] && like[lag] >= like[lag+1] {
			return lag
		}
	}
	return 0
}

func (p *voicePatch) next() float64 {
	x := float64(p.cycle[p.at])
	p.at = (p.at + 1) % len(p.cycle)
	return x
}

// gain falls evenly over the pieces that may be filled.
func patchGain(i int) float64 { return max(0, 1-float64(i)/float64(patchPieces*voiceFrame/2)) }

// fill gives a piece in place of a missing one, nothing when the gap is too long already.
func (p *voicePatch) fill() []byte {
	if len(p.last) == 0 || p.gone >= patchPieces {
		return nil
	}
	if p.gone == 0 {
		lag := p.lag()
		if lag == 0 {
			lag = min(patchMaxLag, len(p.last)) // no tone: a hiss is carried on as it is
		}
		p.cycle = append([]int16(nil), p.last[len(p.last)-lag:]...)
		// the end is led over to the beginning, so that repeating it makes no click
		if q := lag / 4; len(p.last) >= lag+q {
			for i := 0; i < q; i++ {
				k := float64(i+1) / float64(q)
				j := lag - q + i
				p.cycle[j] = int16(float64(p.cycle[j])*(1-k) + float64(p.last[len(p.last)-lag-q+i])*k)
			}
		}
		p.at = 0
	}
	n := voiceFrame / 2
	out := make([]int16, n)
	for i := range out {
		out[i] = int16(p.next() * patchGain(p.gone*n+i))
	}
	p.gone++
	return pcmBytes(out)
}

// heard takes a real piece, joined to what was filled in before it.
func (p *voicePatch) heard(b []byte) []byte {
	s := pcm(b)
	if p.gone > 0 {
		from := p.gone * voiceFrame / 2
		for i := 0; i < patchJoin && i < len(s); i++ {
			k := float64(i) / patchJoin
			old := 0.0
			if len(p.cycle) > 0 {
				old = p.next() * patchGain(from+i)
			}
			s[i] = int16(float64(s[i])*k + old*(1-k))
		}
		p.gone = 0
		b = pcmBytes(s)
	}
	p.last = append(p.last, s...)
	if len(p.last) > patchKeep {
		p.last = append([]int16(nil), p.last[len(p.last)-patchKeep:]...)
	}
	return b
}
