package mobile

import (
	"encoding/json"
	"strings"
	"testing"
)

func TestIgNews(t *testing.T) {
	d := json.NewDecoder(strings.NewReader(`{"new_stories":[{"pk":"1","args":{"rich_text":"{ann|000000|1|user?id=5} liked your photo.","timestamp":1700000000.25,"media":[{"id":"7_8","image":"c"}]}}],
"old_stories":[{"pk":"1","args":{"text":"twice"}},{"pk":"2","args":{"text":"bob started following you.","profile_name":"bob","profile_image":"p","timestamp":1600000000}},{"pk":"3"}]}`))
	d.UseNumber()
	m := map[string]any{}
	if err := d.Decode(&m); err != nil {
		t.Fatal(err)
	}
	l := igNewsOf(m)
	if len(l) != 2 || l[0] != (igNewsItem{"1", "ann liked your photo.", "ann", "", "7_8", "c", 1700000000250}) || l[1].User != "bob" || l[1].TS != 1600000000000 {
		t.Fatalf("%+v", l)
	}
}
