import AVFoundation
import Foundation
import MediaPlayer
import UIKit

/// Dual-backend iOS audio engine:
/// - `AVAudioEngine` dual-deck graph (`deckA`/`deckB` -> `mixerA`/`mixerB` -> 15-band `AVAudioUnitEQ`
///   -> `AVAudioUnitTimePitch` -> `loudnessMixer` -> `mainMixerNode` tap -> `MusicHapticsEngine` + `SkipSilenceDetector`)
///   for local files and cached progressive M4A/FLAC/MP3 streams.
/// - `AVPlayer` (`AVURLAsset` with `AVURLAssetHTTPHeaderFieldsKey`) for instant streaming of HLS `.m3u8`,
///   large Hi-Res FLAC (>12 MB), and fragmented fMP4/adaptive M4A where `AVAudioFile` cannot open directly.
///
/// Sniffs container magic bytes on chunk 0 and rejects raw WebM/Opus or Ogg/Opus cleanly so the resolver
/// retries a native iOS codec instead of failing silently.
public final class LastWaveAudioEngine: AudioEngineProtocol, @unchecked Sendable {
    public static let shared = LastWaveAudioEngine()

    private enum ActiveBackend: Sendable { case avAudioEngine, avPlayer }

    private let stateLock = NSLock()
    private let audioEngine = AVAudioEngine()
    private let deckA = AVAudioPlayerNode()
    private let deckB = AVAudioPlayerNode()
    private let mixerA = AVAudioMixerNode()
    private let mixerB = AVAudioMixerNode()
    private let preEQMixer = AVAudioMixerNode()
    private let eqNode = AVAudioUnitEQ(numberOfBands: 15)
    private let bassBoostNode = AVAudioUnitEQ(numberOfBands: 1)
    private let spatialNode = AVAudioUnitReverb()
    private let timePitch = AVAudioUnitTimePitch()
    private let loudnessMixer = AVAudioMixerNode()

    private var avPlayer: AVPlayer?
    private var avPlayerB: AVPlayer?
    private var playerItemEndObserver: NSObjectProtocol?
    private var playerItemFailObserver: NSObjectProtocol?
    private var playerStatusObservation: NSKeyValueObservation?
    private var playerBStatusObservation: NSKeyValueObservation?
    private var activeBackend: ActiveBackend = .avAudioEngine
    private var cachedArtworkURL: String?
    private var cachedArtwork: MPMediaItemArtwork?
    private var animatedArtworkTrackId: String?
    private var animatedArtworkKey: String?
    private var animatedArtworkValue: Any?

    private let skipSilence = SkipSilenceDetector()
    private let haptics: MusicHapticsEngine
    private let http: HTTPClient

    private var activeDeckIsA = true
    private var fileA: AVAudioFile?
    private var fileB: AVAudioFile?
    private var trackA: PlayableTrack?
    private var trackB: PlayableTrack?
    private var seekOffsetFramesA: AVAudioFramePosition = 0
    private var seekOffsetFramesB: AVAudioFramePosition = 0
    private var deckStartSampleTimeA: AVAudioFramePosition = 0
    private var deckStartSampleTimeB: AVAudioFramePosition = 0
    private var remoteNextTrack: PlayableTrack?
    private var remoteNextURL: URL?
    private var remoteNextHeaders: [String: String] = [:]
    private var remoteNextIsHLS = false

    private var state = MusicPlayerState()
    private var automixEnabled = true
    private var crossfadeSeconds: Double = 6.0
    private var mixShape: MixShape = .equalPower
    private var replayGainDb: Float = 0
    private var replayGainEnabled = false
    private var eqPreampDb: Float = 0
    private var isCrossfadingNow = false
    private var crossfadeTask: Task<Void, Never>?
    private var tickerTask: Task<Void, Never>?
    private final class PlayGate: @unchecked Sendable {
        private let lock = NSLock()
        private var resumed = false
        private let continuation: CheckedContinuation<Void, Error>
        init(_ c: CheckedContinuation<Void, Error>) { self.continuation = c }
        func resumeOnce() {
            let fire = lock.withLock { () -> Bool in
                if resumed { return false }; resumed = true; return true
            }
            if fire { continuation.resume() }
        }
        func failOnce(_ error: Error) {
            let fire = lock.withLock { () -> Bool in
                if resumed { return false }; resumed = true; return true
            }
            if fire { continuation.resume(throwing: error) }
        }
    }

    private var activeTempFiles: [URL] = []
    private var activeFileURLA: URL?
    private var activeFileURLB: URL?
    private var preparedNextForTrackId: String?
    private var fadeGeneration: Int = 0
    private var deckGenerationA: Int = 0
    private var deckGenerationB: Int = 0
    private var avPlayerGeneration: Int = 0
    private var pendingPlayGate: PlayGate?
    private var avPlayerTimeoutTask: Task<Void, Never>?
    private var tapInstalled = false
    private var volumeBoostDb: Float = 0.0
    private var lastReportedRouteName: String = ""
    private var isCheckingSilence = false
    private var lastAppliedEQ = EqualizerSettings()
    private let skipSilenceQueue = DispatchQueue(label: "com.lastwave.ios.skipsilence", qos: .utility)

    public var onStateChange: (@Sendable (MusicPlayerState) -> Void)?
    public var onTrackFinished: (@Sendable () -> Void)?
    public var onPositionTick: (@Sendable (Int64, Int64) -> Void)?
    public var onRhythmLevel: (@Sendable (Float, Float) -> Void)?
    public var onSpectrumLevels: (@Sendable ([Float]) -> Void)?
    public var onRemoteNext: (@Sendable () -> Void)?
    public var onRemotePrevious: (@Sendable () -> Void)?
    public var onRemoteToggleFavorite: (@Sendable () -> Void)?
    public var onPlaybackFailed: (@Sendable (String) -> Void)?
    public var onOutputRouteChanged: (@Sendable (String) -> Void)?

    public init(haptics: MusicHapticsEngine = .shared, http: HTTPClient = .shared) {
        self.haptics = haptics
        self.http = http
        configureAudioGraph()
        configureAudioSession(preferredHiRes: true)
        configureRemoteCommands()
        observeSessionEvents()
        haptics.onRhythmLevels = { [weak self] bass, overall in
            self?.onRhythmLevel?(bass, overall)
        }
        haptics.onSpectrumLevels = { [weak self] bars in
            self?.onSpectrumLevels?(bars)
        }
    }

    private func configureAudioGraph() {
        for node in [deckA, deckB, mixerA, mixerB, preEQMixer, eqNode, bassBoostNode, spatialNode, timePitch, loudnessMixer] as [AVAudioNode] {
            if node.engine == nil { audioEngine.attach(node) }
        }
        audioEngine.connect(deckA, to: mixerA, format: nil)
        audioEngine.connect(deckB, to: mixerB, format: nil)
        audioEngine.connect(mixerA, to: preEQMixer, format: nil)
        audioEngine.connect(mixerB, to: preEQMixer, format: nil)
        audioEngine.connect(preEQMixer, to: eqNode, format: nil)
        audioEngine.connect(eqNode, to: bassBoostNode, format: nil)
        audioEngine.connect(bassBoostNode, to: spatialNode, format: nil)
        audioEngine.connect(spatialNode, to: timePitch, format: nil)
        audioEngine.connect(timePitch, to: loudnessMixer, format: nil)
        audioEngine.connect(loudnessMixer, to: audioEngine.mainMixerNode, format: nil)

        let bassBand = bassBoostNode.bands[0]
        bassBand.filterType = .lowShelf
        bassBand.frequency = 72.0
        bassBand.bandwidth = 1.0
        bassBand.gain = 0.0
        bassBand.bypass = false
        bassBoostNode.bypass = true

        spatialNode.loadFactoryPreset(.smallRoom)
        spatialNode.wetDryMix = 0.0

        mixerA.outputVolume = 1.0
        mixerB.outputVolume = 0.0
        eqNode.bypass = true
        for (i, freq) in EqualizerConstants.bandFrequenciesHz.enumerated() where i < eqNode.bands.count {
            let b = eqNode.bands[i]
            b.filterType = .parametric
            b.frequency = Float(freq)
            b.bandwidth = 0.67
            b.gain = 0
            b.bypass = false
        }

        spatialNode.bypass = true
        audioEngine.prepare()
        installMainMixerTapIfPossible()
    }

