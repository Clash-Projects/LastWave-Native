import Accelerate
import AudioToolbox
import CoreHaptics
import Foundation
import UIKit

@MainActor
private enum LiveContainerTapticFallback {
    private static let heavy = UIImpactFeedbackGenerator(style: .heavy)
    private static let rigid = UIImpactFeedbackGenerator(style: .rigid)
    private static let medium = UIImpactFeedbackGenerator(style: .medium)
    private static var lastFireTime: TimeInterval = 0

    static func prepare() {
        heavy.prepare()
        rigid.prepare()
        medium.prepare()
    }

    static func pulseKick(strength: Float, isSharp: Bool) {
        let now = ProcessInfo.processInfo.systemUptime
        guard now - lastFireTime >= 0.088 else { return }
        lastFireTime = now
        let intensity = CGFloat(max(0.60, min(1.0, strength)))
        if isSharp {
            rigid.impactOccurred(intensity: intensity)
            rigid.prepare()
        } else {
            heavy.impactOccurred(intensity: intensity)
            heavy.prepare()
        }
        // Silent Taptic Engine "Pop" (1520) passes through LiveContainer even if CHHapticEngine fails.
        AudioServicesPlaySystemSound(1520)
    }

    static func pulseAccent(strength: Float, isHigh: Bool) {
        let now = ProcessInfo.processInfo.systemUptime
        guard now - lastFireTime >= 0.105 else { return }
        lastFireTime = now
        let intensity = CGFloat(max(0.45, min(0.95, strength)))
        if isHigh {
            rigid.impactOccurred(intensity: intensity * 0.85)
            rigid.prepare()
        } else {
            medium.impactOccurred(intensity: intensity)
            medium.prepare()
        }
        AudioServicesPlaySystemSound(1519)
    }

    static func playPreviewGroove(scale: Float) {
        let kick = max(0.70, min(1.0, scale))
        let tick = max(0.55, min(0.95, 0.82 * scale))
        heavy.impactOccurred(intensity: CGFloat(kick))
        AudioServicesPlaySystemSound(1520)
        heavy.prepare()
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(165))
            rigid.impactOccurred(intensity: CGFloat(tick))
            AudioServicesPlaySystemSound(1519)
            rigid.prepare()
            try? await Task.sleep(for: .milliseconds(130))
            medium.impactOccurred(intensity: CGFloat(kick * 0.9))
            medium.prepare()
            try? await Task.sleep(for: .milliseconds(110))
            heavy.impactOccurred(intensity: CGFloat(kick))
            AudioServicesPlaySystemSound(1520)
            heavy.prepare()
        }
    }
}

/// CoreHaptics + Accelerate/vDSP 3-band FFT analyzer (sub-bass kick, vocal/mid body, crisp hi-hat/snare)
/// with automatic LiveContainer-safe Taptic Fallback (`UIImpactFeedbackGenerator` + `AudioServicesPlaySystemSound`).
public final class MusicHapticsEngine: MusicHapticsControlling, @unchecked Sendable {
    public static let shared = MusicHapticsEngine()

    private let lock = NSLock()
    private let workQueue = DispatchQueue(label: "com.lastwave.ios.haptics", qos: .userInteractive)
    private var engine: CHHapticEngine?
    private var engineStarted = false
    private var config = MusicHapticsConfig()
    private var isPlaying = false
    private var isProcessingPCM = false
    private var coreHapticsFailed = false
    private var coreHapticsStartFailures = 0
    private var recentEngineStops: [TimeInterval] = []

