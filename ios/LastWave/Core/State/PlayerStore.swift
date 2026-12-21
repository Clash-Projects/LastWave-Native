import Foundation
import Observation
import SwiftUI
import UIKit

@MainActor
@Observable
public final class PlayerStore {
    public static let shared = PlayerStore()

    public var state = MusicPlayerState()
    public var lyrics: LyricsState = .idle
    public var activeLyricIndex: Int = 0
    public var canvasArtwork: CanvasArtwork?
    public var artworkDominantHex: String = "#C9FB00"
    public var artworkPaletteHexes: [String] = ["#012226", "#063E45", "#147E70", "#C9FB00", "#080F1C", "#38E5B7", "#01181B", "#23656E", "#A6FF38"]
    public var rhythmBassLevel: Float = 0
    public var rhythmOverallLevel: Float = 0
    public var spectrumLevels: [Float] = Array(repeating: 0, count: 24)
    public var activeLyricsProvider: LyricsProvider = .auto
    public var pendingQuickAction: String?
    public var jamState = JamRoomState()

    public var effectiveLyricsOffsetMs: Int {
        let routeOff = settings.perOutputLyricsOffsetEnabled
            ? settings.lyricsOffsetMs(forRoute: state.outputRouteName)
            : 0
        return settings.lyricsOffsetMs + routeOff
    }

    public var homeShelves: [HomeShelfModel] = []
    public var homeMoodChips: [InnerTubeAPI.HomeMoodChip] = []
    public var selectedMoodChip: InnerTubeAPI.HomeMoodChip?
    public var isLoadingHome = false
    public var homeError: String?
    public var searchResults = SearchResultsModel()
    public var isSearching = false

    public var isFullPlayerPresented = false
    public var isQueuePresented = false
    public var hidePlaybackChrome = false
    public var activeStreamSource: String = ""
    public var pendingDeepLinkRoute: String?
    public var toastMessage: String?
    public var toastUndoLabel: String?
    public var toastUndoAction: (() -> Void)?
    public var abLoopStartMs: Int64?
    public var abLoopEndMs: Int64?
    public var pendingClipboardLink: DetectedMusicLink?
    private var lastPromptedClipboardURL: String?
    private var didAttemptAutoResume = false

    public var canvasVideoURL: URL? { canvasArtwork?.videoURL }

    public var sponsorMarkerFractions: [(start: Double, end: Double)] {
        let durSec = Double(state.durationMs) / 1000.0
        guard durSec > 1.0, settings.sponsorBlockEnabled else { return [] }
        return activeSponsorSegments.compactMap { seg in
            let s = min(1.0, max(0.0, seg.startSeconds / durSec))
            let e = min(1.0, max(s, seg.endSeconds / durSec))
            return e > s ? (s, e) : nil
        }
    }

    private let engine: LastWaveAudioEngine
    private let settings: AppSettingsStore
    private let library: LibraryStore
    private var sleepTimerTask: Task<Void, Never>?
    private var sleepTimerSavedVolume: Float?
    private var playRequestId: Int = 0
    private var activePlayTask: Task<Void, Never>?
    private var resolvedStreamCache: [String: (stream: ResolvedAudioStream, expiresAt: Date)] = [:]
    private var scrobbledTrackId: String?
    private var lastLiveActivitySync = Date.distantPast
    private var playbackStartedAt = Date()
    private var activeSponsorSegments: [SponsorSegment] = []
    private var skippedSegmentStarts: Set<Int> = []
    private var lastResolvedStream: ResolvedAudioStream?
    private var playbackRetryCount = 0
    private var restoredColdSession = false
    private let sessionDefaults = UserDefaults(suiteName: SharedConstants.appGroupID) ?? .standard
    private static let sessionKey = "lw_last_session_v1"

    private struct SavedPlaybackSession: Codable, Sendable {
        let current: PlayableTrack
        let queue: [PlayableTrack]
        let currentIndex: Int
        let sourceLabel: String
        let positionMs: Int64
        let durationMs: Int64
        let shuffleEnabled: Bool
        let repeatMode: Int
    }

    public init(engine: LastWaveAudioEngine = .shared, settings: AppSettingsStore = .shared, library: LibraryStore = .shared) {
        self.engine = engine; self.settings = settings; self.library = library
        wireCallbacks()
        engine.applyEqualizer(settings.equalizer)
        engine.setReplayGain(trackGainDb: 0, enabled: settings.replayGainEnabled)
        engine.setVolumeBoostDb(Float(settings.volumeBoostDb))
        engine.setSkipSilenceEnabled(settings.skipSilenceEnabled)
        engine.setAutomix(enabled: settings.automixEnabled, crossfadeSeconds: settings.crossfadeSeconds, mixShape: settings.mixShape)
        MusicHapticsEngine.shared.updateConfig(settings.musicHaptics)
        restoreSession()
        observeWidgetDarwinNotification()
        Task.detached(priority: .background) {
            LastWaveAudioEngine.pruneStreamCache(maxBytes: 150 * 1024 * 1024)
        }
    }

    public func saveSession() {
        guard let current = state.current else {
            sessionDefaults.removeObject(forKey: Self.sessionKey)
            return
        }
        let cappedQueue = Array(state.queue.prefix(60))
        let safeIdx = max(0, min(cappedQueue.count - 1, state.currentIndex))
        let snap = SavedPlaybackSession(
            current: current,
            queue: cappedQueue.isEmpty ? [current] : cappedQueue,
            currentIndex: cappedQueue.isEmpty ? 0 : safeIdx,
            sourceLabel: state.sourceLabel,
            positionMs: max(0, state.positionMs),
            durationMs: max(0, state.durationMs),
            shuffleEnabled: state.shuffleEnabled,
            repeatMode: state.repeatMode.rawValue
        )
        if let data = try? JSONEncoder().encode(snap) {
            sessionDefaults.set(data, forKey: Self.sessionKey)
        }
    }

