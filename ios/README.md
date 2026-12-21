# LastWave for iOS (`ios/`)

Native **Swift 6 / SwiftUI** port of [LastWave-Native](https://github.com/Clash-Projects/LastWave-Native), built via **XcodeGen** and GitHub Actions (`macos-latest`, **Xcode 26.6**) as an **unsigned `.ipa`** compatible with free Apple Developer accounts (AltStore / SideStore).

---

## Device Target & Entitlements

- **Runtime Target:** Configured for **iPhone 17 base model** (`iPhone18,3` / `MG6N4HN/A` — 6.3″ `1206 × 2622 px` / `402 × 874 pt`, Dynamic Island, **120Hz ProMotion** via `CADisableMinimumFrameDurationOnPhone: true`). Simulator remains allowed for testing.
  - `TARGETED_DEVICE_FAMILY: "1"` (iPhone-only).
  - *Note:* iOS does not expose regional sales part numbers (such as `MG6N4HN/A`) through public APIs, nor can `Info.plist` block installation on other iPhones at the OS installer level. The app checks `utsname` (`hw.machine == "iPhone18,3"`) at launch.
- **Deployment Target:** iOS 18.0+ (with iOS 26.0+ public API support for animated Lock Screen artwork).
- **Free-Account Safe:** Only one entitlement is used in `LastWave.entitlements` and `LastWaveWidgets.entitlements`: `group.com.lastwave.ios`. Zero paid capabilities (`ShazamKit`, `CarPlay`, etc.) and zero extra App IDs.

---

## Features Built

### Audio Streaming, Lossless Addons & Engine
- **YouTube Music InnerTube Client (`Core/InnerTube/`):** Search (6 filters), Home mood chips & shelves, personalized radios, account OAuth/sync, `JavaScriptCore` cipher/signature handling, `visitorData`, `VISIONOS`/`ANDROID_VR`/`TVHTML5_SIMPLY` profile handling, Moods & Genres, New Releases, and Podcasts with timestamp resume.
- **Modular HTTP Lossless Addon Pipeline (`Core/Lossless/`):** Implements LastWave's standard HTTP addon protocol (`/manifest.json`, `/search`, `/stream/{id}`, `/prewarm/{id}`, `X-LW-TS`/`X-LW-Sign` HMAC signing, `X-LW-Intent`, `429 Retry-After`, parallel race mode, cooldown circuit-breaker) with automatic fallback to iOS-native M4A/AAC/HLS streams.
  - One-tap install via **`lastwave://addon?url=...&name=...&secret=...`**, **drag-to-reorder priority** (`.onMove`), and **plaintext JSON config import**.
  - *Limitation:* Official encrypted `.lwp` (`LWP2`) packages from the signed Android build use an AES-256-GCM key bound to the Android native build and cannot be decrypted on iOS; the importer detects and explains this cleanly.
- **Dual-Backend Audio Engine (`Audio/LastWaveAudioEngine.swift`):** `AVAudioEngine` dual decks (local downloads & progressive cached streams ≤ 12 MB) + `AVPlayer` fallback (HLS `.m3u8` / large Hi-Res FLAC), gapless playback, Automix crossfade transitions, RMS skip silence, ReplayGain / LUFS loudness estimation, speed (`0.5×–2.0×`) & pitch (`-12` to `+12 st`) with *Normal / Slowed + Reverb / Nightcore* presets, `MPRemoteCommandCenter` & `MPNowPlayingInfoCenter`, soft ~140 ms play/pause fade ramp, and **auto-pause on headphone/AirPods/DAC disconnect** (`.oldDeviceUnavailable`).
- **Quick Audio Quality Switcher:** Change between `Data Saver`, `Standard`, `CD Lossless`, and `Hi-Res Lossless` from `SignalPathSheet` or Settings with instant reload at the current timestamp.

### DSP, AutoEQ & Music Haptics
- **15-Band Parametric Equalizer & AutoEQ (`Core/AutoEQ/`, `UI/Equalizer/`):** `AVAudioUnitEQ`, preamp, bass boost shelf (`72 Hz`), spatializer/virtualizer, Studio Master Clarity presets, online AutoEQ search, **bundled offline target curves** (`autoeq_targets.json` Over-Ear / In-Ear), **Per-Output EQ Memory** (auto-switches by `outputRouteName`), and individual `ParametricEQ.txt` **Import / Export / Paste**.
- **Stronger CoreHaptics + Taptic Engine (`Audio/MusicHapticsEngine.swift`, `UI/Theme/UIHaptics.swift`):** Real-time `Accelerate`/`vDSP` 3-band FFT beat analyzer (`28–165 Hz` sub-bass kick, vocal phrasing, crisp hi-hat ticks) with `isAutoShutdownEnabled = false` during active playback so bass drops never miss, stronger intensity scaling (`.light: 0.62`, `.medium: 0.88`, `.strong: 1.00`), layered transient + resonant sub-bass decay curves, and punchier Taptic Engine feedback across UI controls.
  - *Note:* Real-time PCM haptics & DSP run on `AVAudioEngine` tracks (offline downloads and cached streams ≤ 12 MB).

### Native Lock Screen, Animated Covers & Widgets
- **Native System Now Playing & Dynamic Island:** Custom ActivityKit Dynamic Island and custom Lock Screen Live Activity (`LastWaveLiveActivity.swift`) have been **removed**, and `NSSupportsLiveActivities` is set to `false` so iOS displays only the stock native Dynamic Island and Lock Screen player with album artwork (legacy activities are auto-ended on launch).
- **iOS 26 Animated Lock Screen Artwork (`Core/Video/AnimatedArtworkCache.swift`):** Uses Apple's official public iOS 26+ `MPMediaItemAnimatedArtwork` API (`MPNowPlayingInfoCenter.supportedAnimatedArtworkKeys`, `3x4` & `1x1`) to show looping covers on the Lock Screen — preferring **Spotify Canvas** (`9:16` center-cropped to exact `3:4`) then **Tidal `750x750.mp4`** (`1:1`), with pre-downloaded local `.mp4` files and pre-extracted first-frame previews to prevent Lock Screen stalls. Falls back cleanly to static artwork on older iOS or HLS-only sources.
- **Widgets & Control Center (`LastWaveWidgets/`):** Home Screen / Lock Screen widgets (`LastWavePlaybackWidget`) plus iOS 18 `ControlWidget` toggles (`LastWavePlayPauseControl`, `LastWaveHapticsControl`) and **iPhone 17 Action Button `AppIntent`s** (*Identify Song*, *Play Liked Mix*, *Play/Pause*, *Next*, *Music Haptics*).

### Lyrics, Discovery & Integrations
- **Multi-Provider Lyrics (`Core/Lyrics/`):** Offline `.lrc` → Memory → SwiftData cache → BetterLyrics (TTML/word-sync) → LRCLIB → YouTube Music timed lyrics → Kugou → NetEase → YouTube Captions → Genius/plain fallback. Includes syllable-by-syllable karaoke sweep, romanization, 18-language translation, offset controls, `18–34 pt` font size slider, long-press Copy Line / Copy Full Lyrics, **`.lrc`/`.txt` export**, auto-pause scroll + **Sync** pill, and 3× shareable Lyric Quote Cards (`ImageRenderer`).
- **Spotify OAuth PKCE & Library Sync (`Core/Spotify/`):** `ASWebAuthenticationSession` (`lastwave://callback`), Keychain storage & auto-refresh, Bearer token / `sp_dc` cookie fallback, paginated Liked Songs & playlist sync matched into SwiftData, and Spotify Canvas resolution (Pathfinder + raw protobuf).
- **Other Integrations:** SponsorBlock intro/segment auto-skip, Last.fm auth & scrobbling, ListenBrainz token submission, Discord Rich Presence WebSocket client, Listen Together (`JamClient`), and **pure-Swift FFT Song Recognition** (`Core/Recognition/SongRecognitionService.swift`, microphone permission only — zero `ShazamKit` entitlement).

### Liquid Glass UI & Quality-of-Life Features
- **UI Shell (`UI/`):** 3-tab floating Liquid Glass pill dock (with Classic toggle), custom `.metal` rounded-rect SDF refraction shader, `MeshGradient` artwork backdrop, 19 color palettes + Light / Dark / Pure Black AMOLED, Spotify-style full-bleed looping video Canvas inside `FullPlayerView`, `WavyProgressBar`, `HomeView` Quick Picks 2-row grid & mood chips, `SearchView` 6-filter search & parallax detail headers, and `StatsWrappedView` with 3× `ImageRenderer` Wrapped poster.
- **Full QOL Suite:**
  - Offline-Only Mode & Storage / Cache Manager (downloads kept safe when clearing caches; includes animated artwork cache size)
  - Separate Streaming vs. Download quality tiers & **Wi-Fi-Only Downloads**
  - **Gapless Album Protect**, **"Hear Transition" (Last 12s)** crossfade preview, and **A–B Segment Loop**
  - **Smart Shuffle** (avoids same primary artist back-to-back) & **Never-Play / Blocklist** (manageable in Settings)
  - **Timestamped Bookmarks & Notes** inside `SignalPathSheet`
  - **QR Code Share** (`CoreImage`) for playlists and Listen Together rooms
  - **Undo Toast** (queue remove / clear), **Sleep Timer +5 min** quick extend & 10s volume fade-out, and **Auto-Resume on Launch**
  - **Keep Screen Awake** during Lyrics/Canvas, **Double-Tap Left/Right** artwork/Canvas to seek `-10s`/`+10s`, **Share Song Link**, and **Low Power Mode Canvas Auto-Saver**
  - **Foreground Clipboard Link Prompt** (YouTube Music / Spotify links)
  - **Local Audio Import** (FLAC/ALAC/M4A/MP3/WAV/AIFF), **M3U/M3U8 Import & Export**, **Duplicate Track Cleaner**, **Per-Playlist Sort & Custom Cover (`PhotosPicker`)**, **JSON Backup & Restore**, and **Session Restore** across restarts
  - Binary MP4/M4A `ilst` tag writer (`AudioTagWriter.swift`) with `stco`/`co64` offset repair

---

## Building the Unsigned `.ipa`

The iOS build runs on GitHub Actions via `.github/workflows/build-ios-ipa.yml`:

1. Push to `feat/ios-port`:
   ```powershell
   git push origin feat/ios-port
   ```
2. Open the repository's **Actions** tab and wait for the macOS / Xcode 26.6 workflow to finish.
3. Download **`LastWave-unsigned-IPA.zip`** and **unzip it** to extract `LastWave-unsigned.ipa`.
4. Sideload `LastWave-unsigned.ipa` onto your iPhone 17 (`iPhone18,3`) with AltStore or SideStore (free Apple ID compatible).

---

## Key Directory Layout

```text
ios/
├── project.yml                  # XcodeGen config (iPhone-only, Swift 6 strict concurrency)
├── LastWave/
│   ├── App/                     # LastWaveApp (iPhone18,3 launch gate & lifecycle)
│   ├── Audio/                   # LastWaveAudioEngine, MusicHapticsEngine
│   ├── Core/
│   │   ├── AutoEQ/              # 15-band EQ, PEQ math, AutoEQ catalog
│   │   ├── Backup/              # JSON backup/restore
│   │   ├── InnerTube/           # YTM API, auth, JavaScriptCore cipher
│   │   ├── Intents/             # AppIntents, Action Button shortcuts, widget sync
│   │   ├── Jam/                 # Listen Together WebSocket client
│   │   ├── Lossless/            # HTTP Addon client & resolver
│   │   ├── Lyrics/              # Multi-provider lyrics + translation/romanization
│   │   ├── Models/              # Shared DTOs & widget state
│   │   ├── Presence/            # Discord Rich Presence WS
│   │   ├── Recognition/         # Pure-Swift FFT song recognition
│   │   ├── Scrobbler/           # Last.fm & ListenBrainz
│   │   ├── Spotify/             # OAuth PKCE, sp_dc sync, importer
│   │   ├── State/               # PlayerStore, LibraryStore, AppSettingsStore, EQManager, QOL helpers
│   │   ├── Storage/             # SwiftData, DownloadManager, AudioTagWriter
│   │   └── Video/               # CanvasRepository, AnimatedArtworkCache (iOS 26)
│   ├── Resources/               # Assets.xcassets, autoeq_targets.json
│   └── UI/                      # Liquid Glass SwiftUI views, Metal shader, UIHaptics, QRCodeSheet
└── LastWaveWidgets/             # Home/Lock widgets & iOS 18 ControlWidgets (no custom Live Activity)
```

---

## Disclaimer

LastWave for iOS is an open-source, non-commercial port for educational and personal use and is not affiliated with Google, YouTube Music, Spotify, Apple, Tidal, or Last.fm.
