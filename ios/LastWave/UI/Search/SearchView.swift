import SwiftUI

public struct SearchView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(AppSettingsStore.self) private var settings
    @Environment(\.lastWaveBottomClearance) private var bottomClearance
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.lastWaveDeviceProfile) private var deviceProfile

    let theme: ResolvedTheme
    @State private var query = ""
    @State private var selectedFilter = 0
    @State private var searchTask: Task<Void, Never>?
    @State private var showRecognizer = false
    @State private var showMoodsAndReleases = false
    @State private var showPodcasts = false
    @State private var trackForPlaylist: PlayableTrack?

    private let filters: [(String, String?)] = [
        ("All", nil),
        ("Songs", InnerTubeConstants.songSearchFilter),
        ("Videos", InnerTubeConstants.videoSearchFilter),
        ("Albums", InnerTubeConstants.albumSearchFilter),
        ("Artists", InnerTubeConstants.artistSearchFilter),
        ("Playlists", InnerTubeConstants.playlistSearchFilter),
    ]

    public var body: some View {
        List {
            filterBar
                .listRowInsets(EdgeInsets(top: 6, leading: deviceProfile.horizontalPadding, bottom: 8, trailing: deviceProfile.horizontalPadding))
                .listRowSeparator(.hidden)
                .listRowBackground(Color.clear)

            if query.trimmingCharacters(in: .whitespaces).isEmpty {
                historySection
            } else if player.isSearching {
                ProgressView("Searching YouTube Music...")
                    .frame(maxWidth: .infinity, minHeight: 160)
                    .listRowSeparator(.hidden)
                    .listRowBackground(Color.clear)
            } else if player.searchResults.isEmpty {
                ContentUnavailableView.search(text: query)
                    .listRowSeparator(.hidden)
                    .listRowBackground(Color.clear)
            } else {
                resultsSection
            }

            Spacer()
                .frame(height: bottomClearance)
                .listRowSeparator(.hidden)
                .listRowBackground(Color.clear)
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .background(theme.background)
        .navigationTitle("Search")
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { UIHaptics.tap(); showRecognizer = true } label: {
                    Image(systemName: "waveform.badge.mic")
                }
                .accessibilityLabel("Identify Song")
                .accessibilityHint("Listen with microphone to identify playing music")
            }
        }
        .sheet(isPresented: $showRecognizer) { SongRecognizerSheet(theme: theme) }
        .navigationDestination(isPresented: $showMoodsAndReleases) { MoodsAndReleasesView(theme: theme) }
        .navigationDestination(isPresented: $showPodcasts) { PodcastsView(theme: theme) }
        .sheet(item: $trackForPlaylist) { t in
            AddToPlaylistSheet(track: t, theme: theme)
        }
        .searchable(text: $query, prompt: "Songs, artists, albums, playlists")
        .onChange(of: query) { _, newValue in
            searchTask?.cancel()
            searchTask = Task {
                try? await Task.sleep(for: .milliseconds(360))
                if !Task.isCancelled {
                    await player.search(query: newValue, params: filters[selectedFilter].1)
                }
            }
        }
        .onSubmit(of: .search) {
            Task { await player.search(query: query, params: filters[selectedFilter].1) }
        }
    }

    private var filterBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(filters.indices, id: \.self) { idx in
                    let active = selectedFilter == idx
                    Button {
                        if selectedFilter != idx { UIHaptics.selection() }
                        withAnimation(reduceMotion ? nil : ExpressiveMotion.snappy) {
                            selectedFilter = idx
                        }
                        if !query.isEmpty {
                            Task { await player.search(query: query, params: filters[idx].1) }
                        }
                    } label: {
                        Text(filters[idx].0)
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                            .foregroundStyle(active ? theme.accent.contrastingForeground : .primary)
                            .background(active ? theme.accent : theme.surfaceElevated, in: Capsule())
                            .overlay(Capsule().strokeBorder(active ? .clear : theme.hairlineBorder, lineWidth: 0.7))
                            .frame(minHeight: 44)
                            .contentShape(Capsule())
                    }
                    .pressScaleFeedback(scale: 0.95)
                    .accessibilityAddTraits(active ? .isSelected : [])
                }
            }
        }
    }

    @ViewBuilder
    private var historySection: some View {
        let accentFg = theme.accentOnSurface
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 10) {
                Button {
                    UIHaptics.tap()
                    showMoodsAndReleases = true
                } label: {
                    HStack(spacing: 10) {
                        Image(systemName: "square.grid.2x2.fill")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(accentFg)
                            .frame(width: 32, height: 32)
                            .background(theme.accent.opacity(0.16), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                        Text("Moods & Releases")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.primary)
                            .lineLimit(2)
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, 10)
                    .frame(maxWidth: .infinity, minHeight: 54)
                    .liquidGlassChrome(cornerRadius: LastWaveRadius.row, enabled: settings.liquidGlassEnabled, tintOpacity: 0.12, tintColor: theme.accent)
                }
                .buttonStyle(.borderless)

                Button {
                    UIHaptics.tap()
                    showPodcasts = true
                } label: {
                    HStack(spacing: 10) {
                        Image(systemName: "waveform.and.mic")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(accentFg)
                            .frame(width: 32, height: 32)
                            .background(theme.accent.opacity(0.16), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                        Text("Podcasts")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.primary)
                            .lineLimit(2)
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, 10)
                    .frame(maxWidth: .infinity, minHeight: 54)
                    .liquidGlassChrome(cornerRadius: LastWaveRadius.row, enabled: settings.liquidGlassEnabled, tintOpacity: 0.12, tintColor: theme.accent)
                }
                .buttonStyle(.borderless)
            }

            HStack {
                Text("Recent Searches").font(.headline)
                Spacer()
                if !library.searchHistory.isEmpty {
                    Button("Clear") { UIHaptics.warning(); library.clearSearchHistory() }
                        .font(.caption.weight(.semibold))
                        .buttonStyle(.plain)
                        .foregroundStyle(theme.accentOnBackground)
                        .frame(minHeight: 36)
                }
            }

            let chipCols = Array(repeating: GridItem(.flexible(), spacing: 8), count: max(2, deviceProfile.gridColumns))
            if library.searchHistory.isEmpty {
                Text("Explore moods or jump back in:")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                LazyVGrid(columns: chipCols, alignment: .leading, spacing: 8) {
                    let seeds: [String] = player.homeMoodChips.isEmpty
                        ? ["Lo-Fi", "Workout", "Acoustic", "Indie", "Hip-Hop", "Ambient"]
                        : player.homeMoodChips.prefix(8).map(\.title)
                    ForEach(seeds, id: \.self) { seed in
                        Button {
                            UIHaptics.tap()
                            query = seed
                            Task { await player.search(query: seed, params: filters[selectedFilter].1) }
                        } label: {
                            HStack(spacing: 6) {
                                Image(systemName: "sparkles").font(.caption2).foregroundStyle(accentFg)
                                Text(seed).font(.caption.weight(.semibold)).lineLimit(1).foregroundStyle(.primary)
                            }
                            .padding(.horizontal, 12)
                            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                            .background(theme.surfaceElevated, in: Capsule())
                            .overlay(Capsule().strokeBorder(theme.hairlineBorder, lineWidth: 0.6))
                        }
                        .pressScaleFeedback(scale: 0.96)
                    }
                }
            } else {
                LazyVGrid(columns: chipCols, alignment: .leading, spacing: 8) {
                    ForEach(library.searchHistory, id: \.self) { item in
                        Button {
                            UIHaptics.tap()
                            query = item
                            Task { await player.search(query: item, params: filters[selectedFilter].1) }
                        } label: {
                            HStack(spacing: 6) {
                                Image(systemName: "clock.arrow.circlepath").font(.caption2).foregroundStyle(.secondary)
                                Text(item).font(.caption.weight(.medium)).lineLimit(1).foregroundStyle(.primary)
                            }
                            .padding(.horizontal, 12)
                            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                            .background(theme.surfaceElevated, in: Capsule())
                            .overlay(Capsule().strokeBorder(theme.hairlineBorder, lineWidth: 0.6))
                        }
                        .pressScaleFeedback(scale: 0.96)
                    }
                }
            }
        }
        .listRowInsets(EdgeInsets(top: 6, leading: deviceProfile.horizontalPadding, bottom: 10, trailing: deviceProfile.horizontalPadding))
        .listRowSeparator(.hidden)
        .listRowBackground(Color.clear)
    }

    @ViewBuilder
    private var resultsSection: some View {
        if !player.searchResults.songs.isEmpty {
            Section {
                ForEach(player.searchResults.songs) { track in
                    trackRow(track, queue: player.searchResults.songs)
                }
            } header: {
                Text("Songs").font(.headline).foregroundStyle(.primary)
            }
        }
        if !player.searchResults.videos.isEmpty {
            Section {
                ForEach(player.searchResults.videos) { track in
                    trackRow(track, queue: player.searchResults.videos)
                }
            } header: {
                Text("Videos").font(.headline).foregroundStyle(.primary)
            }
        }
        if !player.searchResults.artists.isEmpty {
            Section {
                ForEach(player.searchResults.artists) { artist in
                    NavigationLink {
                        BrowseEntityDetailView(entity: artist, theme: theme)
                    } label: { entityRow(artist) }
                    .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16))
                    .listRowSeparator(.hidden)
                    .listRowBackground(Color.clear)
                }
            } header: {
                Text("Artists").font(.headline).foregroundStyle(.primary)
            }
        }
        if !player.searchResults.albums.isEmpty {
            Section {
                ForEach(player.searchResults.albums) { album in
                    NavigationLink {
                        BrowseEntityDetailView(entity: album, theme: theme)
                    } label: { entityRow(album) }
                    .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16))
                    .listRowSeparator(.hidden)
                    .listRowBackground(Color.clear)
                }
            } header: {
                Text("Albums").font(.headline).foregroundStyle(.primary)
            }
        }
        if !player.searchResults.playlists.isEmpty {
            Section {
                ForEach(player.searchResults.playlists) { pl in
                    NavigationLink {
                        BrowseEntityDetailView(entity: pl, theme: theme)
                    } label: { entityRow(pl) }
                    .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16))
                    .listRowSeparator(.hidden)
                    .listRowBackground(Color.clear)
                }
            } header: {
                Text("Playlists").font(.headline).foregroundStyle(.primary)
            }
        }
    }

    private func trackRow(_ track: PlayableTrack, queue: [PlayableTrack]) -> some View {
        let isPlayingTrack = player.state.current?.id == track.id
        let accentFg = theme.accentOnBackground

        return HStack(spacing: 12) {
            Button {
                UIHaptics.tap()
                player.playTrack(track, queue: queue, sourceLabel: "Search: \(query)")
            } label: {
                HStack(spacing: 12) {
                    AsyncImage(url: track.artworkURL.flatMap(URL.init)) { phase in
                        if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                        else { RoundedRectangle(cornerRadius: LastWaveRadius.artworkThumb).fill(theme.surfaceElevated) }
                    }
                    .frame(width: 50, height: 50)
                    .clipShape(RoundedRectangle(cornerRadius: LastWaveRadius.artworkThumb, style: .continuous))

                    VStack(alignment: .leading, spacing: 2) {
                        Text(track.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(isPlayingTrack ? accentFg : .primary)
                            .lineLimit(1)
                        HStack(spacing: 5) {
                            if isPlayingTrack {
                                Image(systemName: "waveform")
                                    .font(.caption2.weight(.bold))
                                    .foregroundStyle(accentFg)
                            }
                            Text(track.artist)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                    }
                    Spacer()
                    if let dur = track.durationMs, dur > 0 {
                        Text(formatDurationMs(dur))
                            .font(.caption2.monospacedDigit())
                            .foregroundStyle(.secondary)
                    }
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            Menu {
                trackActions(track)
            } label: {
                Image(systemName: "ellipsis")
                    .frame(width: 44, height: 44)
                    .foregroundStyle(.secondary)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.borderless)
            .accessibilityLabel("More options for \(track.title)")
        }
        .listRowInsets(EdgeInsets(top: 5, leading: 16, bottom: 5, trailing: 10))
        .listRowSeparator(.hidden)
        .listRowBackground(Color.clear)
        .swipeActions(edge: .leading, allowsFullSwipe: true) {
            Button {
                UIHaptics.tap()
                player.addToQueueNext(track)
            } label: {
                Label("Play Next", systemImage: "text.line.first.and.arrowtriangle.forward")
            }
            .tint(theme.accent)

            Button {
                UIHaptics.tap()
                player.appendToQueue(track)
            } label: {
                Label("Queue", systemImage: "text.append")
            }
            .tint(.indigo)
        }
        .swipeActions(edge: .trailing) {
            Button {
                if library.isLiked(track) { UIHaptics.softTap() } else { UIHaptics.heavyBeat() }
                library.toggleLike(track)
            } label: {
                Label(library.isLiked(track) ? "Unlike" : "Like", systemImage: library.isLiked(track) ? "heart.slash" : "heart")
            }
            .tint(.pink)

            Button {
                UIHaptics.tap()
                library.downloadTrack(track)
            } label: {
                Label("Download", systemImage: "arrow.down.circle")
            }
            .tint(theme.secondary)
        }
        .contextMenu { trackActions(track) }
    }

    @ViewBuilder
    private func trackActions(_ track: PlayableTrack) -> some View {
        Button("Play Next", systemImage: "text.line.first.and.arrowtriangle.forward") { UIHaptics.tap(); player.addToQueueNext(track) }
        Button("Add to Queue", systemImage: "text.append") { UIHaptics.tap(); player.appendToQueue(track) }
        Button("Add to Playlist", systemImage: "text.badge.plus") { UIHaptics.tap(); trackForPlaylist = track }
        Button("Start Radio", systemImage: "dot.radiowaves.left.and.right") { UIHaptics.heavyBeat(); player.startRadio(from: track) }
        Button("Download Offline", systemImage: "arrow.down.circle") { UIHaptics.tap(); library.downloadTrack(track) }
        if let vid = track.videoId, !vid.isEmpty,
           let shareURL = URL(string: "https://music.youtube.com/watch?v=\(vid)") {
            ShareLink(item: shareURL, message: Text("\(track.title) — \(track.artist)")) {
                Label("Share Song Link", systemImage: "link")
            }
        }
        Button(library.isLiked(track) ? "Remove Like" : "Like", systemImage: library.isLiked(track) ? "heart.slash" : "heart") {
            if library.isLiked(track) { UIHaptics.softTap() } else { UIHaptics.heavyBeat() }
            library.toggleLike(track)
        }
    }

    private func entityRow(_ entity: BrowseEntity) -> some View {
        HStack(spacing: 12) {
            AsyncImage(url: entity.artworkURL.flatMap(URL.init)) { phase in
                if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                else { RoundedRectangle(cornerRadius: LastWaveRadius.artworkThumb).fill(theme.surfaceElevated) }
            }
            .frame(width: 52, height: 52)
            .clipShape(RoundedRectangle(cornerRadius: entity.kind == .artist ? 26 : LastWaveRadius.artworkThumb, style: .continuous))
            VStack(alignment: .leading, spacing: 2) {
                Text(entity.name).font(.subheadline.weight(.semibold)).foregroundStyle(.primary).lineLimit(1)
                Text(entity.subtitle ?? entity.kind.rawValue.capitalized).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer()
        }
        .frame(minHeight: 54)
    }
}

/// Album / Artist / Playlist detail screen with parallax artwork header.
public struct BrowseEntityDetailView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(\.lastWaveBottomClearance) private var bottomClearance

    let entity: BrowseEntity
    let theme: ResolvedTheme

    @State private var tracks: [PlayableTrack] = []
    @State private var isLoading = true
    @State private var loadError: String?
    @State private var trackForPlaylist: PlayableTrack?

    public var body: some View {
        let accentFg = theme.accentOnBackground
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                GeometryReader { geo in
                    let minY = geo.frame(in: .global).minY
                    let height = max(240, 260 + (minY > 0 ? minY : 0))
                    ZStack(alignment: .bottomLeading) {
                        AsyncImage(url: entity.artworkURL.flatMap(URL.init)) { phase in
                            if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                            else { Rectangle().fill(theme.surfaceElevated) }
                        }
                        .frame(width: geo.size.width, height: height)
                        .clipped()
                        .offset(y: minY > 0 ? -minY : 0)

                        LinearGradient(
                            stops: [
                                .init(color: .clear, location: 0.15),
                                .init(color: theme.background.opacity(0.65), location: 0.65),
                                .init(color: theme.background, location: 1.0),
                            ],
                            startPoint: .top,
                            endPoint: .bottom
                        )

                        VStack(alignment: .leading, spacing: 4) {
                            Text(entity.kind.rawValue.uppercased())
                                .font(.caption2.bold())
                                .tracking(1.0)
                                .foregroundStyle(accentFg)
                            Text(entity.name)
                                .font(.title.bold())
                                .foregroundStyle(.primary)
                                .lineLimit(2)
                            if let sub = entity.subtitle, !sub.isEmpty {
                                Text(sub)
                                    .font(.subheadline)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(2)
                            }
                        }
                        .padding(16)
                    }
                }
                .frame(height: 260)

                if !tracks.isEmpty {
                    HStack(spacing: 12) {
                        Button {
                            UIHaptics.firmTap()
                            player.playTrack(tracks[0], queue: tracks, sourceLabel: entity.name)
                        } label: {
                            Label("Play", systemImage: "play.fill")
                                .font(.subheadline.weight(.semibold))
                                .frame(maxWidth: .infinity, minHeight: 46)
                                .background(theme.accent, in: Capsule())
                                .foregroundStyle(theme.accent.contrastingForeground)
                        }
                        .pressScaleFeedback(scale: 0.96)

                        Button {
                            UIHaptics.firmTap()
                            let sh = tracks.shuffled()
                            player.state.shuffleEnabled = true
                            player.playTrack(sh[0], queue: sh, sourceLabel: entity.name)
                        } label: {
                            Label("Shuffle", systemImage: "shuffle")
                                .font(.subheadline.weight(.semibold))
                                .frame(maxWidth: .infinity, minHeight: 46)
                                .background(theme.surfaceElevated, in: Capsule())
                                .overlay(Capsule().strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
                                .foregroundStyle(.primary)
                        }
                        .pressScaleFeedback(scale: 0.96)
                    }
                    .padding(.horizontal, 16)
                }

                if isLoading {
                    ProgressView("Loading tracks...").frame(maxWidth: .infinity, minHeight: 120)
                } else if let err = loadError {
                    Text(err).font(.caption).foregroundStyle(.secondary).padding(.horizontal, 16)
                } else {
                    LazyVStack(spacing: 6) {
                        ForEach(tracks) { track in
                            let isPlayingTrack = player.state.current?.id == track.id
                            HStack(spacing: 10) {
                                Button {
                                    UIHaptics.tap()
                                    player.playTrack(track, queue: tracks, sourceLabel: entity.name)
                                } label: {
                                    HStack(spacing: 12) {
                                        AsyncImage(url: track.artworkURL.flatMap(URL.init)) { phase in
                                            if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                                            else { RoundedRectangle(cornerRadius: 8).fill(theme.surfaceElevated) }
                                        }
                                        .frame(width: 46, height: 46)
                                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(track.title)
                                                .font(.subheadline.weight(.semibold))
                                                .foregroundStyle(isPlayingTrack ? accentFg : .primary)
                                                .lineLimit(1)
                                            Text(track.artist)
                                                .font(.caption)
                                                .foregroundStyle(.secondary)
                                                .lineLimit(1)
                                        }
                                        Spacer()
                                        if isPlayingTrack {
                                            Image(systemName: "waveform").font(.caption).foregroundStyle(accentFg)
                                        } else if library.isDownloaded(track) {
                                            Image(systemName: "arrow.down.circle.fill").font(.caption).foregroundStyle(accentFg)
                                        }
                                    }
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)

                                Menu {
                                    detailTrackActions(track)
                                } label: {
                                    Image(systemName: "ellipsis")
                                        .frame(width: 44, height: 44)
                                        .foregroundStyle(.secondary)
                                        .contentShape(Rectangle())
                                }
                                .menuStyle(.button)
                                .buttonStyle(.plain)
                                .accessibilityLabel("More options for \(track.title)")
                            }
                            .padding(.leading, 16)
                            .padding(.trailing, 8)
                            .padding(.vertical, 2)
                            .contextMenu { detailTrackActions(track) }
                        }
                    }
                }
            }
            .padding(.bottom, bottomClearance)
        }
        .background(theme.background)
        .navigationBarTitleDisplayMode(.inline)
        .sheet(item: $trackForPlaylist) { t in
            AddToPlaylistSheet(track: t, theme: theme)
        }
        .task {
            isLoading = true; loadError = nil
            defer { isLoading = false }
            let id = entity.playlistId ?? entity.browseId
            if let res = try? await InnerTubeAPI.shared.fetchPlaylist(id, maxTracks: 100), !res.tracks.isEmpty {
                tracks = res.tracks
            } else if let songs = try? await InnerTubeAPI.shared.searchSongs(query: entity.name, limit: 25) {
                tracks = songs
            } else {
                loadError = "No playable tracks found."
            }
        }
    }

    @ViewBuilder
    private func detailTrackActions(_ track: PlayableTrack) -> some View {
        Button("Play Next", systemImage: "text.line.first.and.arrowtriangle.forward") { UIHaptics.tap(); player.addToQueueNext(track) }
        Button("Add to Queue", systemImage: "text.append") { UIHaptics.tap(); player.appendToQueue(track) }
        Button("Add to Playlist", systemImage: "text.badge.plus") { UIHaptics.tap(); trackForPlaylist = track }
        Button("Start Radio", systemImage: "dot.radiowaves.left.and.right") { UIHaptics.heavyBeat(); player.startRadio(from: track) }
        if library.isDownloaded(track) {
            Button("Remove Download", systemImage: "trash", role: .destructive) { UIHaptics.warning(); library.deleteDownload(trackKey: track.normalizedKey) }
        } else {
            Button("Download Offline", systemImage: "arrow.down.circle") { UIHaptics.tap(); library.downloadTrack(track) }
        }
        if let vid = track.videoId, !vid.isEmpty,
           let shareURL = URL(string: "https://music.youtube.com/watch?v=\(vid)") {
            ShareLink(item: shareURL, message: Text("\(track.title) — \(track.artist)")) {
                Label("Share Song Link", systemImage: "link")
            }
        }
    }
}
