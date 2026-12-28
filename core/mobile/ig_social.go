package mobile

import (
	"encoding/json"
	"fmt"
	"net/url"
	"sort"
	"strconv"
	"strings"
	"time"
)

// ---- Instagram: the heart and the comments of a post, and answering a story ----

// IgLike sets or takes back the heart on a post.
func IgLike(acc, media string, on bool) error {
	a := igEnsure(acc)
	verb := "like"
	if !on {
		verb = "unlike"
	}
	_, err := a.ask("POST", "media/"+url.PathEscape(media)+"/"+verb+"/", url.Values{
		"media_id": {media}, "_uuid": {a.s.UUID}, "container_module": {"feed_timeline"},
	})
	return err
}

type igComment struct {
	User string `json:"user"`
	Text string `json:"text"`
}

// IgComments reads the first page of a post's comments.
func IgComments(acc, media string) (string, error) {
	a := igEnsure(acc)
	res, err := a.ask("GET", "media/"+url.PathEscape(media)+"/comments/?can_support_threading=true", nil)
	if err != nil {
		return "", err
	}
	out := []igComment{}
	for _, c := range arr(res["comments"]) {
		m := obj(c)
		out = append(out, igComment{str(obj(m["user"])["username"]), str(m["text"])})
	}
	b, err := json.Marshal(out)
	return string(b), err
}

// IgComment writes a comment under a post.
func IgComment(acc, media, text string) error {
	a := igEnsure(acc)
	_, err := a.ask("POST", "media/"+url.PathEscape(media)+"/comment/", url.Values{
		"comment_text": {text}, "_uuid": {a.s.UUID}, "container_module": {"comments_v2"},
		"idempotence_token": {strconv.FormatInt(time.Now().UnixNano(), 10)},
	})
	return err
}

// IgStoryReply answers a story as a direct message; media is the item's full id, "media_owner".
func IgStoryReply(acc, media, text string) error {
	a := igEnsure(acc)
	i := strings.LastIndex(media, "_")
	if i < 0 {
		return fmt.Errorf("instagram: this story cannot be answered")
	}
	owner := media[i+1:]
	ctx := strconv.FormatInt(time.Now().UnixNano()>>1, 10)
	_, err := a.ask("POST", "direct_v2/threads/broadcast/reel_share/", url.Values{
		"action": {"send_item"}, "recipient_users": {"[[" + owner + "]]"}, "media_id": {media}, "reel_id": {owner},
		"text": {text}, "entry": {"reel"}, "client_context": {ctx}, "mutation_token": {ctx}, "offline_threading_id": {ctx},
		"_uuid": {a.s.UUID}, "device_id": {a.s.AndroidID},
	})
	return err
}

type igHighlight struct {
	ID    string `json:"id"`
	Title string `json:"title"`
	Pic   string `json:"pic"`
}

// IgHighlights lists the stories somebody keeps on their profile.
func IgHighlights(acc, userID string) (string, error) {
	a := igEnsure(acc)
	res, err := a.ask("GET", "highlights/"+url.PathEscape(userID)+"/highlights_tray/", nil)
	if err != nil {
		return "", err
	}
	out := []igHighlight{}
	for _, t := range arr(res["tray"]) {
		m := obj(t)
		if id := str(m["id"]); id != "" {
			out = append(out, igHighlight{id, str(m["title"]), str(obj(obj(m["cover_media"])["cropped_image_version"])["url"])})
		}
	}
	b, err := json.Marshal(out)
	return string(b), err
}

// IgHighlight reads the stories inside one of them: {"items":[...]}, the items as in the story tray.
func IgHighlight(acc, id string) (string, error) {
	a := igEnsure(acc)
	res, err := a.ask("GET", "feed/reels_media/?"+url.Values{"reel_ids": {id}}.Encode(), nil)
	if err != nil {
		return "", err
	}
	items := igStoryItems(arr(obj(obj(res["reels"])[id])["items"]))
	if items == nil {
		items = []igStoryItem{}
	}
	b, err := json.Marshal(map[string]any{"items": items})
	return string(b), err
}

// IgFollows is one page of somebody's followers or of those they follow (kind "followers" or "following"), or who liked the post userID (kind "likers"), each
// marked with whether the signed-in account follows them too: {"next":"..","people":[..]}.
func IgFollows(acc, userID, kind, maxID, query string) (string, error) {
	if kind != "followers" && kind != "following" && kind != "likers" {
		return "", fmt.Errorf("instagram: unknown list")
	}
	a := igEnsure(acc)
	q := url.Values{"count": {"100"}}
	if maxID != "" {
		q.Set("max_id", maxID)
	}
	if query != "" {
		q.Set("query", query)
	}
	path := "friendships/" + url.PathEscape(userID) + "/" + kind + "/?" + q.Encode()
	if kind == "likers" {
		path = "media/" + url.PathEscape(userID) + "/likers/"
	}
	res, err := a.ask("GET", path, nil)
	if err != nil {
		return "", err
	}
	people := []igPerson{}
	ids := []string{}
	for _, u := range arr(res["users"]) {
		p := igPersonOf(obj(u))
		people = append(people, p)
		ids = append(ids, p.ID)
	}
	if len(ids) > 0 {
		// without it the list still shows, only unmarked
		if st, err := a.ask("POST", "friendships/show_many/", url.Values{"user_ids": {strings.Join(ids, ",")}, "_uuid": {a.s.UUID}}); err == nil {
			all := obj(st["friendship_statuses"])
			for i := range people {
				people[i].friendship(obj(all[people[i].ID]))
			}
		}
	}
	b, err := json.Marshal(map[string]any{"next": str(res["next_max_id"]), "people": people})
	return string(b), err
}

