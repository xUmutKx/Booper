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
| **Web session (no open protocol used)** | TikTok, Messenger, Reddit chat, X, Google Messages, Slack, LinkedIn |
| **AI assistants (your account or API key)** | Claude, ChatGPT, Gemini, Antigravity, Jules, OpenCode |
| **To read** | Instagram, Reddit, Lemmy, X, Bluesky, Tumblr, Pixiv, Wikipedia, forums |
| **Also** | Mail (IMAP and Gmail), GitHub |

---

<p align="center"><img src="docs/chats.png" alt="One inbox" width="100%"></p>

- For people without a photo: letters, simple black-and-white figures or detailed drawings, chosen in Settings or per person on the profile picture
- Unified inbox with favourites, spaces, labels, archive, low priority, locked chats and local groups across networks
- Swipe actions, long-press menu, snooze, reminders, send later, folders; the menu under the title is put in your own order
- A tap on a face in the list opens the picture, holding it opens the chat's page
- Sent, delivered and read times; deleted and edited messages can be kept
- Draw on photos, hide faces or plates, trim video and voice before sending
- Themes, bubble styles, animated backgrounds and a look of its own for every chat; pinned messages can shine
- Received stickers in one panel, with favourites

<p align="center"><img src="docs/notify.png" alt="Notifications, bubbles and share menu" width="100%"></p>

- Conversation notifications with two quick reactions and reply, bubbles, quick reply popup
- Share menu: recent chats as direct targets, or a page with pinned chats, search and a filter per network; the assistants are one tap away there
- Keywords, car mode that reads messages out, home screen widget

<p align="center"><img src="docs/calls.png" alt="WhatsApp calls" width="100%"></p>

- WhatsApp voice and video calls inside Booper, with a small window and a data saver; Telegram and Instagram calls too

<p align="center"><img src="docs/location.png" alt="Live location, polls and view once" width="100%"></p>

<p align="center"><img src="docs/stories.png" alt="Stories and Instants" width="100%"></p>

- Instagram stories and WhatsApp statuses on one line, Notes on the faces
- Instants: see, save and post them; answer, like and save stories; make and edit your own highlights

<p align="center"><img src="docs/feeds.png" alt="Instagram and Reddit feeds" width="100%"></p>

- Instagram posts with likes and comments; Reddit and Lemmy with threaded comments, also without an account
- Discord servers, forums in the app's own reader, and TikTok videos as an extra page that is off until switched on

<p align="center"><img src="docs/social.png" alt="Bluesky, posts kept offline and Wikipedia" width="100%"></p>

- X, Bluesky, Tumblr and Pixiv posts in the same black reader; people can be followed on the phone only, without an account
- Posts can be kept with their pictures and comments, one by one or many at once, and read without a connection
- Wikipedia: today's page, random articles and search
- What you have seen can be hidden, and a filter leaves out topics you do not want

<p align="center"><img src="docs/github.png" alt="GitHub" width="100%"></p>

- What is being built in your repositories, with the log of every step; files, releases, issues and pull requests
- Notifications for finished builds, releases, issues and mentions, each kind loud, quiet or off

<p align="center"><img src="docs/profiles.png" alt="Profiles and groups" width="100%"></p>

- Add people to a group from a list with search, the phone's contacts included; when somebody cannot be added, WhatsApp's reason is shown
- Group picture and name: for everyone, or only on your phone. Pictures can be looked up on the web by the group's name
- Follow, unfollow and take back a request on Instagram, also right in the lists of people

<p align="center"><img src="docs/ai.png" alt="Claude, ChatGPT and Gemini" width="100%"></p>

- All AI chats on one screen; Claude chats, Code sessions and Projects, usage and context meters, several accounts merged into one list
- ChatGPT and Gemini chats with projects, gems and notebooks; answers appear while they are written
- Dictation and a spoken talk, a notification when an answer is ready, and an optional live one while it works
- OpenCode's models with your own key; with a GitHub repository chosen, they write only to a new branch

<p align="center"><img src="docs/duet.png" alt="Claude Duet" width="100%"></p>

- Claude Duet: the conversation, its tasks, artifacts and files on a screen of their own
- Files go on uploading when you leave Booper, and Claude's browser can be watched live

<p align="center"><img src="docs/mail.png" alt="Mail" width="100%"></p>

