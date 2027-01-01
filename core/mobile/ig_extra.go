package mobile

import (
	"encoding/json"
	"fmt"
	"net/url"
)

// ---- Instagram: what goes along with something that is shared, and looking after the own posts ----

// igMark is something a finger can touch on a story, measured in parts of the page and of a whole turn.
type igMark struct {
	ID               string // the person, for a mention
	X, Y, W, H, Turn float64
	Text             string   // the question, for a poll or a question
	Options          []string // the answers of a poll
}

func (m igMark) at(more map[string]any) map[string]any {
	more["x"], more["y"], more["z"], more["width"], more["height"], more["rotation"] = m.X, m.Y, 0, m.W, m.H, m.Turn
	return more
}

// igExtra is what the app may send along with a post or a story, as JSON.
type igExtra struct {
	Close      bool     // a story for the close friends only
	Mentions   []igMark // people named on a story
	Polls      []igMark
	Questions  []igMark
	Coauthors  []string // people who are asked to have the post on their profile too
	NoComments bool
}

func igExtraOf(s string) (igExtra, error) {
	var e igExtra
	if s == "" {
		return e, nil
	}
	return e, json.Unmarshal([]byte(s), &e)
}

func igText(v any) string { b, _ := json.Marshal(v); return string(b) }

// story puts everything that belongs to a story into its body.
func (e igExtra) story(body map[string]any) {
	if e.Close {
		body["audience"] = igClose
	}
	if len(e.Mentions) > 0 {
		out := []any{}
		for _, m := range e.Mentions {
			out = append(out, m.at(map[string]any{"type": "mention", "user_id": m.ID, "is_sticker": false, "display_type": "mention_username"}))
		}
		body["reel_mentions"], body["tap_models"] = igText(out), igText(out)
	}
	stickers := ""
	if len(e.Polls) > 0 {
		out := []any{}
		for _, m := range e.Polls {
			tallies := []any{}
			for _, o := range m.Options {
				tallies = append(tallies, map[string]any{"text": o, "font_size": 28.0, "count": 0})
			}
			out = append(out, m.at(map[string]any{"question": m.Text, "tallies": tallies, "viewer_vote": 0, "viewer_can_vote": true,
				"is_shared_result": false, "finished": false, "is_multi_option_poll": len(tallies) > 2, "is_sticker": true}))
		}
		body["story_polls"], stickers = igText(out), "polling_sticker_v2"
	}
	if len(e.Questions) > 0 {
		out := []any{}
		for _, m := range e.Questions {
			out = append(out, m.at(map[string]any{"is_sticker": true, "question_sticker": map[string]any{"question": m.Text, "question_type": "text",
				"background_color": "#ffffff", "text_color": "#000000", "viewer_can_interact": false}}))
		}
		body["story_questions"] = igText(out)
		if stickers != "" {
			stickers += ","
		}
		stickers += "question_sticker_ama"
	}
	if stickers != "" {
		body["story_sticker_ids"] = stickers
	}
}

// post puts everything that belongs to a post into its body.
func (e igExtra) post(body map[string]any) {
	if len(e.Coauthors) > 0 {
		body["invite_coauthor_user_ids"], body["invite_coauthor_user_id"], body["coauthor_post"] = igText(e.Coauthors), e.Coauthors[0], "1"
	}
	if e.NoComments {
		body["disable_comments"] = "1"
	}
}

// shared looks at the story that is out now: for the right people, and with what was put on it.
func (e igExtra) shared(a *igAccount, res map[string]any) error {
	if e.Close {
		if err := a.onlyClose(res); err != nil {
			return err
		}
	}
	return e.missing(res)
}

func (e igExtra) missing(res map[string]any) error {
	m := obj(res["media"])
	if m == nil {
		return nil
	}
	if (len(e.Polls) > 0 && len(arr(m["story_polls"])) == 0) || (len(e.Questions) > 0 && len(arr(m["story_questions"])) == 0) {
		return fmt.Errorf("The story is out, but Instagram left out the poll or the question")
	}
	return nil
}

// igAsk is a poll or a question on a story, with what came in so far.
type igAsk struct {
	ID      string   `json:"id"`
	Text    string   `json:"text"`
	Options []string `json:"options,omitempty"` // empty for a question
	Counts  []int64  `json:"counts,omitempty"`
}

func igAsksOf(it map[string]any) []igAsk {
	var out []igAsk
	for _, x := range arr(it["story_polls"]) {
		p := obj(obj(x)["poll_sticker"])
		q := igAsk{ID: str(p["poll_id"]), Text: str(p["question"])}
		if q.ID == "" {
			q.ID = str(p["id"])
		}
		for _, t := range arr(p["tallies"]) {
			q.Options, q.Counts = append(q.Options, str(obj(t)["text"])), append(q.Counts, num(obj(t)["count"]))
		}
		if len(q.Options) > 0 {
			out = append(out, q)
		}
	}
	for _, x := range arr(it["story_questions"]) {
		if p := obj(obj(x)["question_sticker"]); str(p["question_id"]) != "" {
			out = append(out, igAsk{ID: str(p["question_id"]), Text: str(p["question"])})
		}
	}
	return out
}

