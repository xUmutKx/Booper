package mobile

import (
	"encoding/json"
	"fmt"
	"net/url"
	"sort"
	"strings"
)

// ---- Instants ("QuickSnap"): the photos friends share for a day ----

// The query and its id are Instagram's own app's, as community projects report them; Instagram may change them.
const (
	igInstantsQuery = "IGQuickSnapGetQuickSnapsQuery"
	igInstantsDoc   = "13779138907624582369801481657"
)

type igInstantGroup struct {
	User  string        `json:"user"`
	Pic   string        `json:"pic"`
	Items []igStoryItem `json:"items"`
}

// IgInstants lists the Instants waiting for this account, grouped by sender, oldest first. Looking tells nobody.
func IgInstants(acc string) (string, error) {
	a := igEnsure(acc)
	if a.s.Auth == "" {
		return "[]", nil
	}
	res, code, err := a.do("POST", "https://i.instagram.com/graphql_www", url.Values{
		"fb_api_req_friendly_name": {igInstantsQuery}, "client_doc_id": {igInstantsDoc},
		"variables": {`{"request":{}}`}, "server_timestamps": {"true"},
	}, "X-FB-Friendly-Name", igInstantsQuery, "X-Client-Doc-Id", igInstantsDoc, "X-Root-Field-Name", "xdt_get_quick_snaps")
	if err != nil {
		return "", err
	}
	var list []any
	found := false
	// the field may carry a longer name ("1$xdt_get_quick_snaps(request:$request)")
	for k, v := range obj(res["data"]) {
		if strings.Contains(k, "xdt_get_quick_snaps") && obj(v) != nil {
			list, found = arr(obj(v)["items_ordered_by_time"]), true
		}
	}
	if code >= 400 || !found {
		return "", fmt.Errorf("instagram: Instants could not be read (%d)", code)
	}
	return igInstantGroups(list, "Instagram")
}

// igInstantGroups puts Instants together by who shared them; nameless ones belong to who.
func igInstantGroups(list []any, who string) (string, error) {
	byUser := map[string]*igInstantGroup{}
	order := []string{}
	for _, x := range list {
		m := obj(x)
		u := obj(m["user"])
		if u == nil {
			u = obj(m["owner"])
		}
		name := str(u["username"])
		if name == "" {
			name = who
		}
		it := igStoryItem{TS: num(m["taken_at"]) * 1000, ID: str(m["pk"])}
		c := arr(obj(m["image_versions2"])["candidates"])
		if len(c) > 0 {
			it.URL, it.Type = str(obj(c[0])["url"]), "image"
		}
		if v := arr(m["video_versions"]); len(v) > 0 {
			it.URL, it.Type = it.URL+"#v="+str(obj(v[0])["url"]), "video"
		}
		if it.URL == "" {
			continue
		}
		g := byUser[name]
		if g == nil {
			g = &igInstantGroup{User: name, Pic: str(u["profile_pic_url"])}
			byUser[name] = g
			order = append(order, name)
		}
		g.Items = append(g.Items, it)
	}
	out := []igInstantGroup{}
	for _, name := range order {
		g := byUser[name]
		sort.SliceStable(g.Items, func(i, j int) bool { return g.Items[i].TS < g.Items[j].TS })
		out = append(out, *g)
	}
	b, err := json.Marshal(out)
	return string(b), err
}
