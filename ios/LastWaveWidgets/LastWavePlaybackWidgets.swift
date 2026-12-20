import AppIntents
import SwiftUI
import WidgetKit

struct LastWaveTimelineEntry: TimelineEntry {
    let date: Date
    let snapshot: WaveWidgetSnapshot
}

struct LastWaveTimelineProvider: TimelineProvider {
    func placeholder(in context: Context) -> LastWaveTimelineEntry {
        LastWaveTimelineEntry(date: Date(), snapshot: .placeholder)
    }

    func getSnapshot(in context: Context, completion: @escaping (LastWaveTimelineEntry) -> Void) {
        let snap = SharedStateStore.readSnapshot()
        completion(LastWaveTimelineEntry(date: Date(), snapshot: snap.hasTrack ? snap : .placeholder))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<LastWaveTimelineEntry>) -> Void) {
        let snap = SharedStateStore.readSnapshot()
        let entry = LastWaveTimelineEntry(date: Date(), snapshot: snap.hasTrack ? snap : .placeholder)
        let nextRefresh = Date().addingTimeInterval(snap.isPlaying ? 30 : 300)
        completion(Timeline(entries: [entry], policy: .after(nextRefresh)))
    }
}

struct LastWavePlaybackWidgetView: View {
    @Environment(\.widgetFamily) private var family
    @Environment(\.widgetRenderingMode) private var renderingMode
    let entry: LastWaveTimelineEntry

    private var snap: WaveWidgetSnapshot { entry.snapshot }
    private var accent: Color {
        renderingMode == .fullColor ? Color(widgetHex: snap.accentHex) : .primary
    }

    var body: some View {
        Group {
            switch family {
            case .systemSmall: smallView
            case .systemMedium: mediumView
            case .systemLarge: largeView
            case .accessoryRectangular: accessoryRectangularView
            case .accessoryCircular: accessoryCircularView
            case .accessoryInline: accessoryInlineView
            default: mediumView
            }
        }
        .containerBackground(for: .widget) {
            if renderingMode == .fullColor {
                ZStack {
                    Color(red: 0.04, green: 0.06, blue: 0.08)
                    LinearGradient(colors: [accent.opacity(0.28), .clear], startPoint: .topLeading, endPoint: .bottomTrailing)
                }
            } else {
                // Supports iOS 18 Tinted / Clear home screen modes cleanly.
                Color.clear
            }
        }
        .widgetURL(URL(string: "lastwave://player"))
    }

