package mobile

import (
	"encoding/json"
	"fmt"
	"net/url"
	"strings"
)

// ---- What belongs to the own Instagram account: taking things down again, and the profile ----

const (
	igInstantHistoryQuery = "IGQuickSnapGetHistoryPaginatedQuery"
	igInstantHistoryDoc   = "202528380816979569862257718136"
)

// IgDelete takes down an own post, reel or story.
func IgDelete(acc, media string) error {
	a := igEnsure(acc)
	res, err := a.ask("POST", "media/"+url.PathEscape(media)+"/delete/", signed(map[string]any{
		"media_id": media, "_uuid": a.s.UUID, "_uid": a.s.UserID, "device_id": a.s.AndroidID,
	}))
	if err != nil {
		return err
	}
	if v, there := res["did_delete"]; there && !igYes(v) {
		return fmt.Errorf("instagram: it was not deleted")
	}
	return nil
}

// IgInstantDelete takes back an own Instant.
func IgInstantDelete(acc, media string) error {
	a := igEnsure(acc)
	_, err := a.ask("POST", "media/"+url.PathEscape(media)+"/soft_delete/", signed(map[string]any{
		"media_id": media, "_uuid": a.s.UUID, "_uid": a.s.UserID,
	}))
	return err
}

// IgOwnInstants lists the Instants this account shared, in the form of IgInstants.
func IgOwnInstants(acc string) (string, error) {
	a := igEnsure(acc)
	if a.s.Auth == "" {
		return "[]", nil
	}
	res, code, err := a.do("POST", "https://i.instagram.com/graphql_www", url.Values{
		"fb_api_req_friendly_name": {igInstantHistoryQuery}, "client_doc_id": {igInstantHistoryDoc},
		"variables": {`{"first":20}`}, "server_timestamps": {"true"},
	}, "X-FB-Friendly-Name", igInstantHistoryQuery, "X-Client-Doc-Id", igInstantHistoryDoc)
	if err != nil {
		return "", err
	}
	list, found := igHistory(res["data"])
	if code >= 400 || !found {
		return "", fmt.Errorf("instagram: Instants could not be read (%d)", code)
	}
	return igInstantGroups(list, a.s.Username)
}

// igHistory finds the edges of the history, whatever the fields around them are called this time.
func igHistory(v any) ([]any, bool) {
	o := obj(v)
	for k, x := range o {
		if strings.Contains(k, "quick_snap") && strings.Contains(k, "history") {
			if h := obj(x); h != nil {
				list := []any{}
				for _, e := range arr(h["edges"]) {
					if n := obj(obj(e)["node"]); n != nil {
						list = append(list, n)
					}
				}
				return list, true
			}
		}
	}
	for _, x := range o {
		if list, ok := igHistory(x); ok {
			return list, true
		}
	}
	return nil, false
}

type igLink struct {
	ID    string `json:"id"`
	URL   string `json:"url"`
	Title string `json:"title"`
}

func igLinksOf(u map[string]any) []igLink {
	out := []igLink{}
	for _, x := range arr(u["bio_links"]) {
		m := obj(x)
		if s := str(m["url"]); s != "" {
			out = append(out, igLink{ID: str(m["link_id"]), URL: s, Title: str(m["title"])})
		}
	}
	if s := str(u["external_url"]); len(out) == 0 && s != "" {
		out = append(out, igLink{URL: s})
	}
	return out
}

func (a *igAccount) self() (map[string]any, error) {
	res, err := a.ask("GET", "accounts/current_user/?edit=true", nil)
	if err != nil {
		return nil, err
	}
	u := obj(res["user"])
	if str(u["username"]) == "" {
		return nil, fmt.Errorf("instagram: the profile could not be read")
	}
	return u, nil
}

// IgAccount reads what can be edited of the own profile.
func IgAccount(acc string) (string, error) {
	u, err := igEnsure(acc).self()
	if err != nil {
		return "", err
	}
	b, err := json.Marshal(map[string]any{"user": str(u["username"]), "name": str(u["full_name"]), "bio": str(u["biography"]),
		"pic": str(u["profile_pic_url"]), "private": igYes(u["is_private"]), "links": igLinksOf(u)})
	return string(b), err
}

// IgEdit changes the own username, name, bio and links (JSON: [{id,url,title}], a new one without id). Instagram wants
// the whole profile back, so the rest is read first and sent as it is.
func IgEdit(acc, user, name, bio, links string) error {
	want := []igLink{}
	if err := json.Unmarshal([]byte(links), &want); err != nil {
		return err
	}
	a := igEnsure(acc)
	u, err := a.self()
	if err != nil {
		return err
	}
	if user = strings.TrimPrefix(strings.TrimSpace(user), "@"); user == "" {
		user = str(u["username"])
	}
	have := igLinksOf(u)
	first := str(u["external_url"])
	changed := len(have) != len(want)
	for i := 0; !changed && i < len(want); i++ {
		changed = have[i] != want[i]
	}
	if changed {
		if first = ""; len(want) > 0 {
			first = want[0].URL
		}
	}
	if user != str(u["username"]) || name != str(u["full_name"]) || bio != str(u["biography"]) {
		if _, err = a.ask("POST", "accounts/edit_profile/", signed(map[string]any{
			"username": user, "email": str(u["email"]), "phone_number": str(u["phone_number"]),
			"full_name": name, "biography": bio, "external_url": first, "_uuid": a.s.UUID, "_uid": a.s.UserID, "device_id": a.s.AndroidID,
		})); err != nil {
			return err
		}
		if user != a.s.Username {
			a.s.Username = user
			a.save()
			state(a.id, true, "Connected", user)
		}
	}
	if !changed {
		return nil
	}
	kept := map[string]bool{}
	list := []map[string]any{}
	for _, l := range want {
		m := map[string]any{"url": l.URL, "title": l.Title, "link_type": "external"}
		if l.ID != "" {
			m["link_id"] = l.ID
			kept[l.ID] = true
		}
		list = append(list, m)
	}
	gone := []string{}
	for _, l := range have {
		if l.ID != "" && !kept[l.ID] {
			gone = append(gone, l.ID)
		}
	}
	if len(gone) > 0 {
		if _, err = a.ask("POST", "accounts/remove_bio_links/", signed(map[string]any{"link_ids": gone, "_uid": a.s.UserID, "_uuid": a.s.UUID})); err != nil {
			return err
		}
	}
	if len(list) == 0 {
		return nil
	}
	b, _ := json.Marshal(list)
	_, err = a.ask("POST", "accounts/update_bio_links/", signed(map[string]any{"updated_links": string(b), "_uid": a.s.UserID, "_uuid": a.s.UUID}))
	return err
}

// IgPrivate makes the own account private or public.
func IgPrivate(acc string, on bool) error {
	a := igEnsure(acc)
	path := "accounts/set_public/"
	if on {
		path = "accounts/set_private/"
	}
	_, err := a.ask("POST", path, signed(map[string]any{"_uid": a.s.UserID, "_uuid": a.s.UUID}))
	return err
}
