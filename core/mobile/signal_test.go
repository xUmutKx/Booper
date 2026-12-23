package mobile

import (
	"bytes"
	"context"
	"encoding/json"
	"os"
	"strings"
	"testing"
	"time"

	"github.com/google/uuid"
	"go.mau.fi/mautrix-signal/pkg/libsignalgo"
	"go.mau.fi/mautrix-signal/pkg/signalmeow/events"
	"go.mau.fi/mautrix-signal/pkg/signalmeow/protobuf/backuppb"
	"go.mau.fi/mautrix-signal/pkg/signalmeow/protobuf/signalpb"
	"go.mau.fi/mautrix-signal/pkg/signalmeow/store"
	"google.golang.org/protobuf/proto"
)

type sgLog struct{ ch chan map[string]any }

func (l sgLog) OnEvent(s string) {
	m := map[string]any{}
	_ = json.Unmarshal([]byte(s), &m)
	l.ch <- m
}

// sgTest is an account with a linked device that never connects.
func sgTest(t *testing.T) (*sgAccount, chan map[string]any, uuid.UUID) {
	t.Helper()
	l := sgLog{make(chan map[string]any, 500)}
	Init(t.TempDir(), t.TempDir(), l)
	acc := t.Name()
	a := sgEnsure(acc)
	if err := a.open(); err != nil {
		t.Fatal(err)
	}
	me := uuid.New()
	k1, _ := libsignalgo.GenerateIdentityKeyPair()
	k2, _ := libsignalgo.GenerateIdentityKeyPair()
	if err := a.box.PutDevice(context.Background(), &store.DeviceData{ACIIdentityKeyPair: k1, PNIIdentityKeyPair: k2, ACI: me, PNI: uuid.New(), DeviceID: 2, Password: "x", Number: "+10000000000", AuthCredentialSalt: []byte{1}}); err != nil {
		t.Fatal(err)
	}
	if err := a.open(); err != nil || a.cli == nil {
		t.Fatal("device not found again", err)
	}
	return a, l.ch, me
}

func sgNext(t *testing.T, ch chan map[string]any, typ string) map[string]any {
	t.Helper()
	for {
		select {
		case m := <-ch:
			if m["type"] == typ {
				return m
			}
		case <-time.After(5 * time.Second):
			t.Fatal("no event ", typ)
		}
	}
}

