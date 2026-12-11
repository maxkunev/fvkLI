<p align="center">
  <img src="app/src/main/res/drawable/logo_li_no_bg.png" width="240" alt="LI (fvkLI) Logo" />
</p>

<h1 align="center">LI (fvkLI) — Offline Android Music Player</h1>

<p align="center">
  <strong>Standalone, open-source Android music player, YouTube / TikTok audio downloader, real-time DSP engine, and 9:16 video clip creator.</strong><br/>
  No external servers. No subscriptions. Original audio quality stored directly on your device.
</p>

<p align="center">
  <a href="https://github.com/maxkunev/fvkLI/releases">
    <img src="https://img.shields.io/github/v/release/maxkunev/fvkLI?include_prereleases&color=1DB954&style=for-the-badge" alt="Latest Release" />
  </a>
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-GPLv3-blue?style=for-the-badge" alt="GPL-3.0 License" />
  </a>
  <img src="https://img.shields.io/badge/Platform-Android%207.0+-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 7.0+" />
  <img src="https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Media3-ExoPlayer-000000?style=for-the-badge" alt="Jetpack Media3" />
  <img src="https://img.shields.io/badge/OpenGL%20ES-3.0-5586A4?style=for-the-badge&logo=opengl&logoColor=white" alt="OpenGL ES 3.0" />
</p>

---

## Demo & Video Export

<p align="center">
  <em>Left: configuring and rendering a 9:16 clip on-device &nbsp;•&nbsp; Right: final MP4 output exported by FVKLI (unmute for audio effects).</em>
</p>

<table>
<tr>
<th align="center" width="500">Creating a Video (Workflow)</th>
<th align="center" width="500">On-Device Output (🔊 Audio)</th>
</tr>
<tr>
<td align="center" width="500">

https://github.com/user-attachments/assets/e84a8b04-6831-40d6-bed4-e440ab063fd1

</td>
<td align="center" width="500">

https://github.com/user-attachments/assets/70128d0c-71a0-49a2-83e2-d9272d7e6f7a

</td>
</tr>
</table>

## Screenshots

<p align="center">
  <img src="docs/player.png" width="48%" alt="Full-Screen Player & Audio Effects" />
  &nbsp;
  <img src="docs/video_export.png" width="48%" alt="Player Menu & 9:16 Video Creator" />
</p>

<p align="center">
  <img src="docs/library.png" width="24%" alt="Library View" />
  &nbsp;
  <img src="docs/settings.png" width="48%" alt="Settings & Storage" />
</p>

## Why LI?

Most music apps lock your library behind constant internet connections, paid subscriptions, or third-party cloud backends. **LI** runs 100% locally on your Android device using `yt-dlp`, `Media3`, and native `OpenGL ES 3.0` / `MediaCodec`, keeping your collection offline, private, and free of lossy re-encoding.

- **Zero Telemetry & No Backend:** Everything runs directly on your phone. No accounts, no tracking, no external APIs.
- **Native Audio Streams:** Saves original audio formats (`.opus`, `.m4a`, `.mp3`, `.webm`) without unnecessary transcoding.
- **End-to-End Creator Workflow:** Grab tracks straight from TikTok or YouTube, tune them with real-time `Slowed / Sped Up`, `Reverb`, and `Bass`, and render ready-to-post 9:16 video clips natively on your device.

## Features

### Native 9:16 Video Creator (TikTok / Reels Ready)
- **Hardware-Accelerated Export (Zero FFmpeg):** Renders 1080×1920 @ 30fps MP4 clips (with automatic 720p fallback) and 192 kbps AAC audio using native Android `MediaCodec`, `MediaMuxer`, and offscreen OpenGL ES 3.0.
- **Audio Effects Baked In:** Offline DSP pipeline preserves your active `Slowed / Sped Up`, `Reverb`, `Bass`, and `Smart Normalization` settings with smooth fade-in/fade-out and synced visual telemetry.
- **Custom Backgrounds:** Choose between the audio-reactive **Liquid Mesh** shader, any **photo**, or a **looping muted video** from your device.
- **Interactive Live Preview:** Embedded playback scrubber, `15s` / `30s` / `60s` presets plus a `Custom` dual-handle range slider, vertical drag positioning with center-snap haptics, and content scaling (`Size`).
- **Polished Visuals & Branding:** Toggleable cover equalizer, track info, subtle individual effect tags, and particles; Apple Music-style edge-faded marquee for long titles; and a sharp vector **FVKLI** corner stamp that adapts its accent color to the track's cover art.
- **Fast Sharing & Zero Cache Bloat:** CapCut-style export screen with cancel support, direct **Share to TikTok**, system Share Sheet, **Save to Gallery** (`Movies/FVKLI`), and automatic temp file cleanup.

### Real-Time Audio DSP & Audio-Reactive Visuals
- **Dual-Deck Playback Engine (`DualDeckPlayer`):** A/B deck architecture built on Jetpack Media3 (`ExoPlayer` + `MediaSessionService`) for seamless track transitions, lock-screen controls, and headset support.
- **Live Audio Effects:** Per-track `Slowed / Sped Up` (pitch-linked or speed-only), `Reverb`, `Bass` boost, and **Smart Normalization** for consistent loudness across your library.
- **OpenGL ES 3.0 Visuals:** Real-time **Liquid Mesh** shader driven by cover art colors, beat-reactive particle system, cover **Beat Glow**, and an embedded cover equalizer visualizer.