    private func restoreSession() {
        guard let data = sessionDefaults.data(forKey: Self.sessionKey),
              let snap = try? JSONDecoder().decode(SavedPlaybackSession.self, from: data) else { return }
        state.current = snap.current
        state.queue = snap.queue
        state.currentIndex = max(0, min(snap.queue.count - 1, snap.currentIndex))
        state.sourceLabel = snap.sourceLabel
        state.positionMs = snap.positionMs
        state.durationMs = snap.durationMs
        state.shuffleEnabled = snap.shuffleEnabled
        state.repeatMode = RepeatMode(rawValue: snap.repeatMode) ?? .off
        state.isPlaying = false
        restoredColdSession = true
        Task {
            let pal = await ArtworkPaletteExtractor.extract(from: snap.current.artworkURL)
            artworkDominantHex = pal.dominant
            artworkPaletteHexes = pal.mesh
        }
    }

    private func wireCallbacks() {
        engine.onStateChange = { [weak self] newState in
            Task { @MainActor in
                guard let self else { return }
                let prevQueue = self.state.queue; let prevIdx = self.state.currentIndex
                let prevShuffle = self.state.shuffleEnabled; let prevRepeat = self.state.repeatMode
                let prevSleep = self.state.sleepTimerRemainingMs; let prevSleepEnd = self.state.sleepAtEndOfTrack
                var merged = newState
                merged.queue = prevQueue; merged.currentIndex = prevIdx
                merged.shuffleEnabled = prevShuffle; merged.repeatMode = prevRepeat
                merged.sleepTimerRemainingMs = prevSleep; merged.sleepAtEndOfTrack = prevSleepEnd
                merged.isJamActive = self.jamState.isInRoom
                self.state = merged
                if Date().timeIntervalSince(self.lastLiveActivitySync) > 1.5 {
                    self.lastLiveActivitySync = Date()
                    await self.syncLiveActivityAndWidgets()
                }
            }
        }
        engine.onPositionTick = { [weak self] posMs, durMs in
            Task { @MainActor in
                guard let self else { return }
                if self.state.positionMs != posMs { self.state.positionMs = posMs }
                if self.state.durationMs != durMs { self.state.durationMs = durMs }
                self.updateActiveLyric(positionMs: posMs + Int64(self.effectiveLyricsOffsetMs))
                self.checkSponsorBlockSkip(positionMs: posMs)
                if let a = self.abLoopStartMs, let b = self.abLoopEndMs, b > a + 500, posMs >= b {
                    self.engine.seek(toMs: a)
                }
                if self.state.sourceLabel == "Podcasts", durMs > 0, (posMs / 1000) % 5 == 0, let cur = self.state.current {
                    self.library.savePodcastProgress(episodeId: cur.videoId ?? cur.id, showId: cur.showId ?? "podcast", positionMs: posMs, durationMs: durMs)
                }
                if durMs > 15_000, posMs >= min(durMs / 2, 120_000),
                   let track = self.state.current, self.scrobbledTrackId != track.id {
                    self.scrobbledTrackId = track.id
                    self.library.recordListen(track: track, durationMs: durMs)
                    if !self.settings.offlineOnlyMode {
                        let started = self.playbackStartedAt
                        Task {
                            await LastFmClient.shared.scrobble(track: track, startedAt: started)
                            let lb = self.settings.listenBrainzToken
                            if !lb.isEmpty { await LastFmClient.shared.submitListenBrainz(token: lb, track: track, startedAt: started) }
                        }
                    }
                }
            }
        }
        engine.onTrackFinished = { [weak self] in
            Task { @MainActor in
                guard let self else { return }
                if self.state.sleepAtEndOfTrack { self.cancelSleepTimer(); self.engine.pause(); return }
                if self.state.repeatMode == .one, let track = self.state.current {
                    self.playTrack(track, queue: self.state.queue, sourceLabel: self.state.sourceLabel)
                } else { self.skipNext() }
            }
        }
        engine.onRhythmLevel = { [weak self] bass, overall in
            Task { @MainActor in
                self?.rhythmBassLevel = bass
                self?.rhythmOverallLevel = overall
            }
        }
        engine.onSpectrumLevels = { [weak self] bars in
            Task { @MainActor in
                guard let self, self.settings.spectrumVisualizerEnabled else { return }
                self.spectrumLevels = bars
            }
        }
        engine.onRemoteNext = { [weak self] in
            Task { @MainActor in self?.skipNext() }
        }
        engine.onRemotePrevious = { [weak self] in
            Task { @MainActor in self?.skipPrevious() }
        }
        engine.onRemoteToggleFavorite = { [weak self] in
            Task { @MainActor in self?.toggleFavoriteCurrent() }
        }
        engine.onOutputRouteChanged = { [weak self] routeName in
            Task { @MainActor in
                guard let self, self.settings.perOutputEQEnabled,
                      let profile = self.settings.outputEQProfile(for: routeName) else { return }
                let next = profile.applying(onto: self.settings.equalizer)
                self.applyEqualizer(next)
                EQManager.shared.settings = next
                self.showToast("EQ: \(profile.presetName) (\(routeName))")
            }
        }
        engine.onPlaybackFailed = { [weak self] errMsg in
            Task { @MainActor in
                guard let self, let cur = self.state.current else { return }
                let reqId = self.playRequestId
                if self.playbackRetryCount < 1 {
                    self.playbackRetryCount += 1
                    await self.retryWithInnerTubeFallback(track: cur, previousError: errMsg, requestId: reqId)
                } else if self.playRequestId == reqId {
                    self.state.error = errMsg
                    self.showToast(errMsg)
                }
            }
        }
        Task {
            await JamClient.shared.setCallbacks(
                onState: { [weak self] s in Task { @MainActor in self?.jamState = s; self?.state.isJamActive = s.isInRoom } },
                onPlayback: { [weak self] action, posMs, track in
                    Task { @MainActor in self?.handleRemoteJam(action: action, positionMs: posMs, track: track) }
                }
            )
        }
    }

