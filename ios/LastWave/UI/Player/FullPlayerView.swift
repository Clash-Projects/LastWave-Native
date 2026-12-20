import SwiftUI
import UIKit

public struct FullPlayerView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(AppSettingsStore.self) private var settings

    let theme: ResolvedTheme
    var namespace: Namespace.ID
    var onOpenEQ: () -> Void
    var onOpenJam: () -> Void
    var onDismiss: () -> Void

    @State private var showLyrics = false
    @State private var showQueue = false
    @State private var showSignalPath = false
    @State private var showLyricShare = false
    @State private var showTagEditor = false
    @State private var showAddToPlaylist = false
    @State private var showArtworkOverCanvas = false
    @State private var seekFlashText: String?
    @State private var seekFlashIsForward = true
    @State private var seekFlashTask: Task<Void, Never>?

    private var isCanvasShowing: Bool {
        settings.canvasVideoEnabled && settings.qualityTier != .dataSaver && player.canvasVideoURL != nil && !showLyrics
    }

    public var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()

            if !isCanvasShowing {
                MeshArtworkBackground(
                    paletteHexes: player.artworkPaletteHexes,
                    pulseLevel: player.rhythmBassLevel,
                    amoled: settings.amoledPureBlack
                )
                .ignoresSafeArea()
                .transition(.opacity)
            }

            if isCanvasShowing, let videoURL = player.canvasVideoURL {
                CanvasVideoBackgroundView(url: videoURL)
                    .ignoresSafeArea()
                    .transition(.opacity)
                    .overlay(
                        LinearGradient(
                            stops: [
                                .init(color: .black.opacity(0.55), location: 0.0),
                                .init(color: .black.opacity(0.14), location: 0.28),
                                .init(color: .black.opacity(0.16), location: 0.50),
                                .init(color: .black.opacity(0.68), location: 0.78),
                                .init(color: .black.opacity(0.90), location: 1.0),
                            ],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                        .ignoresSafeArea()
                    )
            }

            VStack(spacing: 14) {
                topBar

                if showLyrics {
                    SyncedLyricsView(theme: theme) { showLyricShare = true }
                        .frame(maxHeight: .infinity)
                } else if isCanvasShowing && !showArtworkOverCanvas {
                    Spacer(minLength: 16)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .contentShape(Rectangle())
                        .overlay { doubleTapSeekOverlay(allowCanvasToggle: false) }
                        .overlay { seekFlashOverlay }
                        .overlay(alignment: .bottomLeading) {
                            floatingCanvasArtworkBadge
                                .padding(.horizontal, 24)
                                .padding(.bottom, 8)
                        }
                        .gesture(artworkSwipeSkipGesture)
                } else {
                    artworkStage
                }

                trackInfoAndBadges

                WavyProgressBar(
                    progress: player.state.progressFraction,
                    durationMs: player.state.durationMs,
                    positionMs: player.state.positionMs,
                    isPlaying: player.state.isPlaying,
                    accent: theme.accent,
                    secondary: theme.secondary,
                    sponsorMarkers: player.sponsorMarkerFractions
                ) { frac in
                    player.seek(toFraction: frac)
                }
                .padding(.horizontal, 24)

                transportControls

                bottomDeckBar
            }
            .padding(.top, 12)
            .padding(.bottom, 24)
        }
        .foregroundStyle(.white)
        .animation(.easeInOut(duration: 0.45), value: isCanvasShowing)
        .onAppear { updateIdleTimer() }
        .onDisappear { seekFlashTask?.cancel(); UIApplication.shared.isIdleTimerDisabled = false }
        .onChange(of: showLyrics) { _, _ in updateIdleTimer() }
        .onChange(of: isCanvasShowing) { _, _ in updateIdleTimer() }
        .onChange(of: settings.keepScreenAwakeInLyrics) { _, _ in updateIdleTimer() }
        .sheet(isPresented: $showQueue) { QueueSheetView(theme: theme) }
        .sheet(isPresented: $showSignalPath) { SignalPathSheet(theme: theme) }
        .sheet(isPresented: $showLyricShare) { LyricQuoteShareView(theme: theme) }
        .sheet(isPresented: $showAddToPlaylist) {
            if let track = player.state.current {
                AddToPlaylistSheet(track: track, theme: theme)
            }
        }
        .sheet(isPresented: $showTagEditor) {
            if let track = player.state.current, let dl = library.localDownload(for: track) {
                NavigationStack { TagEditorView(initialFilePath: dl.filePath, theme: theme) }
            }
        }
        .gesture(
            DragGesture(minimumDistance: 36).onEnded { value in
                if value.translation.height > 110 && abs(value.translation.width) < 90 { onDismiss() }
            }
        )
    }

    private var artworkSwipeSkipGesture: some Gesture {
        DragGesture(minimumDistance: 34).onEnded { value in
            guard abs(value.translation.width) > abs(value.translation.height) else { return }
            if value.translation.width < -65 { UIHaptics.firmTap(); player.skipNext() }
            else if value.translation.width > 65 { UIHaptics.firmTap(); player.skipPrevious() }
        }
    }

    private func updateIdleTimer() {
        UIApplication.shared.isIdleTimerDisabled = settings.keepScreenAwakeInLyrics && (showLyrics || isCanvasShowing)
    }

    private func triggerDoubleTapSeek(deltaMs: Int64) {
        let dur = player.state.durationMs
        let raw = player.state.positionMs + deltaMs
        let target = dur > 0 ? max(0, min(dur, raw)) : max(0, raw)
        UIHaptics.firmTap()
        player.seek(toMs: target)
        seekFlashIsForward = deltaMs >= 0
        withAnimation(.spring(duration: 0.22)) {
            seekFlashText = deltaMs >= 0 ? "+10s" : "-10s"
        }
        seekFlashTask?.cancel()
        seekFlashTask = Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(700))
            guard !Task.isCancelled else { return }
            withAnimation(.easeOut(duration: 0.25)) { seekFlashText = nil }
        }
    }

    private func doubleTapSeekOverlay(allowCanvasToggle: Bool) -> some View {
        HStack(spacing: 0) {
            Color.clear
                .contentShape(Rectangle())
                .onTapGesture(count: 2) { triggerDoubleTapSeek(deltaMs: -10_000) }
                .onTapGesture(count: 1) {
                    if allowCanvasToggle && isCanvasShowing {
                        UIHaptics.softTap()
                        withAnimation(ExpressiveMotion.spring) { showArtworkOverCanvas = false }
                    }
                }
            Color.clear
                .contentShape(Rectangle())
                .onTapGesture(count: 2) { triggerDoubleTapSeek(deltaMs: 10_000) }
                .onTapGesture(count: 1) {
                    if allowCanvasToggle && isCanvasShowing {
                        UIHaptics.softTap()
                        withAnimation(ExpressiveMotion.spring) { showArtworkOverCanvas = false }
                    }
                }
        }
    }

    @ViewBuilder
    private var seekFlashOverlay: some View {
        if let text = seekFlashText {
            HStack {
                if seekFlashIsForward { Spacer() }
                VStack(spacing: 4) {
                    Image(systemName: seekFlashIsForward ? "goforward.10" : "gobackward.10")
                        .font(.title2.weight(.bold))
                    Text(text)
                        .font(.caption.bold().monospacedDigit())
                }
                .foregroundStyle(.white)
                .padding(.horizontal, 18)
                .padding(.vertical, 14)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                .padding(.horizontal, 36)
                if !seekFlashIsForward { Spacer() }
            }
            .allowsHitTesting(false)
            .transition(.opacity.combined(with: .scale(scale: 0.88)))
        }
    }

    private var topBar: some View {
        HStack {
            Button(action: onDismiss) {
                Image(systemName: "chevron.down")
                    .font(.title3.weight(.semibold))
                    .frame(width: 44, height: 44)
            }
            .accessibilityLabel("Collapse Player")

            Spacer()

            VStack(spacing: 2) {
                Text(player.state.sourceLabel.uppercased())
                    .font(.system(size: 10, weight: .bold))
                    .foregroundStyle(.white.opacity(0.75))
                if player.state.isCrossfading || player.state.deckBlendTelemetry.isActive {
                    HStack(spacing: 4) {
                        Image(systemName: "arrow.triangle.merge")
                        Text("AUTOMIX \(Int(player.state.deckBlendTelemetry.progress * 100))%")
                    }
                    .font(.system(size: 9, weight: .bold))
                    .foregroundStyle(theme.accent)
                }
            }

            Spacer()

            HStack(spacing: 2) {
                AirPlayRouteButton(tintColor: .white, activeTintColor: UIColor(theme.accent))
                    .frame(width: 32, height: 32)

                Menu {
                    if let track = player.state.current {
                        Button("Start Radio", systemImage: "dot.radiowaves.left.and.right") { UIHaptics.heavyBeat(); player.startRadio(from: track) }
                        Button("Add to Playlist", systemImage: "text.badge.plus") { UIHaptics.tap(); showAddToPlaylist = true }
                    }
                    Divider()
                    Button("Equalizer & AutoEQ", systemImage: "slider.vertical.3") { UIHaptics.tap(); onOpenEQ() }
                    Button("Listen Together", systemImage: "person.2.wave.2") { UIHaptics.tap(); onOpenJam() }
                    if let track = player.state.current,
                       let vid = track.videoId, !vid.isEmpty,
                       let shareURL = URL(string: "https://music.youtube.com/watch?v=\(vid)") {
                        ShareLink(item: shareURL, message: Text("\(track.title) — \(track.artist)")) {
                            Label("Share Song Link", systemImage: "link")
                        }
                    }
                    Button("Share Lyric Card", systemImage: "square.and.arrow.up") { UIHaptics.tap(); showLyricShare = true }
                    Divider()
                    Menu("Sleep Timer", systemImage: "moon.zzz") {
                        ForEach([5, 15, 30, 45, 60], id: \.self) { mins in
                            Button("\(mins) minutes") { UIHaptics.success(); player.setSleepTimer(minutes: mins) }
                        }
                        Button("End of track") { UIHaptics.success(); player.setSleepAtEndOfTrack(true) }
                        if player.state.sleepTimerRemainingMs != nil || player.state.sleepAtEndOfTrack {
                            Button("Cancel Timer", role: .destructive) { UIHaptics.warning(); player.cancelSleepTimer() }
                        }
                    }
                    if let track = player.state.current, library.isDownloaded(track) {
                        Button("Edit Tags", systemImage: "tag") { UIHaptics.tap(); showTagEditor = true }
                    } else if let track = player.state.current {
                        Button("Download Offline", systemImage: "arrow.down.circle") { UIHaptics.tap(); library.downloadTrack(track) }
                    }
                } label: {
                    Image(systemName: "ellipsis.circle")
                        .font(.title3)
                        .frame(width: 40, height: 40)
                }
            }
        }
        .padding(.horizontal, 12)
    }

    private var floatingCanvasArtworkBadge: some View {
        Button {
            UIHaptics.softTap()
            withAnimation(ExpressiveMotion.spring) { showArtworkOverCanvas.toggle() }
        } label: {
            HStack(spacing: 8) {
                AsyncImage(url: player.state.current?.artworkURL.flatMap(URL.init)) { phase in
                    if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                    else { RoundedRectangle(cornerRadius: 8).fill(.white.opacity(0.2)) }
                }
                .frame(width: 34, height: 34)
                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                Text("Canvas")
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(.white)
            }
            .padding(6)
            .padding(.trailing, 6)
            .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    private var artworkStage: some View {
        let track = player.state.current
        return VStack {
            AsyncImage(url: track?.artworkURL.flatMap(URL.init)) { phase in
                if let img = phase.image {
                    img.resizable().aspectRatio(contentMode: .fill)
                } else {
                    RoundedRectangle(cornerRadius: 28).fill(.white.opacity(0.12))
                        .overlay(Image(systemName: "music.note").font(.system(size: 56)).foregroundStyle(.white.opacity(0.45)))
                }
            }
            .frame(maxWidth: 320, maxHeight: 320)
            .aspectRatio(1, contentMode: .fit)
            .clipShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
            .shadow(color: .black.opacity(0.42), radius: 28, x: 0, y: 16)
            .scaleEffect(player.state.isPlaying ? (1.0 + CGFloat(player.rhythmBassLevel) * 0.025) : 0.92)
            .animation(ExpressiveMotion.spring, value: player.state.isPlaying)
            .matchedGeometryEffect(id: "playerArtwork", in: namespace)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .padding(.horizontal, 28)
        .contentShape(Rectangle())
        .overlay { doubleTapSeekOverlay(allowCanvasToggle: true) }
        .overlay { seekFlashOverlay }
        .gesture(artworkSwipeSkipGesture)
    }

    private var trackInfoAndBadges: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .center) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(player.state.current?.title ?? "Nothing Playing")
                        .font(.title2.bold())
                        .lineLimit(1)
                    Text(player.state.current?.artist ?? "LastWave")
                        .font(.subheadline)
                        .foregroundStyle(.white.opacity(0.78))
                        .lineLimit(1)
                }
                Spacer()
                Button {
                    let willLike = !(player.state.current.map { library.isLiked($0) } ?? false)
                    if willLike { UIHaptics.heavyBeat() } else { UIHaptics.softTap() }
                    player.toggleFavoriteCurrent()
                } label: {
                    let liked = player.state.current.map { library.isLiked($0) } ?? false
                    Image(systemName: liked ? "heart.fill" : "heart")
                        .font(.title2)
                        .foregroundStyle(liked ? theme.accent : .white)
                        .frame(width: 48, height: 48)
                }
                .accessibilityLabel("Favorite")
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    Button { UIHaptics.tap(); showSignalPath = true } label: {
                        let badge = player.state.qualityBadge
                        HStack(spacing: 4) {
                            Image(systemName: badge.isExternalDAC ? "cable.connector" : "waveform")
                            Text(badge.detailSummary)
                        }
                        .font(.system(size: 10, weight: .bold))
                        .padding(.horizontal, 10).padding(.vertical, 5)
                        .background(badge.isHiRes || badge.isLossless ? theme.accent.opacity(0.26) : .white.opacity(0.16), in: Capsule())
                        .foregroundStyle(badge.isHiRes || badge.isLossless ? theme.accent : .white)
                    }

                    Button {
                        settings.canvasVideoEnabled.toggle()
                        UIHaptics.toggle(isOn: settings.canvasVideoEnabled)
                        Task { await player.refreshCanvas() }
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: settings.canvasVideoEnabled ? "play.rectangle.fill" : "play.rectangle")
                            Text("Canvas")
                        }
                        .font(.system(size: 10, weight: .bold))
                        .padding(.horizontal, 10).padding(.vertical, 5)
                        .background(isCanvasShowing ? theme.accent.opacity(0.26) : .white.opacity(0.14), in: Capsule())
                        .foregroundStyle(isCanvasShowing ? theme.accent : .white)
                    }

                    Button {
                        let nextEnabled = !settings.musicHaptics.enabled
                        if nextEnabled { UIHaptics.doublePulse() } else { UIHaptics.toggle(isOn: false) }
                        player.toggleMusicHaptics()
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: settings.musicHaptics.enabled ? "iphone.radiowaves.left.and.right" : "iphone")
                            Text("Haptics")
                        }
                        .font(.system(size: 10, weight: .bold))
                        .padding(.horizontal, 10).padding(.vertical, 5)
                        .background(settings.musicHaptics.enabled ? theme.accent.opacity(0.26) : .white.opacity(0.14), in: Capsule())
                        .foregroundStyle(settings.musicHaptics.enabled ? theme.accent : .white)
                    }

                    Button { UIHaptics.tap(); onOpenEQ() } label: {
                        HStack(spacing: 4) {
                            Image(systemName: "slider.vertical.3")
                            Text("EQ")
                        }
                        .font(.system(size: 10, weight: .bold))
                        .padding(.horizontal, 10).padding(.vertical, 5)
                        .background(.white.opacity(0.14), in: Capsule())
                        .foregroundStyle(.white)
                    }

                    if let rem = player.state.sleepTimerRemainingMs {
                        Label(formatDurationMs(rem), systemImage: "moon.zzz.fill")
                            .font(.system(size: 10, weight: .bold).monospacedDigit())
                            .padding(.horizontal, 10).padding(.vertical, 5)
                            .background(.white.opacity(0.16), in: Capsule())
                    } else if player.state.sleepAtEndOfTrack {
                        Label("End of track", systemImage: "moon.zzz.fill")
                            .font(.system(size: 10, weight: .bold))
                            .padding(.horizontal, 10).padding(.vertical, 5)
                            .background(.white.opacity(0.16), in: Capsule())
                    }
                }
            }
        }
        .padding(.horizontal, 24)
    }

    private var transportControls: some View {
        HStack(spacing: 28) {
            Button { UIHaptics.selection(); player.toggleShuffle() } label: {
                Image(systemName: "shuffle")
                    .font(.title3)
                    .foregroundStyle(player.state.shuffleEnabled ? theme.accent : .white.opacity(0.75))
                    .frame(width: 44, height: 44)
            }
            .accessibilityLabel("Shuffle")

            Button { UIHaptics.firmTap(); player.skipPrevious() } label: {
                Image(systemName: "backward.fill").font(.title).frame(width: 48, height: 48)
            }
            .accessibilityLabel("Previous")

            Button { UIHaptics.firmTap(intensity: 0.96); player.togglePlayPause() } label: {
                Group {
                    if player.state.isBuffering {
                        ProgressView()
                            .tint(theme.accent.contrastingForeground)
                            .scaleEffect(1.2)
                    } else {
                        Image(systemName: player.state.isPlaying ? "pause.fill" : "play.fill")
                            .font(.system(size: 32, weight: .bold))
                            .foregroundStyle(theme.accent.contrastingForeground)
                    }
                }
                .frame(width: 72, height: 72)
                .background(theme.accent, in: Circle())
                .shadow(color: theme.accent.opacity(0.4), radius: 18, y: 6)
            }
            .pressScaleFeedback()
            .accessibilityLabel(player.state.isPlaying ? "Pause" : "Play")

            Button { UIHaptics.firmTap(); player.skipNext() } label: {
                Image(systemName: "forward.fill").font(.title).frame(width: 48, height: 48)
            }
            .accessibilityLabel("Next")

            Button { UIHaptics.selection(); player.cycleRepeat() } label: {
                Image(systemName: player.state.repeatMode.systemImage)
                    .font(.title3)
                    .foregroundStyle(player.state.repeatMode != .off ? theme.accent : .white.opacity(0.75))
                    .frame(width: 44, height: 44)
            }
            .accessibilityLabel("Repeat")
        }
    }

    private var bottomDeckBar: some View {
        HStack(spacing: 16) {
            Button {
                UIHaptics.tap()
                withAnimation(ExpressiveMotion.spring) { showLyrics.toggle() }
            } label: {
                Label("Lyrics", systemImage: showLyrics ? "quote.bubble.fill" : "quote.bubble")
                    .font(.caption.weight(.semibold))
                    .padding(.horizontal, 14).padding(.vertical, 9)
                    .background(showLyrics ? .white.opacity(0.28) : .white.opacity(0.12), in: Capsule())
            }

            Button { UIHaptics.tap(); showSignalPath = true } label: {
                Label("Audio", systemImage: "hifispeaker")
                    .font(.caption.weight(.semibold))
                    .padding(.horizontal, 14).padding(.vertical, 9)
                    .background(.white.opacity(0.12), in: Capsule())
            }

            Button { UIHaptics.tap(); showQueue = true } label: {
                Label("Queue", systemImage: "list.bullet")
                    .font(.caption.weight(.semibold))
                    .padding(.horizontal, 14).padding(.vertical, 9)
                    .background(.white.opacity(0.12), in: Capsule())
            }
        }
        .padding(.horizontal, 16)
    }
}

/// Alias exposing NowPlayingView name for callers referencing the Android screen naming.
public typealias NowPlayingView = FullPlayerView
