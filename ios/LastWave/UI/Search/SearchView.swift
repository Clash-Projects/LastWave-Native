import SwiftUI

public struct SearchView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(\.lastWaveBottomClearance) private var bottomClearance

    let theme: ResolvedTheme
    @State private var query = ""
    @State private var selectedFilter = 0
    @State private var searchTask: Task<Void, Never>?
    @State private var showRecognizer = false

    private let filters: [(String, String?)] = [
        ("All", nil),
        ("Songs", InnerTubeConstants.songSearchFilter),
        ("Videos", InnerTubeConstants.videoSearchFilter),
        ("Albums", InnerTubeConstants.albumSearchFilter),
        ("Artists", InnerTubeConstants.artistSearchFilter),
        ("Playlists", InnerTubeConstants.playlistSearchFilter),
    ]

    public var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 16) {
                filterBar

                if query.trimmingCharacters(in: .whitespaces).isEmpty {
                    historySection
                } else if player.isSearching {
                    ProgressView("Searching YouTube Music...")
                        .frame(maxWidth: .infinity, minHeight: 160)
                } else if player.searchResults.isEmpty {
                    ContentUnavailableView.search(text: query)
                } else {
                    resultsSection
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, bottomClearance)
        }
        .background(theme.background)
        .navigationTitle("Search")
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { UIHaptics.tap(); showRecognizer = true } label: {
                    Image(systemName: "waveform.badge.mic")
                }
                .accessibilityLabel("Identify Song")
            }
        }
        .sheet(isPresented: $showRecognizer) { SongRecognizerSheet(theme: theme) }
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
                        selectedFilter = idx
                        if !query.isEmpty {
                            Task { await player.search(query: query, params: filters[idx].1) }
                        }
                    } label: {
                        Text(filters[idx].0)
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 14).padding(.vertical, 8)
                            .foregroundStyle(active ? theme.accent.contrastingForeground : .primary)
                            .background(active ? theme.accent : theme.surfaceElevated, in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private var historySection: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 10) {
                NavigationLink {
                    MoodsAndReleasesView(theme: theme)
                } label: {
                    Label("Moods & Releases", systemImage: "square.grid.2x2.fill")
                        .font(.caption.weight(.semibold))
                        .frame(maxWidth: .infinity, minHeight: 42)
                        .background(theme.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .foregroundStyle(.primary)
                }
                NavigationLink {
                    PodcastsView(theme: theme)
                } label: {
                    Label("Podcasts", systemImage: "waveform.and.mic")
                        .font(.caption.weight(.semibold))
                        .frame(maxWidth: .infinity, minHeight: 42)
                        .background(theme.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .foregroundStyle(.primary)
                }
            }
            HStack {
                Text("Recent Searches").font(.headline)
                Spacer()
                if !library.searchHistory.isEmpty {
                    Button("Clear") { UIHaptics.warning(); library.clearSearchHistory() }
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(theme.accent)
                }
            }
            if library.searchHistory.isEmpty {
                Text("Explore moods or jump back in:")
                    .font(.subheadline).foregroundStyle(.secondary)
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 110), spacing: 8)], alignment: .leading, spacing: 8) {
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
                                Image(systemName: "sparkles").font(.caption2).foregroundStyle(theme.accent)
                                Text(seed).font(.caption.weight(.semibold)).lineLimit(1).foregroundStyle(.primary)
                            }
                            .padding(.horizontal, 12).padding(.vertical, 9)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(theme.surfaceElevated, in: Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }
            } else {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 110), spacing: 8)], alignment: .leading, spacing: 8) {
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
                            .padding(.horizontal, 12).padding(.vertical, 8)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(theme.surfaceElevated, in: Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private var resultsSection: some View {
        VStack(alignment: .leading, spacing: 18) {
            if !player.searchResults.songs.isEmpty {
                Text("Songs").font(.headline)
                ForEach(player.searchResults.songs) { track in
                    trackRow(track, queue: player.searchResults.songs)
                }
            }
            if !player.searchResults.artists.isEmpty {
                Text("Artists").font(.headline)
                ForEach(player.searchResults.artists) { artist in
                    NavigationLink {
                        BrowseEntityDetailView(entity: artist, theme: theme)
                    } label: { entityRow(artist) }
                    .buttonStyle(.plain)
                }
            }
            if !player.searchResults.albums.isEmpty {
                Text("Albums").font(.headline)
                ForEach(player.searchResults.albums) { album in
                    NavigationLink {
                        BrowseEntityDetailView(entity: album, theme: theme)
                    } label: { entityRow(album) }
                    .buttonStyle(.plain)
                }
            }
            if !player.searchResults.playlists.isEmpty {
                Text("Playlists").font(.headline)
                ForEach(player.searchResults.playlists) { pl in
                    NavigationLink {
                        BrowseEntityDetailView(entity: pl, theme: theme)
                    } label: { entityRow(pl) }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private func trackRow(_ track: PlayableTrack, queue: [PlayableTrack]) -> some View {
        Button {
            UIHaptics.tap()
            player.playTrack(track, queue: queue, sourceLabel: "Search: \(query)")
        } label: {
            HStack(spacing: 12) {
                AsyncImage(url: track.artworkURL.flatMap(URL.init)) { phase in
                    if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                    else { RoundedRectangle(cornerRadius: 10).fill(theme.surfaceElevated) }
                }
                .frame(width: 50, height: 50)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                VStack(alignment: .leading, spacing: 2) {
                    Text(track.title).font(.subheadline.weight(.semibold)).foregroundStyle(.primary).lineLimit(1)
                    Text(track.artist).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                }
                Spacer()
                Menu {
                    Button("Play Next", systemImage: "text.line.first.and.arrowtriangle.forward") { UIHaptics.tap(); player.addToQueueNext(track) }
                    Button("Add to Queue", systemImage: "text.append") { UIHaptics.tap(); player.appendToQueue(track) }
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
                } label: {
                    Image(systemName: "ellipsis").frame(width: 44, height: 44).foregroundStyle(.secondary)
                }
            }
        }
        .buttonStyle(.plain)
    }

    private func entityRow(_ entity: BrowseEntity) -> some View {
        HStack(spacing: 12) {
            AsyncImage(url: entity.artworkURL.flatMap(URL.init)) { phase in
                if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                else { RoundedRectangle(cornerRadius: 10).fill(theme.surfaceElevated) }
            }
            .frame(width: 52, height: 52)
            .clipShape(RoundedRectangle(cornerRadius: entity.kind == .artist ? 26 : 10, style: .continuous))
            VStack(alignment: .leading, spacing: 2) {
                Text(entity.name).font(.subheadline.weight(.semibold)).foregroundStyle(.primary).lineLimit(1)
                Text(entity.subtitle ?? entity.kind.rawValue.capitalized).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer()
            Image(systemName: "chevron.right").font(.caption).foregroundStyle(.secondary)
        }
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

    public var body: some View {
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

                        LinearGradient(colors: [.clear, theme.background.opacity(0.92)], startPoint: .center, endPoint: .bottom)

                        VStack(alignment: .leading, spacing: 4) {
                            Text(entity.kind.rawValue.uppercased())
                                .font(.caption2.bold())
                                .foregroundStyle(theme.accent)
                            Text(entity.name)
                                .font(.title.bold())
                                .lineLimit(2)
                            if let sub = entity.subtitle, !sub.isEmpty {
                                Text(sub).font(.subheadline).foregroundStyle(.secondary)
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
                                .frame(maxWidth: .infinity, minHeight: 44)
                                .background(theme.accent, in: Capsule())
                                .foregroundStyle(theme.accent.contrastingForeground)
                        }
                        Button {
                            UIHaptics.firmTap()
                            let sh = tracks.shuffled()
                            player.state.shuffleEnabled = true
                            player.playTrack(sh[0], queue: sh, sourceLabel: entity.name)
                        } label: {
                            Label("Shuffle", systemImage: "shuffle")
                                .font(.subheadline.weight(.semibold))
                                .frame(maxWidth: .infinity, minHeight: 44)
                                .background(theme.surfaceElevated, in: Capsule())
                                .foregroundStyle(.primary)
                        }
                    }
                    .padding(.horizontal, 16)
                }

                if isLoading {
                    ProgressView("Loading tracks...").frame(maxWidth: .infinity, minHeight: 120)
                } else if let err = loadError {
                    Text(err).font(.caption).foregroundStyle(.secondary).padding(.horizontal, 16)
                } else {
                    LazyVStack(spacing: 8) {
                        ForEach(tracks) { track in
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
                                        Text(track.title).font(.subheadline.weight(.semibold)).foregroundStyle(.primary).lineLimit(1)
                                        Text(track.artist).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                                    }
                                    Spacer()
                                    if library.isDownloaded(track) {
                                        Image(systemName: "arrow.down.circle.fill").font(.caption).foregroundStyle(theme.accent)
                                    }
                                }
                                .padding(.horizontal, 16)
                                .padding(.vertical, 4)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
            .padding(.bottom, bottomClearance)
        }
        .background(theme.background)
        .navigationBarTitleDisplayMode(.inline)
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
}
