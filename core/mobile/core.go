// Package mobile is Booper's on-device bridge core, exported to Android with gomobile.
// Every network runs natively in-process (no server, no WebView). Events go to Kotlin as JSON.
package mobile

import (
	"context"
	"encoding/json"
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"
)

// Listener is implemented in Kotlin.
type Listener interface {
	OnEvent(json string)
}

var (
	listener Listener
	dataDir  string
	mediaDir string
	mu       sync.Mutex
	wa       = map[string]*waAccount{}
	tgs      = map[string]*tgAccount{}
)

// Init must be called once before anything else.
func Init(data, media string, l Listener) {
	dataDir, mediaDir, listener = data, media, l
	_ = os.MkdirAll(dataDir, 0o700)
	_ = os.MkdirAll(mediaDir, 0o700)
}

// SetTimezone makes all formatted times follow the device clock (Go on Android defaults to UTC).
func SetTimezone(name string, offsetSec int) {
	if loc, err := time.LoadLocation(name); err == nil && name != "" {
		time.Local = loc
		return
	}
	time.Local = time.FixedZone(name, offsetSec)
}

// ---- JSON payloads shared with Kotlin ----

type jChat struct {
	ID      string `json:"id"`
	Title   string `json:"title"`
	Preview string `json:"preview"`
	Time    string `json:"time"`
	Unread  int    `json:"unread"`
	Avatar  string `json:"avatar"`
	Muted   bool   `json:"muted"`
	Group   bool   `json:"group"`
	TS      int64  `json:"ts"`
}

type jMedia struct {
	Type string `json:"type"`
	Src  string `json:"src"`
	W    int    `json:"w"`
	H    int    `json:"h"`
	Dur  string `json:"dur"`
}

// jReact is the reaction of one person; W is empty outside groups.
type jReact struct {
	E string `json:"e"`
	W string `json:"w,omitempty"`
	M bool   `json:"m,omitempty"`
}

type jMsg struct {
	ID     string   `json:"id"`
	Out    bool     `json:"out"`
	Text   string   `json:"text"`
	Time   string   `json:"time"`
	Date   string   `json:"date"`
	Sender string   `json:"sender"`
	Media  []jMedia `json:"media"`
	Quote  string   `json:"quote"`
	React  string   `json:"react"`
	Reacts []jReact `json:"reacts,omitempty"`
	TS     int64    `json:"ts"`
	VO     bool     `json:"vo,omitempty"`
	QID    string   `json:"qid,omitempty"` // the message this one answers
	Me     bool     `json:"me,omitempty"`  // names the user or answers one of their messages
	Seen   bool     `json:"seen,omitempty"`
	Dl     bool     `json:"dl,omitempty"`
	SeenAt int64    `json:"seenAt,omitempty"`
	DlAt   int64    `json:"dlAt,omitempty"`
	Fwd    int      `json:"fwd,omitempty"`  // how often it was passed on
	From   string   `json:"from,omitempty"` // the channel it was passed on from
	Exp    *int64   `json:"exp,omitempty"`  // the chat's timer in seconds as this message tells it
}

func emit(typ, acc string, payload map[string]any) {
	if listener == nil {
		return
	}
	if payload == nil {
		payload = map[string]any{}
	}
	payload["type"] = typ
	payload["acc"] = acc
	b, err := json.Marshal(payload)
	if err != nil {
		return
	}
	listener.OnEvent(string(b))
}

func state(acc string, loggedIn bool, text, self string) {
	emit("state", acc, map[string]any{"loggedIn": loggedIn, "text": text, "self": self})
}

func fail(acc, where string, err error) {
	if err != nil {
		emit("error", acc, map[string]any{"where": where, "error": err.Error()})
	}
}

func clock(t time.Time) string {
	if t.IsZero() {
		return ""
	}
	t = t.Local()
	now := time.Now()
	if t.YearDay() == now.YearDay() && t.Year() == now.Year() {
		return t.Format("15:04")
	}
	y := now.AddDate(0, 0, -1)
	if t.YearDay() == y.YearDay() && t.Year() == y.Year() {
		return "Yesterday"
	}
	if now.Sub(t) < 6*24*time.Hour {
		return t.Format("Mon")
	}
	return t.Format("02.01.2006")
}

func hm(t time.Time) string  { return t.Local().Format("15:04") }
func dmy(t time.Time) string { return t.Local().Format("02.01.2006") }
func safe(s string) string {
	return strings.NewReplacer("/", "_", ":", "_", "@", "_", "\\", "_").Replace(s)
}
func mediaPath(k string) string { return filepath.Join(mediaDir, k) }
func durStr(sec int) string     { return fmt.Sprintf("%02d:%02d", sec/60, sec%60) }

