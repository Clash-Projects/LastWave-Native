import SwiftUI

public struct HomeView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(AppSettingsStore.self) private var settings
    @Environment(\.lastWaveBottomClearance) private var bottomClearance

    let theme: ResolvedTheme
    var onOpenSettings: () -> Void
    var onOpenJam: () -> Void
    var onOpenEQ: () -> Void

    @State private var selectedMood = "All"
    private let moods = ["All", "Energize", "Relax", "Focus", "Workout", "Party"]

    public var body: some View {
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
                    ContentUnavailableView("Welcome to LastWave", systemImage: "waveform", description: Text("Search for a song or connect YouTube Music in Settings for personalized Quick Picks."))
                } else {
                    if let first = filteredShelves.first, !first.items.isEmpty {
                        quickPicksCompactGrid(first)
                    }
                    ForEach(Array(filteredShelves.dropFirst())) { shelf in
                        shelfSection(shelf)
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 8)
            .padding(.bottom, bottomClearance)
        }
        .background(theme.background)
        .navigationTitle("LastWave")
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button { UIHaptics.tap(); onOpenEQ() } label: {
                    Image(systemName: "slider.vertical.3")
                }
                .accessibilityLabel("Equalizer")
                Button { UIHaptics.tap(); onOpenJam() } label: {
                    Image(systemName: "person.2.wave.2")
                }
                .accessibilityLabel("Listen Together")
                Button { UIHaptics.tap(); onOpenSettings() } label: {
                    Image(systemName: settings.ytIsConnected ? "person.crop.circle.fill" : "gearshape")
                }
                .accessibilityLabel("Profile & Settings")
            }
        }
        .refreshable { await player.refreshHome() }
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
                    Button {
                        UIHaptics.selection()
                        withAnimation(ExpressiveMotion.snappy) { selectedMood = "All" }
                        player.selectMoodChip(nil)
                    } label: {
                        Text("All")
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 14).padding(.vertical, 8)
                            .foregroundStyle(allActive ? theme.accent.contrastingForeground : .primary)
                            .background(allActive ? theme.accent : theme.surfaceElevated.opacity(0.85), in: Capsule())
                    }
                    .buttonStyle(.plain)
                    ForEach(player.homeMoodChips) { chip in
                        let active = player.selectedMoodChip?.id == chip.id
                        Button {
                            UIHaptics.selection()
                            player.selectMoodChip(active ? nil : chip)
                        } label: {
                            Text(chip.title)
                                .font(.caption.weight(.semibold))
                                .padding(.horizontal, 14).padding(.vertical, 8)
                                .foregroundStyle(active ? theme.accent.contrastingForeground : .primary)
                                .background(active ? theme.accent : theme.surfaceElevated.opacity(0.85), in: Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                } else {
                    ForEach(moods, id: \.self) { mood in
                        let active = selectedMood == mood
                        Button {
                            if selectedMood != mood { UIHaptics.selection() }
                            withAnimation(ExpressiveMotion.snappy) { selectedMood = mood }
                        } label: {
                            Text(mood)
                                .font(.caption.weight(.semibold))
                                .padding(.horizontal, 14).padding(.vertical, 8)
                                .foregroundStyle(active ? theme.accent.contrastingForeground : .primary)
                                .background(active ? theme.accent : theme.surfaceElevated.opacity(0.85), in: Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private var headerQuickActions: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 10) {
                quickChip(title: "Listen Together", icon: "dot.radiowaves.left.and.right") { UIHaptics.tap(); onOpenJam() }
                quickChip(title: "15-Band EQ", icon: "slider.horizontal.3") { UIHaptics.tap(); onOpenEQ() }
                quickChip(title: "Music Haptics", icon: settings.musicHaptics.enabled ? "iphone.radiowaves.left.and.right" : "iphone", active: settings.musicHaptics.enabled) {
                    let next = !settings.musicHaptics.enabled
                    if next { UIHaptics.doublePulse() } else { UIHaptics.toggle(isOn: false) }
                    player.toggleMusicHaptics()
                }
                quickChip(title: "Automix", icon: "arrow.triangle.merge", active: settings.automixEnabled) {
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
                .background(active ? theme.accent : theme.surfaceElevated.opacity(0.75), in: Capsule())
        }
        .pressScaleFeedback()
    }

    private var recentStatsBanner: some View {
        HStack(spacing: 16) {
            VStack(alignment: .leading, spacing: 2) {
                Text("\(library.stats.totalScrobbles)")
                    .font(.title2.bold())
                    .foregroundStyle(theme.accent)
                Text("Scrobbles")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Divider().frame(height: 32)
            VStack(alignment: .leading, spacing: 2) {
                Text("\(library.stats.estimatedMinutes)m")
                    .font(.title2.bold())
                Text("Listening Time")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Spacer()
            if let top = library.stats.topTracks.first {
                VStack(alignment: .trailing, spacing: 2) {
                    Text("Top Track").font(.caption2).foregroundStyle(.secondary)
                    Text(top.title).font(.caption.weight(.semibold)).lineLimit(1)
                }
            }
        }
        .padding(16)
        .liquidGlassChrome(cornerRadius: 20, enabled: settings.liquidGlassEnabled, tintOpacity: 0.12, tintColor: theme.accent)
    }

    /// Compact 2-row horizontal Quick Picks grid matching LastWave Android HomeScreen.
    private func quickPicksCompactGrid(_ shelf: HomeShelfModel) -> some View {
        let queue = shelf.items.compactMap { $0.toPlayableTrack() }
        let rows = [GridItem(.fixed(62), spacing: 10), GridItem(.fixed(62), spacing: 10)]
        return VStack(alignment: .leading, spacing: 12) {
            Text(shelf.title)
                .font(.title3.bold())
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHGrid(rows: rows, spacing: 12) {
                    ForEach(shelf.items.prefix(12)) { item in
                        Button {
                            UIHaptics.tap()
                            if let track = item.toPlayableTrack() {
                                player.playTrack(track, queue: queue, sourceLabel: shelf.title)
                            }
                        } label: {
                            HStack(spacing: 12) {
                                AsyncImage(url: item.artworkURL.flatMap(URL.init)) { phase in
                                    if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                                    else { RoundedRectangle(cornerRadius: 10).fill(theme.surfaceElevated) }
                                }
                                .frame(width: 52, height: 52)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(item.title).font(.subheadline.weight(.semibold)).foregroundStyle(.primary).lineLimit(1)
                                    Text(item.subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                                }
                                Spacer(minLength: 4)
                                Image(systemName: "play.fill").font(.caption).foregroundStyle(theme.accent)
                            }
                            .padding(.horizontal, 10)
                            .frame(width: 268, height: 62)
                            .background(theme.surface.opacity(0.9), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        }
                        .buttonStyle(.plain)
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
        VStack(alignment: .leading, spacing: 20) {
            RoundedRectangle(cornerRadius: 8).fill(theme.surfaceElevated.opacity(0.65)).frame(width: 140, height: 22)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHGrid(rows: [GridItem(.fixed(62), spacing: 10), GridItem(.fixed(62), spacing: 10)], spacing: 12) {
                    ForEach(0..<6, id: \.self) { _ in
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .fill(theme.surfaceElevated.opacity(0.55))
                            .frame(width: 268, height: 62)
                    }
                }
            }
            RoundedRectangle(cornerRadius: 8).fill(theme.surfaceElevated.opacity(0.65)).frame(width: 180, height: 22)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 14) {
                    ForEach(0..<4, id: \.self) { _ in
                        VStack(alignment: .leading, spacing: 8) {
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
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
        VStack(alignment: .leading, spacing: 12) {
            Text(shelf.title)
                .font(.title3.bold())
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 14) {
                    ForEach(shelf.items) { item in
                        Button {
                            UIHaptics.tap()
                            if let track = item.toPlayableTrack() {
                                let queue = shelf.items.compactMap { $0.toPlayableTrack() }
                                player.playTrack(track, queue: queue, sourceLabel: shelf.title)
                            }
                        } label: {
                            VStack(alignment: .leading, spacing: 8) {
                                AsyncImage(url: item.artworkURL.flatMap(URL.init)) { phase in
                                    if let img = phase.image {
                                        img.resizable().aspectRatio(contentMode: .fill)
                                    } else {
                                        RoundedRectangle(cornerRadius: 16).fill(theme.surfaceElevated)
                                            .overlay(Image(systemName: "music.note").foregroundStyle(.secondary))
                                    }
                                }
                                .frame(width: 148, height: 148)
                                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))

                                Text(item.title)
                                    .font(.subheadline.weight(.semibold))
                                    .lineLimit(1)
                                    .foregroundStyle(.primary)
                                Text(item.subtitle)
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                            .frame(width: 148, alignment: .leading)
                        }
                        .buttonStyle(.plain)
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
}
