package mobile

import (
	"encoding/json"
	"fmt"
	"net/url"
	"strconv"
	"strings"
	"time"
)

// ---- Notes: the short lines and songs above the Instagram inbox ----

// The queries are Instagram's own app's, as the instagrapi project records them; Instagram may change them.
const (
	igTrayDoc     = "26838444193647008103482058049"
	igTrayName    = "InboxTrayRequest"
	igNewNoteDoc  = "3510400299951610199199089856"
	igNewNoteName = "CreateInboxTrayItemRequest"
)

type igNote struct {
	ID     string `json:"id"`
	UserID string `json:"userId"`
	User   string `json:"user"`
	Pic    string `json:"pic"`
	Text   string `json:"text"`
	Song   string `json:"song"`
	Sound  string `json:"sound"`
	Start  int64  `json:"start"`
	Mine   bool   `json:"mine"`
}

func (a *igAccount) graph(doc, name, root string, variables any) (map[string]any, error) {
	if a.s.Auth == "" {
		return nil, fmt.Errorf("instagram: not signed in")
	}
	v, err := json.Marshal(variables)
	if err != nil {
		return nil, err
	}
	res, code, err := a.do("POST", "https://i.instagram.com/graphql/query", url.Values{
		"client_doc_id": {doc}, "method": {"post"}, "pretty": {"false"}, "format": {"json"}, "server_timestamps": {"true"},
		"fb_api_req_friendly_name": {name}, "variables": {string(v)}, "enable_canonical_naming": {"true"},
		"enable_canonical_variable_overrides": {"true"}, "enable_canonical_naming_ambiguous_type_prefixing": {"true"}, "locale": {igLocale},
	}, "X-FB-Friendly-Name", name, "X-Client-Doc-Id", doc, "X-Root-Field-Name", root, "X-GraphQL-Client-Library", "pando")
	if err != nil {
		return nil, err
	}
	data := obj(res["data"])
	if code >= 400 || data == nil {
		return nil, fmt.Errorf("instagram: Notes did not answer (%d)", code)
	}
	return data, nil
}

// deep finds the first text under a key anywhere inside v.
func deep(v any, key string) string {
	switch x := v.(type) {
	case map[string]any:
		if s, ok := x[key].(string); ok && s != "" {
			return s
		}
		for _, y := range x {
			if s := deep(y, key); s != "" {
				return s
			}
		}
	case []any:
		for _, y := range x {
			if s := deep(y, key); s != "" {
				return s
			}
		}
	}
	return ""
}

// deepNum finds the first number above 0 under a key anywhere inside v.
func deepNum(v any, key string) int64 {
	switch x := v.(type) {
	case map[string]any:
		if y, ok := x[key]; ok {
			if n := num(y); n > 0 {
				return n
			}
		}
		for _, y := range x {
			if n := deepNum(y, key); n > 0 {
				return n
			}
		}
	case []any:
		for _, y := range x {
			if n := deepNum(y, key); n > 0 {
				return n
			}
		}
	}
	return 0
}

