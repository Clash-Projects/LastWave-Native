import Foundation
import Observation
import SwiftUI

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
    public var jamState = JamRoomState()

    public var homeShelves: [HomeShelfModel] = []
    public var isLoadingHome = false
    public var homeError: String?
    public var searchResults = SearchResultsModel()
    public var isSearching = false

    public var isFullPlayerPresented = false
    public var isQueuePresented = false
    public var pendingDeepLinkRoute: String?
    public var toastMessage: String?

    private let engine: LastWaveAudioEngine
    private let settings: AppSettingsStore
    private let library: LibraryStore
    private var sleepTimerTask: Task<Void, Never>?
    private var scrobbledTrackId: String?
    private var lastLiveActivitySync = Date.distantPast
    private var playbackStartedAt = Date()

    public init(engine: LastWaveAudioEngine = .shared, settings: AppSettingsStore = .shared, library: LibraryStore = .shared) {
        self.engine = engine; self.settings = settings; self.library = library
        wireCallbacks()
        engine.applyEqualizer(settings.equalizer)
        engine.setSkipSilenceEnabled(settings.skipSilenceEnabled)
        engine.setAutomix(enabled: settings.automixEnabled, crossfadeSeconds: settings.crossfadeSeconds, mixShape: settings.mixShape)
        MusicHapticsEngine.shared.updateConfig(settings.musicHaptics)
        observeWidgetDarwinNotification()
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
                self.state.positionMs = posMs; self.state.durationMs = durMs
                self.updateActiveLyric(positionMs: posMs + Int64(self.settings.lyricsOffsetMs))
                if durMs > 15_000, posMs >= min(durMs / 2, 120_000),
                   let track = self.state.current, self.scrobbledTrackId != track.id {
                    self.scrobbledTrackId = track.id
                    self.library.recordListen(track: track, durationMs: durMs)
                    let started = self.playbackStartedAt
                    Task {
                        await LastFmClient.shared.scrobble(track: track, startedAt: started)
                        let lb = self.settings.listenBrainzToken
                        if !lb.isEmpty { await LastFmClient.shared.submitListenBrainz(token: lb, track: track, startedAt: started) }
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

    public func playTrack(_ track: PlayableTrack, queue: [PlayableTrack]? = nil, sourceLabel: String = "LastWave") {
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
        Task {
            do {
                let startMs: Int64
                if settings.sponsorBlockEnabled, let vid = track.videoId {
                    startMs = await SponsorBlockClient.shared.fetchIntroOffsetMs(videoId: vid)
                } else { startMs = 0 }

                let streamURL: URL; let headers: [String: String]
                if let local = library.localDownload(for: track), FileManager.default.fileExists(atPath: local.filePath) {
                    streamURL = URL(fileURLWithPath: local.filePath); headers = [:]
                } else if let rawURL = track.playbackURL, let parsed = URL(string: rawURL) {
                    streamURL = parsed; headers = [:]
                } else if let vid = track.videoId {
                    let s = try await InnerTubeAPI.shared.resolveAudioStream(videoId: vid)
                    streamURL = s.url; headers = s.requestHeaders
                    state.bitrateKbps = s.bitrate / 1000; state.audioCodec = s.codec
                } else { throw InnerTubeError.noPlayableStream(track.title) }

                try await engine.play(track: track, streamURL: streamURL, headers: headers, startMs: startMs)
                await LastFmClient.shared.updateNowPlaying(track: track)
                await DiscordPresenceClient.shared.update(state: state, enabled: settings.discordPresenceEnabled, showWhenPaused: settings.discordShowWhenPaused)
                await refreshLyrics()
                await refreshCanvas()
                await prefetchNextTrack()
                await syncLiveActivityAndWidgets()
            } catch {
                state.isBuffering = false; state.error = error.localizedDescription; showToast(error.localizedDescription)
            }
        }
    }

    public func togglePlayPause() {
        if state.isPlaying { engine.pause() } else { engine.resume() }
        Task {
            await syncLiveActivityAndWidgets()
            await DiscordPresenceClient.shared.update(state: state, enabled: settings.discordPresenceEnabled, showWhenPaused: settings.discordShowWhenPaused)
        }
    }

    public func skipNext() {
        guard !state.queue.isEmpty else { return }
        if state.shuffleEnabled && state.queue.count > 1 {
            let candidates = state.queue.indices.filter { $0 != state.currentIndex }
            let nextIdx = candidates.randomElement() ?? 0
            playTrack(state.queue[nextIdx], queue: state.queue, sourceLabel: state.sourceLabel)
        } else if state.currentIndex + 1 < state.queue.count {
            playTrack(state.queue[state.currentIndex + 1], queue: state.queue, sourceLabel: state.sourceLabel)
        } else if state.repeatMode == .all {
            playTrack(state.queue[0], queue: state.queue, sourceLabel: state.sourceLabel)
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

    public func seek(toMs: Int64) { engine.seek(toMs: toMs); updateActiveLyric(positionMs: toMs + Int64(settings.lyricsOffsetMs)) }
    public func seek(toFraction: Double) { seek(toMs: Int64(Double(state.durationMs) * min(1, max(0, toFraction)))) }
    public func toggleShuffle() { state.shuffleEnabled.toggle() }
    public func cycleRepeat() { state.repeatMode.cycle() }
    public func setVolume(_ v: Float) { engine.setVolume(v) }
    public func setSpeedAndPitch(speed: Float, pitch: Float) { engine.setSpeedAndPitch(speed: speed, pitchSemitones: pitch) }
    public func playQueueIndex(_ idx: Int) { guard state.queue.indices.contains(idx) else { return }; playTrack(state.queue[idx], queue: state.queue, sourceLabel: state.sourceLabel) }
    public func moveQueueItem(from: IndexSet, to: Int) { state.queue.move(fromOffsets: from, toOffset: to) }
    public func removeQueueItem(at idx: Int) { guard state.queue.indices.contains(idx) else { return }; state.queue.remove(at: idx) }
    public func addToQueueNext(_ track: PlayableTrack) { state.queue.insert(track, at: min(state.queue.count, max(0, state.currentIndex + 1))); showToast("Playing next: \(track.title)") }
    public func appendToQueue(_ track: PlayableTrack) { state.queue.append(track); showToast("Added to queue") }

    public func startRadio(from track: PlayableTrack) {
        guard let vid = track.videoId else { return }
        Task {
            if let radio = try? await InnerTubeAPI.shared.fetchRadio(videoId: vid), !radio.isEmpty {
                state.isEndlessQueue = true
                playTrack(radio[0], queue: radio, sourceLabel: "\(track.title) Radio")
            }
        }
    }

    public func setSleepTimer(minutes: Int) {
        cancelSleepTimer()
        var rem = Int64(minutes * 60 * 1000)
        state.sleepTimerRemainingMs = rem; state.sleepAtEndOfTrack = false
        sleepTimerTask = Task {
            while rem > 0 && !Task.isCancelled {
                try? await Task.sleep(for: .seconds(1))
                rem -= 1000; state.sleepTimerRemainingMs = max(0, rem)
            }
            if !Task.isCancelled { state.sleepTimerRemainingMs = nil; engine.pause() }
        }
    }

    public func setSleepAtEndOfTrack(_ enabled: Bool) { cancelSleepTimer(); state.sleepAtEndOfTrack = enabled }
    public func cancelSleepTimer() { sleepTimerTask?.cancel(); sleepTimerTask = nil; state.sleepTimerRemainingMs = nil; state.sleepAtEndOfTrack = false }

    // MARK: - Lyrics, Canvas, Favorites, Haptics, EQ

    public func refreshLyrics() async {
        guard let track = state.current else { lyrics = .idle; return }
        lyrics = .loading
        let local = library.localDownload(for: track)
        var fetched = await LyricsRepository.shared.fetchLyrics(for: track, localSyncedLrc: local?.syncedLyrics, localPlain: local?.plainLyrics)
        if case .loaded(var payload) = fetched {
            if settings.autoRomanize { payload = await LyricsRepository.shared.applyRomanization(trackId: track.id, payload: payload) }
            if settings.autoTranslate { payload = await LyricsRepository.shared.applyTranslation(trackId: track.id, payload: payload, targetLanguage: settings.translationTargetLanguage) }
            fetched = .loaded(payload)
        }
        lyrics = fetched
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
        if let idx = payload.lines.lastIndex(where: { $0.timeMs <= positionMs }), idx != activeLyricIndex {
            activeLyricIndex = idx
        }
    }

    public func refreshCanvas() async {
        guard settings.canvasVideoEnabled, let track = state.current else { canvasArtwork = nil; return }
        canvasArtwork = await CanvasRepository.shared.canvasFor(track: track, allowCellular: settings.canvasOnCellular)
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
        engine.setAutomix(enabled: settings.automixEnabled, crossfadeSeconds: settings.crossfadeSeconds, mixShape: settings.mixShape)
        engine.setSkipSilenceEnabled(settings.skipSilenceEnabled)
    }

    // MARK: - Home & Search

    public func refreshHome() async {
        isLoadingHome = true; homeError = nil; defer { isLoadingHome = false }
        do { homeShelves = try await InnerTubeAPI.shared.fetchHomeShelves() }
        catch { homeError = error.localizedDescription }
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

    private func prefetchNextTrack() async {
        let nextIdx = state.currentIndex + 1
        guard state.queue.indices.contains(nextIdx) else { return }
        let next = state.queue[nextIdx]
        guard let vid = next.videoId, let s = try? await InnerTubeAPI.shared.resolveAudioStream(videoId: vid) else { return }
        await engine.queueNext(track: next, streamURL: s.url, headers: s.requestHeaders)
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
        toastMessage = message
        Task {
            try? await Task.sleep(for: .seconds(2.5))
            if toastMessage == message { toastMessage = nil }
        }
    }
}
