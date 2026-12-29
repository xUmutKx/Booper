package mobile

// Direct access to Discord where providers block it by name: addresses are looked up over HTTPS instead of the
// provider's DNS, and the first packet of a connection (which carries the site's name in the clear) is sent in
// pieces. No VPN and no server in between: the connection goes straight from the phone to Discord.

import (
	"bufio"
	"bytes"
	"context"
	"crypto/tls"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"strings"
	"sync"
	"sync/atomic"
	"syscall"
	"time"

	"golang.org/x/net/dns/dnsmessage"
)

// directHosts are the only names the local proxy connects to.
var directHosts = []string{"discord.com", "discord.gg", "discordapp.com", "discordapp.net", "discord.media", "discordcdn.com", "discord.dev", "discord.new", "discordstatus.com", "dis.gd"}

func directHost(host string) bool {
	host = strings.ToLower(strings.TrimSuffix(host, "."))
	for _, h := range directHosts {
		if host == h || strings.HasSuffix(host, "."+h) {
			return true
		}
	}
	return false
}

// ---- names over HTTPS ----

// Asked at the same time, the first good answer counts. All of them have their address in the certificate.
var resolvers = []string{"https://1.1.1.1/dns-query", "https://8.8.8.8/dns-query", "https://9.9.9.9/dns-query", "https://94.140.14.14/dns-query"}

// Discord's front (Cloudflare) answers for its names on these when no resolver can be reached.
var lastResort = []string{"162.159.128.233", "162.159.135.232", "162.159.137.232"}

type dnsEntry struct {
	ips   []string
	until time.Time
}

var (
	dnsMu    sync.Mutex
	dnsCache = map[string]dnsEntry{}
	dohHTTP  = &http.Client{Timeout: 6 * time.Second, Transport: &http.Transport{
		DialContext: (&net.Dialer{Timeout: 4 * time.Second}).DialContext, ForceAttemptHTTP2: true, IdleConnTimeout: 60 * time.Second}}
)

func dohAsk(ctx context.Context, server, host string) ([]string, time.Duration, error) {
	name, err := dnsmessage.NewName(host + ".")
	if err != nil {
		return nil, 0, err
	}
	q := dnsmessage.Message{Header: dnsmessage.Header{RecursionDesired: true},
		Questions: []dnsmessage.Question{{Name: name, Type: dnsmessage.TypeA, Class: dnsmessage.ClassINET}}}
	raw, err := q.Pack()
	if err != nil {
		return nil, 0, err
	}
	req, err := http.NewRequestWithContext(ctx, "POST", server, bytes.NewReader(raw))
	if err != nil {
		return nil, 0, err
	}
	req.Header.Set("Content-Type", "application/dns-message")
	req.Header.Set("Accept", "application/dns-message")
	res, err := dohHTTP.Do(req)
	if err != nil {
		return nil, 0, err
	}
	defer res.Body.Close()
	if res.StatusCode != 200 {
		return nil, 0, fmt.Errorf("resolver answered %d", res.StatusCode)
	}
	body, err := io.ReadAll(io.LimitReader(res.Body, 64<<10))
	if err != nil {
		return nil, 0, err
	}
	return dnsAnswer(body)
}

func dnsAnswer(body []byte) ([]string, time.Duration, error) {
	var m dnsmessage.Message
	if err := m.Unpack(body); err != nil {
		return nil, 0, err
	}
	var ips []string
	ttl := uint32(3600)
	for _, r := range m.Answers {
		if a, ok := r.Body.(*dnsmessage.AResource); ok {
			ip := net.IP(a.A[:])
			if ip.IsLoopback() || ip.IsUnspecified() || ip.IsPrivate() {
				continue
			}
			ips = append(ips, ip.String())
			ttl = min(ttl, r.Header.TTL)
		}
	}
	if len(ips) == 0 {
		return nil, 0, errors.New("no address")
	}
	return ips, time.Duration(max(ttl, 60)) * time.Second, nil
}