### Audio Extraction & Sharing
- **One-Tap System Share Import:** Appears in Android's native **Share** sheet across YouTube, TikTok, SoundCloud, and browsers—automatically cleans caption text and queues the download.
- **Direct URL Download & Queue Manager:** Paste supported links via the floating `+` button powered by `youtubedl-android` (`yt-dlp`) and monitor or retry tasks in the **Downloads** screen.
- **Local Media Import:** Import audio files or extract audio directly from local videos on your device.
- **Outgoing File Sharing:** Share single tracks from the player or context menu, or batch-share in `Select` mode with clean `Artist - Title` filenames via `FileProvider`.

### Library, Playlists & Storage Management
- **Playback Queue ("Up Next"):** Queue any track—including duplicates—to play next without changing playlist order. Queued items persist across playlist switches and work seamlessly with Shuffle and track transitions, with a dedicated Queue screen and left-swipe gesture support.
- **Ear Speaker Mode:** Hold the phone to your ear while the app is open to turn off the screen and route audio to the top earpiece with synced volume, auto-pause on removal, and a 15-second auto-resume window (automatically skipped when wired or Bluetooth headphones are connected).
- **Custom Playlists:** Create, rename, drag-and-drop reorder, disband, or delete playlists from the main shelf or expandable overlay, with custom covers and 4-track auto-collages.
- **Flexible Browsing & Instant Search:** Switch between **List** and **Grid** views, sort your collection, search instantly across tracks and playlists, and swipe/multi-select for batch actions.
- **Smart Metadata & JSON Backup:** Auto-fetches and optimizes artwork, splits raw titles into `Artist` and `Title`, and lets you selectively export/restore playlists and links via JSON with URL duplicate detection.
- **Settings & Cache Control:** Toggle visual effects, normalization, and Ear Speaker Mode, manually update `yt-dlp`, inspect library storage usage, clear temporary caches safely in one tap, and copy diagnostics for bug reports.

## Installation

1. Open the [**Releases**](https://github.com/maxkunev/fvkLI/releases) page and grab the latest release.
2. Download the latest **`LI-v*.apk`** from the **Assets** section.
3. Open the downloaded file on your Android device (**Android 7.0 / API 24+**) and allow installation from unknown sources if prompted.

> **Tip:** You can track automatic updates directly from GitHub Releases using [**Obtainium**](https://github.com/ImranR98/Obtainium).

## Tech Stack & Architecture

| Layer | Technology | Purpose |
| :--- | :--- | :--- |
| **Language** | Kotlin | Core application logic and coroutines |
| **UI Framework** | Jetpack Compose (Material 3) | Declarative UI, custom shapes, and gesture-driven animations |
| **Audio Engine** | Jetpack Media3 (`DualDeckPlayer`) + Custom DSP | A/B deck playback, `MediaSessionService`, real-time & offline effects |
| **Graphics & Visuals** | OpenGL ES 3.0 | Audio-reactive Liquid Mesh shader, beat-synced particles, offscreen rendering |
| **Video Export** | Android `MediaCodec` + `MediaMuxer` | Native hardware-accelerated H.264 / AAC 9:16 MP4 encoding without FFmpeg |
| **Media Extractor** | `youtubedl-android` (`yt-dlp`) | On-device stream extraction from YouTube, TikTok, SoundCloud, etc. |
| **Image Loading** | Coil | Asynchronous cover art loading and memory caching |
| **Storage & Sharing** | Room (SQLite) + `FileProvider` | Indexed local library database, JSON backup export/import, and secure URI file sharing |

## Roadmap

- [x] Offline YouTube & TikTok audio downloading without re-encoding
- [x] Jetpack Media3 background playback service & `DualDeckPlayer` A/B transitions
- [x] Automatic cover art, MiniPlayer & swipeable full-screen PlayerScreen
- [x] Manual track metadata/cover editing, search, Grid/List views, sorting & batch selection
- [x] Direct downloading via Android **Share** menu & background download queue
- [x] Outgoing single & batch audio file sharing (`Artist - Title`)
- [x] Settings screen with storage stats, cache cleaner & legal notices
- [x] Custom playlists with drag-and-drop reordering & cover customization
- [x] Selective JSON library export/import with URL duplicate detection
- [x] Playback speed control (`Slowed / Sped Up`), `Reverb`, `Bass` & Smart Normalization
- [x] Native 9:16 video clip creator with custom backgrounds, OpenGL visuals & TikTok sharing
- [x] Playback queue ("Up Next") with duplicate support, Shuffle alignment & dedicated Queue screen
- [x] Proximity-based Ear Speaker Mode with earpiece routing & auto-pause/resume
- [x] Local Room (SQLite) library database with automatic legacy migration
- [ ] Customizable backgrounds for the main full-screen player
- [ ] Shareable custom visual themes (`.fvktheme` format for backgrounds + particle presets)
- [ ] Playback queue reordering
- [ ] Local on-device AI for automatic metadata cleanup & lyrics/subtitles

## Building from Source

1. Clone the repository:
   ```bash
   git clone [https://github.com/maxkunev/fvkLI.git](https://github.com/maxkunev/fvkLI.git)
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