- IMAP with an app password (the fastest way, for Gmail too) or a Google web sign-in
- All accounts in one list, black mail pages, search, attachments; notifications also come with Booper closed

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
| **Go core** (`core/mobile`, built with `gomobile`) | Speaks the protocols inside the app: [whatsmeow](https://github.com/tulir/whatsmeow), [gotd/td](https://github.com/gotd/td), signalmeow, small Instagram and Discord clients | WhatsApp, Telegram, Instagram, Signal, Discord |
| **Web session** | The official web client runs in an invisible WebView with its own profile; a small script per site reads chats and drives the composer | TikTok, Messenger, X, Slack and the others |
| **Direct requests** | Straight from the phone to the provider | AI assistants with your key, GitHub, feeds; IMAP for mail |

A foreground service keeps the connections alive, so notifications arrive without Google Play Services.

## Logging in

| Network | Flow (identical to Beeper where Beeper supports it) |
|---|---|
| WhatsApp | Enter phone number → Booper shows an **8-character pairing code** → WhatsApp › Linked devices › Link with phone number. Works on the same phone, no second screen needed. |
| Telegram | Your free `api_id`/`api_hash` from [my.telegram.org/apps](https://my.telegram.org/apps) → phone number → code from the Telegram app → cloud password if 2FA is on. |
| Instagram | Username/e-mail/phone + password → SMS or authenticator code if 2FA → security code if Instagram raises a "was this you?" challenge. |
| Signal | Linked as another device of your Signal account. |
| Discord | Discord's own login page, shown once. |
| TikTok & other web networks | Official login page shown once (mobile layout, big buttons). After login it disappears and syncs in the background. |
| ChatGPT / Claude / Gemini | Sign in on their own page to see your chats, or paste an API key. |
| Antigravity / Jules / OpenCode | Paste your API key, optionally change the model. |
| Mail | An app password over IMAP, or Gmail's own page. |

Multiple accounts per network are supported (each account is fully isolated: own Go session file / own WebView profile).

## Customisation

| Area | Options |
|---|---|
| Theme | System / Light / Dark, **AMOLED black**, Material You, any accent colour |
| Bubbles | outgoing/incoming colour, text colours, corner radius, tails, opacity, styles, message text size |
| Background | colour, picture or animation (black hole, stars, snow and more), for all chats or for one |
| Inbox | avatar size, compact list, dividers, network badges, sender dots, favorites row |
| Gestures | swipe-left / swipe-right actions, swipe-to-reply |
| Composer | camera button, send-button style (white / accent / plain), enter-to-send, archive-in-composer |
| App | icon, bottom bar, language (System / English / Türkçe), app text scale, all in Customize |

## Project layout

```
core/                      Go core (gomobile)
  mobile/core.go           API exported to Kotlin, JSON event model
  mobile/wa.go             WhatsApp (whatsmeow)
  mobile/tg.go             Telegram (gotd)
  mobile/ig.go             Instagram private API client
  mobile/discord.go        Discord
  mobile/signal.go         Signal (signalmeow)
  mobile/wa_call.go        WhatsApp calls
app/src/main/
  java/app/booper/
    data/                  Models, Store (local JSON persistence), Prefs
    engine/Native.kt       Kotlin ⇄ Go bridge, login state machine
    engine/Engine.kt       Web sessions (hidden WebViews), routing by network kind
    engine/Ai.kt           Assistants with an API key
    engine/ClaudeApp.kt    Claude with an account; Duet.kt, ClaudeTalk.kt beside it
    engine/PageAi.kt       ChatGPT and Gemini with an account
    engine/Mail.kt         Mail over IMAP
    engine/GitHub.kt       GitHub
    engine/Notifier.kt     Notifications, reply, reminders, alarms
    service/               Foreground sync service, receivers
    ui/                    Compose screens (Inbox, Spaces, Chat, Settings, …), I18n
  assets/js/               Web-session adapters (shim, common, one file per network)
.github/workflows/build.yml  gomobile → Gradle → signed APK → GitHub Release
```

## Building

No local Android SDK needed: GitHub Actions builds every push to `main`:

1. `actions/setup-go` → `gomobile bind -target=android/arm64` → `app/libs/core.aar`
2. Gradle `assembleRelease` (R8) → signed `Booper.apk` → GitHub Release `v0.5.<build>`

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

- [x] Signal, linked as another device (signalmeow and libsignal, both AGPL-3.0; the version is pinned in `core/build-signal.sh`)
- [x] Merged chats: the same person across networks in one conversation
- [x] Calls inside Booper
- [x] Posts to read without a connection
- [ ] Instagram realtime via MQTT instead of polling
- [ ] Messenger native via `mautrix-meta/messagix`
- [ ] Google Messages native
- [ ] Optional Rust core for Telegram (`grammers`) to shrink size further

## License

GPL-3.0 — see [LICENSE](LICENSE). Uses whatsmeow (MPL-2.0), gotd/td (MIT), modernc.org/sqlite (BSD-3), Jetpack Compose & Coil (Apache-2.0).

WhatsApp calls inside Booper use [meowcaller](https://github.com/purpshell/meowcaller) (MIT), a copy is in `core/meowcaller`.
