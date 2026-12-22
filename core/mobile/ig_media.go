package mobile

import (
	"bytes"
	"context"
	"encoding/binary"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"strconv"
	"strings"
	"time"
)

// mp4Info reads the length and the picture size from an mp4/m4a file.
func mp4Info(b []byte) (ms int64, w, h int, ok bool) {
	var walk func(b []byte)
	walk = func(b []byte) {
		for len(b) >= 8 {
			size, head := uint64(binary.BigEndian.Uint32(b)), uint64(8)
			typ := string(b[4:8])
			if size == 1 && len(b) >= 16 {
				size, head = binary.BigEndian.Uint64(b[8:]), 16
			} else if size == 0 {
				size = uint64(len(b))
			}
			if size < head || size > uint64(len(b)) {
				return
			}
			box := b[head:size]
			switch typ {
			case "moov", "trak":
				walk(box)
			case "mvhd":
				if len(box) >= 32 && box[0] == 1 {
					if sc := int64(binary.BigEndian.Uint32(box[20:])); sc > 0 {
						ms, ok = int64(binary.BigEndian.Uint64(box[24:]))*1000/sc, true
					}
				} else if len(box) >= 20 && box[0] == 0 {
					if sc := int64(binary.BigEndian.Uint32(box[12:])); sc > 0 {
						ms, ok = int64(binary.BigEndian.Uint32(box[16:]))*1000/sc, true
					}
				}
			case "tkhd":
				if len(box) >= 84 {
					tw, th := int(binary.BigEndian.Uint32(box[len(box)-8:])>>16), int(binary.BigEndian.Uint32(box[len(box)-4:])>>16)
					if tw > 0 && th > 0 {
						w, h = tw, th
						// a quarter turn in the matrix: the picture stands upright
						if mt := box[len(box)-44:]; binary.BigEndian.Uint32(mt) == 0 && binary.BigEndian.Uint32(mt[4:]) != 0 {
							w, h = th, tw
						}
					}
				}
			}
			b = b[size:]
		}
	}
	walk(b)
	return
}

// upload sends a file to Instagram's upload server.
func (a *igAccount) upload(ctx context.Context, kind, entity, typ string, params map[string]any, data []byte) error {
	p, _ := json.Marshal(params)
	req, err := http.NewRequestWithContext(ctx, "POST", "https://i.instagram.com/"+kind+"/"+entity, bytes.NewReader(data))
	if err != nil {
		return err
	}
	for k, v := range map[string]string{"User-Agent": igUA, "X-IG-App-ID": igAppID, "Authorization": a.s.Auth, "X-Instagram-Rupload-Params": string(p), "X-Entity-Type": typ,
		"Offset": "0", "X-Entity-Name": entity, "X-Entity-Length": strconv.Itoa(len(data)), "Content-Type": "application/octet-stream"} {
		req.Header.Set(k, v)
	}
	req.Header.Set("X_FB_VIDEO_WATERFALL_ID", uuid4())
	// big files take longer than an ordinary request may
	c := *a.http
	c.Timeout = 10 * time.Minute
	resp, err := c.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	if resp.StatusCode != 200 {
		b, _ := io.ReadAll(io.LimitReader(resp.Body, 200))
		return fmt.Errorf("instagram upload failed (%d) %s", resp.StatusCode, strings.TrimSpace(string(b)))
	}
	return nil
}

var igFinishWait = 3 * time.Second

