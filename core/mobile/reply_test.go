package mobile

import (
	"testing"
	"time"

	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"
)

func TestReplyCarriesQuote(t *testing.T) {
	old := dataDir
	dataDir = t.TempDir()
	defer func() { dataDir = old }()
	a := waEnsure("wa_reply_test")
	if err := a.init(); err != nil {
		t.Fatal(err)
	}
	me := types.NewJID("100", types.DefaultUserServer)
	me.Device = 7
	a.client.Store.ID = &me
	a.client.Store.LID = types.NewJID("900", types.HiddenUserServer)
	g := types.NewJID("555", types.GroupServer)
	bob := types.NewJID("901", types.HiddenUserServer)
	bob.Device = 12
	eve := types.NewJID("902", types.HiddenUserServer)
	a.crowds = map[string]waCrowd{"555": {&types.GroupInfo{AddressingMode: types.AddressingModeLID}, time.Now()}}
	a.keep("M1", bob, &waE2E.Message{ExtendedTextMessage: &waE2E.ExtendedTextMessage{Text: proto.String("hi"),
		ContextInfo: &waE2E.ContextInfo{StanzaID: proto.String("M0")}}}, false)
	c, _ := a.quoteFor(g, jReply{ID: "M1", Text: "hi"})
	if c.GetParticipant() != "901@lid" || c.GetStanzaID() != "M1" || c.GetQuotedMessage().GetExtendedTextMessage().GetText() != "hi" || c.GetQuotedMessage().GetExtendedTextMessage().ContextInfo != nil {
		t.Fatal(c)
	}
	// one's own, and one the core has not kept
	if c, _ = a.quoteFor(g, jReply{ID: "M2", Text: "mine", Out: true}); c.GetParticipant() != "900@lid" || c.GetQuotedMessage().GetConversation() != "mine" {
		t.Fatal(c)
	}
	if c, _ = a.quoteFor(g, jReply{ID: "M3", Text: "?", Name: "nobody"}); c != nil {
		t.Fatal(c)
	}
	// kept without content when it opens once
	a.keep("M4", bob, &waE2E.Message{Conversation: proto.String("secret")}, true)
	if c, _ = a.quoteFor(g, jReply{ID: "M4", Text: "View once"}); c.GetQuotedMessage().GetConversation() != "View once" {
		t.Fatal(c)
	}
	a.received([]string{"X"}, bob, types.EmptyJID, 5, 0)
	a.received([]string{"X"}, bob, types.EmptyJID, 9, 0)
	a.received([]string{"X"}, bob, types.EmptyJID, 0, 7)
	a.received([]string{"X"}, eve, types.EmptyJID, 6, 0)
	a.flush()
	r := readReceipts(a.db, "X")
	if len(r) != 2 || r["901@lid"] != (times{5, 7}) || r["902@lid"] != (times{6, 0}) {
		t.Fatal(r)
	}
}
