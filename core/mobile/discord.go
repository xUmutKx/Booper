package mobile

// Discord with the user's own account: private chats and groups come in by themselves, channels of servers once
// they were opened here. The account is signed in on Discord's own page; only the resulting session is kept, on this device.

import (
	"bytes"
	"compress/zlib"
	"context"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"math/rand"
	"mime/multipart"
	"net/http"
	"net/textproto"
	"net/url"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/coder/websocket"
)

const dcAPI = "https://discord.com/api/v9/"

type dcUser struct {
	ID     string `json:"id"`
	Name   string `json:"username"`
	Global string `json:"global_name"`
	Avatar string `json:"avatar"`
	Bot    bool   `json:"bot"`
}

func (u dcUser) title() string {
	if u.Global != "" {
		return u.Global
	}
	return u.Name
}

type dcOverwrite struct {
	ID    string `json:"id"`
	Allow string `json:"allow"`
	Deny  string `json:"deny"`
}

type dcChannel struct {
	ID         string        `json:"id"`
	Type       int           `json:"type"` // 0 text, 1 private, 2 voice, 3 group, 4 category, 5 news
	Name       string        `json:"name"`
	Icon       string        `json:"icon"`
	Last       string        `json:"last_message_id"`
	Recipients []dcUser      `json:"recipients"`
	People     []string      `json:"recipient_ids"`
	Guild      string        `json:"guild_id"`
	Parent     string        `json:"parent_id"`
	Pos        int           `json:"position"`
	Over       []dcOverwrite `json:"permission_overwrites"`
}

type dcRole struct {
	ID    string `json:"id"`
	Name  string `json:"name"`
	Perms string `json:"permissions"`
}

type dcGuild struct {
	ID       string      `json:"id"`
	Name     string      `json:"name"`
	Icon     string      `json:"icon"`
	Owner    string      `json:"owner_id"`
	Channels []dcChannel `json:"channels"`
	Roles    []dcRole    `json:"roles"`
	Gone     bool        `json:"unavailable"`
	mine     []string    // own roles
}

type dcAttachment struct {
	ID       string  `json:"id"`
	Name     string  `json:"filename"`
	Size     int64   `json:"size"`
	URL      string  `json:"url"`
	Proxy    string  `json:"proxy_url"`
	Type     string  `json:"content_type"`
	W        int     `json:"width"`
	H        int     `json:"height"`
	Duration float64 `json:"duration_secs"`
}

type dcSticker struct {
	ID     string `json:"id"`
	Name   string `json:"name"`
	Format int    `json:"format_type"`
}

type dcMessage struct {
	ID        string          `json:"id"`
	Channel   string          `json:"channel_id"`
	Guild     string          `json:"guild_id"`
	Author    dcUser          `json:"author"`
	Text      *string         `json:"content"`
	At        time.Time       `json:"timestamp"`
	Edited    *time.Time      `json:"edited_timestamp"`
	Type      int             `json:"type"`
	Files     []dcAttachment  `json:"attachments"`
	Stickers  []dcSticker     `json:"sticker_items"`
	Mentions  []dcUser        `json:"mentions"`
	Roles     []string        `json:"mention_roles"`
	Everyone  bool            `json:"mention_everyone"`
	Reference *dcReference    `json:"message_reference"`
	Replied   *dcMessage      `json:"referenced_message"`
	Snapshots []dcSnapshot    `json:"message_snapshots"`
	Reactions []dcReaction    `json:"reactions"`
	Embeds    []dcEmbed       `json:"embeds"`
	Poll      *dcPoll         `json:"poll"`
	Call      json.RawMessage `json:"call"`
}

type dcReference struct {
	ID   string `json:"message_id"`
	Type int    `json:"type"`
}

type dcSnapshot struct {
	Message dcMessage `json:"message"`
}

type dcEmoji struct {
	ID   string `json:"id"`
	Name string `json:"name"`
}

func (e dcEmoji) text() string {
	if e.ID != "" {
		return ":" + e.Name + ":"
	}
	return e.Name
}

type dcReaction struct {
	Count int     `json:"count"`
	Me    bool    `json:"me"`
	Emoji dcEmoji `json:"emoji"`
}

type dcEmbed struct {
	Title string `json:"title"`
	Text  string `json:"description"`
}

type dcPoll struct {
	Question struct {
		Text string `json:"text"`
	} `json:"question"`
	Answers []struct {
		Media struct {
			Text string `json:"text"`
		} `json:"poll_media"`
	} `json:"answers"`
}

// dcSession is what is kept on the device.
type dcSession struct {
	Token string            `json:"token"`
	UA    string            `json:"ua"`
	Self  dcUser            `json:"self"`
	Open  map[string]string `json:"open"` // channels of servers that were opened here: channel -> server
}

type dcAccount struct {
	id string
	mu sync.Mutex
	s  dcSession

	stop    context.CancelFunc
	ws      *websocket.Conn
	seq     int64
	session string
	resume  string

	chans   map[string]*dcChannel
	guilds  map[string]*dcGuild
	users   map[string]dcUser
	friends map[string]string // user -> own nickname for them
	private map[string]string // user -> private chat
	muted   map[string]bool
	online  map[string]bool
	seen    map[string]int64  // user -> when they went offline
	mine    map[string]string // message -> own reaction
	urls    map[string]string // media file name -> address
	pics    map[string]bool
}

var dcs = map[string]*dcAccount{}

func dcEnsure(acc string) *dcAccount {
	mu.Lock()
	defer mu.Unlock()
	if a, ok := dcs[acc]; ok {
		return a
	}
	a := &dcAccount{id: acc}
	a.clear()
	if b, err := readSealed(a.path()); err == nil {
		_ = json.Unmarshal(b, &a.s)
	}
	if a.s.Open == nil {
		a.s.Open = map[string]string{}
	}
	dcs[acc] = a
	return a
}

func (a *dcAccount) clear() {
	a.chans, a.guilds, a.users = map[string]*dcChannel{}, map[string]*dcGuild{}, map[string]dcUser{}
	a.friends, a.private = map[string]string{}, map[string]string{}
	a.muted, a.online, a.seen = map[string]bool{}, map[string]bool{}, map[string]int64{}
	a.mine, a.urls, a.pics = map[string]string{}, map[string]string{}, map[string]bool{}
}

func (a *dcAccount) path() string { return filepath.Join(dataDir, "dc_"+safe(a.id)+".json") }

// save is called with the lock held.
func (a *dcAccount) save() {
	if b, err := json.Marshal(a.s); err == nil {
		_ = writeSealed(a.path(), b)
	}
}

// ---- requests ----

func (a *dcAccount) agent() string {
	if a.s.UA != "" {
		return a.s.UA
	}
	return "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36"
}

// props describes the browser the account was signed in with.
func (a *dcAccount) props() map[string]any {
	ua := a.agent()
	sys := "Android"
	if strings.Contains(ua, "Windows") {
		sys = "Windows"
	}
	ver := ""
	if _, r, ok := strings.Cut(ua, "Chrome/"); ok {
		ver, _, _ = strings.Cut(r, " ")
	}
	return map[string]any{"os": sys, "browser": "Chrome", "device": "", "system_locale": "en-US", "browser_user_agent": ua,
		"browser_version": ver, "os_version": "", "release_channel": "stable"}
}

type dcError struct {
	code int
	text string
}

func (e *dcError) Error() string { return e.text }

func (a *dcAccount) call(ctx context.Context, method, path, mime string, body []byte, out any) error {
	a.mu.Lock()
	token := a.s.Token
	a.mu.Unlock()
	if token == "" {
		return errors.New("Login required")
	}
	return a.callAs(ctx, token, method, path, mime, body, out)
}

