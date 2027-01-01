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
	"regexp"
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
	igUADefault = "Instagram 460.0.0.45.74 Android (34/14; 425dpi; 1080x2340; samsung; SM-S911B; dm1q; qcom; en_US; 386614099)"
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
	handles map[string]string // one-to-one thread -> the other's username, which stories and notes go by
	cursors map[string]string // oldest message of a page -> where the page before it begins
	id      string
	mu      sync.Mutex
	s       igSession
	http    *http.Client
	keyID   int
	pubKey  string
	stop    chan struct{}
	kick    chan struct{} // asks at once instead of waiting for the next turn
	lastIDs map[string]string
	viewer  string
	every   time.Duration
	backoff time.Duration     // extra wait after Instagram throttles us
	hdPic   map[string]string // pk -> high-res profile picture
	hdOf    map[string]string // user -> file name of the picture that hdPic belongs to
	pics    map[string]string // chat -> file name of its picture
	hdSeen  map[string]bool
	other   map[string]string // thread with one person -> that person
}

var igs = map[string]*igAccount{}

func igEnsure(acc string) *igAccount {
	mu.Lock()
	defer mu.Unlock()
	if a, ok := igs[acc]; ok {
		return a
	}
	a := &igAccount{id: acc, http: &http.Client{Timeout: 30 * time.Second}, lastIDs: map[string]string{}, every: 25 * time.Second, kick: make(chan struct{}, 1)}
	a.load()
	igs[acc] = a
	return a
}