// finish waits until Instagram has processed an uploaded video or voice message.
func (a *igAccount) finish(ctx context.Context, id, source string, ms int64) error {
	v := map[string]any{"upload_id": id, "source_type": source, "_uid": a.s.UserID, "_uuid": a.s.UUID, "device_id": a.s.AndroidID,
		"timezone_offset": strconv.Itoa(func() int { _, o := time.Now().Zone(); return o }()), "device": map[string]any{"manufacturer": "samsung", "model": "SM-S911B", "android_version": 34, "android_release": "14"}}
	path := "media/upload_finish/"
	if source == "2" {
		sec := float64(ms) / 1000
		v["length"], v["clips"], v["poster_frame_index"], v["audio_muted"] = sec, []any{map[string]any{"length": sec, "source_type": source}}, 0, false
		path += "?video=1"
	}
	for i := 0; ; i++ {
		res, code, err := a.do("POST", path, signed(v))
		if err == nil && code == 200 && str(res["status"]) != "fail" {
			return nil
		}
		if i >= 20 || (err == nil && code != 202 && !strings.Contains(strings.ToLower(str(res["message"])), "transcod")) {
			if err == nil {
				err = fmt.Errorf("instagram could not process the file (%d) %s", code, str(res["message"]))
			}
			return err
		}
		if err != nil && i >= 3 {
			return err
		}
		select {
		case <-ctx.Done():
			return ctx.Err()
		case <-time.After(igFinishWait):
		}
	}
}

// sendMediaCtx sends a photo, a video or a voice message. For a voice message the caption may carry its
// waveform: a JSON array with ten levels (0..1) per second.
func (a *igAccount) sendMediaCtx(ctx context.Context, chat, mime, name string, data []byte, caption string) (string, error) {
	mime = strings.TrimPrefix(mime, "doc:")
	voice := strings.HasPrefix(mime, "audio/")
	if !voice && !strings.HasPrefix(mime, "video/") {
		return a.sendMedia(chat, mime, name, data, caption)
	}
	if a.s.Auth == "" {
		return "", fmt.Errorf("instagram: not signed in")
	}
	ms, w, h, ok := mp4Info(data)
	if !ok {
		if voice {
			return "", fmt.Errorf("Instagram takes only .m4a audio, or a voice message recorded here")
		}
		return "", fmt.Errorf("Instagram takes only mp4 videos")
	}
	id := strconv.FormatInt(time.Now().UnixMilli(), 10)
	params := map[string]any{"upload_id": id, "xsharing_user_ids": "[]", "upload_media_duration_ms": strconv.FormatInt(ms, 10),
		"retry_context": `{"num_step_auto_retry":0,"num_reupload":0,"num_step_manual_retry":0}`}
	source, item, query := "4", "share_voice", ""
	form := url.Values{"action": {"send_item"}, "thread_ids": {"[" + chat + "]"}, "upload_id": {id}, "_uuid": {a.s.UUID}, "device_id": {a.s.AndroidID}}
	if voice {
		params["media_type"], params["is_direct_voice"] = "11", "1"
		wave := caption
		var levels []float64
		if json.Unmarshal([]byte(wave), &levels) != nil || len(levels) == 0 {
			levels = make([]float64, max(1, ms/100))
			for i := range levels {
				levels[i] = 0.3
			}
			b, _ := json.Marshal(levels)
			wave = string(b)
		}
		form.Set("waveform", wave)
		form.Set("waveform_sampling_frequency_hz", "10")
	} else {
		params["media_type"], params["direct_v2"] = "2", "1"
		params["upload_media_width"], params["upload_media_height"] = strconv.Itoa(w), strconv.Itoa(h)
		source, item, query = "2", "configure_video", "?video=1"
		form.Set("video_result", "")
		form.Set("sampled", "true")
	}
	entity := id + "_0_" + strconv.FormatInt(1000000000+time.Now().UnixNano()%8999999999, 10)
	if err := a.upload(ctx, "rupload_igvideo", entity, "video/mp4", params, data); err != nil {
		return "", err
	}
	if err := a.finish(ctx, id, source, ms); err != nil {
		return "", err
	}
	if err := ctx.Err(); err != nil { // cancelled in the meantime: nothing goes out
		return "", err
	}
	token := strconv.FormatInt(time.Now().UnixNano()>>1, 10)
	form.Set("client_context", token)
	form.Set("mutation_token", token)
	res, err := a.ask("POST", "direct_v2/threads/broadcast/"+item+"/"+query, form)
	if err != nil {
		return "", err
	}
	if !voice && caption != "" {
		_, _ = a.sendText(chat, caption, "")
	}
	go func() { time.Sleep(time.Second); a.history(chat, 20) }()
	return str(obj(res["payload"])["item_id"]), nil
}
