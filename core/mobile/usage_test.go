package mobile

import (
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

func TestOwnerOf(t *testing.T) {
	for addr, want := range map[string]string{
		"mmg.whatsapp.net:443": "whatsapp", "i.instagram.com:443": "instagram", "scontent.cdninstagram.com:443": "instagram",
		"chat.signal.org:443": "signal", "cdn.discordapp.com:443": "discord", "notdiscord.com:443": "other", "127.0.0.1:80": "other",
	} {
		if got := ownerOf(addr); got != want {
			t.Errorf("%s: %s, not %s", addr, got, want)
		}
	}
}

func TestDefaultClientIsCounted(t *testing.T) {
	s := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		_, _ = io.WriteString(w, strings.Repeat("x", 100_000))
	}))
	defer s.Close()
	before := usedBy("other").Load()
	c := &http.Client{Transport: http.DefaultTransport.(*http.Transport).Clone()}
	res, err := c.Get(s.URL)
	if err != nil {
		t.Fatal(err)
	}
	_, _ = io.Copy(io.Discard, res.Body)
	_ = res.Body.Close()
	if n := usedBy("other").Load() - before; n < 100_000 || n > 110_000 {
		t.Fatalf("counted %d", n)
	}
	m := map[string]int64{}
	if json.Unmarshal([]byte(DataUsed()), &m) != nil || m["other"] < 100_000 {
		t.Fatalf("told %s", DataUsed())
	}
}
