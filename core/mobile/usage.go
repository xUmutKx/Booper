package mobile

import (
	"context"
	"encoding/json"
	"net"
	"net/http"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	tgdcs "github.com/gotd/td/telegram/dcs"
	"go.mau.fi/mautrix-signal/pkg/signalmeow/web"
)

// What each network sent and received since the app was started, counted where its connections are made.
var used sync.Map // name -> *atomic.Int64

func usedBy(who string) *atomic.Int64 {
	if v, ok := used.Load(who); ok {
		return v.(*atomic.Int64)
	}
	v, _ := used.LoadOrStore(who, new(atomic.Int64))
	return v.(*atomic.Int64)
}

type countedConn struct {
	net.Conn
	n *atomic.Int64
}

func (c countedConn) Read(b []byte) (int, error) {
	n, err := c.Conn.Read(b)
	c.n.Add(int64(n))
	return n, err
}

func (c countedConn) Write(b []byte) (int, error) {
	n, err := c.Conn.Write(b)
	c.n.Add(int64(n))
	return n, err
}

func counted(c net.Conn, who string) net.Conn { return countedConn{c, usedBy(who)} }

// ownerOf names the network that a host belongs to.
func ownerOf(addr string) string {
	h := addr
	if host, _, err := net.SplitHostPort(addr); err == nil {
		h = host
	}
	h = strings.ToLower(h)
	for _, x := range []struct{ end, who string }{
		{"whatsapp.net", "whatsapp"}, {"whatsapp.com", "whatsapp"},
		{"instagram.com", "instagram"}, {"cdninstagram.com", "instagram"}, {"fbcdn.net", "instagram"}, {"facebook.com", "instagram"},
		{"signal.org", "signal"}, {"telegram.org", "telegram"}, {"t.me", "telegram"},
		{"discord.com", "discord"}, {"discordapp.com", "discord"}, {"discordapp.net", "discord"}, {"discord.gg", "discord"}, {"discord.media", "discord"},
	} {
		if h == x.end || strings.HasSuffix(h, "."+x.end) {
			return x.who
		}
	}
	return "other"
}

type dialFunc = func(ctx context.Context, network, addr string) (net.Conn, error)

// countingDial dials the usual way; who is empty where the host tells it.
func countingDial(who string) dialFunc {
	d := &net.Dialer{Timeout: 30 * time.Second, KeepAlive: 30 * time.Second}
	return func(ctx context.Context, network, addr string) (net.Conn, error) {
		c, err := d.DialContext(ctx, network, addr)
		if err != nil {
			return nil, err
		}
		name := who
		if name == "" {
			name = ownerOf(addr)
		}
		return counted(c, name), nil
	}
}

func init() {
	// WhatsApp's library copies this one, Instagram uses it as it is
	if t, ok := http.DefaultTransport.(*http.Transport); ok {
		t.DialContext = countingDial("")
	}
	if t, ok := web.SignalHTTPClient.Transport.(*http.Transport); ok {
		t.DialContext = countingDial("signal")
	}
}

func countedTelegram() tgdcs.Resolver {
	return tgdcs.Plain(tgdcs.PlainOptions{Dial: countingDial("telegram")})
}

// DataUsed returns {"network": bytes} since the start of the app.
func DataUsed() string {
	m := map[string]int64{}
	used.Range(func(k, v any) bool {
		m[k.(string)] = v.(*atomic.Int64).Load()
		return true
	})
	b, _ := json.Marshal(m)
	return string(b)
}