    // MARK: - Transport

    public func playTrack(_ track: PlayableTrack, queue: [PlayableTrack]? = nil, sourceLabel: String = "LastWave", startAtMs: Int64 = 0, forceFreshResolve: Bool = false) {
        activePlayTask?.cancel()
        playRequestId &+= 1
        let myRequestId = playRequestId
        let tapStart = ProcessInfo.processInfo.systemUptime
        restoredColdSession = false
        if let queue, !queue.isEmpty {
            state.queue = queue
            state.currentIndex = queue.firstIndex { $0.id == track.id } ?? 0
        } else if !state.queue.contains(where: { $0.id == track.id }) {
            state.queue = [track]; state.currentIndex = 0
        } else if let idx = state.queue.firstIndex(where: { $0.id == track.id }) {
            state.currentIndex = idx
        }
        state.current = track; state.sourceLabel = sourceLabel; state.isBuffering = true; state.error = nil
        scrobbledTrackId = nil; playbackStartedAt = Date(); activeLyricIndex = 0
        activeSponsorSegments = []; skippedSegmentStarts = []; playbackRetryCount = 0
        activeLyricsProvider = .auto
        abLoopStartMs = nil; abLoopEndMs = nil
        let targetSpeed = (sourceLabel == "Podcasts" || track.mediaType == .podcastEpisode)
            ? settings.podcastPlaybackSpeed
            : settings.musicPlaybackSpeed
        engine.setSpeedAndPitch(speed: targetSpeed, pitchSemitones: state.pitchSemitones)

        let preferInstant: Bool
        switch settings.playbackStreamMode {
        case .instantAVPlayer:
            preferInstant = true
        case .fullDSPEngine:
            preferInstant = false
        case .auto:
            preferInstant = !(settings.equalizer.enabled || settings.equalizer.studioMasterClarityEnabled || settings.musicHaptics.enabled)
        }

        // Kick off SponsorBlock in parallel so it never blocks audio start.
        if !settings.offlineOnlyMode, settings.sponsorBlockEnabled, let vid = track.videoId {
            Task { [weak self] in
                let segs = await SponsorBlockClient.shared.fetchSegments(videoId: vid)
                guard let self, self.playRequestId == myRequestId else { return }
                self.activeSponsorSegments = segs
                if let intro = segs.first(where: { $0.category == "music_offtopic" && $0.startSeconds <= 2.5 && $0.endSeconds > $0.startSeconds }),
                   self.state.positionMs < 2_500 {
                    self.skippedSegmentStarts.insert(Int(intro.startSeconds))
                    self.engine.seek(toMs: Int64(intro.endSeconds * 1000.0))
                }
            }
        }

        activePlayTask = Task {
            do {
                let startMs: Int64 = max(0, startAtMs)
                let cacheKey = "\(track.id)|\(settings.qualityTier.rawValue)"
                let resolved: ResolvedAudioStream
                if let local = library.localDownload(for: track), FileManager.default.fileExists(atPath: local.filePath) {
                    let url = URL(fileURLWithPath: local.filePath)
                    let ext = url.pathExtension.lowercased()
                    resolved = ResolvedAudioStream(
                        url: url, mimeType: ext == "flac" ? "audio/flac" : "audio/mp4",
                        codec: ext.isEmpty ? "m4a" : ext, bitrateKbps: local.bitrateKbps,
                        durationMs: local.durationMs > 0 ? local.durationMs : track.durationMs,
                        isLossless: local.isLossless, sourceName: "Offline Download",
                        videoId: track.videoId, isHLS: false, isLocalFile: true
                    )
                } else if !forceFreshResolve, let tempCached = LastWaveAudioEngine.cachedLocalURL(forTrackId: track.id) {
                    let ext = tempCached.pathExtension.lowercased()
                    resolved = ResolvedAudioStream(
                        url: tempCached, mimeType: ext == "flac" ? "audio/flac" : "audio/mp4",
                        codec: ext.isEmpty ? "m4a" : ext,
                        durationMs: track.durationMs,
                        isLossless: ext == "flac" || ext == "wav" || ext == "alac",
                        sourceName: "Stream Cache",
                        videoId: track.videoId, isHLS: false, isLocalFile: true
                    )
                } else if settings.offlineOnlyMode {
                    state.isBuffering = false
                    state.error = "Offline-Only Mode is enabled"
                    showToast("Offline-Only Mode: download this track first")
                    return
                } else if !forceFreshResolve, let cached = resolvedStreamCache[cacheKey], cached.expiresAt > Date() {
                    resolved = cached.stream
                } else {
                    let fresh = try await LosslessMusicService.shared.resolveBestStream(
                        for: track,
                        tier: settings.qualityTier,
                        addons: settings.addons,
                        raceMode: settings.addonRaceEnabled,
                        isDownload: false
                    )
                    resolved = fresh
                    if !fresh.isLocalFile {
                        resolvedStreamCache[cacheKey] = (fresh, Date().addingTimeInterval(600))
                        if resolvedStreamCache.count > 24 {
                            let now = Date()
                            resolvedStreamCache = resolvedStreamCache.filter { $0.value.expiresAt > now }
                        }
                    }
                }
                guard myRequestId == playRequestId, !Task.isCancelled else { return }
                lastResolvedStream = resolved
                activeStreamSource = resolved.sourceName
                state.bitrateKbps = resolved.bitrateKbps
                state.audioCodec = resolved.codec
                state.isLossless = resolved.isLossless
                state.bitDepth = resolved.bitDepth
                state.samplingRateKHz = resolved.samplingRateKHz

                do {
                    try await engine.playResolved(track: track, stream: resolved, startMs: startMs, preferInstantStream: preferInstant, allowStreamCache: !forceFreshResolve)
                } catch is CancellationError {
                    return
                } catch {
                    guard myRequestId == playRequestId, !Task.isCancelled else { return }
                    resolvedStreamCache.removeValue(forKey: cacheKey)
                    if let vid = track.videoId, !vid.isEmpty, !resolved.isLocalFile {
                        await retryWithInnerTubeFallback(track: track, previousError: error.localizedDescription, requestId: myRequestId)
                    } else {
                        throw error
                    }
                }
                guard myRequestId == playRequestId, !Task.isCancelled else { return }
                let elapsedMs = Int((ProcessInfo.processInfo.systemUptime - tapStart) * 1000.0)
                DiagnosticsLog.shared.record(.stream, .info, "\(track.title) -> \(resolved.sourceName) \(resolved.codec ?? "?") in \(elapsedMs)ms")

                saveSession()
                applyAutomixSettings()

                // Fan out secondary network work in parallel so Next/Lyrics/Canvas never stall.
                Task { [weak self] in
                    guard let self, self.playRequestId == myRequestId else { return }
                    await self.refreshLyrics()
                }
                Task { [weak self] in
                    guard let self, self.playRequestId == myRequestId else { return }
                    await self.refreshCanvas()
                }
                if !settings.offlineOnlyMode {
                    Task { [weak self] in
                        guard let self, self.playRequestId == myRequestId else { return }
                        await self.prefetchNextTrack()
                    }
                    Task {
                        await LastFmClient.shared.updateNowPlaying(track: track)
                        await DiscordPresenceClient.shared.update(state: self.state, enabled: self.settings.discordPresenceEnabled, showWhenPaused: self.settings.discordShowWhenPaused)
                    }
                }
                lastLiveActivitySync = Date()
                Task { [weak self] in
                    guard let self, self.playRequestId == myRequestId else { return }
                    await self.syncLiveActivityAndWidgets()
                }
            } catch is CancellationError {
                return
            } catch {
                guard myRequestId == playRequestId else { return }
                DiagnosticsLog.shared.record(.audio, .error, "Playback failed for \(track.title): \(error.localizedDescription)")
                state.isBuffering = false; state.error = error.localizedDescription; showToast(error.localizedDescription)
            }
        }
    }

