# Booper

Sunucusuz, Google Play Servisleri gerektirmeyen, tamamen cihazda çalışan **FOSS birleşik mesajlaşma** istemcisi (GPL-3.0).
WhatsApp, Instagram, Messenger, Telegram, **TikTok DM**, Discord, X, Google Mesajlar (SMS), Slack, LinkedIn — tek inbox.

> Beeper ile bağlantısı yoktur, Beeper kodu/varlığı içermez. Beeper APK'sı yalnızca özellik listesi ve boyut analizi için incelendi.

## Nasıl çalışır

```
 ┌──────────── Booper (Compose, native UI) ───────────┐
 │ Inbox · Spaces · Chat · Medya · Ayarlar · Labs     │
 └───────▲───────────────────────────────┬────────────┘
         │ JSON (JavascriptInterface)     │ komut (evaluateJavascript)
 ┌───────┴───────────────────────────────▼────────────┐
 │ Engine: hesap başına gizli WebView (ayrı profil)    │
 │  shim.js  → Notification/visibility taklidi         │
 │  common.js → sohbet/mesaj okuma, gönderme, medya    │
 │  <ağ>.js  → ağa özel DOM seçicileri                 │
 └───────▲────────────────────────────────────────────┘
         │ resmi web istemcisi (web.whatsapp.com, instagram.com/direct, tiktok.com/messages …)
```

- Giriş: hesap eklenince ağın web istemcisi görünür açılır (QR / şifre). Sonra arka plana alınır.
- Senkron: `SyncService` (foreground, dataSync) WebView'leri canlı tutar → GMS/FCM olmadan anlık bildirim.
- Bildirim: sohbet listesindeki okunmamış sayısı farkı + web Notification köprüsü. Bildirimden **yanıtla / okundu**.
- Hesap başına izolasyon: AndroidX WebView **Multi-Profile** (WebView 110+) → ağ başına sınırsız hesap.
- Medya: `blob:` görseller JS'te base64'e çevrilip yerel önbelleğe yazılır → native görüntüleyici (zoom, paylaş, galeriye kaydet).

## Beeper 4.69.0 APK analizi

| Bileşen | Boyut | Not |
|---|---|---|
| `libgojni.so` | **138 MB** | Cihaza gömülü Go köprüleri: mautrix-telegram/-signal/-meta/-whatsapp/-gmessages/-discord/-slack/-twitter/-linkedin/-gvoice + beeper wechat/viber/kakaotalk/tumblr/threads/groupme/reddit |
| ffmpeg + x265 + aom + heif + dav1d | ~20 MB | video/HEIC codec |
| `NotoColorEmojiCompat.ttf` | 10.8 MB | emoji fontu |
| ML Kit barkod, textclassifier, Sentry | ~10 MB | GMS bağımlı parçalar |
| dex | ~26 MB | Kotlin uygulama kodu (kapalı kaynak) |

Uygulama kodu **açık kaynak değil** (yalnızca üçüncü parti lisansları var); köprüler AGPL. Booper sıfırdan yazıldı.

## Özellik eşlemesi

| Beeper | Booper | Durum |
|---|---|---|
| Inbox / Archive / Low Priority / Snoozed / Requests | aynı | ✅ |
| Spaces (ağ başına) + Create Label / New Space | hesap space'leri + renkli etiketler | ✅ |
| Favoriler (üstte büyük avatar) | sabitlenen sohbetler | ✅ |
| Reminders, Send Later | AlarmManager | ✅ |
| Snooze (1s/3s/akşam/yarın/1h) | ✅ | ✅ |
| Mute, Mark unread, Hide | yerel | ✅ |
| Chat Lock, App Lock | BiometricPrompt (GMS'siz) | ✅ |
| Obscure Messages | bulanıklaştırma, dokununca aç | ✅ |
| Bookmarks | mesaj yer imleri | ✅ |
| Notification Keywords, Noisy mode, Bypass DND | ✅ | ✅ |
| Enter to send, Archive in composer, Haptics | Labs | ✅ |
| Custom App Icon (Plus) | 8 simge, activity-alias | ✅ ücretsiz |
| Accounts per network (Plus) | sınırsız (multi-profile) | ✅ ücretsiz |
| Incognito (Plus) | arka planda sohbet açmaz | ✅ |
| Per-chat Appearance | baloncuk rengi | ✅ + global baloncuk/yazı/arka plan/köşe |
| Tema | Sistem/Açık/Koyu, AMOLED, Material You, vurgu rengi | ✅ |
| Galeri/Dosya gönderme | DataTransfer/paste enjeksiyonu | 🟡 ağa göre |
| Tepki | sheet var, ağ adaptörü | 🟡 |
| Sesli mesaj kaydı, transkripsiyon | — | 🔜 |
| Arama | web istemcisi görünür modda | 🟡 |
| Merged chats, Blasts | — | 🔜 |
| Depolama ekranı | ağ başına WebView profili, medya, DB | ✅ |
| Ayar dışa/içe aktar | JSON | ✅ |

## Yol haritası

1. **Adaptör sağlamlığı** – her ağ için seçici testleri, `Ayarlar › Labs › Adaptör günlüğü`, uzaktan (GitHub raw) adaptör güncelleme (opsiyonel, imzalı).
2. **Medya gönderimi** – WA/IG/TG için ek menü akışı, sesli mesaj (MediaRecorder → web'e dosya), video.
3. **Tepkiler / yanıt / düzenle / sil** – ağ başına DOM aksiyonları.
4. **Yerel protokol modu (opsiyonel)** – Beeper'ın yaptığı gibi mautrix köprülerini `gomobile` ile derleyip (AGPL, uyumlu) WebView'siz bağlanma; ayrı "Booper Full" flavor'ı (boyut ~60–140 MB).
5. **Merged chats** (aynı kişinin farklı ağlardaki sohbetleri), **Blasts** (çoklu gönderim).
6. Matrix hesabı (kendi sunucun) – REST /sync, sonra vodozemac ile E2EE.

## Derleme

Yerel SDK gerekmez; GitHub Actions her push'ta imzalı APK üretir ve **Releases**'e koyar.

```bash
git clone https://github.com/xUmutKx/Booper && cd Booper
gradle :app:assembleRelease   # (CI: Gradle 8.11.1, JDK 17)
```

İmza anahtarı (`app/booper.jks`) FOSS dağıtım için repoda; kendi fork'unda değiştir.
