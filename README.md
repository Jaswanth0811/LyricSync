# LyricSync

An Android music recognition app built with **Kotlin** and **Jetpack Compose** featuring an **iOS Liquid Glass** UI, live captured-song **syllable-by-syllable synced lyrics**, **official TTML romanization & translation**, a **floating Quick Settings Tile overlay**, and **rich artist & group-member profiles**.

## Download

The latest prebuilt release APK (**v1.0**, `versionCode 11`) is available from [GitHub Releases](https://github.com/Jaswanth0811/LyricSync/releases/latest) and in this repository root as **[`LyricSync.apk`](LyricSync.apk)**.

- **Package:** `com.shazam.clone`
- **Version:** `1.0` (`versionCode = 11`)
- **Min SDK:** Android 7.0 (`API 24`)
- **Target SDK:** Android 15 (`API 35`)
- **SHA-256:** `2e92f03117aa0318420c4051fd7306c7e01322cb5dc2dd36ab29423d0cd3d183`

> Enable **Install unknown apps** for your file manager/browser on Android to install `LyricSync.apk`. Once installed, future updates download and install directly inside LyricSync without opening a browser.

## Features

### Music Recognition
- **On-device Audio Fingerprinting (Free):** Powered by [Songprint](https://github.com/hitenpatel/songprint) (MIT) with no API key required.
- **Optional Cloud Recognition:** Supports AudD API via your personal token in **Settings**.
- **Long Sync & Auto Sync:**
  - **Long Sync** continuously listens until a match is found.
  - **Auto Sync** (tap-and-hold the home button or toggle in Settings) runs continuous background recognition and posts matched tracks to notifications.
- **Live Re-sync:** Floating emerald **Re-sync** pill re-listens to the currently playing track and snaps lyrics back to the exact live playback timestamp.

### Synced & Syllable Lyrics
- **Multi-Source Free Lyrics:** Searches concurrently across BetterLyrics Portato, `lrc.red`, BiniLyrics, BetterLyrics, LyricsPlus, Unison, YouTube captions, YouTube Music, KuGou, LRCLIB, and Genius (prioritizing syllable-synced sources first, with a per-song **Sources** picker and global drag-to-reorder settings).
- **Official TTML Metadata:** Parses `<head>` `<transliterations>` (preserving millisecond-accurate syllable timings across both `ko-Latn` double-space and `ja-Latn` single-space word boundaries) and English `<translations>` keyed by `lrc:key` / `itunes:key`.
- **Romanization & Translation Display Order:**
  - **Romanize OFF:** Original lyrics (main) → Translation below (when Translate is ON).
  - **Romanize ON:** Romanized lyrics (main, syllable-synced) → Original lyrics (below) → English meaning / preferred-language translation (below original when Translate is ON).
  - Active **Romanize** and **Translate** pills turn frosted white with dark `#17222B` text/icon when enabled.
- **Fallback Transliteration:** Google Translate `dt=rm` with per-line retry fallback (for Japanese newline handling) and Android ICU `Any-Latin; Latin-ASCII` offline fallback.
- **Instrumental Countdown Dots:** Three left-aligned `•••` dots appear only during active `>= 4s` instrumental breaks and disappear cleanly once vocals resume.
- **Full-Screen Lyrics Toggle:** Dedicated frosted expand button directly above **Re-sync**.

### Floating Pop-Up Overlay (Quick Settings Tile)
- Launch from Android's **Quick Settings Tile** (`ShazamTileService` / `PopupLaunchActivity`).
- Translucent **Smoky Grey** Liquid Glass default (`Smoky Grey`, `Slate Mist`, `Soft Pearl` themes in Settings).
- 6 states: `IDLE`, `LISTEN`, `MATCH`, `FOUND`, `LYRICS` (single-line syllable sweep pill with `•••` break dots and hairline progress), and `CARD` (expandable mini-player).
- **Lyrics priority in pop-up:** Romanized syllable-synced lyrics first → Original lyrics fallback (never English translation).

### In-App Auto-Updater
- Automatically checks [GitHub Releases](https://github.com/Jaswanth0811/LyricSync/releases) on launch and via **Settings → About → Check for updates**.
- Displays a Liquid Glass update popup with version diff, file size, and release notes.
- Downloads `LyricSync.apk` directly **inside the app** with live percentage, MB progress, speed, cancel/retry, and APK signature/size validation (never opens a browser), then installs via `FileProvider`.

### Track Info & Artist Profiles
- **INFO Tab:** Artist hero card at top (with portrait), followed by **Track Information**.
- **Obsidian Dark Mode Artist Profile:** Full-bleed hero image, verified badge, deduplicated genre pills, **ABOUT** (Wikipedia + DuckDuckGo fallback + `Search Web` link), **TOP TRACKS** (Deezer 30s audio previews), **GALLERY** (with full-screen lightbox), and **CONNECT** (deduplicated global social & streaming links with monochrome SVG brand icons).
- **Preloaded Photos & Profiles:** Custom Coil `ImageLoader` (`User-Agent` header fixing Wikimedia 403s, 25% memory cache, 64 MB disk cache) plus automatic background preloading of the main artist and all group member profiles while a song plays.
- **Group-Only `MEMBERS` Flow:**
  - Displays **MEMBERS** (with member count) strictly on `Group` / `Choir` / `Orchestra` profiles directly above **GALLERY** — never on solo `Person` profiles.
  - Tap any member avatar to open a **compact member bottom sheet** showing stage name, real name, role badge, `BORN` / `ORIGIN` grid, and short bio loaded live from MusicBrainz and Wikipedia.
  - Smooth 60/120fps swipe-up gesture (with flick velocity detection, or tap **SWIPE UP FOR PERSONAL PROFILE**) opens the member's full-screen personal profile; swipe down, tap outside, or press Back to dismiss.

## Tech Stack
- **Language:** Kotlin (JVM 17)
- **UI:** Jetpack Compose, Material 3, Material Icons Extended, custom Liquid Glass modifiers
- **Networking & Images:** OkHttp 4.12, Coil Compose 2.7
- **Concurrency:** Kotlin Coroutines 1.9
- **Audio Fingerprinting:** `com.github.hitenpatel:songprint:0.1.0` (via JitPack)
- **Build:** Gradle 8.8, Android Gradle Plugin 8.5.2, Compose BOM `2024.12.01`

## Project Structure
```text
app/src/main/java/com/shazam/clone/
├── data/          # AppUpdater, NetworkClient, Storage, CatalogRepository, SongInfoRepository
├── lyrics/        # LyricsParsers (TTML/LRC/JSON), LyricsProviders, LyricsRepository, LyricsTransformService
├── model/         # Data models (TrackItem, LyricLine, ArtistInfo, AppSettings, etc.)
├── recognition/   # AudioRecognitionEngine, PreviewAudioPlayer
├── service/       # AutoSyncService, PopupOverlayService, PopupOverlayViews
└── ui/
    ├── components/# GlassComponents, SyncedLyricsView, SongInfoView, LyricsSourcesSheet, UpdateDialog, etc.
    ├── screens/   # Home, Library, Charts, Search, TrackDetail, ArtistProfile, Settings
    └── theme/     # Theme definitions
```

## Build from Source

### Requirements
- Android Studio / JDK 17
- Android SDK Platform 35 (`compileSdk = 35`) and Build Tools `35.0.0`

### Build Release APK
```bash
gradle assembleRelease --no-daemon
```
The compiled APK will be generated at:
`app/build/outputs/apk/release/app-release.apk`

> Note: `app/build.gradle.kts` currently signs `release` builds with the local debug signing config for personal sideloading. Configure your own release keystore before publishing to any app store.

## Permissions Used
- `INTERNET` / `ACCESS_NETWORK_STATE` — lyrics, catalog, artist metadata, recognition, and in-app updates
- `RECORD_AUDIO` — song recognition and live re-sync
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MICROPHONE` — **Auto Sync** and floating pop-up listening
- `SYSTEM_ALERT_WINDOW` — floating Liquid Glass pop-up overlay
- `REQUEST_INSTALL_PACKAGES` — in-app APK updater installation via `FileProvider`
- `POST_NOTIFICATIONS` — **Auto Sync** match notifications (Android 13+)
- `VIBRATE` — optional haptic feedback

## Credits & Free Data Sources
- Audio recognition: Songprint (MIT), optional AudD API
- Catalog & charts: Apple iTunes Search & RSS
- Lyrics: BetterLyrics Portato, `lrc.red`, BiniLyrics, BetterLyrics, LyricsPlus, Unison, YouTube captions, YouTube Music, KuGou, LRCLIB, Genius
- Artist metadata & links: MusicBrainz WS/2, Wikipedia API, TheAudioDB, Deezer API, DuckDuckGo Instant Answer