// IgAnswers reads what people wrote to a question on an own story: {"next", "answers": [{"user","pic","text"}]}.
func IgAnswers(acc, media, question, maxID string) (string, error) {
	a := igEnsure(acc)
	path := "media/" + url.PathEscape(media) + "/" + url.PathEscape(question) + "/story_question_responses/"
	if maxID != "" {
		path += "?" + url.Values{"max_id": {maxID}}.Encode()
	}
	res, err := a.ask("GET", path, nil)
	if err != nil {
		return "", err
	}
	info := obj(res["responder_info"])
	type answer struct {
		User string `json:"user"`
		Pic  string `json:"pic"`
		Text string `json:"text"`
	}
	out := []answer{}
	for _, x := range arr(info["responders"]) {
		m := obj(x)
		u := obj(m["user"])
		out = append(out, answer{str(u["username"]), str(u["profile_pic_url"]), str(m["response"])})
	}
	next := ""
	if igYes(info["more_available"]) {
		next = str(info["max_id"])
	}
	b, err := json.Marshal(map[string]any{"next": next, "answers": out})
	return string(b), err
}

// IgArchivePost takes an own post off the profile without deleting it, or puts it back.
func IgArchivePost(acc, media string, on bool) error {
	a := igEnsure(acc)
	verb := "only_me"
	if !on {
		verb = "undo_only_me"
	}
	_, err := a.ask("POST", "media/"+url.PathEscape(media)+"/"+verb+"/", signed(map[string]any{"media_id": media, "_uuid": a.s.UUID, "_uid": a.s.UserID}))
	return err
}

// IgArchived is one page of the posts that were archived, in the shape of IGFeed.
func IgArchived(acc, maxID string) (string, error) {
	a := igEnsure(acc)
	path := "feed/only_me_feed/"
	if maxID != "" {
		path += "?" + url.Values{"max_id": {maxID}}.Encode()
	}
	res, err := a.ask("GET", path, nil)
	if err != nil {
		return "", err
	}
	posts := []igPost{}
	for _, x := range arr(res["items"]) {
		m := obj(x)
		if in := obj(m["media"]); in != nil {
			m = in
		}
		if p, ok := igPostOf(m); ok {
			posts = append(posts, p)
		}
	}
	next := ""
	if igYes(res["more_available"]) {
		next = str(res["next_max_id"])
	}
	b, err := json.Marshal(map[string]any{"next": next, "posts": posts})
	return string(b), err
}

// IgCaption changes the words under an own post.
func IgCaption(acc, media, text string) error {
	a := igEnsure(acc)
	// what is not sent along would be taken off the post: the tagged people and the place stay
	old, err := a.ask("GET", "media/"+url.PathEscape(media)+"/info/", nil)
	if err != nil {
		return err
	}
	l := arr(old["items"])
	if len(l) == 0 {
		return fmt.Errorf("instagram: this post could not be read")
	}
	body := igKept(obj(l[0]))
	body["caption_text"], body["_uuid"], body["_uid"], body["device_id"] = text, a.s.UUID, a.s.UserID, a.s.AndroidID
	_, err = a.ask("POST", "media/"+url.PathEscape(media)+"/edit_media/", signed(body))
	return err
}

// igKept repeats what a post carries besides its words, in the form an edit takes it.
func igKept(m map[string]any) map[string]any {
	body := map[string]any{}
	in := []any{}
	for _, x := range arr(obj(m["usertags"])["in"]) {
		t := obj(x)
		who := str(obj(t["user"])["pk"])
		if who == "" {
			who = str(obj(t["user"])["id"])
		}
		if who != "" {
			in = append(in, map[string]any{"user_id": who, "position": t["position"]})
		}
	}
	if len(in) > 0 {
		body["usertags"] = igText(map[string]any{"in": in})
	}
	if p := obj(m["location"]); p != nil {
		id := str(p["facebook_places_id"])
		if id == "" {
			id = str(p["external_id"])
		}
		if id != "" {
			body["location"] = igText(map[string]any{"name": str(p["name"]), "address": str(p["address"]), "lat": p["lat"], "lng": p["lng"],
				"external_source": "facebook_places", "facebook_places_id": id})
		}
	}
	return body
}

// IgCommentsOff closes the comments of an own post, or opens them again.
func IgCommentsOff(acc, media string, off bool) error {
	a := igEnsure(acc)
	verb := "disable_comments"
	if !off {
		verb = "enable_comments"
	}
	_, err := a.ask("POST", "media/"+url.PathEscape(media)+"/"+verb+"/", signed(map[string]any{"_uuid": a.s.UUID, "_uid": a.s.UserID}))
	return err
}

// IgCommentDelete takes down an own comment, or one under an own post.
func IgCommentDelete(acc, media, comment string) error {
	a := igEnsure(acc)
	_, err := a.ask("POST", "media/"+url.PathEscape(media)+"/comment/bulk_delete/", signed(map[string]any{"comment_ids_to_delete": comment,
		"container_module": "comments_v2", "_uuid": a.s.UUID, "_uid": a.s.UserID}))
	return err
}

// IgCircle is one page of the own "followers" or "following" without asking how each of them stands: {"next","people"}.
func IgCircle(acc, kind, maxID string) (string, error) {
	if kind != "followers" && kind != "following" {
		return "", fmt.Errorf("instagram: unknown list")
	}
	a := igEnsure(acc)
	q := url.Values{"count": {"200"}}
	if maxID != "" {
		q.Set("max_id", maxID)
	}
	res, err := a.ask("GET", "friendships/"+a.s.UserID+"/"+kind+"/?"+q.Encode(), nil)
	if err != nil {
		return "", err
	}
	people := []igPerson{}
	for _, u := range arr(res["users"]) {
		people = append(people, igPersonOf(obj(u)))
	}
	b, err := json.Marshal(map[string]any{"next": str(res["next_max_id"]), "people": people})
	return string(b), err
}

// IgFollowsMe says whether somebody follows this account right now.
func IgFollowsMe(acc, userID string) (bool, error) {
	res, err := igEnsure(acc).ask("GET", "friendships/show/"+url.PathEscape(userID)+"/", nil)
	if err != nil {
		return false, err
	}
	return igYes(res["followed_by"]), nil
}
