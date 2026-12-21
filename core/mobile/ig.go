package mobile

// Native Instagram Direct client over Instagram's private mobile API (the same API the Android app uses).
// Login: username + password (+2FA / challenge code). Realtime: inbox polling.

import (
	"bytes"
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"crypto/rsa"
	"crypto/x509"
	"encoding/base64"
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"encoding/pem"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"sync"
	"time"
)

var igUA = igUADefault
var igLocale = "en_US"

// InstagramLocale matches the app's locale to the phone's (e.g. "tr_TR"): a real device never mixes locales.
func InstagramLocale(loc string) {
	loc = strings.ReplaceAll(strings.TrimSpace(loc), "-", "_")
	if len(loc) < 2 {
		return
	}
	igLocale = loc
	if igUA == igUADefault {
		igUA = strings.Replace(igUADefault, "en_US", loc, 1)
	}
}

const (
	igAPI       = "https://i.instagram.com/api/v1/"
	igAppID     = "567067343352427"
	igUADefault = "Instagram 458.0.0.0.137 Android (34/14; 425dpi; 1080x2340; samsung; SM-S911B; dm1q; qcom; en_US; 386404561)"
)

type igSession struct {
	UUID      string `json:"uuid"`
	PhoneID   string `json:"phone_id"`
	AndroidID string `json:"android_id"`
	AdID      string `json:"adid"`
	Auth      string `json:"auth"`
	MID       string `json:"mid"`
	UserID    string `json:"user_id"`
	Username  string `json:"username"`
	Claim     string `json:"claim"`
	// pending login state
	TwoFactorID string `json:"tf_id,omitempty"`
	TOTP        bool   `json:"totp,omitempty"`
	Challenge   string `json:"challenge,omitempty"`
}

type igAccount struct {
	id      string
	mu      sync.Mutex
	s       igSession
	http    *http.Client
	keyID   int
	pubKey  string
	stop    chan struct{}
	lastIDs map[string]string
	viewer  string
	every   time.Duration
	backoff time.Duration     // extra wait after Instagram throttles us
	misses  int               // login_required answers in a row
	cursors map[string]string // thread -> cursor of its oldest loaded message (for "load older")
}

var igWebCookies = map[string]string{}

// InstagramWebCookie hands the core the cookies of the Instagram web login (www.instagram.com).
// Feed and stories fall back to the web API with them when the app API refuses the token.
func InstagramWebCookie(acc, cookie string) {
	mu.Lock()
	igWebCookies[acc] = cookie
	mu.Unlock()
}

// web calls www.instagram.com/api/v1/ the way the Instagram website does (cookies + web app id + CSRF token).
func (a *igAccount) web(method, path string, form url.Values) (map[string]any, int, error) {
	mu.Lock()
	ck := igWebCookies[a.id]
	mu.Unlock()
	if !strings.Contains(ck, "sessionid=") {
		return nil, 0, fmt.Errorf("no web session")
	}
	csrf := ""
	for _, kv := range strings.Split(ck, ";") {
		kv = strings.TrimSpace(kv)
		if strings.HasPrefix(kv, "csrftoken=") {
			csrf = strings.TrimPrefix(kv, "csrftoken=")
		}
	}
	var body io.Reader
	if form != nil {
		body = strings.NewReader(form.Encode())
	}
	req, err := http.NewRequest(method, "https://www.instagram.com/api/v1/"+path, body)
	if err != nil {
		return nil, 0, err
	}
	h := req.Header
	h.Set("Cookie", ck)
	h.Set("User-Agent", "Mozilla/5.0 (Linux; Android 14; SM-S911B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36")
	h.Set("X-IG-App-ID", "1217981644879628")
	h.Set("X-ASBD-ID", "129477")
	h.Set("X-Requested-With", "XMLHttpRequest")
	h.Set("Referer", "https://www.instagram.com/")
	h.Set("Origin", "https://www.instagram.com")
	h.Set("Accept", "*/*")
	if csrf != "" {
		h.Set("X-CSRFToken", csrf)
	}
	if form != nil {
		h.Set("Content-Type", "application/x-www-form-urlencoded")
	}
	resp, err := a.http.Do(req)
	if err != nil {
		return nil, 0, err
	}
	defer resp.Body.Close()
	raw, _ := io.ReadAll(io.LimitReader(resp.Body, 16<<20))
	var out map[string]any
	dec := json.NewDecoder(bytes.NewReader(raw))
	dec.UseNumber()
	if err := dec.Decode(&out); err != nil {
		return nil, resp.StatusCode, fmt.Errorf("instagram web %d", resp.StatusCode)
	}
	return out, resp.StatusCode, nil
}

// sessionAlive checks the token against the account endpoint (a cheap call the app makes all the time).
func (a *igAccount) sessionAlive() bool {
	res, code, err := a.do("GET", "accounts/current_user/?edit=true", nil)
	if err != nil {
		return true // network trouble is not an expired session
	}
	return code < 400 && obj(res["user"]) != nil
}

var igs = map[string]*igAccount{}

func igEnsure(acc string) *igAccount {
	mu.Lock()
	defer mu.Unlock()
	if a, ok := igs[acc]; ok {
		return a
	}
	a := &igAccount{id: acc, http: &http.Client{Timeout: 30 * time.Second}, lastIDs: map[string]string{}, every: 25 * time.Second}
	a.load()
	igs[acc] = a
	return a
}

func (a *igAccount) path() string { return filepath.Join(dataDir, "ig_"+safe(a.id)+".json") }
func (a *igAccount) load() {
	if b, err := os.ReadFile(a.path()); err == nil {
		_ = json.Unmarshal(b, &a.s)
	}
	if a.s.UUID == "" {
		a.s.UUID, a.s.PhoneID, a.s.AdID = uuid4(), uuid4(), uuid4()
		r := make([]byte, 8)
		_, _ = rand.Read(r)
		a.s.AndroidID = "android-" + hex.EncodeToString(r)
		a.save()
	}
}
func (a *igAccount) save() {
	b, _ := json.Marshal(a.s)
	_ = os.WriteFile(a.path(), b, 0o600)
}

