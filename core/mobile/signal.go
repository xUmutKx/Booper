package mobile

// Signal: Booper is linked as another device of the account, like Signal Desktop. The protocol comes from
// signalmeow (mautrix-signal) and Signal's own libsignal. Signal's servers keep no history, so everything
// that was seen (and what the phone hands over while linking) is kept in a small table on this device.

import (
	"bytes"
	"context"
	"database/sql"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"image"
	"net/http"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strconv"
	"strings"
	"sync"
	"time"
	"unicode/utf16"

	"github.com/google/uuid"
	"go.mau.fi/mautrix-signal/pkg/libsignalgo"
	"go.mau.fi/mautrix-signal/pkg/signalmeow"
	"go.mau.fi/mautrix-signal/pkg/signalmeow/events"
	"go.mau.fi/mautrix-signal/pkg/signalmeow/protobuf/backuppb"
	"go.mau.fi/mautrix-signal/pkg/signalmeow/protobuf/signalpb"
	"go.mau.fi/mautrix-signal/pkg/signalmeow/store"
	"go.mau.fi/mautrix-signal/pkg/signalmeow/types"
	"go.mau.fi/util/dbutil"
	"google.golang.org/protobuf/proto"
	"rsc.io/qr"

	"github.com/rs/zerolog"
)

type sgAccount struct {
	turn    sync.Mutex // one of connect and pause at a time
	id      string
	mu      sync.Mutex
	db      *sql.DB
	box     *store.Container
	cli     *signalmeow.Client
	stop    context.CancelFunc
	running bool
	login   context.CancelFunc
	events  chan events.SignalEvent
	names   map[string]string // people by ACI
	pics    map[string]bool
	oldest  map[string]int64 // where "load older" goes on, by chat
}

var sgs = map[string]*sgAccount{}

func sgEnsure(acc string) *sgAccount {
	mu.Lock()
	defer mu.Unlock()
	if a := sgs[acc]; a != nil {
		return a
	}
	a := &sgAccount{id: acc, events: make(chan events.SignalEvent, 4096), names: map[string]string{}, pics: map[string]bool{}, oldest: map[string]int64{}}
	sgs[acc] = a
	go func() {
		for e := range a.events {
			a.handle(e)
		}
	}()
	return a
}

func (a *sgAccount) dbPath() string { return filepath.Join(dataDir, "sg_"+safe(a.id)+".db") }

const sgTables = `
CREATE TABLE IF NOT EXISTS booper_msg (
	id TEXT PRIMARY KEY, chat TEXT NOT NULL, author TEXT NOT NULL,
	ts INTEGER NOT NULL, rev INTEGER NOT NULL, -- rev: when it was last edited; later events name the message by it
	seen INTEGER NOT NULL DEFAULT 0, readers INTEGER NOT NULL DEFAULT 0, body TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS booper_msg_chat ON booper_msg(chat, ts);
CREATE INDEX IF NOT EXISTS booper_msg_rev ON booper_msg(rev);
CREATE INDEX IF NOT EXISTS booper_msg_ts ON booper_msg(ts);
CREATE TABLE IF NOT EXISTS booper_chat (chat TEXT PRIMARY KEY, title TEXT NOT NULL DEFAULT '', avatar TEXT NOT NULL DEFAULT '', timer INTEGER NOT NULL DEFAULT 0, timerver INTEGER NOT NULL DEFAULT 0);
CREATE TABLE IF NOT EXISTS booper_receipt (id TEXT NOT NULL, who TEXT NOT NULL, dl INTEGER NOT NULL DEFAULT 0, seen INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (id, who));
`

// open prepares the database; the client exists only once the device is linked.
func (a *sgAccount) open() error {
	a.mu.Lock()
	defer a.mu.Unlock()
	if a.cli != nil {
		return nil
	}
	ctx := context.Background()
	if a.box == nil {
		db, err := sql.Open("sqlite", "file:"+a.dbPath()+"?_txlock=immediate&_pragma=foreign_keys(1)&_pragma=busy_timeout(15000)&_pragma=journal_mode(WAL)")
		if err != nil {
			return err
		}
		wrapped, err := dbutil.NewWithDB(db, "sqlite3")
		if err != nil {
			return err
		}
		box := store.NewStore(wrapped, dbutil.NoopLogger)
		if err = box.Upgrade(ctx); err != nil {
			_ = db.Close()
			return fmt.Errorf("db upgrade: %w", err)
		}
		if _, err = db.ExecContext(ctx, sgTables); err != nil {
			_ = db.Close()
			return err
		}
		a.db, a.box = db, box
	}
	all, err := a.box.GetAllDevices(ctx)
	if err != nil {
		return err
	}
	for _, d := range all {
		if d.IsDeviceLoggedIn() {
			a.cli = signalmeow.NewClient(d, zerolog.Nop(), func(e events.SignalEvent) bool {
				a.events <- e // handled one after another, outside of the library's own transaction
				return true
			})
			break
		}
	}
	return nil
}

