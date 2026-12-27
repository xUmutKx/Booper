package mobile

import (
	"encoding/json"
	"fmt"
	"net/url"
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