func TestSignalMessages(t *testing.T) {
	a, ch, me := sgTest(t)
	bob := uuid.New()
	a.names[bob.String()] = "Bob"
	say := func(who uuid.UUID, m *signalpb.DataMessage) {
		a.handle(&events.ChatEvent{Info: events.MessageInfo{Sender: who, ChatID: bob.String()}, Event: m})
	}
	at := uint64(time.Now().UnixMilli())
	say(bob, &signalpb.DataMessage{Timestamp: proto.Uint64(at), Body: proto.String("😀 hi \uFFFC!"), ExpireTimer: proto.Uint32(3600), ExpireTimerVersion: proto.Uint32(2),
		BodyRanges: []*signalpb.BodyRange{{Start: proto.Uint32(6), Length: proto.Uint32(1), AssociatedValue: &signalpb.BodyRange_MentionAciBinary{MentionAciBinary: bob[:]}}}})
	msg := sgNext(t, ch, "message")["msg"].(map[string]any)
	if msg["text"] != "😀 hi @Bob!" || msg["out"] != false {
		t.Fatal(msg)
	}
	id := msg["id"].(string)
	m := &signalpb.DataMessage{}
	a.stamp(a.cli, bob.String(), m)
	if m.GetExpireTimer() != 3600 || m.GetExpireTimerVersion() != 2 {
		t.Fatal("timer lost", m)
	}
	// edited twice; a reaction names it by its last edit
	for i := uint64(1); i <= 2; i++ {
		a.handle(&events.ChatEvent{Info: events.MessageInfo{Sender: bob, ChatID: bob.String()}, Event: &signalpb.EditMessage{TargetSentTimestamp: proto.Uint64(at + i - 1), DataMessage: &signalpb.DataMessage{Timestamp: proto.Uint64(at + i), Body: proto.String("new")}}})
		if e := sgNext(t, ch, "edited"); e["id"] != id || e["text"] != "new" {
			t.Fatal(e)
		}
	}
	say(me, &signalpb.DataMessage{Timestamp: proto.Uint64(at + 5), Reaction: &signalpb.DataMessage_Reaction{Emoji: proto.String("👍"), TargetAuthorAciBinary: bob[:], TargetSentTimestamp: proto.Uint64(at + 2)}})
	if e := sgNext(t, ch, "reaction"); e["id"] != id || e["mine"] != true {
		t.Fatal(e)
	}
	// my own message from the phone, answered to it; then read by Bob
	say(me, &signalpb.DataMessage{Timestamp: proto.Uint64(at + 10), Body: proto.String("yo"), Quote: &signalpb.DataMessage_Quote{Id: proto.Uint64(at), AuthorAci: proto.String(bob.String()), Text: proto.String("hi")}})
	own := sgNext(t, ch, "message")["msg"].(map[string]any)
	if own["out"] != true || own["qid"] != id || own["quote"] != "hi" {
		t.Fatal(own)
	}
	a.handle(&events.Receipt{Sender: bob, Content: &signalpb.ReceiptMessage{Type: signalpb.ReceiptMessage_READ.Enum(), Timestamp: []uint64{at + 10}}})
	if e := sgNext(t, ch, "receipt"); e["chat"] != bob.String() || e["ids"].([]any)[0] != own["id"] {
		t.Fatal(e)
	}
	a.history(bob.String(), 50)
	l := sgNext(t, ch, "messages")["msgs"].([]any)
	if len(l) != 2 || l[0].(map[string]any)["react"] != "👍" || l[0].(map[string]any)["text"] != "new" || l[1].(map[string]any)["seen"] != true {
		t.Fatal(l)
	}
	say(bob, &signalpb.DataMessage{Timestamp: proto.Uint64(at + 20), Delete: &signalpb.DataMessage_Delete{TargetSentTimestamp: proto.Uint64(at)}})
	if e := sgNext(t, ch, "revoked"); e["ids"].([]any)[0] != id {
		t.Fatal(e)
	}
	if n := len(a.page(bob.String(), 1<<62, 50)); n != 1 {
		t.Fatal(n)
	}
	if _, err := a.sendText(bob.String(), "x", ""); err == nil {
		t.Fatal("sent without a connection")
	}
}

