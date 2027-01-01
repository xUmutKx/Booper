package mobile

import (
	"encoding/json"
	"fmt"
	"net/url"
	"sort"
	"strconv"
	"time"
)

// ---- Instagram: who looked at a story, the talk under a post, albums, blocking and Explore ----

type igViewer struct {
	igPerson
	Liked bool `json:"liked"`
}

// IgViewers is one page of those who looked at an own story: {"n": how many in all, "next", "people": [..]}.
func IgViewers(acc, media, maxID string) (string, error) {
	a := igEnsure(acc)
	q := url.Values{"story_has_interactive_stickers": {"false"}}
	if maxID != "" {
		q.Set("max_id", maxID)
	}
	res, err := a.ask("GET", "media/"+url.PathEscape(media)+"/list_reel_media_viewer/?"+q.Encode(), nil)
	if err != nil {
		return "", err
	}
	people := []igViewer{}
	for _, x := range arr(res["users"]) {
		u := obj(x)
		if p := igPersonOf(u); p.User != "" {
			people = append(people, igViewer{p, igYes(u["has_liked"])})
		}
	}
	n := num(res["total_viewer_count"])
	if n == 0 {
		n = num(res["user_count"])
	}
	b, err := json.Marshal(map[string]any{"n": n, "next": str(res["next_max_id"]), "people": people})
	return string(b), err
}

type igComment struct {
	ID      string `json:"id"`
	UserID  string `json:"userId"`
	User    string `json:"user"`
	Pic     string `json:"pic"`
	Text    string `json:"text"`
	TS      int64  `json:"ts"`
	Likes   int64  `json:"likes"`
	Liked   bool   `json:"liked"`
	Replies int64  `json:"replies"`
}

func igCommentsOf(list []any) []igComment {
	out := []igComment{}
	for _, c := range list {
		m := obj(c)
		u := obj(m["user"])
		id := str(m["pk"])
		if id == "" {
			id = str(m["id"])
		}
		if id == "" || str(u["username"]) == "" {
			continue
		}
		who := str(u["pk"])
		if who == "" {
			who = str(u["id"])
		}
		out = append(out, igComment{id, who, str(u["username"]), str(u["profile_pic_url"]), str(m["text"]), num(m["created_at"]) * 1000,
			num(m["comment_like_count"]), igYes(m["has_liked_comment"]), num(m["child_comment_count"])})
	}
	return out
}

// igOn says where a list of comments goes on, as the query for its next page; "" at its end. The names differ between
// the comments of a post and the replies to one.
func igOn(res map[string]any, moreMax, nextMax, moreMin, nextMin string) string {
	if n := str(res[nextMin]); n != "" && igYes(res[moreMin]) {
		return url.Values{"min_id": {n}}.Encode()
	}
	if n := str(res[nextMax]); n != "" && igYes(res[moreMax]) {
		return url.Values{"max_id": {n}}.Encode()
	}
	return ""
}

// IgComments reads one page of a post's comments: {"next", "comments": [..]}. next goes back in as on.
func IgComments(acc, media, on string) (string, error) {
	a := igEnsure(acc)
	path := "media/" + url.PathEscape(media) + "/comments/?can_support_threading=true"
	if on != "" {
		path += "&" + on
	}
	res, err := a.ask("GET", path, nil)
	if err != nil {
		return "", err
	}
	b, err := json.Marshal(map[string]any{"comments": igCommentsOf(arr(res["comments"])),
		"next": igOn(res, "has_more_comments", "next_max_id", "has_more_headload_comments", "next_min_id")})
	return string(b), err
}

// IgReplies reads the replies to one comment, oldest first: [..]
func IgReplies(acc, media, comment string) (string, error) {
	a := igEnsure(acc)
	out := []igComment{}
	had := map[string]bool{}
	on := ""
	for i := 0; i < 6; i++ {
		path := "media/" + url.PathEscape(media) + "/comments/" + url.PathEscape(comment) + "/inline_child_comments/"
		if on != "" {
			path += "?" + on
		}
		res, err := a.ask("GET", path, nil)
		if err != nil {
			if len(out) > 0 {
				break
			}
			return "", err
		}
		fresh := 0
		for _, c := range igCommentsOf(arr(res["child_comments"])) {
			if !had[c.ID] {
				had[c.ID] = true
				fresh++
				out = append(out, c)
			}
		}
		on = igOn(res, "has_more_tail_child_comments", "next_max_child_cursor", "has_more_head_child_comments", "next_min_child_cursor")
		if on == "" || fresh == 0 {
			break
		}
	}
	sort.SliceStable(out, func(i, j int) bool { return out[i].TS < out[j].TS })
	b, err := json.Marshal(out)
	return string(b), err
}

// IgComment writes a comment under a post, or with replyTo an answer to that comment.
func IgComment(acc, media, text, replyTo string) error {
	a := igEnsure(acc)
	form := url.Values{"comment_text": {text}, "_uuid": {a.s.UUID}, "container_module": {"comments_v2"},
		"idempotence_token": {strconv.FormatInt(time.Now().UnixNano(), 10)}}
	if replyTo != "" {
		form.Set("replied_to_comment_id", replyTo)
	}
	_, err := a.ask("POST", "media/"+url.PathEscape(media)+"/comment/", form)
	return err
}

// IgCommentLike sets or takes back the heart on a comment.
func IgCommentLike(acc, comment string, on bool) error {
	a := igEnsure(acc)
	verb := "comment_like"
	if !on {
		verb = "comment_unlike"
	}
	_, err := a.ask("POST", "media/"+url.PathEscape(comment)+"/"+verb+"/", signed(map[string]any{"_uuid": a.s.UUID, "_uid": a.s.UserID, "container_module": "comments_v2"}))
	return err
}