    // 3-band envelope / onset detection state
    private var fastBassEnv: Float = 0
    private var slowBassEnv: Float = 0.01
    private var fastVocalEnv: Float = 0
    private var slowVocalEnv: Float = 0.01
    private var fastHighEnv: Float = 0
    private var slowHighEnv: Float = 0.006
    private var bassPeak: Float = 0.05
    private var vocalPeak: Float = 0.05
    private var highPeak: Float = 0.03
    private var lastTriggerTime: TimeInterval = 0
    private var lastKickTime: TimeInterval = 0
    private var lastHighTime: TimeInterval = 0
    private var lastWasKick = false
    private let minPulseSpacingSec: TimeInterval = 0.068
    private let bassCooldownSec: TimeInterval = 0.090
    private let highCooldownSec: TimeInterval = 0.100

    // Reusable FFT setup (eager init so deinit never lazily allocates)
    private let fftSize = 1024
    private let fftSetup: FFTSetup?
    private let window: [Float]
    private let fftLock = NSLock()
    private var monoBuf: [Float] = Array(repeating: 0, count: 1024)
    private var realBufStorage: [Float] = Array(repeating: 0, count: 512)
    private var imagBufStorage: [Float] = Array(repeating: 0, count: 512)
    private var magBuf: [Float] = Array(repeating: 0, count: 512)
    private var barsBuf: [Float] = Array(repeating: 0, count: 24)

    public var onRhythmLevels: (@Sendable (Float, Float) -> Void)?
    public var onSpectrumLevels: (@Sendable ([Float]) -> Void)?
    private var smoothedSpectrum: [Float] = Array(repeating: 0, count: 24)
    private var lastSpectrumEmitTime: TimeInterval = 0
    private var highRefreshSpectrum: Bool = false

    public func setHighRefreshEnabled(_ enabled: Bool) {
        lock.withLock { highRefreshSpectrum = enabled }
    }

    public init() {
        self.fftSetup = vDSP_create_fftsetup(vDSP_Length(log2(Float(1024))), FFTRadix(kFFTRadix2))
        var w = [Float](repeating: 0, count: 1024)
        vDSP_hann_window(&w, vDSP_Length(1024), Int32(vDSP_HANN_NORM))
        self.window = w
        NotificationCenter.default.addObserver(forName: .NSProcessInfoPowerStateDidChange, object: nil, queue: nil) { [weak self] _ in
            guard let self else { return }
            self.workQueue.async { [weak self] in self?.reconcileEngine() }
        }
    }

    deinit {
        if let setup = fftSetup { vDSP_destroy_fftsetup(setup) }
    }

    public var activeBackendLabel: String {
        let (cfg, failed) = lock.withLock { (config, coreHapticsFailed) }
        switch cfg.backend {
        case .tapticFallback:
            return "Taptic Fallback (LiveContainer)"
        case .coreHaptics:
            return CHHapticEngine.capabilitiesForHardware().supportsHaptics && !failed
                ? "CoreHaptics" : "CoreHaptics Unavailable"
        case .auto:
            if !CHHapticEngine.capabilitiesForHardware().supportsHaptics {
                return "Taptic Fallback (No CoreHaptics)"
            }
            return failed ? "Taptic Fallback (Auto-switched)" : "CoreHaptics (Auto)"
        }
    }

    public func updateConfig(_ config: MusicHapticsConfig) {
        lock.withLock {
            let backendChanged = self.config.backend != config.backend
            self.config = config
            if backendChanged {
                self.coreHapticsFailed = false
                self.coreHapticsStartFailures = 0
                self.recentEngineStops.removeAll()
            }
        }
        workQueue.async { [weak self] in self?.reconcileEngine() }
    }

    public func setPlaybackActive(_ isPlaying: Bool) {
        lock.withLock { self.isPlaying = isPlaying }
        workQueue.async { [weak self] in self?.reconcileEngine() }
    }

    /// Re-warms CoreHaptics when returning to the foreground during active playback.
    public func prepareIfNeeded() {
        workQueue.async { [weak self] in self?.reconcileEngine() }
    }

