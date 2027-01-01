package mobile

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"html"
	"net/http"
	"net/url"
	"strconv"
	"strings"
	"time"
)

// ---- Sharing from the own account: a post (with a song if wanted), a story, an Instant ----

// IgMe says who the signed-in account is: {"id":..,"user":..,"pic":..}.
func IgMe(acc string) (string, error) {
	a := igEnsure(acc)
	res, err := a.ask("GET", "accounts/current_user/?edit=true", nil)
	if err != nil {
		return "", err
	}
	u := obj(res["user"])
	b, err := json.Marshal(map[string]any{"id": a.s.UserID, "user": str(u["username"]), "pic": str(u["profile_pic_url"])})
	return string(b), err
}

type igTrack struct {
	ID        string `json:"id"`
	Cluster   string `json:"cluster"`
	Canonical string `json:"canonical"`
	Title     string `json:"title"`
	Artist    string `json:"artist"`
	Start     int64  `json:"start"`
	URL       string `json:"url"` // the sound itself, for putting it into a video
}

// dashSound is the first address in a DASH list, or "".
func dashSound(m string) string {
	if i := strings.Index(m, "<BaseURL>"); i >= 0 {
		if j := strings.Index(m[i:], "</BaseURL>"); j > 0 {
			return html.UnescapeString(m[i+len("<BaseURL>") : i+j])
		}
	}
	return ""
}

// IgMusic searches Instagram's music for a song to put on a post.
func IgMusic(acc, query string) (string, error) {
	a := igEnsure(acc)
	res, err := a.ask("GET", "music/audio_global_search/?"+url.Values{"query": {query}, "browse_session_id": {uuid4()}}.Encode(), nil)
	if err != nil {
		return "", err
	}
	out := []igTrack{}
	for _, x := range arr(res["items"]) {
		t := obj(obj(x)["track"])
		if t == nil {
			continue
		}
		id := str(t["audio_asset_id"])
		if id == "" {
			id = str(t["id"])
		}
		var start int64
		if h := arr(t["highlight_start_times_in_ms"]); len(h) > 0 {
			start = num(h[0])
		}
		sound := str(t["progressive_download_url"])
		if sound == "" {
			// only a DASH list: its first address is the sound
			sound = dashSound(str(t["dash_manifest"]))
		}
		if id != "" && str(t["audio_cluster_id"]) != "" {
			out = append(out, igTrack{id, str(t["audio_cluster_id"]), str(t["music_canonical_id"]), str(t["title"]), str(t["display_artist"]), start, sound})
		}
	}
	b, err := json.Marshal(out)
	return string(b), err
}

func (a *igAccount) rupload(data []byte) (string, error) {
	uploadID := strconv.FormatInt(time.Now().UnixMilli(), 10)
	return uploadID, a.ruploadAs(uploadID, "1", data)
}

// ruploadAs sends a picture under a given upload; kind "2" is the cover of a video, "album" one picture of several.
func (a *igAccount) ruploadAs(uploadID, kind string, data []byte) error {
	entity := uploadID + "_0_" + strconv.FormatInt(1000000000+time.Now().UnixNano()%8999999999, 10)
	album := kind == "album"
	if album {
		kind = "1"
	}
	about := map[string]any{"upload_id": uploadID, "media_type": kind, "retry_context": `{"num_step_auto_retry":0,"num_reupload":0,"num_step_manual_retry":0}`,
		"image_compression": `{"lib_name":"moz","lib_version":"3.1.m","quality":"80"}`, "xsharing_user_ids": "[]"}
	if album {
		about["is_sidecar"] = "1"
	}
	params, _ := json.Marshal(about)
	req, err := http.NewRequest("POST", "https://i.instagram.com/rupload_igphoto/"+entity, bytes.NewReader(data))
	if err != nil {
		return err
	}
	for k, v := range map[string]string{"User-Agent": igUA, "X-IG-App-ID": igAppID, "Authorization": a.s.Auth, "X-Instagram-Rupload-Params": string(params),
		"X_FB_PHOTO_WATERFALL_ID": uuid4(), "X-Entity-Type": "image/jpeg", "Offset": "0", "X-Entity-Name": entity,
		"X-Entity-Length": strconv.Itoa(len(data)), "Content-Type": "application/octet-stream"} {
		req.Header.Set(k, v)
	}
	resp, err := a.http.Do(req)
	if err != nil {
		return err
	}
	resp.Body.Close()
	if resp.StatusCode != 200 {
		return fmt.Errorf("instagram upload failed (%d)", resp.StatusCode)
	}
	return nil
}

