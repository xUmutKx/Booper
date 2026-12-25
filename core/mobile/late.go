package mobile

import (
	"database/sql"
	"time"
)

// A message that can not be decrypted is sent once more, and that copy carries the time of the second sending. When it
// came first is written down, so that it stands in the chat at the time it was really sent.

func keepTime(db *sql.DB, id string, at time.Time) time.Time {
	if db == nil || id == "" || at.UnixMilli() <= 0 {
		return at
	}
	_, _ = db.Exec(`INSERT OR IGNORE INTO booper_first(id, ts) VALUES(?,?)`, id, at.UnixMilli())
	return firstTime(db, id, at)
}

func firstTime(db *sql.DB, id string, at time.Time) time.Time {
	var ts int64
	if db == nil || db.QueryRow(`SELECT ts FROM booper_first WHERE id=?`, id).Scan(&ts) != nil || ts <= 0 || ts >= at.UnixMilli() {
		return at
	}
	return time.UnixMilli(ts)
}