func (a *dcAccount) callAs(ctx context.Context, token, method, path, mime string, body []byte, out any) error {
	props, _ := json.Marshal(a.props())
	for try := 0; ; try++ {
		req, err := http.NewRequestWithContext(ctx, method, dcAPI+path, bytes.NewReader(body))
		if err != nil {
			return err
		}
		if token != "" {
			req.Header.Set("Authorization", token)
			req.Header.Set("X-Super-Properties", base64.StdEncoding.EncodeToString(props))
		}
		req.Header.Set("User-Agent", a.agent())
		req.Header.Set("Accept", "*/*")
		if len(body) > 0 {
			req.Header.Set("Content-Type", mime)
		}
		res, err := directHTTP.Do(req)
		if err != nil {
			return err
		}
		b, err := io.ReadAll(io.LimitReader(res.Body, 32<<20))
		_ = res.Body.Close()
		if err != nil {
			return err
		}
		if res.StatusCode == 429 && try < 2 {
			var w struct {
				After float64 `json:"retry_after"`
			}
			_ = json.Unmarshal(b, &w)
			if w.After <= 20 {
				select {
				case <-ctx.Done():
					return ctx.Err()
				case <-time.After(time.Duration((w.After + 0.3) * float64(time.Second))):
				}
				continue
			}
		}
		if res.StatusCode >= 300 {
			return dcFailure(res.StatusCode, b)
		}
		if out != nil && len(b) > 0 {
			return json.Unmarshal(b, out)
		}
		return nil
	}
}

func dcFailure(code int, b []byte) error {
	var e struct {
		Message string          `json:"message"`
		Captcha json.RawMessage `json:"captcha_key"`
	}
	_ = json.Unmarshal(b, &e)
	switch {
	case len(e.Captcha) > 0:
		return &dcError{code, "Discord asks for a check (captcha). Do this once on Discord's own page"}
	case code == 401:
		return &dcError{code, "Discord session ended, log in again"}
	case code == 413:
		return &dcError{code, "The file is too big for Discord"}
	case e.Message != "":
		return &dcError{code, "Discord: " + e.Message}
	}
	return &dcError{code, fmt.Sprintf("Discord answered %d", code)}
}

func (a *dcAccount) post(method, path string, in, out any) error {
	var b []byte
	if in != nil {
		b, _ = json.Marshal(in)
	}
	ctx, cancel := context.WithTimeout(context.Background(), 60*time.Second)
	defer cancel()
	return a.call(ctx, method, path, "application/json", b, out)
}

// ---- sign in ----

// DiscordLogin takes over the session of Discord's own page after the user signed in there.
func DiscordLogin(acc, token, userAgent string) (string, error) {
	a := dcEnsure(acc)
	token = strings.Trim(strings.TrimSpace(token), `"`)
	if token == "" {
		return "", errors.New("Not logged in yet")
	}
	a.mu.Lock()
	if userAgent != "" {
		a.s.UA = userAgent
	}
	a.mu.Unlock()
	ctx, cancel := context.WithTimeout(context.Background(), 60*time.Second)
	defer cancel()
	var me dcUser
	if err := a.callAs(ctx, token, "GET", "users/@me", "", nil, &me); err != nil {
		return "", err
	}
	a.mu.Lock()
	a.s.Token, a.s.Self = token, me
	a.save()
	a.mu.Unlock()
	a.connect()
	return me.title(), nil
}

func (a *dcAccount) connect() {
	a.mu.Lock()
	if a.s.Token == "" {
		a.mu.Unlock()
		state(a.id, false, "Login required", "")
		return
	}
	if a.stop != nil {
		ws := a.ws
		a.mu.Unlock()
		if ws != nil { // asked for by the user: start over
			_ = ws.Close(websocket.StatusCode(4000), "")
		}
		return
	}
	ctx, cancel := context.WithCancel(context.Background())
	a.stop = cancel
	a.mu.Unlock()
	go func() {
		wait := time.Second
		for ctx.Err() == nil {
			at := time.Now()
			err := a.gateway(ctx)
			if ctx.Err() != nil {
				return
			}
			if websocket.CloseStatus(err) == 4004 {
				a.ended("Discord session ended, log in again")
				return
			}
			fail(a.id, "discord", err)
			emit("status", a.id, map[string]any{"text": "Reconnecting…"})
			if time.Since(at) > time.Minute {
				wait = time.Second
			}
			select {
			case <-ctx.Done():
				return
			case <-time.After(wait + time.Duration(rand.Intn(1000))*time.Millisecond):
			}
			wait = min(wait*2, 2*time.Minute)
			if waitNet(ctx) {
				wait = time.Second
			}
		}
	}()
}

// ended forgets the session; the chats stay on the device.
func (a *dcAccount) ended(why string) {
	a.mu.Lock()
	if a.stop != nil {
		a.stop()
		a.stop = nil
	}
	a.s.Token, a.session, a.ws = "", "", nil
	a.save()
	a.mu.Unlock()
	state(a.id, false, why, "")
}

func (a *dcAccount) logout() {
	_ = a.post("POST", "auth/logout", map[string]any{"provider": nil, "voip_provider": nil}, nil)
	a.ended("Logged out")
	_ = os.Remove(a.path())
	mu.Lock()
	delete(dcs, a.id)
	mu.Unlock()
}

// ---- gateway ----

// wsReader makes one stream of the messages of a websocket.
type wsReader struct {
	ctx context.Context
	c   *websocket.Conn
	b   []byte
}

func (r *wsReader) Read(p []byte) (int, error) {
	for len(r.b) == 0 {
		_, b, err := r.c.Read(r.ctx)
		if err != nil {
			return 0, err
		}
		r.b = b
	}
	n := copy(p, r.b)
	r.b = r.b[n:]
	return n, nil
}

type dcFrame struct {
	Op   int             `json:"op"`
	Data json.RawMessage `json:"d"`
	Seq  *int64          `json:"s"`
	Type string          `json:"t"`
}

func (a *dcAccount) send(ctx context.Context, c *websocket.Conn, op int, d any) error {
	b, err := json.Marshal(map[string]any{"op": op, "d": d})
	if err != nil {
		return err
	}
	ctx, cancel := context.WithTimeout(ctx, 20*time.Second)
	defer cancel()
	return c.Write(ctx, websocket.MessageText, b)
}

