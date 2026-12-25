package mobile

import (
	"encoding/json"
	"net/url"
	"regexp"
	"strconv"
	"strings"
)

// ---- Instagram: what happened on the account (likes, comments, new followers) and who asks to follow ----

type igNewsItem struct {
	ID    string `json:"id"`
	Text  string `json:"text"`
	User  string `json:"user"`
	Pic   string `json:"pic"`
	Post  string `json:"post"`
	Cover string `json:"cover"`
	TS    int64  `json:"ts"`
}

// a name inside a rich text: {name|colour|bold|link}
var igRich = regexp.MustCompile(`\{([^{}|]*)\|[^{}]*\}`)
var igRichUser = regexp.MustCompile(`\{([^{}|]*)\|[^{}]*\|user\?[^{}]*\}`)

func igNewsOf(res map[string]any) []igNewsItem {
	out := []igNewsItem{}
	have := map[string]bool{}
	for _, k := range []string{"priority_stories", "new_stories", "old_stories"} {
		for _, x := range arr(res[k]) {
			m := obj(x)
			g := obj(m["args"])
			if g == nil {
				continue
			}
			rich := str(g["rich_text"])
			n := igNewsItem{ID: str(m["pk"]), Text: str(g["text"]), User: str(g["profile_name"]), Pic: str(g["profile_image"])}
			if n.Text == "" {
				n.Text = igRich.ReplaceAllString(rich, "$1")
			}
			if n.User == "" {
				n.User = str(obj(obj(g["inline_follow"])["user_info"])["username"])
			}
			if n.User == "" {
				if r := igRichUser.FindStringSubmatch(rich); r != nil {
					n.User = r[1]
				}
			}
			if at, err := strconv.ParseFloat(str(g["timestamp"]), 64); err == nil {
				n.TS = int64(at * 1000)
			}
			if l := arr(g["media"]); len(l) > 0 {
				n.Post, n.Cover = str(obj(l[0])["id"]), str(obj(l[0])["image"])
			}
			if n.ID == "" {
				n.ID = strconv.FormatInt(n.TS, 10) + n.User
			}
			if n.Text == "" || have[n.ID] {
				continue
			}
			have[n.ID] = true
			out = append(out, n)
		}
	}
	return out
}

// IgNews lists it: {"items":[..],"requests":[people]}. Asking marks nothing as seen.
func IgNews(acc string) (string, error) {
	a := igEnsure(acc)
	res, err := a.ask("GET", "news/inbox/?mark_as_seen=false", nil)
	if err != nil {
		return "", err
	}
	people := []igPerson{}
	// only a private account has these; without them the rest still shows
	if p, err := a.ask("GET", "friendships/pending/", nil); err == nil {
		for _, u := range arr(p["users"]) {
			people = append(people, igPersonOf(obj(u)))
		}
	}
	b, err := json.Marshal(map[string]any{"items": igNewsOf(res), "requests": people})
	return string(b), err
}

// IgNewsSeen tells Instagram that they were looked at.
func IgNewsSeen(acc string) error {
	a := igEnsure(acc)
	_, err := a.ask("POST", "news/inbox_seen/", url.Values{"_uuid": {a.s.UUID}})
	return err
}

// IgAnswer accepts a follow request or turns it down.
func IgAnswer(acc, userID string, yes bool) error {
	a := igEnsure(acc)
	verb := "ignore"
	if yes {
		verb = "approve"
	}
	_, err := a.ask("POST", "friendships/"+verb+"/"+url.PathEscape(userID)+"/", signed(map[string]any{
		"user_id": userID, "_uid": a.s.UserID, "_uuid": a.s.UUID, "radio_type": "wifi-none",
	}))
	return err
}

// common reads who of those I follow also follows this account, as Instagram writes it under a profile.
func (p *igPerson) common(u map[string]any) {
	p.KnownN = num(u["mutual_followers_count"])
	for _, x := range arr(u["profile_context_facepile_users"]) {
		m := obj(x)
		if n := str(m["username"]); n != "" {
			p.Known = append(p.Known, n)
			p.KnownPics = append(p.KnownPics, str(m["profile_pic_url"]))
		}
	}
	p.KnownText = strings.TrimSpace(str(u["profile_context"]))
}
