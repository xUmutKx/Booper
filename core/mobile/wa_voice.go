package mobile

import (
	"context"
	"encoding/binary"
	"encoding/json"
	"fmt"
	"sync"
	"time"

	"booper/core/meowcaller"

	"go.mau.fi/whatsmeow/types"
)

// Voice and video calls over WhatsApp that run in Booper itself: the WhatsApp app is not needed on the phone.
// The app hands over what the microphone hears and plays what comes back, both 16 kHz mono, 16 bit,
// in pieces of 60 ms. Pictures go both ways as H.264, one frame at a time, coded and decoded by the phone.

const voiceFrame = meowcaller.FrameSamples * 2 // bytes

type waVoice struct {
	call *meowcaller.Call
	mic  chan []float32
	hold int // pieces of the microphone to gather before speaking goes on
	ear  chan []byte
	gap  voicePatch // used by CallEar alone
	over chan struct{}
	once sync.Once

	eye  chan []byte // frames of the other side
	wait bool        // frames were lost: nothing is of use before the next whole picture
	turn func(int)   // the other side holds the phone differently
}

func newVoice(c *meowcaller.Call) *waVoice {
	return &waVoice{call: c, mic: make(chan []float32, 6), hold: micHold, ear: make(chan []byte, 10), eye: make(chan []byte, 60), over: make(chan struct{})}
}

// micHold pieces are gathered before the first one goes out. The phone does not deliver them evenly: without some
// in hand every late one would tear a hole into the voice.
const micHold = 2

// ReadFrame gives the next piece of the microphone; it must not wait, so silence is sent when nothing is there yet.
func (v *waVoice) ReadFrame() ([]float32, error) {
	if len(v.mic) < v.hold {
		return make([]float32, meowcaller.FrameSamples), nil
	}
	v.hold = 0
	select {
	case f := <-v.mic:
		// more waits than is needed against unevenness: a quiet piece is left out so that the talk does not lag behind
		if len(v.mic) > micHold+1 && quiet(f) {
			f = <-v.mic
		}
		return f, nil
	default:
		v.hold = micHold
		return make([]float32, meowcaller.FrameSamples), nil
	}
}

func quiet(f []float32) bool {
	for _, s := range f {
		if s > 0.02 || s < -0.02 {
			return false
		}
	}
	return true
}

// WriteFrame takes the voice of the other side. When the phone does not keep up, the oldest piece goes.
func (v *waVoice) WriteFrame(f []float32) error {
	b := make([]byte, len(f)*2)
	for i, s := range f {
		binary.LittleEndian.PutUint16(b[i*2:], uint16(int16(max(-1, min(1, s))*32767)))
	}
	for {
		select {
		case v.ear <- b:
			return nil
		default:
		}
		select {
		case <-v.ear:
		default:
		}
	}
}

func (v *waVoice) Close() error { return nil }

// WriteVideo takes a frame of the other side. A frame builds on the one before, so when the phone does not keep up
// all of them go and it starts again with the next whole picture.
func (v *waVoice) WriteVideo(f []byte) error {
	if v.wait {
		if !wholePicture(f) {
			return nil
		}
		v.wait = false
	}
	select {
	case v.eye <- append([]byte(nil), f...):
	default:
		for len(v.eye) > 0 {
			select {
			case <-v.eye:
			default:
			}
		}
		v.wait = true
	}
	return nil
}

// SetOrientation is told in quarter turns to the right.
func (v *waVoice) SetOrientation(o int) {
	if v.turn != nil {
		v.turn(o)
	}
}

// wholePicture tells whether an H.264 frame can be shown without the ones before it.
func wholePicture(f []byte) bool {
	for i := 0; i+3 < len(f); i++ {
		if f[i] == 0 && f[i+1] == 0 && f[i+2] == 1 && f[i+3]&0x1f == 5 {
			return true
		}
	}
	return false
}

func (a *waAccount) voiceInit() {
	a.voices = map[string]*waVoice{}
	a.caller = meowcaller.NewClient(a.client, meowcaller.WithOfferGate(func(o meowcaller.IncomingOffer) bool {
		return !o.Group // group calls stay with the WhatsApp app
	}))
	a.caller.OnIncomingCall(func(c *meowcaller.Call) { a.voiceAdd(c) })
}

func (a *waAccount) voice(id string) *waVoice {
	a.mu.Lock()
	defer a.mu.Unlock()
	return a.voices[id]
}

func (a *waAccount) voiceAdd(c *meowcaller.Call) *waVoice {
	id := c.ID()
	v := newVoice(c)
	a.mu.Lock()
	a.voices[id] = v
	a.mu.Unlock()
	v.turn = func(o int) { emit("voice", a.id, map[string]any{"id": id, "state": "turn", "turn": o}) }
	c.Play(v)
	c.Receive(v)
	c.ReceiveVideo(v)
	tell := func(s, why string) { emit("voice", a.id, map[string]any{"id": id, "state": s, "why": why}) }
	c.OnPeerAccept(func() { tell("connecting", "") })
	c.OnReady(func() {
		tell("active", "")
		tell(eyes(c.IsReceivingVideo()), "")
	})
	c.OnVideoState(func(s meowcaller.VideoState) {
		if s.Upgrade { // they turned their camera on: it is shown, the own camera stays as it is
			go func() { fail(a.id, "video", c.AcceptVideo()); tell("seen", "") }()
			return
		}
		tell(eyes(c.IsReceivingVideo()), "")
	})
	c.OnVideoKeyframeRequest(func() { tell("whole", "") })
	c.OnMuteState(func(on bool) {
		if on {
			tell("quiet", "")
		} else {
			tell("loud", "")
		}
	})
	c.OnEnd(func(why string) {
		v.once.Do(func() { close(v.over) })
		a.mu.Lock()
		delete(a.voices, id)
		a.mu.Unlock()
		tell("ended", why)
	})
	return v
}

