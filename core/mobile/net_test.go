package mobile

import (
	"context"
	"testing"
	"time"
)

func TestWaitNet(t *testing.T) {
	if waitNet(context.Background()) {
		t.Fatal("waited with a connection")
	}
	SetOnline(false)
	SetOnline(false)
	done := make(chan bool, 1)
	go func() { done <- waitNet(context.Background()) }()
	select {
	case <-done:
		t.Fatal("went on without a connection")
	case <-time.After(50 * time.Millisecond):
	}
	ctx, cancel := context.WithCancel(context.Background())
	cancel()
	waitNet(ctx) // ends though there is none
	SetOnline(true)
	SetOnline(true)
	select {
	case <-done:
	case <-time.After(time.Second):
		t.Fatal("still waiting")
	}
}