func directLookup(ctx context.Context, host string) []string {
	dnsMu.Lock()
	e, ok := dnsCache[host]
	dnsMu.Unlock()
	if ok && time.Now().Before(e.until) {
		return e.ips
	}
	type answer struct {
		ips []string
		ttl time.Duration
	}
	ctx, cancel := context.WithTimeout(ctx, 6*time.Second)
	defer cancel()
	ch := make(chan answer, len(resolvers))
	for _, s := range resolvers {
		go func() {
			ips, ttl, err := dohAsk(ctx, s, host)
			if err != nil {
				ips = nil
			}
			ch <- answer{ips, ttl}
		}()
	}
	for range resolvers {
		if a := <-ch; len(a.ips) > 0 {
			dnsMu.Lock()
			dnsCache[host] = dnsEntry{a.ips, time.Now().Add(a.ttl)}
			dnsMu.Unlock()
			return a.ips
		}
	}
	if ok {
		return e.ips // better an old address than none
	}
	return lastResort
}

// ---- first packet in pieces ----

// The ways to send the first packet, tried in this order; what worked last is tried first the next time.
const (
	wayRecords = iota // two TLS records in two packets, cut inside the site's name
	wayPieces         // small packets
	wayLate           // the first piece is lost on the way on purpose and sent again by the system after the second one
	wayPlain
	ways
)

var goodWay atomic.Int32

// sniRange finds the site's name inside a TLS ClientHello record; ok is false when there is none.
func sniRange(b []byte) (from, to int, ok bool) {
	// record header 5, handshake header 4, version 2, random 32
	p := 5 + 4 + 2 + 32
	if len(b) < p+1 || b[0] != 22 || b[5] != 1 {
		return
	}
	skip := func(size int) bool { // a list with a length in front
		if p+size > len(b) {
			return false
		}
		n := int(b[p])
		if size == 2 {
			n = int(binary.BigEndian.Uint16(b[p:]))
		}
		p += size + n
		return p <= len(b)
	}
	if !skip(1) || !skip(2) || !skip(1) || p+2 > len(b) { // session, ciphers, compression
		return
	}
	p += 2
	for p+4 <= len(b) {
		typ, n := binary.BigEndian.Uint16(b[p:]), int(binary.BigEndian.Uint16(b[p+2:]))
		p += 4
		if p+n > len(b) {
			return
		}
		if typ == 0 && n > 5 {
			l := int(binary.BigEndian.Uint16(b[p+3:]))
			if 5+l > n {
				return
			}
			return p + 5, p + 5 + l, true
		}
		p += n
	}
	return
}

// twoRecords writes one TLS record as two, cut at at.
func twoRecords(b []byte, at int) (first, second []byte) {
	head := func(n int) []byte { return []byte{b[0], b[1], b[2], byte(n >> 8), byte(n)} }
	n := 5 + int(binary.BigEndian.Uint16(b[3:]))
	if n > len(b) {
		n = len(b)
	}
	first = append(head(at-5), b[5:at]...)
	second = append(head(n-at), b[at:n]...)
	return first, append(second, b[n:]...)
}

func setTTL(c net.Conn, ttl int) bool {
	t, ok := c.(*net.TCPConn)
	if !ok {
		return false
	}
	rc, err := t.SyscallConn()
	if err != nil {
		return false
	}
	done := false
	_ = rc.Control(func(fd uintptr) {
		done = syscall.SetsockoptInt(int(fd), syscall.IPPROTO_IP, syscall.IP_TTL, ttl) == nil
	})
	return done
}