func eyes(on bool) string {
	if on {
		return "seen"
	}
	return "unseen"
}

// CallStart calls a person and gives the number of the call.
func CallStart(acc, chat string, video bool) (string, error) {
	a := waEnsure(acc)
	if err := a.init(); err != nil {
		return "", err
	}
	if !a.client.IsLoggedIn() {
		return "", fmt.Errorf("not connected")
	}
	jid, err := types.ParseJID(chat)
	if err != nil {
		return "", err
	}
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	c, err := a.caller.CallWithOptions(ctx, jid.ToNonAD().String(), meowcaller.CallOptions{Video: video})
	if err != nil {
		return "", err
	}
	a.voiceAdd(c)
	if c.State() == meowcaller.CallPhaseEnded {
		CallHangup(acc, c.ID())
		return "", fmt.Errorf("the call has ended")
	}
	return c.ID(), nil
}

// CallAnswer takes a ringing call.
func CallAnswer(acc, id string) error {
	a := waEnsure(acc)
	v := a.voice(id)
	if v == nil {
		return fmt.Errorf("the call has ended")
	}
	a.callEnd(id, false) // stops the ringing
	return v.call.Answer()
}

// CallHangup ends a call that was made or answered here.
func CallHangup(acc, id string) {
	a := waEnsure(acc)
	v := a.voice(id)
	if v == nil {
		return
	}
	_ = v.call.Hangup()
	v.once.Do(func() { close(v.over) })
	a.mu.Lock()
	delete(a.voices, id)
	a.mu.Unlock()
}

// CallMute turns the microphone off for the other side.
func CallMute(acc, id string, on bool) {
	if v := waEnsure(acc).voice(id); v != nil {
		_ = v.call.SetMuted(on)
	}
}

// CallMic hands over 60 ms of the microphone.
func CallMic(acc, id string, pcm []byte) {
	v := waEnsure(acc).voice(id)
	if v == nil || len(pcm) < voiceFrame {
		return
	}
	f := make([]float32, meowcaller.FrameSamples)
	for i := range f {
		f[i] = float32(int16(binary.LittleEndian.Uint16(pcm[i*2:]))) / 32768
	}
	for {
		select {
		case v.mic <- f:
			return
		default:
		}
		select {
		case <-v.mic: // late: the newest counts
		default:
		}
	}
}

// CallCamera turns the own camera on or off for the other side; [ask] when the call has been voice only so far.
func CallCamera(acc, id string, on, ask bool) error {
	v := waEnsure(acc).voice(id)
	if v == nil {
		return fmt.Errorf("the call has ended")
	}
	if on && ask {
		return v.call.StartVideo()
	}
	return v.call.SetVideoEnabled(on)
}

// CallShow sends one frame of the camera, ms after the one before.
func CallShow(acc, id string, frame []byte, ms int) {
	if v := waEnsure(acc).voice(id); v != nil {
		_ = v.call.SendVideoWithDuration(append([]byte(nil), frame...), time.Duration(ms)*time.Millisecond)
	}
}

// CallSee waits for the next frame of the other side, like CallEar.
func CallSee(acc, id string) ([]byte, error) {
	v := waEnsure(acc).voice(id)
	if v == nil {
		return nil, fmt.Errorf("over")
	}
	select {
	case b := <-v.eye:
		return b, nil
	case <-v.over:
		return nil, fmt.Errorf("over")
	case <-time.After(200 * time.Millisecond):
		return []byte{}, nil
	}
}

// CallEar waits up to ms for the next piece to play. A missing one is made up from what was heard before, for a moment;
// after that it is empty. An error when the call is over.
func CallEar(acc, id string, ms int) ([]byte, error) {
	v := waEnsure(acc).voice(id)
	if v == nil {
		return nil, fmt.Errorf("over")
	}
	select {
	case b := <-v.ear:
		// a burst after a gap: what is quiet is left out until the talk is on time again
		for len(v.ear) > 3 && quietPCM(b) {
			b = <-v.ear
		}
		return v.gap.heard(b), nil
	case <-v.over:
		return nil, fmt.Errorf("over")
	case <-time.After(time.Duration(ms) * time.Millisecond):
		if b := v.gap.fill(); b != nil {
			return b, nil
		}
		return []byte{}, nil
	}
}

func quietPCM(b []byte) bool {
	for i := 0; i+1 < len(b); i += 2 {
		if s := int16(binary.LittleEndian.Uint16(b[i:])); s > 650 || s < -650 {
			return false
		}
	}
	return true
}

// CallStats tells how the connection of a call is doing, as JSON.
func CallStats(acc, id string) string {
	v := waEnsure(acc).voice(id)
	if v == nil {
		return ""
	}
	s := v.call.Stats()
	b, _ := json.Marshal(map[string]any{"in": s.BytesIn, "out": s.BytesOut, "videoIn": s.VideoBytesIn, "frames": s.VideoFramesIn,
		"lossOut": s.LossOut, "lossIn": s.LossIn, "voiceLoss": s.VoiceLoss, "reports": s.Reports, "rtt": s.RTT.Milliseconds()})
	return string(b)
}

// CallWatch takes the pictures of the other side or leaves them out to save data; the voice goes on.
func CallWatch(acc, id string, on bool) {
	if v := waEnsure(acc).voice(id); v != nil {
		v.call.SetVideoReceiving(on)
	}
}
