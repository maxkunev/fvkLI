<p align="center">
  <img src="app/src/main/res/drawable/logo_li_no_bg.png" width="240" alt="LI (fvkLI) Logo" />
</p>

<h1 align="center">LI (fvkLI) — Offline Android Music Player</h1>

<p align="center">
  <strong>Standalone, open-source Android music player and local YouTube / TikTok audio downloader.</strong><br/>
  No external servers. No subscriptions. Original audio quality stored directly on your device.
</p>

<p align="center">
  <a href="https://github.com/maxkunev/fvkLI/releases">
    <img src="https://img.shields.io/github/v/release/maxkunev/fvkLI?include_prereleases&color=1DB954&style=for-the-badge" alt="Latest Release" />
  </a>
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-GPLv3-blue?style=for-the-badge" alt="GPL-3.0 License" />
  </a>
  <img src="https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android" />
  <img src="https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Media3-ExoPlayer-000000?style=for-the-badge&logo=android&logoColor=white" alt="Jetpack Media3" />
</p>

---

## Screenshots

<p align="center">
  <img src="docs/library.png" width="22%" alt="Library View" />
  <img src="docs/player.png" width="22%" alt="Full-Screen Player" />
  <img src="docs/share_menu.png" width="22%" alt="Context Menu & Sharing" />
  <img src="docs/settings.png" width="22%" alt="Settings & Storage" />
</p>

## Why LI?

Most music apps lock your library behind constant internet connections, paid subscriptions, or third-party cloud backends. **LI** runs 100% locally on your Android device using `yt-dlp` and `Media3`, keeping your music collection offline, private, and free of lossy re-encoding.

- **Zero Telemetry & No Backend:** Everything happens directly on your phone. No accounts, no tracking, no external APIs.
- **Native Audio Streams:** Saves original audio formats (`.opus`, `.m4a`, `.mp3`, `.webm`) without unnecessary transcoding.
- **System-Native Workflow:** Share links straight from TikTok or YouTube into LI, and export clean `Artist - Title` audio files back to any messenger.

## Features

### Playback & Gesture-Driven UI
- **Persistent Background Playback:** Built on Jetpack Media3 (`ExoPlayer` + `MediaSessionService`) with lock-screen controls, media notifications, headset button support, and continuous circular queue playback.
- **Session Persistence:** Automatically restores your last played track, active playback scope (All Tracks, Playlist, or ungrouped tracks), and paused timestamp on relaunch (resetting to `00:00` if paused with fewer than 10 seconds remaining, and clearing when the mini-player is dismissed).
- **Scoped Shuffle & Single-Track Repeat:** Queue-scoped Shuffle that persists across restarts and a 2-state Repeat One mode—mutually exclusive, with automatic Repeat reset when manually switching tracks.
- **Per-Track Playback Speed (`0.5x`–`4.0x`):** Independently save playback speed per track in local JSON metadata. Adjust via a floating control card with a `0.05x`-step slider, quick presets (`0.75x`, `1x`, `1.5x`, `2x`), and a quick/long-press reset to `1x`.
- **Non-Destructive Audio Trimming:** Trim track intros and outros directly from the **Edit Track** dialog using Media3 `ClippingConfiguration` with a dual-thumb range slider and millisecond-precision `Start` / `End` fields—instant, reversible, and lossless.
- **Full-Screen Player:** Expandable `PlayerScreen` featuring a swipeable cover carousel, interactive seek slider, custom minimalist vector icons, borderless mode controls, quick metadata/trim editing menu, and spring transitions.
- **Collapsible MiniPlayer:** Always-accessible bottom bar with track info, transport controls, static micro-indicators for active Shuffle / Speed / Repeat states, and a custom cover-aligned close tab.

### Library, Search & Storage Management
- **Real-Time Animated Search:** Instant token-based search across tracks, artists, and playlists with relevance sorting and smooth Compose transitions while typing.
- **Custom Playlists & All-Tracks Scope:** Create, rename, drag-and-drop reorder, disband, or delete playlists with custom covers and 4-track auto-collages, or play seamlessly across your entire library.
- **Flexible Browsing:** Switch between **List** and **Grid** layouts, sort your library, configure track swipe actions, and use multi-select mode for batch sharing, moving, or deletion.
- **JSON Backup & Restore:** Selectively export playlists and track links (save to device or share) and restore them in the background with smart URL duplicate detection.
- **Local Media Import & Smart Metadata:** Import local audio files or extract audio from device videos, automatically fetch cover art, parse `Artist` / `Title`, and edit tags or artwork anytime.
- **Built-in Settings & Cache Control:** Track total library disk usage, clear temporary share caches in one tap, inspect open-source licenses, and copy device diagnostics for bug reports.

