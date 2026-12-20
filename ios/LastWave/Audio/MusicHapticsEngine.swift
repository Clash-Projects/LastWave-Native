import Accelerate
import CoreHaptics
import Foundation

/// CoreHaptics + Accelerate/vDSP FFT bass & vocal analyzer ported from MusicHapticsAnalyzer.kt & MusicHapticsController.kt.
/// Also tracks iOS 18 system Music Haptics preference.
public final class MusicHapticsEngine: MusicHapticsControlling, @unchecked Sendable {
    public static let shared = MusicHapticsEngine()

    private let lock = NSLock()
    private let workQueue = DispatchQueue(label: "com.lastwave.ios.haptics", qos: .userInteractive)
    private var engine: CHHapticEngine?
    private var config = MusicHapticsConfig()
    private var isPlaying = false

    // Envelope / onset detection state
    private var fastBassEnv: Float = 0
    private var slowBassEnv: Float = 0.01
    private var fastVocalEnv: Float = 0
    private var slowVocalEnv: Float = 0.01
    private var bassPeak: Float = 0.05
    private var vocalPeak: Float = 0.05
    private var lastTriggerTime: TimeInterval = 0
    private var lastWasKick = false
    private let minPulseSpacingSec: TimeInterval = 0.090
    private let bassCooldownSec: TimeInterval = 0.110
    private var lastKickTime: TimeInterval = 0

    // Reusable FFT setup (eager init so deinit never lazily allocates)
    private let fftSize = 1024
    private let fftSetup: FFTSetup?
    private let window: [Float]

    public var onRhythmLevels: (@Sendable (Float, Float) -> Void)?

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

    public func updateConfig(_ config: MusicHapticsConfig) {
        lock.withLock { self.config = config }
        workQueue.async { [weak self] in self?.reconcileEngine() }
    }

    public func setPlaybackActive(_ isPlaying: Bool) {
        lock.withLock { self.isPlaying = isPlaying }
        workQueue.async { [weak self] in self?.reconcileEngine() }
    }

    public func triggerPreviewPulse() {
        workQueue.async { [weak self] in
            guard let self else { return }
            self.ensureEngineStarted()
            let intensity = self.lock.withLock { self.config.intensity.amplitudeScale }
            self.playPulse(strength: min(1.0, 0.85 * intensity), isKick: true, isSharp: true)
        }
    }

    public func stop() {
        workQueue.async { [weak self] in
            self?.engine?.stop(completionHandler: nil)
            self?.engine = nil
        }
    }