// ViewOnceOpened is called when a view-once message was opened here.
func ViewOnceOpened(acc, network, chat, id string) error {
	if network == "telegram" {
		return tgEnsure(acc).viewed(id)
	}
	return nil
}

// StopLocation ends a live location.
func StopLocation(acc, network, chat string) error {
	if network == "telegram" {
		return tgEnsure(acc).stopLocation(chat)
	}
	return nil // on WhatsApp it ends when no more updates come
}

// liveText is a live location: where, when it was last heard of (t) and for how many seconds it is shared (p, 0 unknown).
func liveText(lat, lng float64, at time.Time, period int) string {
	return fmt.Sprintf("Location Live location https://maps.google.com/?q=%f,%f&t=%d&p=%d", lat, lng, at.Unix(), period)
}

func preview(m jMsg) string {
	if m.VO {
		return "View-once message"
	}
	if strings.HasPrefix(m.Text, "Poll: ") && strings.Contains(m.Text, "\n") {
		return m.Text[:strings.Index(m.Text, "\n")]
	}
	if strings.HasPrefix(m.Text, "Location ") && strings.Contains(m.Text, "maps.google.com") {
		if strings.HasPrefix(m.Text, "Location Live") {
			return "Live location"
		}
		return "Location"
	}
	if m.Text != "" {
		return m.Text
	}
	for _, md := range m.Media {
		switch md.Type {
		case "image":
			return "Photo"
		case "video":
			return "Video"
		case "audio":
			return "Voice message"
		case "sticker":
			return "Sticker"
		case "file":
			return "File: " + strings.SplitN(md.Dur, "|", 2)[0]
		}
	}
	return ""
}

// ---- generic entry points (dispatch by account) ----

// Connect starts an already-configured account (called on app start).
func Connect(acc, network string) {
	switch network {
	case "whatsapp":
		go func() { fail(acc, "connect", waEnsure(acc).connect()) }()
	case "telegram":
		go func() { fail(acc, "connect", tgEnsure(acc).start()) }()
	case "instagram":
		go func() { fail(acc, "connect", igEnsure(acc).connect()) }()
	case "discord":
		go dcEnsure(acc).connect()
	case "signal":
		go func() { fail(acc, "connect", sgEnsure(acc).connect()) }()
	}
}

// Pause ends the connection of an account and keeps its login; Connect brings it back.
func Pause(acc, network string) {
	switch network {
	case "whatsapp":
		a := waEnsure(acc)
		if a.client != nil {
			a.client.Disconnect()
		}
	case "telegram":
		tgEnsure(acc).pause()
	case "instagram":
		a := igEnsure(acc)
		a.mu.Lock()
		if a.stop != nil {
			close(a.stop)
			a.stop = nil
		}
		a.mu.Unlock()
	case "discord":
		a := dcEnsure(acc)
		a.mu.Lock()
		if a.stop != nil {
			a.stop()
			a.stop = nil
		}
		a.mu.Unlock()
	case "signal":
		sgEnsure(acc).pause()
	}
}

// SendText sends a text message. Returns the new message id.
func SendText(acc, network, chat, text, replyTo string) (string, error) {
	switch network {
	case "whatsapp":
		return waEnsure(acc).sendText(chat, text, replyTo)
	case "telegram":
		return tgEnsure(acc).sendText(chat, text, replyTo)
	case "instagram":
		return igEnsure(acc).sendText(chat, text, replyTo)
	case "discord":
		return dcEnsure(acc).sendText(chat, text, replyTo)
	case "signal":
		return sgEnsure(acc).sendText(chat, text, replyTo)
	}
	return "", fmt.Errorf("unsupported network %s", network)
}

// SendMedia uploads and sends a file (image/video/audio/document).
func SendMedia(acc, network, chat, mime, name string, data []byte, caption string) (string, error) {
	switch network {
	case "whatsapp":
		return waEnsure(acc).sendMedia(chat, mime, name, data, caption)
	case "telegram":
		return tgEnsure(acc).sendMedia(chat, mime, name, data, caption)
	case "instagram":
		return igEnsure(acc).sendMedia(chat, mime, name, data, caption)
	case "discord":
		return dcEnsure(acc).sendMedia(context.Background(), chat, mime, name, data, caption)
	case "signal":
		return sgEnsure(acc).sendMedia(context.Background(), chat, mime, name, data, caption)
	}
	return "", fmt.Errorf("unsupported network %s", network)
}

