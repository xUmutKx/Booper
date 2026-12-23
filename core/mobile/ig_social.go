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
