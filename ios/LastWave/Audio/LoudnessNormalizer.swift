import Accelerate
import Foundation

/// ReplayGain / LUFS normalization calculator with safe headroom clipping guard.
public enum LoudnessNormalizer {
    public static let targetLUFS: Float = -14.0

    public static func linearGain(trackGainDb: Float, preampDb: Float = 0, enabled: Bool) -> Float {
        guard enabled else { return pow(10.0, preampDb / 20.0) }
        let clampedDb = min(12.0, max(-18.0, trackGainDb + preampDb))
        return pow(10.0, clampedDb / 20.0)
    }

    /// Lightweight integrated loudness estimate from PCM samples (K-weighted proxy via RMS dBFS).
    public static func estimateGainDb(from samples: [Float]) -> Float {
        guard !samples.isEmpty else { return 0 }
        var rms: Float = 0
        vDSP_rmsqv(samples, 1, &rms, vDSP_Length(samples.count))
        guard rms > 1e-5 else { return 0 }
        let dbfs = 20.0 * log10(rms)
        return min(6.0, max(-12.0, targetLUFS - dbfs))
    }
}