    public func togglePlayPause() {
        if !state.isPlaying, restoredColdSession || lastResolvedStream == nil, let cur = state.current {
            playTrack(cur, queue: state.queue, sourceLabel: state.sourceLabel, startAtMs: state.positionMs)
            return
        }
        if state.isPlaying { engine.pause() } else { engine.resume() }
        saveSession()
        lastLiveActivitySync = Date()
        Task {
            await syncLiveActivityAndWidgets()
            if !settings.offlineOnlyMode {
                await DiscordPresenceClient.shared.update(state: state, enabled: settings.discordPresenceEnabled, showWhenPaused: settings.discordShowWhenPaused)
            }
        }
    }

    public func skipNext() {
        guard !state.queue.isEmpty else { return }
        if state.shuffleEnabled && state.queue.count > 1 {
            let nonBlocked = state.queue.indices.filter { $0 != state.currentIndex && !settings.isTrackBlocked(state.queue[$0]) }
            let pool = nonBlocked.isEmpty ? state.queue.indices.filter { $0 != state.currentIndex } : nonBlocked
            let pickPool: [Int]
            if settings.smartShuffleEnabled, let cur = state.current {
                let curArtist = SmartShuffle.primaryArtist(of: cur)
                let diffArtist = pool.filter { SmartShuffle.primaryArtist(of: state.queue[$0]) != curArtist }
                pickPool = diffArtist.isEmpty ? pool : diffArtist
            } else {
                pickPool = pool
            }
            let nextIdx = pickPool.randomElement() ?? 0
            playTrack(state.queue[nextIdx], queue: state.queue, sourceLabel: state.sourceLabel)
        } else if state.currentIndex + 1 < state.queue.count {
            var idx = state.currentIndex + 1
            while idx < state.queue.count && settings.isTrackBlocked(state.queue[idx]) {
                idx += 1
            }
            if idx < state.queue.count {
                playTrack(state.queue[idx], queue: state.queue, sourceLabel: state.sourceLabel)
            } else if state.repeatMode == .all {
                if let first = state.queue.firstIndex(where: { !settings.isTrackBlocked($0) }) {
                    playTrack(state.queue[first], queue: state.queue, sourceLabel: state.sourceLabel)
                }
            } else if state.isEndlessQueue, let cur = state.current {
                startRadio(from: cur)
            }
        } else if state.repeatMode == .all {
            let first = state.queue.firstIndex(where: { !settings.isTrackBlocked($0) }) ?? 0
            playTrack(state.queue[first], queue: state.queue, sourceLabel: state.sourceLabel)
        } else if state.isEndlessQueue, let cur = state.current {
            startRadio(from: cur)
        }
    }

    public func skipPrevious() {
        if state.positionMs > 4000 { seek(toMs: 0); return }
        guard !state.queue.isEmpty else { return }
        let prevIdx = max(0, state.currentIndex - 1)
        playTrack(state.queue[prevIdx], queue: state.queue, sourceLabel: state.sourceLabel)
    }