func (a *dcAccount) gateway(parent context.Context) error {
	ctx, cancel := context.WithCancel(parent)
	defer cancel()
	a.mu.Lock()
	host := "wss://gateway.discord.gg"
	if a.session != "" && a.resume != "" {
		host = strings.TrimSuffix(a.resume, "/")
	}
	token, ua := a.s.Token, a.agent()
	a.mu.Unlock()
	dial, stop := context.WithTimeout(ctx, 60*time.Second)
	c, _, err := websocket.Dial(dial, host+"/?v=9&encoding=json&compress=zlib-stream", &websocket.DialOptions{
		HTTPClient: &http.Client{Transport: directHTTP.Transport}, HTTPHeader: http.Header{"User-Agent": {ua}, "Origin": {"https://discord.com"}},
		CompressionMode: websocket.CompressionDisabled})
	stop()
	if err != nil {
		return err
	}
	defer c.CloseNow()
	c.SetReadLimit(-1)
	a.mu.Lock()
	a.ws = c
	a.mu.Unlock()
	defer func() {
		a.mu.Lock()
		a.ws = nil
		a.mu.Unlock()
	}()

	src := &wsReader{ctx: ctx, c: c}
	z, err := zlib.NewReader(src)
	if err != nil {
		return err
	}
	dec := json.NewDecoder(z)
	var acked sync.Map
	acked.Store("ok", true)
	beat := func() error {
		a.mu.Lock()
		s := a.seq
		a.mu.Unlock()
		var d any
		if s > 0 {
			d = s
		}
		return a.send(ctx, c, 1, d)
	}
	for {
		var f dcFrame
		if err := dec.Decode(&f); err != nil {
			return err
		}
		if f.Seq != nil {
			a.mu.Lock()
			a.seq = *f.Seq
			a.mu.Unlock()
		}
		switch f.Op {
		case 10:
			var h struct {
				Every int `json:"heartbeat_interval"`
			}
			_ = json.Unmarshal(f.Data, &h)
			if h.Every <= 0 {
				h.Every = 41250
			}
			go func() {
				every := time.Duration(h.Every) * time.Millisecond
				next := time.Duration(rand.Float64() * float64(every))
				for {
					select {
					case <-ctx.Done():
						return
					case <-time.After(next):
					}
					next = every
					if ok, _ := acked.Load("ok"); ok != true {
						_ = c.Close(websocket.StatusCode(4000), "") // no answer to the last one: the line is dead
						return
					}
					acked.Store("ok", false)
					if beat() != nil {
						return
					}
				}
			}()
			a.mu.Lock()
			session, seq := a.session, a.seq
			a.mu.Unlock()
			if session != "" {
				err = a.send(ctx, c, 6, map[string]any{"token": token, "session_id": session, "seq": seq})
			} else {
				a.mu.Lock()
				a.seq = 0
				a.mu.Unlock()
				// "afk" keeps the notifications of the Discord app on the phone alive
				err = a.send(ctx, c, 2, map[string]any{"token": token, "capabilities": 125, "properties": a.props(), "compress": false,
					"presence":     map[string]any{"status": "unknown", "since": 0, "activities": []any{}, "afk": true},
					"client_state": map[string]any{"guild_versions": map[string]any{}}})
			}
			if err != nil {
				return err
			}
		case 11:
			acked.Store("ok", true)
		case 1:
			if err := beat(); err != nil {
				return err
			}
		case 7:
			return errors.New("asked to reconnect")
		case 9:
			var again bool
			_ = json.Unmarshal(f.Data, &again)
			if !again {
				a.mu.Lock()
				a.session = ""
				a.mu.Unlock()
			}
			return errors.New("session has to start again")
		case 0:
			a.event(f.Type, f.Data)
		}
	}
}

// subscribe asks for the messages of a server (large servers only send them on request).
func (a *dcAccount) subscribe(guild string) {
	a.mu.Lock()
	c := a.ws
	a.mu.Unlock()
	if c != nil {
		_ = a.send(context.Background(), c, 14, map[string]any{"guild_id": guild, "typing": true, "activities": false, "threads": false})
	}
}

func (a *dcAccount) event(typ string, d json.RawMessage) {
	switch typ {
	case "READY":
		a.onReady(d)
	case "READY_SUPPLEMENTAL":
		var x struct {
			Presences struct {
				Friends []dcPresence `json:"friends"`
			} `json:"merged_presences"`
		}
		if json.Unmarshal(d, &x) == nil {
			for _, p := range x.Presences.Friends {
				a.presence(p)
			}
		}
	case "RESUMED":
		state(a.id, true, "Connected", a.selfName())
	case "MESSAGE_CREATE":
		var m dcMessage
		if json.Unmarshal(d, &m) == nil {
			a.incoming(m)
		}
	case "MESSAGE_UPDATE":
		var m dcMessage
		if json.Unmarshal(d, &m) == nil && m.Text != nil && m.Edited != nil {
			if chat, ok := a.shown(m.Channel); ok {
				emit("edited", a.id, map[string]any{"chat": chat, "id": m.ID, "text": a.plain(m)})
			}
		}
	case "MESSAGE_DELETE", "MESSAGE_DELETE_BULK":
		var x struct {
			ID      string   `json:"id"`
			IDs     []string `json:"ids"`
			Channel string   `json:"channel_id"`
		}
		if json.Unmarshal(d, &x) == nil {
			if x.ID != "" {
				x.IDs = append(x.IDs, x.ID)
			}
			if chat, ok := a.shown(x.Channel); ok {
				emit("revoked", a.id, map[string]any{"chat": chat, "ids": x.IDs, "mine": false})
			}
		}
	case "MESSAGE_REACTION_ADD", "MESSAGE_REACTION_REMOVE":
		var x struct {
			User    string  `json:"user_id"`
			Channel string  `json:"channel_id"`
			ID      string  `json:"message_id"`
			Emoji   dcEmoji `json:"emoji"`
		}
		if json.Unmarshal(d, &x) != nil {
			return
		}
		chat, ok := a.shown(x.Channel)
		if !ok {
			return
		}
		e := x.Emoji.text()
		if strings.HasSuffix(typ, "REMOVE") {
			e = ""
		}
		me := x.User == a.self()
		if me {
			a.mu.Lock()
			a.mine[x.ID] = e
			a.mu.Unlock()
		}
		who := ""
		if !me && a.crowd(x.Channel) {
			who = a.userTitle(x.User)
		}
		emit("reaction", a.id, map[string]any{"chat": chat, "id": x.ID, "emoji": e, "who": who, "mine": me, "ts": time.Now().UnixMilli()})
	case "TYPING_START":
		var x struct {
			User    string `json:"user_id"`
			Channel string `json:"channel_id"`
		}
		if json.Unmarshal(d, &x) == nil && x.User != a.self() {
			if chat, ok := a.shown(x.Channel); ok {
				emit("typing", a.id, map[string]any{"chat": chat, "on": true})
				time.AfterFunc(9*time.Second, func() { emit("typing", a.id, map[string]any{"chat": chat, "on": false}) })
			}
		}
	case "CHANNEL_CREATE", "CHANNEL_UPDATE":
		var c dcChannel
		if json.Unmarshal(d, &c) == nil {
			a.learn(&c)
			if c.Type == 1 || c.Type == 3 {
				emit("chat", a.id, map[string]any{"chat": a.chatOf(&c)})
			}
		}
	case "MESSAGE_ACK":
		var x struct {
			Channel string `json:"channel_id"`
			Message string `json:"message_id"`
		}
		if json.Unmarshal(d, &x) == nil {
			// read on another device
			if id, ok := a.shown(x.Channel); ok {
				emit("read", a.id, map[string]any{"chat": id, "ts": snowflake(x.Message)})
			}
		}
	case "GUILD_CREATE":
		var g dcGuild
		if json.Unmarshal(d, &g) == nil && g.Name != "" {
			a.mu.Lock()
			if old := a.guilds[g.ID]; old != nil {
				g.mine = old.mine
			}
			a.guilds[g.ID] = &g
			for i := range g.Channels {
				g.Channels[i].Guild = g.ID
				a.chans[g.Channels[i].ID] = &g.Channels[i]
			}
			a.mu.Unlock()
		}
	case "GUILD_DELETE":
		var g dcGuild
		if json.Unmarshal(d, &g) == nil && !g.Gone {
			a.mu.Lock()
			delete(a.guilds, g.ID)
			a.mu.Unlock()
		}
	case "PRESENCE_UPDATE":
		var p dcPresence
		if json.Unmarshal(d, &p) == nil && p.Guild == "" {
			a.presence(p)
		}
	}
}

type dcPresence struct {
	User struct {
		ID string `json:"id"`
	} `json:"user"`
	UserID string `json:"user_id"`
	Status string `json:"status"`
	Guild  string `json:"guild_id"`
}

func (a *dcAccount) presence(p dcPresence) {
	id := p.UserID
	if id == "" {
		id = p.User.ID
	}
	on := p.Status != "" && p.Status != "offline" && p.Status != "invisible"
	a.mu.Lock()
	was := a.online[id]
	a.online[id] = on
	if was && !on {
		a.seen[id] = time.Now().UnixMilli()
	}
	chat, seen := a.private[id], a.seen[id]
	a.mu.Unlock()
	if chat != "" {
		emit("presence", a.id, map[string]any{"chat": chat, "on": on, "seen": seen})
	}
}