// MarkRead marks the chat as read on the network (sends read receipts).
func MarkRead(acc, network, chat string) {
	switch network {
	case "whatsapp":
		go waEnsure(acc).markRead(chat)
	case "telegram":
		go tgEnsure(acc).markRead(chat)
	case "instagram":
		go igEnsure(acc).markRead(chat)
	case "discord":
		go dcEnsure(acc).markRead(chat)
	case "signal":
		go sgEnsure(acc).markRead(chat)
	}
}

// React sends an emoji reaction.
func React(acc, network, chat, msgID, emoji string) {
	switch network {
	case "whatsapp":
		go waEnsure(acc).react(chat, msgID, emoji)
	case "telegram":
		go tgEnsure(acc).react(chat, msgID, emoji)
	case "instagram":
		go igEnsure(acc).react(chat, msgID, emoji)
	case "discord":
		go dcEnsure(acc).react(chat, msgID, emoji)
	case "signal":
		go sgEnsure(acc).react(chat, msgID, emoji)
	}
}

// LoadHistory asks for older messages (emitted as "messages").
func LoadHistory(acc, network, chat string, limit int) {
	switch network {
	case "telegram":
		go tgEnsure(acc).history(chat, limit)
	case "instagram":
		go igEnsure(acc).history(chat, limit)
	case "discord":
		go dcEnsure(acc).history(chat, limit)
	case "signal":
		go sgEnsure(acc).history(chat, limit)
	case "whatsapp":
		go waEnsure(acc).history(chat, limit)
	}
}

// Logout logs out and deletes the local session.
func Logout(acc, network string) {
	switch network {
	case "whatsapp":
		waEnsure(acc).logout()
	case "telegram":
		tgEnsure(acc).logout()
	case "instagram":
		igEnsure(acc).logout()
	case "discord":
		dcEnsure(acc).logout()
	case "signal":
		sgEnsure(acc).logout()
	}
}

// Version of the core, for the About screen.
func Version() string {
	return "booper-core 0.2 (whatsmeow + gotd + instagram private api + discord + signalmeow)"
}

// JoinLink joins a group/channel from an invite link (chat.whatsapp.com/…, t.me/+…, t.me/joinchat/…, t.me/name).
// Returns the chat id that was joined.
func JoinLink(acc, network, link string) (string, error) {
	switch network {
	case "whatsapp":
		return waEnsure(acc).join(link)
	case "telegram":
		return tgEnsure(acc).join(link)
	case "discord":
		return dcEnsure(acc).join(link)
	}
	return "", fmt.Errorf("unsupported network %s", network)
}

var (
	autoPhotos = true
	autoVideos = true
	autoAudio  = true
)

// SetAutoDownload controls which media kinds are downloaded automatically.
func SetAutoDownload(photos, videos, audio bool) {
	autoPhotos, autoVideos, autoAudio = photos, videos, audio
}

// autoGroups: photos and videos of groups are downloaded without a tap too. Off: only a small preview is shown.
var autoGroups = false

// SetAutoGroups controls whether photos and videos of groups download automatically.
func SetAutoGroups(on bool) { autoGroups = on }

// previewOnly tells whether a file of a group chat waits for a tap.
func previewOnly(name string, group bool) bool {
	return group && !autoGroups && (strings.HasSuffix(name, ".jpg") || strings.HasSuffix(name, ".mp4"))
}

// lowMark names the empty file that says "name holds only the small preview so far".
func lowMark(name string) string { return mediaPath(name + ".lq") }

func autoFor(name string) bool {
	switch {
	case strings.HasSuffix(name, ".mp4"):
		return autoVideos
	case strings.HasSuffix(name, ".ogg"):
		return autoAudio
	default:
		return autoPhotos
	}
}

// SendReadReceipts controls whether opening a WhatsApp chat tells the sender "read". Default off.
var SendReadReceipts = false

// ResolveLids maps WhatsApp LID chat ids ("a@lid,b@lid") to phone-number ids; answers "lid=pn" pairs separated by commas.
func ResolveLids(acc, ids string) string {
	return waEnsure(acc).resolveLids(ids)
}

// DeleteMessage deletes one of the user's own messages for everyone.
func DeleteMessage(acc, network, chat, msgID string) {
	switch network {
	case "whatsapp":
		go waEnsure(acc).deleteMsg(chat, msgID)
	case "telegram":
		go tgEnsure(acc).deleteMsg(chat, msgID)
	case "discord":
		go dcEnsure(acc).deleteMsg(chat, msgID)
	case "signal":
		go sgEnsure(acc).deleteMsg(chat, msgID)
	}
}