// IgBlock blocks somebody or takes it back.
func IgBlock(acc, userID string, on bool) error {
	verb := "block"
	if !on {
		verb = "unblock"
	}
	return igEnsure(acc).turn(userID, verb, "blocking", "", on)
}

// IgHideStory keeps the own stories from somebody, or shows them again.
func IgHideStory(acc, userID string, on bool) error {
	verb := "block_friend_reel"
	if !on {
		verb = "unblock_friend_reel"
	}
	return igEnsure(acc).turn(userID, verb, "is_blocking_reel", "profile", on)
}

func (a *igAccount) turn(userID, verb, field, source string, on bool) error {
	body := map[string]any{"user_id": userID, "_uuid": a.s.UUID, "_uid": a.s.UserID}
	if source != "" {
		body["source"] = source
	}
	res, err := a.ask("POST", "friendships/"+verb+"/"+url.PathEscape(userID)+"/", signed(body))
	if err != nil {
		return err
	}
	return igTurned(res, field, on)
}

// igTurned compares what Instagram says afterwards with what was asked for.
func igTurned(res map[string]any, field string, on bool) error {
	f := obj(res["friendship_status"])
	if f == nil {
		f = res
	}
	if v, there := f[field]; there && igYes(v) != on {
		return fmt.Errorf("Instagram did not change it")
	}
	return nil
}

// IgExplore is one page of Explore, in the shape of IGFeed.
func IgExplore(acc, maxID string) (string, error) {
	a := igEnsure(acc)
	q := url.Values{"is_prefetch": {"false"}, "omit_cover_media": {"true"}, "module": {"explore_popular"}, "use_sectional_payload": {"true"},
		"include_fixed_destinations": {"true"}, "session_id": {uuid4()}}
	if maxID != "" {
		q.Set("max_id", maxID)
	}
	res, err := a.ask("GET", "discover/topical_explore/?"+q.Encode(), nil)
	if err != nil {
		return "", err
	}
	next := str(res["next_max_id"])
	if v, there := res["more_available"]; there && !igYes(v) {
		next = ""
	}
	b, err := json.Marshal(map[string]any{"next": next, "posts": igFound(res["sectional_items"])})
	return string(b), err
}

// igFound picks the posts out of the sections of Explore, whose layouts nest them differently.
func igFound(sections any) []igPost {
	posts := []igPost{}
	had := map[string]bool{}
	var walk func(v any)
	walk = func(v any) {
		if l := arr(v); l != nil {
			for _, x := range l {
				walk(x)
			}
			return
		}
		m := obj(v)
		if m == nil {
			return
		}
		if media := obj(m["media"]); media != nil {
			if p, ok := igPostOf(media); ok && !had[p.ID] && media["ad_id"] == nil && media["injected"] == nil {
				had[p.ID] = true
				posts = append(posts, p)
			}
			return
		}
		keys := make([]string, 0, len(m))
		for k := range m {
			keys = append(keys, k)
		}
		sort.Strings(keys)
		for _, k := range keys {
			walk(m[k])
		}
	}
	walk(sections)
	return posts
}

// IgUpload sends one JPEG and returns its number, for IgAlbum.
func IgUpload(acc string, data []byte) (string, error) {
	a := igEnsure(acc)
	if a.s.Auth == "" {
		return "", fmt.Errorf("instagram: not signed in")
	}
	id := strconv.FormatInt(time.Now().UnixMilli(), 10)
	return id, a.ruploadAs(id, "album", data)
}

// IgAlbum publishes uploaded pictures, [{"id","w","h"}], as one post.
func IgAlbum(acc, pictures, caption string) error {
	a := igEnsure(acc)
	var l []struct {
		ID string  `json:"id"`
		W  float64 `json:"w"`
		H  float64 `json:"h"`
	}
	if err := json.Unmarshal([]byte(pictures), &l); err != nil {
		return err
	}
	if len(l) < 2 {
		return fmt.Errorf("instagram: an album needs two pictures")
	}
	device := map[string]any{"manufacturer": "samsung", "model": "SM-S911B", "android_version": 34, "android_release": "14"}
	children := []any{}
	for _, p := range l {
		children = append(children, map[string]any{"upload_id": p.ID, "source_type": "4", "scene_capture_type": "", "device": device,
			"edits": map[string]any{"crop_original_size": []float64{p.W, p.H}, "crop_center": []float64{0, 0}, "crop_zoom": 1.0},
			"extra": map[string]any{"source_width": p.W, "source_height": p.H}})
	}
	id := strconv.FormatInt(time.Now().UnixMilli(), 10)
	_, err := a.ask("POST", "media/configure_sidecar/", signed(map[string]any{"client_sidecar_id": id, "upload_id": id, "children_metadata": children,
		"caption": caption, "source_type": "4", "_uuid": a.s.UUID, "_uid": a.s.UserID, "device_id": a.s.AndroidID, "device": device}))
	return err
}

// igMentions puts the people named on a story into it: marks is [{"id","x","y","w","h","turn"}], in parts of the page
// and of a whole turn.
func igMentions(body map[string]any, marks string) error {
	if marks == "" {
		return nil
	}
	var l []struct {
		ID               string
		X, Y, W, H, Turn float64
	}
	if err := json.Unmarshal([]byte(marks), &l); err != nil {
		return err
	}
	if len(l) == 0 {
		return nil
	}
	out := []any{}
	for _, m := range l {
		out = append(out, map[string]any{"type": "mention", "user_id": m.ID, "x": m.X, "y": m.Y, "z": 0, "width": m.W, "height": m.H, "rotation": m.Turn,
			"is_sticker": false, "display_type": "mention_username"})
	}
	b, err := json.Marshal(out)
	body["reel_mentions"], body["tap_models"] = string(b), string(b)
	return err
}
