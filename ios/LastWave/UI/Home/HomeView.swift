import SwiftUI

public struct HomeView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(AppSettingsStore.self) private var settings
    @Environment(\.lastWaveBottomClearance) private var bottomClearance
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.lastWaveDeviceProfile) private var deviceProfile
    @ScaledMetric(relativeTo: .body) private var quickPickHeight: CGFloat = 66

    let theme: ResolvedTheme
    var onOpenSettings: () -> Void
    var onOpenJam: () -> Void
    var onOpenEQ: () -> Void

    @State private var selectedMood = "All"
    @State private var trackForPlaylist: PlayableTrack?
    private let moods = ["All", "Energize", "Relax", "Focus", "Workout", "Party"]

    public var body: some View {
        let activeFg = theme.accentOnBackground
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 22) {
                moodFilterRow

                headerQuickActions

                if !library.stats.recentListens.isEmpty {
                    recentStatsBanner
                }

                if player.isLoadingHome && player.homeShelves.isEmpty {
                    homeLoadingSkeletons
                } else if let err = player.homeError, player.homeShelves.isEmpty {
                    ContentUnavailableView {
                        Label("Unable to load Home", systemImage: "wifi.exclamationmark")
                    } description: {
                        Text(err)
                    } actions: {
                        Button("Retry") { Task { await player.refreshHome() } }
                            .buttonStyle(.borderedProminent)
                    }
                } else if player.homeShelves.isEmpty {
                    ContentUnavailableView(
                        "Welcome to LastWave",
                        systemImage: "waveform",
                        description: Text("Search for a song or connect YouTube Music in Settings for personalized Quick Picks.")
                    )
                } else {
                    if let first = filteredShelves.first, !first.items.isEmpty {
                        quickPicksCompactGrid(first)
                    }
                    ForEach(Array(filteredShelves.dropFirst())) { shelf in
                        shelfSection(shelf)
                    }
                }
            }
            .padding(.horizontal, deviceProfile.horizontalPadding)
            .padding(.top, 8)
            .padding(.bottom, bottomClearance)
        }
        .background(theme.background)
        .navigationTitle("LastWave")
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button { UIHaptics.tap(); onOpenEQ() } label: {
                    Image(systemName: "slider.vertical.3")
                        .foregroundStyle(settings.equalizer.enabled ? activeFg : .primary)
                }
                .accessibilityLabel("Equalizer")
                .accessibilityValue(settings.equalizer.enabled ? "On" : "Off")

                Button { UIHaptics.tap(); onOpenJam() } label: {
                    Image(systemName: "person.2.wave.2")
                        .foregroundStyle(player.jamState.isInRoom ? activeFg : .primary)
                }
                .accessibilityLabel("Listen Together")
                .accessibilityValue(player.jamState.isInRoom ? "In room" : "Idle")

                Button { UIHaptics.tap(); onOpenSettings() } label: {
                    Image(systemName: settings.ytIsConnected ? "person.crop.circle.fill" : "gearshape")
                }
                .accessibilityLabel("Profile and Settings")
            }
        }
        .refreshable { await player.refreshHome() }
        .sheet(item: $trackForPlaylist) { t in
            AddToPlaylistSheet(track: t, theme: theme)
        }
    }

    private var filteredShelves: [HomeShelfModel] {
        guard player.selectedMoodChip == nil, selectedMood != "All" else { return player.homeShelves }
        let kw = selectedMood.lowercased()
        let hits = player.homeShelves.filter {
            $0.title.lowercased().contains(kw) ||
            $0.items.contains { $0.title.lowercased().contains(kw) || $0.subtitle.lowercased().contains(kw) }
        }
        return hits.isEmpty ? player.homeShelves : hits
    }

    private var moodFilterRow: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                if !player.homeMoodChips.isEmpty {
                    let allActive = player.selectedMoodChip == nil
                    moodPill(title: "All", active: allActive) {
                        UIHaptics.selection()
                        withAnimation(reduceMotion ? nil : ExpressiveMotion.snappy) { selectedMood = "All" }
                        player.selectMoodChip(nil)
                    }
                    ForEach(player.homeMoodChips) { chip in
                        let active = player.selectedMoodChip?.id == chip.id
                        moodPill(title: chip.title, active: active) {
                            UIHaptics.selection()
                            player.selectMoodChip(active ? nil : chip)
                        }
                    }
                } else {
                    ForEach(moods, id: \.self) { mood in
                        let active = selectedMood == mood
                        moodPill(title: mood, active: active) {
                            if selectedMood != mood { UIHaptics.selection() }
                            withAnimation(reduceMotion ? nil : ExpressiveMotion.snappy) { selectedMood = mood }
                        }
                    }
                }
            }
        }
    }

    private func moodPill(title: String, active: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.caption.weight(.semibold))
                .padding(.horizontal, 14)
                .padding(.vertical, 9)
                .foregroundStyle(active ? theme.accent.contrastingForeground : .primary)
                .background(active ? theme.accent : theme.surfaceElevated.opacity(0.88), in: Capsule())
                .overlay(Capsule().strokeBorder(active ? .clear : theme.hairlineBorder, lineWidth: 0.7))
                .frame(minHeight: 44)
                .contentShape(Capsule())
        }
        .pressScaleFeedback(scale: 0.95)
        .accessibilityAddTraits(active ? .isSelected : [])
    }

    private var headerQuickActions: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 10) {
                quickChip(
                    title: player.jamState.isInRoom ? "Jam Live" : "Listen Together",
                    icon: "dot.radiowaves.left.and.right",
                    active: player.jamState.isInRoom
                ) { UIHaptics.tap(); onOpenJam() }

                quickChip(
                    title: settings.equalizer.enabled ? "EQ Active" : "15-Band EQ",
                    icon: "slider.horizontal.3",
                    active: settings.equalizer.enabled
                ) { UIHaptics.tap(); onOpenEQ() }

                quickChip(
                    title: "Music Haptics",
                    icon: settings.musicHaptics.enabled ? "iphone.radiowaves.left.and.right" : "iphone",
                    active: settings.musicHaptics.enabled
                ) {
                    let next = !settings.musicHaptics.enabled
                    if next { UIHaptics.doublePulse() } else { UIHaptics.toggle(isOn: false) }
                    player.toggleMusicHaptics()
                }

                quickChip(
                    title: "Automix",
                    icon: "arrow.triangle.merge",
                    active: settings.automixEnabled
                ) {
                    settings.automixEnabled.toggle()
                    UIHaptics.toggle(isOn: settings.automixEnabled)
                    player.applyAutomixSettings()
                }
            }
        }
    }

    private func quickChip(title: String, icon: String, active: Bool = false, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Label(title, systemImage: icon)
                .font(.caption.weight(.semibold))
                .padding(.horizontal, 14)
                .padding(.vertical, 9)
                .foregroundStyle(active ? theme.accent.contrastingForeground : .primary)
                .background(active ? theme.accent : theme.surfaceElevated.opacity(0.82), in: Capsule())
                .overlay(Capsule().strokeBorder(active ? .clear : theme.hairlineBorder, lineWidth: 0.7))
                .frame(minHeight: 44)
                .contentShape(Capsule())
        }
        .pressScaleFeedback(scale: 0.95)
        .accessibilityAddTraits(active ? .isSelected : [])
    }

    private var recentStatsBanner: some View {
        let accentFg = theme.accentOnSurface
        return NavigationLink {
            StatsWrappedView(theme: theme)
        } label: {
            HStack(spacing: 14) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("\(library.stats.totalScrobbles)")
                        .font(.title2.bold().monospacedDigit())
                        .foregroundStyle(accentFg)
                    Text("Scrobbles")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Divider().frame(height: 32)
                VStack(alignment: .leading, spacing: 2) {
                    Text("\(library.stats.estimatedMinutes)m")
                        .font(.title2.bold().monospacedDigit())
                        .foregroundStyle(.primary)
                    Text("Listening Time")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Spacer(minLength: 6)
                if let top = library.stats.topTracks.first {
                    VStack(alignment: .trailing, spacing: 2) {
                        Text("Top Track").font(.caption2).foregroundStyle(.secondary)
                        Text(top.title).font(.caption.weight(.semibold)).foregroundStyle(.primary).lineLimit(1)
                    }
                }
                Image(systemName: "chevron.right")
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(.secondary)
            }
            .padding(16)
            .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.12, tintColor: theme.accent)
        }
        .pressScaleFeedback(scale: 0.98)
        .accessibilityLabel("Listening Stats: \(library.stats.totalScrobbles) scrobbles, \(library.stats.estimatedMinutes) minutes")
        .accessibilityHint("Double-tap to open Wrapped and Top Tracks")
    }

    /// Compact 2-row horizontal Quick Picks grid matching LastWave Android HomeScreen.
    private func quickPicksCompactGrid(_ shelf: HomeShelfModel) -> some View {
        let queue = shelf.items.compactMap { $0.toPlayableTrack() }
        let rowHeight = max(62, quickPickHeight)
        let cardW: CGFloat = deviceProfile.isPad ? 292 : (deviceProfile.spec.logicalWidthPt <= 375 ? 252 : 274)
        let rows = [GridItem(.fixed(rowHeight), spacing: 10), GridItem(.fixed(rowHeight), spacing: 10)]
        let accentFg = theme.accentOnSurface

        return VStack(alignment: .leading, spacing: 12) {
            Text(shelf.title)
                .font(.title3.bold())
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHGrid(rows: rows, spacing: 12) {
                    ForEach(shelf.items.prefix(12)) { item in
                        let isPlayingItem = item.videoId != nil && player.state.current?.videoId == item.videoId
                        Button {
                            UIHaptics.tap()
                            if let track = item.toPlayableTrack() {
                                player.playTrack(track, queue: queue, sourceLabel: shelf.title)
                            }
                        } label: {
                            HStack(spacing: 12) {
                                AsyncImage(url: item.artworkURL.flatMap(URL.init)) { phase in
                                    if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                                    else { RoundedRectangle(cornerRadius: LastWaveRadius.artworkThumb).fill(theme.surfaceElevated) }
                                }
                                .frame(width: 50, height: 50)
                                .clipShape(RoundedRectangle(cornerRadius: LastWaveRadius.artworkThumb, style: .continuous))

                                VStack(alignment: .leading, spacing: 2) {
                                    Text(item.title)
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(isPlayingItem ? accentFg : .primary)
                                        .lineLimit(1)
                                    Text(item.subtitle)
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(1)
                                }
                                Spacer(minLength: 4)
                                Image(systemName: isPlayingItem ? "waveform" : "play.fill")
                                    .font(.caption.weight(.bold))
                                    .foregroundStyle(accentFg)
                            }
                            .padding(.horizontal, 10)
                            .frame(width: cardW, height: rowHeight)
                            .background(theme.surface.opacity(0.94), in: RoundedRectangle(cornerRadius: LastWaveRadius.row, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: LastWaveRadius.row, style: .continuous)
                                    .strokeBorder(isPlayingItem ? accentFg.opacity(0.42) : theme.hairlineBorder, lineWidth: isPlayingItem ? 1.0 : 0.7)
                            )
                        }
                        .pressScaleFeedback(scale: 0.97)
                        .accessibilityLabel("\(item.title) by \(item.subtitle)")
                        .accessibilityHint("Double-tap to play, press and hold for queue and download options")
                        .contextMenu {
                            if let track = item.toPlayableTrack() {
                                trackContextMenu(track)
                            }
                        }
                    }
                }
            }
        }
    }

    private var homeLoadingSkeletons: some View {
        let rowHeight = max(62, quickPickHeight)
        return VStack(alignment: .leading, spacing: 20) {
            RoundedRectangle(cornerRadius: 8).fill(theme.surfaceElevated.opacity(0.65)).frame(width: 140, height: 22)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHGrid(rows: [GridItem(.fixed(rowHeight), spacing: 10), GridItem(.fixed(rowHeight), spacing: 10)], spacing: 12) {
                    ForEach(0..<6, id: \.self) { _ in
                        RoundedRectangle(cornerRadius: LastWaveRadius.row, style: .continuous)
                            .fill(theme.surfaceElevated.opacity(0.55))
                            .frame(width: 274, height: rowHeight)
                    }
                }
            }
            RoundedRectangle(cornerRadius: 8).fill(theme.surfaceElevated.opacity(0.65)).frame(width: 180, height: 22)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 14) {
                    ForEach(0..<4, id: \.self) { _ in
                        VStack(alignment: .leading, spacing: 8) {
                            RoundedRectangle(cornerRadius: LastWaveRadius.artworkMedium, style: .continuous)
                                .fill(theme.surfaceElevated.opacity(0.55))
                                .frame(width: 148, height: 148)
                            RoundedRectangle(cornerRadius: 6).fill(theme.surfaceElevated.opacity(0.45)).frame(width: 112, height: 14)
                            RoundedRectangle(cornerRadius: 6).fill(theme.surfaceElevated.opacity(0.35)).frame(width: 80, height: 11)
                        }
                    }
                }
            }
        }
        .redacted(reason: .placeholder)
    }

    @ViewBuilder
    private func trackContextMenu(_ track: PlayableTrack) -> some View {
        Button("Play Next", systemImage: "text.line.first.and.arrowtriangle.forward") { UIHaptics.tap(); player.addToQueueNext(track) }
        Button("Add to Queue", systemImage: "text.append") { UIHaptics.tap(); player.appendToQueue(track) }
        Button("Add to Playlist", systemImage: "text.badge.plus") { UIHaptics.tap(); trackForPlaylist = track }
        Button("Start Radio", systemImage: "dot.radiowaves.left.and.right") { UIHaptics.heavyBeat(); player.startRadio(from: track) }
        Button(library.isLiked(track) ? "Remove Like" : "Like", systemImage: library.isLiked(track) ? "heart.slash" : "heart") {
            if library.isLiked(track) { UIHaptics.softTap() } else { UIHaptics.heavyBeat() }
            library.toggleLike(track)
        }
        if let vid = track.videoId, !vid.isEmpty,
           let shareURL = URL(string: "https://music.youtube.com/watch?v=\(vid)") {
            ShareLink(item: shareURL, message: Text("\(track.title) — \(track.artist)")) {
                Label("Share Song Link", systemImage: "link")
            }
        }
        if library.isDownloaded(track) {
            Button("Remove Download", systemImage: "trash", role: .destructive) { UIHaptics.warning(); library.deleteDownload(trackKey: track.normalizedKey) }
        } else {
            Button("Download Offline", systemImage: "arrow.down.circle") { UIHaptics.tap(); library.downloadTrack(track) }
        }
    }

    private func shelfSection(_ shelf: HomeShelfModel) -> some View {
        let accentFg = theme.accentOnBackground
        let cardSide: CGFloat = deviceProfile.spec.logicalWidthPt <= 375 ? 136 : 148
        return VStack(alignment: .leading, spacing: 12) {
            Text(shelf.title)
                .font(.title3.bold())
            if deviceProfile.isPad {
                let cols = Array(repeating: GridItem(.flexible(), spacing: 14), count: max(2, deviceProfile.gridColumns))
                LazyVGrid(columns: cols, spacing: 16) {
                    ForEach(shelf.items.prefix(max(4, deviceProfile.gridColumns * 2))) { item in
                        shelfItemCard(item, shelf: shelf, cardWidth: nil, accentFg: accentFg)
                    }
                }
            } else {
                ScrollView(.horizontal, showsIndicators: false) {
                    LazyHStack(alignment: .top, spacing: 14) {
                        ForEach(shelf.items) { item in
                            shelfItemCard(item, shelf: shelf, cardWidth: cardSide, accentFg: accentFg)
                        }
                    }
                }
            }
        }
    }

    private func shelfItemCard(_ item: HomeItemModel, shelf: HomeShelfModel, cardWidth: CGFloat?, accentFg: Color) -> some View {
        let isPlayingItem = item.videoId != nil && player.state.current?.videoId == item.videoId
        return Button {
            UIHaptics.tap()
            if let track = item.toPlayableTrack() {
                let queue = shelf.items.compactMap { $0.toPlayableTrack() }
                player.playTrack(track, queue: queue, sourceLabel: shelf.title)
            }
        } label: {
            VStack(alignment: .leading, spacing: 8) {
                Color.clear
                    .aspectRatio(1, contentMode: .fit)
                    .frame(width: cardWidth, height: cardWidth)
                    .overlay {
                        AsyncImage(url: item.artworkURL.flatMap(URL.init)) { phase in
                            if let img = phase.image {
                                img.resizable().aspectRatio(contentMode: .fill)
                            } else {
                                theme.surfaceElevated
                                    .overlay(Image(systemName: "music.note").foregroundStyle(.secondary))
                            }
                        }
                    }
                .clipShape(RoundedRectangle(cornerRadius: LastWaveRadius.artworkMedium, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: LastWaveRadius.artworkMedium, style: .continuous)
                        .strokeBorder(isPlayingItem ? accentFg.opacity(0.6) : theme.hairlineBorder, lineWidth: isPlayingItem ? 1.5 : 0.7)
                )
                .shadow(color: .black.opacity(theme.isDark ? 0.28 : 0.08), radius: 10, y: 5)

                Text(item.title)
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
                    .foregroundStyle(isPlayingItem ? accentFg : .primary)
                Text(item.subtitle)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
            .frame(width: cardWidth, alignment: .leading)
            .frame(maxWidth: cardWidth == nil ? .infinity : nil, alignment: .leading)
        }
        .pressScaleFeedback(scale: 0.96)
        .accessibilityLabel("\(item.title) by \(item.subtitle)")
        .contextMenu {
            if let track = item.toPlayableTrack() {
                trackContextMenu(track)
            }
        }
    }
}