// chatOpen tells the app what is known about the other side and asks servers for their messages.
func (a *dcAccount) chatOpen(chat string) {
	if g, _ := dcSplit(chat); g != "" {
		a.subscribe(g)
		return
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	for u, c := range a.private {
		if c == chat {
			on, known := a.online[u]
			if known {
				go emit("presence", a.id, map[string]any{"chat": chat, "on": on, "seen": a.seen[u]})
			}
			return
		}
	}
}

func (a *dcAccount) onReady(d json.RawMessage) {
	var r struct {
		User      dcUser          `json:"user"`
		Users     []dcUser        `json:"users"`
		Private   []dcChannel     `json:"private_channels"`
		Guilds    []dcGuild       `json:"guilds"`
		Members   [][]dcMember    `json:"merged_members"`
		Session   string          `json:"session_id"`
		Resume    string          `json:"resume_gateway_url"`
		Read      json.RawMessage `json:"read_state"`
		Settings  json.RawMessage `json:"user_guild_settings"`
		Relations []struct {
			ID   string  `json:"id"`
			User *dcUser `json:"user"`
			Type int     `json:"type"`
			Nick string  `json:"nickname"`
		} `json:"relationships"`
	}
	if err := json.Unmarshal(d, &r); err != nil {
		fail(a.id, "ready", err)
		return
	}
	a.mu.Lock()
	a.session, a.resume = r.Session, r.Resume
	a.s.Self = r.User
	a.save()
	for _, u := range r.Users {
		a.users[u.ID] = u
	}
	a.users[r.User.ID] = r.User
	a.friends = map[string]string{}
	for _, x := range r.Relations {
		if x.User != nil {
			a.users[x.ID] = *x.User
		}
		if x.Type == 1 {
			a.friends[x.ID] = x.Nick
		}
	}
	a.guilds = map[string]*dcGuild{}
	for i := range r.Guilds {
		g := &r.Guilds[i]
		if i < len(r.Members) {
			for _, m := range r.Members[i] {
				if m.id() == r.User.ID {
					g.mine = m.Roles
				}
			}
		}
		a.guilds[g.ID] = g
		for j := range g.Channels {
			g.Channels[j].Guild = g.ID
			a.chans[g.Channels[j].ID] = &g.Channels[j]
		}
	}
	a.muted = dcMuted(r.Settings)
	a.mu.Unlock()
	reads := dcReads(r.Read)
	for i := range r.Private {
		a.learn(&r.Private[i])
	}
	var list []jChat
	for i := range r.Private {
		c := a.chatOf(&r.Private[i])
		c.Unread = reads[r.Private[i].ID]
		list = append(list, c)
	}
	a.mu.Lock()
	open := map[string]bool{}
	for ch, g := range a.s.Open {
		if c := a.chans[ch]; c != nil {
			open[g] = true
			defer func() { emit("chat", a.id, map[string]any{"chat": a.chatOf(c)}) }()
		}
	}
	a.mu.Unlock()
	sort.Slice(list, func(i, j int) bool { return list[i].TS > list[j].TS })
	state(a.id, true, "Connected", r.User.title())
	emit("chats", a.id, map[string]any{"chats": list})
	go func() {
		for g := range open {
			a.subscribe(g)
		}
		// the list has no last texts: fetch them for the newest chats, slowly
		for i, c := range list {
			if i == 25 {
				break
			}
			a.history(c.ID, 30)
			time.Sleep(700 * time.Millisecond)
		}
	}()
}

type dcMember struct {
	User   *dcUser  `json:"user"`
	UserID string   `json:"user_id"`
	Roles  []string `json:"roles"`
}

func (m dcMember) id() string {
	if m.User != nil {
		return m.User.ID
	}
	return m.UserID
}

// dcReads: unread private messages per chat; the list comes bare or wrapped, depending on the client.
func dcReads(b json.RawMessage) map[string]int {
	type entry struct {
		ID    string `json:"id"`
		Count int    `json:"mention_count"`
		Type  int    `json:"read_state_type"`
	}
	var l []entry
	if json.Unmarshal(b, &l) != nil {
		var w struct {
			Entries []entry `json:"entries"`
		}
		_ = json.Unmarshal(b, &w)
		l = w.Entries
	}
	out := map[string]int{}
	for _, e := range l {
		if e.Type == 0 {
			out[e.ID] = e.Count
		}
	}
	return out
}

func dcMuted(b json.RawMessage) map[string]bool {
	type entry struct {
		Over []struct {
			ID    string `json:"channel_id"`
			Muted bool   `json:"muted"`
		} `json:"channel_overrides"`
	}
	var l []entry
	if json.Unmarshal(b, &l) != nil {
		var w struct {
			Entries []entry `json:"entries"`
		}
		_ = json.Unmarshal(b, &w)
		l = w.Entries
	}
	out := map[string]bool{}
	for _, e := range l {
		for _, o := range e.Over {
			if o.Muted {
				out[o.ID] = true
			}
		}
	}
	return out
}

// ---- chats ----

// The chat id of a private chat is the channel's id, for a server channel it is "s<server>_<channel>".
func dcSplit(chat string) (guild, channel string) {
	if strings.HasPrefix(chat, "s") {
		if g, c, ok := strings.Cut(chat[1:], "_"); ok {
			return g, c
		}
	}
	return "", chat
}

func (a *dcAccount) self() string { a.mu.Lock(); defer a.mu.Unlock(); return a.s.Self.ID }
func (a *dcAccount) selfName() string {
	a.mu.Lock()
	defer a.mu.Unlock()
	return a.s.Self.title()
}

func (a *dcAccount) userTitle(id string) string {
	a.mu.Lock()
	defer a.mu.Unlock()
	if n := a.friends[id]; n != "" {
		return n
	}
	return a.users[id].title()
}

func (a *dcAccount) learn(c *dcChannel) {
	a.mu.Lock()
	defer a.mu.Unlock()
	for _, u := range c.Recipients {
		a.users[u.ID] = u
		c.People = append(c.People, u.ID)
	}
	c.Recipients = nil
	a.chans[c.ID] = c
	if c.Type == 1 && len(c.People) > 0 {
		a.private[c.People[0]] = c.ID
	}
}

// shown gives the chat id of a channel when the app shows it.
func (a *dcAccount) shown(channel string) (string, bool) {
	a.mu.Lock()
	defer a.mu.Unlock()
	if g := a.s.Open[channel]; g != "" {
		return "s" + g + "_" + channel, true
	}
	c := a.chans[channel]
	return channel, c != nil && c.Guild == ""
}

func (a *dcAccount) crowd(channel string) bool {
	a.mu.Lock()
	defer a.mu.Unlock()
	c := a.chans[channel]
	return c == nil || c.Type != 1
}

func snowflake(id string) int64 {
	n, _ := strconv.ParseInt(id, 10, 64)
	if n == 0 {
		return 0
	}
	return n>>22 + 1420070400000
}

func (a *dcAccount) chatOf(c *dcChannel) jChat {
	j := jChat{ID: c.ID, Title: c.Name, Group: c.Type != 1, TS: snowflake(c.Last)}
	if j.TS == 0 {
		j.TS = snowflake(c.ID)
	}
	j.Time = clock(time.UnixMilli(j.TS))
	a.mu.Lock()
	j.Muted = a.muted[c.ID]
	g := a.guilds[c.Guild]
	a.mu.Unlock()
	switch {
	case c.Guild != "":
		j.ID = "s" + c.Guild + "_" + c.ID
		j.Title = "#" + c.Name
		if g != nil {
			j.Title += " · " + g.Name
			if g.Icon != "" {
				j.Avatar = a.picture("icons/"+g.ID+"/"+g.Icon, "dcg_"+g.ID+"_"+g.Icon)
			}
		}
	case c.Type == 1 && len(c.People) > 0:
		j.Title = a.userTitle(c.People[0])
		a.mu.Lock()
		u := a.users[c.People[0]]
		a.mu.Unlock()
		j.Avatar = a.face(u)
	default:
		if j.Title == "" {
			var n []string
			for _, p := range c.People {
				n = append(n, a.userTitle(p))
			}
			j.Title = strings.Join(n, ", ")
		}
		if c.Icon != "" {
			j.Avatar = a.picture("channel-icons/"+c.ID+"/"+c.Icon, "dcc_"+c.ID+"_"+c.Icon)
		}
	}
	return j
}

func (a *dcAccount) face(u dcUser) string {
	if u.Avatar == "" {
		return ""
	}
	return a.picture("avatars/"+u.ID+"/"+u.Avatar, "dcu_"+u.ID+"_"+u.Avatar)
}

// picture loads an icon through the direct connection and gives its local name right away.
func (a *dcAccount) picture(path, name string) string {
	name = safe(name) + ".png"
	a.mu.Lock()
	known := a.pics[name]
	a.pics[name] = true
	a.mu.Unlock()
	if !known {
		if _, err := os.Stat(mediaPath(name)); err != nil {
			go func() {
				if dcSave("https://cdn.discordapp.com/"+path+".png?size=256", name) == nil {
					emit("media", a.id, map[string]any{"key": name})
				} else {
					a.mu.Lock()
					delete(a.pics, name) // try again the next time it is needed
					a.mu.Unlock()
				}
			}()
		}
	}
	return "bm:" + name
}

var dcSlots = make(chan struct{}, 4)

func dcSave(from, name string) error {
	dcSlots <- struct{}{}
	defer func() { <-dcSlots }()
	res, err := (&http.Client{Transport: directHTTP.Transport, Timeout: 10 * time.Minute}).Get(from)
	if err != nil {
		return err
	}
	defer res.Body.Close()
	if res.StatusCode != 200 {
		return &dcError{res.StatusCode, fmt.Sprintf("file: %d", res.StatusCode)}
	}
	tmp := mediaPath(name + ".part")
	f, err := os.OpenFile(tmp, os.O_CREATE|os.O_TRUNC|os.O_WRONLY, 0o600)
	if err != nil {
		return err
	}
	_, err = io.Copy(f, res.Body)
	if e := f.Close(); err == nil {
		err = e
	}
	if err != nil {
		_ = os.Remove(tmp)
		return err
	}
	return os.Rename(tmp, mediaPath(name))
}

// ---- messages ----

var dcMark = regexp.MustCompile(`<(@!?|@&|#|a?:\w+:|t:)(\d+)(:\w)?>`)

// readable replaces Discord's marks for people, channels, emoji and times.
func (a *dcAccount) readable(text, guild string, people []dcUser) string {
	return dcMark.ReplaceAllStringFunc(text, func(s string) string {
		m := dcMark.FindStringSubmatch(s)
		switch m[1] {
		case "@", "@!":
			for _, u := range people {
				if u.ID == m[2] {
					return "@" + u.title()
				}
			}
			if n := a.userTitle(m[2]); n != "" {
				return "@" + n
			}
		case "@&":
			a.mu.Lock()
			defer a.mu.Unlock()
			if g := a.guilds[guild]; g != nil {
				for _, r := range g.Roles {
					if r.ID == m[2] {
						return "@" + r.Name
					}
				}
			}
		case "#":
			a.mu.Lock()
			defer a.mu.Unlock()
			if c := a.chans[m[2]]; c != nil {
				return "#" + c.Name
			}
		case "t:":
			n, _ := strconv.ParseInt(m[2], 10, 64)
			return time.Unix(n, 0).Local().Format("02.01.2006 15:04")
		default:
			return ":" + strings.Trim(strings.TrimPrefix(m[1], "a"), ":") + ":"
		}
		return s
	})
}

func (a *dcAccount) plain(m dcMessage) string {
	if m.Text == nil {
		return ""
	}
	return a.readable(*m.Text, m.Guild, m.Mentions)
}

func dcExt(f dcAttachment) string {
	if i := strings.LastIndex(f.Name, "."); i >= 0 && len(f.Name)-i <= 8 {
		return strings.ToLower(safe(f.Name[i:]))
	}
	return ".bin"
}

func (a *dcAccount) toMsg(m dcMessage) (jMsg, bool) {
	self := a.self()
	j := jMsg{ID: m.ID, Out: m.Author.ID == self, Text: a.plain(m), Time: hm(m.At), Date: dmy(m.At), TS: m.At.UnixMilli()}
	crowd := a.crowd(m.Channel)
	if crowd && !j.Out {
		if j.Sender = a.userTitle(m.Author.ID); j.Sender == "" {
			j.Sender = m.Author.title()
		}
	}
	src := m
	if len(m.Snapshots) > 0 { // forwarded
		src = m.Snapshots[0].Message
		if t := a.plain(src); t != "" {
			j.Text = t
		}
	}
	key := "dc_" + m.Channel + "_" + m.ID
	for i, f := range src.Files {
		name := key + "_" + strconv.Itoa(i)
		switch {
		case strings.HasPrefix(f.Type, "image/") && f.Type != "image/svg+xml":
			ext := ".jpg" // pictures are opened by content; ".jpg" is what the rest of the app counts as a photo
			if strings.HasSuffix(f.Type, "gif") {
				ext = ".gif"
			}
			j.Media = append(j.Media, jMedia{Type: "image", Src: "bm:" + name + ext, W: f.W, H: f.H})
			a.fetch(name+ext, f.URL, dcSmall(f), crowd && ext != ".gif")
		case strings.HasPrefix(f.Type, "video/"):
			j.Media = append(j.Media, jMedia{Type: "video", Src: "bm:" + name + ".thumb.jpg", W: f.W, H: f.H, Dur: dcLength(f.Duration)})
			if s := dcSmall(f); s != "" {
				a.fetch(name+".thumb.jpg", s, "", false)
			}
			a.fetch(name+".mp4", f.URL, "", crowd || f.Size > 25<<20)
		case strings.HasPrefix(f.Type, "audio/"):
			j.Media = append(j.Media, jMedia{Type: "audio", Src: "bm:" + name + ".ogg", Dur: durStr(int(f.Duration))})
			a.fetch(name+".ogg", f.URL, "", crowd)
		default:
			j.Media = append(j.Media, jMedia{Type: "file", Src: "bm:" + name + dcExt(f), Dur: strings.ReplaceAll(f.Name, "|", "_") + "|" + fileSize(f.Size)})
			a.link(name+dcExt(f), f.URL)
		}
	}
	for _, s := range src.Stickers {
		if s.Format == 3 { // moving drawing, no picture of it exists
			j.Text = strings.TrimSpace(j.Text + "\nSticker: " + s.Name)
			continue
		}
		name := "dcs_" + s.ID + ".webp"
		j.Media = append(j.Media, jMedia{Type: "sticker", Src: "bm:" + name, W: 160, H: 160})
		a.fetch(name, "https://media.discordapp.net/stickers/"+s.ID+".webp?size=320", "", false)
	}
	if r := m.Reference; r != nil && r.Type == 0 && r.ID != "" && m.Type == 19 {
		j.QID = r.ID
		if q := m.Replied; q != nil {
			q.Channel = m.Channel
			j.Quote = a.plain(*q)
			if j.Quote == "" {
				j.Quote = dcKind(*q)
			}
			j.Me = q.Author.ID == self
		}
	}
	if !j.Out {
		j.Me = j.Me || m.Everyone || a.named(m)
	}
	for _, r := range m.Reactions {
		j.React += r.Emoji.text()
		if r.Me {
			a.mu.Lock()
			a.mine[m.ID] = r.Emoji.text()
			a.mu.Unlock()
		}
	}
	if j.Text == "" && len(j.Media) == 0 {
		j.Text = a.event0(m)
	}
	return j, j.Text != "" || len(j.Media) > 0
}

func dcLength(s float64) string {
	if s <= 0 {
		return ""
	}
	return durStr(int(s))
}

// named: the message calls the user by name or by one of the own roles.
func (a *dcAccount) named(m dcMessage) bool {
	a.mu.Lock()
	defer a.mu.Unlock()
	for _, u := range m.Mentions {
		if u.ID == a.s.Self.ID {
			return true
		}
	}
	if g := a.guilds[m.Guild]; g != nil {
		for _, r := range m.Roles {
			for _, x := range g.mine {
				if r == x {
					return true
				}
			}
		}
	}
	return false
}

func dcKind(m dcMessage) string {
	for _, f := range m.Files {
		switch {
		case strings.HasPrefix(f.Type, "image/"):
			return "Photo"
		case strings.HasPrefix(f.Type, "video/"):
			return "Video"
		case strings.HasPrefix(f.Type, "audio/"):
			return "Voice message"
		}
		return "File: " + f.Name
	}
	if len(m.Stickers) > 0 {
		return "Sticker"
	}
	return "Message"
}

// event0 is the text of messages that have none of their own.
func (a *dcAccount) event0(m dcMessage) string {
	switch m.Type {
	case 1:
		return "Added someone to the group"
	case 2:
		return "Left the group"
	case 3:
		return "Call"
	case 4:
		return "Changed the group name"
	case 5:
		return "Changed the group picture"
	case 6:
		return "Pinned a message"
	case 7:
		return "Joined the server"
	}
	if p := m.Poll; p != nil {
		var o []string
		for _, x := range p.Answers {
			o = append(o, x.Media.Text)
		}
		return "Poll: " + p.Question.Text + " (" + strings.Join(o, " / ") + ")"
	}
	for _, e := range m.Embeds {
		if t := strings.TrimSpace(e.Title + "\n" + e.Text); t != "" {
			return a.readable(t, m.Guild, m.Mentions)
		}
	}
	return ""
}

// dcSmall is the address of a small picture of a photo or video.
func dcSmall(f dcAttachment) string {
	if f.Proxy == "" {
		return ""
	}
	s := f.Proxy
	if strings.Contains(s, "?") {
		s = strings.TrimSuffix(s, "&") + "&"
	} else {
		s += "?"
	}
	s += "format=webp"
	if f.W > 800 && f.H > 0 {
		s += "&width=800&height=" + strconv.Itoa(max(1, f.H*800/f.W))
	}
	return s
}

func (a *dcAccount) link(name, from string) {
	a.mu.Lock()
	if len(a.urls) > 5000 {
		a.urls = map[string]string{}
	}
	a.urls[name] = from
	a.mu.Unlock()
}

// fetch loads a file in the background; with wait only a small picture comes, the file itself follows a tap.
func (a *dcAccount) fetch(name, from, small string, wait bool) {
	a.link(name, from)
	if _, err := os.Stat(mediaPath(name)); err == nil {
		return
	}
	thumb := strings.HasSuffix(name, ".thumb.jpg")
	if !thumb && (!autoFor(name) || (wait && !autoGroups)) {
		if small != "" && previewOnly(name, true) {
			go func() {
				tmp := name + ".small"
				if dcSave(small, tmp) != nil {
					return
				}
				if _, err := os.Stat(mediaPath(name)); err == nil {
					_ = os.Remove(mediaPath(tmp))
					return
				}
				_ = os.WriteFile(lowMark(name), nil, 0o600)
				_ = os.Rename(mediaPath(tmp), mediaPath(name))
				emit("media", a.id, map[string]any{"key": name})
			}()
		}
		return
	}
	go a.get(name, from)
}

func (a *dcAccount) get(name, from string) {
	if err := dcSave(from, name); err != nil {
		fail(a.id, "download", err)
		return
	}
	_ = os.Remove(lowMark(name))
	emit("media", a.id, map[string]any{"key": name})
}

var dcFile = regexp.MustCompile(`^dc_(\d+)_(\d+)_(\d+)\.`)

// downloadStored loads a file on request. Addresses of files run out after a day, so the message is asked for again.
func (a *dcAccount) downloadStored(name string) {
	from := ""
	if p := dcFile.FindStringSubmatch(name); p != nil {
		var l []dcMessage
		if err := a.post("GET", "channels/"+p[1]+"/messages?limit=1&around="+p[2], nil, &l); err == nil {
			for _, m := range l {
				if m.ID != p[2] {
					continue
				}
				if len(m.Snapshots) > 0 {
					m = m.Snapshots[0].Message
				}
				if i, _ := strconv.Atoi(p[3]); i < len(m.Files) {
					from = m.Files[i].URL
					if strings.HasSuffix(name, ".thumb.jpg") {
						from = dcSmall(m.Files[i])
					}
				}
			}
		}
	}
	if from == "" {
		a.mu.Lock()
		from = a.urls[name]
		a.mu.Unlock()
	}
	if from == "" {
		emit("status", a.id, map[string]any{"text": "Download failed (media expired?)"})
		return
	}
	a.get(name, from)
}

func (a *dcAccount) incoming(m dcMessage) {
	a.mu.Lock()
	a.users[m.Author.ID] = m.Author
	c := a.chans[m.Channel]
	g := a.guilds[m.Guild]
	_, open := a.s.Open[m.Channel]
	if c != nil {
		c.Last = m.ID
	}
	a.mu.Unlock()
	if m.Guild != "" {
		if !open {
			// a server the user never opened here: only messages that call the user by name
			if g == nil || c == nil || m.Author.ID == a.self() || !a.named(m) {
				return
			}
			a.follow(m.Guild, m.Channel)
		}
	} else if c == nil {
		// a new private chat may be announced only after its first message
		c = &dcChannel{}
		if a.post("GET", "channels/"+m.Channel, nil, c) != nil {
			return
		}
		c.Last = m.ID
		a.learn(c)
	}
	if c == nil {
		return
	}
	j, ok := a.toMsg(m)
	if !ok {
		return
	}
	jc := a.chatOf(c)
	emit("message", a.id, map[string]any{"chat": jc.ID, "msg": j, "muted": jc.Muted})
	jc.Preview = preview(j)
	if jc.Group && !j.Out && j.Sender != "" {
		jc.Preview = j.Sender + ": " + jc.Preview
	}
	if !j.Out {
		jc.Unread = -1
	}
	jc.TS, jc.Time = j.TS, clock(m.At)
	emit("chat", a.id, map[string]any{"chat": jc})
}

func (a *dcAccount) follow(guild, channel string) {
	a.mu.Lock()
	a.s.Open[channel] = guild
	a.save()
	a.mu.Unlock()
}

// page reads the messages before the one named, or the newest.
func (a *dcAccount) page(chat, before string, limit int) ([]jMsg, error) {
	guild, ch := dcSplit(chat)
	if limit <= 0 {
		limit = 50
	}
	limit = min(limit, 1000)
	var out []jMsg
	var failed error
	for limit > 0 {
		n := min(limit, 100)
		path := "channels/" + url.PathEscape(ch) + "/messages?limit=" + strconv.Itoa(n)
		if before != "" {
			path += "&before=" + before
		}
		var l []dcMessage
		if err := a.post("GET", path, nil, &l); err != nil {
			failed = err
			break
		}
		for _, m := range l {
			m.Guild = guild
			a.mu.Lock()
			if _, ok := a.users[m.Author.ID]; !ok {
				a.users[m.Author.ID] = m.Author
			}
			a.mu.Unlock()
			if j, ok := a.toMsg(m); ok {
				out = append(out, j)
			}
			before = m.ID
		}
		if len(l) < n {
			break
		}
		limit -= n
	}
	sort.Slice(out, func(i, j int) bool { return out[i].TS < out[j].TS })
	return out, failed
}

func (a *dcAccount) history(chat string, limit int) {
	_, ch := dcSplit(chat)
	out, err := a.page(chat, "", limit)
	fail(a.id, "history", err)
	if len(out) == 0 {
		return
	}
	emit("messages", a.id, map[string]any{"chat": chat, "msgs": out})
	a.mu.Lock()
	c := a.chans[ch]
	a.mu.Unlock()
	if c == nil {
		return
	}
	last := out[len(out)-1]
	jc := a.chatOf(c)
	jc.Preview, jc.TS, jc.Time = preview(last), last.TS, clock(time.UnixMilli(last.TS))
	if jc.Group && !last.Out && last.Sender != "" {
		jc.Preview = last.Sender + ": " + jc.Preview
	}
	emit("preview", a.id, map[string]any{"chat": jc})
}

// ---- sending ----

// address turns "@name" of people in the chat into real mentions.
func (a *dcAccount) address(channel, text string) string {
	if !strings.Contains(text, "@") {
		return text
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	c := a.chans[channel]
	if c == nil {
		return text
	}
	type pair struct{ name, id string }
	var l []pair
	add := func(id string) {
		u := a.users[id]
		for _, n := range []string{u.title(), u.Name} {
			if n != "" {
				l = append(l, pair{"@" + n, id})
			}
		}
	}
	if c.Guild == "" {
		for _, p := range c.People {
			add(p)
		}
	} else {
		for id := range a.users {
			add(id)
		}
	}
	sort.Slice(l, func(i, j int) bool { return len(l[i].name) > len(l[j].name) }) // "@Ann Lee" before "@Ann"
	for _, p := range l {
		if i := strings.Index(text, p.name); i >= 0 {
			rest := text[i+len(p.name):]
			if rest == "" || !(rest[0] >= 0x80 || rest[0] == '_' || rest[0] >= '0' && rest[0] <= '9' || rest[0]|32 >= 'a' && rest[0]|32 <= 'z') {
				text = text[:i] + "<@" + p.id + ">" + rest
			}
		}
	}
	return text
}

func dcNonce() string {
	return strconv.FormatInt((time.Now().UnixMilli()-1420070400000)<<22|int64(rand.Intn(1<<22)), 10)
}

func (a *dcAccount) sendText(chat, text, replyTo string) (string, error) {
	_, ch := dcSplit(chat)
	in := map[string]any{"content": a.address(ch, text), "nonce": dcNonce(), "tts": false, "flags": 0}
	if replyTo != "" {
		in["message_reference"] = map[string]any{"channel_id": ch, "message_id": replyTo}
	}
	var m dcMessage
	if err := a.post("POST", "channels/"+url.PathEscape(ch)+"/messages", in, &m); err != nil {
		return "", err
	}
	return m.ID, nil
}

func (a *dcAccount) sendMedia(ctx context.Context, chat, mime, name string, data []byte, caption string) (string, error) {
	_, ch := dcSplit(chat)
	in := map[string]any{"content": a.address(ch, caption), "nonce": dcNonce(), "tts": false, "flags": 0}
	if r := replyIn(ctx).ID; r != "" {
		in["message_reference"] = map[string]any{"channel_id": ch, "message_id": r}
	}
	file := map[string]any{"id": "0", "filename": name}
	if strings.HasPrefix(mime, "audio/") && bytes.HasPrefix(data, []byte("OggS")) && caption == "" {
		in["flags"] = 1 << 13 // a voice message
		file["duration_secs"] = max(1, int(oggSeconds(data)))
		file["waveform"] = base64.StdEncoding.EncodeToString(fakeWaveform(data))
		file["filename"], mime = "voice-message.ogg", "audio/ogg"
	}
	in["attachments"] = []any{file}
	var b bytes.Buffer
	w := multipart.NewWriter(&b)
	j, _ := json.Marshal(in)
	part := func(field, file, typ string, body []byte) error {
		h := textproto.MIMEHeader{}
		d := `form-data; name="` + field + `"`
		if file != "" {
			d += `; filename="` + strings.NewReplacer(`"`, "_", "\r", "_", "\n", "_").Replace(file) + `"`
		}
		h.Set("Content-Disposition", d)
		h.Set("Content-Type", typ)
		p, err := w.CreatePart(h)
		if err == nil {
			_, err = p.Write(body)
		}
		return err
	}
	if mime == "" {
		mime = "application/octet-stream"
	}
	if err := part("payload_json", "", "application/json", j); err != nil {
		return "", err
	}
	if err := part("files[0]", fmt.Sprint(file["filename"]), mime, data); err != nil {
		return "", err
	}
	_ = w.Close()
	var m dcMessage
	if err := a.call(ctx, "POST", "channels/"+url.PathEscape(ch)+"/messages", w.FormDataContentType(), b.Bytes(), &m); err != nil {
		return "", err
	}
	return m.ID, nil
}

func (a *dcAccount) markRead(chat string) {
	_, ch := dcSplit(chat)
	a.mu.Lock()
	c := a.chans[ch]
	last := ""
	if c != nil {
		last = c.Last
	}
	a.mu.Unlock()
	if last != "" {
		fail(a.id, "read", a.post("POST", "channels/"+ch+"/messages/"+last+"/ack", map[string]any{"token": nil}, nil))
	}
}

func (a *dcAccount) react(chat, id, emoji string) {
	_, ch := dcSplit(chat)
	path := "channels/" + ch + "/messages/" + url.PathEscape(id) + "/reactions/"
	a.mu.Lock()
	old := a.mine[id]
	a.mine[id] = emoji
	a.mu.Unlock()
	if old != "" && old != emoji && !strings.HasPrefix(old, ":") {
		fail(a.id, "react", a.post("DELETE", path+url.PathEscape(old)+"/@me", nil, nil))
	}
	if emoji != "" && old != emoji {
		fail(a.id, "react", a.post("PUT", path+url.PathEscape(emoji)+"/@me", nil, nil))
	}
}

func (a *dcAccount) deleteMsg(chat, id string) {
	_, ch := dcSplit(chat)
	fail(a.id, "delete", a.post("DELETE", "channels/"+ch+"/messages/"+url.PathEscape(id), nil, nil))
}

func (a *dcAccount) editMsg(chat, id, text string) {
	_, ch := dcSplit(chat)
	fail(a.id, "edit", a.post("PATCH", "channels/"+ch+"/messages/"+url.PathEscape(id), map[string]any{"content": a.address(ch, text)}, nil))
}

func (a *dcAccount) typing(chat string) {
	_, ch := dcSplit(chat)
	_ = a.post("POST", "channels/"+ch+"/typing", nil, nil)
}

// leave closes a group; a server channel is only taken off the list, the server is kept.
func (a *dcAccount) leave(chat string) {
	g, ch := dcSplit(chat)
	if g != "" {
		a.mu.Lock()
		delete(a.s.Open, ch)
		a.save()
		a.mu.Unlock()
		return
	}
	fail(a.id, "leave", a.post("DELETE", "channels/"+ch, nil, nil))
}

// ---- people and servers ----

const dcAdmin, dcView = 1 << 3, 1 << 10

func dcBits(s string) int64 { n, _ := strconv.ParseInt(s, 10, 64); return n }

// visible: may the user read this channel? Called with the lock held.
func (a *dcAccount) visible(g *dcGuild, c *dcChannel) bool {
	me := a.s.Self.ID
	if g.Owner == me {
		return true
	}
	own := map[string]bool{}
	for _, r := range g.mine {
		own[r] = true
	}
	var p int64
	for _, r := range g.Roles {
		if r.ID == g.ID || own[r.ID] {
			p |= dcBits(r.Perms)
		}
	}
	if p&dcAdmin != 0 {
		return true
	}
	var allow, deny int64
	for _, o := range c.Over {
		if o.ID == g.ID {
			p = p&^dcBits(o.Deny) | dcBits(o.Allow)
		} else if own[o.ID] {
			allow |= dcBits(o.Allow)
			deny |= dcBits(o.Deny)
		}
	}
	p = p&^deny | allow
	for _, o := range c.Over {
		if o.ID == me {
			p = p&^dcBits(o.Deny) | dcBits(o.Allow)
		}
	}
	return p&dcView != 0
}

type dcItem struct {
	ID    string `json:"id"`
	Name  string `json:"name"`
	Group string `json:"group,omitempty"`
	Icon  string `json:"icon,omitempty"`
	On    bool   `json:"on,omitempty"`
}

type dcServer struct {
	dcItem
	Channels []dcItem `json:"channels"`
}

// DiscordPlaces returns {"friends":[{id,name,icon,on}],"servers":[{id,name,icon,channels:[{id,name,group}]}]}.
func DiscordPlaces(acc string) string {
	a := dcEnsure(acc)
	out := struct {
		Friends []dcItem   `json:"friends"`
		Servers []dcServer `json:"servers"`
	}{[]dcItem{}, []dcServer{}}
	a.mu.Lock()
	faces := map[string]dcUser{}
	for id, nick := range a.friends {
		u := a.users[id]
		if nick == "" {
			nick = u.title()
		}
		faces[id] = u
		out.Friends = append(out.Friends, dcItem{ID: id, Name: nick, On: a.online[id]})
	}
	icons := map[string]string{}
	for _, g := range a.guilds {
		if g.Gone {
			continue
		}
		s := dcServer{dcItem: dcItem{ID: g.ID, Name: g.Name}, Channels: []dcItem{}}
		icons[g.ID] = g.Icon
		groups := map[string]*dcChannel{}
		for i := range g.Channels {
			if g.Channels[i].Type == 4 {
				groups[g.Channels[i].ID] = &g.Channels[i]
			}
		}
		l := make([]*dcChannel, 0, len(g.Channels))
		for i := range g.Channels {
			if c := &g.Channels[i]; (c.Type == 0 || c.Type == 5) && a.visible(g, c) {
				l = append(l, c)
			}
		}
		at := func(c *dcChannel) int {
			if p := groups[c.Parent]; p != nil {
				return p.Pos
			}
			return -1
		}
		sort.SliceStable(l, func(i, j int) bool {
			if x, y := at(l[i]), at(l[j]); x != y {
				return x < y
			}
			return l[i].Pos < l[j].Pos
		})
		for _, c := range l {
			it := dcItem{ID: c.ID, Name: c.Name}
			if p := groups[c.Parent]; p != nil {
				it.Group = p.Name
			}
			s.Channels = append(s.Channels, it)
		}
		out.Servers = append(out.Servers, s)
	}
	a.mu.Unlock()
	for i := range out.Friends {
		out.Friends[i].Icon = a.face(faces[out.Friends[i].ID])
	}
	for i := range out.Servers {
		if h := icons[out.Servers[i].ID]; h != "" {
			out.Servers[i].Icon = a.picture("icons/"+out.Servers[i].ID+"/"+h, "dcg_"+out.Servers[i].ID+"_"+h)
		}
	}
	sort.Slice(out.Friends, func(i, j int) bool {
		if out.Friends[i].On != out.Friends[j].On {
			return out.Friends[i].On
		}
		return strings.ToLower(out.Friends[i].Name) < strings.ToLower(out.Friends[j].Name)
	})
	sort.Slice(out.Servers, func(i, j int) bool {
		return strings.ToLower(out.Servers[i].Name) < strings.ToLower(out.Servers[j].Name)
	})
	b, _ := json.Marshal(out)
	return string(b)
}

// DiscordOpen puts a server channel (server given) or the private chat with a person into the list; returns the chat id.
func DiscordOpen(acc, server, id string) (string, error) {
	a := dcEnsure(acc)
	if server != "" {
		a.mu.Lock()
		c := a.chans[id]
		a.mu.Unlock()
		if c == nil {
			return "", errors.New("Not connected yet, try again")
		}
		a.follow(server, id)
		go a.subscribe(server)
		j := a.chatOf(c)
		emit("chat", a.id, map[string]any{"chat": j})
		return j.ID, nil
	}
	a.mu.Lock()
	have := a.private[id]
	a.mu.Unlock()
	if have != "" {
		return have, nil
	}
	return a.newChat([]string{id})
}

func (a *dcAccount) newChat(people []string) (string, error) {
	c := &dcChannel{}
	if err := a.post("POST", "users/@me/channels", map[string]any{"recipients": people}, c); err != nil {
		return "", err
	}
	a.learn(c)
	emit("chat", a.id, map[string]any{"chat": a.chatOf(c)})
	return c.ID, nil
}

// createGroup makes a group of friends, given by their names.
func (a *dcAccount) createGroup(name, members string) (string, error) {
	var ids []string
	for _, n := range strings.Split(members, ",") {
		n = strings.ToLower(strings.TrimPrefix(strings.TrimSpace(n), "@"))
		if n == "" {
			continue
		}
		found := ""
		a.mu.Lock()
		for id, nick := range a.friends {
			u := a.users[id]
			if n == id || n == strings.ToLower(u.Name) || n == strings.ToLower(u.Global) || n == strings.ToLower(nick) {
				found = id
				break
			}
		}
		a.mu.Unlock()
		if found == "" {
			return "", fmt.Errorf("%s is not among your Discord friends", n)
		}
		ids = append(ids, found)
	}
	if len(ids) < 2 {
		return "", errors.New("A Discord group needs at least two friends")
	}
	id, err := a.newChat(ids)
	if err == nil && name != "" {
		err = a.post("PATCH", "channels/"+id, map[string]any{"name": name}, nil)
		if err == nil {
			emit("title", a.id, map[string]any{"chat": id, "title": name})
		}
	}
	return id, err
}

// join enters the server (or group) of an invite and returns the chat the invite points at.
func (a *dcAccount) join(link string) (string, error) {
	code := strings.TrimRight(strings.SplitN(link, "?", 2)[0], "/")
	code = code[strings.LastIndex(code, "/")+1:]
	a.mu.Lock()
	session := a.session
	a.mu.Unlock()
	if session == "" {
		return "", errors.New("Not connected yet, try again")
	}
	var r struct {
		Guild *struct {
			ID string `json:"id"`
		} `json:"guild"`
		Channel struct {
			ID string `json:"id"`
		} `json:"channel"`
	}
	if err := a.post("POST", "invites/"+url.PathEscape(code), map[string]any{"session_id": session}, &r); err != nil {
		return "", err
	}
	if r.Guild == nil {
		return r.Channel.ID, nil
	}
	// the gateway tells about the new server a moment later; a channel the account may not see is no place to go
	for i := 0; i < 20; i++ {
		a.mu.Lock()
		g, c := a.guilds[r.Guild.ID], a.chans[r.Channel.ID]
		ok := g != nil && c != nil && a.visible(g, c)
		a.mu.Unlock()
		if ok {
			return DiscordOpen(a.id, r.Guild.ID, r.Channel.ID)
		}
		time.Sleep(300 * time.Millisecond)
	}
	return "", nil
}

func dcInvite(link string) (invitePreview, error) {
	code := strings.TrimRight(strings.SplitN(link, "?", 2)[0], "/")
	code = code[strings.LastIndex(code, "/")+1:]
	var r struct {
		Guild *struct {
			ID   string `json:"id"`
			Name string `json:"name"`
			Text string `json:"description"`
			Icon string `json:"icon"`
		} `json:"guild"`
		Channel struct {
			Name string `json:"name"`
		} `json:"channel"`
		Members int `json:"approximate_member_count"`
	}
	ctx, cancel := context.WithTimeout(context.Background(), 45*time.Second)
	defer cancel()
	if err := (&dcAccount{}).callAs(ctx, "", "GET", "invites/"+url.PathEscape(code)+"?with_counts=true", "", nil, &r); err != nil {
		return invitePreview{}, err
	}
	p := invitePreview{Name: r.Channel.Name, Members: r.Members}
	if g := r.Guild; g != nil {
		p.Name, p.Description = g.Name, g.Text
		if g.Icon != "" {
			name := safe("dcg_"+g.ID+"_"+g.Icon) + ".png"
			if dcSave("https://cdn.discordapp.com/icons/"+g.ID+"/"+g.Icon+".png?size=256", name) == nil {
				p.Photo = name
			}
		}
	}
	return p, nil
}
