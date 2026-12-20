import Accelerate
import Foundation

/// RMS sliding-window silence detector with hysteresis and skip cooldown.
public final class SkipSilenceDetector: @unchecked Sendable {
    private let lock = NSLock()
    private var enabled: Bool = false
    private let thresholdRMS: Float = 0.008 // ~ -42 dBFS
    private let minSilenceSeconds: Double = 0.45
    private var accumulatedSilenceSec: Double = 0
    private var cooldownUntil: TimeInterval = 0

    public init() {}

    public func setEnabled(_ enabled: Bool) {
        lock.withLock {
            self.enabled = enabled
            if !enabled { accumulatedSilenceSec = 0 }
        }
    }

    public func reset() {
        lock.withLock { accumulatedSilenceSec = 0; cooldownUntil = 0 }
    }

    /// Returns true if the current window exceeds minimum silence duration and caller should accelerate/skip.
    public func analyze(samples: [Float], sampleRate: Double) -> Bool {
        guard !samples.isEmpty, sampleRate > 0 else { return false }
        var rms: Float = 0
        vDSP_rmsqv(samples, 1, &rms, vDSP_Length(samples.count))
        let windowSec = Double(samples.count) / sampleRate
        return lock.withLock {
            guard enabled else { return false }
            let now = ProcessInfo.processInfo.systemUptime
            if now < cooldownUntil { return false }
            if rms < thresholdRMS {
                accumulatedSilenceSec += windowSec
                if accumulatedSilenceSec >= minSilenceSeconds {
                    accumulatedSilenceSec = 0
                    cooldownUntil = now + 0.65
                    return true
                }
            } else {
                accumulatedSilenceSec = 0
            }
            return false
        }
    }
}