    public func seek(toMs: Int64) { engine.seek(toMs: toMs); updateActiveLyric(positionMs: toMs + Int64(effectiveLyricsOffsetMs)) }
    public func seek(toFraction: Double) { seek(toMs: Int64(Double(state.durationMs) * min(1, max(0, toFraction)))) }
    public func toggleShuffle() { state.shuffleEnabled.toggle(); saveSession() }
    public func cycleRepeat() { state.repeatMode.cycle(); saveSession() }
    public func setVolume(_ v: Float) { engine.setVolume(v) }
    public func setSpeedAndPitch(speed: Float, pitch: Float) {
        if state.sourceLabel == "Podcasts" || state.current?.mediaType == .podcastEpisode {
            settings.podcastPlaybackSpeed = speed
        } else {
            settings.musicPlaybackSpeed = speed
        }
        engine.setSpeedAndPitch(speed: speed, pitchSemitones: pitch)
    }
    public func playQueueIndex(_ idx: Int) { guard state.queue.indices.contains(idx) else { return }; playTrack(state.queue[idx], queue: state.queue, sourceLabel: state.sourceLabel) }
    public func moveQueueItem(from: IndexSet, to: Int) { state.queue.move(fromOffsets: from, toOffset: to) }
    public func removeQueueItem(at idx: Int) {
        guard state.queue.indices.contains(idx) else { return }
        let removed = state.queue.remove(at: idx)
        let prevIdx = state.currentIndex
        if idx < state.currentIndex { state.currentIndex = max(0, state.currentIndex - 1) }
        showUndoToast(message: "Removed \(removed.title)", label: "Undo") { [weak self] in
            guard let self else { return }
            let insertAt = min(self.state.queue.count, max(0, idx))
            self.state.queue.insert(removed, at: insertAt)
            self.state.currentIndex = prevIdx
        }
    }
    public func clearQueue() {
        let oldQueue = state.queue
        let oldIdx = state.currentIndex
        if let cur = state.current {
            state.queue = [cur]; state.currentIndex = 0
        } else {
            state.queue = []; state.currentIndex = -1
        }
        showUndoToast(message: "Queue cleared", label: "Undo") { [weak self] in
            self?.state.queue = oldQueue
            self?.state.currentIndex = oldIdx
        }
    }
    public func changeQualityTier(_ tier: AudioQualityTier, reloadCurrent: Bool = true) {
        settings.qualityTier = tier
        showToast("Audio quality: \(tier.label)")
        if reloadCurrent, let cur = state.current {
            let pos = state.positionMs
            playTrack(cur, queue: state.queue, sourceLabel: state.sourceLabel, startAtMs: pos, forceFreshResolve: true)
        }
    }
    public func setABLoopStart() {
        abLoopStartMs = state.positionMs
        if let b = abLoopEndMs, b <= state.positionMs { abLoopEndMs = nil }
        showToast("Loop A set at \(formatDurationMs(state.positionMs))")
    }
    public func setABLoopEnd() {
        let a = abLoopStartMs ?? 0
        guard state.positionMs > a + 500 else {
            showToast("Move past A to set B")
            return
        }
        abLoopStartMs = a
        abLoopEndMs = state.positionMs
        showToast("Looping \(formatDurationMs(a))–\(formatDurationMs(state.positionMs))")
    }
    public func clearABLoop() {
        abLoopStartMs = nil; abLoopEndMs = nil
        showToast("A–B Loop cleared")
    }
    public func extendSleepTimer(byMinutes minutes: Int) {
        let extraMs = Int64(max(1, minutes) * 60 * 1000)
        if let rem = state.sleepTimerRemainingMs {
            let newMins = max(1, Int((rem + extraMs + 59_999) / 60_000))
            setSleepTimer(minutes: newMins)
            showToast("Sleep timer +\(minutes)m")
        } else {
            setSleepTimer(minutes: minutes)
            showToast("Sleep timer set to \(minutes)m")
        }
    }
    public func resumeSavedSessionIfEnabled() {
        guard !didAttemptAutoResume else { return }
        didAttemptAutoResume = true
        if settings.autoResumeOnLaunch, restoredColdSession, let cur = state.current {
            playTrack(cur, queue: state.queue, sourceLabel: state.sourceLabel, startAtMs: state.positionMs)
        }
    }
    public func checkClipboardForMusicLink() {
        guard settings.clipboardLinkPromptEnabled else { return }
        let raw = UIPasteboard.general.string
        guard let detected = ClipboardLinkDetector.detect(from: raw),
              detected.rawURL != lastPromptedClipboardURL else { return }
        pendingClipboardLink = detected
    }
    public func dismissClipboardLink() {
        lastPromptedClipboardURL = pendingClipboardLink?.rawURL
        pendingClipboardLink = nil
    }
    public func acceptClipboardLink() {
        guard let link = pendingClipboardLink else { return }
        lastPromptedClipboardURL = link.rawURL
        pendingClipboardLink = nil
        switch link.kind {
        case .youtubeTrack(let vid):
            let t = PlayableTrack(title: "YouTube Track", artist: "Loading…", videoId: vid)
            isFullPlayerPresented = true
            playTrack(t, sourceLabel: "Copied Link")
        case .youtubePlaylist(let listId):
            Task {
                if let pl = try? await InnerTubeAPI.shared.fetchPlaylist(listId) {
                    if let first = pl.tracks.first {
                        playTrack(first, queue: pl.tracks, sourceLabel: pl.title.isEmpty ? "Copied Playlist" : pl.title)
                    }
                } else {
                    showToast("Could not load copied playlist")
                }
            }
        case .spotifyLink:
            pendingDeepLinkRoute = "spotify"
        }
    }
    public func addToQueueNext(_ track: PlayableTrack) { state.queue.insert(track, at: min(state.queue.count, max(0, state.currentIndex + 1))); showToast("Playing next: \(track.title)") }
    public func appendToQueue(_ track: PlayableTrack) { state.queue.append(track); showToast("Added to queue") }

    public func startRadio(from track: PlayableTrack) {
        guard let vid = track.videoId else { return }
        Task {
            if let radio = try? await InnerTubeAPI.shared.fetchRadio(videoId: vid), !radio.isEmpty {
                let filtered = radio.filter { !settings.isTrackBlocked($0) }
                let finalQueue = filtered.isEmpty ? radio : filtered
                state.isEndlessQueue = true
                playTrack(finalQueue[0], queue: finalQueue, sourceLabel: "\(track.title) Radio")
            }
        }
    }