### Audio Extraction & Sharing
- **One-Tap System Share Import:** Appears in Android's native **Share** sheet across YouTube, TikTok, SoundCloud, and browsers—automatically strips extra caption text and opens the download dialog ready to go.
- **Direct URL Download:** Paste any supported media link via the floating `+` button powered by `youtubedl-android` (`yt-dlp`).
- **Outgoing File Sharing:** Export single tracks via the context menu or batch-share multiple tracks in `Select` mode. Files are automatically formatted as `Artist - Title` via `FileProvider`.

## Installation

1. Open the [**Releases**](https://github.com/maxkunev/fvkLI/releases) page (current release: **`v1.0.0-beta`**).
2. Download the latest **`LI-v1.0.0-beta.apk`** (or newest available `.apk`) from the **Assets** section.
3. Open the downloaded file on your Android device (**Android 7.0 / API 24+**) and allow installation from unknown sources if prompted.

> **Tip:** You can track automatic updates directly from GitHub Releases using [**Obtainium**](https://github.com/ImranR98/Obtainium).

## Tech Stack & Architecture

| Layer | Technology | Purpose |
| :--- | :--- | :--- |
| **Language** | Kotlin | Core application logic and coroutines |
| **UI Framework** | Jetpack Compose (Material 3) | Declarative UI, custom vector icons, and gesture animations |
| **Audio Engine** | Jetpack Media3 (`ExoPlayer`) | Background `MediaSessionService`, non-destructive clipping, and per-track speed |
| **Media Extractor** | `youtubedl-android` (`yt-dlp`) | On-device stream extraction from YouTube, TikTok, etc. |
| **Image Loading** | Coil | Asynchronous cover art loading and memory caching |
| **Storage & Sharing** | Local JSON + `FileProvider` | Lightweight metadata/speed/trim persistence and secure URI file sharing |

## Development Status & Roadmap

**LI** is currently in **`v1.0.0-beta`**. Due to the small user base and limited feedback so far, the project is in maintenance mode focused on **bug fixes, stability, and minor UI/UX refinements** rather than major feature releases. Bug reports and feedback via Issues are welcome and help guide future updates.

- [x] Offline YouTube & TikTok audio downloading without re-encoding
- [x] Jetpack Media3 background playback service & loop queue
- [x] Automatic cover art, MiniPlayer & swipeable full-screen PlayerScreen
- [x] Manual track metadata/cover editing, Grid/List views, sorting & batch selection
- [x] Direct downloading via Android **Share** menu from YouTube / TikTok
- [x] Outgoing single & batch audio file sharing (`Artist - Title`)
- [x] Settings screen with storage stats, cache cleaner & legal notices
- [x] Custom playlists with drag-and-drop reordering & cover customization
- [x] Selective JSON library export/import with URL duplicate detection
- [x] Real-time animated library & playlist search
- [x] Playback session persistence (last track, pause timestamp & playback scope)
- [x] Scoped Shuffle, single-track Repeat & per-track playback speed (`0.5x`–`4.0x`)
- [x] Non-destructive audio trimming via Media3 `ClippingConfiguration`
- [ ] Advanced trimming tools (in-dialog audio preview, `±0.1s` fine-tuning, visual waveform markers)
- [ ] Subtitles / lyrics support
- [ ] Playback queue reordering & audio equalizer
- [ ] Local on-device AI for automatic metadata cleanup

## Building from Source

1. Clone the repository:
   ```bash
   git clone [https://github.com/maxkunev/fvkLI.git](https://github.com/maxkunev/fvkLI.git)
   ```
2. Open the project in **Android Studio** (Ladybug or newer recommended).
3. Wait for Gradle to sync dependencies and download the native `youtubedl-android` libraries.
4. Select the `app` run configuration and deploy to a physical Android device or emulator (`minSdk 24`).

## Disclaimer

**LI (fvkLI)** is an independent open-source project intended solely for personal, non-commercial use. Users are responsible for complying with local copyright laws and the Terms of Service of any third-party platforms from which they access content.

---
## License
This project is licensed under the [GNU General Public License v3.0](LICENSE).

---

<details>
<summary>Keywords & Topics</summary>

`android-music-player` · `offline-music-player` · `youtube-audio-downloader` · `tiktok-audio-downloader` · `yt-dlp-android` · `youtubedl-android` · `jetpack-media3` · `exoplayer` · `jetpack-compose` · `kotlin-android` · `open-source-music-player` · `opus-player`
</details>
