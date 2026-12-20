import SwiftUI
import UIKit

/// Multi-bar harmonic equalizer waveform for Compact, Minimal, and Expanded Dynamic Island.
/// Deterministic from `seed` and `isPlaying` so WidgetKit snapshots stay lightweight.
struct HarmonicWaveformView: View {
    var barCount: Int = 5
    var seed: Int = 7
    var isPlaying: Bool = true
    var color: Color = Color(red: 0.788, green: 0.984, blue: 0.0)
    var maxHeight: CGFloat = 16

    var body: some View {
        HStack(alignment: .center, spacing: 2) {
            ForEach(0..<barCount, id: \.self) { index in
                let phase = Double(seed + index * 37) * 0.41
                let normalized = isPlaying ? (0.35 + 0.65 * abs(sin(phase))) : 0.24
                Capsule(style: .continuous)
                    .fill(color)
                    .frame(width: 2.5, height: max(3, maxHeight * normalized))
            }
        }
        .frame(height: maxHeight)
        .accessibilityLabel(isPlaying ? "Playing waveform" : "Paused waveform")
    }
}

extension Color {
    init(widgetHex: String) {
        let clean = widgetHex.trimmingCharacters(in: CharacterSet.alphanumerics.inverted)
        var int: UInt64 = 0
        Scanner(string: clean).scanHexInt64(&int)
        let r, g, b: UInt64
        if clean.count == 6 {
            (r, g, b) = (int >> 16, (int >> 8) & 0xFF, int & 0xFF)
        } else {
            (r, g, b) = (201, 251, 0)
        }
        self.init(.sRGB, red: Double(r) / 255, green: Double(g) / 255, blue: Double(b) / 255)
    }
}

struct SharedArtworkThumbnail: View {
    let fileName: String?
    var cornerRadius: CGFloat = 10
    var accent: Color = Color(red: 0.788, green: 0.984, blue: 0.0)

    var body: some View {
        if let url = SharedStateStore.artworkURL(fileName: fileName),
           let data = try? Data(contentsOf: url),
           let uiImage = UIImage(data: data) {
            Image(uiImage: uiImage)
                .resizable()
                .aspectRatio(contentMode: .fill)
                .clipShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
        } else {
            RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                .fill(accent.opacity(0.22))
                .overlay(
                    Image(systemName: "waveform")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(accent)
                )
        }
    }
}
