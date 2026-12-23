# Booper

**A free and open-source (GPL-3.0) unified messenger for Android that runs entirely on your phone.**
No server, no Google Play Services, no account with us. Inspired by Beeper's UX — not affiliated with Beeper.

| | |
|---|---|
| **Native (in-app protocol core)** | WhatsApp · Telegram · Instagram · Discord · Signal |
| **Web session (no open protocol exists)** | TikTok · Messenger · Reddit · X · Google Messages · Slack · LinkedIn |
| **AI assistants (your API key)** | ChatGPT · Claude · Gemini |

<p align="center"><img src="docs/networks.png" alt="Booper networks" width="640"></p>

Download the latest signed APK from **[Releases](https://github.com/xUmutKx/Booper/releases/latest)** (arm64). Latest CI build: **[Actions › Build](https://github.com/xUmutKx/Booper/actions/workflows/build.yml)** (download the `Booper` artifact).

---

## Table of contents
1. [How it works](#how-it-works)
2. [Logging in](#logging-in)
3. [Features](#features)
4. [Customisation](#customisation)
5. [Beeper comparison & APK analysis](#beeper-comparison--apk-analysis)
6. [Why is Beeper 250 MB?](#why-is-beeper-250-mb)
7. [Project layout](#project-layout)
8. [Building](#building)
9. [Privacy & security](#privacy--security)
10. [Roadmap](#roadmap)
11. [License](#license)

---

## How it works

```
┌──────────────────────────── Booper (Kotlin · Jetpack Compose) ────────────────────────────┐
│ Inbox · Spaces · Chat · Quick reply · Media viewer · Settings · Customise · Labs · Storage │
└──────────┬──────────────────────────────┬──────────────────────────────┬──────────────────┘
           │ JSON events (gomobile)        │ JS bridge                     │ HTTPS
┌──────────▼───────────┐   ┌───────────────▼──────────────┐   ┌───────────▼───────────┐
│ Go core (libgojni)   │   │ Hidden WebView session        │   │ AI providers          │
│  whatsmeow  → WA     │   │  official web client +        │   │  OpenAI / Anthropic / │
│  gotd/td    → TG     │   │  per-network JS adapter       │   │  Google Gemini        │
│  IG private API → IG │   │  (TikTok, Messenger, …)       │   │                       │
└──────────────────────┘   └───────────────────────────────┘   └───────────────────────┘
```

* **Native core** (`core/mobile`, Go, built with `gomobile bind`):
  * **WhatsApp** — [whatsmeow](https://github.com/tulir/whatsmeow), the same library Beeper bundles. Booper registers as a *linked device*; end-to-end encryption stays intact. Session DB: SQLite (pure-Go `modernc.org/sqlite`).
  * **Telegram** — [gotd/td](https://github.com/gotd/td) MTProto client, full user login (phone → code → 2FA).
  * **Instagram** — a small Go client for Instagram's private mobile API (`i.instagram.com/api/v1/direct_v2/…`): password envelope `#PWD_INSTAGRAM:4` (AES-GCM + RSA), 2FA (SMS/TOTP), checkpoint challenge, inbox & pending inbox, history, text/link/photo send, seen receipts, reactions, voice notes and shared posts. Realtime is inbox polling (interval configurable).
* **Web sessions** — for networks where *no open protocol implementation exists* (TikTok has none anywhere; Beeper doesn't support it at all). You log in once on the official page; afterwards the site runs in an invisible WebView with its own isolated profile, and a JS adapter (`assets/js/<network>.js`) reads chats/messages and drives the composer. You only ever see Booper's native UI.
* **Background** — a `dataSync` foreground service keeps connections alive, so notifications arrive instantly **without FCM / Google Play Services**.

## Logging in

| Network | Flow (identical to Beeper where Beeper supports it) |
|---|---|
| WhatsApp | Enter phone number → Booper shows an **8-character pairing code** → WhatsApp › Linked devices › Link with phone number. Works on the same phone, no second screen needed. |
| Telegram | Your free `api_id`/`api_hash` from [my.telegram.org/apps](https://my.telegram.org/apps) → phone number → code from the Telegram app → cloud password if 2FA is on. |
| Instagram | Username/e-mail/phone + password → SMS or authenticator code if 2FA → security code if Instagram raises a "was this you?" challenge. |
| TikTok & other web networks | Official login page shown once (mobile layout, big buttons). After login it disappears and syncs in the background. |
| ChatGPT / Claude / Gemini | Paste your API key, optionally change the model. |

Multiple accounts per network are supported (each account is fully isolated: own Go session file / own WebView profile).

## Features

**Inbox & organisation**
- Unified inbox across all accounts, sorted by real message time
- Favorites row (pinned chats as big avatars), network badges, mute/lock icons, unread pills, group sender dots
- **Swipe actions**: pull a chat to the right (default Pin), a favorite up (Call) or down (Locked chats); with the Inbox/Archive swipe off a chat has an action on both sides. Choices: archive, mute, pin, read/unread, call, video call, chat info, low priority, snooze, none
- **Calls in Booper (WhatsApp)**: small window, data saver (mini / maximum: the video loads after a tap), picture quality by itself or fixed, technical panel, running call in the notification
- **Claude, ChatGPT and Gemini with an account**: one tap from Spaces; old chats, new and temporary or incognito chats, projects, gems and notebooks, several accounts; their own look or bubbles like any chat
- **Held sideways**: the list and up to three panels side by side; hold an icon and drop it between or on the panels
- **Local groups**: people from different networks in one conversation that exists only on the phone
- **Mail without a permanent connection**: Android wakes Booper every 15 minutes to 3 hours
- **Calls**: WhatsApp and Telegram calls start at once in their own app when the number is in the contacts
- **Per chat**: bubble colors, background color or picture, private note, several photos per person, statistics; bookmarks of all networks in one list
- **Before sending**: draw and write on a photo, trim and shrink a video, trim a voice message, hide faces or plates in a photo; forward to several chats on several networks; folders above the inbox; a button to the messages that mention you; two chats on the screen at once; changed profile pictures come by themselves; **car mode** reads messages out and takes spoken answers; chat as PDF; "on this day"; reminders of people not written with for long; own language per chat; continue where a chat was left
- **Privacy**: photo and video location is removed before sending, a decoy PIN opens an empty vault
- Spaces drawer: Inbox, Archive, Create Label, Reminders, Send Later, Requests, Low Priority, one Space per account, custom labels, Snoozed, Locked chats, "New Space" FAB
- Bottom bar: unread filter · Inbox · Archive · new label · compact/expanded · search · **settings**
- Long-press sheet: pin, read/unread, archive, mute, low priority, snooze (1h/3h/tonight/tomorrow/next week), remind me, labels, lock, hide

**Chat**
- Beeper-style bubbles, "New" divider, date separators (Today/Yesterday), grouped messages, sender names in colour
- **Link previews** (OpenGraph card, fetched directly from the site)
- **Voice messages**: waveform bubble with native playback; record & send (Opus/OGG)
- Images, stickers, videos (thumbnail + external player), documents, locations, polls, contacts
- Composer: `+` → **Camera**, Gallery, Files, Emojis, Location; camera & mic shortcuts; schedule (send later) and white up-arrow send button
- Swipe a message to reply; long-press: reactions, reply, copy, bookmark, share
- In-chat search, bookmarks, per-chat bubble colour, nickname, **custom contact photo**

**Chat info** (mirrors Beeper): photo with camera badge, name, number, Call / Info, Search & Media, Bookmarks, Mute, Snooze, Appearance, Move to Low Priority, System notification settings, Obscure Messages, plus reminder, labels, archive, chat lock, nickname.

**Notifications**: per-message notifications with inline **reply** and **mark read**, **quick-reply popup** window, keywords (bypass DND channel), noisy mode (TTS), privacy-preserving previews for locked/obscured chats.

**Privacy**: app lock & chat lock (BiometricPrompt, works without GMS), incognito (no read receipts until you mark read), blur all messages, block screenshots.

**Other**: reminders, send later, 8 app icons, settings export/import (JSON), storage screen, Labs, English & Turkish UI.

## Customisation

| Area | Options |
|---|---|
| Theme | System / Light / Dark, **AMOLED black**, Material You, any accent colour |
| Bubbles | outgoing/incoming colour, text colours, corner radius, tails, message text size, chat background, per-chat colour |
| Inbox | avatar size, compact list, dividers, network badges, sender dots, favorites row |
| Gestures | swipe-left / swipe-right actions, swipe-to-reply |
| Composer | camera button, send-button style (white / accent / plain), enter-to-send, archive-in-composer |
| App | icon (8 variants), language (System / English / Türkçe), app text scale |

## Beeper comparison & APK analysis

Analysed: `Beeper-4_69_0.apks` (base + arm64 + xxhdpi + language splits, 218 MB).

| | Beeper 4.69 | Booper |
|---|---|---|
| Source | Closed (app); bridges AGPL | GPL-3.0, everything |
| Google Play Services | Required (FCM push, Play Billing) | **Not used** |
| Paid features | Plus / Plus Plus (accounts, labels, icons, incognito, reminders…) | All free |
| WhatsApp | on-device whatsmeow | on-device whatsmeow |
| Telegram | on-device mautrix-telegram (gotd) | on-device gotd |
| Instagram | proprietary `InstagramNativeSession` code | own Go client (private mobile API) |
| TikTok | ✗ not supported | ✓ web session |
| Signal, Slack, X, LinkedIn, Google Messages | on-device bridges | web session (Signal: not yet) |
| AI chats | ✗ | ChatGPT, Claude, Gemini |
| Size | 250 MB installed | ~10–15 MB APK |

## Why is Beeper 250 MB?

Native libraries in `split_config.arm64_v8a.apk` (uncompressed MB):

| Library | MB | What it is |
|---|---:|---|
| `libgojni.so` | **131.66** | all Go bridges: mautrix-telegram, -signal, -meta, -whatsapp, -gmessages, -gvoice, -discord, -slack, -twitter, -linkedin + beeper wechat, viber, kakaotalk, tumblr-dms, threads, groupme, reddit, push-receiver |
| `libavcodec.so` | 7.46 | FFmpeg codecs |
| `libbarhopper_v3.so` | 4.72 | Google ML Kit barcode scanner |
| `libaom.so` | 4.48 | AV1 encoder |
| `libtextclassifier3_jni_tclib.so` | 3.51 | Google text classifier |
| `libcoder.so` | 1.95 | image coder |
| `libx265.so` | 1.87 | HEVC encoder |
| `libheif.so` | 1.81 | HEIF/HEIC images |
| `libavformat.so` | 1.71 | FFmpeg containers |
| `libc++_shared.so` | 1.20 | C++ runtime |
| `libde265.so` | 1.17 | HEVC decoder |
| `libsentry.so` | 0.81 | crash reporting |
| `libopuscodec.so` | 0.70 | Opus audio |
| `librlottie.so` | 0.68 | Lottie stickers |
| `libdav1d.so` | 0.68 | AV1 decoder |
| `libswscale.so` | 0.66 | FFmpeg scaling |
| `libffmpegkit.so` | 0.57 | FFmpegKit |
| `libavutil.so` | 0.56 | FFmpeg utils |
| `libjlottie.so` | 0.42 | Lottie JNI |
| `libavfilter.so` | 0.30 | FFmpeg filters |
| 11 others | 0.34 | swresample, lz4, abidetect, sentry-android, avdevice, … |

Plus in `base.apk`: 26 MB dex, 10.9 MB `NotoColorEmojiCompat.ttf`, 1.7 MB Material Symbols font, ML Kit models.

Booper keeps it small by compiling only the three native protocols, stripping symbols (`-ldflags "-s -w" -trimpath`), shipping arm64 only, no FFmpeg (Android's own codecs are used), system emoji, R8 minification.

## Project layout

```
core/                      Go core (gomobile)
  mobile/core.go           API exported to Kotlin, JSON event model
  mobile/wa.go             WhatsApp (whatsmeow)
  mobile/tg.go             Telegram (gotd)
  mobile/ig.go             Instagram private API client
app/src/main/
  java/app/booper/
    data/                  Models, Store (local JSON persistence), Prefs
    engine/Native.kt       Kotlin ⇄ Go bridge, login state machine
    engine/Engine.kt       Web sessions (hidden WebViews), routing by network kind
    engine/Ai.kt           ChatGPT / Claude / Gemini
    engine/Notifier.kt     Notifications, reply, reminders, alarms
    service/               Foreground sync service, receivers
    ui/                    Compose screens (Inbox, Spaces, Chat, Settings, …), I18n
  assets/js/               Web-session adapters (shim, common, one file per network)
.github/workflows/build.yml  gomobile → Gradle → signed APK → GitHub Release
```

## Building

No local Android SDK needed — GitHub Actions builds every push:

1. `actions/setup-go` → `gomobile bind -target=android/arm64` → `app/libs/core.aar`
2. Gradle `assembleRelease` (R8) → signed `Booper.apk` → GitHub Release `v0.2.<run>`

Locally (with SDK + NDK):

```bash
cd core && go mod tidy && gomobile bind -target=android/arm64 -androidapi 26 -javapkg app.booper.go -trimpath -ldflags "-s -w" -o ../app/libs/core.aar ./mobile
cd .. && gradle :app:assembleRelease
```

The signing key `app/booper.jks` is public on purpose so every build can update the previous one. Replace it in your fork.

## Privacy & security

- All data (sessions, messages, media, settings) stays in the app's private storage.
- WhatsApp & Telegram keep their end-to-end / MTProto encryption; Booper is just another official-protocol client.
- Instagram and web sessions use unofficial access. Instagram may ask for verification on new devices; use at your own risk.
- AI keys are stored locally and sent only to the respective provider.

## Roadmap

- [ ] Instagram realtime via MQTT instead of polling; video/voice sending
- [ ] Messenger native via `mautrix-meta/messagix`
- [x] Signal, linked as another device (signalmeow and libsignal, both AGPL-3.0; the version is pinned in `core/build-signal.sh`)
- [ ] Google Messages native
- [ ] WhatsApp on-demand history backfill, group info, mentions
- [ ] Telegram avatars, folders, stickers sending
- [ ] Merged chats (same person across networks), blasts
- [ ] Voice note transcription (on-device Whisper)
- [ ] Optional Rust core for Telegram (`grammers`) to shrink size further

## License

GPL-3.0 — see [LICENSE](LICENSE). Uses whatsmeow (MPL-2.0), gotd/td (MIT), modernc.org/sqlite (BSD-3), Jetpack Compose & Coil (Apache-2.0).

WhatsApp calls inside Booper use [meowcaller](https://github.com/purpshell/meowcaller) (MIT), a copy is in `core/meowcaller`.
