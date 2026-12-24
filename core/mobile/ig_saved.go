package mobile

import (
	"encoding/json"
	"net/url"
)

// IgSave puts a post into the account's saved posts, or takes it out.
func IgSave(acc, media string, on bool) error {
	a := igEnsure(acc)
	verb := "save"
	if !on {
		verb = "unsave"
	}
	_, err := a.ask("POST", "media/"+url.PathEscape(media)+"/"+verb+"/", url.Values{"media_id": {media}, "_uuid": {a.s.UUID}})
	return err
}

// IgSaved returns one page of the saved posts, in the shape of IGFeed.
func IgSaved(acc, maxID string) (string, error) {
	a := igEnsure(acc)
	path := "feed/saved/posts/"
	if maxID != "" {
		path += "?max_id=" + url.QueryEscape(maxID)
	}
	res, err := a.ask("GET", path, nil)
	if err != nil {
		return `{"posts":[]}`, err
	}
	posts := []igPost{}
	for _, x := range arr(res["items"]) {
		if p, ok := igPostOf(obj(obj(x)["media"])); ok {
			posts = append(posts, p)
		}
	}
	next := ""
	if igYes(res["more_available"]) {
		next = str(res["next_max_id"])
	}
	b, _ := json.Marshal(map[string]any{"next": next, "posts": posts})
	return string(b), nil
}