    private var smallView: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top) {
                SharedArtworkThumbnail(fileName: snap.artworkFileName, cornerRadius: 12, accent: accent)
                    .frame(width: 48, height: 48)
                    .widgetAccentable()
                Spacer()
                Button(intent: PlayPauseIntent()) {
                    Image(systemName: snap.isPlaying ? "pause.circle.fill" : "play.circle.fill")
                        .font(.title2)
                        .foregroundStyle(accent)
                        .widgetAccentable()
                }
                .buttonStyle(.plain)
            }
            Spacer(minLength: 2)
            Text(snap.title).font(.subheadline.weight(.bold)).lineLimit(1)
            Text(snap.artist).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            ProgressView(value: snap.progress(at: entry.date)).tint(accent)
        }
        .padding(2)
    }

    private var mediumView: some View {
        VStack(spacing: 10) {
            HStack(spacing: 12) {
                SharedArtworkThumbnail(fileName: snap.artworkFileName, cornerRadius: 14, accent: accent)
                    .frame(width: 68, height: 68)
                    .widgetAccentable()
                VStack(alignment: .leading, spacing: 3) {
                    Text(snap.title).font(.headline).lineLimit(1)
                    Text(snap.artist).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                    if !snap.currentLyricLine.isEmpty {
                        Text(snap.currentLyricLine).font(.caption2).foregroundStyle(accent).lineLimit(1)
                    }
                    HStack(spacing: 6) {
                        if !snap.qualityBadge.isEmpty {
                            Text(snap.qualityBadge).font(.system(size: 8, weight: .bold))
                                .padding(.horizontal, 5).padding(.vertical, 2)
                                .background(accent.opacity(0.22), in: Capsule())
                        }
                        HarmonicWaveformView(barCount: 4, seed: abs(snap.title.hashValue % 97), isPlaying: snap.isPlaying, color: accent, maxHeight: 12)
                    }
                }
                Spacer(minLength: 0)
            }
            HStack(spacing: 22) {
                Button(intent: ToggleFavoriteIntent()) {
                    Image(systemName: snap.isLiked ? "heart.fill" : "heart").foregroundStyle(snap.isLiked ? accent : .secondary)
                }
                Button(intent: PreviousTrackIntent()) { Image(systemName: "backward.fill") }
                Button(intent: PlayPauseIntent()) {
                    Image(systemName: snap.isPlaying ? "pause.fill" : "play.fill").foregroundStyle(accent)
                }
                Button(intent: NextTrackIntent()) { Image(systemName: "forward.fill") }
                Button(intent: ToggleMusicHapticsIntent()) {
                    Image(systemName: snap.musicHapticsEnabled ? "iphone.radiowaves.left.and.right" : "iphone")
                        .foregroundStyle(snap.musicHapticsEnabled ? accent : .secondary)
                }
            }
            .buttonStyle(.plain)
            ProgressView(value: snap.progress(at: entry.date)).tint(accent)
        }
        .padding(2)
    }

    private var largeView: some View {
        VStack(alignment: .leading, spacing: 12) {
            mediumView
            Divider().opacity(0.3)
            Text("UP NEXT").font(.system(size: 10, weight: .bold)).foregroundStyle(.secondary)
            if snap.nextTracks.isEmpty {
                Text("Queue is clear — tap to start a radio mix.").font(.caption).foregroundStyle(.secondary)
            } else {
                ForEach(snap.nextTracks.prefix(3)) { item in
                    HStack(spacing: 10) {
                        Image(systemName: "music.note").font(.caption).foregroundStyle(accent)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(item.title).font(.caption.weight(.semibold)).lineLimit(1)
                            Text(item.artist).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                        }
                        Spacer()
                    }
                }
            }
            Spacer(minLength: 0)
            HStack(spacing: 8) {
                ForEach(snap.playlists.prefix(3)) { shortcut in
                    Text(shortcut.title)
                        .font(.system(size: 10, weight: .semibold))
                        .padding(.horizontal, 10).padding(.vertical, 6)
                        .background(accent.opacity(0.18), in: Capsule())
                }
            }
        }
        .padding(2)
    }

    private var accessoryRectangularView: some View {
        HStack(spacing: 8) {
            HarmonicWaveformView(barCount: 3, seed: abs(snap.title.hashValue % 53), isPlaying: snap.isPlaying, color: .primary, maxHeight: 22)
            VStack(alignment: .leading, spacing: 2) {
                Text(snap.title).font(.headline).lineLimit(1)
                Text(snap.artist).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                ProgressView(value: snap.progress(at: entry.date))
            }
        }
    }

    private var accessoryCircularView: some View {
        Gauge(value: snap.progress(at: entry.date)) {
            Image(systemName: snap.isPlaying ? "pause.fill" : "play.fill")
        }
        .gaugeStyle(.accessoryCircularCapacity)
    }

    private var accessoryInlineView: some View {
        Label("\(snap.title) · \(snap.artist)", systemImage: snap.isPlaying ? "waveform" : "pause.fill")
    }
}

struct LastWavePlaybackWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: SharedConstants.widgetKindPlayback, provider: LastWaveTimelineProvider()) { entry in
            LastWavePlaybackWidgetView(entry: entry)
        }
        .configurationDisplayName("LastWave Now Playing")
        .description("Live playback controls, waveform, and Up Next queue.")
        .supportedFamilies([
            .systemSmall,
            .systemMedium,
            .systemLarge,
            .accessoryRectangular,
            .accessoryCircular,
            .accessoryInline,
        ])
    }
}