    private func installMainMixerTapIfPossible() {
        let alreadyInstalled = stateLock.withLock { tapInstalled }
        if alreadyInstalled {
            audioEngine.mainMixerNode.removeTap(onBus: 0)
            stateLock.withLock { tapInstalled = false }
        }
        let fmt = audioEngine.mainMixerNode.outputFormat(forBus: 0)
        guard fmt.sampleRate > 0, fmt.channelCount > 0 else { return }
        audioEngine.mainMixerNode.installTap(onBus: 0, bufferSize: 1024, format: nil) { [weak self] buffer, _ in
            guard let self, let channelData = buffer.floatChannelData else { return }
            let frameCount = Int(buffer.frameLength)
            let channels = Int(buffer.format.channelCount)
            guard frameCount > 0, channels > 0 else { return }
            let sr = buffer.format.sampleRate
            guard sr > 0 else { return }
            let sampleCount = min(frameCount, 1024)
            let chCount = min(channels, 2)
            var interleaved = [Float](repeating: 0, count: sampleCount * chCount)
            for f in 0..<sampleCount {
                let base = f * chCount
                for c in 0..<chCount { interleaved[base + c] = channelData[c][f] }
            }
            // Non-blocking enqueue onto dedicated haptics queue (never run FFT on CoreAudio thread).
            self.haptics.enqueuePCMBuffer(samples: interleaved, sampleRate: sr, channelCount: chCount)

            // Analyze silence off the render thread and dispatch seeks safely onto main queue.
            if frameCount >= 256 {
                let check = self.stateLock.withLock { () -> Bool in
                    if self.isCheckingSilence { return false }
                    self.isCheckingSilence = true
                    return true
                }
                if check {
                    let mono = Array(UnsafeBufferPointer(start: channelData[0], count: min(frameCount, 512)))
                    self.skipSilenceQueue.async { [weak self] in
                        guard let self else { return }
                        defer { self.stateLock.withLock { self.isCheckingSilence = false } }
                        if self.skipSilence.analyze(samples: mono, sampleRate: sr) {
                            DispatchQueue.main.async { [weak self] in self?.skipForwardBriefly() }
                        }
                    }
                }
            }
        }
        stateLock.withLock { tapInstalled = true }
    }

    private func safeStopNode(_ node: AVAudioPlayerNode) {
        guard node.engine != nil else { return }
        node.stop()
    }

    private func safeFrameCount(_ raw: AVAudioFramePosition) -> AVAudioFrameCount {
        AVAudioFrameCount(max(0, min(raw, Int64(UInt32.max))))
    }

    private func rebuildAudioGraphAfterReset() {
        let wasPlaying = stateLock.withLock { state.isPlaying }
        if stateLock.withLock({ tapInstalled }) {
            audioEngine.mainMixerNode.removeTap(onBus: 0)
            stateLock.withLock { tapInstalled = false }
        }
        safeStopNode(deckA)
        safeStopNode(deckB)
        audioEngine.stop()
        audioEngine.reset()
        configureAudioGraph()
        configureAudioSession(preferredHiRes: true)
        let eq = stateLock.withLock { lastAppliedEQ }
        applyEqualizer(eq)
        if wasPlaying {
            stateLock.withLock { state.isPlaying = false }
            emitState()
        }
    }