    public func previewCrossfadeTransition() {
        guard state.durationMs > 15_000 else {
            showToast("Track is too short to preview transition")
            return
        }
        let target = max(0, state.durationMs - 12_000)
        seek(toMs: target)
        if !state.isPlaying { engine.resume() }
        showToast("Previewing transition (last 12s)")
    }

    public func blockCurrentTrack() {
        guard let cur = state.current else { return }
        settings.blockTrack(cur)
        showToast("Hidden: \(cur.title)")
        skipNext()
    }

    public func addBookmarkForCurrent(note: String) {
        guard let cur = state.current else { return }
        settings.addBookmark(track: cur, positionMs: state.positionMs, note: note)
        showToast("Saved bookmark at \(formatDurationMs(state.positionMs))")
    }

    public func setSleepTimer(minutes: Int) {
        cancelSleepTimer()
        let savedVolume = max(0.05, state.appVolume)
        sleepTimerSavedVolume = savedVolume
        var rem = Int64(minutes * 60 * 1000)
        state.sleepTimerRemainingMs = rem; state.sleepAtEndOfTrack = false
        sleepTimerTask = Task {
            while rem > 0 && !Task.isCancelled {
                try? await Task.sleep(for: .seconds(1))
                if Task.isCancelled { break }
                rem -= 1000; state.sleepTimerRemainingMs = max(0, rem)
                if rem <= 10_000 && rem > 0 {
                    engine.setVolume(savedVolume * Float(Double(rem) / 10_000.0))
                }
            }
            if !Task.isCancelled {
                state.sleepTimerRemainingMs = nil
                sleepTimerSavedVolume = nil
                engine.pause()
                engine.setVolume(savedVolume)
            }
        }
    }

    public func setSleepAtEndOfTrack(_ enabled: Bool) { cancelSleepTimer(); state.sleepAtEndOfTrack = enabled }
    public func cancelSleepTimer() {
        sleepTimerTask?.cancel()
        sleepTimerTask = nil
        if let saved = sleepTimerSavedVolume {
            sleepTimerSavedVolume = nil
            engine.setVolume(saved)
        }
        state.sleepTimerRemainingMs = nil
        state.sleepAtEndOfTrack = false
    }

    // MARK: - Lyrics, Canvas, Favorites, Haptics, EQ

    public func selectLyricsProvider(_ provider: LyricsProvider) {
        activeLyricsProvider = provider
        showToast("Lyrics: \(provider.label)")
        Task { await refreshLyrics() }
    }

    public func refreshLyrics() async {
        guard let track = state.current else { lyrics = .idle; return }
        let targetId = track.id
        let chosenProvider = activeLyricsProvider
        lyrics = .loading
        let local = library.localDownload(for: track)
        if settings.offlineOnlyMode {
            let offline = await LyricsRepository.shared.fetchOfflineLyrics(for: track, localSyncedLrc: local?.syncedLyrics, localPlain: local?.plainLyrics)
            if state.current?.id == targetId { lyrics = offline }
            return
        }
        var fetched = await LyricsRepository.shared.fetchLyrics(for: track, provider: chosenProvider, localSyncedLrc: local?.syncedLyrics, localPlain: local?.plainLyrics)
        guard state.current?.id == targetId else { return }
        if case .loaded(var payload) = fetched {
            if settings.autoRomanize { payload = await LyricsRepository.shared.applyRomanization(trackId: track.id, payload: payload) }
            guard state.current?.id == targetId else { return }
            if settings.autoTranslate { payload = await LyricsRepository.shared.applyTranslation(trackId: track.id, payload: payload, targetLanguage: settings.translationTargetLanguage) }
            fetched = .loaded(payload)
        }
        if state.current?.id == targetId { lyrics = fetched }
    }

    public func toggleTranslation() {
        settings.autoTranslate.toggle()
        guard case .loaded(let payload) = lyrics, let track = state.current else { return }
        if settings.autoTranslate {
            Task { lyrics = .loaded(await LyricsRepository.shared.applyTranslation(trackId: track.id, payload: payload, targetLanguage: settings.translationTargetLanguage)) }
        }
    }

    public func toggleRomanization() {
        settings.autoRomanize.toggle()
        guard case .loaded(let payload) = lyrics, let track = state.current else { return }
        if settings.autoRomanize {
            Task { lyrics = .loaded(await LyricsRepository.shared.applyRomanization(trackId: track.id, payload: payload)) }
        }
    }

    public func adjustLyricsOffset(byMs delta: Int) { settings.lyricsOffsetMs += delta }

    public func currentLyricLineText() -> String {
        guard case .loaded(let payload) = lyrics, payload.lines.indices.contains(activeLyricIndex) else { return "" }
        return payload.lines[activeLyricIndex].text
    }