    public func processPCMBuffer(samples: [Float], sampleRate: Double, channelCount: Int) {
        guard samples.count >= fftSize, sampleRate >= 8000 else { return }
        let (active, cfg) = lock.withLock { (self.isPlaying && self.config.enabled, self.config) }
        if cfg.pauseOnLowPowerMode && ProcessInfo.processInfo.isLowPowerModeEnabled { return }

        // Extract mono frame window and apply Hann window + vDSP radix-2 FFT
        var mono = [Float](repeating: 0, count: fftSize)
        if channelCount > 1 {
            for i in 0..<fftSize {
                var sum: Float = 0
                let base = i * channelCount
                if base + channelCount <= samples.count {
                    for c in 0..<channelCount { sum += samples[base + c] }
                    mono[i] = sum / Float(channelCount)
                }
            }
        } else {
            mono = Array(samples.prefix(fftSize))
        }

        vDSP_vmul(mono, 1, window, 1, &mono, 1, vDSP_Length(fftSize))
        var real = [Float](repeating: 0, count: fftSize / 2)
        var imag = [Float](repeating: 0, count: fftSize / 2)
        var magnitudes = [Float](repeating: 0, count: fftSize / 2)

        real.withUnsafeMutableBufferPointer { realBuf in
            imag.withUnsafeMutableBufferPointer { imagBuf in
                var split = DSPSplitComplex(realp: realBuf.baseAddress!, imagp: imagBuf.baseAddress!)
                mono.withUnsafeBytes { raw in
                    raw.bindMemory(to: DSPComplex.self).baseAddress.map { ptr in
                        vDSP_ctoz(ptr, 2, &split, 1, vDSP_Length(fftSize / 2))
                    }
                }
                if let setup = fftSetup {
                    vDSP_fft_zrip(setup, &split, 1, vDSP_Length(log2(Float(fftSize))), FFTDirection(FFT_FORWARD))
                    vDSP_zvmags(&split, 1, &magnitudes, 1, vDSP_Length(fftSize / 2))
                }
            }
        }

        let binHz = Float(sampleRate) / Float(fftSize)
        let bassStart = max(1, Int(40 / binHz))
        let bassEnd = min(magnitudes.count - 1, max(bassStart + 1, Int(130 / binHz)))
        let vocalStart = max(bassEnd + 1, Int(300 / binHz))
        let vocalEnd = min(magnitudes.count - 1, max(vocalStart + 1, Int(3200 / binHz)))

        var bassEnergy: Float = 0
        var vocalEnergy: Float = 0
        for i in bassStart...bassEnd { bassEnergy += magnitudes[i] }
        bassEnergy = sqrt(bassEnergy / Float(bassEnd - bassStart + 1)) / Float(fftSize)
        for i in vocalStart...vocalEnd { vocalEnergy += magnitudes[i] }
        vocalEnergy = sqrt(vocalEnergy / Float(vocalEnd - vocalStart + 1)) / Float(fftSize)

        let rhythm = lock.withLock { () -> (bass: Float, overall: Float, fireKick: Bool, fireAccent: Bool, drive: Float, sharp: Bool) in
            fastBassEnv = bassEnergy > fastBassEnv ? (fastBassEnv * 0.45 + bassEnergy * 0.55) : (fastBassEnv * 0.85 + bassEnergy * 0.15)
            slowBassEnv = slowBassEnv * 0.96 + bassEnergy * 0.04
            fastVocalEnv = vocalEnergy > fastVocalEnv ? (fastVocalEnv * 0.50 + vocalEnergy * 0.50) : (fastVocalEnv * 0.88 + vocalEnergy * 0.12)
            slowVocalEnv = slowVocalEnv * 0.95 + vocalEnergy * 0.05
            bassPeak = max(fastBassEnv, max(bassPeak * 0.9985, 0.008))
            vocalPeak = max(fastVocalEnv, max(vocalPeak * 0.9985, 0.008))

            let normBass = min(1, max(0, fastBassEnv / bassPeak))
            let normVocal = min(1, max(0, fastVocalEnv / vocalPeak))
            let bassRatio = fastBassEnv / max(slowBassEnv, 0.004)
            let vocalRatio = fastVocalEnv / max(slowVocalEnv, 0.004)
            let now = ProcessInfo.processInfo.systemUptime
            let isKick = (now - lastKickTime >= bassCooldownSec) && fastBassEnv > 0.006 && bassRatio > 1.30 && normBass > 0.45
            let isAccent = fastVocalEnv > 0.005 && vocalRatio > 1.28 && normVocal > 0.45
            var drive: Float = 0
            var fireKick = false
            var fireAccent = false
            if isKick || isAccent {
                let preempts = isKick && !lastWasKick
                if preempts || (now - lastTriggerTime >= minPulseSpacingSec) {
                    switch cfg.mode {
                    case .bassAndBeats: if isKick { drive = max(normBass, 0.55); fireKick = true }
                    case .vocalsOnly: if !isKick && isAccent { drive = normVocal; fireAccent = true }
                    case .wholeSong:
                        if isKick { drive = max(normBass, 0.55); fireKick = true }
                        else if isAccent { drive = normVocal * 0.85; fireAccent = true }
                    }
                    if drive >= 0.08 {
                        lastTriggerTime = now; lastWasKick = fireKick
                        if fireKick { lastKickTime = now }
                    }
                }
            }
            return (normBass, max(normBass, normVocal * 0.8), fireKick, fireAccent, drive, bassRatio > 1.55)
        }

        onRhythmLevels?(rhythm.bass, rhythm.overall)
        guard active, (rhythm.fireKick || rhythm.fireAccent) else { return }
        workQueue.async { [weak self] in
            self?.ensureEngineStarted()
            self?.playPulse(strength: min(1.0, rhythm.drive * cfg.intensity.amplitudeScale), isKick: rhythm.fireKick, isSharp: rhythm.sharp)
        }
    }

    private func reconcileEngine() {
        let (shouldRun, pauseLPM) = lock.withLock { (isPlaying && config.enabled, config.pauseOnLowPowerMode) }
        if !shouldRun || (pauseLPM && ProcessInfo.processInfo.isLowPowerModeEnabled) {
            engine?.stop(completionHandler: nil)
        } else {
            ensureEngineStarted()
        }
    }

    private func ensureEngineStarted() {
        guard CHHapticEngine.capabilitiesForHardware().supportsHaptics else { return }
        if engine == nil {
            engine = try? CHHapticEngine()
            engine?.isAutoShutdownEnabled = true
            engine?.resetHandler = { [weak self] in try? self?.engine?.start() }
        }
        try? engine?.start()
    }

    private func playPulse(strength: Float, isKick: Bool, isSharp: Bool) {
        guard let engine else { return }
        let intensity = CHHapticEventParameter(parameterID: .hapticIntensity, value: max(0.18, min(1.0, strength)))
        let sharpness = CHHapticEventParameter(parameterID: .hapticSharpness, value: isSharp ? 0.82 : (isKick ? 0.35 : 0.60))
        let event: CHHapticEvent
        if isKick {
            event = CHHapticEvent(eventType: .hapticContinuous, parameters: [intensity, sharpness], relativeTime: 0, duration: isSharp ? 0.055 : 0.042)
        } else {
            event = CHHapticEvent(eventType: .hapticTransient, parameters: [intensity, sharpness], relativeTime: 0)
        }
        guard let pattern = try? CHHapticPattern(events: [event], parameters: []),
              let player = try? engine.makePlayer(with: pattern) else { return }
        try? player.start(atTime: 0)
    }

    public static var hardwareSupportsHaptics: Bool {
        CHHapticEngine.capabilitiesForHardware().supportsHaptics
    }
}
