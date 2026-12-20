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

/// Native Apple Music-styled Home Screen & Lock Screen widgets.
/// Uses clean system translucency, Dynamic Type hierarchy, and standard SF Symbols.
struct LastWavePlaybackWidgetView: View {
    @Environment(\.widgetFamily) private var family
    @Environment(\.widgetRenderingMode) private var renderingMode
    let entry: LastWaveTimelineEntry

    private var snap: WaveWidgetSnapshot { entry.snapshot }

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
                Rectangle().fill(.regularMaterial)
            } else {
                Color.clear
            }
        }
        .widgetURL(URL(string: "lastwave://player"))
    }

    private var smallView: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top) {
                SharedArtworkThumbnail(fileName: snap.artworkFileName, cornerRadius: 10)
                    .frame(width: 50, height: 50)
                    .widgetAccentable()
                Spacer()
                Button(intent: PlayPauseIntent()) {
                    Image(systemName: snap.isPlaying ? "pause.fill" : "play.fill")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(.primary)
                        .frame(width: 30, height: 30)
                        .background(.quaternary, in: Circle())
                }
                .buttonStyle(.plain)
            }
            Spacer(minLength: 2)
            Text(snap.title)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(.primary)
                .lineLimit(1)
            Text(snap.artist)
                .font(.caption)
                .foregroundStyle(.secondary)
                .lineLimit(1)
            ProgressView(value: snap.progress(at: entry.date))
                .tint(.primary.opacity(0.85))
        }
        .padding(2)
    }

    private var mediumView: some View {
        VStack(spacing: 12) {
            HStack(spacing: 12) {
                SharedArtworkThumbnail(fileName: snap.artworkFileName, cornerRadius: 10)
                    .frame(width: 58, height: 58)
                    .widgetAccentable()
                VStack(alignment: .leading, spacing: 2) {
                    Text(snap.title)
                        .font(.headline)
                        .foregroundStyle(.primary)
                        .lineLimit(1)
                    Text(snap.artist)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                Spacer(minLength: 0)
                HarmonicWaveformView(
                    barCount: 5,
                    seed: abs(snap.title.hashValue % 97),
                    isPlaying: snap.isPlaying,
                    color: .secondary,
                    maxHeight: 14,
                    barWidth: 2.0,
                    spacing: 1.6
                )
            }

            ProgressView(value: snap.progress(at: entry.date))
                .tint(.primary.opacity(0.85))

            HStack(spacing: 34) {
                Button(intent: PreviousTrackIntent()) {
                    Image(systemName: "backward.fill").font(.title3)
                }
                Button(intent: PlayPauseIntent()) {
                    Image(systemName: snap.isPlaying ? "pause.fill" : "play.fill").font(.title2)
                }
                Button(intent: NextTrackIntent()) {
                    Image(systemName: "forward.fill").font(.title3)
                }
            }
            .buttonStyle(.plain)
            .foregroundStyle(.primary)
        }
        .padding(2)
    }

    private var largeView: some View {
        VStack(alignment: .leading, spacing: 12) {
            mediumView
            Divider()
            Text("Up Next")
                .font(.caption.weight(.semibold))
                .foregroundStyle(.secondary)
            if snap.nextTracks.isEmpty {
                Text("Play a song in LastWave to see your queue.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            } else {
                ForEach(snap.nextTracks.prefix(4)) { item in
                    HStack(spacing: 10) {
                        Image(systemName: "music.note")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(item.title).font(.subheadline.weight(.medium)).lineLimit(1)
                            Text(item.artist).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                        }
                        Spacer()
                    }
                }
            }
            Spacer(minLength: 0)
        }
        .padding(2)
    }

    private var accessoryRectangularView: some View {
        HStack(spacing: 8) {
            Image(systemName: snap.isPlaying ? "waveform" : "music.note")
                .font(.title3)
                .foregroundStyle(.primary)
                .widgetAccentable()
            VStack(alignment: .leading, spacing: 2) {
                Text(snap.title)
                    .font(.headline)
                    .lineLimit(1)
                Text(snap.artist)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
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
        Label("\(snap.title) — \(snap.artist)", systemImage: snap.isPlaying ? "music.note" : "pause.fill")
    }
}

struct LastWavePlaybackWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: SharedConstants.widgetKindPlayback, provider: LastWaveTimelineProvider()) { entry in
            LastWavePlaybackWidgetView(entry: entry)
        }
        .configurationDisplayName("Now Playing")
        .description("Playback controls and Up Next queue styled like iOS system media widgets.")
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


/// iOS 18 Control Center & Action Button widgets (inside existing extension — no extra App IDs).
struct LastWavePlayPauseControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "com.lastwave.ios.control.playpause") {
            ControlWidgetButton(action: PlayPauseIntent()) {
                Label("Play / Pause", systemImage: "playpause.fill")
            }
        }
        .displayName("LastWave Play/Pause")
        .description("Toggle playback from Control Center or the Action Button.")
    }
}

struct LastWaveHapticsControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "com.lastwave.ios.control.haptics") {
            ControlWidgetButton(action: ToggleMusicHapticsIntent()) {
                Label("Music Haptics", systemImage: "iphone.radiowaves.left.and.right")
            }
        }
        .displayName("LastWave Music Haptics")
        .description("Toggle beat-synchronized Music Haptics.")
    }
}