func (a *igAccount) path() string { return filepath.Join(dataDir, "ig_"+safe(a.id)+".json") }
func (a *igAccount) load() {
	if b, err := readSealed(a.path()); err == nil {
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
	_ = writeSealed(a.path(), b)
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
func (a *igAccount) do(method, path string, form url.Values, extra ...string) (map[string]any, int, error) {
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
	// further headers, as name and value in turn
	for i := 0; i+1 < len(extra); i += 2 {
		h.Set(extra[i], extra[i+1])
	}
	resp, err := a.http.Do(req)
	if err != nil {
		return nil, 0, err
	}
	defer resp.Body.Close()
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
	a, d := igEnsure(acc), time.Duration(seconds)*time.Second
	a.mu.Lock()
	sooner := d < a.every
	a.every = d
	a.mu.Unlock()
	if sooner {
		select {
		case a.kick <- struct{}{}:
		default:
		}
	}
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
		a.mu.Lock()
		every := a.every
		a.mu.Unlock()
		wait := time.After(every + a.backoff)
		kick := a.kick
		if a.backoff > 0 { // Instagram asked us to slow down
			kick = nil
		}
		select {
		case <-stop:
			return
		case <-kick:
		case <-wait:
		}
		if g := netGate(); g != nil {
			select {
			case <-stop:
				return
			case <-g:
			}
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
	if v := str(res["viewer"]); v != "" {
		a.viewer = v
	}
	inbox := obj(res["inbox"])
	var chats []jChat
	var hdJobs [][3]string
	for _, t := range arr(inbox["threads"]) {
		th := obj(t)
		c, msgs, changed := a.thread(th)
		chats = append(chats, c)
		if us := arr(th["users"]); first && th["is_group"] != true && len(us) == 1 {
			hdJobs = append(hdJobs, [3]string{str(obj(us[0])["pk"]), c.ID, ""})
		}
		// a new profile picture has another file name; the rest of the address changes all the time
		if a.newPic(c.ID, c.Avatar) && !first && !changed {
			emit("avatar", a.id, map[string]any{"chat": c.ID, "url": c.Avatar})
		}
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
		byID := map[string]jChat{}
		for _, c := range chats {
			byID[c.ID] = c
		}
		go a.fetchHD(hdJobs, byID)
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
	if len(users) == 1 {
		if h := str(obj(users[0])["username"]); h != "" {
			a.mu.Lock()
			if a.handles == nil {
				a.handles = map[string]string{}
			}
			a.handles[id] = h
			a.mu.Unlock()
		}
	}
	group := th["is_group"] == true
	if !group && len(users) == 1 {
		a.mu.Lock()
		pk := str(obj(users[0])["pk"])
		// the large one belongs to an older picture: ask for it again
		if a.hdOf == nil {
			a.hdOf = map[string]string{}
		}
		if f := picName(avatar); a.hdOf[pk] != f {
			if a.hdOf[pk] != "" {
				delete(a.hdPic, pk)
				delete(a.hdSeen, pk)
			}
			a.hdOf[pk] = f
		}
		if hd := a.hdPic[pk]; hd != "" {
			avatar = hd
		}
		a.mu.Unlock()
	}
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
		e, by := str(obj(r)["emoji"]), str(obj(r)["sender_id"])
		if e == "" {
			continue
		}
		m.React += e
		one := jReact{E: e, M: by != "" && by == a.s.UserID}
		if group && !one.M {
			one.W = names[by]
		}
		m.Reacts = append(m.Reacts, one)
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
			m.Text = "View once"
			if vm := str(obj(it["visual_media"])["view_mode"]); vm == "replayable" {
				m.Text = "View once (replayable)"
			}
		}
		if md == nil {
			m.Text = "Photo (view once)"
			break
		}
		if c := arr(obj(md["image_versions2"])["candidates"]); len(c) > 0 {
			cc := obj(c[0])
			typ := "image"
			src := str(cc["url"])
			if num(md["media_type"]) == 2 {
				typ = "video"
				if v := arr(md["video_versions"]); len(v) > 0 {
					src += "#v=" + str(obj(v[0])["url"])
				}
			}
			m.Media = []jMedia{{Type: typ, Src: src, W: int(num(cc["width"])), H: int(num(cc["height"]))}}
		}
	case "voice_media":
		au := obj(obj(obj(it["voice_media"])["media"])["audio"])
		m.Media = []jMedia{{Type: "audio", Src: str(au["audio_src"]), Dur: durStr(int(num(au["duration"]) / 1000))}}
	case "animated_media":
		im := obj(obj(obj(it["animated_media"])["images"])["fixed_height"])
		m.Media = []jMedia{{Type: "sticker", Src: str(im["url"])}}
	case "clip", "media_share", "xma_media_share", "story_share", "reel_share", "xma_clip", "felix_share", "xma_reel_share", "xma_story_share":
		m.Text = "Shared a post"
		typ := str(it["item_type"])
		var md map[string]any
		switch typ {
		case "clip":
			md = obj(obj(it["clip"])["clip"])
		case "media_share":
			md = obj(it["media_share"])
		case "felix_share":
			md = obj(obj(it["felix_share"])["video"])
		case "reel_share":
			md = obj(obj(it["reel_share"])["media"])
			if t := str(obj(it["reel_share"])["text"]); t != "" {
				m.Text = t
			}
		case "story_share":
			ss := obj(it["story_share"])
			md = obj(ss["media"])
			if md == nil {
				if t := str(ss["message"]); t != "" {
					m.Text = t
				} else if t := str(ss["text"]); t != "" {
					m.Text = t
				}
			}
		}
		if md != nil {
			ms := a.sharedMedias(md)
			hasVid := false
			for _, x := range ms {
				if strings.Contains(x.Src, "#v=") {
					hasVid = true
				}
			}
			isVideo := num(md["media_type"]) == 2 || str(md["product_type"]) == "clips" || typ == "clip" || typ == "felix_share" || typ == "xma_clip"
			if len(ms) == 0 || (isVideo && !hasVid) {
				// the thread item often carries only the media id: look the post up
				if id := str(md["id"]); id != "" {
					if res, code, err := a.do("GET", "media/"+id+"/info/", nil); err == nil && code < 400 {
						if its := arr(res["items"]); len(its) > 0 {
							full := obj(its[0])
							if fm := a.sharedMedias(full); len(fm) > 0 {
								ms = fm
							}
							if cap := obj(full["caption"]); cap != nil && str(cap["text"]) != "" && md["caption"] == nil {
								md["caption"] = cap
							}
							if md["user"] == nil {
								md["user"] = full["user"]
							}
						}
					}
				}
			}
			m.Media = ms
			if cap := obj(md["caption"]); cap != nil && str(cap["text"]) != "" {
				m.Text = str(cap["text"])
			} else if len(m.Media) > 0 || len(ms) > 0 {
				m.Text = ""
			} else if u := str(obj(md["user"])["username"]); u != "" {
				m.Text = "@" + u
			}
		} else if x := arr(it[typ]); len(x) > 0 { // xma_* shares arrive as a list of cards
			card := obj(x[0])
			th := str(card["preview_url"])
			vid := str(card["playable_url"])
			if vid == "" {
				vid = str(card["video_url"])
			}
			if th != "" {
				if vid != "" {
					th += "#v=" + vid
					m.Media = []jMedia{{Type: "video", Src: th}}
				} else {
					m.Media = []jMedia{{Type: "image", Src: th}}
				}
			}
			// no playable url on the card: resolve the post/reel from the link's shortcode
			if vid == "" {
				link := str(card["target_url"])
				if link == "" {
					link = str(card["action_url"])
				}
				if mm := igShortRe.FindStringSubmatch(link); mm != nil {
					if id := igShortToID(mm[2]); id != "" {
						if res, code, err := a.do("GET", "media/"+id+"/info/", nil); err == nil && code < 400 {
							if its := arr(res["items"]); len(its) > 0 {
								full := obj(its[0])
								if fm := a.sharedMedias(full); len(fm) > 0 {
									m.Media = fm
								}
								if cap := obj(full["caption"]); cap != nil && str(cap["text"]) != "" {
									m.Text = str(cap["text"])
								}
							}
						}
					}
				}
			}
			if m.Text == "Shared a post" || m.Text == "" {
				if t := str(card["title_text"]); t != "" && len(m.Media) == 0 {
					m.Text = t
				} else if t := str(card["header_title_text"]); t != "" && len(m.Media) == 0 {
					m.Text = t
				} else if len(m.Media) > 0 {
					m.Text = ""
				}
			}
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
	// a pasted/linked post or reel: fetch the post itself instead of showing the bare link
	if len(m.Media) == 0 && m.Text != "" && len(m.Text) < 400 {
		if mm := igShortRe.FindStringSubmatch(m.Text); mm != nil {
			if ms, cap := a.resolveShort(mm[2]); len(ms) > 0 {
				m.Media = ms
				if strings.TrimSpace(strings.Replace(m.Text, mm[0], "", 1)) == "" || strings.HasPrefix(strings.TrimSpace(m.Text), "http") {
					m.Text = cap
				}
			}
		}
	}
	if r := obj(it["replied_to_message"]); r != nil {
		m.QID, m.Quote = str(r["item_id"]), str(r["text"])
		m.Me = !m.Out && str(r["user_id"]) == a.s.UserID
	}
	if !m.Out && a.s.Username != "" && namesUser(m.Text, a.s.Username) {
		m.Me = true
	}
	if m.Text == "" && len(m.Media) == 0 {
		return m, false
	}
	return m, true
}

// resolveShort loads a post/reel by its shortcode: all media (carousel slides, video with mp4) and the caption.
func (a *igAccount) resolveShort(code string) ([]jMedia, string) {
	id := igShortToID(code)
	if id == "" {
		return nil, ""
	}
	res, st, err := a.do("GET", "media/"+id+"/info/", nil)
	if err != nil || st >= 400 {
		return nil, ""
	}
	its := arr(res["items"])
	if len(its) == 0 {
		return nil, ""
	}
	full := obj(its[0])
	cap := ""
	if c := obj(full["caption"]); c != nil {
		cap = str(c["text"])
	}
	return a.sharedMedias(full), cap
}

func (a *igAccount) history(chat string, limit int) {
	res, _, err := a.do("GET", "direct_v2/threads/"+url.PathEscape(chat)+"/?visual_message_return_type=unseen&direction=older&limit="+strconv.Itoa(max(limit, 20)), nil)
	if err != nil {
		fail(a.id, "history", err)
		return
	}
	th := obj(res["thread"])
	_, msgs, _ := a.thread(th)
	if next := str(th["oldest_cursor"]); next != "" && len(msgs) > 0 {
		a.mu.Lock()
		if a.cursors == nil {
			a.cursors = map[string]string{}
		}
		a.cursors[msgs[0].ID] = next
		a.mu.Unlock()
	}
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
	m := jMsg{ID: id, Out: true, Text: text, QID: replyTo, Time: hm(now), Date: dmy(now), TS: now.UnixMilli()}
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
	mime = strings.TrimPrefix(mime, "doc:")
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
	res, _, err := a.do("GET", "feed/reels_tray/?supported_capabilities_new=[]&reason=pull_to_refresh", nil)
	if err != nil {
		return "[]", err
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
		if rm, _, err := a.do("GET", "feed/reels_media/?"+q.Encode(), nil); err == nil {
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
	ID   string `json:"id"`
	Post string `json:"post"` // id of the post/reel shared into the story, "" for none
	// Media is the full id ("item_owner") a like needs
	Media string `json:"media"`
	Liked bool   `json:"liked"`
	// Asks are the polls and questions on it
	Asks []igAsk `json:"asks,omitempty"`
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
		u := str(obj(c[0])["url"])
		if v := arr(it["video_versions"]); typ == "video" && len(v) > 0 {
			u += "#v=" + str(obj(v[0])["url"])
		}
		post := ""
		if f := arr(it["story_feed_media"]); len(f) > 0 {
			o := obj(f[0])
			for _, k := range []string{"media_id", "media_pk", "pk"} {
				if post = str(o[k]); post != "" {
					break
				}
			}
		}
		out = append(out, igStoryItem{u, typ, num(it["taken_at"]) * 1000, str(it["pk"]), post, str(it["id"]), igYes(it["has_liked"]), igAsksOf(it)})
	}
	return out
}

type igPostMedia struct {
	URL  string `json:"url"`
	Type string `json:"type"`
}

type igPost struct {
	ID      string        `json:"id"`
	User    string        `json:"user"`
	Pic     string        `json:"pic"`
	Caption string        `json:"caption"`
	Likes   int64         `json:"likes"`
	Liked   bool          `json:"liked"`
	Suggest bool          `json:"suggested"`
	TS      int64         `json:"ts"`
	Media   []igPostMedia `json:"media"`
	Link    string        `json:"link"`
	Quiet   bool          `json:"quiet"` // nobody can comment
}

// igPostOf maps a post of any Instagram list; false when there is nothing to show.
func igPostOf(m map[string]any) (igPost, bool) {
	one := func(m map[string]any) *igPostMedia {
		if v := arr(m["video_versions"]); len(v) > 0 {
			th := ""
			if c := arr(obj(m["image_versions2"])["candidates"]); len(c) > 0 {
				th = str(obj(c[0])["url"])
			}
			return &igPostMedia{th + "#v=" + str(obj(v[0])["url"]), "video"}
		}
		if c := arr(obj(m["image_versions2"])["candidates"]); len(c) > 0 {
			return &igPostMedia{str(obj(c[0])["url"]), "image"}
		}
		return nil
	}
	u := obj(m["user"])
	p := igPost{ID: str(m["pk"]), User: str(u["username"]), Pic: str(u["profile_pic_url"]), Likes: num(m["like_count"]), TS: num(m["taken_at"]) * 1000}
	if p.ID == "" {
		p.ID = str(m["id"])
	}
	// a post whose owner hides the count comes with a made-up 3: -1 stands for "not told"
	if p.Likes <= 3 && (igYes(m["like_and_view_counts_disabled"]) || (p.Likes == 3 && (num(m["comment_count"]) > 20 || num(m["play_count"]) > 1000 || num(m["ig_play_count"]) > 1000))) {
		p.Likes = -1
	}
	p.Liked = igYes(m["has_liked"])
	p.Quiet = igYes(m["comments_disabled"])
	if fs := obj(u["friendship_status"]); fs != nil && fs["following"] != nil {
		p.Suggest = !igYes(fs["following"])
	}
	p.Caption = str(obj(m["caption"])["text"])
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
	return p, len(p.Media) > 0 && p.User != ""
}

// igPerson is one account in a search or on its profile page.
type igPerson struct {
	ID        string   `json:"id"`
	User      string   `json:"user"`
	Name      string   `json:"name"`
	Pic       string   `json:"pic"`
	Private   bool     `json:"private"`
	Verified  bool     `json:"verified"`
	Following bool     `json:"following"`
	Requested bool     `json:"requested"`
	FollowsMe bool     `json:"followsMe"`
	Close     bool     `json:"close"`
	Blocked   bool     `json:"blocked"`
	Hidden    bool     `json:"hidden"`
	Bio       string   `json:"bio"`
	Link      string   `json:"link"`
	Links     []igLink `json:"links,omitempty"`
	Posts     int64    `json:"posts"`
	Followers int64    `json:"followers"`
	Follows   int64    `json:"follows"`
	Known     []string `json:"known,omitempty"`
	KnownPics []string `json:"knownPics,omitempty"`
	KnownN    int64    `json:"knownN,omitempty"`
	KnownText string   `json:"knownText,omitempty"`
}

func igYes(v any) bool { return str(v) == "true" }

func igPersonOf(u map[string]any) igPerson {
	id := str(u["pk"])
	if id == "" {
		id = str(u["id"])
	}
	p := igPerson{ID: id, User: str(u["username"]), Name: str(u["full_name"]), Pic: str(u["profile_pic_url"]), Private: igYes(u["is_private"]), Verified: igYes(u["is_verified"]),
		Bio: str(u["biography"]), Link: str(u["external_url"]), Links: igLinksOf(u), Posts: num(u["media_count"]), Followers: num(u["follower_count"]), Follows: num(u["following_count"])}
	if hd := str(obj(u["hd_profile_pic_url_info"])["url"]); hd != "" {
		p.Pic = hd
	}
	p.friendship(obj(u["friendship_status"]))
	return p
}

func (p *igPerson) friendship(f map[string]any) {
	if f == nil {
		return
	}
	p.Following, p.Requested, p.FollowsMe = igYes(f["following"]), igYes(f["outgoing_request"]), igYes(f["followed_by"])
	p.Close, p.Blocked, p.Hidden = igYes(f["is_bestie"]), igYes(f["blocking"]), igYes(f["is_blocking_reel"])
}

func (a *igAccount) ask(method, path string, form url.Values) (map[string]any, error) {
	if a.s.Auth == "" {
		return nil, fmt.Errorf("instagram: not signed in")
	}
	res, code, err := a.do(method, path, form)
	if err != nil {
		return nil, err
	}
	if code >= 400 || str(res["status"]) == "fail" {
		m := str(res["message"])
		if m == "" {
			m = strconv.Itoa(code)
		}
		return nil, fmt.Errorf("instagram: %s", m)
	}
	return res, nil
}

// IGSearch finds accounts by name; each says whether the user follows it.
func IGSearch(acc, query string) (string, error) {
	a := igEnsure(acc)
	res, err := a.ask("GET", "users/search/?"+url.Values{"q": {query}, "count": {"30"}, "search_surface": {"user_search_page"}}.Encode(), nil)
	if err != nil {
		return "[]", err
	}
	out := []igPerson{}
	ids := []string{}
	for _, x := range arr(res["users"]) {
		if p := igPersonOf(obj(x)); p.User != "" {
			out = append(out, p)
			ids = append(ids, p.ID)
		}
	}
	if len(ids) > 0 {
		if fr, err := a.ask("POST", "friendships/show_many/", url.Values{"user_ids": {strings.Join(ids, ",")}, "_uuid": {a.s.UUID}}); err == nil {
			st := obj(fr["friendship_statuses"])
			for i := range out {
				if f := obj(st[out[i].ID]); f != nil {
					out[i].friendship(f)
				}
			}
		}
	}
	b, _ := json.Marshal(out)
	return string(b), nil
}

// IGProfile returns an account's page and its running stories, without marking anything as seen:
// {"person":{..},"story":{"user","pic","close","items":[..]}}
func IGProfile(acc, username string) (string, error) {
	a := igEnsure(acc)
	res, err := a.ask("GET", "users/"+url.PathEscape(username)+"/usernameinfo/", nil)
	if err != nil {
		return "{}", err
	}
	u := obj(res["user"])
	if u == nil {
		return "{}", fmt.Errorf("instagram: account not found")
	}
	p := igPersonOf(u)
	p.common(u)
	if p.KnownN == 0 && p.KnownText == "" && p.ID != a.s.UserID {
		// some answers leave it out: the page by number carries it
		if more, err := a.ask("GET", "users/"+p.ID+"/info/?from_module=self_profile", nil); err == nil {
			p.common(obj(more["user"]))
		}
	}
	if f, err := a.ask("GET", "friendships/show/"+p.ID+"/", nil); err == nil {
		p.friendship(f)
	}
	out := map[string]any{"person": p}
	if st, err := a.ask("GET", "feed/user/"+p.ID+"/story/", nil); err == nil {
		if items := igStoryItems(arr(obj(st["reel"])["items"])); len(items) > 0 {
			out["story"] = map[string]any{"user": p.User, "pic": p.Pic, "close": igYes(obj(st["reel"])["has_besties_media"]), "items": items}
		}
	}
	b, _ := json.Marshal(out)
	return string(b), nil
}

// IGUserPosts returns one page of an account's posts, in the shape of IGFeed.
func IGUserPosts(acc, userID, maxID string) (string, error) {
	a := igEnsure(acc)
	q := url.Values{"count": {"24"}}
	if maxID != "" {
		q.Set("max_id", maxID)
	}
	res, err := a.ask("GET", "feed/user/"+url.PathEscape(userID)+"/?"+q.Encode(), nil)
	if err != nil {
		return `{"posts":[]}`, err
	}
	posts := []igPost{}
	for _, x := range arr(res["items"]) {
		if p, ok := igPostOf(obj(x)); ok {
			posts = append(posts, p)
		}
	}
	next := ""
	if igYes(res["more_available"]) {
		next = str(res["next_max_id"])
	}
	b, _ := json.Marshal(map[string]any{"next": next, "posts": posts})
	return string(b), nil
}

// IGStoryLike likes a story item, or takes the like back. mediaID is "<item>_<owner>".
func IGStoryLike(acc, mediaID string, on bool) error {
	a := igEnsure(acc)
	verb := "send"
	if !on {
		verb = "unsend"
	}
	_, err := a.ask("POST", "story_interactions/"+verb+"_story_like/", signed(map[string]any{
		"media_id": mediaID, "_uid": a.s.UserID, "_uuid": a.s.UUID, "device_id": a.s.AndroidID, "radio_type": "wifi-none",
		"container_module": "reel_feed_timeline", "tray_session_id": uuid4(), "viewer_session_id": uuid4(),
	}))
	return err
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
	res, code, err := a.do("POST", "feed/timeline/", f)
	if err != nil {
		return `{"posts":[]}`, err
	}
	if code >= 400 {
		return `{"posts":[]}`, fmt.Errorf("instagram feed: %s", str(res["message"]))
	}
	posts := []igPost{}
	for _, fi := range arr(res["feed_items"]) {
		m := obj(obj(fi)["media_or_ad"])
		if m == nil || m["ad_id"] != nil || m["injected"] != nil {
			continue
		}
		if p, ok := igPostOf(m); ok {
			posts = append(posts, p)
		}
	}
	b, _ := json.Marshal(map[string]any{"next": str(res["next_max_id"]), "posts": posts})
	return string(b), nil
}

// IGMedia looks up one post or reel (for example one shared into a story):
// {"user":..,"caption":..,"link":..,"media":[{url,type}]}
func IGMedia(acc, id string) (string, error) {
	a := igEnsure(acc)
	res, code, err := a.do("GET", "media/"+url.PathEscape(id)+"/info/", nil)
	if err != nil {
		return "{}", err
	}
	its := arr(res["items"])
	if code >= 400 || len(its) == 0 {
		return "{}", fmt.Errorf("instagram: post is not available")
	}
	m := obj(its[0])
	post, _ := igPostOf(m)
	media := []map[string]string{}
	for _, x := range a.sharedMedias(m) {
		media = append(media, map[string]string{"url": x.Src, "type": x.Type})
	}
	link := ""
	if c := str(m["code"]); c != "" {
		link = "https://www.instagram.com/p/" + c + "/"
	}
	b, _ := json.Marshal(map[string]any{"user": str(obj(m["user"])["username"]), "caption": str(obj(m["caption"])["text"]), "link": link, "media": media, "post": post})
	return string(b), nil
}

// sharedMedias returns every slide of a carousel post, or the single image/video.
func (a *igAccount) sharedMedias(md map[string]any) []jMedia {
	var out []jMedia
	if cm := arr(md["carousel_media"]); len(cm) > 0 {
		for _, c := range cm {
			if mm := igSharedMedia(obj(c)); mm != nil {
				out = append(out, *mm)
			}
		}
		if len(out) > 0 {
			return out
		}
	}
	if mm := igSharedMedia(md); mm != nil {
		out = append(out, *mm)
	}
	return out
}

// igSharedMedia maps a shared post/reel to chat media: best image, plus the mp4 when it is a video (src "thumb#v=mp4").
func igSharedMedia(md map[string]any) *jMedia {
	var thumb string
	if c := arr(obj(md["image_versions2"])["candidates"]); len(c) > 0 {
		thumb = str(obj(c[0])["url"])
	} else if cm := arr(md["carousel_media"]); len(cm) > 0 {
		if c := arr(obj(obj(cm[0])["image_versions2"])["candidates"]); len(c) > 0 {
			thumb = str(obj(c[0])["url"])
		}
	}
	if v := arr(md["video_versions"]); len(v) > 0 {
		if thumb == "" {
			return &jMedia{Type: "video", Src: "#v=" + str(obj(v[0])["url"])}
		}
		return &jMedia{Type: "video", Src: thumb + "#v=" + str(obj(v[0])["url"])}
	}
	if thumb == "" {
		return nil
	}
	return &jMedia{Type: "image", Src: thumb}
}

// fetchHD swaps the 150px thumbnails for the full-size profile pictures, slowly (one lookup every ~1.5s, 30 at most).
// picName is the part of a picture's address that stays the same as long as the picture does.
func picName(url string) string {
	url, _, _ = strings.Cut(url, "?")
	return url[strings.LastIndexByte(url, '/')+1:]
}

// newPic remembers the picture of a chat and tells whether it is another one than last time.
func (a *igAccount) newPic(chat, url string) bool {
	a.mu.Lock()
	defer a.mu.Unlock()
	if a.pics == nil {
		a.pics = map[string]string{}
	}
	f := picName(url)
	old, had := a.pics[chat]
	a.pics[chat] = f
	return had && old != f && f != ""
}

func (a *igAccount) fetchHD(jobs [][3]string, chats map[string]jChat) {
	n := 0
	for _, j := range jobs {
		if n >= 30 {
			return
		}
		pk, cid := j[0], j[1]
		a.mu.Lock()
		if a.hdSeen == nil {
			a.hdSeen = map[string]bool{}
			a.hdPic = map[string]string{}
		}
		seen := a.hdSeen[pk]
		a.hdSeen[pk] = true
		a.mu.Unlock()
		if seen || pk == "" {
			continue
		}
		n++
		time.Sleep(1500 * time.Millisecond)
		res, code, err := a.do("GET", "users/"+pk+"/info/", nil)
		if err != nil || code >= 400 {
			continue
		}
		u := obj(obj(res["user"])["hd_profile_pic_url_info"])
		if url := str(u["url"]); url != "" {
			a.mu.Lock()
			a.hdPic[pk] = url
			a.mu.Unlock()
			c := chats[cid]
			c.Avatar = url
			emit("chat", a.id, map[string]any{"chat": c})
		}
	}
}

var igShortRe = regexp.MustCompile(`instagram\.com/(p|reel|reels|tv)/([A-Za-z0-9_-]+)`)

// igShortToID converts an Instagram shortcode to its numeric media id.
func igShortToID(code string) string {
	const alpha = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
	var id uint64
	for _, c := range code {
		i := strings.IndexRune(alpha, c)
		if i < 0 {
			return ""
		}
		id = id*64 + uint64(i)
	}
	return strconv.FormatUint(id, 10)
}

// IgHandles tells which username stands behind each one-to-one thread seen so far, as JSON.
func IgHandles(acc string) string {
	a := igEnsure(acc)
	a.mu.Lock()
	defer a.mu.Unlock()
	b, _ := json.Marshal(a.handles)
	return string(b)
}
