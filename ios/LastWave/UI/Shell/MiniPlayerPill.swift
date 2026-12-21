import SwiftUI

public struct MiniPlayerPill: View {
    @Environment(PlayerStore.self) private var player
    @Environment(AppSettingsStore.self) private var settings
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.lastWaveDeviceProfile) private var deviceProfile
    var namespace: Namespace.ID
    var accent: Color
    var theme: ResolvedTheme?
    var onExpand: () -> Void

    public init(namespace: Namespace.ID, accent: Color, theme: ResolvedTheme? = nil, onExpand: @escaping () -> Void) {
        self.namespace = namespace
        self.accent = accent
        self.theme = theme
        self.onExpand = onExpand
    }

    public var body: some View {
        let readableAccent = theme?.accentOnSurface ?? accent
        if let track = player.state.current {
            Button(action: onExpand) {
                HStack(spacing: 12) {
                    AsyncImage(url: track.artworkURL.flatMap(URL.init)) { phase in
                        if let img = phase.image {
                            img.resizable().aspectRatio(contentMode: .fill)
                        } else {
                            RoundedRectangle(cornerRadius: LastWaveRadius.artworkThumb, style: .continuous)
                                .fill(accent.opacity(0.22))
                                .overlay(Image(systemName: "music.note").foregroundStyle(readableAccent))
                        }
                    }
                    .frame(width: deviceProfile.miniPlayerHeight <= 58 ? 40 : 44, height: deviceProfile.miniPlayerHeight <= 58 ? 40 : 44)
                    .clipShape(RoundedRectangle(cornerRadius: LastWaveRadius.artworkThumb, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: LastWaveRadius.artworkThumb, style: .continuous)
                            .strokeBorder(.primary.opacity(0.10), lineWidth: 0.6)
                    )
                    .matchedGeometryEffect(id: "playerArtwork", in: namespace)

                    VStack(alignment: .leading, spacing: 2) {
                        HStack(spacing: 6) {
                            Text(track.title)
                                .font(.subheadline.weight(.semibold))
                                .lineLimit(1)
                            if player.state.isCrossfading {
                                Text("MIX")
                                    .font(.system(size: 9, weight: .bold))
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 2)
                                    .background(accent.opacity(0.22), in: Capsule())
                                    .foregroundStyle(readableAccent)
                            }
                        }
                        HStack(spacing: 5) {
                            if player.state.isLossless {
                                Image(systemName: "waveform")
                                    .font(.system(size: 9, weight: .bold))
                                    .foregroundStyle(readableAccent)
                            }
                            Text(track.artist)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                    }

                    Spacer(minLength: 4)

                    Button {
                        UIHaptics.firmTap()
                        player.togglePlayPause()
                    } label: {
                        Group {
                            if player.state.isBuffering {
                                ProgressView()
                                    .controlSize(.small)
                                    .tint(readableAccent)
                            } else {
                                Image(systemName: player.state.isPlaying ? "pause.fill" : "play.fill")
                                    .font(.title3.weight(.semibold))
                                    .foregroundStyle(.primary)
                            }
                        }
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                    }
                    .pressScaleFeedback(scale: 0.90)
                    .accessibilityLabel(player.state.isPlaying ? "Pause" : "Play")
                    .accessibilityHint("Toggle playback")

                    Button {
                        UIHaptics.firmTap()
                        player.skipNext()
                    } label: {
                        Image(systemName: "forward.fill")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.primary)
                            .frame(minWidth: 44, minHeight: 44)
                            .contentShape(Rectangle())
                    }
                    .pressScaleFeedback(scale: 0.90)
                    .accessibilityLabel("Next Track")
                    .accessibilityHint("Skip to the next song in queue")
                }
                .padding(.leading, 10)
                .padding(.trailing, 8)
                .padding(.vertical, 8)
                .overlay(alignment: .bottom) {
                    GeometryReader { geo in
                        ZStack(alignment: .leading) {
                            Capsule()
                                .fill(.primary.opacity(0.10))
                                .frame(height: 2.5)
                            Capsule()
                                .fill(
                                    LinearGradient(
                                        colors: [readableAccent, accent],
                                        startPoint: .leading,
                                        endPoint: .trailing
                                    )
                                )
                                .frame(width: max(0, geo.size.width * player.state.progressFraction), height: 2.5)
                        }
                        .frame(maxHeight: .infinity, alignment: .bottom)
                    }
                    .padding(.horizontal, 20)
                    .padding(.bottom, 1.5)
                }
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Now playing: \(track.title) by \(track.artist)")
            .accessibilityHint("Double-tap to open Now Playing, swipe left or right to skip tracks")
            .liquidGlassChrome(cornerRadius: LastWaveRadius.miniPlayer, enabled: settings.liquidGlassEnabled, tintColor: accent)
            .animation(reduceMotion ? nil : .easeInOut(duration: 0.45), value: accent)
            .frame(maxWidth: deviceProfile.maxDockWidth)
            .padding(.horizontal, deviceProfile.horizontalPadding)
            .gesture(
                DragGesture(minimumDistance: 24).onEnded { value in
                    let dx = value.translation.width
                    let dy = value.translation.height
                    if abs(dx) > abs(dy) * 1.25 {
                        if dx < -54 { UIHaptics.firmTap(); player.skipNext() }
                        else if dx > 54 { UIHaptics.firmTap(); player.skipPrevious() }
                    } else if dy < -36 && abs(dy) > abs(dx) {
                        onExpand()
                    }
                }
            )
            .transition(.move(edge: .bottom).combined(with: .opacity))
        }
    }
}
