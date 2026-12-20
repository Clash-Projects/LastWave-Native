import ActivityKit
import AppIntents
import SwiftUI
import WidgetKit

struct LastWaveLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: LastWavePlaybackAttributes.self) { context in
            lockScreenBanner(state: context.state)
                .activityBackgroundTint(.black.opacity(0.62))
                .activitySystemActionForegroundColor(Color(widgetHex: context.state.accentHex))
                .widgetURL(URL(string: "lastwave://player"))
        } dynamicIsland: { context in
            let accent = Color(widgetHex: context.state.accentHex)
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    SharedArtworkThumbnail(fileName: context.state.artworkFileName, cornerRadius: 12, accent: accent)
                        .frame(width: 52, height: 52)
                        .padding(.leading, 4)
                }
                DynamicIslandExpandedRegion(.center) {
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(spacing: 6) {
                            Text(context.state.title)
                                .font(.subheadline.weight(.bold))
                                .lineLimit(1)
                            if !context.state.qualityBadge.isEmpty {
                                Text(context.state.qualityBadge)
                                    .font(.system(size: 8, weight: .bold))
                                    .padding(.horizontal, 4).padding(.vertical, 1)
                                    .background(accent.opacity(0.28), in: Capsule())
                                    .foregroundStyle(accent)
                            }
                        }
                        Text(context.state.artist)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    HarmonicWaveformView(barCount: 5, seed: context.state.waveformSeed, isPlaying: context.state.isPlaying, color: accent, maxHeight: 22)
                        .padding(.trailing, 4)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    VStack(spacing: 8) {
                        if !context.state.currentLyricLine.isEmpty {
                            Text(context.state.currentLyricLine)
                                .font(.caption2.weight(.medium))
                                .foregroundStyle(.white.opacity(0.88))
                                .lineLimit(1)
                                .frame(maxWidth: .infinity)
                                .mask(
                                    LinearGradient(
                                        stops: [
                                            .init(color: .clear, location: 0),
                                            .init(color: .black, location: 0.12),
                                            .init(color: .black, location: 0.88),
                                            .init(color: .clear, location: 1),
                                        ],
                                        startPoint: .leading,
                                        endPoint: .trailing
                                    )
                                )
                        }

                        ProgressView(timerInterval: context.state.timerRange, countsDown: false) {
                            EmptyView()
                        } currentValueLabel: {
                            EmptyView()
                        }
                        .progressViewStyle(.linear)
                        .tint(accent)

                        HStack(spacing: 18) {
                            Button(intent: ToggleFavoriteIntent()) {
                                Image(systemName: context.state.isFavorite ? "heart.fill" : "heart")
                                    .foregroundStyle(context.state.isFavorite ? accent : .white.opacity(0.8))
                            }
                            Button(intent: PreviousTrackIntent()) {
                                Image(systemName: "backward.fill")
                            }
                            Button(intent: PlayPauseIntent()) {
                                Image(systemName: context.state.isPlaying ? "pause.fill" : "play.fill")
                                    .font(.title3.weight(.bold))
                                    .foregroundStyle(accent)
                            }
                            Button(intent: NextTrackIntent()) {
                                Image(systemName: "forward.fill")
                            }
                            Button(intent: ToggleMusicHapticsIntent()) {
                                Image(systemName: context.state.musicHapticsEnabled ? "iphone.radiowaves.left.and.right" : "iphone")
                                    .foregroundStyle(context.state.musicHapticsEnabled ? accent : .white.opacity(0.72))
                            }
                        }
                        .buttonStyle(.plain)
                        .foregroundStyle(.white)
                    }
                    .padding(.top, 2)
                }
            } compactLeading: {
                SharedArtworkThumbnail(fileName: context.state.artworkFileName, cornerRadius: 6, accent: accent)
                    .frame(width: 22, height: 22)
            } compactTrailing: {
                HarmonicWaveformView(barCount: 4, seed: context.state.waveformSeed, isPlaying: context.state.isPlaying, color: accent, maxHeight: 14)
            } minimal: {
                HarmonicWaveformView(barCount: 3, seed: context.state.waveformSeed, isPlaying: context.state.isPlaying, color: accent, maxHeight: 13)
            }
            .widgetURL(URL(string: "lastwave://player"))
            .keylineTint(accent)
        }
    }

    /// Liquid Glass Lock Screen Live Activity banner.
    private func lockScreenBanner(state: LastWavePlaybackAttributes.ContentState) -> some View {
        let accent = Color(widgetHex: state.accentHex)
        return VStack(spacing: 10) {
            HStack(spacing: 12) {
                SharedArtworkThumbnail(fileName: state.artworkFileName, cornerRadius: 14, accent: accent)
                    .frame(width: 52, height: 52)
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        Text(state.title).font(.subheadline.weight(.bold)).foregroundStyle(.white).lineLimit(1)
                        if state.isAutomixing {
                            Text("MIX").font(.system(size: 8, weight: .bold))
                                .padding(.horizontal, 4).padding(.vertical, 1)
                                .background(accent.opacity(0.3), in: Capsule())
                                .foregroundStyle(accent)
                        }
                    }
                    Text(state.artist).font(.caption).foregroundStyle(.white.opacity(0.74)).lineLimit(1)
                    if !state.currentLyricLine.isEmpty {
                        Text(state.currentLyricLine).font(.caption2).foregroundStyle(accent.opacity(0.92)).lineLimit(1)
                    }
                }
                Spacer()
                HarmonicWaveformView(barCount: 4, seed: state.waveformSeed, isPlaying: state.isPlaying, color: accent, maxHeight: 20)
            }

            ProgressView(timerInterval: state.timerRange, countsDown: false) {
                EmptyView()
            } currentValueLabel: {
                EmptyView()
            }
            .progressViewStyle(.linear)
            .tint(accent)

            HStack(spacing: 26) {
                Button(intent: ToggleFavoriteIntent()) {
                    Image(systemName: state.isFavorite ? "heart.fill" : "heart")
                        .foregroundStyle(state.isFavorite ? accent : .white.opacity(0.8))
                }
                Button(intent: PreviousTrackIntent()) { Image(systemName: "backward.fill") }
                Button(intent: PlayPauseIntent()) {
                    Image(systemName: state.isPlaying ? "pause.circle.fill" : "play.circle.fill")
                        .font(.title2).foregroundStyle(accent)
                }
                Button(intent: NextTrackIntent()) { Image(systemName: "forward.fill") }
                Button(intent: ToggleMusicHapticsIntent()) {
                    Image(systemName: state.musicHapticsEnabled ? "iphone.radiowaves.left.and.right" : "iphone")
                        .foregroundStyle(state.musicHapticsEnabled ? accent : .white.opacity(0.7))
                }
            }
            .buttonStyle(.plain)
            .foregroundStyle(.white)
        }
        .padding(14)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 22, style: .continuous)
                .strokeBorder(.white.opacity(0.18), lineWidth: 0.8)
        )
    }
}
