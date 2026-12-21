<div align="center">

<img src="assets/LastWave_banner_v2_1440p.png" alt="LastWave Banner" width="100%" style="border-radius: 16px;" />

<h1>LastWave for iOS</h1>

**Native Swift 6 / SwiftUI YouTube Music client with Liquid Glass UI, Lossless Addons, Automix, 15-Band AutoEQ, CoreHaptics Music Haptics & iOS 26 animated Lock Screen artwork — unsigned `.ipa` safe for free Apple Developer accounts.**

</div>

---

## Overview

This branch (`feat/ios-port`) is **iOS-only** (Android, Wear OS, Gradle, and Android CI workflows have been removed from the working tree; full Android history remains in Git history / `main`).

- **Runtime Target:** Configured for **iPhone 17 base model** (`iPhone18,3` / `MG6N4HN/A`, 6.3″ `1206 × 2622 px` / `402 × 874 pt`, Dynamic Island, **120Hz ProMotion** via `CADisableMinimumFrameDurationOnPhone: true`). `TARGETED_DEVICE_FAMILY: "1"` (iPhone-only; Simulator stays allowed for testing).
- **Entitlements (Free-Account Safe):** Strictly `group.com.lastwave.ios` only — zero paid entitlements (`ShazamKit`, `CarPlay`, etc.) and zero extra App IDs.
- **Deployment Target:** iOS 18.0+ (uses Apple's public iOS 26+ `MPMediaItemAnimatedArtwork` API when available).

For full architecture notes, limitations, and directory layout, see **[`ios/README.md`](ios/README.md)**.

---

## Key Features

- **Streaming & Lossless Addons:** YouTube Music InnerTube (search, mood chips, radios, `JavaScriptCore` cipher, OAuth/sync, Moods & Genres, New Releases, Podcasts) + HTTP Lossless Addon protocol (`/manifest.json`, `/search`, `/stream/{id}`, `/prewarm/{id}`, HMAC signing, race mode, `lastwave://addon` deep-link, JSON import, priority reorder) + instant Audio Quality tier switching (`Data Saver`, `Standard`, `CD Lossless`, `Hi-Res Lossless`).
- **Audio Engine & DSP:** `AVAudioEngine` dual decks + `AVPlayer` fallback, Automix crossfade, Gapless Album Protect, 12s crossfade preview, A–B segment loop, RMS skip silence, ReplayGain / LUFS normalization, speed/pitch presets, soft ~140 ms play/pause fade, and auto-pause on headphone/AirPods/DAC disconnect.
- **Equalizer & Haptics:** 15-band `AVAudioUnitEQ`, preamp, bass boost shelf, spatializer, Studio Master Clarity, online AutoEQ + bundled offline target curves (`autoeq_targets.json`), Per-Output EQ memory, `ParametricEQ.txt` import/export/paste, and upgraded CoreHaptics (`vDSP` 3-band FFT) + Taptic Engine UI haptics.
- **Native Lock Screen & Canvas:** Custom ActivityKit Dynamic Island / Lock Screen Live Activity removed — uses stock iOS Now Playing + **iOS 26 `MPMediaItemAnimatedArtwork`** looping Lock Screen covers (Spotify Canvas cropped to `3:4`, Tidal `1:1` `.mp4`) alongside in-app full-bleed Video Canvas (`AVPlayerLooper`).
- **Lyrics & Integrations:** Multi-provider karaoke word-sync lyrics (BetterLyrics, LRCLIB, YouTube Music, Kugou, NetEase, Captions, Genius), romanization, 18-language translation, font size slider (`18–34 pt`), copy line/full lyrics, `.lrc`/`.txt` export, Spotify OAuth PKCE / `sp_dc` sync, SponsorBlock, Last.fm / ListenBrainz, Discord Rich Presence, Listen Together (`JamClient`), and pure-Swift FFT Song Recognition (zero `ShazamKit`).
- **QOL & Widgets:** Home/Lock widgets & iOS 18 Control Center toggles, iPhone 17 Action Button shortcuts (*Identify Song*, *Play Liked Mix*), Offline-Only Mode, Storage & Cache Manager, Wi-Fi-Only Downloads & separate download tier, Never-Play blocklist, timestamped bookmarks, QR code share, Smart Shuffle, M3U import/export, duplicate cleaner, custom playlist covers (`PhotosPicker`), foreground clipboard link prompt, undo toast, Low Power Mode Canvas saver, local audio import, JSON backup/restore, and session restore.

---

## Building the Unsigned `.ipa`

The iOS build runs automatically on GitHub Actions via [`.github/workflows/build-ios-ipa.yml`](.github/workflows/build-ios-ipa.yml) (`macos-latest`, **Xcode 26.6**, `xcodegen`):

```powershell
git push origin feat/ios-port
```

1. Open **Actions** on GitHub and wait for **Build LastWave iOS (Unsigned IPA)** to finish.
2. Download **`LastWave-unsigned-IPA.zip`** and unzip it to extract `LastWave-unsigned.ipa`.
3. Sideload onto your iPhone 17 (`iPhone18,3`) with AltStore or SideStore (free Apple ID compatible).

---

## Acknowledgements

Based on **[Clash-Projects/LastWave-Native](https://github.com/Clash-Projects/LastWave-Native)** and inspired by open-source projects including Metrolist, SimpMusic, InnerTune, AutoEQ, SponsorBlock, and LRCLIB.

---

## Disclaimer

LastWave for iOS is an open-source, non-commercial application for educational and personal use and is not affiliated with Google LLC, YouTube, YouTube Music, Spotify, Apple Inc., Tidal, or Last.fm.