// IgShare publishes a JPEG of width x height as kind "post", "story" or "instant". caption and track (one entry of
// IgMusic as JSON, or "") are used by posts only, closeFriends and mentions (see igMentions) by stories only.
func IgShare(acc, kind string, data []byte, width, height int, caption, track string, closeFriends bool, mentions string) error {
	a := igEnsure(acc)
	if a.s.Auth == "" {
		return fmt.Errorf("instagram: not signed in")
	}
	var song *igTrack
	if track != "" && kind == "post" {
		song = &igTrack{}
		if err := json.Unmarshal([]byte(track), song); err != nil {
			return err
		}
	}
	session := ""
	if song != nil {
		res, err := a.ask("POST", "music/music_in_feed_audio_browser/", url.Values{"product": {"music_in_feed"}, "_uuid": {a.s.UUID}, "browse_session_id": {uuid4()}})
		if err != nil {
			return err
		}
		if session = str(res["alacorn_session_id"]); session == "" {
			return fmt.Errorf("instagram: music cannot be added right now")
		}
	}
	uploadID, err := a.rupload(data)
	if err != nil {
		return err
	}
	now := time.Now().Unix()
	body := map[string]any{"upload_id": uploadID, "_uuid": a.s.UUID, "_uid": a.s.UserID, "device_id": a.s.AndroidID, "source_type": "4",
		"edits":  map[string]any{"crop_original_size": []float64{float64(width), float64(height)}, "crop_center": []float64{0, 0}, "crop_zoom": 1.0},
		"extra":  map[string]any{"source_width": width, "source_height": height},
		"device": map[string]any{"manufacturer": "samsung", "model": "SM-S911B", "android_version": 34, "android_release": "14"}}
	var path string
	switch kind {
	case "post":
		path = "media/configure/"
		body["caption"] = caption
		if song != nil {
			music := map[string]any{"audio_asset_id": song.ID, "audio_cluster_id": song.Cluster, "audio_asset_start_time_in_ms": song.Start,
				"derived_content_start_time_in_ms": 0, "overlap_duration_in_ms": 30000, "product": "music_in_feed",
				"song_name": song.Title, "artist_name": song.Artist, "alacorn_session_id": session, "audio_apply_source": 0}
			if song.Canonical != "" {
				music["music_canonical_id"] = song.Canonical
			}
			body["music_params"] = music
		}
	case "story":
		path = "media/configure_to_story/"
		body["configure_mode"], body["client_timestamp"], body["client_shared_at"] = "1", strconv.FormatInt(now, 10), strconv.FormatInt(now-5, 10)
		body["original_media_type"], body["capture_type"], body["creation_surface"] = "photo", "normal", "camera"
		if closeFriends {
			body["audience"] = igClose
		}
		if err := igMentions(body, mentions); err != nil {
			return err
		}
	case "instant":
		path = "media/configure_to_quick_snap/"
		body["audience"], body["product_type"], body["source_type"] = "mutual_followers", "quick_snap", "3"
		body["original_width"], body["original_height"] = "0", "0"
		body["async_publish"], body["publish_id"], body["quick_snap_data"] = "1", "1", map[string]any{}
	default:
		return fmt.Errorf("instagram: unknown kind")
	}
	res, err := a.ask("POST", path, signed(body))
	if err != nil {
		return err
	}
	if kind == "story" && closeFriends {
		return a.onlyClose(res)
	}
	return nil
}

// igClose is Instagram's word for the close friends.
const igClose = "besties"

// storyFor tells who a story that was just published is for; "" when the answer does not say.
func storyFor(res map[string]any) (id, audience string) {
	m := obj(res["media"])
	if m == nil {
		if l := arr(res["items"]); len(l) > 0 {
			m = obj(l[0])
		}
	}
	return str(m["id"]), str(m["audience"])
}