func sendHello(c net.Conn, hello []byte, way int) error {
	if t, ok := c.(*net.TCPConn); ok {
		_ = t.SetNoDelay(true)
	}
	from, to, ok := sniRange(hello)
	if !ok || way == wayPlain {
		_, err := c.Write(hello)
		return err
	}
	mid := from + (to-from)/2
	write := func(b []byte) error {
		_, err := c.Write(b)
		time.Sleep(15 * time.Millisecond) // so that the pieces leave as packets of their own
		return err
	}
	switch way {
	case wayRecords:
		a, b := twoRecords(hello, mid)
		if err := write(a); err != nil {
			return err
		}
		return write(b)
	case wayLate:
		a, b := twoRecords(hello, mid)
		lost := setTTL(c, 1)
		err := write(a)
		if lost {
			setTTL(c, 64)
		}
		if err != nil {
			return err
		}
		return write(b)
	default:
		if err := write(hello[:1]); err != nil {
			return err
		}
		for at := 1; at < len(hello); {
			end := len(hello)
			if at < to { // only up to the end of the name, the rest goes in one piece
				end = min(at+max(1, (to-from)/4), to)
				if at < from {
					end = from + 1
				}
			}
			if err := write(hello[at:end]); err != nil {
				return err
			}
			at = end
		}
		return nil
	}
}

// openDirect connects to a Discord host, sends the first packet of the client and returns the connection
// with the first bytes of the answer. A way that gets no answer is followed by the next one.
func openDirect(ctx context.Context, host, port string, hello []byte) (net.Conn, []byte, error) {
	var last error
	start := int(goodWay.Load())
	for i := 0; i < ways; i++ {
		way := (start + i) % ways
		c, err := dialAny(ctx, directLookup(ctx, host), port)
		if err != nil {
			return nil, nil, err
		}
		if err = sendHello(c, hello, way); err == nil {
			buf := make([]byte, 16<<10)
			_ = c.SetReadDeadline(time.Now().Add(6 * time.Second))
			var n int
			if n, err = c.Read(buf); n > 0 {
				_ = c.SetReadDeadline(time.Time{})
				goodWay.Store(int32(way))
				return c, buf[:n], nil
			}
		}
		last = err
		_ = c.Close()
		if ctx.Err() != nil {
			return nil, nil, ctx.Err()
		}
	}
	return nil, nil, fmt.Errorf("%s cannot be reached: %w", host, last)
}

func dialAny(ctx context.Context, ips []string, port string) (net.Conn, error) {
	d := net.Dialer{Timeout: 7 * time.Second}
	var last error
	for i, ip := range ips {
		if i == 3 {
			break
		}
		c, err := d.DialContext(ctx, "tcp", net.JoinHostPort(ip, port))
		if err == nil {
			return c, nil
		}
		last = err
	}
	if last == nil {
		last = errors.New("no address")
	}
	return nil, last
}

// directConn holds the connection back until the TLS client has written its first packet.
type directConn struct {
	net.Conn // nil until then
	ctx      context.Context
	host     string
	port     string
	first    []byte
	mu       sync.Mutex
	gone     bool
	deadline time.Time
}

func (c *directConn) inner() net.Conn { c.mu.Lock(); defer c.mu.Unlock(); return c.Conn }