// IgFollow follows somebody or stops it; taking it back also withdraws a request that still waits.
// It answers how things stand then: "following", "requested" or "".
func IgFollow(acc, userID string, on bool) (string, error) {
	a := igEnsure(acc)
	verb := "create"
	if !on {
		verb = "destroy"
	}
	send := func() (string, error) {
		res, err := a.ask("POST", "friendships/"+verb+"/"+url.PathEscape(userID)+"/", signed(map[string]any{
			"user_id": userID, "_uid": a.s.UserID, "_uuid": a.s.UUID, "device_id": a.s.AndroidID, "radio_type": "wifi-none",
		}))
		if err != nil {
			return "", err
		}
		st := obj(res["friendship_status"])
		if st == nil {
			// it said yes without saying how things stand
			if st, err = a.ask("GET", "friendships/show/"+url.PathEscape(userID)+"/", nil); err != nil {
				return "", err
			}
		}
		switch {
		case igYes(st["following"]):
			return "following", nil
		case igYes(st["outgoing_request"]):
			return "requested", nil
		}
		return "", nil
	}
	now, err := send()
	if err == nil && !on && now != "" {
		// both a follow and a request can stand at once: the first call takes back only one of them
		time.Sleep(time.Second)
		if now, err = send(); err == nil && now != "" {
			err = fmt.Errorf("Instagram did not take it back, try again later")
		}
	}
	return now, err
}

// IgArchive lists the days of the own story archive, newest first: [{"id","ts"}].
func IgArchive(acc string) (string, error) {
	a := igEnsure(acc)
	res, err := a.ask("GET", "archive/reel/day_shells/?"+url.Values{
		"include_suggested_highlights": {"false"}, "is_in_archive_home": {"true"}, "include_cover": {"0"},
		"timezone_offset": {strconv.Itoa(func() int { _, o := time.Now().Zone(); return o }())},
	}.Encode(), nil)
	if err != nil {
		return "", err
	}
	type day struct {
		ID string `json:"id"`
		TS int64  `json:"ts"`
	}
	out := []day{}
	for _, x := range arr(res["items"]) {
		if m := obj(x); str(m["id"]) != "" {
			out = append(out, day{str(m["id"]), num(m["timestamp"]) * 1000})
		}
	}
	sort.SliceStable(out, func(i, j int) bool { return out[i].TS > out[j].TS })
	b, err := json.Marshal(out)
	return string(b), err
}

// IgReels reads the stories of several reels at once (ids with commas between), newest first.
func IgReels(acc, ids string) (string, error) {
	a := igEnsure(acc)
	res, err := a.ask("GET", "feed/reels_media/?"+url.Values{"reel_ids": strings.Split(ids, ",")}.Encode(), nil)
	if err != nil {
		return "", err
	}
	out := []igStoryItem{}
	for _, r := range obj(res["reels"]) {
		out = append(out, igStoryItems(arr(obj(r)["items"]))...)
	}
	sort.SliceStable(out, func(i, j int) bool { return out[i].TS > out[j].TS })
	b, err := json.Marshal(out)
	return string(b), err
}

// IgHighlightSave makes a highlight of stories (full media ids with commas between), or, with an id, renames it and adds them.
func IgHighlightSave(acc, id, title, media string) error {
	a := igEnsure(acc)
	list := []string{}
	for _, m := range strings.Split(media, ",") {
		if m != "" {
			list = append(list, m)
		}
	}
	ids, _ := json.Marshal(list)
	v := map[string]any{"source": "self_profile", "_uid": a.s.UserID, "_uuid": a.s.UUID, "title": title}
	path := "highlights/create_reel/"
	if id != "" {
		path = "highlights/" + url.PathEscape(id) + "/edit_reel/"
		v["added_media_ids"] = string(ids)
		v["removed_media_ids"] = "[]"
	} else {
		if len(list) == 0 {
			return fmt.Errorf("instagram: no story chosen")
		}
		cover, _ := json.Marshal(map[string]string{"media_id": list[0]})
		v["creation_id"] = strconv.FormatInt(time.Now().Unix(), 10)
		v["cover"] = string(cover)
		v["media_ids"] = string(ids)
	}
	_, err := a.ask("POST", path, signed(v))
	return err
}

// IgHighlightDelete takes a highlight off the profile; its stories stay in the archive.
func IgHighlightDelete(acc, id string) error {
	a := igEnsure(acc)
	_, err := a.ask("POST", "highlights/"+url.PathEscape(id)+"/delete_reel/", signed(map[string]any{"_uid": a.s.UserID, "_uuid": a.s.UUID}))
	return err
}