// EditMessage edits one of the user's own messages.
func EditMessage(acc, network, chat, msgID, text string) {
	switch network {
	case "whatsapp":
		go waEnsure(acc).editMsg(chat, msgID, text)
	case "telegram":
		go tgEnsure(acc).editMsg(chat, msgID, text)
	case "discord":
		go dcEnsure(acc).editMsg(chat, msgID, text)
	case "signal":
		go sgEnsure(acc).editMsg(chat, msgID, text)
	}
}

// FetchAvatars fetches missing profile pictures for the given chat ids (comma separated).
func FetchAvatars(acc, network, ids string) {
	if network == "whatsapp" {
		go waEnsure(acc).fetchAvatarsSeq(strings.Split(ids, ","))
	}
}

// RefreshPictures looks for changed profile pictures of chats that have one already (WhatsApp; the others tell by themselves).
func RefreshPictures(acc, network, ids string) {
	if network == "whatsapp" {
		go waEnsure(acc).refreshPics(strings.Split(ids, ","))
	}
}

// LeaveChat leaves a group or channel.
func LeaveChat(acc, network, chat string) {
	if network == "telegram" {
		go tgEnsure(acc).leave(chat)
	}
	if network == "whatsapp" {
		go waEnsure(acc).leave(chat)
	}
	if network == "discord" {
		go dcEnsure(acc).leave(chat)
	}
	if network == "signal" {
		go sgEnsure(acc).leave(chat)
	}
}

// DownloadMedia re-downloads a media file of an old message on request.
func DownloadMedia(acc, network, name string) {
	// a picture already fetched for its preview is only moved into place
	if p := mediaPath(name); os.Rename(p+".full", p) == nil {
		_ = os.Remove(lowMark(name))
		emit("media", acc, map[string]any{"key": name})
		return
	}
	switch network {
	case "whatsapp":
		go waEnsure(acc).downloadStored(name)
	case "telegram":
		go tgEnsure(acc).downloadStored(name)
	case "discord":
		go dcEnsure(acc).downloadStored(name)
	case "signal":
		go sgEnsure(acc).downloadStored(name)
	}
}

// SharpPreview fetches a waiting WhatsApp picture for a clear preview, without counting it as loaded.
func SharpPreview(acc, network, name string) {
	if network == "whatsapp" {
		go waEnsure(acc).sharpen(name)
	}
}

// CreateGroup creates a group and returns its chat id; members are comma separated phone numbers (WhatsApp),
// @usernames or u<id> (Telegram), usernames or thread:<id> of a private chat (Instagram), friends' names or ids (Discord).
func CreateGroup(acc, network, name, members string) (string, error) {
	switch network {
	case "whatsapp":
		return waEnsure(acc).createGroup(name, members)
	case "telegram":
		return tgEnsure(acc).createGroup(name, members)
	case "instagram":
		return igEnsure(acc).createGroup(name, members)
	case "discord":
		return dcEnsure(acc).createGroup(name, members)
	case "signal":
		return sgEnsure(acc).createGroup(name, members)
	}
	return "", fmt.Errorf("not supported")
}

// Typing tells the other side that the user is (not) typing.
// ChatOpen is called when a chat is opened (on=true) or left. WhatsApp only sends "typing…"
// to a linked device that is online and subscribed to the contact, like WhatsApp Web does.
func ChatOpen(acc, network, chat string, on bool) {
	switch network {
	case "whatsapp":
		go waEnsure(acc).chatOpen(chat, on)
	case "telegram":
		if on {
			go tgEnsure(acc).askPresence([]string{chat})
		}
	case "discord":
		if on {
			go dcEnsure(acc).chatOpen(chat)
		}
	}
}

func Typing(acc, network, chat string, on bool) {
	if network == "whatsapp" {
		go waEnsure(acc).typing(chat, on)
	}
	if network == "discord" && on {
		go dcEnsure(acc).typing(chat)
	}
	if network == "signal" {
		go sgEnsure(acc).typing(chat, on)
	}
}

// SendLocation sends coordinates (WhatsApp). live=true streams a live location; seq starts at 1.
func SendLocation(acc, network, chat string, lat, lng float64, live bool, seq int64, period int) error {
	if network == "whatsapp" {
		return waEnsure(acc).sendLocation(chat, lat, lng, live, seq, period)
	}
	if network == "telegram" {
		return tgEnsure(acc).sendLocation(chat, lat, lng, live, seq, period)
	}
	return fmt.Errorf("not supported")
}

