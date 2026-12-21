import SwiftUI
import UIKit

public struct StatsWrappedView: View {
    @Environment(LibraryStore.self) private var library
    @Environment(PlayerStore.self) private var player
    @Environment(AppSettingsStore.self) private var settings
    @Environment(\.lastWaveBottomClearance) private var bottomClearance

    let theme: ResolvedTheme
    @State private var renderedPoster: Image?
    @State private var shareUIImage: UIImage?

    public init(theme: ResolvedTheme) {
        self.theme = theme
    }

    private var topArtists: [(name: String, plays: Int, minutes: Int)] {
        var bucket: [String: (plays: Int, ms: Int64)] = [:]
        for row in library.stats.topTracks {
            let cur = bucket[row.artist] ?? (plays: 0, ms: 0)
            bucket[row.artist] = (plays: cur.plays + row.playCount, ms: cur.ms + row.totalPlayTimeMs)
        }
        var rows: [(name: String, plays: Int, minutes: Int)] = []
        rows.reserveCapacity(bucket.count)
        for (artistName, totals) in bucket {
            let mins = Int(totals.ms / 60_000)
            rows.append((name: artistName, plays: totals.plays, minutes: mins))
        }
        rows.sort { $0.plays > $1.plays }
        return Array(rows.prefix(5))
    }

    public var body: some View {
        let accentFg = theme.accentOnSurface
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                wrappedPosterCard

                listeningHeatmapCard(accentFg: accentFg)

                if let shareUIImage {
                    ShareLink(
                        item: Image(uiImage: shareUIImage),
                        preview: SharePreview("My LastWave Wrapped", image: Image(uiImage: shareUIImage))
                    ) {
                        Label("Share Wrapped Poster", systemImage: "square.and.arrow.up")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity, minHeight: 48)
                            .background(theme.accent, in: Capsule())
                            .foregroundStyle(theme.accent.contrastingForeground)
                    }
                    .pressScaleFeedback(scale: 0.97)
                }

