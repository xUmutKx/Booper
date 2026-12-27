package mobile

import (
	"testing"

	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"
)

func TestGroupKinds(t *testing.T) {
	x, y := types.NewJID("1", types.DefaultUserServer), types.NewJID("2", types.DefaultUserServer)
	if k := leaveKind(&x, []types.JID{x}); k != "left" {
		t.Fatal(k)
	}
	if k := leaveKind(&x, []types.JID{y}); k != "removed" {
		t.Fatal(k)
	}
	if k := joinKind(&x, []types.JID{y}, ""); k != "added" {
		t.Fatal(k)
	}
	if k := joinKind(nil, []types.JID{y}, ""); k != "joined" {
		t.Fatal(k)
	}
	if k := joinKind(&x, []types.JID{x}, "invite"); k != "link" {
		t.Fatal(k)
	}
}

func TestForwarded(t *testing.T) {
	var m jMsg
	forwarded(&m, &waE2E.ContextInfo{IsForwarded: proto.Bool(true), ForwardingScore: proto.Uint32(7)})
	if m.Fwd != 7 {
		t.Fatal(m.Fwd)
	}
	m = jMsg{}
	forwarded(&m, &waE2E.ContextInfo{IsForwarded: proto.Bool(true)})
	if m.Fwd != 1 {
		t.Fatal(m.Fwd)
	}
	m = jMsg{}
	forwarded(&m, nil)
	if m.Fwd != 0 {
		t.Fatal(m.Fwd)
	}
}
