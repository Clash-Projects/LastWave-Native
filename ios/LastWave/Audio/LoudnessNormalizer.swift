import Accelerate
import Foundation

/// ReplayGain / LUFS normalization calculator tuned for RMS dBFS playback so tracks stay full and clear.
public enum LoudnessNormalizer {
    /// RMS dBFS proxy sits ~3–4 dB hotter than K-weighted LUFS on modern masters; -10.0 prevents crushing volume.
    public static let targetLUFS: Float = -10.0

    public static func linearGain(trackGainDb: Float, preampDb: Float = 0, boostDb: Float = 0, enabled: Bool) -> Float {
        let safeBoost = min(6.0, max(0.0, boostDb))
        let totalDb: Float
        if enabled {
            totalDb = min(6.0, max(-7.0, trackGainDb + preampDb + safeBoost))
        } else {
            totalDb = min(6.0, max(-9.0, preampDb + safeBoost))
        }
        return min(2.0, max(0.35, pow(10.0, totalDb / 20.0)))
    }

    /// Lightweight loudness estimate from PCM samples (RMS dBFS proxy with gentle attenuation cap).
    public static func estimateGainDb(from samples: [Float]) -> Float {
        guard !samples.isEmpty else { return 0 }
        var rms: Float = 0
        vDSP_rmsqv(samples, 1, &rms, vDSP_Length(samples.count))
        guard rms.isFinite, rms > 1e-5 else { return 0 }
        let dbfs = 20.0 * log10(rms)
        guard dbfs.isFinite else { return 0 }
        return min(6.0, max(-4.5, targetLUFS - dbfs))
    }
}
