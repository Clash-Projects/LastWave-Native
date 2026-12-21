import SwiftUI

/// Subtle 24-bar vDSP FFT spectrum visualizer reusing MusicHapticsEngine's existing FFT pipeline.
public struct SpectrumVisualizerView: View {
    let levels: [Float]
    let accent: Color
    let secondary: Color
    let isPlaying: Bool
    var overCanvas: Bool = false

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.lastWaveDeviceProfile) private var deviceProfile

    public init(levels: [Float], accent: Color, secondary: Color, isPlaying: Bool, overCanvas: Bool = false) {
        self.levels = levels
        self.accent = accent
        self.secondary = secondary
        self.isPlaying = isPlaying
        self.overCanvas = overCanvas
    }

    public var body: some View {
        let count = max(1, levels.count)
        let spacing: CGFloat = deviceProfile.isPad ? 4 : 2.5
        let barHeight: CGFloat = deviceProfile.artworkMaxSize <= 250 ? 20 : 26
        let topCol = overCanvas ? Color.white.mixed(with: accent, fraction: 0.45) : accent
        let bottomCol = overCanvas ? accent.opacity(0.82) : secondary.opacity(0.78)

        HStack(alignment: .bottom, spacing: spacing) {
            ForEach(0..<count, id: \.self) { i in
                let raw = CGFloat(levels.indices.contains(i) ? levels[i] : 0)
                let clamped = isPlaying ? max(0.08, min(1.0, raw)) : 0.08
                let norm = Double(i) / Double(max(1, count - 1))
                let centerWeight = 0.48 + 0.52 * (1.0 - abs(norm - 0.5) * 1.35)
                let barOpacity = isPlaying ? centerWeight : (overCanvas ? 0.28 : 0.20)

                Capsule()
                    .fill(
                        LinearGradient(
                            colors: [topCol.opacity(0.95), bottomCol],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                        .opacity(barOpacity)
                    )
                    .frame(maxWidth: .infinity)
                    .frame(height: max(2.5, barHeight * clamped))
                    .shadow(
                        color: (!reduceMotion && isPlaying && raw > 0.35)
                            ? (overCanvas ? Color.black.opacity(0.45) : accent.opacity(0.32))
                            : .clear,
                        radius: overCanvas ? 3 : 4,
                        y: 1
                    )
                    .animation(
                        reduceMotion ? nil : .easeOut(duration: isPlaying ? 0.08 : 0.28),
                        value: clamped
                    )
            }
        }
        .frame(height: barHeight, alignment: .bottom)
        .padding(.horizontal, overCanvas ? 8 : 0)
        .padding(.vertical, overCanvas ? 4 : 0)
        .background {
            if overCanvas {
                Capsule()
                    .fill(Color.black.opacity(0.24))
                    .overlay(Capsule().strokeBorder(Color.white.opacity(0.12), lineWidth: 0.6))
            }
        }
        .accessibilityHidden(true)
    }
}
