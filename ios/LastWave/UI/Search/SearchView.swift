import SwiftUI

public struct SearchView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(LibraryStore.self) private var library

    let theme: ResolvedTheme
    @State private var query = ""
    @State private var selectedFilter = 0
    @State private var searchTask: Task<Void, Never>?

    private let filters: [(String, String?)] = [
        ("All", nil),
        ("Songs", InnerTubeConstants.songSearchFilter),
        ("Videos", InnerTubeConstants.videoSearchFilter),
        ("Albums", InnerTubeConstants.albumSearchFilter),
        ("Artists", InnerTubeConstants.artistSearchFilter),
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

                Spacer(minLength: 160)
            }
            .padding(.horizontal, 16)
        }
        .background(theme.background)
        .navigationTitle("Search")
        .searchable(text: $query, prompt: "Songs, artists, albums, URLs")
        .onChange(of: query) { _, newValue in
            searchTask?.cancel()
            searchTask = Task {
                try? await Task.sleep(for: .milliseconds(380))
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
        VStack(alignment: .leading, spacing: 10) {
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
                Text("Try searching for an artist, track, or soundtrack.")
                    .font(.subheadline).foregroundStyle(.secondary)
            } else {
                ForEach(library.searchHistory, id: \.self) { item in
                    Button {
                        UIHaptics.tap()
                        query = item
                        Task { await player.search(query: item, params: filters[selectedFilter].1) }
                    } label: {
                        HStack {
                            Image(systemName: "clock.arrow.circlepath").foregroundStyle(.secondary)
                            Text(item).foregroundStyle(.primary)
                            Spacer()
                            Image(systemName: "arrow.up.left").font(.caption).foregroundStyle(.secondary)
                        }
                        .frame(minHeight: 44)
                    }
                    .buttonStyle(.plain)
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
                    entityRow(artist)
                }
            }
            if !player.searchResults.albums.isEmpty {
                Text("Albums").font(.headline)
                ForEach(player.searchResults.albums) { album in
                    entityRow(album)
                }
            }
            if !player.searchResults.playlists.isEmpty {
                Text("Playlists").font(.headline)
                ForEach(player.searchResults.playlists) { pl in
                    entityRow(pl)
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
                    Button(library.isLiked(track) ? "Remove Like" : "Like", systemImage: library.isLiked(track) ? "heart.slash" : "heart") { if library.isLiked(track) { UIHaptics.softTap() } else { UIHaptics.heavyBeat() }; library.toggleLike(track) }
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
            .frame(width: 50, height: 50)
            .clipShape(RoundedRectangle(cornerRadius: entity.kind == .artist ? 25 : 10, style: .continuous))
            VStack(alignment: .leading, spacing: 2) {
                Text(entity.name).font(.subheadline.weight(.semibold)).lineLimit(1)
                Text(entity.subtitle ?? entity.kind.rawValue.capitalized).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer()
        }
    }
}
