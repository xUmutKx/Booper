// Package mobile is Booper's on-device bridge core, exported to Android with gomobile.
// Every network runs natively in-process (no server, no WebView). Events go to Kotlin as JSON.
package mobile

import (
	"encoding/json"
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"

	"go.mau.fi/whatsmeow/types"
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
	// shared posts/videos: the post's web link and a directly playable video, when known
	URL   string `json:"url,omitempty"`
	Video string `json:"video,omitempty"`
}

type jMsg struct {
	ID        string   `json:"id"`
	Out       bool     `json:"out"`
	Text      string   `json:"text"`
	Time      string   `json:"time"`
	Date      string   `json:"date"`
	Sender    string   `json:"sender"`
	Media     []jMedia `json:"media"`
	Quote     string   `json:"quote"`
	QuoteFrom string   `json:"quoteFrom,omitempty"`
	QuoteID   string   `json:"quoteId,omitempty"`
	React     string   `json:"react"`
	TS        int64    `json:"ts"`
	VO        bool     `json:"vo,omitempty"`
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

func preview(m jMsg) string {
	if m.VO {
		return "View-once message"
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
			return "Document: " + strings.SplitN(md.Dur, "|", 2)[0]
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
	}
}

// LoadHistory asks for older messages (emitted as "messages").
func LoadHistory(acc, network, chat string, limit int) {
	switch network {
	case "telegram":
		go tgEnsure(acc).history(chat, limit)
	case "instagram":
		go igEnsure(acc).history(chat, limit)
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
	}
}

// Version of the core, for the About screen.
func Version() string { return "booper-core 0.2 (whatsmeow + gotd + instagram private api)" }

// JoinLink joins a group/channel from an invite link (chat.whatsapp.com/…, t.me/+…, t.me/joinchat/…, t.me/name).
// Returns the chat id that was joined.
func JoinLink(acc, network, link string) (string, error) {
	switch network {
	case "whatsapp":
		return waEnsure(acc).join(link)
	case "telegram":
		return tgEnsure(acc).join(link)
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

func autoFor(name string) bool {
	switch {
	case strings.HasSuffix(name, ".webp"), strings.HasSuffix(name, ".webm"):
		return true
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

// DeleteMessage deletes one of the user's own messages for everyone.
func DeleteMessage(acc, network, chat, msgID string) {
	switch network {
	case "whatsapp":
		go waEnsure(acc).deleteMsg(chat, msgID)
	case "telegram":
		go tgEnsure(acc).deleteMsg(chat, msgID)
	}
}

// EditMessage edits one of the user's own messages.
func EditMessage(acc, network, chat, msgID, text string) {
	switch network {
	case "whatsapp":
		go waEnsure(acc).editMsg(chat, msgID, text)
	case "telegram":
		go tgEnsure(acc).editMsg(chat, msgID, text)
	}
}

// FetchAvatars fetches missing profile pictures for the given chat ids (comma separated).
func FetchAvatars(acc, network, ids string) {
	if network == "whatsapp" {
		go waEnsure(acc).fetchAvatarsSeq(strings.Split(ids, ","))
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
}

// DownloadMedia re-downloads a media file of an old message on request.
func DownloadMedia(acc, network, name string) {
	switch network {
	case "whatsapp":
		go waEnsure(acc).downloadStored(name)
	case "telegram":
		tgEnsure(acc).downloadStored(name)
	}
}

// CreateGroup creates a group; members are comma separated phone numbers (WhatsApp) or @usernames (Telegram).
func CreateGroup(acc, network, name, members string) (string, error) {
	switch network {
	case "whatsapp":
		return waEnsure(acc).createGroup(name, members)
	case "telegram":
		return tgEnsure(acc).createGroup(name, members)
	case "instagram":
		return igEnsure(acc).createGroup(name, members)
	}
	return "", fmt.Errorf("not supported")
}

// ChatOpen is called when a chat is opened (on=true) or left. WhatsApp only sends "typing…"
// to a linked device that is online and subscribed to the contact, like WhatsApp Web does.
func ChatOpen(acc, network, chat string, on bool) {
	if network == "whatsapp" {
		go waEnsure(acc).chatOpen(chat, on)
	}
}

// Typing tells the other side that the user is (not) typing.
func Typing(acc, network, chat string, on bool) {
	if network == "whatsapp" {
		go waEnsure(acc).typing(chat, on)
	}
}

// SendLocation sends coordinates (WhatsApp). live=true streams a live location; seq starts at 1.
func SendLocation(acc, network, chat string, lat, lng float64, live bool, seq int64) error {
	if network == "whatsapp" {
		return waEnsure(acc).sendLocation(chat, lat, lng, live, seq)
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

// GroupDetails returns {"description":...,"people":[{name,phone,admin}]} for a WhatsApp group.
func GroupDetails(acc, network, chat string) string {
	switch network {
	case "whatsapp":
		return waEnsure(acc).groupInfoFull(chat)
	case "telegram":
		return tgEnsure(acc).groupInfoFull(chat)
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

// ---- per-chat media auto-download (0 = follow the global setting, 1 = always, 2 = never)

var chatModes = map[string]int{}

// SetChatAutoDownload sets the auto-download mode of one chat.
func SetChatAutoDownload(acc, chat string, mode int) {
	mu.Lock()
	defer mu.Unlock()
	if mode == 0 {
		delete(chatModes, acc+"|"+chat)
	} else {
		chatModes[acc+"|"+chat] = mode
	}
}

// chatAuto reports whether new media of this chat may follow the global auto-download setting.
func chatAuto(acc, chat string) bool {
	mu.Lock()
	m := chatModes[acc+"|"+chat]
	mu.Unlock()
	return m != 2
}

// chatForced reports whether this chat downloads everything regardless of the global setting.
func chatForced(acc, chat string) bool {
	mu.Lock()
	m := chatModes[acc+"|"+chat]
	mu.Unlock()
	return m == 1
}

// HistoryFrom asks for messages older than a known one (used after an app restart, when the core has no anchor yet).
func HistoryFrom(acc, network, chat, msgID string, fromMe bool, tsMillis int64, limit int) {
	if network != "whatsapp" {
		LoadHistory(acc, network, chat, limit)
		return
	}
	go waEnsure(acc).historyFrom(chat, msgID, fromMe, tsMillis, limit)
}

// SendMediaThumb is SendMedia with a preview picture (JPEG) for videos; images get one generated by the core.
func SendMediaThumb(acc, network, chat, mime, name string, data []byte, caption string, thumb []byte) (string, error) {
	if network == "whatsapp" {
		return waEnsure(acc).sendMediaFull(chat, mime, name, data, caption, false, thumb)
	}
	return SendMedia(acc, network, chat, mime, name, data, caption)
}

// SendVoice sends a recorded voice note; wave is 64 levels (0..100) drawn while recording, secs its length.
func SendVoice(acc, network, chat string, data, wave []byte, secs int64) (string, error) {
	if network == "whatsapp" {
		return waEnsure(acc).sendMediaFull(chat, "audio/ogg; codecs=opus", "voice.ogg", data, "", false, nil, voiceMeta{wave: wave, secs: uint32(secs)})
	}
	return SendMedia(acc, network, chat, "audio/ogg; codecs=opus", "voice.ogg", data, "")
}

// PhoneFor returns the phone number ("+90…") behind a WhatsApp chat, also for chats WhatsApp addresses by LID; "" when unknown.
func PhoneFor(acc, network, chat string) string {
	if network != "whatsapp" {
		return ""
	}
	a := waEnsure(acc)
	if a.init() != nil {
		return ""
	}
	j, err := types.ParseJID(chat)
	if err != nil {
		return ""
	}
	p := a.pnChat(j)
	if p.Server == types.DefaultUserServer && p.User != "" {
		return "+" + p.User
	}
	return ""
}

// ResolveLIDs maps WhatsApp LID chat ids (comma separated) to phone-number chat ids: {"<lid>":"<pn>"} for the known ones.
func ResolveLIDs(acc, ids string) string {
	out := map[string]string{}
	a := waEnsure(acc)
	if a.init() == nil {
		for _, id := range strings.Split(ids, ",") {
			j, err := types.ParseJID(strings.TrimSpace(id))
			if err != nil || j.Server != types.HiddenUserServer {
				continue
			}
			if p := a.pnChat(j); p.Server == types.DefaultUserServer {
				out[j.String()] = p.String()
			}
		}
	}
	b, _ := json.Marshal(out)
	return string(b)
}