                if !topArtists.isEmpty {
                    VStack(alignment: .leading, spacing: 10) {
                        Text("Top Artists").font(.headline)
                        ForEach(Array(topArtists.enumerated()), id: \.offset) { idx, artist in
                            HStack(spacing: 12) {
                                Text("#\(idx + 1)")
                                    .font(.caption.bold().monospacedDigit())
                                    .foregroundStyle(accentFg)
                                    .frame(width: 28)
                                Text(artist.name)
                                    .font(.subheadline.weight(.semibold))
                                    .lineLimit(1)
                                Spacer()
                                Text("\(artist.plays) plays · \(artist.minutes)m")
                                    .font(.caption.monospacedDigit())
                                    .foregroundStyle(.secondary)
                            }
                            .padding(12)
                            .frame(minHeight: 48)
                            .background(theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.row, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.row, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
                        }
                    }
                }

                if !library.stats.topTracks.isEmpty {
                    VStack(alignment: .leading, spacing: 10) {
                        Text("Top Tracks").font(.headline)
                        ForEach(Array(library.stats.topTracks.prefix(10).enumerated()), id: \.element.id) { idx, row in
                            HStack(spacing: 12) {
                                Text("#\(idx + 1)")
                                    .font(.caption.bold().monospacedDigit())
                                    .foregroundStyle(accentFg)
                                    .frame(width: 28)
                                AsyncImage(url: row.artworkURL.flatMap(URL.init)) { phase in
                                    if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                                    else { RoundedRectangle(cornerRadius: 8).fill(theme.surfaceElevated) }
                                }
                                .frame(width: 44, height: 44)
                                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(row.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                                    Text(row.artist).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                                }
                                Spacer()
                                Text("\(row.playCount)×")
                                    .font(.caption.bold().monospacedDigit())
                                    .foregroundStyle(.secondary)
                            }
                            .padding(10)
                            .frame(minHeight: 54)
                            .background(theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.row, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.row, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
                        }
                    }
                } else {
                    ContentUnavailableView(
                        "No Listening Stats Yet",
                        systemImage: "chart.bar",
                        description: Text("Play a few tracks and your Top Artists, Tracks & shareable Wrapped poster will appear here.")
                    )
                }
            }
            .padding(16)
            .padding(.bottom, bottomClearance)
        }
        .background(theme.background)
        .navigationTitle("Stats & Wrapped")
        .task(id: library.stats.totalScrobbles) { renderPoster() }
    }

    private var wrappedPosterCard: some View {
        let posterAccent = theme.accent.readableOnDarkPoster
        return VStack(alignment: .leading, spacing: 18) {
            HStack {
                Text("LASTWAVE WRAPPED")
                    .font(.caption.bold())
                    .tracking(1.6)
                    .foregroundStyle(posterAccent)
                Spacer()
                Image(systemName: "waveform")
                    .foregroundStyle(posterAccent)
            }
            HStack(spacing: 26) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("\(library.stats.totalScrobbles)")
                        .font(.system(size: 38, weight: .black, design: .rounded).monospacedDigit())
                        .foregroundStyle(.white)
                    Text("SCROBBLES")
                        .font(.caption2.bold())
                        .tracking(0.8)
                        .foregroundStyle(.white.opacity(0.68))
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text("\(library.stats.estimatedMinutes)")
                        .font(.system(size: 38, weight: .black, design: .rounded).monospacedDigit())
                        .foregroundStyle(posterAccent)
                    Text("MINUTES")
                        .font(.caption2.bold())
                        .tracking(0.8)
                        .foregroundStyle(.white.opacity(0.68))
                }
            }
            if let top = library.stats.topTracks.first {
                VStack(alignment: .leading, spacing: 3) {
                    Text("TOP TRACK")
                        .font(.caption2.bold())
                        .tracking(0.8)
                        .foregroundStyle(.white.opacity(0.62))
                    Text(top.title).font(.headline).foregroundStyle(.white).lineLimit(1)
                    Text(top.artist).font(.caption).foregroundStyle(.white.opacity(0.76)).lineLimit(1)
                }
            }
            if let topArtist = topArtists.first {
                Text("#1 Artist: \(topArtist.name)")
                    .font(.caption.weight(.semibold))
                    .padding(.horizontal, 10)
                    .padding(.vertical, 5)
                    .background(.white.opacity(0.10), in: Capsule())
                    .foregroundStyle(posterAccent)
            }
        }
        .padding(24)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            ZStack {
                LinearGradient(
                    colors: [Color(hex: "#08141A"), Color(hex: "#0C2B30"), theme.accent.opacity(0.32)],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                )
                RadialGradient(
                    colors: [theme.secondary.opacity(0.20), .clear],
                    center: .topTrailing,
                    startRadius: 10,
                    endRadius: 220
                )
            }
            .clipShape(RoundedRectangle(cornerRadius: 26, style: .continuous))
        }
        .overlay(
            RoundedRectangle(cornerRadius: 26, style: .continuous)
                .strokeBorder(.white.opacity(0.22), lineWidth: 1)
        )
    }

    private func listeningHeatmapCard(accentFg: Color) -> some View {
        let map = library.dailyListeningHeatmap(days: 84)
        let columns = 12
        let rows = 7
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("12-Week Activity").font(.headline)
                Spacer()
                HStack(spacing: 12) {
                    VStack(alignment: .trailing, spacing: 1) {
                        Text("\(map.currentStreak)d").font(.caption.bold().monospacedDigit()).foregroundStyle(accentFg)
                        Text("Streak").font(.system(size: 9)).foregroundStyle(.secondary)
                    }
                    VStack(alignment: .trailing, spacing: 1) {
                        Text("\(map.bestStreak)d").font(.caption.bold().monospacedDigit())
                        Text("Best").font(.system(size: 9)).foregroundStyle(.secondary)
                    }
                }
            }
            HStack(spacing: 4) {
                ForEach(0..<columns, id: \.self) { col in
                    VStack(spacing: 4) {
                        ForEach(0..<rows, id: \.self) { row in
                            let idx = col * rows + row
                            let mins = map.cells.indices.contains(idx) ? map.cells[idx].minutes : 0
                            RoundedRectangle(cornerRadius: 3, style: .continuous)
                                .fill(heatColor(minutes: mins))
                                .aspectRatio(1, contentMode: .fit)
                        }
                    }
                }
            }
            HStack(spacing: 6) {
                Text("Less").font(.system(size: 9)).foregroundStyle(.secondary)
                ForEach([0, 5, 20, 45, 90], id: \.self) { m in
                    RoundedRectangle(cornerRadius: 2).fill(heatColor(minutes: m)).frame(width: 10, height: 10)
                }
                Text("More").font(.system(size: 9)).foregroundStyle(.secondary)
            }
        }
        .padding(14)
        .background(theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
    }

    private func heatColor(minutes: Int) -> Color {
        if minutes <= 0 { return theme.subtleFill }
        if minutes < 10 { return theme.accent.opacity(0.28) }
        if minutes < 30 { return theme.accent.opacity(0.50) }
        if minutes < 60 { return theme.accent.opacity(0.75) }
        return theme.accent
    }

    @MainActor
    private func renderPoster() {
        let renderer = ImageRenderer(content: wrappedPosterCard.frame(width: 340).padding(12).background(Color.black))
        renderer.scale = 3.0
        if let ui = renderer.uiImage {
            shareUIImage = ui
            renderedPoster = Image(uiImage: ui)
        }
    }
}

private extension Color {
    var readableOnDarkPoster: Color {
        contrastRatio(against: Color(hex: "#09181D")) >= 4.5 ? self : mixed(with: .white, fraction: 0.65)
    }
}