func TestSignalHistory(t *testing.T) {
	a, ch, _ := sgTest(t)
	ctx := context.Background()
	box := a.cli.Store.BackupStore
	bob := uuid.New()
	must := func(err error) {
		t.Helper()
		if err != nil {
			t.Fatal(err)
		}
	}
	must(box.AddBackupRecipient(ctx, &backuppb.Recipient{Id: 1, Destination: &backuppb.Recipient_Self{Self: &backuppb.Self{}}}))
	must(box.AddBackupRecipient(ctx, &backuppb.Recipient{Id: 2, Destination: &backuppb.Recipient_Contact{Contact: &backuppb.Contact{Aci: bob[:], SystemGivenName: "Bob"}}}))
	must(box.AddBackupRecipient(ctx, &backuppb.Recipient{Id: 3, Destination: &backuppb.Recipient_Group{Group: &backuppb.Group{MasterKey: bytes.Repeat([]byte{7}, 32),
		Snapshot: &backuppb.Group_GroupSnapshot{Title: &backuppb.Group_GroupAttributeBlob{Content: &backuppb.Group_GroupAttributeBlob_Title{Title: "Club"}}}}}}))
	must(box.AddBackupChat(ctx, &backuppb.Chat{Id: 1, RecipientId: 2, ExpirationTimerMs: proto.Uint64(60000), ExpireTimerVersion: 3}))
	must(box.AddBackupChat(ctx, &backuppb.Chat{Id: 2, RecipientId: 3}))
	t0 := uint64(1700000000000)
	for i := uint64(0); i < 1200; i++ {
		it := &backuppb.ChatItem{ChatId: 1, AuthorId: 1 + i%2, DateSent: t0 + i, Item: &backuppb.ChatItem_StandardMessage{StandardMessage: &backuppb.StandardMessage{Text: &backuppb.Text{Body: "m"}}}}
		if i%2 == 1 {
			it.DirectionalDetails = &backuppb.ChatItem_Incoming{Incoming: &backuppb.ChatItem_IncomingMessageDetails{Read: i < 1197}}
		}
		must(box.AddBackupChatItem(ctx, it))
	}
	must(box.AddBackupChatItem(ctx, &backuppb.ChatItem{ChatId: 2, AuthorId: 2, DateSent: t0, DirectionalDetails: &backuppb.ChatItem_Incoming{Incoming: &backuppb.ChatItem_IncomingMessageDetails{Read: true}},
		Item: &backuppb.ChatItem_StandardMessage{StandardMessage: &backuppb.StandardMessage{Quote: &backuppb.Quote{TargetSentTimestamp: proto.Uint64(5), AuthorId: 1},
			Attachments: []*backuppb.MessageAttachment{{Pointer: &backuppb.FilePointer{ContentType: proto.String("image/jpeg"), LocatorInfo: &backuppb.FilePointer_LocatorInfo{Key: []byte{1}, TransitCdnKey: proto.String("k"), IntegrityCheck: &backuppb.FilePointer_LocatorInfo_PlaintextHash{PlaintextHash: []byte("hash")}}}}}}}}))
	must(a.importBackup(ctx, a.cli))
	c := sgNext(t, ch, "chat")["chat"].(map[string]any)
	if c["title"] != "Bob" || c["unread"] != 2.0 || c["id"] != bob.String() {
		t.Fatal(c)
	}
	g := sgNext(t, ch, "chat")["chat"].(map[string]any)
	if g["title"] != "Club" || g["group"] != true || g["preview"] != "Bob: Photo" || !sgGroup(g["id"].(string)) {
		t.Fatal(g)
	}
	p := a.page(g["id"].(string), 1<<62, 5)[0]
	if h, _ := os.ReadFile(mediaPath(strings.TrimPrefix(p.Media[0].Src, "bm:")) + ".hash"); string(h) != "hash" || !strings.HasPrefix(p.QID, "5.") || len(p.QID) < 30 || !p.Me {
		t.Fatal(string(h), p)
	}
	a.history(bob.String(), 50)
	a.history(bob.String(), 100)
	n := map[string]bool{}
	for i := 0; i < 2; i++ {
		for _, m := range sgNext(t, ch, "messages")["msgs"].([]any) {
			n[m.(map[string]any)["id"].(string)] = true
		}
	}
	if len(n) != 150 {
		t.Fatal(len(n))
	}
	if l, _ := box.GetBackupChats(ctx); len(l) != 0 {
		t.Fatal("not cleared")
	}
}

func TestQrPicture(t *testing.T) {
	b, err := QrPicture("sgnl://linkdevice?uuid=x&pub_key=y")
	if err != nil || !bytes.HasPrefix(b, []byte("\x89PNG")) {
		t.Fatal(err)
	}
}

// TestSignalCode asks Signal for a linking code; only with BOOPER_NET=1.
func TestSignalCode(t *testing.T) {
	if os.Getenv("BOOPER_NET") == "" {
		t.Skip()
	}
	l := sgLog{make(chan map[string]any, 100)}
	Init(t.TempDir(), t.TempDir(), l)
	if err := LoginSignalQR("net"); err != nil {
		t.Fatal(err)
	}
	defer CancelSignalLogin("net")
	select {
	case m := <-l.ch:
		if c, _ := m["code"].(string); !strings.HasPrefix(c, "sgnl://linkdevice") {
			t.Fatal(m)
		}
	case <-time.After(30 * time.Second):
		t.Fatal("no code")
	}
}
