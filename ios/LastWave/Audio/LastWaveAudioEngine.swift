import AVFoundation
import Foundation
import MediaPlayer

/// Dual-deck AVAudioEngine supporting gapless handoff, crossfade, Automix curves,
/// 15-band AVAudioUnitEQ, AVAudioUnitTimePitch, ReplayGain/LUFS preamp, RMS skip silence,
/// Hi-Res USB/DAC output monitoring, MusicHaptics PCM tapping, and bounded 512 KB range streaming.
public final class LastWaveAudioEngine: AudioEngineProtocol, @unchecked Sendable {
    public static let shared = LastWaveAudioEngine()

    private let stateLock = NSLock()
    private let audioEngine = AVAudioEngine()
    private let deckA = AVAudioPlayerNode()
    private let deckB = AVAudioPlayerNode()
    private let mixerA = AVAudioMixerNode()
    private let mixerB = AVAudioMixerNode()
    private let preEQMixer = AVAudioMixerNode()
    private let eqNode = AVAudioUnitEQ(numberOfBands: 15)
    private let timePitch = AVAudioUnitTimePitch()
    private let loudnessMixer = AVAudioMixerNode()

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

    private var state = MusicPlayerState()
    private var automixEnabled = true
    private var crossfadeSeconds: Double = 6.0
    private var mixShape: MixShape = .equalPower
    private var replayGainDb: Float = 0
    private var replayGainEnabled = true
    private var eqPreampDb: Float = 0
    private var isCrossfadingNow = false
    private var crossfadeTask: Task<Void, Never>?
    private var tickerTask: Task<Void, Never>?
    private var activeTempFiles: [URL] = []
    private var preparedNextForTrackId: String?

    public var onStateChange: (@Sendable (MusicPlayerState) -> Void)?
    public var onTrackFinished: (@Sendable () -> Void)?
    public var onPositionTick: (@Sendable (Int64, Int64) -> Void)?
    public var onRhythmLevel: (@Sendable (Float, Float) -> Void)?

    public init(haptics: MusicHapticsEngine = .shared, http: HTTPClient = .shared) {
        self.haptics = haptics
        self.http = http
        configureAudioGraph()
        configureAudioSession(preferredHiRes: true)
        configureRemoteCommands()
        observeRouteChanges()
        haptics.onRhythmLevels = { [weak self] bass, overall in
            self?.onRhythmLevel?(bass, overall)
        }
    }

