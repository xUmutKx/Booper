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

func TestIgMentions(t *testing.T) {
	body := map[string]any{}
	if err := igMentions(body, `[{"id":"5","x":0.5,"y":0.25,"w":0.4,"h":0.1,"turn":0.25}]`); err != nil {
		t.Fatal(err)
	}
	var l []map[string]any
	if json.Unmarshal([]byte(body["reel_mentions"].(string)), &l) != nil || len(l) != 1 || l[0]["user_id"] != "5" || l[0]["width"] != 0.4 || l[0]["rotation"] != 0.25 {
		t.Fatal(body)
	}
	if body = map[string]any{}; igMentions(body, "") != nil || len(body) != 0 {
		t.Fatal(body)
	}
}