    /// Non-blocking PCM enqueue for real-time audio render taps; drops frames when busy.
    public func enqueuePCMBuffer(samples: [Float], sampleRate: Double, channelCount: Int) {
        let shouldAccept = lock.withLock { () -> Bool in
            if isProcessingPCM { return false }
            isProcessingPCM = true
            return true
        }
        guard shouldAccept else { return }
        workQueue.async { [weak self] in
            guard let self else { return }
            defer { self.lock.withLock { self.isProcessingPCM = false } }
            self.processPCMBuffer(samples: samples, sampleRate: sampleRate, channelCount: channelCount)
        }
    }

    /// Plays a short 3-beat groove preview (kick thump, crisp snare tick, double-kick finish).
    public func triggerPreviewPulse() {
        workQueue.async { [weak self] in
            guard let self else { return }
            let (cfg, scale) = self.lock.withLock { (self.config, self.config.intensity.amplitudeScale) }
            if self.shouldUseTapticFallback(for: cfg) {
                Task { @MainActor in LiveContainerTapticFallback.playPreviewGroove(scale: scale) }
                return
            }
            self.ensureEngineStarted()
            guard !self.shouldUseTapticFallback(for: cfg), let engine = self.engine else {
                Task { @MainActor in LiveContainerTapticFallback.playPreviewGroove(scale: scale) }
                return
            }
            let kickStrong = max(0.56, min(1.0, 1.0 * scale))
            let tickStrong = max(0.42, min(0.95, 0.78 * scale))
            let events: [CHHapticEvent] = [
                // Beat 1: crisp attack + warm sub-bass body
                CHHapticEvent(
                    eventType: .hapticTransient,
                    parameters: [
                        CHHapticEventParameter(parameterID: .hapticIntensity, value: kickStrong),
                        CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.78),
                    ],
                    relativeTime: 0.0
                ),
                CHHapticEvent(
                    eventType: .hapticContinuous,
                    parameters: [
                        CHHapticEventParameter(parameterID: .hapticIntensity, value: kickStrong * 0.85),
                        CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.22),
                    ],
                    relativeTime: 0.008,
                    duration: 0.072
                ),
                // Crisp hi-hat/snare snap
                CHHapticEvent(
                    eventType: .hapticTransient,
                    parameters: [
                        CHHapticEventParameter(parameterID: .hapticIntensity, value: tickStrong),
                        CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.92),
                    ],
                    relativeTime: 0.165
                ),
                // Double-kick finish
                CHHapticEvent(
                    eventType: .hapticTransient,
                    parameters: [
                        CHHapticEventParameter(parameterID: .hapticIntensity, value: kickStrong * 0.88),
                        CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.66),
                    ],
                    relativeTime: 0.295
                ),
                CHHapticEvent(
                    eventType: .hapticTransient,
                    parameters: [
                        CHHapticEventParameter(parameterID: .hapticIntensity, value: kickStrong),
                        CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.85),
                    ],
                    relativeTime: 0.405
                ),
                CHHapticEvent(
                    eventType: .hapticContinuous,
                    parameters: [
                        CHHapticEventParameter(parameterID: .hapticIntensity, value: kickStrong * 0.82),
                        CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.18),
                    ],
                    relativeTime: 0.413,
                    duration: 0.088
                ),
            ]
            guard let pattern = try? CHHapticPattern(events: events, parameters: []),
                  let player = try? engine.makePlayer(with: pattern) else {
                Task { @MainActor in LiveContainerTapticFallback.playPreviewGroove(scale: scale) }
                return
            }
            do {
                try player.start(atTime: 0)
            } catch {
                self.markCoreHapticsFailure()
                Task { @MainActor in LiveContainerTapticFallback.playPreviewGroove(scale: scale) }
            }
        }
    }

    public func stop() {
        workQueue.async { [weak self] in
            self?.engineStarted = false
            self?.engine?.stop(completionHandler: nil)
            self?.engine = nil
        }
    }

    public func processPCMBuffer(samples: [Float], sampleRate: Double, channelCount: Int) {
        guard samples.count >= fftSize, sampleRate >= 8000 else { return }
        let (active, cfg) = lock.withLock { (self.isPlaying && self.config.enabled, self.config) }
        if cfg.pauseOnLowPowerMode && ProcessInfo.processInfo.isLowPowerModeEnabled { return }

        // Extract mono frame window and compute Hann + vDSP radix-2 FFT using pre-allocated scratch buffers.
        fftLock.lock()
        defer { fftLock.unlock() }
        if channelCount > 1 {
            for i in 0..<fftSize {
                var sum: Float = 0
                let base = i * channelCount
                if base + channelCount <= samples.count {
                    for c in 0..<channelCount { sum += samples[base + c] }
                    monoBuf[i] = sum / Float(channelCount)
                } else {
                    monoBuf[i] = 0
                }
            }
        } else {
            for i in 0..<fftSize { monoBuf[i] = samples[i] }
        }

        vDSP_vmul(monoBuf, 1, window, 1, &monoBuf, 1, vDSP_Length(fftSize))
        let halfFFT = fftSize / 2
        realBufStorage.withUnsafeMutableBufferPointer { rBuf in
            imagBufStorage.withUnsafeMutableBufferPointer { iBuf in
                guard let realPtr = rBuf.baseAddress, let imagPtr = iBuf.baseAddress else { return }
                var split = DSPSplitComplex(realp: realPtr, imagp: imagPtr)
                monoBuf.withUnsafeBytes { raw in
                    raw.bindMemory(to: DSPComplex.self).baseAddress.map { ptr in
                        vDSP_ctoz(ptr, 2, &split, 1, vDSP_Length(halfFFT))
                    }
                }
                if let setup = fftSetup {
                    vDSP_fft_zrip(setup, &split, 1, vDSP_Length(log2(Float(fftSize))), FFTDirection(FFT_FORWARD))
                    vDSP_zvmags(&split, 1, &magBuf, 1, vDSP_Length(halfFFT))
                }
            }
        }

        let binHz = Float(sampleRate) / Float(fftSize)
        let maxBin = max(1, magBuf.count - 1)
        let bassStart = min(maxBin, max(1, Int(28 / binHz)))
        let bassEnd = min(maxBin, max(bassStart + 1, Int(165 / binHz)))
        let vocalStart = min(maxBin, max(bassEnd + 1, Int(260 / binHz)))
        let vocalEnd = min(maxBin, max(vocalStart, Int(2400 / binHz)))
        let highStart = min(maxBin, max(vocalEnd + 1, Int(2400 / binHz)))
        let highEnd = min(maxBin, max(highStart, Int(8500 / binHz)))

        var bassEnergy: Float = 0
        var vocalEnergy: Float = 0
        var highEnergy: Float = 0

        if bassStart <= bassEnd {
            for i in bassStart...bassEnd { bassEnergy += magBuf[i] }
            bassEnergy = sqrt(bassEnergy / Float(bassEnd - bassStart + 1)) / Float(fftSize)
        }
        if vocalStart <= vocalEnd {
            for i in vocalStart...vocalEnd { vocalEnergy += magBuf[i] }
            vocalEnergy = sqrt(vocalEnergy / Float(vocalEnd - vocalStart + 1)) / Float(fftSize)
        }
        if highStart <= highEnd {
            for i in highStart...highEnd { highEnergy += magBuf[i] }
            highEnergy = sqrt(highEnergy / Float(highEnd - highStart + 1)) / Float(fftSize)
        }

        enum PulseKind: Sendable { case none, kick, vocal, crispHigh }

        let rhythm = lock.withLock { () -> (bass: Float, overall: Float, kind: PulseKind, drive: Float, sharp: Bool) in
            fastBassEnv = bassEnergy > fastBassEnv ? (fastBassEnv * 0.42 + bassEnergy * 0.58) : (fastBassEnv * 0.85 + bassEnergy * 0.15)
            slowBassEnv = slowBassEnv * 0.96 + bassEnergy * 0.04
            fastVocalEnv = vocalEnergy > fastVocalEnv ? (fastVocalEnv * 0.48 + vocalEnergy * 0.52) : (fastVocalEnv * 0.88 + vocalEnergy * 0.12)
            slowVocalEnv = slowVocalEnv * 0.95 + vocalEnergy * 0.05
            fastHighEnv = highEnergy > fastHighEnv ? (fastHighEnv * 0.35 + highEnergy * 0.65) : (fastHighEnv * 0.82 + highEnergy * 0.18)
            slowHighEnv = slowHighEnv * 0.94 + highEnergy * 0.06

            bassPeak = max(fastBassEnv, max(bassPeak * 0.994, 0.006))
            vocalPeak = max(fastVocalEnv, max(vocalPeak * 0.994, 0.006))
            highPeak = max(fastHighEnv, max(highPeak * 0.993, 0.004))

            let normBass = min(1, max(0, fastBassEnv / bassPeak))
            let normVocal = min(1, max(0, fastVocalEnv / vocalPeak))
            let normHigh = min(1, max(0, fastHighEnv / highPeak))

            let bassRatio = fastBassEnv / max(slowBassEnv, 0.003)
            let vocalRatio = fastVocalEnv / max(slowVocalEnv, 0.003)
            let highRatio = fastHighEnv / max(slowHighEnv, 0.0025)

            let now = ProcessInfo.processInfo.systemUptime
            let isKick = (now - lastKickTime >= bassCooldownSec) && fastBassEnv > 0.0045 && bassRatio > 1.18 && normBass > 0.34
            let isAccent = fastVocalEnv > 0.004 && vocalRatio > 1.20 && normVocal > 0.36
            let isCrispHigh = (now - lastHighTime >= highCooldownSec) && fastHighEnv > 0.003 && highRatio > 1.38 && normHigh > 0.42

            var drive: Float = 0
            var kind: PulseKind = .none
            var sharp = false

            if isKick || isAccent || isCrispHigh {
                let preempts = isKick && !lastWasKick
                if preempts || (now - lastTriggerTime >= minPulseSpacingSec) {
                    switch cfg.mode {
                    case .bassAndBeats:
                        if isKick {
                            drive = max(powf(normBass, 0.72), 0.72); kind = .kick; sharp = bassRatio > 1.38
                        }
                    case .vocalsOnly:
                        if !isKick && isAccent {
                            drive = max(powf(normVocal, 0.75), 0.58); kind = .vocal; sharp = vocalRatio > 1.32
                        }
                    case .wholeSong:
                        if isKick {
                            drive = max(powf(normBass, 0.72), 0.72); kind = .kick; sharp = bassRatio > 1.38
                        } else if isAccent {
                            drive = max(powf(normVocal, 0.78) * 0.92, 0.54); kind = .vocal; sharp = vocalRatio > 1.32
                        } else if isCrispHigh {
                            drive = min(0.86, max(0.45, normHigh * 0.88)); kind = .crispHigh; sharp = true
                        }
                    }
                    if kind != .none && drive >= 0.08 {
                        lastTriggerTime = now
                        lastWasKick = (kind == .kick)
                        if kind == .kick { lastKickTime = now }
                        if kind == .crispHigh { lastHighTime = now }
                    }
                }
            }
            return (normBass, max(normBass, max(normVocal * 0.82, normHigh * 0.55)), kind, drive, sharp)
        }

        onRhythmLevels?(rhythm.bass, rhythm.overall)
        if let spectrumCB = onSpectrumLevels {
            let nowSpec = ProcessInfo.processInfo.systemUptime
            let shouldEmitSpec = lock.withLock { () -> Bool in
                let minStep = (highRefreshSpectrum && !ProcessInfo.processInfo.isLowPowerModeEnabled) ? 0.018 : 0.045
                if nowSpec - lastSpectrumEmitTime < minStep { return false }
                lastSpectrumEmitTime = nowSpec
                return true
            }
            if shouldEmitSpec {
                let minHz: Float = 36
                let maxHz: Float = min(14_000, Float(sampleRate) * 0.45)
                let bandCount = 24
                let logRatio = log(maxHz / minHz)
                for b in 0..<bandCount {
                    let f0 = minHz * exp(logRatio * Float(b) / Float(bandCount))
                    let f1 = minHz * exp(logRatio * Float(b + 1) / Float(bandCount))
                    let i0 = min(maxBin, max(1, Int(f0 / binHz)))
                    let i1 = min(maxBin, max(i0, Int(f1 / binHz)))
                    var sum: Float = 0
                    for idx in i0...i1 { sum += magBuf[idx] }
                    let rms = sqrt(sum / Float(max(1, i1 - i0 + 1))) / Float(fftSize)
                    barsBuf[b] = min(1.0, max(0.0, powf(rms * 26.0, 0.58)))
                }
                let smoothed: [Float] = lock.withLock {
                    for b in 0..<bandCount {
                        let prev = smoothedSpectrum[b]
                        let cur = barsBuf[b]
                        smoothedSpectrum[b] = cur > prev ? (prev * 0.35 + cur * 0.65) : (prev * 0.72 + cur * 0.28)
                    }
                    return smoothedSpectrum
                }
                spectrumCB(smoothed)
            }
        }
        guard active, rhythm.kind != .none else { return }
        let scaled = min(1.0, rhythm.drive * cfg.intensity.amplitudeScale)
        let kind = rhythm.kind
        let isSharp = rhythm.sharp
        workQueue.async { [weak self] in
            guard let self else { return }
            let latestCfg = self.lock.withLock { self.config }
            if self.shouldUseTapticFallback(for: latestCfg) {
                Task { @MainActor in
                    switch kind {
                    case .kick: LiveContainerTapticFallback.pulseKick(strength: scaled, isSharp: isSharp)
                    case .vocal: LiveContainerTapticFallback.pulseAccent(strength: scaled, isHigh: false)
                    case .crispHigh: LiveContainerTapticFallback.pulseAccent(strength: scaled, isHigh: true)
                    case .none: break
                    }
                }
                return
            }
            self.ensureEngineStarted()
            if self.shouldUseTapticFallback(for: latestCfg) || !self.engineStarted {
                Task { @MainActor in
                    switch kind {
                    case .kick: LiveContainerTapticFallback.pulseKick(strength: scaled, isSharp: isSharp)
                    case .vocal: LiveContainerTapticFallback.pulseAccent(strength: scaled, isHigh: false)
                    case .crispHigh: LiveContainerTapticFallback.pulseAccent(strength: scaled, isHigh: true)
                    case .none: break
                    }
                }
                return
            }
            switch kind {
            case .kick: self.playKickPulse(strength: scaled, isSharp: isSharp)
            case .vocal: self.playVocalPulse(strength: scaled, isSharp: isSharp)
            case .crispHigh: self.playCrispTick(strength: scaled)
            case .none: break
            }
        }
    }

    private func shouldUseTapticFallback(for cfg: MusicHapticsConfig) -> Bool {
        switch cfg.backend {
        case .tapticFallback:
            return true
        case .coreHaptics:
            return !CHHapticEngine.capabilitiesForHardware().supportsHaptics
        case .auto:
            if !CHHapticEngine.capabilitiesForHardware().supportsHaptics { return true }
            return lock.withLock { coreHapticsFailed }
        }
    }

    private func markCoreHapticsFailure() {
        let flipped = lock.withLock { () -> Bool in
            coreHapticsStartFailures += 1
            if config.backend == .auto && !coreHapticsFailed {
                coreHapticsFailed = true
                return true
            }
            return false
        }
        if flipped {
            DiagnosticsLog.shared.record(.haptics, .warn, "CoreHaptics failed; auto-switched to Taptic Fallback (LiveContainer-safe)")
        }
    }

    private func recordEngineStop() {
        let now = ProcessInfo.processInfo.systemUptime
        let shouldFlip: Bool = lock.withLock {
            recentEngineStops.removeAll { now - $0 > 4.0 }
            recentEngineStops.append(now)
            if config.backend == .auto && recentEngineStops.count >= 2 {
                coreHapticsFailed = true
                return true
            }
            return false
        }
        if shouldFlip {
            DiagnosticsLog.shared.record(.haptics, .warn, "CoreHaptics stopped repeatedly; switched to Taptic Fallback")
            Task { @MainActor in LiveContainerTapticFallback.prepare() }
        }
    }

    private func reconcileEngine() {
        let (shouldRun, pauseLPM, cfg) = lock.withLock { (isPlaying && config.enabled, config.pauseOnLowPowerMode, config) }
        if !shouldRun || (pauseLPM && ProcessInfo.processInfo.isLowPowerModeEnabled) {
            if engineStarted {
                engineStarted = false
                engine?.stop(completionHandler: nil)
            }
            return
        }
        if shouldUseTapticFallback(for: cfg) {
            if engineStarted {
                engineStarted = false
                engine?.stop(completionHandler: nil)
            }
            Task { @MainActor in LiveContainerTapticFallback.prepare() }
        } else {
            ensureEngineStarted()
        }
    }

    private func ensureEngineStarted() {
        let cfg = lock.withLock { config }
        guard cfg.backend != .tapticFallback, CHHapticEngine.capabilitiesForHardware().supportsHaptics else {
            return
        }
        if engine == nil {
            do {
                let created = try CHHapticEngine()
                // Keep CoreHaptics purely tactile so it never interferes with AVAudioEngine routing.
                created.playsHapticsOnly = true
                // Keep engine warm during active playback so bass drops never suffer wake latency.
                created.isAutoShutdownEnabled = false
                created.stoppedHandler = { [weak self] _ in
                    guard let self else { return }
                    self.workQueue.async { [weak self] in
                        self?.engineStarted = false
                        self?.recordEngineStop()
                    }
                }
                created.resetHandler = { [weak self] in
                    guard let self else { return }
                    self.workQueue.async { [weak self] in
                        guard let self else { return }
                        self.engineStarted = false
                        self.recordEngineStop()
                        self.reconcileEngine()
                    }
                }
                engine = created
            } catch {
                markCoreHapticsFailure()
                return
            }
        }
        guard !engineStarted else { return }
        do {
            try engine?.start()
            engineStarted = true
            lock.withLock { coreHapticsStartFailures = 0 }
        } catch {
            engineStarted = false
            markCoreHapticsFailure()
        }
    }

    /// Layered kick drum: full-strength transient snap + deep resonant sub-bass body.
    private func playKickPulse(strength: Float, isSharp: Bool) {
        guard let engine else { return }
        let clamped = max(0.46, min(1.0, strength))
        let bodyDuration: TimeInterval = isSharp ? 0.096 : 0.078
        let attack = CHHapticEvent(
            eventType: .hapticTransient,
            parameters: [
                CHHapticEventParameter(parameterID: .hapticIntensity, value: min(1.0, clamped * 1.0)),
                CHHapticEventParameter(parameterID: .hapticSharpness, value: isSharp ? 0.94 : 0.78),
            ],
            relativeTime: 0
        )
        let body = CHHapticEvent(
            eventType: .hapticContinuous,
            parameters: [
                CHHapticEventParameter(parameterID: .hapticIntensity, value: min(1.0, clamped * 0.98)),
                CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.14),
            ],
            relativeTime: 0.004,
            duration: bodyDuration
        )
        let decayCurve = CHHapticParameterCurve(
            parameterID: .hapticIntensityControl,
            controlPoints: [
                CHHapticParameterCurve.ControlPoint(relativeTime: 0.0, value: 1.0),
                CHHapticParameterCurve.ControlPoint(relativeTime: 0.022, value: 0.96),
                CHHapticParameterCurve.ControlPoint(relativeTime: 0.052, value: 0.70),
                CHHapticParameterCurve.ControlPoint(relativeTime: 0.004 + bodyDuration, value: 0.12),
            ],
            relativeTime: 0
        )
        guard let pattern = try? CHHapticPattern(events: [attack, body], parameterCurves: [decayCurve]),
              let player = try? engine.makePlayer(with: pattern) else { return }
        do {
            try player.start(atTime: 0)
        } catch {
            engineStarted = false
            markCoreHapticsFailure()
            Task { @MainActor in LiveContainerTapticFallback.pulseKick(strength: clamped, isSharp: isSharp) }
        }
    }

    /// Expressive vocal accent: crisp phrasing transient on strong onsets or fuller warm swell.
    private func playVocalPulse(strength: Float, isSharp: Bool) {
        guard let engine else { return }
        let clamped = max(0.36, min(1.0, strength))
        let events: [CHHapticEvent]
        var curves: [CHHapticParameterCurve] = []
        if isSharp {
            events = [
                CHHapticEvent(
                    eventType: .hapticTransient,
                    parameters: [
                        CHHapticEventParameter(parameterID: .hapticIntensity, value: clamped),
                        CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.78),
                    ],
                    relativeTime: 0
                ),
                CHHapticEvent(
                    eventType: .hapticContinuous,
                    parameters: [
                        CHHapticEventParameter(parameterID: .hapticIntensity, value: clamped * 0.68),
                        CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.28),
                    ],
                    relativeTime: 0.004,
                    duration: 0.044
                ),
            ]
        } else {
            events = [
                CHHapticEvent(
                    eventType: .hapticContinuous,
                    parameters: [
                        CHHapticEventParameter(parameterID: .hapticIntensity, value: clamped * 0.88),
                        CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.26),
                    ],
                    relativeTime: 0,
                    duration: 0.058
                )
            ]
            curves = [
                CHHapticParameterCurve(
                    parameterID: .hapticIntensityControl,
                    controlPoints: [
                        CHHapticParameterCurve.ControlPoint(relativeTime: 0.0, value: 0.50),
                        CHHapticParameterCurve.ControlPoint(relativeTime: 0.018, value: 1.0),
                        CHHapticParameterCurve.ControlPoint(relativeTime: 0.058, value: 0.16),
                    ],
                    relativeTime: 0
                )
            ]
        }
        guard let pattern = try? CHHapticPattern(events: events, parameterCurves: curves),
              let player = try? engine.makePlayer(with: pattern) else { return }
        do {
            try player.start(atTime: 0)
        } catch {
            engineStarted = false
            markCoreHapticsFailure()
            Task { @MainActor in LiveContainerTapticFallback.pulseAccent(strength: clamped, isHigh: false) }
        }
    }

    /// Ultra-crisp hi-hat / snare sparkle tick for Whole Song mode.
    private func playCrispTick(strength: Float) {
        guard let engine else { return }
        let clamped = max(0.32, min(0.88, strength))
        let tick = CHHapticEvent(
            eventType: .hapticTransient,
            parameters: [
                CHHapticEventParameter(parameterID: .hapticIntensity, value: clamped),
                CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.98),
            ],
            relativeTime: 0
        )
        guard let pattern = try? CHHapticPattern(events: [tick], parameters: []),
              let player = try? engine.makePlayer(with: pattern) else { return }
        do {
            try player.start(atTime: 0)
        } catch {
            engineStarted = false
            markCoreHapticsFailure()
            Task { @MainActor in LiveContainerTapticFallback.pulseAccent(strength: clamped, isHigh: true) }
        }
    }

    public static var hardwareSupportsHaptics: Bool {
        CHHapticEngine.capabilitiesForHardware().supportsHaptics
    }
}
