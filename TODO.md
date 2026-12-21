# TODO

Things from the 21 Dec 2026 list that need a real device to verify or could not be finished from here.

- **Reddit chat**: the adapter now searches through Reddit's web-component shadow roots (`rs-rooms-nav-room`, `rs-timeline-event`, `rs-message-composer`). Selectors are written from the known layout, not from a saved page: if the chat list is still empty, save `chat.reddit.com` from the hidden session and adjust `assets/js/reddit.js`.
- **TikTok shared video**: the card reads the cover image and the `/video/<id>` link from `[data-e2e="dm-new-shared-video"]`. If TikTok hides the id, the card opens the link in TikTok instead of the in-app player.
- **TikTok "reels" issue**: interpreted as the hidden For You feed autoplaying in the background; background sessions now never play video/audio. If the issue was something else (e.g. reels shared in Instagram DMs), it still needs a description.
- **Notifications "…" sender**: senders whose name is only emoji/punctuation now show that emoji or their profile photo; if a sender still shows "?", WhatsApp sent no usable name for them.
- **Video stickers to WhatsApp**: made as animated WebP (512×512, ≤500 KB). Telegram receives them as images, not as native Telegram video stickers (WebM VP9 encoding is not done on-device yet).
