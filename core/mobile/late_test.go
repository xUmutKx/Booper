package mobile

import (
	"database/sql"
	"path/filepath"
	"testing"
	"time"
)

func TestResentKeepsFirstTime(t *testing.T) {
	db, err := sql.Open("sqlite", "file:"+filepath.Join(t.TempDir(), "x.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer db.Close()
	if _, err = db.Exec(waTables); err != nil {
		t.Fatal(err)
	}
	sent := time.UnixMilli(1_700_000_000_000)
	late := sent.Add(3 * time.Hour)
	keepTime(db, "A", sent)
	if got := keepTime(db, "A", late); !got.Equal(sent) { // failed a second time
		t.Fatal(got)
	}
	if got := firstTime(db, "A", late); !got.Equal(sent) {
		t.Fatal(got)
	}
	if got := firstTime(db, "A", sent.Add(-time.Hour)); !got.Equal(sent.Add(-time.Hour)) { // the phone knows an earlier one
		t.Fatal(got)
	}
	if got := firstTime(db, "B", late); !got.Equal(late) {
		t.Fatal(got)
	}
}
