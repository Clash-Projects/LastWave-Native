import SwiftUI

public struct LyricQuoteShareView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(\.dismiss) private var dismiss

    let theme: ResolvedTheme
    @State private var selectedLineIndices: Set<Int> = []
    @State private var selectedSwatchHex = "#06413F"
    @State private var renderedImage: UIImage?
    @State private var isSongMode = false

    /// Exact swatch presets ported from ColorContrastHelper.kt.
    private let swatches: [(name: String, hex: String)] = [
        ("Deep Teal", "#06413F"), ("Navy", "#073B86"), ("Maroon", "#DD5851"),
        ("Green", "#AEF3A3"), ("Lavender", "#D29BF6"), ("Light Purple", "#AAACFF"),
        ("Peach", "#FFB59E"), ("Sky", "#9ED8FF"), ("Wine", "#4A1230"),
        ("Brand Lime", "#C9FB00"), ("White", "#FFFFFF"), ("Charcoal", "#333333"),
    ]

    public var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 18) {
                    Picker("Card Mode", selection: $isSongMode) {
                        Text("Lyrics").tag(false)
                        Text("Song").tag(true)
                    }
                    .pickerStyle(.segmented)
                    .onChange(of: isSongMode) { _, _ in UIHaptics.selection() }
                    .padding(.horizontal, 16)

                    cardPreview
                        .frame(width: 320)
                        .shadow(color: .black.opacity(0.32), radius: 22, y: 12)

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 10) {
                            ForEach(swatches, id: \.hex) { sw in
                                Circle()
                                    .fill(Color(hex: sw.hex))
                                    .frame(width: 34, height: 34)
                                    .overlay(Circle().strokeBorder(.white, lineWidth: selectedSwatchHex == sw.hex ? 3 : 0))
                                    .onTapGesture { UIHaptics.selection(); selectedSwatchHex = sw.hex; renderSnapshot() }
                                    .accessibilityLabel(sw.name)
                            }
                        }
                        .padding(.horizontal, 16)
                    }

                    if !isSongMode, case .loaded(let payload) = player.lyrics, !payload.lines.isEmpty {
                        VStack(alignment: .leading, spacing: 6) {
                            Text("Select up to 4 lyric lines").font(.caption.bold()).foregroundStyle(.secondary)
                            ForEach(Array(payload.lines.enumerated()), id: \.offset) { idx, line in
                                let picked = selectedLineIndices.contains(idx)
                                Button {
                                    UIHaptics.tap()
                                    if picked { selectedLineIndices.remove(idx) }
                                    else if selectedLineIndices.count < 4 { selectedLineIndices.insert(idx) }
                                    renderSnapshot()
                                } label: {
                                    Text(line.text)
                                        .font(.subheadline)
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                        .padding(10)
                                        .background(picked ? Color(hex: selectedSwatchHex).opacity(0.28) : theme.surface, in: RoundedRectangle(cornerRadius: 12))
                                        .foregroundStyle(.primary)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.horizontal, 16)
                    }

                    if let renderedImage {
                        ShareLink(item: Image(uiImage: renderedImage), preview: SharePreview("LastWave Lyric Card", image: Image(uiImage: renderedImage))) {
                            Label("Export & Share PNG", systemImage: "square.and.arrow.up")
                                .font(.headline)
                                .frame(maxWidth: .infinity, minHeight: 50)
                                .background(theme.accent, in: Capsule())
                                .foregroundStyle(theme.accent.contrastingForeground)
                        }
                        .padding(.horizontal, 16)
                    }
                }
                .padding(.vertical, 16)
            }
            .navigationTitle("Share Card")
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
            .onAppear {
                selectedLineIndices = [player.activeLyricIndex]
                renderSnapshot()
            }
        }
    }

    private var cardPreview: some View {
        let bg = Color(hex: selectedSwatchHex)
        let fg = bg.contrastingForeground
        let quoteLines: [String] = {
            guard !isSongMode, case .loaded(let payload) = player.lyrics else { return [] }
            let sorted = selectedLineIndices.sorted().compactMap { payload.lines.indices.contains($0) ? payload.lines[$0].text : nil }
            return sorted.isEmpty ? [player.currentLyricLineText()] : sorted
        }()
        return VStack(alignment: .leading, spacing: 20) {
            HStack(spacing: 12) {
                AsyncImage(url: player.state.current?.artworkURL.flatMap(URL.init)) { phase in
                    if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                    else { RoundedRectangle(cornerRadius: 10).fill(fg.opacity(0.2)) }
                }
                .frame(width: 52, height: 52)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                VStack(alignment: .leading, spacing: 2) {
                    Text(player.state.current?.title ?? "LastWave")
                        .font(.headline).foregroundStyle(fg).lineLimit(1)
                    Text(player.state.current?.artist ?? "Artist")
                        .font(.caption).foregroundStyle(fg.opacity(0.76)).lineLimit(1)
                }
                Spacer()
            }

            if !isSongMode {
                VStack(alignment: .leading, spacing: 10) {
                    ForEach(quoteLines, id: \.self) { line in
                        Text(line)
                            .font(.system(size: 22, weight: .bold, design: .rounded))
                            .foregroundStyle(fg)
                    }
                }
                .padding(.vertical, 8)
            }

            HStack {
                Image(systemName: "waveform").foregroundStyle(fg.opacity(0.85))
                Text("LastWave").font(.caption.bold()).foregroundStyle(fg.opacity(0.85))
                Spacer()
                Text(player.state.qualityBadge.label).font(.system(size: 10, weight: .bold)).foregroundStyle(fg.opacity(0.68))
            }
        }
        .padding(24)
        .background(bg, in: RoundedRectangle(cornerRadius: 28, style: .continuous))
    }

    @MainActor
    private func renderSnapshot() {
        let renderer = ImageRenderer(content: cardPreview.frame(width: 360))
        renderer.scale = 3.0 // 1080px crisp PNG matching ShareCardSpec.targetWidth
        renderedImage = renderer.uiImage
    }
}
