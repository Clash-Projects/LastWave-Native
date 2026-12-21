import SwiftUI
import UIKit

public struct FullPlayerView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(AppSettingsStore.self) private var settings
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.lastWaveDeviceProfile) private var deviceProfile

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
        GeometryReader { geo in
            let isSplit = (geo.size.width > geo.size.height) && (deviceProfile.prefersSideBySidePlayer || geo.size.width >= 540)
            let isCompactHeight = geo.size.height < 500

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
                                    .init(color: .black.opacity(0.58), location: 0.0),
                                    .init(color: .black.opacity(0.14), location: 0.28),
                                    .init(color: .black.opacity(0.18), location: 0.48),
                                    .init(color: .black.opacity(0.72), location: 0.74),
                                    .init(color: .black.opacity(0.92), location: 1.0),
                                ],
                                startPoint: .top,
                                endPoint: .bottom
                            )
                            .ignoresSafeArea()
                        )
                        .overlay {
                            if isSplit {
                                LinearGradient(
                                    stops: [
                                        .init(color: .black.opacity(0.12), location: 0.0),
                                        .init(color: .black.opacity(0.58), location: 0.52),
                                        .init(color: .black.opacity(0.76), location: 1.0),
                                    ],
                                    startPoint: .leading,
                                    endPoint: .trailing
                                )
                                .ignoresSafeArea()
                            }
                        }
                }

                if isSplit {
                    splitLayout(size: geo.size, isCompactHeight: isCompactHeight)
                        .frame(width: geo.size.width, height: geo.size.height)
                } else {
                    portraitLayout(maxSize: geo.size)
                        .frame(width: geo.size.width, height: geo.size.height)
                }
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
        .foregroundStyle(.white)
        .animation(reduceMotion ? nil : .easeInOut(duration: 0.45), value: isCanvasShowing)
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

    private func portraitLayout(maxSize: CGSize) -> some View {
        let isShortPhone = maxSize.height < 690
        let heightBound = isShortPhone ? maxSize.height * 0.36 : maxSize.height * 0.44
        let artMax = min(deviceProfile.artworkMaxSize, max(196, min(maxSize.width - (deviceProfile.horizontalPadding * 2 + 16), heightBound)))
        let controlsCap: CGFloat = deviceProfile.isPad ? 540 : .infinity

        return VStack(spacing: isShortPhone ? 8 : 14) {
            topBar(compact: isShortPhone)

            if showLyrics {
                SyncedLyricsView(theme: theme) { showLyricShare = true }
                    .frame(maxWidth: deviceProfile.isPad ? 680 : .infinity, maxHeight: .infinity)
            } else if isCanvasShowing && !showArtworkOverCanvas {
                canvasOpenStage
            } else {
                artworkStage(maxDimension: artMax, horizontalPadding: deviceProfile.horizontalPadding + 4)
            }

            VStack(spacing: isShortPhone ? 8 : 12) {
                trackInfoAndBadges(compact: isShortPhone)

                if settings.spectrumVisualizerEnabled && !showLyrics {
                    SpectrumVisualizerView(
                        levels: player.spectrumLevels,
                        accent: theme.accent,
                        secondary: theme.secondary,
                        isPlaying: player.state.isPlaying,
                        overCanvas: isCanvasShowing
                    )
                    .padding(.horizontal, deviceProfile.horizontalPadding + 4)
                }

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
                .frame(maxWidth: .infinity)
                .padding(.horizontal, isShortPhone ? deviceProfile.horizontalPadding : 20)

                transportControls(compact: isShortPhone)

                bottomDeckBar(compact: isShortPhone)
            }
            .frame(maxWidth: controlsCap)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .padding(.top, isShortPhone ? 4 : 8)
        .padding(.bottom, isShortPhone ? 8 : 16)
    }

    private func splitLayout(size: CGSize, isCompactHeight: Bool) -> some View {
        let leftWidth = min(max(220, size.width * (deviceProfile.isPad ? 0.44 : 0.42)), deviceProfile.isPad ? 460 : 360)
        let artMaxDim = max(148, min(deviceProfile.artworkMaxSize, size.height - (isCompactHeight ? (showLyrics ? 150 : 98) : 164)))

        return VStack(spacing: isCompactHeight ? 6 : 12) {
            topBar(compact: isCompactHeight)

            HStack(spacing: isCompactHeight ? 20 : 34) {
                VStack(spacing: 10) {
                    if isCanvasShowing && !showArtworkOverCanvas {
                        canvasOpenStage
                    } else {
                        artworkStage(maxDimension: artMaxDim, horizontalPadding: 8)
                    }

                    if showLyrics && isCompactHeight {
                        HStack(spacing: 10) {
                            VStack(alignment: .leading, spacing: 1) {
                                Text(player.state.current?.title ?? "Nothing Playing")
                                    .font(.caption.weight(.bold))
                                    .lineLimit(1)
                                Text(player.state.current?.artist ?? "LastWave")
                                    .font(.caption2)
                                    .foregroundStyle(.white.opacity(0.75))
                                    .lineLimit(1)
                            }
                            Spacer()
                            Button {
                                UIHaptics.firmTap()
                                player.togglePlayPause()
                            } label: {
                                Image(systemName: player.state.isPlaying ? "pause.fill" : "play.fill")
                                    .font(.subheadline.weight(.bold))
                                    .foregroundStyle(theme.accent.contrastingForeground)
                                    .frame(width: 44, height: 44)
                                    .background(theme.accent, in: Circle())
                            }
                            .pressScaleFeedback(scale: 0.90)
                            .accessibilityLabel(player.state.isPlaying ? "Pause" : "Play")
                        }
                        .padding(.horizontal, 10)
                    }
                }
                .frame(width: leftWidth)
                .frame(maxHeight: .infinity)

                VStack(spacing: isCompactHeight ? 8 : 14) {
                    if showLyrics {
                        SyncedLyricsView(theme: theme) { showLyricShare = true }
                            .frame(maxHeight: .infinity)

                        if !isCompactHeight {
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
                            .padding(.horizontal, 8)
                            transportControls(compact: true)
                        }
                        bottomDeckBar(compact: isCompactHeight)
                    } else {
                        Spacer(minLength: 0)
                        trackInfoAndBadges(compact: isCompactHeight)
                        if settings.spectrumVisualizerEnabled && !isCompactHeight {
                            SpectrumVisualizerView(
                                levels: player.spectrumLevels,
                                accent: theme.accent,
                                secondary: theme.secondary,
                                isPlaying: player.state.isPlaying,
                                overCanvas: isCanvasShowing
                            )
                            .padding(.horizontal, 8)
                        }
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
                        .padding(.horizontal, 8)
                        transportControls(compact: isCompactHeight)
                        Spacer(minLength: 0)
                        bottomDeckBar(compact: isCompactHeight)
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            .padding(.horizontal, 20)
        }
        .padding(.top, isCompactHeight ? 6 : 12)
        .padding(.bottom, isCompactHeight ? 10 : 22)
    }

    private var canvasOpenStage: some View {
        Spacer(minLength: 16)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .contentShape(Rectangle())
            .overlay { doubleTapSeekOverlay(allowCanvasToggle: false) }
            .overlay { seekFlashOverlay }
            .overlay(alignment: .bottomLeading) {
                floatingCanvasArtworkBadge
                    .padding(.horizontal, 20)
                    .padding(.bottom, 8)
            }
            .gesture(artworkSwipeSkipGesture)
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
        withAnimation(reduceMotion ? nil : .spring(duration: 0.22)) {
            seekFlashText = deltaMs >= 0 ? "+10s" : "-10s"
        }
        seekFlashTask?.cancel()
        seekFlashTask = Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(700))
            guard !Task.isCancelled else { return }
            withAnimation(reduceMotion ? nil : .easeOut(duration: 0.25)) { seekFlashText = nil }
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
                        withAnimation(reduceMotion ? nil : ExpressiveMotion.spring) { showArtworkOverCanvas = false }
                    }
                }
            Color.clear
                .contentShape(Rectangle())
                .onTapGesture(count: 2) { triggerDoubleTapSeek(deltaMs: 10_000) }
                .onTapGesture(count: 1) {
                    if allowCanvasToggle && isCanvasShowing {
                        UIHaptics.softTap()
                        withAnimation(reduceMotion ? nil : ExpressiveMotion.spring) { showArtworkOverCanvas = false }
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
                .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(.white.opacity(0.24), lineWidth: 0.8))
                .padding(.horizontal, 36)
                if !seekFlashIsForward { Spacer() }
            }
            .allowsHitTesting(false)
            .transition(.opacity.combined(with: .scale(scale: 0.88)))
        }
    }

    private func topBar(compact: Bool) -> some View {
        let barH: CGFloat = compact ? 38 : 44
        return HStack(spacing: 6) {
            HStack {
                Button(action: onDismiss) {
                    Image(systemName: "chevron.down")
                        .font(.title3.weight(.semibold))
                        .foregroundStyle(.white)
                        .frame(width: 44, height: barH)
                        .contentShape(Rectangle())
                }
                .pressScaleFeedback(scale: 0.90)
                .accessibilityLabel("Collapse Player")
                .accessibilityHint("Return to main tabs")
                Spacer(minLength: 0)
            }
            .frame(width: 90, alignment: .leading)
            .layoutPriority(1)

            VStack(spacing: 2) {
                Text(player.state.sourceLabel.uppercased())
                    .font(.system(size: 10, weight: .bold))
                    .tracking(1.1)
                    .foregroundStyle(.white.opacity(0.80))
                    .lineLimit(1)
                    .truncationMode(.tail)
                if player.state.isCrossfading || player.state.deckBlendTelemetry.isActive {
                    HStack(spacing: 4) {
                        Image(systemName: "arrow.triangle.merge")
                        Text("AUTOMIX \(Int(player.state.deckBlendTelemetry.progress * 100))%")
                    }
                    .font(.system(size: 9, weight: .bold).monospacedDigit())
                    .foregroundStyle(theme.accent)
                    .lineLimit(1)
                }
            }
            .frame(maxWidth: .infinity)
            .layoutPriority(0)

            HStack(spacing: 2) {
                AirPlayRouteButton(tintColor: .white, activeTintColor: UIColor(theme.accent))
                    .frame(width: 44, height: barH)
                    .accessibilityLabel("AirPlay & Output Route")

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
                        .foregroundStyle(.white)
                        .frame(width: 44, height: barH)
                        .contentShape(Rectangle())
                }
                .menuStyle(.button)
                .buttonStyle(.plain)
                .accessibilityLabel("More Track Options")
            }
            .frame(width: 90, alignment: .trailing)
            .layoutPriority(1)
        }
        .shadow(color: .black.opacity(0.28), radius: 4, y: 1)
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 14)
    }

    private var floatingCanvasArtworkBadge: some View {
        Button {
            UIHaptics.softTap()
            withAnimation(reduceMotion ? nil : ExpressiveMotion.spring) { showArtworkOverCanvas.toggle() }
        } label: {
            HStack(spacing: 8) {
                AsyncImage(url: player.state.current?.artworkURL.flatMap(URL.init)) { phase in
                    if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                    else { RoundedRectangle(cornerRadius: 8).fill(.white.opacity(0.2)) }
                }
                .frame(width: 34, height: 34)
                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                VStack(alignment: .leading, spacing: 1) {
                    Text("Canvas")
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(.white)
                        .lineLimit(1)
                    Text("Show cover")
                        .font(.system(size: 9, weight: .medium))
                        .foregroundStyle(.white.opacity(0.72))
                        .lineLimit(1)
                }
            }
            .padding(6)
            .padding(.trailing, 8)
            .frame(minHeight: 44)
            .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: LastWaveRadius.row, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.row, style: .continuous).strokeBorder(.white.opacity(0.26), lineWidth: 0.75))
            .shadow(color: .black.opacity(0.32), radius: 12, y: 6)
        }
        .pressScaleFeedback(scale: 0.94)
        .accessibilityLabel("Show album artwork over Canvas")
        .accessibilityHint("Double-tap to bring the album cover forward")
    }

    private func artworkStage(maxDimension: CGFloat, horizontalPadding: CGFloat) -> some View {
        let track = player.state.current
        let pulseScale: CGFloat = player.state.isPlaying
            ? (reduceMotion ? 1.0 : 1.0 + CGFloat(player.rhythmBassLevel) * 0.025)
            : 0.90

        return VStack(spacing: 8) {
            AsyncImage(url: track?.artworkURL.flatMap(URL.init)) { phase in
                if let img = phase.image {
                    img.resizable().aspectRatio(contentMode: .fill)
                } else {
                    RoundedRectangle(cornerRadius: LastWaveRadius.artworkHero, style: .continuous)
                        .fill(.white.opacity(0.12))
                        .overlay(Image(systemName: "music.note").font(.system(size: 56)).foregroundStyle(.white.opacity(0.45)))
                }
            }
            .frame(maxWidth: maxDimension, maxHeight: maxDimension)
            .aspectRatio(1, contentMode: .fit)
            .clipShape(RoundedRectangle(cornerRadius: LastWaveRadius.artworkHero, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: LastWaveRadius.artworkHero, style: .continuous)
                    .strokeBorder(.white.opacity(0.18), lineWidth: 0.85)
            )
            .shadow(color: .black.opacity(0.48), radius: 30, x: 0, y: 18)
            .shadow(color: theme.accent.opacity(player.state.isPlaying ? 0.16 : 0.0), radius: 26, y: 8)
            .scaleEffect(pulseScale)
            .animation(reduceMotion ? nil : ExpressiveMotion.spring, value: player.state.isPlaying)
            .matchedGeometryEffect(id: "playerArtwork", in: namespace)

            if isCanvasShowing && showArtworkOverCanvas {
                Text("Tap artwork to return to Canvas")
                    .font(.caption2.weight(.medium))
                    .foregroundStyle(.white.opacity(0.78))
                    .padding(.horizontal, 12)
                    .padding(.vertical, 5)
                    .background(.white.opacity(0.12), in: Capsule())
                    .overlay(Capsule().strokeBorder(.white.opacity(0.20), lineWidth: 0.65))
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .padding(.horizontal, horizontalPadding)
        .contentShape(Rectangle())
        .overlay { doubleTapSeekOverlay(allowCanvasToggle: true) }
        .overlay { seekFlashOverlay }
        .gesture(artworkSwipeSkipGesture)
    }

    private func trackInfoAndBadges(compact: Bool) -> some View {
        VStack(alignment: .leading, spacing: compact ? 6 : 10) {
            HStack(alignment: .center, spacing: 10) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(player.state.current?.title ?? "Nothing Playing")
                        .font(compact ? .title3.bold() : .title2.bold())
                        .lineLimit(1)
                    Text(player.state.current?.artist ?? "LastWave")
                        .font(.subheadline)
                        .foregroundStyle(.white.opacity(0.80))
                        .lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .layoutPriority(0)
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
                        .contentShape(Rectangle())
                }
                .pressScaleFeedback(scale: 0.88)
                .accessibilityLabel(player.state.current.map { library.isLiked($0) ? "Unlike Song" : "Like Song" } ?? "Like Song")
            }
            .padding(.horizontal, compact ? 8 : 20)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    Button { UIHaptics.tap(); showSignalPath = true } label: {
                        let badge = player.state.qualityBadge
                        HStack(spacing: 5) {
                            Image(systemName: badge.isExternalDAC ? "cable.connector" : "waveform")
                            Text(badge.detailSummary).lineLimit(1)
                        }
                        .font(.system(size: 10, weight: .bold))
                        .padding(.horizontal, 11)
                        .padding(.vertical, 6)
                        .background(badge.isHiRes || badge.isLossless ? theme.accent.opacity(0.24) : .white.opacity(0.16), in: Capsule())
                        .overlay(Capsule().strokeBorder((badge.isHiRes || badge.isLossless ? theme.accent : .white).opacity(0.28), lineWidth: 0.7))
                        .foregroundStyle(badge.isHiRes || badge.isLossless ? theme.accent : .white)
                        .frame(minHeight: 36)
                        .contentShape(Capsule())
                    }
                    .pressScaleFeedback(scale: 0.94)
                    .accessibilityLabel("Signal Path: \(player.state.qualityBadge.detailSummary)")
                    .accessibilityHint("Inspect audio chain, speed, pitch, and automix")

                    Button {
                        settings.canvasVideoEnabled.toggle()
                        UIHaptics.toggle(isOn: settings.canvasVideoEnabled)
                        Task { await player.refreshCanvas() }
                    } label: {
                        HStack(spacing: 5) {
                            Image(systemName: settings.canvasVideoEnabled ? "play.rectangle.fill" : "play.rectangle")
                            Text("Canvas").lineLimit(1)
                        }
                        .font(.system(size: 10, weight: .bold))
                        .padding(.horizontal, 11)
                        .padding(.vertical, 6)
                        .background(isCanvasShowing ? theme.accent.opacity(0.24) : .white.opacity(0.14), in: Capsule())
                        .overlay(Capsule().strokeBorder((isCanvasShowing ? theme.accent : .white).opacity(0.24), lineWidth: 0.7))
                        .foregroundStyle(isCanvasShowing ? theme.accent : .white)
                        .frame(minHeight: 36)
                        .contentShape(Capsule())
                    }
                    .pressScaleFeedback(scale: 0.94)
                    .accessibilityLabel("Looping Video Canvas")
                    .accessibilityValue(settings.canvasVideoEnabled ? "Enabled" : "Disabled")

                    Button {
                        let nextEnabled = !settings.musicHaptics.enabled
                        if nextEnabled { UIHaptics.doublePulse() } else { UIHaptics.toggle(isOn: false) }
                        player.toggleMusicHaptics()
                    } label: {
                        HStack(spacing: 5) {
                            Image(systemName: settings.musicHaptics.enabled ? "iphone.radiowaves.left.and.right" : "iphone")
                            Text("Haptics").lineLimit(1)
                        }
                        .font(.system(size: 10, weight: .bold))
                        .padding(.horizontal, 11)
                        .padding(.vertical, 6)
                        .background(settings.musicHaptics.enabled ? theme.accent.opacity(0.24) : .white.opacity(0.14), in: Capsule())
                        .overlay(Capsule().strokeBorder((settings.musicHaptics.enabled ? theme.accent : .white).opacity(0.24), lineWidth: 0.7))
                        .foregroundStyle(settings.musicHaptics.enabled ? theme.accent : .white)
                        .frame(minHeight: 36)
                        .contentShape(Capsule())
                    }
                    .pressScaleFeedback(scale: 0.94)
                    .accessibilityLabel("Music Haptics")
                    .accessibilityValue(settings.musicHaptics.enabled ? "On" : "Off")

                    Button { UIHaptics.tap(); onOpenEQ() } label: {
                        HStack(spacing: 5) {
                            Image(systemName: "slider.vertical.3")
                            Text(settings.equalizer.enabled ? "EQ On" : "EQ").lineLimit(1)
                        }
                        .font(.system(size: 10, weight: .bold))
                        .padding(.horizontal, 11)
                        .padding(.vertical, 6)
                        .background(settings.equalizer.enabled ? theme.accent.opacity(0.24) : .white.opacity(0.14), in: Capsule())
                        .overlay(Capsule().strokeBorder((settings.equalizer.enabled ? theme.accent : .white).opacity(0.24), lineWidth: 0.7))
                        .foregroundStyle(settings.equalizer.enabled ? theme.accent : .white)
                        .frame(minHeight: 36)
                        .contentShape(Capsule())
                    }
                    .pressScaleFeedback(scale: 0.94)
                    .accessibilityLabel("Equalizer")

                    if let rem = player.state.sleepTimerRemainingMs {
                        Label(formatDurationMs(rem), systemImage: "moon.zzz.fill")
                            .font(.system(size: 10, weight: .bold).monospacedDigit())
                            .padding(.horizontal, 11)
                            .padding(.vertical, 6)
                            .background(.white.opacity(0.16), in: Capsule())
                            .overlay(Capsule().strokeBorder(.white.opacity(0.22), lineWidth: 0.7))
                    } else if player.state.sleepAtEndOfTrack {
                        Label("End of track", systemImage: "moon.zzz.fill")
                            .font(.system(size: 10, weight: .bold))
                            .padding(.horizontal, 11)
                            .padding(.vertical, 6)
                            .background(.white.opacity(0.16), in: Capsule())
                            .overlay(Capsule().strokeBorder(.white.opacity(0.22), lineWidth: 0.7))
                    }
                }
                .padding(.horizontal, compact ? 8 : 20)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func transportControls(compact: Bool) -> some View {
        let playSize: CGFloat = compact ? 58 : 72
        let playIconSize: CGFloat = compact ? 24 : 30

        return HStack(spacing: 0) {
            Button { UIHaptics.selection(); player.toggleShuffle() } label: {
                Image(systemName: "shuffle")
                    .font(.title3)
                    .foregroundStyle(player.state.shuffleEnabled ? theme.accent : .white.opacity(0.76))
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .pressScaleFeedback(scale: 0.90)
            .accessibilityLabel("Shuffle")
            .accessibilityValue(player.state.shuffleEnabled ? "On" : "Off")

            Spacer(minLength: 4)

            Button { UIHaptics.firmTap(); player.skipPrevious() } label: {
                Image(systemName: "backward.fill")
                    .font(compact ? .title2 : .title)
                    .frame(width: 48, height: 48)
                    .contentShape(Rectangle())
            }
            .pressScaleFeedback(scale: 0.88)
            .accessibilityLabel("Previous Track")

            Spacer(minLength: 4)

            Button { UIHaptics.firmTap(intensity: 0.96); player.togglePlayPause() } label: {
                Group {
                    if player.state.isBuffering {
                        ProgressView()
                            .tint(theme.accent.contrastingForeground)
                            .scaleEffect(compact ? 1.05 : 1.2)
                    } else {
                        Image(systemName: player.state.isPlaying ? "pause.fill" : "play.fill")
                            .font(.system(size: playIconSize, weight: .bold))
                            .foregroundStyle(theme.accent.contrastingForeground)
                    }
                }
                .frame(width: playSize, height: playSize)
                .background(theme.accent, in: Circle())
                .overlay(Circle().strokeBorder(.white.opacity(0.24), lineWidth: 0.8))
                .shadow(color: theme.accent.opacity(0.42), radius: 18, y: 6)
            }
            .pressScaleFeedback(scale: 0.92)
            .accessibilityLabel(player.state.isPlaying ? "Pause" : "Play")

            Spacer(minLength: 4)

            Button { UIHaptics.firmTap(); player.skipNext() } label: {
                Image(systemName: "forward.fill")
                    .font(compact ? .title2 : .title)
                    .frame(width: 48, height: 48)
                    .contentShape(Rectangle())
            }
            .pressScaleFeedback(scale: 0.88)
            .accessibilityLabel("Next Track")

            Spacer(minLength: 4)

            Button { UIHaptics.selection(); player.cycleRepeat() } label: {
                Image(systemName: player.state.repeatMode.systemImage)
                    .font(.title3)
                    .foregroundStyle(player.state.repeatMode != .off ? theme.accent : .white.opacity(0.76))
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .pressScaleFeedback(scale: 0.90)
            .accessibilityLabel("Repeat")
            .accessibilityValue(player.state.repeatMode == .off ? "Off" : (player.state.repeatMode == .all ? "All" : "One"))
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, compact ? 8 : 20)
    }

    private func bottomDeckBar(compact: Bool) -> some View {
        HStack(spacing: compact ? 10 : 14) {
            Button {
                UIHaptics.tap()
                withAnimation(reduceMotion ? nil : ExpressiveMotion.spring) { showLyrics.toggle() }
            } label: {
                Label("Lyrics", systemImage: showLyrics ? "quote.bubble.fill" : "quote.bubble")
                    .font(.caption.weight(.semibold))
                    .lineLimit(1)
                    .minimumScaleFactor(0.88)
                    .padding(.horizontal, 14)
                    .frame(minHeight: 44)
                    .background(showLyrics ? theme.accent.opacity(0.28) : .white.opacity(0.14), in: Capsule())
                    .overlay(Capsule().strokeBorder((showLyrics ? theme.accent : .white).opacity(0.24), lineWidth: 0.7))
                    .foregroundStyle(showLyrics ? theme.accent : .white)
                    .contentShape(Capsule())
            }
            .pressScaleFeedback(scale: 0.94)
            .accessibilityLabel("Synced Lyrics")
            .accessibilityValue(showLyrics ? "Shown" : "Hidden")

            Button { UIHaptics.tap(); showSignalPath = true } label: {
                Label("Audio", systemImage: "hifispeaker")
                    .font(.caption.weight(.semibold))
                    .lineLimit(1)
                    .minimumScaleFactor(0.88)
                    .padding(.horizontal, 14)
                    .frame(minHeight: 44)
                    .background(.white.opacity(0.14), in: Capsule())
                    .overlay(Capsule().strokeBorder(.white.opacity(0.20), lineWidth: 0.7))
                    .foregroundStyle(.white)
                    .contentShape(Capsule())
            }
            .pressScaleFeedback(scale: 0.94)
            .accessibilityLabel("Audio and Signal Path")

            Button { UIHaptics.tap(); showQueue = true } label: {
                HStack(spacing: 5) {
                    Image(systemName: "list.bullet")
                    Text(player.state.queue.count > 1 ? "Queue · \(player.state.queue.count)" : "Queue")
                        .monospacedDigit()
                        .lineLimit(1)
                        .minimumScaleFactor(0.88)
                }
                .font(.caption.weight(.semibold))
                .padding(.horizontal, 14)
                .frame(minHeight: 44)
                .background(.white.opacity(0.14), in: Capsule())
                .overlay(Capsule().strokeBorder(.white.opacity(0.20), lineWidth: 0.7))
                .foregroundStyle(.white)
                .contentShape(Capsule())
            }
            .pressScaleFeedback(scale: 0.94)
            .accessibilityLabel("Playback Queue")
            .accessibilityValue("\(player.state.queue.count) tracks")
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, compact ? 8 : 16)
    }
}

/// Alias exposing NowPlayingView name for callers referencing the Android screen naming.
public typealias NowPlayingView = FullPlayerView
