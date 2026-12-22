package mobile

import (
	"os"
	"path/filepath"

	"go.mau.fi/whatsmeow/proto/waCompanionReg"
	"go.mau.fi/whatsmeow/proto/waWa6"
	"go.mau.fi/whatsmeow/store"
	"google.golang.org/protobuf/proto"
)

// WhatsApp decides by the kind of a linked device whether view-once messages are handed to it: browsers and
// desktops only get a "open it on your phone" notice. An account can be linked as an Android phone instead.
// The choice is kept per account, because registration and every later login must tell the same.

func (a *waAccount) phoneFlag() string {
	return filepath.Join(dataDir, "wa_"+safe(a.id)+".phone")
}

func (a *waAccount) asPhone() bool {
	_, err := os.Stat(a.phoneFlag())
	return err == nil
}

// WhatsAppAsPhone chooses how this account is linked the next time; it does nothing to an account already linked.
func WhatsAppAsPhone(acc string, on bool) error {
	a := waEnsure(acc)
	if err := a.init(); err != nil {
		return err
	}
	if a.client.Store.ID != nil {
		return nil
	}
	if !on {
		_ = os.Remove(a.phoneFlag())
		return nil
	}
	return os.WriteFile(a.phoneFlag(), []byte("1"), 0o600)
}

// WhatsAppIsPhone tells whether this account is linked as a phone.
func WhatsAppIsPhone(acc string) bool { return waEnsure(acc).asPhone() }

func (a *waAccount) payload() *waWa6.ClientPayload {
	p := a.client.Store.GetClientPayload()
	if a.asPhone() {
		phonePayload(p)
	}
	return p
}

func phonePayload(p *waWa6.ClientPayload) {
	p.WebInfo = nil
	p.UserAgent.Platform = waWa6.ClientPayload_UserAgent_ANDROID.Enum()
	p.UserAgent.OsVersion = proto.String("14")
	p.UserAgent.OsBuildNumber = proto.String("14")
	p.UserAgent.Manufacturer = proto.String("Google")
	p.UserAgent.Device = proto.String("Pixel 8")
	if d := p.DevicePairingData; d != nil {
		props := proto.Clone(store.DeviceProps).(*waCompanionReg.DeviceProps)
		props.Os = proto.String("Android")
		props.PlatformType = waCompanionReg.DeviceProps_ANDROID_PHONE.Enum()
		d.DeviceProps, _ = proto.Marshal(props)
	}
}