    private func updateActiveLyric(positionMs: Int64) {
        guard case .loaded(let payload) = lyrics, payload.isSynced, !payload.lines.isEmpty else { return }
        let lines = payload.lines
        var lo = 0
        var hi = lines.count - 1
        var found = -1
        while lo <= hi {
            let mid = (lo + hi) >> 1
            if lines[mid].timeMs <= positionMs {
                found = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        if found >= 0 && found != activeLyricIndex {
            activeLyricIndex = found
        }
    }

    public func refreshCanvas() async {
        let lowPowerPaused = settings.lowPowerCanvasPause && ProcessInfo.processInfo.isLowPowerModeEnabled
        guard settings.canvasVideoEnabled, !settings.offlineOnlyMode, !lowPowerPaused, settings.qualityTier != .dataSaver, let track = state.current else {
            canvasArtwork = nil
            engine.clearAnimatedArtwork()
            return
        }
        let resolved = await CanvasRepository.shared.canvasFor(track: track, allowCellular: settings.canvasOnCellular)
        guard state.current?.id == track.id else { return }
        canvasArtwork = resolved
        engine.clearAnimatedArtwork()
        let allowCell = settings.canvasOnCellular
        Task { [weak self] in
            let prepared = await AnimatedArtworkCache.shared.prepareLockScreenArtwork(
                track: track,
                canvas: resolved,
                allowCellular: allowCell
            )
            await MainActor.run {
                guard let self, self.state.current?.id == track.id else { return }
                if let prepared {
                    self.engine.setAnimatedArtwork(trackId: prepared.trackId, key: prepared.key, artwork: prepared.artwork)
                }
            }
        }
    }

    public func toggleFavoriteCurrent() {
        guard let track = state.current else { return }
        library.toggleLike(track)
        Task { await syncLiveActivityAndWidgets() }
    }

    public func toggleMusicHaptics() {
        settings.toggleMusicHaptics()
        MusicHapticsEngine.shared.updateConfig(settings.musicHaptics)
        Task { await syncLiveActivityAndWidgets() }
    }

    public func previewMusicHaptics() { MusicHapticsEngine.shared.triggerPreviewPulse() }

    public func applyEqualizer(_ eq: EqualizerSettings) {
        settings.updateEqualizer(eq)
        engine.applyEqualizer(eq)
    }

    public func applyAutomixSettings() {
        let nextTrack: PlayableTrack? = state.queue.indices.contains(state.currentIndex + 1)
            ? state.queue[state.currentIndex + 1] : nil
        let protectAlbum = settings.gaplessAlbumProtect && SmartShuffle.sharesAlbum(state.current, nextTrack)
        if protectAlbum {
            engine.setAutomix(enabled: false, crossfadeSeconds: 0, mixShape: settings.mixShape)
        } else {
            engine.setAutomix(enabled: settings.automixEnabled, crossfadeSeconds: settings.crossfadeSeconds, mixShape: settings.mixShape)
        }
        engine.setSkipSilenceEnabled(settings.skipSilenceEnabled)
    }

    public func applyAudioPreferences() {
        engine.setReplayGain(trackGainDb: 0, enabled: settings.replayGainEnabled)
        engine.setVolumeBoostDb(Float(settings.volumeBoostDb))
        engine.configureAudioSession(preferredHiRes: settings.preferredHiResOutput)
        applyAutomixSettings()
    }

    // MARK: - Home & Search

    public func refreshHome() async {
        isLoadingHome = true; homeError = nil; defer { isLoadingHome = false }
        do {
            let page = try await InnerTubeAPI.shared.fetchHomePage(chip: selectedMoodChip)
            homeShelves = page.shelves
            if selectedMoodChip == nil && !page.chips.isEmpty { homeMoodChips = page.chips }
        } catch { homeError = error.localizedDescription }
    }

    public func selectMoodChip(_ chip: InnerTubeAPI.HomeMoodChip?) {
        selectedMoodChip = chip
        Task { await refreshHome() }
    }

    public func search(query: String, params: String? = nil) async {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { searchResults = SearchResultsModel(); return }
        isSearching = true; defer { isSearching = false }
        library.recordSearchQuery(q)
        searchResults = (try? await InnerTubeAPI.shared.search(query: q, params: params)) ?? SearchResultsModel()
    }

    // MARK: - Widgets, Live Activity, Deep Links & Jam

    public func syncLiveActivityAndWidgets() async {
        let liked = state.current.map { library.isLiked($0) } ?? false
        await LiveActivityCoordinator.shared.sync(
            playerState: state, isFavorite: liked,
            musicHapticsEnabled: settings.musicHaptics.enabled,
            currentLyricLine: currentLyricLineText(),
            accentHex: artworkDominantHex
        )
    }

    public func handleWidgetCommandIfAny() {
        guard let cmd = SharedStateStore.dequeueCommand() else { return }
        switch cmd.kind {
        case .playPause: togglePlayPause()
        case .nextTrack: skipNext()
        case .previousTrack: skipPrevious()
        case .toggleFavorite: toggleFavoriteCurrent()
        case .toggleMusicHaptics: toggleMusicHaptics()
        case .playQueueIndex: if let idx = cmd.queueIndex { playQueueIndex(idx) }
        case .playTrack: break
        }
    }

    public func handleDeepLink(_ url: URL) {
        guard url.scheme == SharedConstants.urlScheme else { return }
        switch url.host {
        case "player": isFullPlayerPresented = true
        case "jam": pendingDeepLinkRoute = "jam"
        case "lyrics": isFullPlayerPresented = true
        case "recognize": pendingDeepLinkRoute = "recognize"
        case "play-liked": pendingDeepLinkRoute = "play-liked"
        case "addon":
            if let comps = URLComponents(url: url, resolvingAgainstBaseURL: false),
               let rawURL = comps.queryItems?.first(where: { $0.name == "url" })?.value {
                let name = comps.queryItems?.first(where: { $0.name == "name" })?.value ?? "LastWave Addon"
                let secret = comps.queryItems?.first(where: { $0.name == "secret" })?.value
                settings.addAddon(name: name, url: rawURL, secret: secret)
                showToast("Added addon: \(name)")
            }
        default: pendingDeepLinkRoute = url.host
        }
    }

    private func observeWidgetDarwinNotification() {
        let center = CFNotificationCenterGetDarwinNotifyCenter()
        CFNotificationCenterAddObserver(center, Unmanaged.passUnretained(self).toOpaque(), { _, observer, _, _, _ in
            guard let observer else { return }
            let store = Unmanaged<PlayerStore>.fromOpaque(observer).takeUnretainedValue()
            Task { @MainActor in store.handleWidgetCommandIfAny() }
        }, SharedConstants.darwinCommandNotification as CFString, nil, .deliverImmediately)
    }

    private func retryWithInnerTubeFallback(track: PlayableTrack, previousError: String, requestId: Int) async {
        guard requestId == playRequestId, !Task.isCancelled else { return }
        guard !settings.offlineOnlyMode, let vid = track.videoId, !vid.isEmpty else {
            state.isBuffering = false; state.error = previousError; showToast(previousError); return
        }
        if let prev = lastResolvedStream, prev.sourceName == "YouTube Music" {
            let fake = YouTubeAudioStream(
                videoId: vid, url: prev.url, itag: nil, mimeType: prev.mimeType, codec: prev.codec,
                bitrate: (prev.bitrateKbps ?? 0) * 1000, sampleRateHz: nil, durationMs: prev.durationMs,
                contentLength: prev.contentLength, isAdaptive: true, clientProfile: prev.clientProfile,
                authScope: "anon", requestHeaders: prev.requestHeaders, expiresAtEpochMs: nil, userAgent: "", isDRC: false
            )
            await InnerTubeAPI.shared.reportPlaybackFailure(videoId: vid, stream: fake)
        }
        guard requestId == playRequestId, !Task.isCancelled else { return }
        do {
            let fallback = try await InnerTubeAPI.shared.resolveAudioStream(
                videoId: vid, maxBitrateBps: settings.qualityTier.maxYouTubeBitrateBps, allowOpusFallback: false
            ).toResolvedAudioStream()
            guard requestId == playRequestId, !Task.isCancelled else { return }
            lastResolvedStream = fallback
            activeStreamSource = fallback.sourceName
            try await engine.playResolved(track: track, stream: fallback, startMs: max(0, state.positionMs))
        } catch is CancellationError {
            return
        } catch {
            guard requestId == playRequestId else { return }
            state.isBuffering = false; state.error = error.localizedDescription; showToast(error.localizedDescription)
        }
    }

    private func checkSponsorBlockSkip(positionMs: Int64) {
        guard settings.sponsorBlockEnabled, settings.sponsorBlockSkipSegments, !activeSponsorSegments.isEmpty else { return }
        let sec = Double(positionMs) / 1000.0
        for seg in activeSponsorSegments {
            let key = Int(seg.startSeconds)
            guard !skippedSegmentStarts.contains(key),
                  sec >= seg.startSeconds, sec < seg.endSeconds - 0.5 else { continue }
            skippedSegmentStarts.insert(key)
            engine.seek(toMs: Int64(seg.endSeconds * 1000.0))
            showToast("Skipped \(seg.category.replacingOccurrences(of: "_", with: " "))")
            break
        }
    }

    private func prefetchNextTrack() async {
        guard !settings.offlineOnlyMode else { return }
        let nextIdx = state.currentIndex + 1
        guard state.queue.indices.contains(nextIdx) else { return }
        let next = state.queue[nextIdx]
        let cacheKey = "\(next.id)|\(settings.qualityTier.rawValue)"
        let resolved: ResolvedAudioStream
        if let cached = resolvedStreamCache[cacheKey], cached.expiresAt > Date() {
            resolved = cached.stream
        } else {
            guard let fresh = try? await LosslessMusicService.shared.resolveBestStream(
                for: next, tier: settings.qualityTier, addons: settings.addons, raceMode: settings.addonRaceEnabled
            ) else { return }
            resolved = fresh
            if !fresh.isLocalFile {
                resolvedStreamCache[cacheKey] = (fresh, Date().addingTimeInterval(600))
            }
        }
        await engine.queueNext(track: next, streamURL: resolved.url, headers: resolved.requestHeaders, isHLS: resolved.isHLS)
    }

    public func createJamRoom(name: String, mode: JamRoomMode) {
        Task { await JamClient.shared.createRoom(name: name, mode: mode, serverWS: settings.jamServerURL) }
    }
    public func joinJamRoom(codeOrURL: String, name: String) {
        Task { await JamClient.shared.joinRoom(codeOrURL: codeOrURL, name: name, serverWS: settings.jamServerURL) }
    }
    public func leaveJamRoom() { Task { await JamClient.shared.leaveRoom() } }
    public func sendJamChat(_ text: String, replyToId: String? = nil) { Task { await JamClient.shared.sendChat(text, replyToId: replyToId) } }
    public func toggleJamRoomMode() {
        let next: JamRoomMode = jamState.roomMode == .collaborative ? .hostOnly : .collaborative
        Task { await JamClient.shared.setRoomMode(next) }
    }
    public func fetchJamRooms() async -> [JamRoomSummary] {
        await JamClient.shared.fetchActiveRooms(serverWS: settings.jamServerURL)
    }

    private func handleRemoteJam(action: String, positionMs: Int64, track: PlayableTrack?) {
        switch action {
        case "play": engine.resume()
        case "pause": engine.pause()
        case "seek": engine.seek(toMs: positionMs)
        case "change_track": if let track { playTrack(track, sourceLabel: "Listen Together") }
        default: break
        }
    }

    public func showToast(_ message: String) {
        toastUndoLabel = nil
        toastUndoAction = nil
        toastMessage = message
        Task {
            try? await Task.sleep(for: .seconds(2.5))
            if toastMessage == message {
                toastMessage = nil
                toastUndoLabel = nil
                toastUndoAction = nil
            }
        }
    }

    public func showUndoToast(message: String, label: String = "Undo", action: @escaping () -> Void) {
        toastMessage = message
        toastUndoLabel = label
        toastUndoAction = action
        Task {
            try? await Task.sleep(for: .seconds(4.0))
            if toastMessage == message {
                toastMessage = nil
                toastUndoLabel = nil
                toastUndoAction = nil
            }
        }
    }

    public func triggerUndo() {
        let act = toastUndoAction
        toastMessage = nil
        toastUndoLabel = nil
        toastUndoAction = nil
        act?()
    }
}

/// Alias exposing the PlayerManager name for UI bindings.
public typealias PlayerManager = PlayerStore
