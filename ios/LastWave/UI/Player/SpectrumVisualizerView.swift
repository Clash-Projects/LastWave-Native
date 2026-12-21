import SwiftUI

/// Subtle 24-bar vDSP FFT spectrum visualizer reusing MusicHapticsEngine's existing FFT pipeline.
public struct SpectrumVisualizerView: View {
    let levels: [Float]
    let accent: Color
    let secondary: Color
    let isPlaying: Bool
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    public init(levels: [Float], accent: Color, secondary: Color, isPlaying: Bool) {
        self.levels = levels
        self.accent = accent
        self.secondary = secondary
        self.isPlaying = isPlaying
    }

    public var body: some View {
        let count = max(1, levels.count)
        HStack(alignment: .bottom, spacing: 3) {
            ForEach(0..<count, id: \.self) { i in
                let raw = CGFloat(levels.indices.contains(i) ? levels[i] : 0)
                let heightFrac = isPlaying ? max(0.10, min(1.0, raw)) : 0.10
                let mix = Double(i) / Double(max(1, count - 1))
                Capsule()
                    .fill(
                        LinearGradient(
                            colors: [accent.opacity(0.92), secondary.opacity(0.75)],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                        .opacity(isPlaying ? (0.45 + 0.55 * (1.0 - abs(mix - 0.5))) : 0.25)
                    )
                    .frame(maxWidth: .infinity)
                    .frame(height: 22 * heightFrac)
                    .animation(reduceMotion ? nil : .easeOut(duration: 0.08), value: heightFrac)
            }
        }
        .frame(height: 24, alignment: .bottom)
        .accessibilityHidden(true)
    }
}
