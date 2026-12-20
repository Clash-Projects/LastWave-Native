import ActivityKit
import AppIntents
import SwiftUI
import WidgetKit

/// Dynamic Island & Lock Screen Live Activity styled to mirror Apple's native
/// stock Apple Music media surfaces — rounded artwork, white waveform bars,
/// thin linear progress bar with monospaced timestamps, and standard SF Symbols.
struct LastWaveLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: LastWavePlaybackAttributes.self) { context in
            let wash = Color(widgetHex: context.state.accentHex)
            lockScreenNowPlaying(state: context.state)
                .background(
                    LinearGradient(
                        colors: [wash.opacity(context.state.isPlaying ? 0.22 : 0.08), .clear],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                )
                .activityBackgroundTint(.black.opacity(0.36))
                .activitySystemActionForegroundColor(.white)
                .widgetURL(URL(string: "lastwave://player"))
        } dynamicIsland: { context in
            let state = context.state
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    SharedArtworkThumbnail(fileName: state.artworkFileName, cornerRadius: 10)
                        .frame(width: 48, height: 48)
                        .padding(.leading, 4)
                }
                DynamicIslandExpandedRegion(.center) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(state.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.white)
                            .lineLimit(1)
                        Text(state.artist)
                            .font(.subheadline)
                            .foregroundStyle(.white.opacity(0.62))
                            .lineLimit(1)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    HarmonicWaveformView(
                        barCount: 6,
                        seed: state.waveformSeed,
                        isPlaying: state.isPlaying,
                        color: .white.opacity(0.85),
                        maxHeight: 16,
                        barWidth: 2.0,
                        spacing: 1.8
                    )
                    .padding(.trailing, 6)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    VStack(spacing: 10) {
                        nativeProgressRow(state: state)

                        HStack {
                            Spacer()
                            HStack(spacing: 34) {
                                Button(intent: PreviousTrackIntent()) {
                                    Image(systemName: "backward.fill")
                                        .font(.title3)
                                }
                                Button(intent: PlayPauseIntent()) {
                                    Image(systemName: state.isPlaying ? "pause.fill" : "play.fill")
                                        .font(.title2)
                                }
                                Button(intent: NextTrackIntent()) {
                                    Image(systemName: "forward.fill")
                                        .font(.title3)
                                }
                            }
                            .buttonStyle(.plain)
                            .foregroundStyle(.white)

                            Spacer()
                        }
                        .overlay(alignment: .trailing) {
                            Link(destination: URL(string: "lastwave://player")!) {
                                Image(systemName: "airplayaudio")
                                    .font(.body)
                                    .foregroundStyle(.white.opacity(0.75))
                            }
                            .padding(.trailing, 8)
                        }
                    }
                    .padding(.top, 4)
                    .padding(.horizontal, 4)
                }
            } compactLeading: {
                SharedArtworkThumbnail(fileName: state.artworkFileName, cornerRadius: 5)
                    .frame(width: 22, height: 22)
                    .padding(.leading, 2)
            } compactTrailing: {
                HarmonicWaveformView(
                    barCount: 6,
                    seed: state.waveformSeed,
                    isPlaying: state.isPlaying,
                    color: .white.opacity(0.92),
                    maxHeight: 13,
                    barWidth: 1.8,
                    spacing: 1.5
                )
                .padding(.trailing, 2)
            } minimal: {
                HarmonicWaveformView(
                    barCount: 4,
                    seed: state.waveformSeed,
                    isPlaying: state.isPlaying,
                    color: .white.opacity(0.92),
                    maxHeight: 12,
                    barWidth: 1.8,
                    spacing: 1.4
                )
            }
            .widgetURL(URL(string: "lastwave://player"))
            .keylineTint(.white.opacity(0.35))
        }
    }

    private func lockScreenNowPlaying(state: LastWavePlaybackAttributes.ContentState) -> some View {
        VStack(spacing: 12) {
            HStack(spacing: 12) {
                SharedArtworkThumbnail(fileName: state.artworkFileName, cornerRadius: 10)
                    .frame(width: 48, height: 48)
                    .id(state.artworkFileName ?? state.trackId)
                    .transition(.opacity)
                    .animation(.easeInOut(duration: 0.35), value: state.trackId)

                VStack(alignment: .leading, spacing: 2) {
                    Text(state.title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.primary)
                        .lineLimit(1)
                    Text(state.artist)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                Spacer()
                HarmonicWaveformView(
                    barCount: 5,
                    seed: state.waveformSeed,
                    isPlaying: state.isPlaying,
                    color: .secondary,
                    maxHeight: 16,
                    barWidth: 2.0,
                    spacing: 1.8
                )
            }

            nativeProgressRow(state: state, tint: .primary.opacity(0.85), labelColor: .secondary)

            HStack {
                Spacer()
                HStack(spacing: 38) {
                    Button(intent: PreviousTrackIntent()) {
                        Image(systemName: "backward.fill")
                            .font(.title3)
                    }
                    Button(intent: PlayPauseIntent()) {
                        Image(systemName: state.isPlaying ? "pause.fill" : "play.fill")
                            .font(.title2)
                    }
                    Button(intent: NextTrackIntent()) {
                        Image(systemName: "forward.fill")
                            .font(.title3)
                    }
                }
                .buttonStyle(.plain)
                .foregroundStyle(.primary)
                Spacer()
            }
            .overlay(alignment: .trailing) {
                Link(destination: URL(string: "lastwave://player")!) {
                    Image(systemName: "airplayaudio")
                        .font(.body)
                        .foregroundStyle(.secondary)
                }
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 14)
    }

    @ViewBuilder
    private func nativeProgressRow(
        state: LastWavePlaybackAttributes.ContentState,
        tint: Color = .white.opacity(0.92),
        labelColor: Color = .white.opacity(0.58)
    ) -> some View {
        let total = max(1.0, state.timerEndEpoch - state.timerStartEpoch)
        let elapsed = max(0.0, min(total, Date().timeIntervalSince1970 - state.timerStartEpoch))
        let remaining = max(0.0, total - elapsed)

        VStack(spacing: 4) {
            if state.isPlaying {
                ProgressView(timerInterval: state.timerRange, countsDown: false) {
                    EmptyView()
                } currentValueLabel: {
                    EmptyView()
                }
                .progressViewStyle(.linear)
                .tint(tint)
            } else {
                ProgressView(value: elapsed, total: total)
                    .progressViewStyle(.linear)
                    .tint(tint)
            }

            HStack {
                if state.isPlaying {
                    Text(timerInterval: state.timerRange, countsDown: false)
                } else {
                    Text(formatSeconds(elapsed))
                }
                Spacer()
                if state.isPlaying {
                    HStack(spacing: 0) {
                        Text("-")
                        Text(timerInterval: state.timerRange, countsDown: true)
                    }
                } else {
                    Text("-\(formatSeconds(remaining))")
                }
            }
            .font(.caption2.monospacedDigit())
            .foregroundStyle(labelColor)
        }
    }

    private func formatSeconds(_ seconds: TimeInterval) -> String {
        let s = max(0, Int(seconds.rounded()))
        return String(format: "%d:%02d", s / 60, s % 60)
    }
}
