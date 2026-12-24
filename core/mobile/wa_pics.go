package mobile

import (
	"context"
	"encoding/json"
	"errors"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
)

// Which picture of a chat was seen last, so that an unchanged one is not loaded again.
var picMu sync.Mutex

func (a *waAccount) picFile() string { return filepath.Join(dataDir, "wa_pics_"+safe(a.id)+".json") }

func (a *waAccount) picIDs() map[string]string {
	m := map[string]string{}
	if b, err := os.ReadFile(a.picFile()); err == nil {
		_ = json.Unmarshal(b, &m)
	}
	return m
}

// LostPictures asks again for pictures whose address no longer works, the given order first.
func LostPictures(acc, network, ids string) {
	if network != "whatsapp" {
		return
	}
	a := waEnsure(acc)
	list := strings.Split(ids, ",")
	picMu.Lock()
	m := a.picIDs()
	for _, id := range list {
		delete(m, id)
	}
	if b, err := json.Marshal(m); err == nil {
		_ = os.WriteFile(a.picFile(), b, 0o600)
	}
	picMu.Unlock()
	go a.refreshPics(list)
}

// freshPic asks for the picture of one chat and tells the app when it is another one than before.
// It returns false when WhatsApp did not answer properly.
func (a *waAccount) freshPic(jid types.JID) bool {
	id := jid.String()
	picMu.Lock()
	known := a.picIDs()[id]
	picMu.Unlock()
	info, err := a.client.GetProfilePictureInfo(context.Background(), jid, &whatsmeow.GetProfilePictureParams{Preview: true, ExistingID: known})
	set := ""
	switch {
	case errors.Is(err, whatsmeow.ErrProfilePictureNotSet):
		if known == "" {
			return true
		}
		emit("avatar", a.id, map[string]any{"chat": id, "url": ""})
	case errors.Is(err, whatsmeow.ErrProfilePictureUnauthorized):
		return true // hidden from me: what is known stays
	case err != nil:
		return false
	case info == nil || info.URL == "":
		return true // unchanged
	default:
		set = info.ID
		emit("avatar", a.id, map[string]any{"chat": id, "url": info.URL})
	}
	picMu.Lock()
	defer picMu.Unlock()
	m := a.picIDs()
	if set == "" {
		delete(m, id)
	} else {
		m[id] = set
	}
	if b, err := json.Marshal(m); err == nil {
		_ = os.WriteFile(a.picFile(), b, 0o600)
	}
	return true
}

// refreshPics goes through the chats slowly; it stops when WhatsApp does not want more questions.
func (a *waAccount) refreshPics(ids []string) {
	bad := 0
	for _, id := range ids {
		if a.client == nil || !a.client.IsConnected() || bad > 2 {
			return
		}
		jid, err := types.ParseJID(id)
		if err != nil || jid.User == "" || jid.Server == types.BroadcastServer {
			continue
		}
		if !a.freshPic(jid) {
			bad++
		}
		time.Sleep(700 * time.Millisecond)
	}
}

func (a *waAccount) pictureChanged(e *events.Picture) {
	jid := a.canon(e.JID, types.EmptyJID)
	a.mu.Lock()
	// in groups the small face beside a message is asked for again with the next message
	delete(a.avatars, "s:"+e.JID.String())
	delete(a.avatars, "s:"+jid.String())
	a.mu.Unlock()
	if e.Remove {
		picMu.Lock()
		m := a.picIDs()
		delete(m, jid.String())
		if b, err := json.Marshal(m); err == nil {
			_ = os.WriteFile(a.picFile(), b, 0o600)
		}
		picMu.Unlock()
		emit("avatar", a.id, map[string]any{"chat": jid.String(), "url": ""})
		return
	}
	go func() {
		// the servers need a moment until they hand out the new one
		time.Sleep(2 * time.Second)
		a.freshPic(jid)
	}()
}