func (a *sgAccount) client() (*signalmeow.Client, error) {
	if err := a.open(); err != nil {
		return nil, err
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	if a.cli == nil {
		return nil, fmt.Errorf("login_required")
	}
	return a.cli, nil
}

// pause ends the connection and waits until it has ended, so that connect can begin anew.
func (a *sgAccount) pause() {
	a.turn.Lock()
	defer a.turn.Unlock()
	a.mu.Lock()
	cli, stop, on := a.cli, a.stop, a.running
	a.mu.Unlock()
	if !on || stop == nil {
		return
	}
	stop()
	if cli != nil {
		_ = cli.StopReceiveLoops()
	}
	for i := 0; i < 100; i++ {
		a.mu.Lock()
		on = a.running
		a.mu.Unlock()
		if !on {
			return
		}
		time.Sleep(100 * time.Millisecond)
	}
}

func (a *sgAccount) connect() error {
	a.turn.Lock()
	defer a.turn.Unlock()
	if err := a.open(); err != nil {
		return err
	}
	a.mu.Lock()
	cli := a.cli
	if cli == nil {
		a.mu.Unlock()
		state(a.id, false, "Login required", "")
		return nil
	}
	if a.running {
		a.mu.Unlock()
		return nil // it reconnects by itself
	}
	a.running = true
	ctx, stop := context.WithCancel(context.Background())
	a.stop = stop
	a.mu.Unlock()
	state(a.id, true, "Connecting…", "")
	go a.run(ctx, cli)
	return nil
}

func (a *sgAccount) run(ctx context.Context, cli *signalmeow.Client) {
	defer func() { a.mu.Lock(); a.running = false; a.mu.Unlock() }()
	first := true
	for wait := 2 * time.Second; ctx.Err() == nil; wait = min(wait*2, 2*time.Minute) {
		st, err := cli.StartReceiveLoops(ctx)
		if err != nil {
			fail(a.id, "connect", err)
		} else {
			for s := range st {
				switch s.Event {
				case signalmeow.SignalConnectionEventConnected:
					wait = 2 * time.Second
					state(a.id, true, "Connected", a.selfName())
					if first {
						first = false
						go a.settle(ctx, cli)
					}
				case signalmeow.SignalConnectionEventDisconnected, signalmeow.SignalConnectionEventError, signalmeow.SignalConnectionEventFatalError:
					emit("status", a.id, map[string]any{"text": "Reconnecting…"})
				case signalmeow.SignalConnectionEventLoggedOut:
					// unlinked on the phone: the messages stay, the keys are of no use any more
					go func() { _ = cli.StopReceiveLoops() }()
					_ = cli.Store.ClearDeviceKeys(context.Background())
					_ = cli.Store.ClearPassword(context.Background())
					a.mu.Lock()
					a.cli = nil
					a.mu.Unlock()
					state(a.id, false, "Login required", "")
					return
				}
			}
			if ctx.Err() != nil {
				return
			}
			_ = cli.StopReceiveLoops()
		}
		select {
		case <-ctx.Done():
		case <-time.After(wait):
		}
		waitNet(ctx)
	}
}

// settle runs once per start: what the phone hands over after linking, then names.
func (a *sgAccount) settle(ctx context.Context, cli *signalmeow.Client) {
	if cli.Store.EphemeralBackupKey != nil {
		emit("status", a.id, map[string]any{"text": "Waiting for the history from your phone…"})
		c, cancel := context.WithTimeout(ctx, 20*time.Minute)
		meta, err := cli.WaitForTransfer(c)
		if err == nil && meta.Error == "" {
			err = cli.FetchAndProcessTransfer(c, meta)
		}
		cancel()
		fail(a.id, "history", err)
		emit("status", a.id, map[string]any{"text": "Connected"})
	}
	fail(a.id, "history", a.importBackup(ctx, cli))
	if cli.Store.MasterKey != nil {
		cli.StorageSync(ctx)
	}
	a.tellNames(ctx, cli)
}

// ---- linking ----

// LoginSignalQR shows a linking code ("qr" events, renewed every 45 seconds) until it is scanned with the Signal app.
func LoginSignalQR(acc string) error {
	a := sgEnsure(acc)
	if err := a.open(); err != nil {
		return err
	}
	a.mu.Lock()
	if a.cli != nil {
		a.mu.Unlock()
		return fmt.Errorf("already logged in")
	}
	if a.login != nil {
		a.login()
	}
	ctx, cancel := context.WithTimeout(context.Background(), 15*time.Minute)
	a.login = cancel
	a.mu.Unlock()
	go func() {
		defer cancel()
		if err := a.link(ctx); err != nil && !errors.Is(ctx.Err(), context.Canceled) {
			emit("login_error", acc, map[string]any{"error": sgLinkError(err)})
		}
	}()
	return nil
}

// CancelSignalLogin stops showing codes.
func CancelSignalLogin(acc string) {
	a := sgEnsure(acc)
	a.mu.Lock()
	defer a.mu.Unlock()
	if a.login != nil {
		a.login()
		a.login = nil
	}
}

func sgLinkError(err error) string {
	var l *signalmeow.DeviceLinkError
	var v signalmeow.DeviceLinkError
	code := 0
	if errors.As(err, &l) {
		code = l.StatusCode
	} else if errors.As(err, &v) {
		code = v.StatusCode
	}
	switch code {
	case http.StatusLengthRequired:
		return "Your Signal account has the largest number of linked devices already. Remove one in the Signal app and try again."
	case http.StatusTooManyRequests:
		return "Signal asks to wait a few minutes before linking again."
	case http.StatusForbidden:
		return "The code was used or too old. Try again."
	}
	if errors.Is(err, context.DeadlineExceeded) {
		return "The code was not scanned in time. Try again."
	}
	return err.Error()
}

func (a *sgAccount) link(ctx context.Context) error {
	misses := 0
	for ctx.Err() == nil {
		c, cancel := context.WithCancel(ctx)
		ch := signalmeow.PerformProvisioning(c, a.box, "Booper", true)
		data, err := a.linkOnce(ch)
		cancel()
		if data != nil {
			if err = a.open(); err != nil {
				return err
			}
			a.mu.Lock()
			if a.cli != nil {
				a.cli.SyncContactsOnConnect = true
			}
			a.mu.Unlock()
			emit("paired", a.id, nil)
			return a.connect()
		}
		if err != nil {
			// a bad moment of the network is not the end; a refusal is
			if misses++; misses > 3 || sgRefused(err) {
				return err
			}
			time.Sleep(2 * time.Second)
		}
	}
	return ctx.Err()
}

func sgRefused(err error) bool {
	var l *signalmeow.DeviceLinkError
	var v signalmeow.DeviceLinkError
	return errors.As(err, &l) || errors.As(err, &v)
}

// linkOnce shows one code. nil, nil: it became too old without being scanned.
func (a *sgAccount) linkOnce(ch chan signalmeow.ProvisioningResponse) (*store.DeviceData, error) {
	old := time.NewTimer(45 * time.Second)
	defer old.Stop()
	late := old.C
	for {
		select {
		case r, ok := <-ch:
			if !ok {
				return nil, fmt.Errorf("Signal closed the connection")
			}
			switch r.State {
			case signalmeow.StateProvisioningURLReceived:
				emit("qr", a.id, map[string]any{"code": r.ProvisioningURL})
				old.Reset(45 * time.Second)
			case signalmeow.StateProvisioningProcessingResponse:
				late = nil // scanned: no new code any more
				r.AllowContinue()
				emit("qr", a.id, map[string]any{"code": "scanned"})
			case signalmeow.StateProvisioningDataReceived:
				return r.ProvisioningData, nil
			default:
				return nil, r.Err
			}
		case <-late:
			return nil, nil
		}
	}
}

// QrPicture draws a QR code as a PNG.
func QrPicture(text string) ([]byte, error) {
	c, err := qr.Encode(text, qr.M)
	if err != nil {
		return nil, err
	}
	c.Scale = 12
	return c.PNG(), nil
}

func (a *sgAccount) logout() {
	CancelSignalLogin(a.id)
	a.mu.Lock()
	cli, stop, db := a.cli, a.stop, a.db
	a.cli, a.box, a.db, a.stop = nil, nil, nil, nil
	a.mu.Unlock()
	if cli != nil {
		if cli.AuthedWS != nil {
			c, cancel := context.WithTimeout(context.Background(), 10*time.Second)
			_ = cli.Unlink(c)
			cancel()
			_ = cli.StopReceiveLoops()
		}
	}
	if stop != nil {
		stop()
	}
	if db != nil {
		_ = db.Close()
	}
	for _, end := range []string{"", "-wal", "-shm"} {
		_ = os.Remove(a.dbPath() + end)
	}
	mu.Lock()
	delete(sgs, a.id)
	mu.Unlock()
	state(a.id, false, "Logged out", "")
}

// ---- people and chats ----

func (a *sgAccount) self() string {
	a.mu.Lock()
	defer a.mu.Unlock()
	if a.cli == nil {
		return ""
	}
	return a.cli.Store.ACI.String()
}

func (a *sgAccount) selfName() string {
	if n := a.person(a.self()); n != "" && !strings.HasPrefix(n, "Signal ") {
		return n
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	if a.cli == nil {
		return ""
	}
	return a.cli.Store.Number
}

func sgName(r *types.Recipient) string {
	if r == nil {
		return ""
	}
	for _, n := range []string{r.Nickname, r.ContactName, r.Profile.Name, r.E164} {
		if n = strings.TrimSpace(strings.ReplaceAll(n, "\x00", " ")); n != "" {
			return n
		}
	}
	return ""
}

// person is the shown name of somebody, asked for once per start.
func (a *sgAccount) person(aci string) string {
	a.mu.Lock()
	n, ok := a.names[aci]
	cli := a.cli
	a.mu.Unlock()
	if ok || cli == nil {
		return n
	}
	id, err := libsignalgo.ServiceIDFromString(aci)
	if err != nil {
		return ""
	}
	ctx, cancel := context.WithTimeout(context.Background(), 12*time.Second)
	defer cancel()
	var r *types.Recipient
	if id.Type == libsignalgo.ServiceIDTypeACI {
		r, _ = cli.ContactByACI(ctx, id.UUID)
	} else {
		r, _ = cli.Store.RecipientStore.LoadAndUpdateRecipient(ctx, uuid.Nil, id.UUID, nil)
	}
	if n = sgName(r); n == "" {
		return "Signal " + strings.TrimPrefix(aci, "PNI:")[:4] // not remembered: the name may come later
	}
	a.mu.Lock()
	a.names[aci] = n
	a.mu.Unlock()
	return n
}

// face is the local name of somebody's picture; it is fetched in the background.
func (a *sgAccount) face(cli *signalmeow.Client, r *types.Recipient) string {
	if r == nil {
		return ""
	}
	if r.ContactAvatar.Hash != "" && len(r.ContactAvatar.Image) > 0 {
		name := "sgp_" + safe(r.ContactAvatar.Hash) + ".jpg"
		if _, err := os.Stat(mediaPath(name)); err != nil {
			_ = os.WriteFile(mediaPath(name), r.ContactAvatar.Image, 0o600)
		}
		return "bm:" + name
	}
	p := r.Profile
	if p.AvatarPath == "" || p.AvatarPath == "clear" || p.Key.IsEmpty() {
		return ""
	}
	return a.picture("sgp_"+safe(p.AvatarPath)+".jpg", func(ctx context.Context) ([]byte, error) {
		return cli.DownloadUserAvatar(ctx, p.AvatarPath, p.Key)
	})
}

func (a *sgAccount) picture(name string, get func(context.Context) ([]byte, error)) string {
	a.mu.Lock()
	busy := a.pics[name]
	a.pics[name] = true
	a.mu.Unlock()
	if _, err := os.Stat(mediaPath(name)); err != nil && !busy {
		go func() {
			ctx, cancel := context.WithTimeout(context.Background(), time.Minute)
			defer cancel()
			b, err := get(ctx)
			if err != nil || len(b) == 0 || sgWrite(name, b) != nil {
				a.mu.Lock()
				delete(a.pics, name) // again the next time it is needed
				a.mu.Unlock()
				return
			}
			emit("media", a.id, map[string]any{"key": name})
		}()
	}
	return "bm:" + name
}

func sgWrite(name string, b []byte) error {
	tmp := mediaPath(name + ".part")
	if err := os.WriteFile(tmp, b, 0o600); err != nil {
		return err
	}
	return os.Rename(tmp, mediaPath(name))
}

// sgGroup tells group ids (32 bytes in base64) from people (UUIDs).
func sgGroup(chat string) bool {
	_, err := types.GroupIdentifier(chat).Bytes()
	return err == nil
}

// look finds title and picture of a chat; fresh asks the network again.
func (a *sgAccount) look(chat string, fresh bool) (title, avatar string) {
	cli, err := a.client()
	if err != nil {
		return
	}
	_ = a.db.QueryRow(`SELECT title, avatar FROM booper_chat WHERE chat=?`, chat).Scan(&title, &avatar)
	if title != "" && !fresh {
		return
	}
	ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()
	if sgGroup(chat) {
		g, _, err := cli.RetrieveGroupByID(ctx, types.GroupIdentifier(chat), 0)
		if err != nil || g == nil {
			return
		}
		title, avatar = g.Title, ""
		if g.AvatarPath != "" {
			avatar = a.picture("sgg_"+safe(g.AvatarPath)+".jpg", func(ctx context.Context) ([]byte, error) {
				return cli.DownloadGroupAvatar(ctx, g.AvatarPath, g.GroupMasterKey)
			})
		}
	} else if chat == a.self() {
		title = "Note to self"
	} else {
		if fresh {
			a.mu.Lock()
			delete(a.names, chat)
			a.mu.Unlock()
		}
		title = a.person(chat)
		if id, err := uuid.Parse(chat); err == nil {
			r, _ := cli.ContactByACI(ctx, id)
			avatar = a.face(cli, r)
		}
		if strings.HasPrefix(title, "Signal ") {
			return // only a stand-in
		}
	}
	_, _ = a.db.Exec(`INSERT INTO booper_chat(chat, title, avatar) VALUES(?,?,?) ON CONFLICT(chat) DO UPDATE SET title=excluded.title, avatar=excluded.avatar`, chat, title, avatar)
	return
}

func (a *sgAccount) refresh(chat string) {
	t0, p0 := "", ""
	_ = a.db.QueryRow(`SELECT title, avatar FROM booper_chat WHERE chat=?`, chat).Scan(&t0, &p0)
	t, p := a.look(chat, true)
	if t != "" && t != t0 {
		emit("title", a.id, map[string]any{"chat": chat, "title": t})
	}
	if p != p0 {
		emit("avatar", a.id, map[string]any{"chat": chat, "url": p})
	}
}

func (a *sgAccount) tellNames(ctx context.Context, cli *signalmeow.Client) {
	l, err := cli.Store.RecipientStore.LoadAllContacts(ctx)
	if err != nil {
		return
	}
	a.mu.Lock()
	for _, r := range l {
		if n := sgName(r); n != "" && r.ACI != uuid.Nil {
			a.names[r.ACI.String()] = n
		}
	}
	a.mu.Unlock()
	// chats whose name or picture changed since the last time
	rows, err := a.db.QueryContext(ctx, `SELECT chat FROM booper_msg GROUP BY chat ORDER BY MAX(ts) DESC LIMIT 150`)
	if err != nil {
		return
	}
	var chats []string
	for rows.Next() {
		var c string
		if rows.Scan(&c) == nil {
			chats = append(chats, c)
		}
	}
	_ = rows.Close()
	for _, c := range chats {
		if ctx.Err() != nil {
			return
		}
		a.refresh(c)
		time.Sleep(150 * time.Millisecond)
	}
}

// SignalPeople returns [{id,name,phone,icon}] of the account's contacts.
func SignalPeople(acc string) string {
	type person struct {
		ID    string `json:"id"`
		Name  string `json:"name"`
		Phone string `json:"phone"`
		Icon  string `json:"icon"`
	}
	out := []person{}
	a := sgEnsure(acc)
	if cli, err := a.client(); err == nil {
		l, _ := cli.Store.RecipientStore.LoadAllContacts(context.Background())
		for _, r := range l {
			if n := sgName(r); n != "" && r.ACI != uuid.Nil && r.ACI != cli.Store.ACI && !r.Blocked {
				out = append(out, person{r.ACI.String(), n, r.E164, a.face(cli, r)})
			}
		}
	}
	sort.Slice(out, func(i, j int) bool { return strings.ToLower(out[i].Name) < strings.ToLower(out[j].Name) })
	b, _ := json.Marshal(out)
	return string(b)
}

// SignalOpen prepares a chat with a contact (its id) or a phone number and returns the chat id.
func SignalOpen(acc, who string) (string, error) {
	a := sgEnsure(acc)
	cli, err := a.client()
	if err != nil {
		return "", err
	}
	id, err := a.find(cli, who)
	if err != nil {
		return "", err
	}
	chat := id.String()
	t, p := a.look(chat, false)
	emit("chat", a.id, map[string]any{"chat": jChat{ID: chat, Title: t, Avatar: p, TS: time.Now().UnixMilli(), Time: clock(time.Now())}})
	return chat, nil
}

func (a *sgAccount) find(cli *signalmeow.Client, who string) (libsignalgo.ServiceID, error) {
	who = strings.TrimSpace(who)
	if id, err := libsignalgo.ServiceIDFromString(who); err == nil {
		return id, nil
	}
	digits := regexp.MustCompile(`\D`).ReplaceAllString(who, "")
	n, err := strconv.ParseUint(digits, 10, 64)
	if err != nil || len(digits) < 8 {
		return libsignalgo.EmptyServiceID, fmt.Errorf("not a phone number: %s", who)
	}
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	if r, _ := cli.Store.RecipientStore.LoadRecipientByE164(ctx, "+"+digits); r != nil && r.ACI != uuid.Nil {
		return libsignalgo.NewACIServiceID(r.ACI), nil
	}
	res, err := cli.LookupPhone(ctx, n)
	if err != nil {
		return libsignalgo.EmptyServiceID, err
	}
	hit, ok := res[n]
	if !ok || (hit.ACI == uuid.Nil && hit.PNI == uuid.Nil) {
		return libsignalgo.EmptyServiceID, fmt.Errorf("This number is not on Signal")
	}
	_, _ = cli.Store.RecipientStore.UpdateRecipientE164(ctx, hit.ACI, hit.PNI, "+"+digits)
	if hit.ACI != uuid.Nil {
		return libsignalgo.NewACIServiceID(hit.ACI), nil
	}
	return libsignalgo.NewPNIServiceID(hit.PNI), nil
}

// ---- what is kept on this device ----

func sgID(ts uint64, author string) string { return strconv.FormatUint(ts, 10) + "." + author }

func sgSplit(id string) (ts uint64, author string) {
	t, who, _ := strings.Cut(id, ".")
	ts, _ = strconv.ParseUint(t, 10, 64)
	return ts, who
}

type sgQuerier interface {
	Exec(string, ...any) (sql.Result, error)
}

func (a *sgAccount) keep(db sgQuerier, chat, author string, j jMsg, seen bool) error {
	b, err := json.Marshal(j)
	if err != nil {
		return err
	}
	_, err = db.Exec(`INSERT INTO booper_msg(id, chat, author, ts, rev, seen, body) VALUES(?,?,?,?,?,?,?) ON CONFLICT(id) DO NOTHING`, j.ID, chat, author, j.TS, j.TS, seen, string(b))
	return err
}

// known finds a message by who wrote it and the time others name it by.
func (a *sgAccount) known(author string, ts uint64) (id, chat string, j jMsg, ok bool) {
	var body string
	err := a.db.QueryRow(`SELECT id, chat, body FROM booper_msg WHERE (ts=? OR rev=?) AND author=? LIMIT 1`, int64(ts), int64(ts), author).Scan(&id, &chat, &body)
	return id, chat, j, err == nil && json.Unmarshal([]byte(body), &j) == nil
}

func (a *sgAccount) change(id string, f func(*jMsg)) {
	var body string
	var j jMsg
	if a.db.QueryRow(`SELECT body FROM booper_msg WHERE id=?`, id).Scan(&body) != nil || json.Unmarshal([]byte(body), &j) != nil {
		return
	}
	f(&j)
	b, _ := json.Marshal(j)
	_, _ = a.db.Exec(`UPDATE booper_msg SET body=? WHERE id=?`, string(b), id)
}

func (a *sgAccount) drop(id string) { _, _ = a.db.Exec(`DELETE FROM booper_msg WHERE id=?`, id) }

// history shows the newest messages of a chat, and older ones each further time (limit 100: "load older").
func (a *sgAccount) history(chat string, limit int) {
	if _, err := a.client(); err != nil {
		return
	}
	a.mu.Lock()
	before := a.oldest[chat]
	a.mu.Unlock()
	if limit <= 50 || before == 0 {
		before = 1 << 62
	}
	out := a.page(chat, before, limit)
	if len(out) == 0 {
		return
	}
	a.mu.Lock()
	if old := a.oldest[chat]; old == 0 || out[0].TS < old {
		a.oldest[chat] = out[0].TS
	}
	a.mu.Unlock()
	emit("messages", a.id, map[string]any{"chat": chat, "msgs": out})
}

func (a *sgAccount) page(chat string, before int64, limit int) []jMsg {
	rows, err := a.db.Query(`SELECT body FROM booper_msg WHERE chat=? AND ts<? ORDER BY ts DESC LIMIT ?`, chat, before, limit)
	if err != nil {
		return nil
	}
	defer rows.Close()
	var out []jMsg
	for rows.Next() {
		var b string
		var j jMsg
		if rows.Scan(&b) == nil && json.Unmarshal([]byte(b), &j) == nil {
			at := time.UnixMilli(j.TS)
			j.Time, j.Date = hm(at), dmy(at)
			out = append(out, j)
		}
	}
	for i, k := 0, len(out)-1; i < k; i, k = i+1, k-1 {
		out[i], out[k] = out[k], out[i]
	}
	return out
}

// ---- messages coming in ----

func (a *sgAccount) handle(e events.SignalEvent) {
	defer func() {
		if r := recover(); r != nil {
			emit("error", a.id, map[string]any{"where": "signal", "error": fmt.Sprint(r)})
		}
	}()
	cli, err := a.client()
	if err != nil {
		return
	}
	switch e := e.(type) {
	case *events.ChatEvent:
		sender := e.Info.Sender.String()
		switch m := e.Event.(type) {
		case *signalpb.DataMessage:
			a.incoming(cli, e.Info, sender, m)
		case *signalpb.EditMessage:
			d := m.GetDataMessage()
			id, chat, _, ok := a.known(sender, m.GetTargetSentTimestamp())
			if !ok {
				return
			}
			text := a.text(cli, d)
			_, _ = a.db.Exec(`UPDATE booper_msg SET rev=? WHERE id=?`, int64(d.GetTimestamp()), id)
			a.change(id, func(j *jMsg) { j.Text = text })
			emit("edited", a.id, map[string]any{"chat": chat, "id": id, "text": text})
		case *signalpb.TypingMessage:
			if sender != a.self() {
				emit("typing", a.id, map[string]any{"chat": e.Info.ChatID, "on": m.GetAction() == signalpb.TypingMessage_STARTED})
			}
		}
	case *events.Receipt:
		a.receipt(e)
	case *events.ReadSelf:
		last := map[string]int64{}
		ids := map[string][]string{}
		for _, r := range e.Messages {
			who := sgACI(r.GetSenderAci(), r.GetSenderAciBinary())
			if id, chat, j, ok := a.known(who, r.GetTimestamp()); ok {
				_, _ = a.db.Exec(`UPDATE booper_msg SET seen=1 WHERE chat=? AND ts<=?`, chat, j.TS)
				last[chat] = max(last[chat], j.TS)
				ids[chat] = append(ids[chat], id)
			}
		}
		for chat, ts := range last {
			emit("read", a.id, map[string]any{"chat": chat, "ts": ts, "ids": ids[chat]})
		}
	case *events.Call:
		if e.Outgoing || !e.IsRinging || e.Info.Sender.String() == a.self() {
			return
		}
		at := time.UnixMilli(int64(e.Timestamp))
		sender := e.Info.Sender.String()
		a.arrived(e.Info.ChatID, sender, jMsg{ID: sgID(e.Timestamp, sender), Text: "Call (it can be answered in the Signal app)", Time: hm(at), Date: dmy(at), TS: at.UnixMilli()})
	case *events.ContactList:
		if !e.IsFromDB {
			go a.tellNames(context.Background(), cli)
		}
	case *events.ProfileKeyChanged:
		go a.refresh(e.ACI.String())
	case *events.ACIFound:
		pni, aci := e.PNI.String(), e.ACI.String()
		_, _ = a.db.Exec(`UPDATE booper_msg SET chat=? WHERE chat=?`, aci, pni)
		emit("alias", a.id, map[string]any{"lid": pni, "pn": aci})
	case *events.DeleteForMe:
		for _, g := range e.GetMessageDeletes() {
			ids := map[string][]string{}
			for _, m := range g.GetMessages() {
				if id, chat, _, ok := a.known(sgACI(m.GetAuthorServiceId(), m.GetAuthorServiceIdBinary()), m.GetSentTimestamp()); ok {
					a.drop(id)
					ids[chat] = append(ids[chat], id)
				}
			}
			for chat, l := range ids {
				emit("revoked", a.id, map[string]any{"chat": chat, "ids": l, "mine": true})
			}
		}
	}
}

// sgACI reads a person's id, sent either as text or as bytes (own message of the user: "" never matches).
func sgACI(text string, raw []byte) string {
	if len(raw) == 16 {
		return uuid.UUID(raw).String()
	}
	if len(raw) == 17 {
		if id, err := libsignalgo.ServiceIDFromBytes(raw); err == nil {
			return id.String()
		}
	}
	return strings.ToLower(text)
}

func (a *sgAccount) receipt(e *events.Receipt) {
	level := "read"
	if e.Content.GetType() == signalpb.ReceiptMessage_DELIVERY {
		level = "delivered"
	}
	self := a.self()
	if e.Sender.String() == self {
		return
	}
	ids := map[string][]string{}
	for _, ts := range e.Content.GetTimestamp() {
		id, chat, _, ok := a.known(self, ts)
		if !ok {
			continue
		}
		done := level == "read"
		if sgGroup(chat) {
			now := time.Now().UnixMilli()
			if done {
				_, _ = a.db.Exec(putReceipt, id, e.Sender.String(), 0, now)
			} else {
				_, _ = a.db.Exec(putReceipt, id, e.Sender.String(), now, 0)
			}
			// an open list of readers is brought up to date
			emit("receipt", a.id, map[string]any{"chat": chat, "ids": []string{}, "level": level})
		}
		if done && sgGroup(chat) {
			// in a group it counts as read once everybody has read it
			_, _ = a.db.Exec(`UPDATE booper_msg SET readers=readers+1 WHERE id=?`, id)
			var n int
			_ = a.db.QueryRow(`SELECT readers FROM booper_msg WHERE id=?`, id).Scan(&n)
			if cli, err := a.client(); err == nil {
				if g, _, ok := cli.GroupCache.Get(types.GroupIdentifier(chat)); !ok || n < len(g.Members)-1 {
					continue
				}
			}
		}
		a.change(id, func(j *jMsg) { j.Dl, j.Seen = true, j.Seen || done })
		ids[chat] = append(ids[chat], id)
	}
	for chat, l := range ids {
		emit("receipt", a.id, map[string]any{"chat": chat, "ids": l, "level": level, "ts": time.Now().UnixMilli()})
	}
}

func (a *sgAccount) incoming(cli *signalmeow.Client, info events.MessageInfo, sender string, m *signalpb.DataMessage) {
	chat := info.ChatID
	self := a.self()
	group := sgGroup(chat)
	if !group {
		_, _ = a.db.Exec(`INSERT INTO booper_chat(chat, timer, timerver) VALUES(?,?,?) ON CONFLICT(chat) DO UPDATE SET timer=excluded.timer, timerver=excluded.timerver WHERE excluded.timerver>=timerver`,
			chat, m.GetExpireTimer(), m.GetExpireTimerVersion())
	}
	if g := m.GetGroupV2(); g != nil && len(g.GetGroupChange()) > 0 {
		cli.GroupCache.Delete(types.GroupIdentifier(chat))
		go a.refresh(chat)
	}
	if r := m.GetReaction(); r != nil {
		id, _, _, ok := a.known(sgACI(r.GetTargetAuthorAci(), r.GetTargetAuthorAciBinary()), r.GetTargetSentTimestamp())
		if !ok {
			return
		}
		emoji := r.GetEmoji()
		if r.GetRemove() {
			emoji = ""
		}
		a.change(id, func(j *jMsg) { j.React = emoji })
		who := ""
		if sender != self {
			who = a.person(sender)
		}
		emit("reaction", a.id, map[string]any{"chat": chat, "id": id, "emoji": emoji, "who": who, "mine": sender == self, "ts": int64(m.GetTimestamp())})
		return
	}
	gone, author := uint64(0), sender
	if d := m.GetDelete(); d != nil {
		gone = d.GetTargetSentTimestamp()
	} else if d := m.GetAdminDelete(); d != nil {
		gone, author = d.GetTargetSentTimestamp(), sgACI("", d.GetTargetAuthorAciBinary())
	}
	if gone != 0 {
		if id, _, _, ok := a.known(author, gone); ok {
			a.drop(id)
			emit("revoked", a.id, map[string]any{"chat": chat, "ids": []string{id}, "mine": sender == self})
		}
		return
	}
	if j, ok := a.toMsg(cli, chat, sender, m, true); ok {
		a.arrived(chat, sender, j)
	}
}

// arrived keeps and shows a message, own ones written on another device included.
func (a *sgAccount) arrived(chat, sender string, j jMsg) {
	group := sgGroup(chat)
	j.Out = sender == a.self()
	if group && !j.Out {
		j.Sender = a.person(sender)
	}
	fail(a.id, "keep", a.keep(a.db, chat, sender, j, j.Out))
	title, avatar := a.look(chat, false)
	emit("message", a.id, map[string]any{"chat": chat, "msg": j, "muted": false})
	c := jChat{ID: chat, Title: title, Avatar: avatar, Group: group, Preview: preview(j), TS: j.TS, Time: clock(time.UnixMilli(j.TS))}
	if !j.Out {
		c.Unread = -1
		if group && j.Sender != "" {
			c.Preview = j.Sender + ": " + c.Preview
		}
	}
	emit("chat", a.id, map[string]any{"chat": c})
}

const sgLong = "text/x-signal-plain" // the rest of a text too long for the message itself

// text is the message's text with the names of the people it calls.
func (a *sgAccount) text(cli *signalmeow.Client, m *signalpb.DataMessage) string {
	body := m.GetBody()
	for _, f := range m.GetAttachments() {
		if f.GetContentType() == sgLong {
			ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
			if b, err := signalmeow.DownloadAttachmentWithPointer(ctx, f, nil, nil); err == nil && len(b) > len(body) {
				body = string(b)
			}
			cancel()
		}
	}
	type call struct {
		at, n int
		who   string
	}
	var calls []call
	for _, r := range m.GetBodyRanges() {
		who := ""
		switch v := r.GetAssociatedValue().(type) {
		case *signalpb.BodyRange_MentionAci:
			who = sgACI(v.MentionAci, nil)
		case *signalpb.BodyRange_MentionAciBinary:
			who = sgACI("", v.MentionAciBinary)
		}
		if who != "" {
			calls = append(calls, call{int(r.GetStart()), int(r.GetLength()), who})
		}
	}
	if len(calls) == 0 {
		return body
	}
	sort.Slice(calls, func(i, j int) bool { return calls[i].at > calls[j].at })
	u := utf16.Encode([]rune(body)) // places are counted the way Java counts them
	for _, c := range calls {
		if c.at < 0 || c.n < 0 || c.at+c.n > len(u) {
			continue
		}
		name := utf16.Encode([]rune("@" + a.person(c.who)))
		u = append(append(append([]uint16{}, u[:c.at]...), name...), u[c.at+c.n:]...)
	}
	return string(utf16.Decode(u))
}

func (a *sgAccount) toMsg(cli *signalmeow.Client, chat, sender string, m *signalpb.DataMessage, live bool) (jMsg, bool) {
	at := time.UnixMilli(int64(m.GetTimestamp()))
	self := cli.Store.ACI.String()
	j := jMsg{ID: sgID(m.GetTimestamp(), sender), Out: sender == self, Time: hm(at), Date: dmy(at), TS: at.UnixMilli(), VO: m.GetIsViewOnce()}
	j.Text = a.text(cli, m)
	for _, r := range m.GetBodyRanges() {
		if sgACI(r.GetMentionAci(), r.GetMentionAciBinary()) == self {
			j.Me = !j.Out
		}
	}
	if q := m.GetQuote(); q != nil {
		who := sgACI(q.GetAuthorAci(), q.GetAuthorAciBinary())
		j.QID = sgID(q.GetId(), who)
		if id, _, _, ok := a.known(who, q.GetId()); ok {
			j.QID = id
		}
		j.Quote = a.text(cli, &signalpb.DataMessage{Body: q.Text, BodyRanges: q.BodyRanges})
		if j.Quote == "" && len(q.GetAttachments()) > 0 {
			j.Quote = sgKind(q.GetAttachments()[0].GetContentType())
		}
		j.Me = j.Me || (who == self && !j.Out)
	}
	group := sgGroup(chat)
	n := 0
	key := "sg_" + strconv.FormatUint(m.GetTimestamp(), 10) + "_" + strings.TrimPrefix(sender, "PNI:")[:8] + "_"
	for _, f := range m.GetAttachments() {
		mime := f.GetContentType()
		if mime == sgLong {
			continue
		}
		name := key + strconv.Itoa(n)
		n++
		w, h := int(f.GetWidth()), int(f.GetHeight())
		switch {
		case strings.HasPrefix(mime, "image/") && mime != "image/svg+xml":
			ext := ".jpg"
			if mime == "image/gif" {
				ext = ".gif"
			}
			j.Media = append(j.Media, jMedia{Type: "image", Src: "bm:" + name + ext, W: w, H: h})
			a.fetch(name+ext, f, group, live)
		case strings.HasPrefix(mime, "video/"):
			j.Media = append(j.Media, jMedia{Type: "video", Src: "bm:" + name + ".thumb.jpg", W: w, H: h, Dur: dcLength(float64(f.GetAudioDurationSeconds()))})
			if t := f.GetThumbnail(); len(t) > 0 {
				_ = sgWrite(name+".thumb.jpg", t)
			}
			a.fetch(name+".mp4", f, group, live)
		case strings.HasPrefix(mime, "audio/"):
			j.Media = append(j.Media, jMedia{Type: "audio", Src: "bm:" + name + ".ogg", Dur: dcLength(float64(f.GetAudioDurationSeconds()))})
			a.fetch(name+".ogg", f, group, live)
		default:
			title := f.GetFileName()
			if title == "" {
				title = "file"
			}
			ext := strings.ToLower(filepath.Ext(title))
			if !regexp.MustCompile(`^\.[a-z0-9]{1,6}$`).MatchString(ext) {
				ext = ".bin"
			}
			j.Media = append(j.Media, jMedia{Type: "file", Src: "bm:" + name + ext, Dur: strings.ReplaceAll(title, "|", "_") + "|" + fileSize(int64(f.GetSize()))})
			a.remember(name+ext, f)
		}
	}
	if s := m.GetSticker(); s != nil && s.GetData() != nil {
		name := key + "s.webp"
		j.Media = append(j.Media, jMedia{Type: "sticker", Src: "bm:" + name, W: 160, H: 160})
		a.fetch(name, s.GetData(), false, live)
	}
	if p := m.GetPollCreate(); p != nil {
		j.Text = "📊 " + p.GetQuestion()
		for _, o := range p.GetOptions() {
			j.Text += "\n• " + o
		}
	}
	for _, c := range m.GetContact() {
		n := c.GetName()
		line := strings.TrimSpace(n.GetGivenName() + " " + n.GetFamilyName())
		for _, p := range c.GetNumber() {
			line += "\n" + p.GetValue()
		}
		j.Text = strings.TrimSpace(j.Text + "\n" + line)
	}
	if m.GetPayment() != nil {
		j.Text = "Payment"
	}
	return j, j.Text != "" || len(j.Media) > 0
}

func sgKind(mime string) string {
	switch {
	case strings.HasPrefix(mime, "image/"):
		return "Photo"
	case strings.HasPrefix(mime, "video/"):
		return "Video"
	case strings.HasPrefix(mime, "audio/"):
		return "Voice message"
	}
	return "File"
}

// ---- files ----

// remember keeps where a file is, so that it can be loaded later.
func (a *sgAccount) remember(name string, f *signalpb.AttachmentPointer) {
	if b, err := proto.Marshal(f); err == nil {
		_ = os.WriteFile(mediaPath(name)+".pb", b, 0o600)
	}
}

func (a *sgAccount) fetch(name string, f *signalpb.AttachmentPointer, group, live bool) {
	if _, err := os.Stat(mediaPath(name)); err == nil {
		return
	}
	a.remember(name, f)
	if !live || !autoFor(name) || previewOnly(name, group) {
		if t := f.GetThumbnail(); len(t) > 0 && strings.HasSuffix(name, ".jpg") {
			_ = os.WriteFile(lowMark(name), nil, 0o600)
			_ = sgWrite(name, t)
		}
		return
	}
	go func() {
		for i := 0; i < 4; i++ {
			if a.get(name, f) == nil {
				return
			}
			time.Sleep(time.Duration(2<<i) * time.Second)
		}
	}()
}

var sgSlots = make(chan struct{}, 4)

func (a *sgAccount) get(name string, f *signalpb.AttachmentPointer) error {
	sgSlots <- struct{}{}
	defer func() { <-sgSlots }()
	ctx, cancel := context.WithTimeout(context.Background(), 15*time.Minute)
	defer cancel()
	// history of the phone names a file by the hash of its contents instead of the encrypted one
	hash, _ := os.ReadFile(mediaPath(name) + ".hash")
	b, err := signalmeow.DownloadAttachmentWithPointer(ctx, f, hash, nil)
	if err != nil {
		return err
	}
	if err = sgWrite(name, b); err != nil {
		return err
	}
	_ = os.Remove(lowMark(name))
	emit("media", a.id, map[string]any{"key": name})
	return nil
}

func (a *sgAccount) downloadStored(name string) {
	f := &signalpb.AttachmentPointer{}
	b, err := os.ReadFile(mediaPath(name) + ".pb")
	if err == nil {
		err = proto.Unmarshal(b, f)
	}
	if err == nil {
		err = a.get(name, f)
	}
	if err != nil {
		fail(a.id, "download", err)
		emit("status", a.id, map[string]any{"text": "Download failed (media expired?)"})
	}
}

// ---- sending ----

func (a *sgAccount) deliver(ctx context.Context, cli *signalmeow.Client, chat string, c *signalpb.Content) error {
	if cli.AuthedWS == nil || !cli.IsConnected() {
		return fmt.Errorf("not connected")
	}
	if sgGroup(chat) {
		r, err := cli.SendGroupMessage(ctx, types.GroupIdentifier(chat), c)
		if err != nil {
			return err
		}
		if len(r.SuccessfullySentTo) == 0 && len(r.FailedToSendTo) > 0 {
			return r.FailureError()
		}
		return nil
	}
	id, err := libsignalgo.ServiceIDFromString(chat)
	if err != nil {
		return err
	}
	r := cli.SendMessage(ctx, id, c)
	if !r.WasSuccessful {
		if r.Error != nil {
			return r.Error
		}
		return fmt.Errorf("Signal did not take the message")
	}
	return nil
}

// stamp gives the message its time and the chat's disappearing-message timer; without it the timer would be switched off.
func (a *sgAccount) stamp(cli *signalmeow.Client, chat string, m *signalpb.DataMessage) {
	m.Timestamp = proto.Uint64(uint64(time.Now().UnixMilli()))
	var timer, ver uint32
	if sgGroup(chat) {
		ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cancel()
		if g, _, err := cli.RetrieveGroupByID(ctx, types.GroupIdentifier(chat), 0); err == nil && g != nil {
			timer = g.DisappearingMessagesDuration
		}
	} else {
		_ = a.db.QueryRow(`SELECT timer, timerver FROM booper_chat WHERE chat=?`, chat).Scan(&timer, &ver)
	}
	if timer > 0 {
		m.ExpireTimer = proto.Uint32(timer)
	}
	if ver > 0 {
		m.ExpireTimerVersion = proto.Uint32(ver)
	}
}

const sgBody = 2000 // bytes; the rest travels as a text file, as Signal itself does it

func (a *sgAccount) write(ctx context.Context, cli *signalmeow.Client, m *signalpb.DataMessage, text string) error {
	if text == "" {
		return nil
	}
	if len(text) > sgBody {
		f, err := cli.UploadAttachment(ctx, []byte(text))
		if err != nil {
			return err
		}
		f.ContentType = proto.String(sgLong)
		m.Attachments = append(m.Attachments, f)
		cut := sgBody
		for cut > 0 && text[cut]&0xC0 == 0x80 { // not inside a letter
			cut--
		}
		text = text[:cut]
	}
	m.Body = proto.String(text)
	return nil
}

func (a *sgAccount) quote(m *signalpb.DataMessage, chat, id string) string {
	ts, who := sgSplit(id)
	if ts == 0 {
		return ""
	}
	q := &signalpb.DataMessage_Quote{Id: proto.Uint64(ts), Type: signalpb.DataMessage_Quote_NORMAL.Enum()}
	if u, err := uuid.Parse(who); err == nil {
		q.AuthorAci, q.AuthorAciBinary = proto.String(who), u[:]
	}
	var body string
	var j jMsg
	if a.db.QueryRow(`SELECT body FROM booper_msg WHERE id=? AND chat=?`, id, chat).Scan(&body) == nil && json.Unmarshal([]byte(body), &j) == nil {
		q.Text = proto.String(j.Text)
		if j.Text == "" {
			body = preview(j)
		} else {
			body = j.Text
		}
	}
	m.Quote = q
	return body
}

func (a *sgAccount) sendText(chat, text, replyTo string) (string, error) {
	cli, err := a.client()
	if err != nil {
		return "", err
	}
	ctx, cancel := context.WithTimeout(context.Background(), 90*time.Second)
	defer cancel()
	m := &signalpb.DataMessage{}
	quoted := ""
	if replyTo != "" {
		quoted = a.quote(m, chat, replyTo)
	}
	if err = a.write(ctx, cli, m, text); err != nil {
		return "", err
	}
	sgTag(a.id, chat, m)
	a.stamp(cli, chat, m)
	if err = a.deliver(ctx, cli, chat, signalmeow.WrapDataMessage(m)); err != nil {
		return "", err
	}
	return a.sent(cli, chat, m, jMsg{Text: text, QID: replyTo, Quote: quoted}), nil
}

func (a *sgAccount) sent(cli *signalmeow.Client, chat string, m *signalpb.DataMessage, j jMsg) string {
	at := time.UnixMilli(int64(m.GetTimestamp()))
	self := cli.Store.ACI.String()
	j.ID, j.TS, j.Time, j.Date = sgID(m.GetTimestamp(), self), at.UnixMilli(), hm(at), dmy(at)
	a.arrived(chat, self, j)
	return j.ID
}

func (a *sgAccount) sendMedia(ctx context.Context, chat, mime, name string, data []byte, caption string) (string, error) {
	cli, err := a.client()
	if err != nil {
		return "", err
	}
	doc := strings.HasPrefix(mime, "doc:")
	mime = strings.TrimSuffix(strings.TrimPrefix(mime, "doc:"), ";gif")
	if mime == "" {
		mime = "application/octet-stream"
	}
	f, err := cli.UploadAttachment(ctx, data)
	if err != nil {
		return "", err
	}
	f.ContentType, f.FileName = proto.String(mime), proto.String(name)
	key := "sg_out_" + strconv.FormatInt(time.Now().UnixNano(), 36)
	md := jMedia{}
	switch {
	case doc:
	case mime == "image/webp" && name == "sticker.webp":
		md = jMedia{Type: "sticker", Src: "bm:" + key + ".webp", W: 160, H: 160}
		f.Flags = proto.Uint32(uint32(signalpb.AttachmentPointer_BORDERLESS))
	case strings.HasPrefix(mime, "image/"):
		ext := ".jpg"
		if mime == "image/gif" {
			ext = ".gif"
		}
		md = jMedia{Type: "image", Src: "bm:" + key + ext}
	case strings.HasPrefix(mime, "video/"):
		md = jMedia{Type: "video", Src: "bm:" + key + ".mp4"}
	case strings.HasPrefix(mime, "audio/"):
		md = jMedia{Type: "audio", Src: "bm:" + key + ".ogg"}
		if strings.HasPrefix(name, "voice") {
			f.Flags = proto.Uint32(uint32(signalpb.AttachmentPointer_VOICE_MESSAGE))
			caption = "" // it carries the drawing of the sound, not words
		}
	}
	if md.Type == "" {
		ext := strings.ToLower(filepath.Ext(name))
		if ext == "" {
			ext = ".bin"
		}
		md = jMedia{Type: "file", Src: "bm:" + key + safe(ext), Dur: strings.ReplaceAll(name, "|", "_") + "|" + fileSize(int64(len(data)))}
	}
	if c, _, err := image.DecodeConfig(bytes.NewReader(data)); err == nil && md.Type == "image" {
		md.W, md.H = c.Width, c.Height
		f.Width, f.Height = proto.Uint32(uint32(c.Width)), proto.Uint32(uint32(c.Height))
	}
	m := &signalpb.DataMessage{Attachments: []*signalpb.AttachmentPointer{f}}
	answers, quoted := replyIn(ctx).ID, ""
	if answers != "" {
		quoted = a.quote(m, chat, answers)
	}
	if err = a.write(ctx, cli, m, caption); err != nil {
		return "", err
	}
	sgTag(a.id, chat, m)
	a.stamp(cli, chat, m)
	if err = a.deliver(ctx, cli, chat, signalmeow.WrapDataMessage(m)); err != nil {
		return "", err
	}
	local := strings.TrimPrefix(md.Src, "bm:")
	if sgWrite(local, data) == nil {
		emit("media", a.id, map[string]any{"key": local})
	}
	if md.Type == "video" {
		md.Src = "bm:" + key + ".thumb.jpg"
	}
	return a.sent(cli, chat, m, jMsg{Text: caption, QID: answers, Quote: quoted, Media: []jMedia{md}}), nil
}

func (a *sgAccount) markRead(chat string) {
	cli, err := a.client()
	if err != nil || cli.AuthedWS == nil {
		return
	}
	rows, err := a.db.Query(`SELECT author, rev FROM booper_msg WHERE chat=? AND seen=0 ORDER BY ts DESC LIMIT 200`, chat)
	if err != nil {
		return
	}
	by := map[string][]uint64{}
	for rows.Next() {
		var who string
		var ts int64
		if rows.Scan(&who, &ts) == nil {
			by[who] = append(by[who], uint64(ts))
		}
	}
	_ = rows.Close()
	if len(by) == 0 {
		return
	}
	ctx, cancel := context.WithTimeout(context.Background(), time.Minute)
	defer cancel()
	var own []*signalpb.SyncMessage_Read
	for who, l := range by {
		id, err := libsignalgo.ServiceIDFromString(who)
		if err != nil {
			continue
		}
		if SendReadReceipts { // tells the own devices as well
			if r := cli.SendMessage(ctx, id, signalmeow.ReadReceptMessageForTimestamps(l)); !r.WasSuccessful {
				fail(a.id, "read", r.Error)
				return // stays unread here, it is tried again
			}
			continue
		}
		for _, ts := range l {
			own = append(own, &signalpb.SyncMessage_Read{SenderAci: proto.String(id.UUID.String()), SenderAciBinary: id.UUID[:], Timestamp: proto.Uint64(ts)})
		}
	}
	if len(own) > 0 {
		if r := cli.SendMessage(ctx, cli.Store.ACIServiceID(), signalmeow.WrapSyncMessage(&signalpb.SyncMessage{Read: own})); !r.WasSuccessful {
			return
		}
	}
	_, _ = a.db.Exec(`UPDATE booper_msg SET seen=1 WHERE chat=?`, chat)
}

func (a *sgAccount) react(chat, id, emoji string) {
	cli, err := a.client()
	if err != nil {
		return
	}
	ts, who := sgSplit(id)
	u, err := uuid.Parse(who)
	if err != nil {
		return
	}
	old := ""
	a.change(id, func(j *jMsg) { old, j.React = j.React, emoji })
	r := &signalpb.DataMessage_Reaction{Emoji: proto.String(emoji), Remove: proto.Bool(emoji == ""), TargetAuthorAci: proto.String(who), TargetAuthorAciBinary: u[:], TargetSentTimestamp: proto.Uint64(a.rev(id, ts))}
	if emoji == "" {
		if old == "" {
			return
		}
		r.Emoji = proto.String(old)
	}
	m := &signalpb.DataMessage{Reaction: r, RequiredProtocolVersion: proto.Uint32(uint32(signalpb.DataMessage_REACTIONS))}
	a.stamp(cli, chat, m)
	ctx, cancel := context.WithTimeout(context.Background(), time.Minute)
	defer cancel()
	fail(a.id, "react", a.deliver(ctx, cli, chat, signalmeow.WrapDataMessage(m)))
}

// rev is the time others know the message by after its last edit.
func (a *sgAccount) rev(id string, ts uint64) uint64 {
	var r int64
	if a.db.QueryRow(`SELECT rev FROM booper_msg WHERE id=?`, id).Scan(&r) == nil && r > 0 {
		return uint64(r)
	}
	return ts
}

func (a *sgAccount) deleteMsg(chat, id string) {
	cli, err := a.client()
	if err != nil {
		return
	}
	ts, who := sgSplit(id)
	if who != a.self() {
		return
	}
	m := &signalpb.DataMessage{Delete: &signalpb.DataMessage_Delete{TargetSentTimestamp: proto.Uint64(a.rev(id, ts))}}
	a.stamp(cli, chat, m)
	ctx, cancel := context.WithTimeout(context.Background(), time.Minute)
	defer cancel()
	if err = a.deliver(ctx, cli, chat, signalmeow.WrapDataMessage(m)); err != nil {
		fail(a.id, "delete", err)
		return
	}
	a.drop(id)
	emit("revoked", a.id, map[string]any{"chat": chat, "ids": []string{id}, "mine": true})
}

func (a *sgAccount) editMsg(chat, id, text string) {
	cli, err := a.client()
	if err != nil {
		return
	}
	ts, who := sgSplit(id)
	if who != a.self() {
		return
	}
	ctx, cancel := context.WithTimeout(context.Background(), time.Minute)
	defer cancel()
	m := &signalpb.DataMessage{}
	var body string
	var j jMsg
	if a.db.QueryRow(`SELECT body FROM booper_msg WHERE id=?`, id).Scan(&body) == nil && json.Unmarshal([]byte(body), &j) == nil && j.QID != "" {
		a.quote(m, chat, j.QID) // an edit without it would take the answered message away
	}
	if err = a.write(ctx, cli, m, text); err == nil {
		sgTag(a.id, chat, m)
		a.stamp(cli, chat, m)
		err = a.deliver(ctx, cli, chat, signalmeow.WrapEditMessage(&signalpb.EditMessage{TargetSentTimestamp: proto.Uint64(a.rev(id, ts)), DataMessage: m}))
	}
	if err != nil {
		fail(a.id, "edit", err)
		return
	}
	_, _ = a.db.Exec(`UPDATE booper_msg SET rev=? WHERE id=?`, int64(m.GetTimestamp()), id)
	a.change(id, func(j *jMsg) { j.Text = text })
	emit("edited", a.id, map[string]any{"chat": chat, "id": id, "text": text})
}

func (a *sgAccount) typing(chat string, on bool) {
	cli, err := a.client()
	if err != nil {
		return
	}
	ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()
	_ = a.deliver(ctx, cli, chat, signalmeow.TypingMessage(on))
}

// ---- groups ----

func (a *sgAccount) groupInfoFull(chat string) string {
	cli, err := a.client()
	if err != nil || !sgGroup(chat) {
		return "{}"
	}
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	g, _, err := cli.RetrieveGroupByID(ctx, types.GroupIdentifier(chat), 0)
	if err != nil || g == nil {
		return "{}"
	}
	out := groupInfo{Name: g.Title, Description: g.Description, Announce: g.AnnouncementsOnly}
	if g.AccessControl != nil {
		out.Locked = g.AccessControl.Attributes == signalmeow.AccessControl_ADMINISTRATOR
	}
	for _, p := range g.Members {
		me := p.ACI == cli.Store.ACI
		admin := p.Role == signalmeow.GroupMember_ADMINISTRATOR
		out.IAmAdmin = out.IAmAdmin || (me && admin)
		phone := ""
		if r, _ := cli.Store.RecipientStore.LoadAndUpdateRecipient(ctx, p.ACI, uuid.Nil, nil); r != nil {
			phone = strings.TrimPrefix(r.E164, "+")
		}
		out.People = append(out.People, groupPart{ID: p.ACI.String(), Name: a.person(p.ACI.String()), Phone: phone, Admin: admin, Me: me})
	}
	b, _ := json.Marshal(out)
	return string(b)
}

func (a *sgAccount) groupAction(chat, action, arg string) (string, error) {
	cli, err := a.client()
	if err != nil {
		return "", err
	}
	if !sgGroup(chat) {
		return "", fmt.Errorf("not a group")
	}
	c := &signalmeow.GroupChange{}
	who := func() (uuid.UUID, error) {
		id, err := a.find(cli, arg)
		if err == nil && id.Type != libsignalgo.ServiceIDTypeACI {
			err = fmt.Errorf("Write to this person first, then add them")
		}
		return id.UUID, err
	}
	switch action {
	case "name":
		c.ModifyTitle = &arg
	case "topic":
		c.ModifyDescription = &arg
	case "announce":
		on := arg == "true" || arg == "on" || arg == "1"
		c.ModifyAnnouncementsOnly = &on
	case "locked":
		v := signalmeow.AccessControl_MEMBER
		if arg == "true" || arg == "on" || arg == "1" {
			v = signalmeow.AccessControl_ADMINISTRATOR
		}
		c.ModifyAttributesAccess = &v
	case "add", "remove", "promote", "demote":
		u, err := who()
		if err != nil {
			return "", err
		}
		switch action {
		case "add":
			c.AddMembers = []*signalmeow.AddMember{{GroupMember: signalmeow.GroupMember{ACI: u, Role: signalmeow.GroupMember_DEFAULT}}}
		case "remove":
			c.DeleteMembers = []*uuid.UUID{&u}
		case "promote":
			c.ModifyMemberRoles = []*signalmeow.RoleMember{{ACI: u, Role: signalmeow.GroupMember_ADMINISTRATOR}}
		default:
			c.ModifyMemberRoles = []*signalmeow.RoleMember{{ACI: u, Role: signalmeow.GroupMember_DEFAULT}}
		}
	default:
		return "", fmt.Errorf("not supported on Signal")
	}
	ctx, cancel := context.WithTimeout(context.Background(), time.Minute)
	defer cancel()
	if _, err = cli.UpdateGroup(ctx, c, types.GroupIdentifier(chat)); err != nil {
		return "", err
	}
	go a.refresh(chat)
	return "ok", nil
}

func (a *sgAccount) leave(chat string) {
	cli, err := a.client()
	if err != nil || !sgGroup(chat) {
		return
	}
	ctx, cancel := context.WithTimeout(context.Background(), time.Minute)
	defer cancel()
	me := cli.Store.ACI
	_, err = cli.UpdateGroup(ctx, &signalmeow.GroupChange{DeleteMembers: []*uuid.UUID{&me}}, types.GroupIdentifier(chat))
	fail(a.id, "leave", err)
}

func (a *sgAccount) createGroup(name, members string) (string, error) {
	cli, err := a.client()
	if err != nil {
		return "", err
	}
	g := &signalmeow.Group{
		Title:         name,
		Members:       []*signalmeow.GroupMember{{ACI: cli.Store.ACI, Role: signalmeow.GroupMember_ADMINISTRATOR}},
		AccessControl: &signalmeow.GroupAccessControl{Members: signalmeow.AccessControl_MEMBER, AddFromInviteLink: signalmeow.AccessControl_UNSATISFIABLE, Attributes: signalmeow.AccessControl_MEMBER},
	}
	for _, m := range strings.Split(members, ",") {
		if strings.TrimSpace(m) == "" {
			continue
		}
		id, err := a.find(cli, m)
		if err != nil {
			return "", err
		}
		if id.Type == libsignalgo.ServiceIDTypeACI {
			g.Members = append(g.Members, &signalmeow.GroupMember{ACI: id.UUID, Role: signalmeow.GroupMember_DEFAULT})
		} else {
			g.PendingMembers = append(g.PendingMembers, &signalmeow.PendingMember{ServiceID: id, Role: signalmeow.GroupMember_DEFAULT, AddedByUserID: cli.Store.ACI, Timestamp: uint64(time.Now().UnixMilli())})
		}
	}
	if _, err = signalmeow.PrepareGroupCreation(g); err != nil {
		return "", err
	}
	ctx, cancel := context.WithTimeout(context.Background(), time.Minute)
	defer cancel()
	made, err := cli.CreateGroup(ctx, g)
	if err != nil {
		return "", err
	}
	chat := string(made.GroupIdentifier)
	_, _ = a.db.Exec(`INSERT INTO booper_chat(chat, title) VALUES(?,?) ON CONFLICT(chat) DO UPDATE SET title=excluded.title`, chat, name)
	emit("chat", a.id, map[string]any{"chat": jChat{ID: chat, Title: name, Group: true, TS: time.Now().UnixMilli(), Time: clock(time.Now())}})
	return chat, nil
}

// ---- history handed over by the phone ----

// importBackup turns what the phone sent into ordinary messages and shows the chats.
func (a *sgAccount) importBackup(ctx context.Context, cli *signalmeow.Client) error {
	box := cli.Store.BackupStore
	chats, err := box.GetBackupChats(ctx)
	if err != nil || len(chats) == 0 {
		return err
	}
	people := map[uint64]string{}
	person := func(id uint64) string {
		if p, ok := people[id]; ok {
			return p
		}
		r, _ := box.GetBackupRecipient(ctx, id)
		people[id] = sgRecipient(cli, r)
		return people[id]
	}
	type ready struct {
		c    jChat
		msgs []jMsg
	}
	var list []ready
	for _, c := range chats {
		if ctx.Err() != nil {
			return ctx.Err()
		}
		chat, group, title := "", false, ""
		r, err := box.GetBackupRecipient(ctx, c.RecipientId)
		if err != nil || r == nil {
			continue
		}
		if g := r.GetGroup(); g != nil {
			if len(g.GetMasterKey()) != libsignalgo.GroupMasterKeyLength {
				continue
			}
			key := types.SerializedGroupMasterKey(base64.StdEncoding.EncodeToString(g.GetMasterKey()))
			gid, err := cli.StoreMasterKey(ctx, key)
			if err != nil {
				continue
			}
			chat, group, title = string(gid), true, g.GetSnapshot().GetTitle().GetTitle()
		} else {
			chat = person(c.RecipientId)
			if p := r.GetContact(); p != nil {
				title = sgBackupName(p)
				if title != "" {
					a.mu.Lock()
					a.names[chat] = title
					a.mu.Unlock()
				}
			} else if r.GetSelf() != nil {
				title = "Note to self"
			}
		}
		if chat == "" {
			continue
		}
		_, _ = a.db.ExecContext(ctx, `INSERT INTO booper_chat(chat, title, timer, timerver) VALUES(?,?,?,?) ON CONFLICT(chat) DO UPDATE SET title=excluded.title`,
			chat, title, int64(c.GetExpirationTimerMs()/1000), int64(c.GetExpireTimerVersion()))
		unread, before := 0, time.Time{}
		for {
			items, err := box.GetBackupChatItems(ctx, c.Id, before, false, 500)
			if err != nil {
				return err
			}
			var batch []func(sgQuerier) error
			for _, it := range items {
				who := person(it.AuthorId)
				if who == "" {
					continue
				}
				m, reactions, hashes := sgFromBackup(it)
				if m == nil {
					continue
				}
				if q := it.GetStandardMessage().GetQuote(); q != nil && m.Quote != nil {
					m.Quote.AuthorAci = proto.String(person(q.GetAuthorId()))
				}
				j, ok := a.toMsg(cli, chat, who, m, false)
				if !ok {
					continue
				}
				for i, h := range hashes {
					if len(h) > 0 {
						for _, md := range j.Media {
							n := strings.TrimPrefix(strings.Replace(md.Src, ".thumb.jpg", ".mp4", 1), "bm:")
							if strings.Contains(n, "_"+i+".") {
								_ = os.WriteFile(mediaPath(n)+".hash", h, 0o600)
							}
						}
					}
				}
				if group && !j.Out {
					j.Sender = a.person(who)
				}
				for _, x := range reactions {
					j.React = x.GetEmoji()
				}
				seen := true
				if in := it.GetIncoming(); in != nil {
					seen = in.GetRead()
				} else if out := it.GetOutgoing(); out != nil && len(out.GetSendStatus()) > 0 {
					j.Dl, j.Seen = true, true
					for _, s := range out.GetSendStatus() {
						read := s.GetRead() != nil || s.GetViewed() != nil
						j.Seen = j.Seen && read
						j.Dl = j.Dl && (read || s.GetDelivered() != nil)
					}
				}
				if !seen {
					unread++
				}
				batch = append(batch, func(q sgQuerier) error { return a.keep(q, chat, who, j, seen) })
			}
			if len(batch) > 0 {
				tx, err := a.db.BeginTx(ctx, nil)
				if err != nil {
					return err
				}
				for _, f := range batch {
					if err = f(tx); err != nil {
						_ = tx.Rollback()
						return err
					}
				}
				if err = tx.Commit(); err != nil {
					return err
				}
			}
			if len(items) < 500 {
				break
			}
			before = time.UnixMilli(int64(items[len(items)-1].DateSent))
		}
		msgs := a.page(chat, 1<<62, 50)
		if len(msgs) == 0 {
			continue
		}
		last := msgs[len(msgs)-1]
		p := preview(last)
		if group && !last.Out && last.Sender != "" {
			p = last.Sender + ": " + p
		}
		list = append(list, ready{jChat{ID: chat, Title: title, Preview: p, Group: group, Unread: unread, TS: last.TS, Time: clock(time.UnixMilli(last.TS))}, msgs})
	}
	sort.Slice(list, func(i, j int) bool { return list[i].c.TS > list[j].c.TS })
	for _, r := range list {
		if r.c.Title == "" {
			r.c.Title, r.c.Avatar = a.look(r.c.ID, true)
		}
		emit("messages", a.id, map[string]any{"chat": r.c.ID, "msgs": r.msgs})
		emit("chat", a.id, map[string]any{"chat": r.c})
	}
	return box.ClearBackup(ctx)
}

func sgRecipient(cli *signalmeow.Client, r *backuppb.Recipient) string {
	if r.GetSelf() != nil {
		return cli.Store.ACI.String()
	}
	if c := r.GetContact(); c != nil {
		if len(c.GetAci()) == 16 {
			return uuid.UUID(c.GetAci()).String()
		}
		if len(c.GetPni()) == 16 {
			return libsignalgo.NewPNIServiceID(uuid.UUID(c.GetPni())).String()
		}
	}
	return ""
}

func sgBackupName(c *backuppb.Contact) string {
	for _, n := range []string{
		c.GetNickname().GetGiven() + " " + c.GetNickname().GetFamily(),
		c.GetSystemGivenName() + " " + c.GetSystemFamilyName(),
		c.GetProfileGivenName() + " " + c.GetProfileFamilyName(),
	} {
		if n = strings.TrimSpace(n); n != "" {
			return n
		}
	}
	if c.GetE164() != 0 {
		return "+" + strconv.FormatUint(c.GetE164(), 10)
	}
	return ""
}

// sgFromBackup reads one item of the handed-over history. The third result has the content hashes of its files by number ("s": sticker).
func sgFromBackup(it *backuppb.ChatItem) (*signalpb.DataMessage, []*backuppb.Reaction, map[string][]byte) {
	m := &signalpb.DataMessage{Timestamp: proto.Uint64(it.DateSent)}
	hashes := map[string][]byte{}
	add := func(f *backuppb.FilePointer, flag backuppb.MessageAttachment_Flag, slot string) *signalpb.AttachmentPointer {
		p := &signalpb.AttachmentPointer{ContentType: f.ContentType, FileName: f.FileName, Width: f.Width, Height: f.Height, AudioDurationSeconds: f.AudioDurationSeconds}
		if flag == backuppb.MessageAttachment_VOICE_MESSAGE {
			p.Flags = proto.Uint32(uint32(signalpb.AttachmentPointer_VOICE_MESSAGE))
		}
		if l := f.GetLocatorInfo(); l != nil {
			p.Key, p.Size, p.Digest = l.GetKey(), proto.Uint32(l.GetSize()), l.GetEncryptedDigest()
			if l.TransitCdnKey != nil {
				p.AttachmentIdentifier = &signalpb.AttachmentPointer_CdnKey{CdnKey: l.GetTransitCdnKey()}
				p.CdnNumber = l.TransitCdnNumber
			}
			hashes[slot] = l.GetPlaintextHash()
		}
		return p
	}
	words := func(t *backuppb.Text) (*string, []*signalpb.BodyRange) {
		var l []*signalpb.BodyRange
		for _, r := range t.GetBodyRanges() {
			if who := r.GetMentionAci(); len(who) > 0 {
				l = append(l, &signalpb.BodyRange{Start: proto.Uint32(r.GetStart()), Length: proto.Uint32(r.GetLength()), AssociatedValue: &signalpb.BodyRange_MentionAciBinary{MentionAciBinary: who}})
			}
		}
		return proto.String(t.GetBody()), l
	}
	if s := it.GetStandardMessage(); s != nil {
		m.Body, m.BodyRanges = words(s.GetText())
		for i, f := range s.GetAttachments() {
			if f.GetPointer() != nil {
				m.Attachments = append(m.Attachments, add(f.GetPointer(), f.GetFlag(), strconv.Itoa(i)))
			}
		}
		if q := s.GetQuote(); q != nil && q.GetTargetSentTimestamp() > 0 {
			d := &signalpb.DataMessage_Quote{Id: proto.Uint64(q.GetTargetSentTimestamp())}
			d.Text, d.BodyRanges = words(q.GetText())
			for _, f := range q.GetAttachments() {
				d.Attachments = append(d.Attachments, &signalpb.DataMessage_Quote_QuotedAttachment{ContentType: proto.String(f.GetContentType())})
			}
			m.Quote = d
		}
		return m, s.GetReactions(), hashes
	}
	if s := it.GetStickerMessage(); s != nil && s.GetSticker().GetData() != nil {
		m.Sticker = &signalpb.DataMessage_Sticker{Data: add(s.GetSticker().GetData(), 0, "s")}
		return m, s.GetReactions(), hashes
	}
	if s := it.GetPoll(); s != nil {
		p := &signalpb.DataMessage_PollCreate{Question: proto.String(s.GetQuestion())}
		for _, o := range s.GetOptions() {
			p.Options = append(p.Options, o.GetOption())
		}
		m.PollCreate = p
		return m, nil, hashes
	}
	if s := it.GetContactMessage(); s != nil {
		c := &signalpb.DataMessage_Contact{Name: &signalpb.DataMessage_Contact_Name{GivenName: proto.String(s.GetContact().GetName().GetGivenName()), FamilyName: proto.String(s.GetContact().GetName().GetFamilyName())}}
		for _, n := range s.GetContact().GetNumber() {
			c.Number = append(c.Number, &signalpb.DataMessage_Contact_Phone{Value: proto.String(n.GetValue())})
		}
		m.Contact = []*signalpb.DataMessage_Contact{c}
		return m, s.GetReactions(), hashes
	}
	return nil, nil, nil
}
