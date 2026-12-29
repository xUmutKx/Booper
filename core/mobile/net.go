package mobile

import (
	"context"
	"sync"
)

// The phone tells whether it has a connection. Without one nothing here tries to reach anybody: it waits until it is back.
var (
	netMu   sync.Mutex
	netBack chan struct{} // nil while there is a connection, closed when it comes back
)

// SetOnline is called whenever the phone's connection goes or comes.
func SetOnline(on bool) {
	netMu.Lock()
	defer netMu.Unlock()
	if on && netBack != nil {
		close(netBack)
		netBack = nil
	} else if !on && netBack == nil {
		netBack = make(chan struct{})
	}
}

func netGate() <-chan struct{} {
	netMu.Lock()
	defer netMu.Unlock()
	return netBack
}

// waitNet returns at once with a connection, else when it is back or ctx has ended. True when it had to wait.
func waitNet(ctx context.Context) bool {
	waited := false
	for {
		g := netGate()
		if g == nil {
			return waited
		}
		waited = true
		select {
		case <-g:
		case <-ctx.Done():
			return true
		}
	}
}