func uuid4() string {
	b := make([]byte, 16)
	_, _ = rand.Read(b)
	b[6] = b[6]&0x0f | 0x40
	b[8] = b[8]&0x3f | 0x80
	return fmt.Sprintf("%x-%x-%x-%x-%x", b[0:4], b[4:6], b[6:8], b[8:10], b[10:])
}

func jazoest(s string) string {
	n := 0
	for _, c := range s {
		n += int(c)
	}
	return "2" + strconv.Itoa(n)
}

func signed(v map[string]any) url.Values {
	b, _ := json.Marshal(v)
	return url.Values{"signed_body": {"SIGNATURE." + string(b)}}
}

// do performs a request and returns the decoded JSON object.
func (a *igAccount) do(method, path string, form url.Values) (map[string]any, int, error) {
	var body io.Reader
	if form != nil {
		body = strings.NewReader(form.Encode())
	}
	u := path
	if !strings.HasPrefix(path, "http") {
		u = igAPI + path
	}
	req, err := http.NewRequest(method, u, body)
	if err != nil {
		return nil, 0, err
	}
	h := req.Header
	h.Set("User-Agent", igUA)
	h.Set("X-IG-App-ID", igAppID)
	h.Set("X-IG-Device-ID", a.s.UUID)
	h.Set("X-IG-Family-Device-ID", a.s.PhoneID)
	h.Set("X-IG-Android-ID", a.s.AndroidID)
	h.Set("X-IG-Connection-Type", "WIFI")
	h.Set("X-IG-Capabilities", "3brTv10=")
	h.Set("X-IG-App-Locale", igLocale)
	h.Set("X-IG-Device-Locale", igLocale)
	h.Set("X-IG-Timezone-Offset", strconv.Itoa(func() int { _, o := time.Now().Zone(); return o }()))
	h.Set("X-FB-HTTP-Engine", "Liger")
	h.Set("Accept-Language", strings.ReplaceAll(igLocale, "_", "-"))
	if a.s.MID != "" {
		h.Set("X-MID", a.s.MID)
	}
	if a.s.Auth != "" {
		h.Set("Authorization", a.s.Auth)
		h.Set("IG-U-DS-USER-ID", a.s.UserID)
		h.Set("IG-INTENDED-USER-ID", a.s.UserID)
	}
	if a.s.Claim != "" {
		h.Set("X-IG-WWW-Claim", a.s.Claim)
	}
	if form != nil {
		h.Set("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
	}
	resp, err := a.http.Do(req)
	if err != nil {
		return nil, 0, err
	}
	defer resp.Body.Close()
	before := a.s.Auth + "|" + a.s.Claim + "|" + a.s.MID + "|" + a.s.UserID
	defer func() {
		// Instagram rotates the token/claim in response headers; keep the newest on disk or the next start uses a dead one
		if a.s.Auth != "" && a.s.Auth+"|"+a.s.Claim+"|"+a.s.MID+"|"+a.s.UserID != before {
			a.save()
		}
	}()
	if v := resp.Header.Get("ig-set-x-mid"); v != "" {
		a.s.MID = v
	}
	if v := resp.Header.Get("ig-set-authorization"); v != "" && !strings.HasSuffix(v, ":") {
		a.s.Auth = v
	}
	if v := resp.Header.Get("x-ig-set-www-claim"); v != "" {
		a.s.Claim = v
	}
	if v := resp.Header.Get("ig-set-password-encryption-key-id"); v != "" {
		a.keyID, _ = strconv.Atoi(v)
		a.pubKey = resp.Header.Get("ig-set-password-encryption-pub-key")
	}
	if v := resp.Header.Get("ig-set-ig-u-ds-user-id"); v != "" {
		a.s.UserID = v
	}
	raw, _ := io.ReadAll(io.LimitReader(resp.Body, 16<<20))
	var out map[string]any
	dec := json.NewDecoder(bytes.NewReader(raw))
	dec.UseNumber()
	if err := dec.Decode(&out); err != nil {
		return nil, resp.StatusCode, fmt.Errorf("instagram %d: %s", resp.StatusCode, strings.TrimSpace(string(raw[:min(len(raw), 200)])))
	}
	return out, resp.StatusCode, nil
}

// encrypt implements Instagram's #PWD_INSTAGRAM:4 password envelope (AES-GCM + RSA).
func (a *igAccount) encrypt(pw string) string {
	ts := strconv.FormatInt(time.Now().Unix(), 10)
	if a.pubKey == "" {
		return "#PWD_INSTAGRAM:0:" + ts + ":" + pw
	}
	pemBytes, err := base64.StdEncoding.DecodeString(a.pubKey)
	if err != nil {
		return "#PWD_INSTAGRAM:0:" + ts + ":" + pw
	}
	blk, _ := pem.Decode(pemBytes)
	if blk == nil {
		return "#PWD_INSTAGRAM:0:" + ts + ":" + pw
	}
	pubAny, err := x509.ParsePKIXPublicKey(blk.Bytes)
	pub, ok := pubAny.(*rsa.PublicKey)
	if err != nil || !ok {
		return "#PWD_INSTAGRAM:0:" + ts + ":" + pw
	}
	key := make([]byte, 32)
	iv := make([]byte, 12)
	_, _ = rand.Read(key)
	_, _ = rand.Read(iv)
	rsaEnc, err := rsa.EncryptPKCS1v15(rand.Reader, pub, key)
	if err != nil {
		return "#PWD_INSTAGRAM:0:" + ts + ":" + pw
	}
	c, _ := aes.NewCipher(key)
	g, _ := cipher.NewGCM(c)
	sealed := g.Seal(nil, iv, []byte(pw), []byte(ts))
	ct, tag := sealed[:len(sealed)-16], sealed[len(sealed)-16:]
	var buf bytes.Buffer
	buf.WriteByte(1)
	buf.WriteByte(byte(a.keyID))
	buf.Write(iv)
	l := make([]byte, 2)
	binary.LittleEndian.PutUint16(l, uint16(len(rsaEnc)))
	buf.Write(l)
	buf.Write(rsaEnc)
	buf.Write(tag)
	buf.Write(ct)
	return "#PWD_INSTAGRAM:4:" + ts + ":" + base64.StdEncoding.EncodeToString(buf.Bytes())
}

func str(v any) string {
	switch x := v.(type) {
	case string:
		return x
	case json.Number:
		return x.String()
	case bool:
		return strconv.FormatBool(x)
	case nil:
		return ""
	}
	return fmt.Sprint(v)
}
func num(v any) int64 { n, _ := strconv.ParseInt(str(v), 10, 64); return n }
func obj(v any) map[string]any {
	m, _ := v.(map[string]any)
	return m
}
func arr(v any) []any {
	l, _ := v.([]any)
	return l
}

// IGLogin logs in with username/password. Returns "ok", "2fa", "2fa_totp" or "challenge".
func InstagramLogin(acc, username, password string) (string, error) {
	a := igEnsure(acc)
	a.mu.Lock()
	defer a.mu.Unlock()
	a.s.Username = username
	_, _, _ = a.do("POST", "qe/sync/", signed(map[string]any{"id": a.s.UUID, "server_config_retrieval": "1"}))
	res, code, err := a.do("POST", "accounts/login/", signed(map[string]any{
		"jazoest": jazoest(a.s.PhoneID), "country_codes": `[{"country_code":"90","source":["default"]}]`, "phone_id": a.s.PhoneID,
		"enc_password": a.encrypt(password), "username": username, "adid": a.s.AdID, "guid": a.s.UUID, "device_id": a.s.AndroidID,
		"google_tokens": "[]", "login_attempt_count": "0",
	}))
	if err != nil {
		return "", err
	}
	return a.afterLogin(res, code)
}

func (a *igAccount) afterLogin(res map[string]any, code int) (string, error) {
	if u := obj(res["logged_in_user"]); u != nil {
		a.s.UserID = str(u["pk"])
		a.s.TwoFactorID, a.s.Challenge = "", ""
		a.save()
		state(a.id, true, "Connected", str(u["username"]))
		go a.startPolling()
		return "ok", nil
	}
	if res["two_factor_required"] == true {
		tf := obj(res["two_factor_info"])
		a.s.TwoFactorID = str(tf["two_factor_identifier"])
		a.s.TOTP = tf["totp_two_factor_on"] == true
		a.save()
		if a.s.TOTP {
			return "2fa_totp", nil
		}
		return "2fa", nil
	}
	if ch := obj(res["challenge"]); ch != nil || str(res["message"]) == "challenge_required" {
		a.s.Challenge = str(ch["api_path"])
		a.save()
		// ask Instagram to send a code by email (1) — falls back to SMS server-side when no email
		if a.s.Challenge != "" {
			_, _, _ = a.do("POST", strings.TrimPrefix(a.s.Challenge, "/api/v1/"), url.Values{"choice": {"1"}, "_uuid": {a.s.UUID}, "device_id": {a.s.AndroidID}})
		}
		return "challenge", nil
	}
	msg := str(res["message"])
	if str(res["error_type"]) == "bad_password" || str(res["error_type"]) == "invalid_user" {
		msg = "Wrong username or password"
	}
	if msg == "" {
		msg = fmt.Sprintf("login failed (%d)", code)
	}
	return "", fmt.Errorf("%s", msg)
}

// IGTwoFactor submits the 2FA code (SMS or authenticator).
func InstagramTwoFactor(acc, code string) (string, error) {
	a := igEnsure(acc)
	a.mu.Lock()
	defer a.mu.Unlock()
	method := "1"
	if a.s.TOTP {
		method = "3"
	}
	res, c, err := a.do("POST", "accounts/two_factor_login/", signed(map[string]any{
		"verification_code": strings.ReplaceAll(code, " ", ""), "phone_id": a.s.PhoneID, "two_factor_identifier": a.s.TwoFactorID,
		"username": a.s.Username, "trust_this_device": "1", "guid": a.s.UUID, "device_id": a.s.AndroidID, "waterfall_id": uuid4(),
		"verification_method": method,
	}))
	if err != nil {
		return "", err
	}
	return a.afterLogin(res, c)
}

// IGChallenge submits the security code Instagram e-mailed / texted for a "suspicious login" challenge.
func InstagramChallenge(acc, code string) (string, error) {
	a := igEnsure(acc)
	a.mu.Lock()
	defer a.mu.Unlock()
	if a.s.Challenge == "" {
		return "", fmt.Errorf("no pending challenge")
	}
	res, c, err := a.do("POST", strings.TrimPrefix(a.s.Challenge, "/api/v1/"), url.Values{"security_code": {strings.TrimSpace(code)}, "_uuid": {a.s.UUID}, "device_id": {a.s.AndroidID}})
	if err != nil {
		return "", err
	}
	if str(res["status"]) == "ok" && res["logged_in_user"] == nil && a.s.Auth != "" {
		a.s.Challenge = ""
		a.save()
		state(a.id, true, "Connected", a.s.Username)
		go a.startPolling()
		return "ok", nil
	}
	return a.afterLogin(res, c)
}

// InstagramUserAgent overrides the app User-Agent (fixes "Your version of Instagram is out of date"). Empty = default.
func InstagramUserAgent(ua string) {
	if strings.TrimSpace(ua) == "" {
		igUA = strings.Replace(igUADefault, "en_US", igLocale, 1)
	} else {
		igUA = strings.TrimSpace(ua)
	}
}

// IGSetInterval changes the polling interval (seconds) – lower in foreground, higher in background.
func InstagramInterval(acc string, seconds int) {
	if seconds < 20 { // hammering the inbox is what triggers "suspected automated behavior"
		seconds = 20
	}
	igEnsure(acc).every = time.Duration(seconds) * time.Second
}

func (a *igAccount) connect() error {
	if a.s.Auth == "" {
		state(a.id, false, "Login required", "")
		return nil
	}
	state(a.id, true, "Connected", a.s.Username)
	go a.startPolling()
	return nil
}

func (a *igAccount) startPolling() {
	a.mu.Lock()
	if a.stop != nil {
		a.mu.Unlock()
		return
	}
	a.stop = make(chan struct{})
	stop := a.stop
	a.mu.Unlock()
	first := true
	for {
		if err := a.poll(first); err != nil {
			fail(a.id, "inbox", err)
		}
		first = false
		select {
		case <-stop:
			return
		case <-time.After(a.every + a.backoff):
		}
	}
}

func (a *igAccount) poll(first bool) error {
	res, code, err := a.do("GET", "direct_v2/inbox/?visual_message_return_type=unseen&thread_message_limit=10&persistentBadging=true&limit=40&fetch_reason=manual_refresh", nil)
	if err != nil {
		return err
	}
	msg := strings.ToLower(str(res["message"]) + " " + str(res["error_type"]))
	throttled := code == 429 || strings.Contains(msg, "feedback_required") || strings.Contains(msg, "automated") ||
		strings.Contains(msg, "spam") || strings.Contains(msg, "wait a few minutes") || strings.Contains(msg, "try again later") ||
		strings.Contains(msg, "rate limit")
	if throttled {
		// not an expired session: Instagram just wants us to slow down. Back off instead of giving up.
		if a.backoff == 0 {
			a.backoff = 5 * time.Minute
		} else if a.backoff < 60*time.Minute {
			a.backoff *= 2
		}
		return nil
	}
	if code == 401 || str(res["message"]) == "login_required" || (code == 403 && strings.Contains(msg, "login")) {
		// Instagram answers login_required now and then even for a good session: only give up after
		// several misses in a row and when the account endpoint also refuses the token.
		a.misses++
		if a.misses < 4 || a.sessionAlive() {
			if a.backoff < 2*time.Minute {
				a.backoff = time.Minute
			}
			return nil
		}
		emit("ig_expired", a.id, nil)
		state(a.id, false, "Session expired, log in again", "")
		a.mu.Lock()
		if a.stop != nil {
			close(a.stop)
			a.stop = nil
		}
		a.mu.Unlock()
		return nil
	}
	a.backoff = 0
	a.misses = 0
	if v := str(res["viewer"]); v != "" {
		a.viewer = v
	}
	inbox := obj(res["inbox"])
	var chats []jChat
	for _, t := range arr(inbox["threads"]) {
		th := obj(t)
		c, msgs, changed := a.thread(th)
		chats = append(chats, c)
		if changed && !first {
			for _, m := range msgs {
				if m.TS > 0 {
					emit("message", a.id, map[string]any{"chat": c.ID, "msg": m})
				}
			}
			cc := c
			emit("chat", a.id, map[string]any{"chat": cc})
		} else if first && len(msgs) > 0 {
			emit("messages", a.id, map[string]any{"chat": c.ID, "msgs": msgs})
		}
	}
	if first {
		emit("chats", a.id, map[string]any{"chats": chats})
	}
	// message requests (pending inbox)
	if first {
		if pr, _, err := a.do("GET", "direct_v2/pending_inbox/?visual_message_return_type=unseen&persistentBadging=true", nil); err == nil {
			var req []jChat
			for _, t := range arr(obj(pr["inbox"])["threads"]) {
				c, _, _ := a.thread(obj(t))
				c.Title = c.Title + " · Request"
				req = append(req, c)
			}
			if len(req) > 0 {
				emit("chats", a.id, map[string]any{"chats": req})
			}
		}
	}
	return nil
}

func (a *igAccount) thread(th map[string]any) (jChat, []jMsg, bool) {
	id := str(th["thread_id"])
	users := arr(th["users"])
	names := map[string]string{}
	avatar := ""
	for _, u := range users {
		uu := obj(u)
		n := str(uu["full_name"])
		if n == "" {
			n = str(uu["username"])
		}
		names[str(uu["pk"])] = n
		if avatar == "" {
			avatar = str(uu["profile_pic_url"])
		}
	}
	title := str(th["thread_title"])
	group := th["is_group"] == true
	c := jChat{ID: id, Title: title, Group: group, Muted: th["muted"] == true, Avatar: avatar}
	items := arr(th["items"])
	var msgs []jMsg
	for _, it := range items {
		if m, ok := a.item(obj(it), names, group); ok {
			msgs = append(msgs, m)
		}
	}
	sort.Slice(msgs, func(i, j int) bool { return msgs[i].TS < msgs[j].TS })
	if len(msgs) > 0 {
		last := msgs[len(msgs)-1]
		c.Preview = preview(last)
		if group && !last.Out && last.Sender != "" {
			c.Preview = last.Sender + ": " + c.Preview
		}
		c.TS = last.TS
		c.Time = clock(time.UnixMilli(last.TS))
	} else if ts := num(th["last_activity_at"]); ts > 0 {
		c.TS = ts / 1000
		c.Time = clock(time.UnixMilli(c.TS))
	}
	// unread: items from others newer than what the viewer has seen
	seen := int64(0)
	if ls := obj(th["last_seen_at"]); ls != nil {
		seen = num(obj(ls[a.s.UserID])["timestamp"]) / 1000
	}
	if num(th["read_state"]) == 1 || seen > 0 {
		for _, m := range msgs {
			if !m.Out && m.TS > seen {
				c.Unread++
			}
		}
	}
	if oc := str(th["oldest_cursor"]); oc != "" {
		a.mu.Lock()
		if a.cursors == nil {
			a.cursors = map[string]string{}
		}
		if _, ok := a.cursors[id]; !ok {
			a.cursors[id] = oc
		}
		a.mu.Unlock()
	}
	lastID := ""
	if len(items) > 0 {
		lastID = str(obj(items[0])["item_id"])
	}
	a.mu.Lock()
	changed := a.lastIDs[id] != "" && a.lastIDs[id] != lastID
	a.lastIDs[id] = lastID
	a.mu.Unlock()
	return c, msgs, changed
}

func (a *igAccount) item(it map[string]any, names map[string]string, group bool) (jMsg, bool) {
	uid := str(it["user_id"])
	ts := num(it["timestamp"]) / 1000 // µs -> ms
	t := time.UnixMilli(ts)
	m := jMsg{ID: str(it["item_id"]), Out: uid == a.s.UserID, Time: hm(t), Date: dmy(t), TS: ts}
	if group && !m.Out {
		m.Sender = names[uid]
	}
	for _, r := range arr(obj(it["reactions"])["emojis"]) {
		m.React += str(obj(r)["emoji"])
	}
	switch str(it["item_type"]) {
	case "text":
		m.Text = str(it["text"])
	case "link":
		m.Text = str(obj(it["link"])["text"])
	case "like":
		m.Text = "❤️"
	case "media", "raven_media", "visual_media":
		md := obj(it["media"])
		once := str(it["item_type"]) != "media"
		if md == nil {
			md = obj(obj(it["visual_media"])["media"])
		}
		if once {
			m.Text = "👁"
			if vm := str(obj(it["visual_media"])["view_mode"]); vm == "replayable" {
				m.Text = "👁 ↻"
			}
		}
		if md == nil {
			m.Text = "📷 Photo (view once)"
			break
		}
		if c := arr(obj(md["image_versions2"])["candidates"]); len(c) > 0 {
			cc := obj(c[0])
			typ := "image"
			if num(md["media_type"]) == 2 {
				typ = "video"
			}
			m.Media = []jMedia{{Type: typ, Src: str(cc["url"]), W: int(num(cc["width"])), H: int(num(cc["height"]))}}
		}
	case "voice_media":
		au := obj(obj(obj(it["voice_media"])["media"])["audio"])
		m.Media = []jMedia{{Type: "audio", Src: str(au["audio_src"]), Dur: durStr(int(num(au["duration"]) / 1000))}}
	case "animated_media":
		im := obj(obj(obj(it["animated_media"])["images"])["fixed_height"])
		m.Media = []jMedia{{Type: "sticker", Src: str(im["url"])}}
	case "clip", "media_share", "xma_media_share", "story_share", "reel_share", "xma_clip", "xma_reel_share", "xma_story_share", "felix_share":
		if sh := igShared(it); sh != nil {
			m.Media = []jMedia{*sh}
			if t := str(it["text"]); t != "" {
				m.Text = t
			} else if rs := obj(it["reel_share"]); rs != nil {
				m.Text = str(rs["text"])
			}
		} else {
			m.Text = "🎬 Shared a post"
		}
	case "action_log", "placeholder":
		return m, false
	default:
		if s := str(it["text"]); s != "" {
			m.Text = s
		} else {
			m.Text = "[" + str(it["item_type"]) + "]"
		}
	}
	if m.Text == "" && len(m.Media) == 0 {
		return m, false
	}
	return m, true
}

func (a *igAccount) history(chat string, limit int) {
	a.mu.Lock()
	if a.cursors == nil {
		a.cursors = map[string]string{}
	}
	cur := a.cursors[chat]
	a.mu.Unlock()
	if cur == "-" { // reached the first message of the chat
		return
	}
	q := "direct_v2/threads/" + url.PathEscape(chat) + "/?visual_message_return_type=unseen&direction=older&limit=" + strconv.Itoa(max(limit, 20))
	if cur != "" {
		q += "&cursor=" + url.QueryEscape(cur)
	}
	res, _, err := a.do("GET", q, nil)
	if err != nil {
		fail(a.id, "history", err)
		return
	}
	th := obj(res["thread"])
	// without the cursor every "load older" returned the newest page again
	next := str(th["oldest_cursor"])
	if next == "" {
		next = str(th["prev_cursor"])
	}
	if th["has_older"] == false || next == "" || next == cur {
		next = "-"
	}
	a.mu.Lock()
	a.cursors[chat] = next
	a.mu.Unlock()
	_, msgs, _ := a.thread(th)
	emit("messages", a.id, map[string]any{"chat": chat, "msgs": msgs})
}

func (a *igAccount) sendText(chat, text, replyTo string) (string, error) {
	ctx := strconv.FormatInt(time.Now().UnixNano()>>1, 10)
	form := url.Values{
		"action": {"send_item"}, "is_x_transport_forward": {"false"}, "thread_ids": {"[" + chat + "]"}, "text": {text},
		"client_context": {ctx}, "mutation_token": {ctx}, "offline_threading_id": {ctx}, "_uuid": {a.s.UUID}, "device_id": {a.s.AndroidID},
	}
	if replyTo != "" {
		form.Set("replied_to_item_id", replyTo)
		form.Set("replied_to_client_context", replyTo)
	}
	path := "direct_v2/threads/broadcast/text/"
	if strings.Contains(text, "http://") || strings.Contains(text, "https://") {
		path = "direct_v2/threads/broadcast/link/"
		form.Set("link_text", text)
		form.Set("link_urls", `["`+firstURL(text)+`"]`)
	}
	res, _, err := a.do("POST", path, form)
	if err != nil {
		return "", err
	}
	if str(res["status"]) != "ok" {
		return "", fmt.Errorf("instagram: %s", str(res["message"]))
	}
	id := str(obj(res["payload"])["item_id"])
	now := time.Now()
	m := jMsg{ID: id, Out: true, Text: text, Time: hm(now), Date: dmy(now), TS: now.UnixMilli()}
	emit("message", a.id, map[string]any{"chat": chat, "msg": m})
	a.mu.Lock()
	a.lastIDs[chat] = id
	a.mu.Unlock()
	return id, nil
}

func firstURL(s string) string {
	for _, w := range strings.Fields(s) {
		if strings.HasPrefix(w, "http://") || strings.HasPrefix(w, "https://") {
			return w
		}
	}
	return ""
}

// sendMedia uploads a photo with rupload and broadcasts it.
func (a *igAccount) sendMedia(chat, mime, name string, data []byte, caption string) (string, error) {
	if !strings.HasPrefix(mime, "image/") {
		return "", fmt.Errorf("Instagram: only photos are supported for now")
	}
	uploadID := strconv.FormatInt(time.Now().UnixMilli(), 10)
	entity := uploadID + "_0_" + strconv.FormatInt(time.Now().UnixNano()%9999999999, 10)
	params, _ := json.Marshal(map[string]any{"upload_id": uploadID, "media_type": "1", "retry_context": `{"num_step_auto_retry":0,"num_reupload":0,"num_step_manual_retry":0}`,
		"image_compression": `{"lib_name":"moz","lib_version":"3.1.m","quality":"80"}`, "xsharing_user_ids": "[]"})
	req, _ := http.NewRequest("POST", "https://i.instagram.com/rupload_igphoto/"+entity, bytes.NewReader(data))
	req.Header.Set("User-Agent", igUA)
	req.Header.Set("X-IG-App-ID", igAppID)
	req.Header.Set("Authorization", a.s.Auth)
	req.Header.Set("X-Instagram-Rupload-Params", string(params))
	req.Header.Set("X_FB_PHOTO_WATERFALL_ID", uuid4())
	req.Header.Set("X-Entity-Type", "image/jpeg")
	req.Header.Set("Offset", "0")
	req.Header.Set("X-Entity-Name", entity)
	req.Header.Set("X-Entity-Length", strconv.Itoa(len(data)))
	req.Header.Set("Content-Type", "application/octet-stream")
	resp, err := a.http.Do(req)
	if err != nil {
		return "", err
	}
	resp.Body.Close()
	if resp.StatusCode != 200 {
		return "", fmt.Errorf("instagram upload failed (%d)", resp.StatusCode)
	}
	ctx := strconv.FormatInt(time.Now().UnixNano()>>1, 10)
	res, _, err := a.do("POST", "direct_v2/threads/broadcast/configure_photo/", url.Values{
		"action": {"send_item"}, "thread_ids": {"[" + chat + "]"}, "upload_id": {uploadID}, "allow_full_aspect_ratio": {"true"},
		"client_context": {ctx}, "mutation_token": {ctx}, "_uuid": {a.s.UUID}, "device_id": {a.s.AndroidID},
	})
	if err != nil {
		return "", err
	}
	if caption != "" {
		_, _ = a.sendText(chat, caption, "")
	}
	go func() { time.Sleep(time.Second); a.history(chat, 20) }()
	return str(obj(res["payload"])["item_id"]), nil
}

func (a *igAccount) markRead(chat string) {
	a.mu.Lock()
	item := a.lastIDs[chat]
	a.mu.Unlock()
	if item == "" {
		return
	}
	_, _, err := a.do("POST", "direct_v2/threads/"+url.PathEscape(chat)+"/items/"+url.PathEscape(item)+"/seen/", url.Values{
		"action": {"mark_seen"}, "thread_id": {chat}, "item_id": {item}, "_uuid": {a.s.UUID}, "use_unified_inbox": {"true"},
	})
	fail(a.id, "markRead", err)
}

func (a *igAccount) react(chat, msgID, emoji string) {
	ctx := strconv.FormatInt(time.Now().UnixNano()>>1, 10)
	_, _, err := a.do("POST", "direct_v2/threads/broadcast/reaction/", url.Values{
		"action": {"send_item"}, "item_type": {"reaction"}, "reaction_type": {"like"}, "reaction_status": {"created"}, "node_type": {"item"},
		"emoji": {emoji}, "item_id": {msgID}, "thread_ids": {"[" + chat + "]"}, "client_context": {ctx}, "mutation_token": {ctx}, "_uuid": {a.s.UUID},
	})
	fail(a.id, "react", err)
}

func (a *igAccount) logout() {
	_, _, _ = a.do("POST", "accounts/logout/", url.Values{"phone_id": {a.s.PhoneID}, "_uuid": {a.s.UUID}, "guid": {a.s.UUID}, "device_id": {a.s.AndroidID}})
	a.mu.Lock()
	if a.stop != nil {
		close(a.stop)
		a.stop = nil
	}
	a.mu.Unlock()
	_ = os.Remove(a.path())
	mu.Lock()
	delete(igs, a.id)
	mu.Unlock()
	state(a.id, false, "Logged out", "")
}

// InstagramSession logs in with the sessionid cookie of a web login (works when the app login says "out of date").
func InstagramSession(acc, sessionID string) (string, error) {
	a := igEnsure(acc)
	a.mu.Lock()
	defer a.mu.Unlock()
	sid, _ := url.QueryUnescape(sessionID)
	uid := strings.SplitN(sid, ":", 2)[0]
	if uid == "" || sid == "" {
		return "", fmt.Errorf("no sessionid cookie found")
	}
	tok, _ := json.Marshal(map[string]string{"ds_user_id": uid, "sessionid": sid})
	a.s.Auth = "Bearer IGT:2:" + base64.StdEncoding.EncodeToString(tok)
	a.s.UserID = uid
	res, code, err := a.do("GET", "accounts/current_user/?edit=true", nil)
	if err != nil {
		a.s.Auth = ""
		return "", err
	}
	u := obj(res["user"])
	if u == nil {
		a.s.Auth = ""
		return "", fmt.Errorf("session rejected (%d)", code)
	}
	a.s.Username = str(u["username"])
	a.save()
	state(a.id, true, "Connected", a.s.Username)
	go a.startPolling()
	return "ok", nil
}

// IGStories returns the story tray without marking anything as seen:
// [{"user":..,"pic":..,"items":[{"url":..,"type":"image|video","ts":ms}]}]
func IGStories(acc string) (string, error) {
	a := igEnsure(acc)
	if a.s.Auth == "" {
		return "[]", nil
	}
	res, code, err := a.do("GET", "feed/reels_tray/?supported_capabilities_new=[]&reason=pull_to_refresh", nil)
	if err != nil || code >= 400 || res["tray"] == nil {
		if r2, c2, e2 := a.web("GET", "feed/reels_tray/", nil); e2 == nil && c2 < 400 && r2["tray"] != nil {
			res = r2
		} else if err != nil {
			return "[]", err
		} else {
			return "[]", fmt.Errorf("instagram stories: %s", str(res["message"]))
		}
	}
	type reel struct {
		User  string        `json:"user"`
		Pic   string        `json:"pic"`
		Close bool          `json:"close"`
		Items []igStoryItem `json:"items"`
	}
	tray := arr(res["tray"])
	ids := []string{}
	byID := map[string]*reel{}
	order := []string{}
	for _, t := range tray {
		r := obj(t)
		u := obj(r["user"])
		id := str(r["id"])
		if id == "" || u == nil {
			continue
		}
		byID[id] = &reel{User: str(u["username"]), Pic: str(u["profile_pic_url"]), Close: str(r["has_besties_media"]) == "true"}
		order = append(order, id)
		if len(arr(r["items"])) == 0 && len(ids) < 30 {
			ids = append(ids, id)
		} else {
			r2 := byID[id]
			r2.Items = igStoryItems(arr(r["items"]))
		}
	}
	if len(ids) > 0 {
		q := url.Values{}
		for _, id := range ids {
			q.Add("reel_ids", id)
		}
		rm, rc, err := a.do("GET", "feed/reels_media/?"+q.Encode(), nil)
		if err != nil || rc >= 400 || rm["reels"] == nil {
			rm, _, err = a.web("GET", "feed/reels_media/?"+q.Encode(), nil)
		}
		if err == nil {
			for id, rv := range obj(rm["reels"]) {
				if r := byID[id]; r != nil {
					r.Items = igStoryItems(arr(obj(rv)["items"]))
				}
			}
		}
	}
	out := []reel{}
	for _, id := range order {
		if r := byID[id]; r != nil && len(r.Items) > 0 {
			out = append(out, *r)
		}
	}
	b, _ := json.Marshal(out)
	return string(b), nil
}

type igStoryItem struct {
	URL  string `json:"url"`
	Type string `json:"type"`
	TS   int64  `json:"ts"`
}

func igStoryItems(list []any) []igStoryItem {
	var out []igStoryItem
	for _, x := range list {
		it := obj(x)
		c := arr(obj(it["image_versions2"])["candidates"])
		if len(c) == 0 {
			continue
		}
		typ := "image"
		if num(it["media_type"]) == 2 {
			typ = "video"
		}
		out = append(out, igStoryItem{str(obj(c[0])["url"]), typ, num(it["taken_at"]) * 1000})
	}
	return out
}

// IGFeed returns one page of the home timeline (posts of people you follow, ads dropped).
// Nothing is marked as seen. {"next":"..","posts":[{id,user,pic,caption,likes,ts,media:[{url,type}]}]}
func IGFeed(acc, maxID string) (string, error) {
	a := igEnsure(acc)
	if a.s.Auth == "" {
		return `{"posts":[]}`, nil
	}
	f := url.Values{}
	f.Set("_uuid", a.s.UUID)
	f.Set("device_id", a.s.AndroidID)
	f.Set("is_pull_to_refresh", "0")
	if maxID == "" {
		f.Set("reason", "cold_start_fetch")
	} else {
		f.Set("reason", "pagination")
		f.Set("max_id", maxID)
	}
	f.Set("phone_id", a.s.PhoneID)
	f.Set("battery_level", "100")
	f.Set("is_charging", "1")
	f.Set("timezone_offset", strconv.Itoa(func() int { _, o := time.Now().Zone(); return o }()))
	f.Set("will_sound_on", "0")
	f.Set("is_async_ads_in_headload_enabled", "0")
	f.Set("is_async_ads_double_request", "0")
	f.Set("is_async_ads_rti", "0")
	res, code, err := a.do("POST", "feed/timeline/", f)
	if err != nil {
		return `{"posts":[]}`, err
	}
	if code >= 400 || str(res["message"]) == "login_required" {
		// the timeline is pickier than the inbox: retry once with the GET form before reporting
		if r2, c2, e2 := a.do("GET", "feed/timeline/?"+f.Encode(), nil); e2 == nil && c2 < 400 && r2["feed_items"] != nil {
			res, code = r2, c2
		} else if r3, c3, e3 := a.web("POST", "feed/timeline/", f); e3 == nil && c3 < 400 && r3["feed_items"] != nil {
			res, code = r3, c3
		} else if str(res["message"]) == "login_required" && a.sessionAlive() {
			return `{"posts":[]}`, fmt.Errorf("instagram feed unavailable right now (session is fine)")
		} else {
			return `{"posts":[]}`, fmt.Errorf("instagram feed: %s", str(res["message"]))
		}
	}
	type media struct {
		URL  string `json:"url"`
		Type string `json:"type"`
	}
	type post struct {
		ID       string  `json:"id"`
		User     string  `json:"user"`
		Pic      string  `json:"pic"`
		Caption  string  `json:"caption"`
		Likes    int64   `json:"likes"`
		TS       int64   `json:"ts"`
		Media    []media `json:"media"`
		Link     string  `json:"link"`
		Liker    string  `json:"liker"`
		LikerPic string  `json:"likerPic"`
		Comments int64   `json:"comments"`
	}
	one := func(m map[string]any) *media {
		if v := arr(m["video_versions"]); len(v) > 0 {
			return &media{str(obj(v[0])["url"]), "video"}
		}
		if c := arr(obj(m["image_versions2"])["candidates"]); len(c) > 0 {
			return &media{str(obj(c[0])["url"]), "image"}
		}
		return nil
	}
	var posts []post
	for _, fi := range arr(res["feed_items"]) {
		m := obj(obj(fi)["media_or_ad"])
		if m == nil || m["ad_id"] != nil || m["injected"] != nil {
			continue
		}
		u := obj(m["user"])
		p := post{ID: str(m["pk"]), User: str(u["username"]), Pic: str(u["profile_pic_url"]), Likes: num(m["like_count"]), TS: num(m["taken_at"]) * 1000}
		if p.ID == "" {
			p.ID = str(m["id"])
		}
		p.Caption = str(obj(m["caption"])["text"])
		p.Comments = num(m["comment_count"])
		if fl := arr(m["facepile_top_likers"]); len(fl) > 0 {
			p.Liker, p.LikerPic = str(obj(fl[0])["username"]), str(obj(fl[0])["profile_pic_url"])
		} else if tl := arr(m["top_likers"]); len(tl) > 0 {
			p.Liker = str(tl[0])
		}
		if code := str(m["code"]); code != "" {
			p.Link = "https://www.instagram.com/p/" + code + "/"
		}
		if cm := arr(m["carousel_media"]); len(cm) > 0 {
			for _, c := range cm {
				if x := one(obj(c)); x != nil {
					p.Media = append(p.Media, *x)
				}
			}
		} else if x := one(m); x != nil {
			p.Media = append(p.Media, *x)
		}
		if len(p.Media) > 0 && p.User != "" {
			posts = append(posts, p)
		}
	}
	b, _ := json.Marshal(map[string]any{"next": str(res["next_max_id"]), "posts": posts})
	return string(b), nil
}

// igMediaOf picks preview picture, playable video and link of a shared post / reel / story.
func igMediaOf(md map[string]any) *jMedia {
	if md == nil {
		return nil
	}
	out := jMedia{Type: "shared"}
	if c := arr(obj(md["image_versions2"])["candidates"]); len(c) > 0 {
		out.Src = str(obj(c[0])["url"])
		out.W, out.H = int(num(obj(c[0])["width"])), int(num(obj(c[0])["height"]))
	} else if cm := arr(md["carousel_media"]); len(cm) > 0 {
		if c := arr(obj(obj(cm[0])["image_versions2"])["candidates"]); len(c) > 0 {
			out.Src = str(obj(c[0])["url"])
		}
	}
	if v := arr(md["video_versions"]); len(v) > 0 {
		out.Video = str(obj(v[0])["url"])
	}
	who := str(obj(md["user"])["username"])
	cap := str(obj(md["caption"])["text"])
	out.Dur = strings.TrimSpace(strings.Trim(who+" · "+cap, " ·"))
	if code := str(md["code"]); code != "" {
		kind := "p"
		if num(md["media_type"]) == 2 || str(md["product_type"]) == "clips" {
			kind = "reel"
		}
		out.URL = "https://www.instagram.com/" + kind + "/" + code + "/"
	}
	if out.Src == "" && out.Video == "" {
		return nil
	}
	return &out
}

// igShared reads every flavour of "shared a post" (clip, media_share, story/reel share, the newer xma_* cards).
func igShared(it map[string]any) *jMedia {
	if cl := obj(obj(it["clip"])["clip"]); cl != nil {
		return igMediaOf(cl)
	}
	if ms := obj(it["media_share"]); ms != nil {
		return igMediaOf(ms)
	}
	for _, k := range []string{"story_share", "reel_share", "felix_share"} {
		if x := obj(it[k]); x != nil {
			if md := obj(x["media"]); md != nil {
				return igMediaOf(md)
			}
			if vd := obj(x["video"]); vd != nil {
				return igMediaOf(vd)
			}
		}
	}
	for _, k := range []string{"xma_media_share", "xma_clip", "xma_reel_share", "xma_story_share", "generic_xma"} {
		for _, x := range arr(it[k]) {
			xm := obj(x)
			out := jMedia{Type: "shared"}
			out.Src = str(xm["preview_url"])
			if out.Src == "" {
				out.Src = str(obj(xm["preview_url_info"])["url"])
			}
			if out.Src == "" {
				out.Src = str(xm["header_icon_url"])
			}
			out.URL = str(xm["target_url"])
			out.Video = str(xm["playable_url"])
			out.Dur = strings.TrimSpace(strings.Trim(str(xm["header_title_text"])+" · "+str(xm["title_text"]), " ·"))
			if out.Src != "" || out.URL != "" {
				return &out
			}
		}
	}
	return nil
}
