import Foundation

/// Exact Automix gain curves ported from playback/automix/engine/MixCurve.kt.
public enum MixCurve {
    public static let maxSum: Float = 1.2
    public static let maxSumBassSwap: Float = 1.4

    public static func gains(progress: Double, shape: MixShape) -> (outgoing: Float, incoming: Float) {
        let t = Float(min(1.0, max(0.0, progress)))
        let outgoing: Float
        let incoming: Float
        switch shape {
        case .equalPower:
            outgoing = cos(t * .pi / 2)
            incoming = sin(t * .pi / 2)
        case .holdOutgoing:
            outgoing = 1 - (t * t * t * t)
            incoming = sin(t * .pi / 2)
        case .bassSwap:
            if t < 0.5 {
                outgoing = 1
                incoming = sin(t * .pi)
            } else {
                outgoing = cos((t - 0.5) * .pi)
                incoming = 1
            }
        }
        let cap = (shape == .bassSwap) ? maxSumBassSwap : maxSum
        let sum = incoming + outgoing
        let trim = sum > cap ? cap / sum : 1
        return (outgoing * trim, incoming * trim)
    }

    public static func handOverPoint(shape: MixShape) -> Double {
        switch shape {
        case .equalPower, .bassSwap: return 0.5
        case .holdOutgoing: return 0.85
        }
    }
}
