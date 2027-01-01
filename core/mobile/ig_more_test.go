package mobile

import (
	"encoding/json"
	"testing"
)

func igJSON(t *testing.T, s string) map[string]any {
	m := map[string]any{}
	if err := json.Unmarshal([]byte(s), &m); err != nil {
		t.Fatal(err)
	}
	return m
}

func TestIgFound(t *testing.T) {
	one := func(id string) string {
		return `{"media":{"pk":"` + id + `","user":{"username":"u"},"image_versions2":{"candidates":[{"url":"x"}]}}}`
	}
	res := igJSON(t, `{"sectional_items":[{"layout_content":{"fill_items":[`+one("1")+`,`+one("2")+`],"one_by_two_item":{"clips":{"items":[`+one("3")+`]}}}},
		{"layout_content":{"medias":[`+one("2")+`,`+one("4")+`]}}]}`)
	got := ""
	for _, p := range igFound(res["sectional_items"]) {
		got += p.ID
	}
	if got != "1234" {
		t.Fatal(got)
	}
}

func TestIgOn(t *testing.T) {
	ask := func(s string) string {
		return igOn(igJSON(t, s), "has_more_comments", "next_max_id", "has_more_headload_comments", "next_min_id")
	}
	if g := ask(`{"has_more_headload_comments":true,"next_min_id":"{\"a\":1}"}`); g != "min_id=%7B%22a%22%3A1%7D" {
		t.Fatal(g)
	}
	if g := ask(`{"has_more_comments":true,"next_max_id":"7"}`); g != "max_id=7" {
		t.Fatal(g)
	}
	if g := ask(`{"has_more_comments":false,"next_max_id":"7"}`); g != "" {
		t.Fatal(g)
	}
}

func TestIgTurned(t *testing.T) {
	if igTurned(igJSON(t, `{"friendship_status":{"blocking":true}}`), "blocking", true) != nil ||
		igTurned(igJSON(t, `{"status":"ok"}`), "blocking", true) != nil ||
		igTurned(igJSON(t, `{"friendship_status":{"blocking":false}}`), "blocking", true) == nil {
		t.Fatal("wrong answer")
	}
}

func TestIgExtra(t *testing.T) {
	e, err := igExtraOf(`{"mentions":[{"id":"5","x":0.5,"y":0.25,"w":0.4,"h":0.1,"turn":0.25}],"polls":[{"x":0.5,"y":0.5,"w":0.6,"h":0.2,"text":"Q","options":["a","b"]}],
		"questions":[{"text":"W"}],"coauthors":["7","8"],"noComments":true}`)
	if err != nil {
		t.Fatal(err)
	}
	read := func(v any) map[string]any {
		var l []map[string]any
		if json.Unmarshal([]byte(v.(string)), &l) != nil || len(l) != 1 {
			t.Fatal(v)
		}
		return l[0]
	}
	body := map[string]any{}
	e.story(body)
	if m := read(body["reel_mentions"]); m["user_id"] != "5" || m["width"] != 0.4 || m["rotation"] != 0.25 {
		t.Fatal(m)
	}
	if p := read(body["story_polls"]); p["question"] != "Q" || len(arr(p["tallies"])) != 2 || p["height"] != 0.2 {
		t.Fatal(p)
	}
	if q := read(body["story_questions"]); obj(q["question_sticker"])["question"] != "W" {
		t.Fatal(q)
	}
	if body["story_sticker_ids"] != "polling_sticker_v2,question_sticker_ama" || body["audience"] != nil {
		t.Fatal(body)
	}
	body = map[string]any{}
	e.post(body)
	if body["invite_coauthor_user_ids"] != `["7","8"]` || body["disable_comments"] != "1" {
		t.Fatal(body)
	}
	if e.missing(igJSON(t, `{"media":{"id":"1"}}`)) == nil || e.missing(igJSON(t, `{"media":{"story_polls":[1],"story_questions":[1]}}`)) != nil {
		t.Fatal("stickers")
	}
}

func TestIgAsksAndKept(t *testing.T) {
	l := igAsksOf(igJSON(t, `{"story_polls":[{"poll_sticker":{"poll_id":9,"question":"Q","tallies":[{"text":"a","count":3},{"text":"b","count":0}]}}],
		"story_questions":[{"question_sticker":{"question_id":4,"question":"W"}}]}`))
	if len(l) != 2 || l[0].ID != "9" || l[0].Counts[0] != 3 || l[1].Text != "W" || l[1].Options != nil {
		t.Fatal(l)
	}
	k := igKept(igJSON(t, `{"usertags":{"in":[{"user":{"pk":"3"},"position":[0.1,0.2]}]},"location":{"name":"N","lat":1.5,"lng":2,"facebook_places_id":77}}`))
	if k["usertags"] != `{"in":[{"position":[0.1,0.2],"user_id":"3"}]}` || k["location"] == nil {
		t.Fatal(k)
	}
}
