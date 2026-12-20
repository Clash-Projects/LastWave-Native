import SwiftUI
import UIKit

/// Clean Apple Music-style waveform bars for Dynamic Island and Live Activities.
/// Keeps snapshot rendering lightweight while matching stock iOS media aesthetics.
struct HarmonicWaveformView: View {
    var barCount: Int = 6
    var seed: Int = 7
    var isPlaying: Bool = true
    var color: Color = .white
    var maxHeight: CGFloat = 14
    var barWidth: CGFloat = 2.0
    var spacing: CGFloat = 1.6

    private static let envelope: [CGFloat] = [0.42, 0.78, 1.0, 0.66, 0.90, 0.50]

    var body: some View {
        HStack(alignment: .center, spacing: spacing) {
            ForEach(0..<barCount, id: \.self) { index in
                let base = Self.envelope[index % Self.envelope.count]
                let phase = Double(seed + index * 29) * 0.37
                let modulated = isPlaying ? (0.34 + 0.66 * (0.45 * Double(base) + 0.55 * abs(sin(phase)))) : 0.22
                Capsule(style: .continuous)
                    .fill(color)
                    .frame(width: barWidth, height: max(2.5, maxHeight * modulated))
            }
        }
        .frame(height: maxHeight)
        .accessibilityLabel(isPlaying ? "Playing audio" : "Paused")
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
            (r, g, b) = (255, 255, 255)
        }
        self.init(.sRGB, red: Double(r) / 255, green: Double(g) / 255, blue: Double(b) / 255)
    }
}

struct SharedArtworkThumbnail: View {
    let fileName: String?
    var cornerRadius: CGFloat = 8
    var accent: Color = .secondary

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
                .fill(.quaternary)
                .overlay(
                    Image(systemName: "music.note")
                        .font(.caption.weight(.medium))
                        .foregroundStyle(.secondary)
                )
        }
    }
}
