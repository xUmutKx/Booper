package mobile

import "testing"

func TestNoteSound(t *testing.T) {
	n := map[string]any{"a": []any{map[string]any{"audio_asset_start_time_in_ms": float64(0)}, map[string]any{"audio_asset_start_time_in_ms": float64(1500)}}}
	if got := deepNum(n, "audio_asset_start_time_in_ms"); got != 1500 {
		t.Fatal(got)
	}
	if got := dashSound(`<MPD><BaseURL>https://x/a?b=1&amp;c=2</BaseURL></MPD>`); got != "https://x/a?b=1&c=2" {
		t.Fatal(got)
	}
	if dashSound("<BaseURL>cut") != "" {
		t.Fatal("cut list")
	}
}

func TestStoryFor(t *testing.T) {
	m := map[string]any{"id": "1_2", "audience": "besties"}
	for _, res := range []map[string]any{{"media": m}, {"items": []any{m}}} {
		if id, who := storyFor(res); id != "1_2" || who != igClose {
			t.Fatal(id, who)
		}
	}
	if id, who := storyFor(map[string]any{"status": "ok"}); id != "" || who != "" {
		t.Fatal(id, who)
	}
}
