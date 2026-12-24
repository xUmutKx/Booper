<p align="center"><img src="docs/hero.png" alt="Booper: every chat in one inbox" width="100%"></p>

<p align="center">
  <a href="https://github.com/xUmutKx/Booper/releases/latest"><img src="docs/get-it-on-github.png" alt="Get it on GitHub" height="64"></a>
</p>

<p align="center"><b>A free and open-source (GPL-3.0) unified messenger for Android that runs entirely on your phone.</b><br>
No Booper server, no Booper account, no Google Play Services. Inspired by Beeper's UX, not affiliated with Beeper.<br>
<sub>The pictures on this page are illustrations with made-up people and messages.</sub></p>

| | |
|---|---|
| **Native (in-app protocol core)** | WhatsApp, Telegram, Instagram, Discord, Signal |
| **Web session (no open protocol used)** | TikTok, Messenger, Reddit, X, Google Messages, Slack, LinkedIn |
| **AI assistants (your account or API key)** | Claude, ChatGPT, Gemini, Antigravity, Jules |

---

<p align="center"><img src="docs/chats.png" alt="One inbox" width="100%"></p>

- For people without a photo: letters, simple black-and-white figures or detailed drawings, chosen in Settings or per person on the profile picture
- Unified inbox with favourites, spaces, labels, archive, low priority, locked chats and local groups across networks
- Swipe actions, long-press menu, snooze, reminders, send later, folders
- Sent, delivered and read times; deleted and edited messages can be kept
- Draw on photos, hide faces or plates, trim video and voice before sending

<p align="center"><img src="docs/notify.png" alt="Notifications, bubbles and share menu" width="100%"></p>

- Conversation notifications with two quick reactions and reply, bubbles, quick reply popup
- Share menu: recent chats as direct targets, or a page with pinned chats, search and a filter per network; the assistants are one tap away there
- Keywords, car mode that reads messages out, home screen widget

<p align="center"><img src="docs/calls.png" alt="WhatsApp calls" width="100%"></p>

- WhatsApp voice and video calls inside Booper, with a small window and a data saver

<p align="center"><img src="docs/location.png" alt="Live location, polls and view once" width="100%"></p>

<p align="center"><img src="docs/stories.png" alt="Stories and Instants" width="100%"></p>

- Instagram stories and WhatsApp statuses on one line, Notes on the faces
- Instants: see, save and post them; answer, like and save stories

<p align="center"><img src="docs/feeds.png" alt="Instagram and Reddit feeds" width="100%"></p>

- Instagram posts with likes and comments; Reddit and Lemmy with threaded comments
- Discord servers, GitHub, and TikTok videos as an extra page that is off until switched on

<p align="center"><img src="docs/profiles.png" alt="Profiles and groups" width="100%"></p>

<p align="center"><img src="docs/ai.png" alt="Claude, ChatGPT and Gemini" width="100%"></p>

- All AI chats on one screen; Claude chats, Code sessions, Duet rooms and Projects, usage meters
- ChatGPT and Gemini chats with projects, gems and notebooks; a notification when an answer is ready

<p align="center"><img src="docs/mail.png" alt="Mail" width="100%"></p>

- IMAP with an app password (the fastest way, for Gmail too) or a Google web sign-in
- All accounts in one list, black mail pages, search, attachments, notifications

<p align="center"><img src="docs/wide.png" alt="Panels side by side" width="100%"></p>

<p align="center"><img src="docs/privacy.png" alt="Privacy" width="100%"></p>

- App lock and chat lock, hidden vault with a decoy PIN, incognito, blur, block screenshots
- Tracking parameters removed from links, known analytics requests blocked in web sessions
- Photo location removed before sending, weekly encrypted backup

---

## Table of contents
1. [How it works](#how-it-works)
2. [Logging in](#logging-in)
3. [Customisation](#customisation)
4. [Project layout](#project-layout)
5. [Building](#building)
6. [Privacy & security](#privacy--security)
7. [Roadmap](#roadmap)
8. [License](#license)

---

## How it works

The interface is one Kotlin and Jetpack Compose app. Behind it there are three kinds of connection:

| Part | What it does | Used for |
|---|---|---|
| **Go core** (`core/mobile`, built with `gomobile`) | Speaks the protocols inside the app: [whatsmeow](https://github.com/tulir/whatsmeow), [gotd/td](https://github.com/gotd/td), signalmeow, a small Instagram client | WhatsApp, Telegram, Instagram, Signal, Discord |
| **Web session** | The official web client runs in an invisible WebView with its own profile; a small script per site reads chats and drives the composer | TikTok, Messenger, X, Slack and the others |
| **HTTPS APIs** | Direct requests to the provider | AI assistants with your key, mail |

A foreground service keeps the connections alive, so notifications arrive without Google Play Services.

## Logging in

| Network | Flow (identical to Beeper where Beeper supports it) |
|---|---|
| WhatsApp | Enter phone number → Booper shows an **8-character pairing code** → WhatsApp › Linked devices › Link with phone number. Works on the same phone, no second screen needed. |
| Telegram | Your free `api_id`/`api_hash` from [my.telegram.org/apps](https://my.telegram.org/apps) → phone number → code from the Telegram app → cloud password if 2FA is on. |
| Instagram | Username/e-mail/phone + password → SMS or authenticator code if 2FA → security code if Instagram raises a "was this you?" challenge. |
| TikTok & other web networks | Official login page shown once (mobile layout, big buttons). After login it disappears and syncs in the background. |
| ChatGPT / Claude / Gemini | Paste your API key, optionally change the model. |

Multiple accounts per network are supported (each account is fully isolated: own Go session file / own WebView profile).

## Customisation

| Area | Options |
|---|---|
| Theme | System / Light / Dark, **AMOLED black**, Material You, any accent colour |
| Bubbles | outgoing/incoming colour, text colours, corner radius, tails, message text size, chat background, per-chat colour |
| Inbox | avatar size, compact list, dividers, network badges, sender dots, favorites row |
| Gestures | swipe-left / swipe-right actions, swipe-to-reply |
| Composer | camera button, send-button style (white / accent / plain), enter-to-send, archive-in-composer |
| App | icon (8 variants), language (System / English / Türkçe), app text scale |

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
2. Gradle `assembleRelease` (R8) → signed `Booper.apk` → GitHub Release `v0.3.<run>`

Locally (with SDK + NDK):

```bash
cd core && go mod tidy && gomobile bind -target=android/arm64 -androidapi 26 -javapkg app.booper.go -trimpath -ldflags "-s -w" -o ../app/libs/core.aar ./mobile
cd .. && gradle :app:assembleRelease
```

The signing key `app/booper.jks` is public on purpose so every build can update the previous one. Replace it in your fork.

## Privacy & security

- Sessions, messages, media and settings stay in the app's private storage.
- WhatsApp, Signal and Telegram keep their own encryption; Booper is another client of the protocol.
- Instagram and web sessions use unofficial access. A network may ask for verification or restrict an account; use at your own risk.
- AI keys are stored locally and sent only to the respective provider.
- Booper cannot hide your IP address; use a VPN for that.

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