// SendViewOnce sends a photo/video as a WhatsApp view-once message.
func SendViewOnce(acc, network, chat, mime, name string, data []byte, caption string) (string, error) {
	if network == "whatsapp" {
		return waEnsure(acc).sendMediaVO(chat, mime, name, data, caption, true)
	}
	if network == "telegram" {
		return tgEnsure(acc).sendMediaVO(chat, mime, name, data, caption, true)
	}
	return SendMedia(acc, network, chat, mime, name, data, caption)
}

// SetMyName changes the account's own profile name on WhatsApp.
func SetMyName(acc, network, name string) error {
	if network != "whatsapp" {
		return fmt.Errorf("not supported")
	}
	return waEnsure(acc).setMyName(name)
}

// GroupDetails returns {"description":...,"people":[{name,phone,admin}]} for a WhatsApp group.
func GroupDetails(acc, network, chat string) string {
	switch network {
	case "whatsapp":
		return waEnsure(acc).groupInfoFull(chat)
	case "telegram":
		return tgEnsure(acc).groupInfoFull(chat)
	case "signal":
		return sgEnsure(acc).groupInfoFull(chat)
	}
	return "{}"
}

// GroupAction manages a group: action is name, topic, add, remove, promote, demote, invite, revoke, announce, locked.
// For member actions arg is a phone number / JID (WhatsApp) or @username / u<id> (Telegram). Returns "ok" or the invite link.
func GroupAction(acc, network, chat, action, arg string) (string, error) {
	switch network {
	case "whatsapp":
		return waEnsure(acc).groupAction(chat, action, arg)
	case "telegram":
		return tgEnsure(acc).groupAction(chat, action, arg)
	case "signal":
		return sgEnsure(acc).groupAction(chat, action, arg)
	}
	return "", fmt.Errorf("not supported on %s", network)
}

// SendSticker sends a webp sticker (WhatsApp: real sticker; others: as an image).
func SendSticker(acc, network, chat string, data []byte) (string, error) {
	if network == "whatsapp" {
		return waEnsure(acc).sendSticker(chat, data)
	}
	return SendMedia(acc, network, chat, "image/webp", "sticker.webp", data, "")
}

// Communities returns [{id,name,groups:[jid]}] for a WhatsApp account.
func Communities(acc, network string) string {
	if network == "whatsapp" {
		return waEnsure(acc).communities()
	}
	return "[]"
}

var (
	upMu     sync.Mutex
	upCancel = map[string]context.CancelFunc{}
)

// SendMediaC uploads and sends media like SendMedia, but the upload can be aborted with CancelUpload(token).
func SendMediaC(token, acc, network, chat, mime, name string, data []byte, caption string, viewOnce bool) (string, error) {
	ctx, cancel := context.WithCancel(context.Background())
	upMu.Lock()
	upCancel[token] = cancel
	upMu.Unlock()
	defer func() {
		upMu.Lock()
		delete(upCancel, token)
		upMu.Unlock()
		cancel()
	}()
	ctx = withReply(ctx, token)
	switch network {
	case "whatsapp":
		return waEnsure(acc).sendMediaCtx(ctx, chat, mime, name, data, caption, viewOnce)
	case "telegram":
		return tgEnsure(acc).sendMediaCtx(ctx, chat, mime, name, data, caption, viewOnce)
	case "instagram":
		return igEnsure(acc).sendMediaCtx(ctx, chat, mime, name, data, caption)
	case "discord":
		return dcEnsure(acc).sendMedia(ctx, chat, mime, name, data, caption)
	case "signal":
		return sgEnsure(acc).sendMedia(ctx, chat, mime, name, data, caption)
	}
	return SendMedia(acc, network, chat, mime, name, data, caption)
}

// SendFileC is SendMediaC for a file on the phone: it is read here, outside the small memory Android gives the app's own objects.
func SendFileC(token, acc, network, chat, mime, name, path, caption string, viewOnce bool) (string, error) {
	data, err := os.ReadFile(path)
	if err != nil {
		return "", err
	}
	return SendMediaC(token, acc, network, chat, mime, name, data, caption, viewOnce)
}

// CancelUpload aborts a running SendMediaC upload.
func CancelUpload(token string) {
	upMu.Lock()
	c := upCancel[token]
	upMu.Unlock()
	if c != nil {
		c()
	}
}
