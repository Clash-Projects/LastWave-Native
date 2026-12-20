import SwiftUI

public struct MiniPlayerPill: View {
    @Environment(PlayerStore.self) private var player
    @Environment(AppSettingsStore.self) private var settings
    var namespace: Namespace.ID
    var accent: Color
    var onExpand: () -> Void

    public var body: some View {
        if let track = player.state.current {
            Button(action: onExpand) {
                HStack(spacing: 12) {
                    AsyncImage(url: track.artworkURL.flatMap(URL.init)) { phase in
                        if let img = phase.image {
                            img.resizable().aspectRatio(contentMode: .fill)
                        } else {
                            RoundedRectangle(cornerRadius: 10).fill(accent.opacity(0.24))
                                .overlay(Image(systemName: "music.note").foregroundStyle(accent))
                        }
                    }
                    .frame(width: 44, height: 44)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .matchedGeometryEffect(id: "playerArtwork", in: namespace)

                    VStack(alignment: .leading, spacing: 2) {
                        HStack(spacing: 6) {
                            Text(track.title)
                                .font(.subheadline.weight(.semibold))
                                .lineLimit(1)
                            if player.state.isCrossfading {
                                Text("MIX")
                                    .font(.system(size: 9, weight: .bold))
                                    .padding(.horizontal, 5).padding(.vertical, 2)
                                    .background(accent.opacity(0.26), in: Capsule())
                                    .foregroundStyle(accent)
                            }
                        }
                        Text(track.artist)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }

                    Spacer(minLength: 4)

                    Button {
                        UIHaptics.firmTap()
                        player.togglePlayPause()
                    } label: {
                        if player.state.isBuffering {
                            ProgressView()
                                .controlSize(.small)
                                .tint(accent)
                                .frame(width: 40, height: 40)
                        } else {
                            Image(systemName: player.state.isPlaying ? "pause.fill" : "play.fill")
                                .font(.title3.weight(.semibold))
                                .frame(width: 40, height: 40)
                        }
                    }
                    .accessibilityLabel(player.state.isPlaying ? "Pause" : "Play")

                    Button {
                        UIHaptics.firmTap()
                        player.skipNext()
                    } label: {
                        Image(systemName: "forward.fill")
                            .font(.subheadline.weight(.semibold))
                            .frame(width: 36, height: 40)
                    }
                    .accessibilityLabel("Next Track")
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .overlay(alignment: .bottom) {
                    GeometryReader { geo in
                        ZStack(alignment: .leading) {
                            Capsule().fill(.primary.opacity(0.10)).frame(height: 2.2)
                            Capsule()
                                .fill(accent)
                                .frame(width: max(0, geo.size.width * player.state.progressFraction), height: 2.2)
                        }
                        .frame(maxHeight: .infinity, alignment: .bottom)
                    }
                    .padding(.horizontal, 18)
                }
            }
            .buttonStyle(.plain)
            .liquidGlassChrome(cornerRadius: 26, enabled: settings.liquidGlassEnabled, tintColor: accent)
            .animation(.easeInOut(duration: 0.45), value: accent)
            .padding(.horizontal, 16)
            .gesture(
                DragGesture(minimumDistance: 24).onEnded { value in
                    if value.translation.width < -60 { UIHaptics.firmTap(); player.skipNext() }
                    else if value.translation.width > 60 { UIHaptics.firmTap(); player.skipPrevious() }
                    else if value.translation.height < -40 { onExpand() }
                }
            )
            .transition(.move(edge: .bottom).combined(with: .opacity))
        }
    }
}
