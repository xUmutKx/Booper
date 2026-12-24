package mobile

import (
	"context"
	"sync"
)

// Downloads that were asked for by hand and can still be stopped, by file name.
var (
	stopMu sync.Mutex
	stops  = map[string]*context.CancelFunc{}
)

// stoppable gives a download its own context; done is called when it has ended.
func stoppable(parent context.Context, name string) (ctx context.Context, done func()) {
	ctx, cancel := context.WithCancel(parent)
	mine := &cancel
	stopMu.Lock()
	stops[name] = mine
	stopMu.Unlock()
	return ctx, func() {
		cancel()
		stopMu.Lock()
		if stops[name] == mine {
			delete(stops, name)
		}
		stopMu.Unlock()
	}
}

// CancelDownload stops the download of a file that is on its way (WhatsApp and Telegram).
func CancelDownload(name string) {
	stopMu.Lock()
	defer stopMu.Unlock()
	if c := stops[name]; c != nil {
		(*c)()
	}
}
