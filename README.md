<div align="center">

<br/>
<br/>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="assets/logo-dark.png" />
  <source media="(prefers-color-scheme: light)" srcset="assets/logo-light.png" />
  <img src="assets/logo-dark.png" alt="LyricSync logo" width="170" />
</picture>

# LyricSync

### Music Recognition & Live Syllable-Synced Lyrics for Android & iOS

<br/>

[![Latest release](https://img.shields.io/github/v/release/Jaswanth0811/LyricSync?style=for-the-badge&labelColor=0d1117&color=e4e4e7)](https://github.com/Jaswanth0811/LyricSync/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Jaswanth0811/LyricSync/total?style=for-the-badge&labelColor=0d1117&color=a1a1aa)](https://github.com/Jaswanth0811/LyricSync/releases)
[![Android](https://img.shields.io/badge/Android-7.0%2B-ffffff?style=for-the-badge&labelColor=0d1117&logo=android&logoColor=white)](https://github.com/Jaswanth0811/LyricSync/releases/latest)
[![iOS](https://img.shields.io/badge/iOS-17.0%2B-e4e4e7?style=for-the-badge&labelColor=0d1117&logo=apple&logoColor=white)](https://github.com/Jaswanth0811/LyricSync/releases/latest)
[![Kotlin](https://img.shields.io/badge/Kotlin-Compose-d4d4d8?style=for-the-badge&labelColor=0d1117&logo=kotlin&logoColor=white)](#build)
[![Swift](https://img.shields.io/badge/Swift-SwiftUI-a1a1aa?style=for-the-badge&labelColor=0d1117&logo=swift&logoColor=white)](#build)

<br/>

[**Download**](#download) · [**Features**](#features) · [**Build**](#build) · [**Permissions**](#permissions) · [**Credits**](#credits) · [**Disclaimer**](#disclaimer)

</div>

> [!IMPORTANT]
> LyricSync is an independent project and is not affiliated with, endorsed by, or connected to Shazam, Apple, Spotify, YouTube, or Google in any way. Use it at your own discretion.

---

<div align="center">

<h1><a id="features"></a>Features</h1>

<table>
  <tr>
    <td width="50%" valign="top">

#### Music Recognition
- **On-device audio fingerprinting** — powered by [Songprint](https://github.com/hitenpatel/songprint) (MIT) on Android and a zero-dependency pure-Swift port on iOS (free, no API key required).
- **Optional AudD API** — connect your own token in Settings as an alternate engine.
- **API key verification** — built-in **Verify** buttons in Settings test BetterLyrics, AudD, Discogs, Last.fm, and Musixmatch keys live (plus **Verify all** for song info tokens).
- **Long Sync** — continuously listens on the home screen until a song matches.
- **Auto Sync (Android)** — tap and hold the LyricSync button (or toggle in Settings) for continuous background recognition with match notifications.
- **Preview-synced lyrics** — tapping **Play** or dragging the 30s preview scrubber locks the lyrics clock directly to the playing preview audio.
- **Live Re-sync** — floating **Re-sync** pill re-listens to the playing track and snaps lyrics back to the exact live timestamp.

#### Floating Pop-Up & Updates (Android)
- **Quick Settings Tile overlay** — launch a floating song & lyrics bubble over any app from Android's Quick Settings shade.
- **6 overlay states** — `IDLE`, `LISTEN`, `MATCH`, `FOUND`, `LYRICS` (auto 1-to-2-line syllable sweep pill with `•••` break dots), and `CARD` (mini-player controls). Tap the spinning **Disk** to open the app directly, or **hold & drag** into the bottom **`✕ Close`** box to dismiss.
- **Pop-up glass presets** — **Smoky Grey**, **Slate Mist**, and **Soft Pearl**, plus **Safe Zone Positioning**.
- **Built-in auto-updater** — checks GitHub Releases on launch and in Settings, downloads `LyricSync.apk` inside the app with live progress and speed, validates the APK signature/header, and installs via `FileProvider` (no browser required).

    </td>
    <td width="50%" valign="top">

#### Synced & Syllable Lyrics
- **Multi-source free lyrics** — BetterLyrics Portato, `lrc.red`, BiniLyrics, BetterLyrics, LyricsPlus, Unison, YouTube captions, YouTube Music (Android), KuGou, LRCLIB, and Genius.
- **Syllable timing prioritized** — word/syllable-level sweep highlighting with per-song **Sources** version picker and priority controls.
- **Center-zoom & blurred focus** — inline lyrics center the playing line with a smooth spring zoom-in (`1.09×`), highlighting only the active line while progressively blurring top and bottom lines (~50%).
- **Apple Music–style full-screen lyrics** — full-color blurred album art backdrop and bold left-aligned lyrics with glowing syllable karaoke sweep and depth blur — lyrics-only mode removes headers/controls (keeping only the floating exit button) and keeps the screen awake.
- **Background & ad-lib lyric sync fix** — parenthetical ad-libs (e.g. `(uh)`, `(yeah)`) and tagged background vocals highlight subtly on their own timing without hijacking main lyric scroll, blur, or instrumental dots.
- **Romanize & Translate order** — when **Romanize** is on, romanized lyrics take center stage with original lines below and optional translation underneath.
- **Instrumental break dots** — three left-aligned `•••` dots appear only during active `≥ 4s` breaks and disappear when vocals resume.

#### Design & Artist Profiles
- **Full Black & White monochrome UI** — switch live between **System**, **Light**, and **Dark** themes in Settings with matched system bar icons.
- **Real-time Liquid Glass blur** — translucent frosted surfaces via [Haze](https://github.com/chrisbanes/haze) (`1.3.1`) on Android 12+ and native SwiftUI materials on iOS, with an adjustable **Glass blur** slider (`0–40 dp`).
- **Verified Artist & Track Info** — MusicBrainz / Wikidata / Wikipedia-first lookup (`intitle:` verification + strict `strMusicBrainzID` validation on TheAudioDB + exact highest-fan Deezer matching).
- **Group-only `MEMBERS` flow** — tap any member avatar on a group profile to navigate into their personal profile.
- **Clean Connect & Top Tracks** — deduplicated global social/streaming links and Deezer 30s audio previews.

    </td>
  </tr>
</table>

</div>

---

<div align="center">

<h1><a id="download"></a>Download</h1>

<a href="https://github.com/Jaswanth0811/LyricSync/releases/latest" target="_blank" rel="noopener noreferrer"><img src="https://cdn.jsdelivr.net/gh/JMcrafter26/badges@main/src/assets/supported/android/cozy.svg" alt="Available for Android" height="55"/></a>&nbsp;&nbsp;<a href="https://github.com/Jaswanth0811/LyricSync/releases/latest" target="_blank" rel="noopener noreferrer"><img src="https://cdn.jsdelivr.net/gh/JMcrafter26/badges@main/src/assets/supported/ios/cozy.svg" alt="Available for iOS" height="55"/></a>

Grab the latest builds from the [Releases](https://github.com/Jaswanth0811/LyricSync/releases/latest) page:

| Platform | File | Version | Compatibility | Details |
| --- | --- | --- | --- | --- |
| **Android** | [`LyricSync.apk`](https://github.com/Jaswanth0811/LyricSync/releases/latest/download/LyricSync.apk) | `1.0.5.1` (`versionCode = 24`) | Android 7.0 (`API 24`) – 15 (`API 35`) | Package `com.lyric.sync` |
| **iOS** | [`LyricSync-iOS.ipa`](https://github.com/Jaswanth0811/LyricSync/releases/latest/download/LyricSync-iOS.ipa) | `1.0.5.1` (build `9`) | iOS 17.0+ (`arm64`) | Unsigned `.ipa` for AltStore / SideStore / Sideloadly |

**Android APK SHA-256:** `371f74ca70aa9796baecfae87e6be5a64ff41d3a4190363a4c7c6ec4558bcfff`  
**Android Signing Cert SHA-256:** `a51a46020e44f3e8bd158793010bcdf089f9216ab05545b334731b9590d8bafb`

Android sideloading requires enabling **Install unknown apps** for whichever app you download it with (future updates install directly inside LyricSync). *Switching from an older `debug.keystore`-signed build (`v1.0.0`–`v1.0.5.1` pre-re-sign) requires a one-time uninstall; all future releases use this permanent release key.* iOS users can sideload `LyricSync-iOS.ipa` with **AltStore**, **SideStore**, or **Sideloadly** using a free Apple ID.

</div>

---

<div align="center">

<h1><a id="build"></a>Build from Source</h1>

</div>

### Requirements
- Android Studio / JDK 17
- Android SDK Platform 35 (`compileSdk = 35`) and Build Tools `35.0.0`

### Compile Release APK
```bash
gradle assembleRelease --no-daemon
```
Output APK: `app/build/outputs/apk/release/app-release.apk`

<details>
<summary><b>Release Signing Setup</b></summary>

`app/build.gradle.kts` reads a release signing key from either environment variables (`KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) or a local gitignored `keystore.properties` file. If neither is configured, builds fall back to debug signing.

```bash
keytool -genkeypair -v -keystore release.jks \
  -storetype PKCS12 -keyalg RSA -keysize 2048 -validity 10000 \
  -alias lyricsync
cp keystore.properties.example keystore.properties
gradle assembleRelease --no-daemon
```

> Never commit `.jks`, `.keystore`, `*.p12`, `*.pfx`, or `keystore.properties`. Keep the same keystore across future releases so in-app updates install cleanly over previous builds.

</details>

<details>
<summary><b>Build iOS from Source (macOS / GitHub Actions)</b></summary>

`ios/` contains a native SwiftUI project targeting iOS 17.0+, generated with [XcodeGen](https://github.com/yonaskolb/XcodeGen).

```bash
brew install xcodegen
cd ios
xcodegen generate
xcodebuild -project LyricSync.xcodeproj -scheme LyricSync \
  -configuration Release -sdk iphoneos -destination 'generic/platform=iOS' \
  CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY="" build
```

`.github/workflows/ios-build.yml` also runs this automatically on `macos-latest` and can attach `LyricSync-iOS.ipa` to any release tag via manual dispatch (`release_tag`).

</details>

<details>
<summary><b>Project Structure</b></summary>

```text
app/src/main/java/com/shazam/clone/   # Android (Kotlin / Jetpack Compose)
├── data/          # AppUpdater, ApiKeyVerifier, NetworkClient, Storage, CatalogRepository, SongInfoRepository
├── lyrics/        # LyricsParsers (TTML/LRC/JSON), LyricsProviders, LyricsRepository, LyricsTransformService
├── model/         # Data models (TrackItem, LyricLine, ArtistInfo, AppSettings, AppThemeMode, etc.)
├── recognition/   # AudioRecognitionEngine, PreviewAudioPlayer
├── service/       # AutoSyncService, PopupOverlayService, PopupOverlayViews
└── ui/
    ├── components/# GlassComponents, ShazamButton, SyncedLyricsView, SongInfoView, LyricsSourcesSheet, UpdateDialog
    ├── screens/   # Home, Library, Charts, Search, TrackDetail, ArtistProfile, Settings
    └── theme/     # Theme (MonoPalette, Dark/Light/System)

ios/LyricSync/                        # iOS (Swift / SwiftUI)
├── Models/        # Shared data models & settings
├── Services/      # Songprint (pure Swift), AudioRecognitionService, LyricsService, SongInfoService, ApiKeyVerifier, StorageService
├── Theme/         # MonoTheme (native SwiftUI Liquid Glass materials)
├── ViewModels/    # AppViewModel (recognition, preview-synced clock, lyrics, artists)
└── Views/         # RootView, HomeView, TrackDetailView (inline center-zoom + Apple Music full-screen), Library/Charts/Search, SettingsView
```

</details>

---

<div align="center">

<h1><a id="permissions"></a>Permissions</h1>

| Permission | Purpose |
| --- | --- |
| `INTERNET` / `ACCESS_NETWORK_STATE` | Lyrics, catalog, artist metadata, recognition, and in-app updates |
| `RECORD_AUDIO` | Song recognition and live re-sync |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MICROPHONE` | **Auto Sync** and floating pop-up listening |
| `SYSTEM_ALERT_WINDOW` | Floating Liquid Glass pop-up overlay |
| `REQUEST_INSTALL_PACKAGES` | In-app APK updater installation via `FileProvider` |
| `POST_NOTIFICATIONS` | **Auto Sync** match notifications (Android 13+) |
| `VIBRATE` | Optional haptic feedback |

</div>

---

<div align="center">

<h1><a id="credits"></a>Credits & Sources</h1>

| Category | Sources |
| --- | --- |
| **Audio Recognition** | [Songprint](https://github.com/hitenpatel/songprint) (MIT), optional AudD API |
| **Catalog & Charts** | Apple iTunes Search & RSS |
| **Lyrics Providers** | BetterLyrics Portato, [`lrc.red`](https://lrc.red), BiniLyrics, BetterLyrics, LyricsPlus, Unison, YouTube captions, YouTube Music, KuGou, [LRCLIB](https://lrclib.net), [Genius](https://genius.com) |
| **Artist Info & Links** | [MusicBrainz](https://musicbrainz.org) WS/2, [Wikidata](https://www.wikidata.org), [Wikipedia](https://en.wikipedia.org), TheAudioDB, Deezer API, DuckDuckGo Instant Answer |
| **UI & Libraries** | Jetpack Compose, Material 3, [Haze](https://github.com/chrisbanes/haze) 1.3.1, OkHttp 4.12, Coil 2.7 |

</div>

---

<div align="center">

<h1><a id="disclaimer"></a>Disclaimer</h1>

LyricSync is an independent, non-commercial Android app built for personal music discovery and lyric viewing. It does **not** host, upload, or store copyrighted audio or lyric files — all metadata, artwork, previews, and lyrics are fetched directly from public third-party APIs and user-configured sources. Users are responsible for complying with applicable copyright laws and third-party terms of service.

</div>
