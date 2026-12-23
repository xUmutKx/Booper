package mobile

import (
	"testing"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/types"
)

func TestOlderRequest(t *testing.T) {
	jid := types.NewJID("905551234567", types.DefaultUserServer)
	r := (*whatsmeow.Client)(nil).BuildHistorySyncRequest(anchor(jid, "ABC", 1_700_000_000_123, true), 50).
		GetProtocolMessage().GetPeerDataOperationRequestMessage().GetHistorySyncOnDemandRequest()
	if r.GetChatJID() != "905551234567@s.whatsapp.net" || r.GetOldestMsgID() != "ABC" || !r.GetOldestMsgFromMe() || r.GetOldestMsgTimestampMS() != 1_700_000_000 || r.GetOnDemandMsgCount() != 50 {
		t.Fatalf("wrong request: %v", r)
	}
}