    private func configureAudioGraph() {
        for node in [deckA, deckB, mixerA, mixerB, preEQMixer, eqNode, timePitch, loudnessMixer] as [AVAudioNode] {
            audioEngine.attach(node)
        }
        audioEngine.connect(deckA, to: mixerA, format: nil)
        audioEngine.connect(deckB, to: mixerB, format: nil)
        audioEngine.connect(mixerA, to: preEQMixer, format: nil)
        audioEngine.connect(mixerB, to: preEQMixer, format: nil)
        audioEngine.connect(preEQMixer, to: eqNode, format: nil)
        audioEngine.connect(eqNode, to: timePitch, format: nil)
        audioEngine.connect(timePitch, to: loudnessMixer, format: nil)
        audioEngine.connect(loudnessMixer, to: audioEngine.mainMixerNode, format: nil)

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

        audioEngine.mainMixerNode.installTap(onBus: 0, bufferSize: 1024, format: nil) { [weak self] buffer, _ in
            guard let self, let channelData = buffer.floatChannelData else { return }
            let frameCount = Int(buffer.frameLength)
            let channels = Int(buffer.format.channelCount)
            guard frameCount > 0, channels > 0 else { return }
            let sr = buffer.format.sampleRate
            var interleaved = [Float](repeating: 0, count: min(frameCount, 1024) * channels)
            for f in 0..<min(frameCount, 1024) {
                for c in 0..<channels { interleaved[f * channels + c] = channelData[c][f] }
            }
            self.haptics.processPCMBuffer(samples: interleaved, sampleRate: sr, channelCount: channels)
            if channels == 1 || frameCount >= 256 {
                let mono = Array(UnsafeBufferPointer(start: channelData[0], count: min(frameCount, 512)))
                if self.skipSilence.analyze(samples: mono, sampleRate: sr) {
                    self.skipForwardBriefly()
                }
            }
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
        stateLock.withLock {
            state.outputRouteName = name
            state.isExternalDAC = isDAC
            if isDAC && state.samplingRateKHz == nil {
                state.samplingRateKHz = session.sampleRate / 1000.0
            }
        }
        emitState()
    }

    private func observeRouteChanges() {
        NotificationCenter.default.addObserver(forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main) { [weak self] _ in
            self?.updateRouteInfo()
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
    }

    private func configureRemoteCommands() {
        let cc = MPRemoteCommandCenter.shared()
        cc.playCommand.addTarget { [weak self] _ in self?.resume(); return .success }
        cc.pauseCommand.addTarget { [weak self] _ in self?.pause(); return .success }
        cc.togglePlayPauseCommand.addTarget { [weak self] _ in
            guard let self else { return .commandFailed }
            let playing = self.stateLock.withLock { self.state.isPlaying }
            if playing { self.pause() } else { self.resume() }
            return .success
        }
        cc.changePlaybackPositionCommand.addTarget { [weak self] evt in
            guard let self, let pos = evt as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            self.seek(toMs: Int64(pos.positionTime * 1000))
            return .success
        }
    }

    private func ensureEngineRunning() throws {
        if !audioEngine.isRunning {
            try AVAudioSession.sharedInstance().setActive(true)
            try audioEngine.start()
        }
    }

    public func play(track: PlayableTrack, streamURL: URL, headers: [String: String], startMs: Int64 = 0) async throws {
        crossfadeTask?.cancel()
        stateLock.withLock {
            state.current = track
            state.isBuffering = true
            state.error = nil
            state.isCrossfading = false
            state.deckBlendTelemetry = .idle
            isCrossfadingNow = false
            preparedNextForTrackId = nil
        }
        emitState()

        let localURL = try await resolveLocalPlayableURL(streamURL: streamURL, headers: headers, trackId: track.id)
        let audioFile = try AVAudioFile(forReading: localURL)
        let sampleRate = audioFile.processingFormat.sampleRate
        let durationMs = Int64(Double(audioFile.length) / max(1, sampleRate) * 1000.0)
        let startFrame = max(0, min(audioFile.length, AVAudioFramePosition(Double(startMs) / 1000.0 * sampleRate)))

        try ensureEngineRunning()
        let isA = stateLock.withLock { activeDeckIsA }
        let activeNode = isA ? deckA : deckB
        let otherNode = isA ? deckB : deckA
        let activeMixer = isA ? mixerA : mixerB
        let otherMixer = isA ? mixerB : mixerA

        activeNode.stop(); otherNode.stop()
        activeMixer.outputVolume = 1.0
        otherMixer.outputVolume = 0.0

        let remaining = AVAudioFrameCount(max(0, audioFile.length - startFrame))
        if remaining > 0 {
            activeNode.scheduleSegment(audioFile, startingFrame: startFrame, frameCount: remaining, at: nil, completionCallbackType: .dataPlayedBack) { [weak self] _ in
                self?.handleNaturalDeckCompletion(deckIsA: isA)
            }
        }
        activeNode.play()
        skipSilence.reset()

        let fmt = audioFile.fileFormat
        let bitDepth = fmt.settings[AVLinearPCMBitDepthKey] as? Int
        let isLossless = localURL.pathExtension.lowercased() == "flac" || localURL.pathExtension.lowercased() == "alac" || localURL.pathExtension.lowercased() == "wav"
        stateLock.withLock {
            if isA { fileA = audioFile; trackA = track; seekOffsetFramesA = startFrame; deckStartSampleTimeA = activeNode.lastRenderTime?.sampleTime ?? 0 }
            else { fileB = audioFile; trackB = track; seekOffsetFramesB = startFrame; deckStartSampleTimeB = activeNode.lastRenderTime?.sampleTime ?? 0 }
            state.current = track
            state.isBuffering = false
            state.isPlaying = true
            state.positionMs = startMs
            state.durationMs = durationMs > 0 ? durationMs : (track.durationMs ?? 0)
            state.samplingRateKHz = sampleRate / 1000.0
            state.bitDepth = bitDepth ?? (isLossless ? 16 : nil)
            state.isLossless = isLossless
            state.audioCodec = localURL.pathExtension.isEmpty ? "aac" : localURL.pathExtension.lowercased()
        }
        haptics.setPlaybackActive(true)
        emitState()
        updateNowPlayingInfo()
        startTicker()
    }

    public func queueNext(track: PlayableTrack, streamURL: URL, headers: [String: String]) async {
        guard let localURL = try? await resolveLocalPlayableURL(streamURL: streamURL, headers: headers, trackId: track.id),
              let nextFile = try? AVAudioFile(forReading: localURL) else { return }
        stateLock.withLock {
            if activeDeckIsA { fileB = nextFile; trackB = track; seekOffsetFramesB = 0 }
            else { fileA = nextFile; trackA = track; seekOffsetFramesA = 0 }
            preparedNextForTrackId = track.id
        }
    }

    public func pause() {
        let isA = stateLock.withLock { activeDeckIsA }
        (isA ? deckA : deckB).pause()
        if isCrossfadingNow { (isA ? deckB : deckA).pause() }
        stateLock.withLock { state.isPlaying = false }
        haptics.setPlaybackActive(false)
        emitState()
        updateNowPlayingInfo()
    }

    public func resume() {
        do { try ensureEngineRunning() } catch { return }
        let isA = stateLock.withLock { activeDeckIsA }
        (isA ? deckA : deckB).play()
        if isCrossfadingNow { (isA ? deckB : deckA).play() }
        stateLock.withLock { state.isPlaying = true }
        haptics.setPlaybackActive(true)
        emitState()
        updateNowPlayingInfo()
    }

    public func seek(toMs: Int64) {
        let snapshot = stateLock.withLock { (activeDeckIsA, activeDeckIsA ? fileA : fileB, state.isPlaying) }
        guard let file = snapshot.1 else { return }
        let sr = file.processingFormat.sampleRate
        let clampedMs = max(0, toMs)
        let targetFrame = max(0, min(file.length, AVAudioFramePosition(Double(clampedMs) / 1000.0 * sr)))
        let remaining = AVAudioFrameCount(max(0, file.length - targetFrame))
        let node = snapshot.0 ? deckA : deckB
        node.stop()
        if remaining > 0 {
            node.scheduleSegment(file, startingFrame: targetFrame, frameCount: remaining, at: nil, completionCallbackType: .dataPlayedBack) { [weak self] _ in
                self?.handleNaturalDeckCompletion(deckIsA: snapshot.0)
            }
        }
        stateLock.withLock {
            if snapshot.0 { seekOffsetFramesA = targetFrame; deckStartSampleTimeA = node.lastRenderTime?.sampleTime ?? 0 }
            else { seekOffsetFramesB = targetFrame; deckStartSampleTimeB = node.lastRenderTime?.sampleTime ?? 0 }
            state.positionMs = clampedMs
        }
        if snapshot.2 { node.play() }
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
        emitState()
    }

    public func setSpeedAndPitch(speed: Float, pitchSemitones: Float) {
        let s = min(2.0, max(0.5, speed))
        let p = min(12.0, max(-12.0, pitchSemitones))
        timePitch.rate = s
        timePitch.pitch = p * 100.0
        stateLock.withLock { state.speed = s; state.pitchSemitones = p }
        emitState()
    }

    public func applyEqualizer(_ settings: EqualizerSettings) {
        eqNode.bypass = !settings.enabled
        eqPreampDb = settings.enabled ? settings.preampDb : 0
        for (i, gain) in settings.gainsDb.prefix(15).enumerated() {
            eqNode.bands[i].gain = min(12, max(-12, gain))
        }
        applyLoudnessGain()
    }

    public func setReplayGain(trackGainDb: Float, enabled: Bool) {
        replayGainDb = trackGainDb; replayGainEnabled = enabled
        applyLoudnessGain()
    }

    private func applyLoudnessGain() {
        loudnessMixer.outputVolume = LoudnessNormalizer.linearGain(trackGainDb: replayGainDb, preampDb: eqPreampDb, enabled: replayGainEnabled)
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
        crossfadeTask?.cancel(); tickerTask?.cancel()
        deckA.stop(); deckB.stop()
        haptics.setPlaybackActive(false)
        stateLock.withLock { state.isPlaying = false; state.positionMs = 0; state.isCrossfading = false; state.deckBlendTelemetry = .idle }
        emitState()
    }

    private func handleNaturalDeckCompletion(deckIsA: Bool) {
        let shouldFire = stateLock.withLock { deckIsA == activeDeckIsA && !isCrossfadingNow }
        if shouldFire { onTrackFinished?() }
    }

    private func beginCrossfadeIfReady() {
        let cfg = stateLock.withLock { (automixEnabled, crossfadeSeconds, mixShape, activeDeckIsA, activeDeckIsA ? fileB : fileA, activeDeckIsA ? trackB : trackA, isCrossfadingNow) }
        guard cfg.0, cfg.1 > 0.5, !cfg.6, let nextFile = cfg.4, let nextTrack = cfg.5 else { return }
        let outgoingIsA = cfg.3
        let outMixer = outgoingIsA ? mixerA : mixerB
        let inMixer = outgoingIsA ? mixerB : mixerA
        let inNode = outgoingIsA ? deckB : deckA
        let duration = cfg.1
        let shape = cfg.2

        stateLock.withLock { isCrossfadingNow = true; state.isCrossfading = true }
        inNode.stop()
        inNode.scheduleSegment(nextFile, startingFrame: 0, frameCount: AVAudioFrameCount(nextFile.length), at: nil, completionCallbackType: .dataPlayedBack) { [weak self] _ in
            self?.handleNaturalDeckCompletion(deckIsA: !outgoingIsA)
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
                try? await Task.sleep(for: .milliseconds(Int((duration * 1000) / Double(steps))))
            }
            guard let self else { return }
            (outgoingIsA ? self.deckA : self.deckB).stop()
            outMixer.outputVolume = 0; inMixer.outputVolume = 1
            self.stateLock.withLock {
                self.activeDeckIsA = !outgoingIsA
                self.isCrossfadingNow = false
                self.state.isCrossfading = false
                self.state.deckBlendTelemetry = .idle
                self.state.current = nextTrack
                self.state.durationMs = Int64(Double(nextFile.length) / max(1, nextFile.processingFormat.sampleRate) * 1000.0)
            }
            self.emitState()
            self.updateNowPlayingInfo()
        }
    }

    private func startTicker() {
        tickerTask?.cancel()
        tickerTask = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(120))
                guard let self else { return }
                let snap = self.stateLock.withLock { (self.state.isPlaying, self.activeDeckIsA, self.activeDeckIsA ? self.fileA : self.fileB, self.activeDeckIsA ? self.seekOffsetFramesA : self.seekOffsetFramesB, self.state.durationMs, self.crossfadeSeconds, self.automixEnabled, self.preparedNextForTrackId != nil) }
                guard snap.0, let file = snap.2 else { continue }
                let node = snap.1 ? self.deckA : self.deckB
                if let nodeTime = node.lastRenderTime, let playerTime = node.playerTime(forNodeTime: nodeTime) {
                    let sr = max(1, file.processingFormat.sampleRate)
                    let posMs = Int64(Double(snap.3 + playerTime.sampleTime) / sr * 1000.0)
                    let clamped = min(max(0, posMs), max(snap.4, posMs))
                    self.stateLock.withLock { self.state.positionMs = clamped }
                    self.onPositionTick?(clamped, snap.4)
                    if snap.6 && snap.7 && snap.4 > 0 && Double(snap.4 - clamped) <= snap.5 * 1000.0 {
                        self.beginCrossfadeIfReady()
                    }
                }
            }
        }
    }

    private func resolveLocalPlayableURL(streamURL: URL, headers: [String: String], trackId: String) async throws -> URL {
        if streamURL.isFileURL { return streamURL }
        let tempDir = FileManager.default.temporaryDirectory.appendingPathComponent("LastWaveStreamCache", isDirectory: true)
        try? FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        let ext = streamURL.pathExtension.isEmpty ? "m4a" : streamURL.pathExtension
        let fileURL = tempDir.appendingPathComponent("\(HTTPClient.sha1Hex(trackId).prefix(16)).\(ext)")
        if FileManager.default.fileExists(atPath: fileURL.path) { return fileURL }
        FileManager.default.createFile(atPath: fileURL.path, contents: nil)
        let handle = try FileHandle(forWritingTo: fileURL)
        defer { try? handle.close() }
        var offset: Int64 = 0
        let chunk = HTTPClient.youTubeRangeBytes
        while true {
            let (data, total) = try await http.fetchRange(url: streamURL, start: offset, end: offset + chunk - 1, headers: headers)
            if data.isEmpty { break }
            try handle.write(contentsOf: data)
            offset += Int64(data.count)
            if data.count < Int(chunk) || (total != nil && offset >= total!) { break }
            if offset > 80 * 1024 * 1024 { break } // safety cap
        }
        stateLock.withLock {
            activeTempFiles.append(fileURL)
            if activeTempFiles.count > 8 { try? FileManager.default.removeItem(at: activeTempFiles.removeFirst()) }
        }
        return fileURL
    }

    private func emitState() {
        let copy = stateLock.withLock { state }
        onStateChange?(copy)
    }

    private func updateNowPlayingInfo() {
        let s = stateLock.withLock { state }
        guard let track = s.current else { return }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: track.title,
            MPMediaItemPropertyArtist: track.artist,
            MPMediaItemPropertyAlbumTitle: track.album ?? "",
            MPMediaItemPropertyPlaybackDuration: Double(s.durationMs) / 1000.0,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: Double(s.positionMs) / 1000.0,
            MPNowPlayingInfoPropertyPlaybackRate: s.isPlaying ? Double(s.speed) : 0.0,
        ]
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
        info.removeAll()
    }
}
