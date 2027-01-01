package mobile

import (
	"encoding/json"
	"fmt"
)

// IgClose lists the close friends: [people]. Instagram may not answer this; the marks of IgFollows say it too.
func IgClose(acc string) (string, error) {
	a := igEnsure(acc)
	res, err := a.ask("GET", "friendships/besties/", nil)
	if err != nil {
		return "", err
	}
	if _, there := res["users"]; !there {
		return "", fmt.Errorf("instagram: no list of close friends")
	}
	people := []igPerson{}
	for _, u := range arr(res["users"]) {
		p := igPersonOf(obj(u))
		p.Close = true
		people = append(people, p)
	}
	b, err := json.Marshal(people)
	return string(b), err
}

// IgCloseSet puts somebody on the list of close friends or takes them off it. They are not told.
func IgCloseSet(acc, userID string, on bool) error {
	a := igEnsure(acc)
	one, _ := json.Marshal([]string{userID})
	add, remove := string(one), "[]"
	if !on {
		add, remove = remove, add
	}
	res, err := a.ask("POST", "friendships/set_besties/", signed(map[string]any{"module": "profile", "source": "profile_actions",
		"block_on_empty_thread_creation": "false", "add": add, "remove": remove, "_uuid": a.s.UUID, "_uid": a.s.UserID}))
	if err != nil {
		return err
	}
	return closeIs(res, userID, on)
}

// closeIs compares what Instagram says about somebody afterwards with what was asked for.
func closeIs(res map[string]any, userID string, on bool) error {
	if v, there := obj(obj(res["friendship_statuses"])[userID])["is_bestie"]; there && igYes(v) != on {
		return fmt.Errorf("Instagram did not change the list of close friends")
	}
	return nil
}
