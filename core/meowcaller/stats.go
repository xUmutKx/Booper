package meowcaller

import (
	"sync/atomic"
	"time"

	"booper/core/meowcaller/rtp"
)

// Added for Booper: how the connection of a call is doing, and leaving out the pictures of the other side.

// CallStats is what is known about the connection of a call. Loss is in percent, -1 when nothing was reported yet.
type CallStats struct {
	BytesIn, BytesOut uint64
	VideoBytesIn      uint64
	VideoFramesIn     uint64
	// LossOut is what the other side misses of our pictures, LossIn what we miss of theirs, VoiceLoss what we miss of their voice.
	LossOut, LossIn, VoiceLoss int
	// Reports counts what the other side reported about our pictures.
	Reports uint64
	// RTT is the way there and back, zero when unknown.
	RTT time.Duration
}

type callMeter struct {
	in, out, videoIn, frames, reports atomic.Uint64
	lossOut, lossIn, voiceLoss, rttMs atomic.Int64 // losses are kept one higher: zero is unknown
	videoOff, videoAgain              atomic.Bool
}

// Stats tells how the connection is doing.
func (c *Call) Stats() CallStats {
	m := &c.meter
	return CallStats{
		BytesIn: m.in.Load(), BytesOut: m.out.Load(), VideoBytesIn: m.videoIn.Load(), VideoFramesIn: m.frames.Load(),
		LossOut: int(m.lossOut.Load()) - 1, LossIn: int(m.lossIn.Load()) - 1, VoiceLoss: int(m.voiceLoss.Load()) - 1,
		Reports: m.reports.Load(), RTT: time.Duration(m.rttMs.Load()) * time.Millisecond,
	}
}

// SetVideoReceiving leaves the pictures of the other side out, or takes them again beginning with a whole one.
// Packets left out are not acknowledged, so the sender sees them as missing and sends less.
func (c *Call) SetVideoReceiving(on bool) {
	if c.meter.videoOff.Swap(!on) && on {
		c.meter.videoAgain.Store(true)
	}
}

// videoKeepOneIn of the packets left out is still acknowledged, so that the stream does not look broken off.
const videoKeepOneIn = 4

func percentLost(fraction uint8) int64 { return int64(fraction)*100/256 + 1 }

// peerReport takes what the other side reports about our pictures.
func (m *callMeter) peerReport(plain []byte, ssrc uint32, now time.Time) {
	r, ok := rtp.ReceptionReportFor(plain, ssrc)
	if !ok {
		return
	}
	m.lossOut.Store(percentLost(r.FractionLost))
	m.reports.Add(1)
	if ms, ok := rtp.RoundTripMs(r, uint64(now.UnixMilli())); ok {
		m.rttMs.Store(int64(ms))
	}
}