func (c *directConn) Write(b []byte) (int, error) {
	usedBy("discord").Add(int64(len(b)))
	if in := c.inner(); in != nil {
		return in.Write(b)
	}
	in, first, err := openDirect(c.ctx, c.host, c.port, b)
	if err != nil {
		return 0, err
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	if c.gone {
		_ = in.Close()
		return 0, net.ErrClosed
	}
	c.Conn, c.first = in, first
	_ = in.SetDeadline(c.deadline)
	return len(b), nil
}

func (c *directConn) Read(b []byte) (int, error) {
	c.mu.Lock()
	if len(c.first) > 0 {
		n := copy(b, c.first)
		c.first = c.first[n:]
		c.mu.Unlock()
		usedBy("discord").Add(int64(n))
		return n, nil
	}
	in := c.Conn
	c.mu.Unlock()
	if in == nil {
		return 0, io.ErrUnexpectedEOF
	}
	n, err := in.Read(b)
	usedBy("discord").Add(int64(n))
	return n, err
}

func (c *directConn) Close() error {
	c.mu.Lock()
	defer c.mu.Unlock()
	c.gone = true
	if c.Conn != nil {
		return c.Conn.Close()
	}
	return nil
}

func (c *directConn) LocalAddr() net.Addr  { return &net.TCPAddr{} }
func (c *directConn) RemoteAddr() net.Addr { return &net.TCPAddr{} }
func (c *directConn) limit(t time.Time, set func(net.Conn) error) error {
	c.mu.Lock()
	defer c.mu.Unlock()
	if c.Conn != nil {
		return set(c.Conn)
	}
	c.deadline = t
	return nil
}
func (c *directConn) SetDeadline(t time.Time) error {
	return c.limit(t, func(n net.Conn) error { return n.SetDeadline(t) })
}
func (c *directConn) SetReadDeadline(t time.Time) error {
	return c.limit(time.Time{}, func(n net.Conn) error { return n.SetReadDeadline(t) })
}
func (c *directConn) SetWriteDeadline(t time.Time) error {
	return c.limit(time.Time{}, func(n net.Conn) error { return n.SetWriteDeadline(t) })
}

// directHTTP is the HTTP client for Discord; other hosts (its file storage at Google) are reached the usual way.
var directHTTP = &http.Client{Timeout: 90 * time.Second, Transport: &http.Transport{
	DialContext: func(ctx context.Context, network, addr string) (net.Conn, error) {
		host, port, err := net.SplitHostPort(addr)
		if err != nil {
			return nil, err
		}
		if !directHost(host) {
			return countingDial("discord")(ctx, network, addr)
		}
		return &directConn{ctx: context.WithoutCancel(ctx), host: host, port: port}, nil
	},
	TLSClientConfig: &tls.Config{MinVersion: tls.VersionTLS12}, TLSHandshakeTimeout: 40 * time.Second,
	ForceAttemptHTTP2: true, MaxIdleConnsPerHost: 4, IdleConnTimeout: 90 * time.Second,
}}

// ---- local proxy for Discord's own pages (sign in, servers) ----

var (
	proxyMu   sync.Mutex
	proxyAddr string
)

// DiscordProxy starts the proxy on this device, reachable only from it and only for Discord's names; returns "127.0.0.1:port".
func DiscordProxy() (string, error) {
	proxyMu.Lock()
	defer proxyMu.Unlock()
	if proxyAddr != "" {
		return proxyAddr, nil
	}
	l, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return "", err
	}
	proxyAddr = l.Addr().String()
	go func() {
		for {
			c, err := l.Accept()
			if err != nil {
				_ = l.Close()
				proxyMu.Lock()
				proxyAddr = ""
				proxyMu.Unlock()
				return
			}
			go proxyServe(c)
		}
	}()
	return proxyAddr, nil
}

func proxyServe(c net.Conn) {
	defer c.Close()
	_ = c.SetReadDeadline(time.Now().Add(20 * time.Second))
	r := bufio.NewReaderSize(c, 32<<10)
	req, err := http.ReadRequest(r)
	if err != nil {
		return
	}
	host, port, err := net.SplitHostPort(req.Host)
	if req.Method != http.MethodConnect || err != nil || port != "443" || !directHost(host) {
		_, _ = io.WriteString(c, "HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
		return
	}
	if _, err = io.WriteString(c, "HTTP/1.1 200 Connection established\r\n\r\n"); err != nil {
		return
	}
	hello, err := readRecord(r)
	if err != nil {
		return
	}
	_ = c.SetReadDeadline(time.Time{})
	out, first, err := openDirect(context.Background(), host, port, hello)
	if err != nil {
		return
	}
	defer out.Close()
	if _, err = c.Write(first); err != nil {
		return
	}
	go func() {
		_, _ = io.Copy(out, r)
		if t, ok := out.(*net.TCPConn); ok {
			_ = t.CloseWrite()
		}
	}()
	_, _ = io.Copy(c, counted(out, "discord"))
}

// readRecord reads the first TLS record (the whole ClientHello, which may arrive in several packets).
func readRecord(r *bufio.Reader) ([]byte, error) {
	head, err := r.Peek(5)
	if err != nil {
		return nil, err
	}
	if head[0] != 22 {
		return nil, errors.New("not TLS")
	}
	b := make([]byte, 5+int(binary.BigEndian.Uint16(head[3:])))
	_, err = io.ReadFull(r, b)
	return b, err
}