    public func configureAudioSession(preferredHiRes: Bool) {
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(.playback, mode: .default, options: [.allowAirPlay, .allowBluetoothA2DP])
            if preferredHiRes { try? session.setPreferredSampleRate(96_000) }
            try session.setPreferredIOBufferDuration(0.023)
            try session.setActive(true)
            updateRouteInfo()
        } catch {}
    }

    private func updateRouteInfo() {
        let session = AVAudioSession.sharedInstance()
        let out = session.currentRoute.outputs.first
        let name = out?.portName ?? "iPhone"
        let isDAC = out?.portType == .usbAudio || (out?.portType == .headphones && session.sampleRate > 48_000)
        let routeChanged: Bool = stateLock.withLock {
            let changed = !lastReportedRouteName.isEmpty && lastReportedRouteName != name
            lastReportedRouteName = name
            state.outputRouteName = name
            state.isExternalDAC = isDAC
            if isDAC && state.samplingRateKHz == nil { state.samplingRateKHz = session.sampleRate / 1000.0 }
            return changed
        }
        emitState()
        if routeChanged { onOutputRouteChanged?(name) }
    }

    private func observeSessionEvents() {
        NotificationCenter.default.addObserver(forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main) { [weak self] note in
            guard let self else { return }
            self.updateRouteInfo()
            if let reasonVal = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt,
               let reason = AVAudioSession.RouteChangeReason(rawValue: reasonVal),
               reason == .oldDeviceUnavailable,
               self.stateLock.withLock({ self.state.isPlaying }) {
                self.pause()
            }
        }
        NotificationCenter.default.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] note in
            guard let typeVal = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
                  let type = AVAudioSession.InterruptionType(rawValue: typeVal) else { return }
            if type == .began { self?.pause() }
            else if type == .ended,
                    let optVal = note.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt,
                    AVAudioSession.InterruptionOptions(rawValue: optVal).contains(.shouldResume) {
                self?.resume()
            }
        }
        NotificationCenter.default.addObserver(forName: AVAudioSession.mediaServicesWereResetNotification, object: nil, queue: .main) { [weak self] _ in
            DiagnosticsLog.shared.record(.audio, .warn, "mediaServicesWereReset — rebuilding AVAudioEngine graph")
            self?.rebuildAudioGraphAfterReset()
        }
    }

    private func configureRemoteCommands() {
        let cc = MPRemoteCommandCenter.shared()
        cc.playCommand.isEnabled = true
        cc.playCommand.addTarget { [weak self] _ in self?.resume(); return .success }
        cc.pauseCommand.isEnabled = true
        cc.pauseCommand.addTarget { [weak self] _ in self?.pause(); return .success }
        cc.togglePlayPauseCommand.isEnabled = true
        cc.togglePlayPauseCommand.addTarget { [weak self] _ in
            guard let self else { return .commandFailed }
            let playing = self.stateLock.withLock { self.state.isPlaying }
            if playing { self.pause() } else { self.resume() }
            return .success
        }
        cc.nextTrackCommand.isEnabled = true
        cc.nextTrackCommand.addTarget { [weak self] _ in self?.onRemoteNext?(); return .success }
        cc.previousTrackCommand.isEnabled = true
        cc.previousTrackCommand.addTarget { [weak self] _ in self?.onRemotePrevious?(); return .success }
        cc.likeCommand.isEnabled = true
        cc.likeCommand.addTarget { [weak self] _ in self?.onRemoteToggleFavorite?(); return .success }
        cc.changePlaybackPositionCommand.isEnabled = true
        cc.changePlaybackPositionCommand.addTarget { [weak self] evt in
            guard let self, let pos = evt as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            self.seek(toMs: Int64(pos.positionTime * 1000))
            return .success
        }
    }

    private func ensureEngineRunning() throws {
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setActive(true)
        } catch {
            try session.setCategory(.playback, mode: .default, options: [.allowAirPlay, .allowBluetoothA2DP])
            try session.setActive(true)
        }
        if !stateLock.withLock({ tapInstalled }) {
            installMainMixerTapIfPossible()
        }
        if !audioEngine.isRunning {
            do {
                audioEngine.prepare()
                try audioEngine.start()
            } catch {
                // Recover cleanly if mediaserverd or host route reset invalidated the audio graph.
                DiagnosticsLog.shared.record(.audio, .warn, "AVAudioEngine start failed, rebuilding graph: \(error.localizedDescription)")
                rebuildAudioGraphAfterReset()
                audioEngine.prepare()
                try audioEngine.start()
            }
        }
    }

    // MARK: - Unified Play Entry Points

    public func play(track: PlayableTrack, streamURL: URL, headers: [String: String], startMs: Int64 = 0) async throws {
        let ext = streamURL.pathExtension.lowercased()
        let resolved = ResolvedAudioStream(
            url: streamURL,
            mimeType: ext == "flac" ? "audio/flac" : (ext == "m3u8" ? "application/vnd.apple.mpegurl" : "audio/mp4"),
            durationMs: track.durationMs,
            requestHeaders: headers,
            isLossless: ext == "flac",
            isHLS: ext == "m3u8",
            isLocalFile: streamURL.isFileURL
        )
        try await playResolved(track: track, stream: resolved, startMs: startMs)
    }

    public static func cachedLocalURL(forTrackId trackId: String) -> URL? {
        let fm = FileManager.default
        let tempDir = fm.temporaryDirectory.appendingPathComponent("LastWaveStreamCache", isDirectory: true)
        let keyPrefix = String(HTTPClient.sha1Hex(trackId).prefix(16))
        for candidateExt in ["flac", "m4a", "mp3", "wav"] {
            let existing = tempDir.appendingPathComponent("\(keyPrefix).\(candidateExt)")
            if fm.fileExists(atPath: existing.path) {
                let sz = (try? fm.attributesOfItem(atPath: existing.path)[.size] as? NSNumber)?.int64Value ?? 0
                if sz > 1024 {
                    try? fm.setAttributes([.modificationDate: Date()], ofItemAtPath: existing.path)
                    return existing
                }
                try? fm.removeItem(at: existing)
            }
        }
        return nil
    }

    public func playResolved(track: PlayableTrack, stream: ResolvedAudioStream, startMs: Int64 = 0, preferInstantStream: Bool = false, allowStreamCache: Bool = true) async throws {
        crossfadeTask?.cancel()
        crossfadeTask = nil
        stopAVPlayer()
        stateLock.withLock {
            fadeGeneration &+= 1
            deckGenerationA &+= 1
            deckGenerationB &+= 1
            state.current = track
            state.isBuffering = true
            state.error = nil
            state.isCrossfading = false
            state.deckBlendTelemetry = .idle
            state.isLossless = stream.isLossless
            state.bitDepth = stream.bitDepth
            state.samplingRateKHz = stream.samplingRateKHz
            state.bitrateKbps = stream.bitrateKbps
            state.audioCodec = stream.codec
            isCrossfadingNow = false
            preparedNextForTrackId = nil
        }
        safeStopNode(deckA)
        safeStopNode(deckB)
        emitState()
        try? AVAudioSession.sharedInstance().setActive(true)

        let localURL: URL?
        if stream.isLocalFile {
            localURL = stream.url
        } else if allowStreamCache {
            localURL = Self.cachedLocalURL(forTrackId: track.id)
        } else {
            localURL = nil
        }

        if let cached = localURL {
            if Task.isCancelled { throw CancellationError() }
            if let audioFile = try? AVAudioFile(forReading: cached), audioFile.length > 0, audioFile.processingFormat.sampleRate > 0 {
                try playWithAVAudioEngine(track: track, audioFile: audioFile, localURL: cached, streamMeta: stream, startMs: startMs)
            } else {
                try await playWithAVPlayer(track: track, url: cached, headers: [:], streamMeta: stream, startMs: startMs)
            }
            return
        }

        let isLargeStream = (stream.contentLength ?? 0) > 8 * 1024 * 1024
        if stream.isHLS || preferInstantStream || stream.isHiRes || isLargeStream {
            try await playWithAVPlayer(track: track, url: stream.url, headers: stream.requestHeaders, streamMeta: stream, startMs: startMs)
            return
        }

        let fetchedURL = try await resolveLocalPlayableURL(streamURL: stream.url, headers: stream.requestHeaders, trackId: track.id, hintedMime: stream.mimeType, allowCache: allowStreamCache)

        if Task.isCancelled { throw CancellationError() }
        if let audioFile = try? AVAudioFile(forReading: fetchedURL), audioFile.length > 0, audioFile.processingFormat.sampleRate > 0 {
            try playWithAVAudioEngine(track: track, audioFile: audioFile, localURL: fetchedURL, streamMeta: stream, startMs: startMs)
        } else {
            try await playWithAVPlayer(track: track, url: fetchedURL, headers: [:], streamMeta: stream, startMs: startMs)
        }
    }

    private func playWithAVAudioEngine(track: PlayableTrack, audioFile: AVAudioFile, localURL: URL, streamMeta: ResolvedAudioStream, startMs: Int64) throws {
        try ensureEngineRunning()
        let sampleRate = audioFile.processingFormat.sampleRate
        guard sampleRate > 0, audioFile.length > 0 else {
            throw AudioPlaybackError.decoderFailed("Audio file has invalid format")
        }
        let durationMs = Int64(Double(audioFile.length) / sampleRate * 1000.0)
        let clampedStartMs = max(0, startMs)
        let startFrame = max(0, min(audioFile.length, AVAudioFramePosition(Double(clampedStartMs) / 1000.0 * sampleRate)))
        let (isA, deckGen, appVol) = stateLock.withLock { () -> (Bool, Int, Float) in
            activeBackend = .avAudioEngine
            replayGainDb = 0
            let useA = activeDeckIsA
            if useA { deckGenerationA &+= 1 } else { deckGenerationB &+= 1 }
            return (useA, useA ? deckGenerationA : deckGenerationB, state.appVolume)
        }
        let activeNode = isA ? deckA : deckB
        let otherNode = isA ? deckB : deckA
        let activeMixer = isA ? mixerA : mixerB
        let otherMixer = isA ? mixerB : mixerA

        safeStopNode(activeNode)
        safeStopNode(otherNode)
        activeMixer.outputVolume = 1.0
        otherMixer.outputVolume = 0.0
        audioEngine.mainMixerNode.outputVolume = appVol
        loudnessMixer.outputVolume = effectiveEngineLoudnessGain()

        let remaining = safeFrameCount(audioFile.length - startFrame)
        guard remaining > 0 else {
            throw AudioPlaybackError.decoderFailed("Audio file is empty")
        }
        activeNode.scheduleSegment(audioFile, startingFrame: startFrame, frameCount: remaining, at: nil, completionCallbackType: .dataPlayedBack) { [weak self] _ in
            self?.handleNaturalDeckCompletion(deckIsA: isA, generation: deckGen)
        }
        activeNode.play()
        skipSilence.reset()

        let fmt = audioFile.fileFormat
        let ext = localURL.pathExtension.lowercased()
        let bitDepth = (fmt.settings[AVLinearPCMBitDepthKey] as? Int) ?? streamMeta.bitDepth
        let isLossless = streamMeta.isLossless || ext == "flac" || ext == "alac" || ext == "wav"
        stateLock.withLock {
            if isA {
                fileA = audioFile; trackA = track; activeFileURLA = localURL
                seekOffsetFramesA = startFrame; deckStartSampleTimeA = activeNode.lastRenderTime?.sampleTime ?? 0
            } else {
                fileB = audioFile; trackB = track; activeFileURLB = localURL
                seekOffsetFramesB = startFrame; deckStartSampleTimeB = activeNode.lastRenderTime?.sampleTime ?? 0
            }
            state.current = track
            state.isBuffering = false
            state.isPlaying = true
            state.positionMs = clampedStartMs
            state.durationMs = durationMs > 0 ? durationMs : (streamMeta.durationMs ?? track.durationMs ?? 0)
            state.samplingRateKHz = streamMeta.samplingRateKHz ?? (sampleRate / 1000.0)
            state.bitDepth = bitDepth ?? (isLossless ? 16 : nil)
            state.isLossless = isLossless
            state.audioCodec = streamMeta.codec ?? (ext.isEmpty ? "aac" : ext)
        }
        estimateAndApplyLoudness(from: localURL, trackId: track.id)
        haptics.setPlaybackActive(true)
        emitState()
        updateNowPlayingInfo()
        fetchArtworkForNowPlaying(track.artworkURL)
        startTicker()
    }

    private func playWithAVPlayer(track: PlayableTrack, url: URL, headers: [String: String], streamMeta: ResolvedAudioStream, startMs: Int64) async throws {
        var options: [String: Any] = [:]
        if !url.isFileURL && !headers.isEmpty {
            options["AVURLAssetHTTPHeaderFieldsKey"] = headers
        }
        let asset = AVURLAsset(url: url, options: options.isEmpty ? nil : options)
        let item = AVPlayerItem(asset: asset)
        item.audioTimePitchAlgorithm = .spectral
        item.preferredForwardBufferDuration = 1.2
        let clampedStartMs = max(0, startMs)

        try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in
            let gate = PlayGate(cont)
            let gen = self.stateLock.withLock { () -> Int in
                self.avPlayerTimeoutTask?.cancel()
                self.pendingPlayGate?.failOnce(CancellationError())
                self.avPlayerGeneration &+= 1
                self.pendingPlayGate = gate
                self.activeBackend = .avPlayer
                self.replayGainDb = 0
                return self.avPlayerGeneration
            }
            let timeout = Task { [weak self] in
                try? await Task.sleep(for: .seconds(20))
                guard !Task.isCancelled, let self else { return }
                let timedOutGate: PlayGate? = self.stateLock.withLock {
                    guard self.avPlayerGeneration == gen else { return nil }
                    let g = self.pendingPlayGate
                    self.pendingPlayGate = nil
                    if g != nil {
                        self.state.isBuffering = false
                        self.state.isPlaying = false
                        self.state.error = "Stream timed out"
                    }
                    return g
                }
                if let timedOutGate {
                    self.emitState()
                    timedOutGate.failOnce(AudioPlaybackError.decoderFailed("Stream timed out"))
                }
            }
            self.stateLock.withLock { self.avPlayerTimeoutTask = timeout }

            DispatchQueue.main.async { [weak self] in
                guard let self else { gate.failOnce(CancellationError()); return }
                guard self.stateLock.withLock({ self.avPlayerGeneration == gen }) else {
                    gate.failOnce(CancellationError())
                    return
                }
                self.playerStatusObservation?.invalidate()
                self.playerStatusObservation = nil
                self.avPlayerB?.pause(); self.avPlayerB?.replaceCurrentItem(with: nil); self.avPlayerB = nil
                let player = AVPlayer(playerItem: item)
                player.automaticallyWaitsToMinimizeStalling = true
                player.volume = self.effectiveAVPlayerVolume()
                self.avPlayer = player

                if let endObs = self.playerItemEndObserver { NotificationCenter.default.removeObserver(endObs) }
                if let failObs = self.playerItemFailObserver { NotificationCenter.default.removeObserver(failObs) }
                self.playerItemEndObserver = NotificationCenter.default.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: .main) { [weak self] _ in
                    guard let self else { return }
                    let shouldFire = self.stateLock.withLock { self.avPlayerGeneration == gen && !self.isCrossfadingNow }
                    if shouldFire { self.onTrackFinished?() }
                }
                self.playerItemFailObserver = NotificationCenter.default.addObserver(forName: .AVPlayerItemFailedToPlayToEndTime, object: item, queue: .main) { [weak self] note in
                    guard let self, self.stateLock.withLock({ self.avPlayerGeneration == gen }) else { return }
                    let err = (note.userInfo?[AVPlayerItemFailedToPlayToEndTimeErrorKey] as? Error)?.localizedDescription ?? "Stream failed"
                    self.onPlaybackFailed?(err)
                }

                self.playerStatusObservation = item.observe(\.status, options: [.new, .initial]) { [weak self] observed, _ in
                    switch observed.status {
                    case .readyToPlay:
                        let durSec = CMTimeGetSeconds(observed.duration)
                        DispatchQueue.main.async { [weak self] in
                            guard let self else { gate.failOnce(CancellationError()); return }
                            guard self.stateLock.withLock({ self.avPlayerGeneration == gen }),
                                  let activePlayer = self.avPlayer else {
                                gate.failOnce(CancellationError())
                                return
                            }
                            self.stateLock.withLock {
                                self.avPlayerTimeoutTask?.cancel()
                                self.avPlayerTimeoutTask = nil
                                self.pendingPlayGate = nil
                            }
                            activePlayer.volume = self.effectiveAVPlayerVolume()
                            if clampedStartMs > 0 { activePlayer.seek(to: CMTime(value: clampedStartMs, timescale: 1000)) }
                            let speed = self.stateLock.withLock { self.state.speed }
                            activePlayer.playImmediately(atRate: speed)
                            let durMs = durSec.isFinite && durSec > 0 ? Int64(durSec * 1000) : (streamMeta.durationMs ?? track.durationMs ?? 0)
                            self.stateLock.withLock {
                                self.state.current = track
                                self.state.isBuffering = false
                                self.state.isPlaying = true
                                self.state.positionMs = clampedStartMs
                                self.state.durationMs = durMs
                            }
                            self.haptics.setPlaybackActive(true)
                            self.emitState()
                            self.updateNowPlayingInfo()
                            self.fetchArtworkForNowPlaying(track.artworkURL)
                            self.startTicker()
                            gate.resumeOnce()
                        }
                    case .failed:
                        guard let self, self.stateLock.withLock({ self.avPlayerGeneration == gen }) else {
                            gate.failOnce(CancellationError())
                            return
                        }
                        let reason = observed.error?.localizedDescription ?? "AVPlayer could not decode stream"
                        self.stateLock.withLock {
                            self.avPlayerTimeoutTask?.cancel()
                            self.avPlayerTimeoutTask = nil
                            self.pendingPlayGate = nil
                            self.state.isBuffering = false
                            self.state.isPlaying = false
                            self.state.error = reason
                        }
                        self.emitState()
                        gate.failOnce(AudioPlaybackError.decoderFailed(reason))
                    default:
                        break
                    }
                }
            }
        }
    }

    private func stopAVPlayer() {
        let (stopGen, pending, timeout) = stateLock.withLock { () -> (Int, PlayGate?, Task<Void, Never>?) in
            avPlayerGeneration &+= 1
            let g = pendingPlayGate
            pendingPlayGate = nil
            let t = avPlayerTimeoutTask
            avPlayerTimeoutTask = nil
            return (avPlayerGeneration, g, t)
        }
        timeout?.cancel()
        pending?.failOnce(CancellationError())
        let teardown: @Sendable () -> Void = { [weak self] in
            guard let self else { return }
            guard self.stateLock.withLock({ self.avPlayerGeneration == stopGen }) else { return }
            self.playerStatusObservation?.invalidate()
            self.playerStatusObservation = nil
            self.playerBStatusObservation?.invalidate()
            self.playerBStatusObservation = nil
            if let endObs = self.playerItemEndObserver { NotificationCenter.default.removeObserver(endObs); self.playerItemEndObserver = nil }
            if let failObs = self.playerItemFailObserver { NotificationCenter.default.removeObserver(failObs); self.playerItemFailObserver = nil }
            self.avPlayer?.pause(); self.avPlayer?.replaceCurrentItem(with: nil); self.avPlayer = nil
            self.avPlayerB?.pause(); self.avPlayerB?.replaceCurrentItem(with: nil); self.avPlayerB = nil
        }
        if Thread.isMainThread { teardown() }
        else { DispatchQueue.main.async(execute: teardown) }
    }

    public func queueNext(track: PlayableTrack, streamURL: URL, headers: [String: String]) async {
        await queueNext(track: track, streamURL: streamURL, headers: headers, isHLS: streamURL.pathExtension.lowercased() == "m3u8")
    }

    public func queueNext(track: PlayableTrack, streamURL: URL, headers: [String: String], isHLS: Bool) async {
        stateLock.withLock {
            remoteNextTrack = track
            remoteNextURL = streamURL
            remoteNextHeaders = headers
            remoteNextIsHLS = isHLS
            preparedNextForTrackId = track.id
        }
        guard !isHLS,
              let localURL = try? await resolveLocalPlayableURL(streamURL: streamURL, headers: headers, trackId: track.id, hintedMime: nil),
              let nextFile = try? AVAudioFile(forReading: localURL) else { return }
        stateLock.withLock {
            if activeDeckIsA { fileB = nextFile; trackB = track; seekOffsetFramesB = 0 }
            else { fileA = nextFile; trackA = track; seekOffsetFramesA = 0 }
        }
    }

    public func pause() {
        let (backend, gen, wasPlaying) = stateLock.withLock { () -> (ActiveBackend, Int, Bool) in
            fadeGeneration &+= 1
            let was = state.isPlaying
            state.isPlaying = false
            return (activeBackend, fadeGeneration, was)
        }
        let targetGain = backend == .avPlayer ? effectiveAVPlayerVolume() : effectiveEngineLoudnessGain()
        haptics.setPlaybackActive(false)
        emitState()
        updateNowPlayingInfo()
        guard wasPlaying, targetGain > 0.02 else {
            executeImmediatePause(backend: backend)
            applyInstantGain(targetGain, backend: backend)
            return
        }
        Task { [weak self] in
            let steps = 5
            for i in 1...steps {
                try? await Task.sleep(for: .milliseconds(28))
                guard let self, self.stateLock.withLock({ self.fadeGeneration == gen }) else { return }
                let level = targetGain * Float(steps - i) / Float(steps)
                self.applyInstantGain(level, backend: backend)
            }
            guard let self, self.stateLock.withLock({ self.fadeGeneration == gen }) else { return }
            self.executeImmediatePause(backend: backend)
            self.applyInstantGain(targetGain, backend: backend)
        }
    }

    private func executeImmediatePause(backend: ActiveBackend) {
        if backend == .avPlayer {
            DispatchQueue.main.async { [weak self] in self?.avPlayer?.pause() }
        } else {
            let (isA, fading) = stateLock.withLock { (activeDeckIsA, isCrossfadingNow) }
            let primary = isA ? deckA : deckB
            if primary.engine != nil { primary.pause() }
            if fading {
                let secondary = isA ? deckB : deckA
                if secondary.engine != nil { secondary.pause() }
            }
        }
    }

    private func applyInstantGain(_ level: Float, backend: ActiveBackend) {
        if backend == .avPlayer {
            let clamped = max(0, min(1.0, level))
            DispatchQueue.main.async { [weak self] in self?.avPlayer?.volume = clamped }
        } else {
            loudnessMixer.outputVolume = max(0, min(2.0, level))
        }
    }

    public func resume() {
        let (backend, gen, isA, hasFile, appVol, fading) = stateLock.withLock { () -> (ActiveBackend, Int, Bool, Bool, Float, Bool) in
            fadeGeneration &+= 1
            let useA = activeDeckIsA
            return (activeBackend, fadeGeneration, useA, (useA ? fileA : fileB) != nil, state.appVolume, isCrossfadingNow)
        }
        let targetGain = backend == .avPlayer ? effectiveAVPlayerVolume() : effectiveEngineLoudnessGain()
        if backend == .avPlayer {
            let rate = stateLock.withLock { state.speed }
            try? AVAudioSession.sharedInstance().setActive(true)
            applyInstantGain(0, backend: .avPlayer)
            DispatchQueue.main.async { [weak self] in
                guard let self, let p = self.avPlayer else { return }
                p.playImmediately(atRate: rate)
            }
        } else {
            guard hasFile else { return }
            do { try ensureEngineRunning() } catch { return }
            audioEngine.mainMixerNode.outputVolume = appVol
            applyInstantGain(0, backend: .avAudioEngine)
            let primary = isA ? deckA : deckB
            if primary.engine != nil { primary.play() }
            if fading {
                let secondary = isA ? deckB : deckA
                if secondary.engine != nil { secondary.play() }
            }
        }
        stateLock.withLock { state.isPlaying = true }
        haptics.setPlaybackActive(true)
        emitState()
        updateNowPlayingInfo()
        Task { [weak self] in
            let steps = 5
            for i in 1...steps {
                try? await Task.sleep(for: .milliseconds(28))
                guard let self, self.stateLock.withLock({ self.fadeGeneration == gen }) else { return }
                let level = targetGain * Float(i) / Float(steps)
                self.applyInstantGain(level, backend: backend)
            }
        }
    }

    public func seek(toMs: Int64) {
        let clampedMs = max(0, toMs)
        let backend = stateLock.withLock { activeBackend }
        if backend == .avPlayer {
            DispatchQueue.main.async { [weak self] in
                self?.avPlayer?.seek(to: CMTime(value: clampedMs, timescale: 1000))
            }
            stateLock.withLock { state.positionMs = clampedMs }
            emitState()
            updateNowPlayingInfo()
            return
        }
        let snapshot = stateLock.withLock { (activeDeckIsA, activeDeckIsA ? fileA : fileB, state.isPlaying) }
        guard let file = snapshot.1, file.length > 0, file.processingFormat.sampleRate > 0 else { return }
        do { try ensureEngineRunning() } catch { return }
        let sr = file.processingFormat.sampleRate
        let targetFrame = max(0, min(file.length, AVAudioFramePosition(Double(clampedMs) / 1000.0 * sr)))
        let remaining = safeFrameCount(file.length - targetFrame)
        let node = snapshot.0 ? deckA : deckB
        let deckGen = stateLock.withLock { () -> Int in
            if snapshot.0 { deckGenerationA &+= 1; return deckGenerationA }
            else { deckGenerationB &+= 1; return deckGenerationB }
        }
        safeStopNode(node)
        if remaining > 0 {
            node.scheduleSegment(file, startingFrame: targetFrame, frameCount: remaining, at: nil, completionCallbackType: .dataPlayedBack) { [weak self] _ in
                self?.handleNaturalDeckCompletion(deckIsA: snapshot.0, generation: deckGen)
            }
        }
        stateLock.withLock {
            if snapshot.0 { seekOffsetFramesA = targetFrame; deckStartSampleTimeA = node.lastRenderTime?.sampleTime ?? 0 }
            else { seekOffsetFramesB = targetFrame; deckStartSampleTimeB = node.lastRenderTime?.sampleTime ?? 0 }
            state.positionMs = clampedMs
        }
        if snapshot.2 && remaining > 0 { node.play() }
        emitState()
        updateNowPlayingInfo()
    }

    private func skipForwardBriefly() {
        let pos = stateLock.withLock { state.positionMs }
        seek(toMs: pos + 350)
    }

    public func setVolume(_ volume: Float) {
        let v = min(1.0, max(0.0, volume))
        audioEngine.mainMixerNode.outputVolume = v
        stateLock.withLock { state.appVolume = v }
        let avVol = effectiveAVPlayerVolume()
        DispatchQueue.main.async { [weak self] in self?.avPlayer?.volume = avVol }
        emitState()
    }

    public func setSpeedAndPitch(speed: Float, pitchSemitones: Float) {
        let s = min(2.0, max(0.5, speed))
        let p = min(12.0, max(-12.0, pitchSemitones))
        timePitch.rate = s
        timePitch.pitch = p * 100.0
        stateLock.withLock { state.speed = s; state.pitchSemitones = p }
        if stateLock.withLock({ activeBackend == .avPlayer && state.isPlaying }) {
            DispatchQueue.main.async { [weak self] in self?.avPlayer?.rate = s }
        }
        emitState()
    }

    public func applyEqualizer(_ settings: EqualizerSettings) {
        stateLock.withLock { lastAppliedEQ = settings }
        let clarityOn = settings.studioMasterClarityEnabled
        let anyEQ = settings.enabled || clarityOn
        eqNode.bypass = !anyEQ
        stateLock.withLock { eqPreampDb = settings.enabled ? settings.preampDb : 0 }
        let preset = ClarityPreset.fromIndex(settings.clarityPresetIndex)
        let trims = preset.trimsDb
        for i in 0..<min(15, eqNode.bands.count) {
            var gain: Float = settings.enabled && i < settings.gainsDb.count ? settings.gainsDb[i] : 0
            if clarityOn {
                gain += EqPreset.studioMaster.gainsDb[i]
                // Apply ClarityPresets.kt stage trims: [1]=72Hz bass, [4]=3.4kHz presence, [5]=10.5kHz air.
                if i <= 2 { gain += trims[1] }
                if i == 10 || i == 11 { gain += trims[4] }
                if i >= 13 { gain += trims[5] }
            }
            eqNode.bands[i].gain = min(12, max(-12, gain))
        }
        let bass = max(0, min(12, settings.bassBoostDb))
        bassBoostNode.bands[0].gain = bass
        bassBoostNode.bypass = bass < 0.1
        let mix = min(35, max(0, settings.virtualizerMix * 0.35))
        spatialNode.wetDryMix = mix
        spatialNode.bypass = mix < 0.5
        applyLoudnessGain()
    }

    public func setReplayGain(trackGainDb: Float, enabled: Bool) {
        stateLock.withLock {
            replayGainDb = trackGainDb
            replayGainEnabled = enabled
        }
        applyLoudnessGain()
    }

    public func setVolumeBoostDb(_ db: Float) {
        stateLock.withLock { volumeBoostDb = min(6.0, max(0.0, db)) }
        applyLoudnessGain()
    }

    private func effectiveEngineLoudnessGain() -> Float {
        let (rg, pre, boost, rgOn) = stateLock.withLock { (replayGainDb, eqPreampDb, volumeBoostDb, replayGainEnabled) }
        return LoudnessNormalizer.linearGain(trackGainDb: rg, preampDb: pre, boostDb: boost, enabled: rgOn)
    }

    private func effectiveAVPlayerVolume() -> Float {
        // AVPlayer bypasses eqNode, so never apply negative eqPreampDb here.
        let (appVol, boost) = stateLock.withLock { (state.appVolume, volumeBoostDb) }
        let boostLinear = min(1.0, max(0.0, pow(10.0, min(6.0, max(0.0, boost)) / 20.0)))
        return min(1.0, max(0.0, appVol * boostLinear))
    }

    private func estimateAndApplyLoudness(from url: URL, trackId: String) {
        let enabled = stateLock.withLock { replayGainEnabled }
        guard enabled else { return }
        DispatchQueue.global(qos: .utility).async { [weak self] in
            guard let self,
                  let probeFile = try? AVAudioFile(forReading: url),
                  probeFile.length > 0 else { return }
            let sr = probeFile.processingFormat.sampleRate
            guard sr > 0 else { return }
            let maxFrames = min(Int(probeFile.length), Int(sr * 2.5))
            guard maxFrames > 256,
                  let buf = AVAudioPCMBuffer(pcmFormat: probeFile.processingFormat, frameCapacity: AVAudioFrameCount(maxFrames)) else { return }
            // Sample near 15% into the track to avoid quiet intros.
            probeFile.framePosition = AVAudioFramePosition(Double(probeFile.length) * 0.15)
            do {
                try probeFile.read(into: buf, frameCount: AVAudioFrameCount(maxFrames))
                guard let ch0 = buf.floatChannelData?[0], buf.frameLength > 0 else { return }
                let samples = Array(UnsafeBufferPointer(start: ch0, count: Int(buf.frameLength)))
                let gainDb = LoudnessNormalizer.estimateGainDb(from: samples)
                let stillCurrent = self.stateLock.withLock { self.state.current?.id == trackId && self.replayGainEnabled }
                guard stillCurrent else { return }
                self.setReplayGain(trackGainDb: gainDb, enabled: true)
            } catch {}
        }
    }

    private func applyLoudnessGain() {
        loudnessMixer.outputVolume = effectiveEngineLoudnessGain()
        let avVol = effectiveAVPlayerVolume()
        let isAVP = stateLock.withLock { activeBackend == .avPlayer && !isCrossfadingNow }
        if isAVP {
            DispatchQueue.main.async { [weak self] in self?.avPlayer?.volume = avVol }
        }
    }

    public func setSkipSilenceEnabled(_ enabled: Bool) { skipSilence.setEnabled(enabled) }

    public func setAutomix(enabled: Bool, crossfadeSeconds: Double, mixShape: MixShape) {
        stateLock.withLock {
            self.automixEnabled = enabled
            self.crossfadeSeconds = max(0, min(16, crossfadeSeconds))
            self.mixShape = mixShape
        }
    }

    public func stop() {
        crossfadeTask?.cancel(); crossfadeTask = nil
        tickerTask?.cancel(); tickerTask = nil
        stopAVPlayer()
        stateLock.withLock {
            fadeGeneration &+= 1
            deckGenerationA &+= 1
            deckGenerationB &+= 1
            isCrossfadingNow = false
            state.isPlaying = false
            state.positionMs = 0
            state.isCrossfading = false
            state.deckBlendTelemetry = .idle
        }
        safeStopNode(deckA)
        safeStopNode(deckB)
        haptics.setPlaybackActive(false)
        emitState()
    }

    private func handleNaturalDeckCompletion(deckIsA: Bool, generation: Int) {
        let shouldFire = stateLock.withLock { () -> Bool in
            let expected = deckIsA ? deckGenerationA : deckGenerationB
            return deckIsA == activeDeckIsA && generation == expected && !isCrossfadingNow
        }
        if shouldFire { onTrackFinished?() }
    }

    private func beginCrossfadeIfReady() {
        let cfg = stateLock.withLock { (automixEnabled, crossfadeSeconds, mixShape, activeDeckIsA, activeDeckIsA ? fileB : fileA, activeDeckIsA ? trackB : trackA, isCrossfadingNow, activeBackend) }
        guard cfg.7 == .avAudioEngine, cfg.0, cfg.1 > 0.5, !cfg.6, let nextFile = cfg.4, nextFile.length > 0, let nextTrack = cfg.5 else { return }
        do { try ensureEngineRunning() } catch { return }
        let outgoingIsA = cfg.3
        let outMixer = outgoingIsA ? mixerA : mixerB
        let inMixer = outgoingIsA ? mixerB : mixerA
        let inNode = outgoingIsA ? deckB : deckA
        let duration = cfg.1
        let shape = cfg.2
        let nextDurationMs = Int64(Double(nextFile.length) / max(1, nextFile.processingFormat.sampleRate) * 1000.0)

        let inGen = stateLock.withLock { () -> Int in
            isCrossfadingNow = true
            state.isCrossfading = true
            if outgoingIsA { deckGenerationB &+= 1; return deckGenerationB }
            else { deckGenerationA &+= 1; return deckGenerationA }
        }
        safeStopNode(inNode)
        let inFrames = safeFrameCount(nextFile.length)
        guard inFrames > 0 else {
            stateLock.withLock { isCrossfadingNow = false; state.isCrossfading = false }
            return
        }
        inNode.scheduleSegment(nextFile, startingFrame: 0, frameCount: inFrames, at: nil, completionCallbackType: .dataPlayedBack) { [weak self] _ in
            self?.handleNaturalDeckCompletion(deckIsA: !outgoingIsA, generation: inGen)
        }
        inMixer.outputVolume = 0
        inNode.play()

        crossfadeTask?.cancel()
        crossfadeTask = Task { [weak self] in
            let steps = 40
            var handedOver = false
            for step in 0...steps {
                if Task.isCancelled { return }
                let progress = Double(step) / Double(steps)
                let (outG, inG) = MixCurve.gains(progress: progress, shape: shape)
                outMixer.outputVolume = outG
                inMixer.outputVolume = inG
                self?.stateLock.withLock {
                    self?.state.deckBlendTelemetry = DeckBlendTelemetry(
                        isActive: true, progress: progress,
                        outgoingGain: outG, incomingGain: inG,
                        mixShape: shape, incomingTitle: nextTrack.title, incomingArtist: nextTrack.artist
                    )
                    if !handedOver && progress >= MixCurve.handOverPoint(shape: shape) {
                        handedOver = true
                        self?.state.current = nextTrack
                    }
                }
                self?.emitState()
                try? await Task.sleep(for: .milliseconds(max(30, Int((duration * 1000) / Double(steps)))))
            }
            guard !Task.isCancelled, let self else { return }
            let stillValid = self.stateLock.withLock { (outgoingIsA ? self.deckGenerationB : self.deckGenerationA) == inGen && self.isCrossfadingNow }
            guard stillValid else { return }
            self.safeStopNode(outgoingIsA ? self.deckA : self.deckB)
            outMixer.outputVolume = 0; inMixer.outputVolume = 1
            let startSampleTime = (outgoingIsA ? self.deckB : self.deckA).lastRenderTime?.sampleTime ?? 0
            self.stateLock.withLock {
                self.activeDeckIsA = !outgoingIsA
                if outgoingIsA {
                    self.seekOffsetFramesB = 0
                    self.deckStartSampleTimeB = startSampleTime
                } else {
                    self.seekOffsetFramesA = 0
                    self.deckStartSampleTimeA = startSampleTime
                }
                self.isCrossfadingNow = false
                self.state.isCrossfading = false
                self.state.deckBlendTelemetry = .idle
                self.state.current = nextTrack
                self.state.durationMs = nextDurationMs
            }
            self.emitState()
            self.updateNowPlayingInfo()
            self.fetchArtworkForNowPlaying(nextTrack.artworkURL)
        }
    }

    private func beginAVPlayerCrossfadeIfReady() {
        let cfg = stateLock.withLock {
            (automixEnabled, crossfadeSeconds, mixShape, isCrossfadingNow, activeBackend, remoteNextTrack, remoteNextURL, remoteNextHeaders, avPlayerGeneration)
        }
        guard cfg.4 == .avPlayer, cfg.0, cfg.1 > 0.5, !cfg.3, let nextTrack = cfg.5, let nextURL = cfg.6 else { return }
        let duration = cfg.1
        let shape = cfg.2
        let headers = cfg.7
        let avGen = cfg.8

        stateLock.withLock { isCrossfadingNow = true; state.isCrossfading = true }

        crossfadeTask?.cancel()
        crossfadeTask = Task { [weak self] in
            guard let self else { return }
            let nextDurMs: Int64 = await MainActor.run {
                guard self.stateLock.withLock({ self.avPlayerGeneration == avGen }) else { return 0 }
                var options: [String: Any] = [:]
                if !nextURL.isFileURL && !headers.isEmpty {
                    options["AVURLAssetHTTPHeaderFieldsKey"] = headers
                }
                let asset = AVURLAsset(url: nextURL, options: options.isEmpty ? nil : options)
                let item = AVPlayerItem(asset: asset)
                item.audioTimePitchAlgorithm = .spectral
                let inPlayer = AVPlayer(playerItem: item)
                inPlayer.automaticallyWaitsToMinimizeStalling = true
                inPlayer.volume = 0.0
                self.avPlayerB?.pause()
                self.avPlayerB = inPlayer
                inPlayer.play()
                let secs = CMTimeGetSeconds(item.duration)
                return secs.isFinite && secs > 0 ? Int64(secs * 1000.0) : (nextTrack.durationMs ?? 0)
            }
            let steps = 32
            var handedOver = false
            for step in 0...steps {
                if Task.isCancelled || !self.stateLock.withLock({ self.avPlayerGeneration == avGen }) { return }
                let progress = Double(step) / Double(steps)
                let (outG, inG) = MixCurve.gains(progress: progress, shape: shape)
                let vol = self.effectiveAVPlayerVolume()
                await MainActor.run {
                    guard self.stateLock.withLock({ self.avPlayerGeneration == avGen }) else { return }
                    self.avPlayer?.volume = min(1.0, outG * vol)
                    self.avPlayerB?.volume = min(1.0, inG * vol)
                }
                self.stateLock.withLock {
                    self.state.deckBlendTelemetry = DeckBlendTelemetry(
                        isActive: true, progress: progress,
                        outgoingGain: outG, incomingGain: inG,
                        mixShape: shape, incomingTitle: nextTrack.title, incomingArtist: nextTrack.artist
                    )
                    if !handedOver && progress >= MixCurve.handOverPoint(shape: shape) {
                        handedOver = true
                        self.state.current = nextTrack
                    }
                }
                self.emitState()
                try? await Task.sleep(for: .milliseconds(max(40, Int((duration * 1000.0) / Double(steps)))))
            }
            guard !Task.isCancelled, self.stateLock.withLock({ self.avPlayerGeneration == avGen }) else { return }
            let finalDurMs: Int64? = await MainActor.run {
                guard self.stateLock.withLock({ self.avPlayerGeneration == avGen }) else { return nil }
                let outgoing = self.avPlayer
                outgoing?.pause()
                outgoing?.replaceCurrentItem(with: nil)
                let promoted = self.avPlayerB
                self.avPlayer = promoted
                self.avPlayerB = nil
                promoted?.volume = self.effectiveAVPlayerVolume()
                if let endObs = self.playerItemEndObserver { NotificationCenter.default.removeObserver(endObs); self.playerItemEndObserver = nil }
                if let failObs = self.playerItemFailObserver { NotificationCenter.default.removeObserver(failObs); self.playerItemFailObserver = nil }
                if let curItem = promoted?.currentItem {
                    self.playerItemEndObserver = NotificationCenter.default.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: curItem, queue: .main) { [weak self] _ in
                        guard let self else { return }
                        let shouldFire = self.stateLock.withLock { self.avPlayerGeneration == avGen && !self.isCrossfadingNow }
                        if shouldFire { self.onTrackFinished?() }
                    }
                    self.playerItemFailObserver = NotificationCenter.default.addObserver(forName: .AVPlayerItemFailedToPlayToEndTime, object: curItem, queue: .main) { [weak self] note in
                        guard let self, self.stateLock.withLock({ self.avPlayerGeneration == avGen }) else { return }
                        let err = (note.userInfo?[AVPlayerItemFailedToPlayToEndTimeErrorKey] as? Error)?.localizedDescription ?? "Stream failed"
                        self.onPlaybackFailed?(err)
                    }
                    let secs = CMTimeGetSeconds(curItem.duration)
                    if secs.isFinite && secs > 0 { return Int64(secs * 1000.0) }
                }
                return nextDurMs
            }
            guard let finalDurMs else { return }
            self.stateLock.withLock {
                self.isCrossfadingNow = false
                self.state.isCrossfading = false
                self.state.deckBlendTelemetry = .idle
                self.state.current = nextTrack
                self.state.durationMs = finalDurMs
                self.preparedNextForTrackId = nil
                self.remoteNextTrack = nil
                self.remoteNextURL = nil
                self.remoteNextHeaders = [:]
                self.remoteNextIsHLS = false
            }
            self.emitState()
            self.updateNowPlayingInfo()
            self.fetchArtworkForNowPlaying(nextTrack.artworkURL)
        }
    }

    private func startTicker() {
        tickerTask?.cancel()
        tickerTask = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(120))
                guard let self else { return }
                let snap = self.stateLock.withLock { (self.state.isPlaying, self.activeBackend, self.activeDeckIsA, self.activeDeckIsA ? self.fileA : self.fileB, self.activeDeckIsA ? self.seekOffsetFramesA : self.seekOffsetFramesB, self.state.durationMs, self.crossfadeSeconds, self.automixEnabled, self.preparedNextForTrackId != nil) }
                guard snap.0 else { continue }
                if snap.1 == .avPlayer {
                    let curSec = await MainActor.run { self.avPlayer.map { CMTimeGetSeconds($0.currentTime()) } ?? 0 }
                    guard curSec.isFinite, curSec >= 0 else { continue }
                    let posMs = Int64(curSec * 1000.0)
                    self.stateLock.withLock { self.state.positionMs = posMs }
                    self.onPositionTick?(posMs, snap.5)
                    if snap.7 && snap.8 && snap.5 > 0 && Double(snap.5 - posMs) <= snap.6 * 1000.0 {
                        self.beginAVPlayerCrossfadeIfReady()
                    }
                    continue
                }
                guard let file = snap.3, self.audioEngine.isRunning else { continue }
                let node = snap.2 ? self.deckA : self.deckB
                if let nodeTime = node.lastRenderTime, nodeTime.isSampleTimeValid,
                   let playerTime = node.playerTime(forNodeTime: nodeTime) {
                    let sr = max(1, file.processingFormat.sampleRate)
                    let posMs = Int64(Double(snap.4 + playerTime.sampleTime) / sr * 1000.0)
                    let clamped = snap.5 > 0 ? min(max(0, posMs), snap.5) : max(0, posMs)
                    self.stateLock.withLock { self.state.positionMs = clamped }
                    self.onPositionTick?(clamped, snap.5)
                    if snap.7 && snap.8 && snap.5 > 0 && Double(snap.5 - clamped) <= snap.6 * 1000.0 {
                        self.beginCrossfadeIfReady()
                    }
                }
            }
        }
    }

    public static func sniffAudioExtension(data: Data, hintedMime: String?, url: URL) -> (ext: String?, unsupported: String?) {
        let bytes = Array(data.prefix(12))
        if bytes.count >= 4 {
            if bytes[0] == 0x1A && bytes[1] == 0x45 && bytes[2] == 0xDF && bytes[3] == 0xA3 { return (nil, "WebM/Opus") }
            if bytes[0] == 0x4F && bytes[1] == 0x67 && bytes[2] == 0x67 && bytes[3] == 0x53 { return (nil, "Ogg/Opus") }
            if bytes[0] == 0x66 && bytes[1] == 0x4C && bytes[2] == 0x61 && bytes[3] == 0x43 { return ("flac", nil) }
            if bytes[0] == 0x52 && bytes[1] == 0x49 && bytes[2] == 0x46 && bytes[3] == 0x46 { return ("wav", nil) }
            if (bytes[0] == 0x49 && bytes[1] == 0x44 && bytes[2] == 0x33) || (bytes[0] == 0xFF && (bytes[1] & 0xE0) == 0xE0) { return ("mp3", nil) }
        }
        if bytes.count >= 8 && bytes[4] == 0x66 && bytes[5] == 0x74 && bytes[6] == 0x79 && bytes[7] == 0x70 { return ("m4a", nil) }
        let mime = (hintedMime ?? "").lowercased()
        if mime.contains("webm") { return (nil, "WebM/Opus") }
        if mime.contains("ogg") || mime.contains("opus") { return (nil, "Ogg/Opus") }
        if mime.contains("flac") { return ("flac", nil) }
        if mime.contains("mpeg") || mime.contains("mp3") { return ("mp3", nil) }
        let ext = url.pathExtension.lowercased()
        if ["flac", "m4a", "mp4", "mp3", "wav", "alac", "aac"].contains(ext) { return (ext == "mp4" ? "m4a" : ext, nil) }
        return ("m4a", nil)
    }

    private func resolveLocalPlayableURL(streamURL: URL, headers: [String: String], trackId: String, hintedMime: String?, allowCache: Bool = true) async throws -> URL {
        if streamURL.isFileURL { return streamURL }
        let tempDir = FileManager.default.temporaryDirectory.appendingPathComponent("LastWaveStreamCache", isDirectory: true)
        try? FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        let chunk = HTTPClient.youTubeRangeBytes
        let keyPrefix = String(HTTPClient.sha1Hex(trackId).prefix(16))
        let fm = FileManager.default
        if allowCache, let existing = Self.cachedLocalURL(forTrackId: trackId) {
            return existing
        }
        let (firstChunk, firstTotal) = try await http.fetchRange(url: streamURL, start: 0, end: chunk - 1, headers: headers)
        if Task.isCancelled { throw CancellationError() }
        guard !firstChunk.isEmpty else { throw AudioPlaybackError.streamRejected(0) }
        let sniff = Self.sniffAudioExtension(data: firstChunk, hintedMime: hintedMime, url: streamURL)
        if let unsupported = sniff.unsupported { throw AudioPlaybackError.unsupportedContainer(unsupported) }
        let ext = sniff.ext ?? "m4a"
        let fileURL = tempDir.appendingPathComponent("\(keyPrefix).\(ext)")
        let partURL = tempDir.appendingPathComponent("\(keyPrefix).\(ext).part")
        try? fm.removeItem(at: partURL)
        fm.createFile(atPath: partURL.path, contents: nil)
        var committed = false
        defer { if !committed { try? fm.removeItem(at: partURL) } }
        let handle = try FileHandle(forWritingTo: partURL)
        var closed = false
        defer { if !closed { try? handle.close() } }
        try handle.write(contentsOf: firstChunk)
        var offset = Int64(firstChunk.count)
        if firstChunk.count >= Int(chunk) && (firstTotal == nil || offset < firstTotal!) {
            if let totalLen = firstTotal, totalLen > offset {
                let cappedTotal = min(totalLen, 80 * 1024 * 1024)
                var ranges: [(idx: Int, start: Int64, end: Int64)] = []
                var cursor = offset
                var idx = 0
                while cursor < cappedTotal {
                    ranges.append((idx, cursor, min(cursor + chunk - 1, cappedTotal - 1)))
                    cursor += chunk
                    idx += 1
                }
                // Fetch bounded <= 512 KB chunks in parallel batches of 4 for 3x-4x faster playback start.
                var batchStart = 0
                let batchSize = 4
                while batchStart < ranges.count {
                    if Task.isCancelled { throw CancellationError() }
                    let batch = Array(ranges[batchStart..<min(ranges.count, batchStart + batchSize)])
                    let httpClient = self.http
                    let fetched: [(Int, Data)] = try await withThrowingTaskGroup(of: (Int, Data).self) { group in
                        for r in batch {
                            group.addTask {
                                let (d, _) = try await httpClient.fetchRange(url: streamURL, start: r.start, end: r.end, headers: headers)
                                return (r.idx, d)
                            }
                        }
                        var out: [(Int, Data)] = []
                        out.reserveCapacity(batch.count)
                        for try await item in group { out.append(item) }
                        return out
                    }
                    for (_, data) in fetched.sorted(by: { $0.0 < $1.0 }) {
                        if !data.isEmpty { try handle.write(contentsOf: data) }
                    }
                    batchStart += batchSize
                }
            } else {
                while true {
                    if Task.isCancelled { throw CancellationError() }
                    let (data, total) = try await http.fetchRange(url: streamURL, start: offset, end: offset + chunk - 1, headers: headers)
                    if Task.isCancelled { throw CancellationError() }
                    if data.isEmpty { break }
                    try handle.write(contentsOf: data)
                    offset += Int64(data.count)
                    if data.count < Int(chunk) || (total != nil && offset >= total!) { break }
                    if offset > 80 * 1024 * 1024 { break }
                }
            }
        }
        try handle.close()
        closed = true
        try? fm.removeItem(at: fileURL)
        try fm.moveItem(at: partURL, to: fileURL)
        committed = true
        let protectedURLs: Set<URL> = stateLock.withLock {
            activeTempFiles.removeAll { $0 == fileURL }
            activeTempFiles.append(fileURL)
            let protected = Set([activeFileURLA, activeFileURLB].compactMap { $0 })
            if activeTempFiles.count > 8 {
                if let evictIdx = activeTempFiles.firstIndex(where: { !protected.contains($0) }) {
                    let evicted = activeTempFiles.remove(at: evictIdx)
                    try? fm.removeItem(at: evicted)
                }
            }
            return protected
        }
        Self.pruneStreamCache(maxBytes: 180 * 1024 * 1024, protecting: protectedURLs)
        return fileURL
    }

    public static func pruneStreamCache(maxBytes: Int64 = 180 * 1024 * 1024, protecting: Set<URL> = []) {
        let fm = FileManager.default
        let tempDir = fm.temporaryDirectory.appendingPathComponent("LastWaveStreamCache", isDirectory: true)
        guard let urls = try? fm.contentsOfDirectory(at: tempDir, includingPropertiesForKeys: [.fileSizeKey, .contentModificationDateKey], options: [.skipsHiddenFiles]) else { return }
        var total: Int64 = 0
        var entries: [(url: URL, size: Int64, date: Date)] = []
        for u in urls {
            if u.pathExtension == "part" { continue }
            let vals = try? u.resourceValues(forKeys: [.fileSizeKey, .contentModificationDateKey])
            let sz = Int64(vals?.fileSize ?? 0)
            let dt = vals?.contentModificationDate ?? .distantPast
            total += sz
            entries.append((u, sz, dt))
        }
        guard total > maxBytes else { return }
        for entry in entries.sorted(by: { $0.date < $1.date }) {
            if total <= maxBytes { break }
            if protecting.contains(entry.url) { continue }
            try? fm.removeItem(at: entry.url)
            total -= entry.size
        }
    }

    private func emitState() {
        let copy = stateLock.withLock { state }
        onStateChange?(copy)
    }

    private func fetchArtworkForNowPlaying(_ rawURL: String?) {
        guard let rawURL, !rawURL.isEmpty, let url = URL(string: rawURL) else { return }
        let shouldFetch = stateLock.withLock { () -> Bool in
            if cachedArtworkURL == rawURL { return false }
            cachedArtworkURL = rawURL
            return true
        }
        guard shouldFetch else { return }
        Task { [weak self] in
            guard let (data, _) = try? await HTTPClient.shared.data(for: URLRequest(url: url), maxBytes: 4 * 1024 * 1024),
                  let image = UIImage(data: data) else { return }
            let art = MPMediaItemArtwork(boundsSize: image.size) { _ in image }
            self?.stateLock.withLock { self?.cachedArtwork = art }
            self?.updateNowPlayingInfo()
        }
    }

    public func setAnimatedArtwork(trackId: String, key: String, artwork: Any) {
        stateLock.withLock {
            animatedArtworkTrackId = trackId
            animatedArtworkKey = key
            animatedArtworkValue = artwork
        }
        updateNowPlayingInfo()
    }

    public func clearAnimatedArtwork() {
        stateLock.withLock {
            animatedArtworkTrackId = nil
            animatedArtworkKey = nil
            animatedArtworkValue = nil
        }
        updateNowPlayingInfo()
    }

    private func updateNowPlayingInfo() {
        let (s, art, animTrackId, animKey, animVal) = stateLock.withLock {
            (state, cachedArtwork, animatedArtworkTrackId, animatedArtworkKey, animatedArtworkValue)
        }
        guard let track = s.current else { return }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: track.title,
            MPMediaItemPropertyArtist: track.artist,
            MPMediaItemPropertyAlbumTitle: track.album ?? "",
            MPMediaItemPropertyPlaybackDuration: Double(s.durationMs) / 1000.0,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: Double(s.positionMs) / 1000.0,
            MPNowPlayingInfoPropertyPlaybackRate: s.isPlaying ? Double(s.speed) : 0.0,
        ]
        if let art { info[MPMediaItemPropertyArtwork] = art }
        if let animTrackId, animTrackId == track.id, let animKey, let animVal {
            info[animKey] = animVal
        }
        if Thread.isMainThread {
            MPNowPlayingInfoCenter.default().nowPlayingInfo = info
        } else {
            let sendableBox = NowPlayingBox(info: info)
            DispatchQueue.main.async {
                MPNowPlayingInfoCenter.default().nowPlayingInfo = sendableBox.info
            }
        }
    }

    private final class NowPlayingBox: @unchecked Sendable {
        let info: [String: Any]
        init(info: [String: Any]) { self.info = info }
    }
}