// onlyClose makes sure that a story meant for the close friends is not out for everybody: what Instagram does not
// confirm is taken back at once.
func (a *igAccount) onlyClose(res map[string]any) error {
	id, audience := storyFor(res)
	if audience == igClose {
		return nil
	}
	if id == "" {
		return fmt.Errorf("Instagram did not say who can see this story. Check it in Instagram")
	}
	if more, err := a.ask("GET", "media/"+url.PathEscape(id)+"/info/", nil); err == nil {
		if _, audience = storyFor(more); audience == igClose {
			return nil
		}
	}
	if err := IgDelete(a.id, id); err != nil {
		return fmt.Errorf("Everyone may see this story, and it could not be deleted. Delete it in Instagram")
	}
	return fmt.Errorf("Instagram did not limit the story to close friends, so it was deleted again")
}

// IgPicture changes the own profile picture to a JPEG.
func IgPicture(acc string, data []byte) error {
	a := igEnsure(acc)
	uploadID, err := a.rupload(data)
	if err != nil {
		return err
	}
	_, err = a.ask("POST", "accounts/change_profile_picture/", url.Values{"upload_id": {uploadID}, "use_fbuploader": {"true"}, "_uuid": {a.s.UUID}})
	return err
}

// IgShareVideo publishes an mp4 as kind "post" (a reel that also shows in the grid) or "story"; cover is a JPEG of
// its first picture. closeFriends and mentions are used by stories only.
func IgShareVideo(acc, kind string, data, cover []byte, caption string, closeFriends bool, mentions string) error {
	a := igEnsure(acc)
	if a.s.Auth == "" {
		return fmt.Errorf("instagram: not signed in")
	}
	ms, w, h, ok := mp4Info(data)
	if !ok {
		return fmt.Errorf("Instagram takes only mp4 videos")
	}
	id := strconv.FormatInt(time.Now().UnixMilli(), 10)
	entity := id + "_0_" + strconv.FormatInt(1000000000+time.Now().UnixNano()%8999999999, 10)
	ctx, stop := context.WithTimeout(context.Background(), 15*time.Minute)
	defer stop()
	if err := a.upload(ctx, "rupload_igvideo", entity, "video/mp4", map[string]any{"upload_id": id, "media_type": "2", "xsharing_user_ids": "[]",
		"upload_media_duration_ms": strconv.FormatInt(ms, 10), "upload_media_width": strconv.Itoa(w), "upload_media_height": strconv.Itoa(h),
		"retry_context": `{"num_step_auto_retry":0,"num_reupload":0,"num_step_manual_retry":0}`}, data); err != nil {
		return err
	}
	if err := a.ruploadAs(id, "2", cover); err != nil {
		return err
	}
	now := time.Now().Unix()
	sec := float64(ms) / 1000
	body := map[string]any{"upload_id": id, "_uuid": a.s.UUID, "_uid": a.s.UserID, "device_id": a.s.AndroidID, "source_type": "4", "length": sec,
		"clips": []any{map[string]any{"length": sec, "source_type": "3"}}, "poster_frame_index": 0, "audio_muted": false, "filter_type": "0",
		"extra":  map[string]any{"source_width": w, "source_height": h},
		"device": map[string]any{"manufacturer": "samsung", "model": "SM-S911B", "android_version": 34, "android_release": "14"}}
	var path string
	switch kind {
	case "post":
		path, body["caption"], body["clips_share_preview_to_feed"] = "media/configure_to_clips/?video=1", caption, "1"
	case "story":
		path = "media/configure_to_story/?video=1"
		body["configure_mode"], body["client_timestamp"], body["client_shared_at"] = "1", strconv.FormatInt(now, 10), strconv.FormatInt(now-5, 10)
		body["original_media_type"], body["capture_type"], body["creation_surface"], body["video_result"] = "video", "normal", "camera", ""
		if closeFriends {
			body["audience"] = igClose
		}
		if err := igMentions(body, mentions); err != nil {
			return err
		}
	default:
		return fmt.Errorf("instagram: unknown kind")
	}
	// Instagram needs a moment to work the film over
	for i := 0; ; i++ {
		res, code, err := a.do("POST", path, signed(body))
		if err != nil {
			return err
		}
		if code == 200 && str(res["status"]) != "fail" {
			if kind == "story" && closeFriends {
				return a.onlyClose(res)
			}
			return nil
		}
		msg := str(res["message"])
		if i >= 30 || (code != 202 && !strings.Contains(strings.ToLower(msg), "transcod")) {
			return fmt.Errorf("instagram could not publish it (%d) %s", code, msg)
		}
		time.Sleep(6 * time.Second)
	}
}