// IgNotes lists the notes above the inbox, the own one marked.
func IgNotes(acc string) (string, error) {
	a := igEnsure(acc)
	data, err := a.graph(igTrayDoc, igTrayName, "xdt_get_inbox_tray_items", map[string]any{
		"should_fetch_friend_map_user": false, "should_fetch_friend_map_entrypoint": false, "should_fetch_comment_info": false,
		"request":                       map[string]any{"include_quicksnap_pog": false, "include_friend_map_pog": false, "inbox_tray_item_ids_on_client": []string{}},
		"is_saved_media_on_map_enabled": false, "is_location_likes_v2_enabled": true,
	})
	if err != nil {
		return "", err
	}
	var items []any
	found := false
	for _, v := range data {
		if m := obj(v); m != nil {
			if l, ok := m["inbox_tray_items"]; ok {
				items, found = arr(l), true
			}
		}
	}
	if !found {
		return "", fmt.Errorf("instagram: Notes could not be read")
	}
	out := []igNote{}
	for _, x := range items {
		it := obj(x)
		n := obj(it["note_dict"])
		if n == nil {
			continue
		}
		author := obj(n["author"])
		if author == nil {
			author = obj(it["pog_info"])
			if u := obj(author["user"]); u != nil {
				author = u
			}
		}
		note := igNote{ID: str(it["inbox_tray_item_id"]), UserID: str(n["author_id"]), Text: str(n["text"]),
			User: deep(author, "username"), Pic: deep(author, "profile_pic_url")}
		if note.ID == "" {
			note.ID = str(n["note_id"])
		}
		if note.UserID == "" {
			note.UserID = str(author["pk"])
		}
		if note.User == "" {
			note.User = deep(it, "username")
		}
		if note.Pic == "" {
			note.Pic = deep(it, "profile_pic_url")
		}
		if title := deep(n, "title"); title != "" {
			note.Song = strings.Trim(title+" · "+deep(n, "display_artist"), " ·")
			if note.Sound = deep(n, "progressive_download_url"); note.Sound == "" {
				note.Sound = dashSound(deep(n, "dash_manifest"))
			}
			note.Start = deepNum(n, "audio_asset_start_time_in_ms")
		}
		note.Mine = note.UserID == a.s.UserID
		out = append(out, note)
	}
	b, err := json.Marshal(out)
	return string(b), err
}

// IgNote puts up a note: text, with a song when track (one entry of IgMusic as JSON) is given.
func IgNote(acc, text, track string, closeFriends bool) error {
	a := igEnsure(acc)
	audience := 0
	if closeFriends {
		audience = 1
	}
	params := map[string]any{"text": text, "note_style": 0}
	if track != "" {
		var song igTrack
		if err := json.Unmarshal([]byte(track), &song); err != nil {
			return err
		}
		res, err := a.ask("POST", "music/notes_audio_browser/", url.Values{"product": {"music_notes"}, "_uuid": {a.s.UUID}})
		if err != nil {
			return err
		}
		session := str(res["alacorn_session_id"])
		if session == "" {
			return fmt.Errorf("instagram: music cannot be added right now")
		}
		params["note_style"] = 1
		params["note_create_info"] = map[string]any{"music_note_create_info": map[string]any{
			"start_time": song.Start, "is_reshare_eligible": false, "selected_lyrics": nil, "audio_asset_id": song.ID, "duration": 30000,
			"original_note_id": nil, "original_author_id": nil, "audio_cluster_id": song.Cluster, "browse_session_id": uuid4(), "alacorn_session_id": session,
		}}
	}
	data, err := a.graph(igNewNoteDoc, igNewNoteName, "xdt_create_inbox_tray_item", map[string]any{
		"should_fetch_content_note_stack_video_info": false,
		"request": map[string]any{"inbox_tray_item_type": "note", "audience": audience, "additional_params": map[string]any{"note_create_params": params}},
	})
	if err != nil {
		return err
	}
	for _, v := range data {
		if m := obj(v); m != nil && str(m["success"]) == "true" {
			return nil
		}
	}
	return fmt.Errorf("instagram: the note was not accepted")
}

// IgNoteDelete takes the own note down.
func IgNoteDelete(acc, id string) error {
	a := igEnsure(acc)
	_, err := a.ask("POST", "notes/delete_note/", url.Values{"id": {id}, "_uuid": {a.s.UUID}})
	return err
}

// IgSayTo writes a direct message to one account, the way a note is answered.
func IgSayTo(acc, userID, text string) error {
	a := igEnsure(acc)
	ctx := strconv.FormatInt(time.Now().UnixNano()>>1, 10)
	_, err := a.ask("POST", "direct_v2/threads/broadcast/text/", url.Values{
		"action": {"send_item"}, "recipient_users": {"[[" + userID + "]]"}, "text": {text},
		"client_context": {ctx}, "mutation_token": {ctx}, "offline_threading_id": {ctx}, "_uuid": {a.s.UUID}, "device_id": {a.s.AndroidID},
	})
	return err
}
