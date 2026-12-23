package mobile

import (
	"testing"

	"github.com/google/uuid"
	"go.mau.fi/mautrix-signal/pkg/signalmeow/protobuf/signalpb"
	"go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"
)

func TestNamesOut(t *testing.T) {
	TagPerson("a", "g", "Ann", "111111@lid")
	TagPerson("a", "g", "Ann Lee", "222222@s.whatsapp.net")
	s, c := waTagged("a", "g", "hi @Ann Lee and @Ann, not @Anna")
	if s != "hi @222222 and @111111, not @Anna" || len(c.GetMentionedJID()) != 2 || c.MentionedJID[0] != "222222@s.whatsapp.net" {
		t.Fatal(s, c)
	}
	if s, c := waTagged("a", "other", "hi @Ann"); s != "hi @Ann" || c != nil {
		t.Fatal("tags belong to one chat")
	}
	id := uuid.New()
	TagPerson("s", "g", "Çağ", id.String())
	m := &signalpb.DataMessage{Body: proto.String("😀 @Çağ gel")}
	sgTag("s", "g", m)
	if m.GetBody() != "😀 \uFFFC gel" || m.BodyRanges[0].GetStart() != 3 {
		t.Fatal(m)
	}
}

func TestNamesIn(t *testing.T) {
	name := func(j types.JID, sure bool) string {
		switch {
		case j.User == "137112972214290" && j.Server == types.HiddenUserServer:
			return "~Umut"
		case sure && j.User == "905551112233":
			return "+905551112233"
		}
		return ""
	}
	got := nameTags("@137112972214290  bana @905551112233 @905550000000 a@b", []string{"905551112233@s.whatsapp.net"}, name)
	if got != "@Umut  bana @+905551112233 @905550000000 a@b" {
		t.Fatal(got)
	}
}
