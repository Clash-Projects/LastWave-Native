# LastWave iOS 18+ Swift 6 — Shared Interface Contract

Single source of truth between **Workstream A (Backend, Audio, Intents, CI)** and **Workstream B (Liquid Glass UI, Metal Shaders, Dynamic Island, Widgets)**.
Grounded in `Clash-Projects/LastWave-Native` (`AGENTS.md`, `DESIGN.md`, `core/`, `app/`). Skipped: `wear/`, `audio/decent-usb-audio-driver/`.

## 1. Targets & Build Settings

| Setting | `LastWave` | `LastWaveWidgets` |
|---|---|---|
| Platform / Swift | iOS 18.0+ / Swift 6.0 | iOS 18.0+ / Swift 6.0 |
| Bundle ID | `com.lastwave.ios` | `com.lastwave.ios.widgets` |
| App Group | `group.com.lastwave.ios` | `group.com.lastwave.ios` |
| Flags | *(none)* | `WIDGET_EXTENSION` |
| Capabilities | `UIBackgroundModes: [audio, fetch]`, `NSSupportsLiveActivities: YES` | `com.apple.widgetkit-extension` |
| Signing | `CODE_SIGNING_ALLOWED=NO`, `CODE_SIGNING_REQUIRED=NO` | same |

Shared source files compiled into BOTH targets:
- `ios/LastWave/Core/Models/SharedWidgetState.swift`
- `ios/LastWave/Core/Intents/PlaybackIntents.swift` (`PlayerStore.shared` calls guarded by `#if !WIDGET_EXTENSION`)

## 2. Core Value Types (`Sendable`, `Codable`, `Equatable`, `Hashable`)
- `MediaType` (`.song`, `.podcastEpisode`), `RepeatMode` (`.off`, `.all`, `.one`), `PlayableTrack`
- `MixShape` (`.equalPower`, `.holdOutgoing`, `.bassSwap`), `DeckBlendTelemetry`, `QualityBadgeInfo`, `MusicPlayerState`
- `VocalRole`, `LyricSyllable`, `LyricLine`, `LyricsPayload`, `LyricsState`
- `HomeShelfModel`, `HomeCardItem`, `BrowseEntityKind`, `BrowseEntity`, `SearchResultsModel`
- `SavedPlaylistDTO`, `DownloadedTrackDTO`, `ListeningHistoryDTO`, `TrackStatRow`, `ListeningStatsDTO`
- `ExternalPlaylistSource`, `ExternalTrackRow`, `ExternalPlaylistPreview`, `MatchProgress`
- `JamRoomState`, `JamParticipant`, `JamChatMessage`, `JamRoomSummary`, `JamRoomMode`, `JamStation`
- `AudioTagData`, `MusicHapticsMode`, `MusicHapticsIntensity`, `MusicHapticsConfig`
- `EqualizerSettings` (15 ISO 2/3-octave bands `[25, 40, 63, 100, 160, 250, 400, 630, 1000, 1600, 2500, 4000, 6300, 10000, 16000]` Hz, ±12 dB), `EqPreset`, `PeqFilterType`, `PeqFilter`, `PeqSettings`, `AutoEqEntry`, `AutoEqTarget`
- `CanvasArtwork`

## 3. Shared Protocols
- `AudioEngineProtocol`: dual-deck playback, gapless, crossfade, Automix, 15-band EQ, time/pitch, ReplayGain, skip silence, rhythm callback
- `MusicHapticsControlling`: config update, PCM analysis, preview pulse, stop
- `LyricsProviding`: `fetchLyrics(for:localSyncedLrc:localPlain:) async -> LyricsState`
- `ScrobblingService`: `updateNowPlaying(track:)`, `scrobble(track:startedAt:)`

## 4. Shared Widget / Live Activity Contract
- `SharedConstants`: `appGroupID = "group.com.lastwave.ios"`, `darwinCommandNotification = "com.lastwave.ios.widgetCommand"`, `widgetKindPlayback = "LastWavePlaybackWidget"`, `urlScheme = "lastwave"`
- `WaveWidgetSnapshot`, `WaveQueueTrack`, `WavePlaylistShortcut`, `WidgetPendingCommand`, `SharedStateStore`
- `LastWavePlaybackAttributes: ActivityAttributes` with `ContentState` carrying track metadata, `isPlaying`, `isFavorite`, `musicHapticsEnabled`, `isAutomixing`, `isLossless`, `qualityBadge`, `currentLyricLine`, `timerStartEpoch`, `timerEndEpoch`, `accentHex`, `waveformSeed`
- `AppIntents`: `PlayPauseIntent`, `NextTrackIntent`, `PreviousTrackIntent`, `ToggleFavoriteIntent`, `ToggleMusicHapticsIntent`

## 5. `@MainActor @Observable` Stores
- `AppSettingsStore`: theme/19 palettes/AMOLED/liquidGlass, audio/Automix/crossfade/skipSilence/ReplayGain/Hi-Res, MusicHaptics, 15-band EQ + AutoEQ, lyrics, integrations (YTM, Last.fm, Spotify, ListenBrainz, Discord, Jam)
- `LibraryStore`: playlists, likes, downloads, history, stats, searchHistory, importers (Spotify/Apple Music/CSV), Tag Editor persistence, YTM sync
- `PlayerStore` (`static let shared`): `state`, `lyrics`, `activeLyricIndex`, `canvasArtwork`, `artworkDominantHex`, `artworkPaletteHexes`, `rhythmBassLevel`, `rhythmOverallLevel`, `jamState`, transport/queue/sleep/radio/lyrics/canvas/haptics/EQ/widget/deep-link/Jam/Discord/home/search actions

## 6. 19 Color Palettes (Exact Repo Hexes)
1. LastWave Signature (`lastwave`): `#C9FB00` / `#012226`
2. Crimson (`crimson`): `#E03030`
3. Violet (`violet`): `#7C4DFF`
4. Ocean (`ocean`): `#2196C6`
5. Sage (`sage`): `#6B9E6B`
6. Amber (`amber`): `#E0A030`
7. Rose (`rose`): `#E0507A`
8. Vanilla Gold (`vanilla_gold`): `#D9BD82`
9. Monochrome (`monochrome`): `#777777`
10. Oceanic Midnight (`oceanic_midnight`): `#080F1C` / `#67E8F9`
11. Emerald Silk (`emerald_silk`): `#052E35` / `#B5DF8E`
12. After Hours Crimson (`supernova_crimson`): `#090E19` / `#F29B58`
13. Ultramarine Cascade (`ultramarine_cascade`): `#0B1033` / `#818CF8`
14. Cover Story (`editorial_cover`): `#18181B` / `#FDE68A`
15. Oceanic Jade (`oceanic_jade`): `#041826` / `#A8DFCD`
16. Temporal Orbit (`temporal_orbit`): `#090C18` / `#FEF3C7`
17. Night Rider Galaxy (`lunar_obsidian`): `#090C18` / `#CBD5E1`
18. Glass Archive (`glass_archive`): `#0A0E18` / `#FDE68A`
19. Theatrical Poster (`verdict_poster`): `#090D14` / `#D8B47A`
