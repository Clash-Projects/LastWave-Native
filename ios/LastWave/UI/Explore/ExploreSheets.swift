import SwiftUI

// MARK: - Free-Account Song Recognition Sheet (AudioSignature + AVAudioEngine mic, zero ShazamKit entitlement)

public struct SongRecognizerSheet: View {
    @Environment(PlayerStore.self) private var player
    @Environment(\.dismiss) private var dismiss
    let theme: ResolvedTheme

    @State private var isListening = false
    @State private var pulse = false
    @State private var result: RecognizedSong?
    @State private var errorMessage: String?

    public init(theme: ResolvedTheme) {
        self.theme = theme
    }

    public var body: some View {
        NavigationStack {
            VStack(spacing: 24) {
                Spacer()

                ZStack {
                    if isListening {
                        Circle()
                            .stroke(theme.accent.opacity(0.35), lineWidth: 3)
                            .frame(width: pulse ? 210 : 120, height: pulse ? 210 : 120)
                            .opacity(pulse ? 0 : 0.9)
                            .animation(.easeOut(duration: 1.3).repeatForever(autoreverses: false), value: pulse)
                    }
                    Button {
                        if !isListening { startListening() }
                    } label: {
                        Image(systemName: isListening ? "waveform" : "mic.fill")
                            .font(.system(size: 46, weight: .bold))
                            .foregroundStyle(theme.accent.contrastingForeground)
                            .frame(width: 118, height: 118)
                            .background(theme.accent, in: Circle())
                            .shadow(color: theme.accent.opacity(0.45), radius: 24)
                    }
                    .buttonStyle(.plain)
                    .disabled(isListening)
                }
                .frame(height: 220)

                if isListening {
                    Text("Listening for music...").font(.headline)
                    Text("Hold near the speaker for ~4.5 seconds.").font(.caption).foregroundStyle(.secondary)
                } else if let song = result {
                    VStack(spacing: 12) {
                        AsyncImage(url: song.coverURL.flatMap(URL.init)) { phase in
                            if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                            else { RoundedRectangle(cornerRadius: 16).fill(theme.surfaceElevated) }
                        }
                        .frame(width: 110, height: 110)
                        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                        Text(song.title).font(.title3.bold()).multilineTextAlignment(.center)
                        Text(song.artist).font(.subheadline).foregroundStyle(.secondary)
                        Button {
                            UIHaptics.firmTap()
                            Task {
                                if let match = await InnerTubeAPI.shared.findBestMatch(title: song.title, artist: song.artist) {
                                    player.playTrack(match, sourceLabel: "Recognized")
                                    player.isFullPlayerPresented = true
                                    dismiss()
                                } else {
                                    errorMessage = "Found '\(song.title)', but could not find a matching stream."
                                }
                            }
                        } label: {
                            Label("Play in LastWave", systemImage: "play.fill")
                                .font(.subheadline.weight(.semibold))
                                .frame(maxWidth: 240, minHeight: 46)
                                .background(theme.accent, in: Capsule())
                                .foregroundStyle(theme.accent.contrastingForeground)
                        }
                    }
                } else if let err = errorMessage {
                    Text(err).font(.subheadline).foregroundStyle(.red).multilineTextAlignment(.center).padding(.horizontal, 24)
                    Button("Try Again") { startListening() }.buttonStyle(.borderedProminent)
                } else {
                    Text("Tap the microphone to identify a song").font(.headline)
                    Text("Uses local FFT audio fingerprinting — no paid developer entitlement required.").font(.caption).foregroundStyle(.secondary).multilineTextAlignment(.center).padding(.horizontal, 32)
                }

                Spacer()
            }
            .frame(maxWidth: .infinity)
            .background(theme.background)
            .navigationTitle("Identify Song")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }

    private func startListening() {
        isListening = true
        pulse = true
        errorMessage = nil
        result = nil
        UIHaptics.firmTap()
        Task {
            defer { isListening = false; pulse = false }
            do {
                let song = try await SongRecognitionService.shared.listenAndRecognize(durationSeconds: 4.5)
                result = song
                UIHaptics.success()
            } catch {
                errorMessage = error.localizedDescription
                UIHaptics.error()
            }
        }
    }
}

// MARK: - Moods, Genres & New Releases Browser

public struct MoodsAndReleasesView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(\.lastWaveBottomClearance) private var bottomClearance
    let theme: ResolvedTheme

    @State private var groups: [InnerTubeAPI.MoodGroup] = []
    @State private var newReleases: [HomeShelfModel] = []
    @State private var isLoading = true

    public init(theme: ResolvedTheme) { self.theme = theme }

    public var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 22) {
                if isLoading {
                    ProgressView("Loading Moods & New Releases...")
                        .frame(maxWidth: .infinity, minHeight: 180)
                } else {
                    ForEach(newReleases) { shelf in
                        VStack(alignment: .leading, spacing: 10) {
                            Text(shelf.title).font(.title3.bold())
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 12) {
                                    ForEach(shelf.items) { item in
                                        Button {
                                            UIHaptics.tap()
                                            if let t = item.toPlayableTrack() {
                                                player.playTrack(t, queue: shelf.items.compactMap { $0.toPlayableTrack() }, sourceLabel: shelf.title)
                                            }
                                        } label: {
                                            VStack(alignment: .leading, spacing: 6) {
                                                AsyncImage(url: item.artworkURL.flatMap(URL.init)) { phase in
                                                    if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                                                    else { RoundedRectangle(cornerRadius: 12).fill(theme.surfaceElevated) }
                                                }
                                                .frame(width: 132, height: 132)
                                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                                Text(item.title).font(.caption.weight(.semibold)).foregroundStyle(.primary).lineLimit(1)
                                                Text(item.subtitle).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                                            }
                                            .frame(width: 132, alignment: .leading)
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                            }
                        }
                    }

                    ForEach(groups) { group in
                        VStack(alignment: .leading, spacing: 10) {
                            Text(group.title).font(.title3.bold())
                            LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                                ForEach(group.tiles) { tile in
                                    NavigationLink {
                                        MoodCategoryView(tile: tile, theme: theme)
                                    } label: {
                                        HStack(spacing: 0) {
                                            RoundedRectangle(cornerRadius: 2).fill(Color(hex: tile.colorHex)).frame(width: 6)
                                            Text(tile.label)
                                                .font(.subheadline.weight(.semibold))
                                                .foregroundStyle(.primary)
                                                .lineLimit(1)
                                                .padding(.horizontal, 12)
                                            Spacer()
                                        }
                                        .frame(height: 50)
                                        .background(theme.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    }
                }
            }
            .padding(16)
            .padding(.bottom, bottomClearance)
        }
        .background(theme.background)
        .navigationTitle("Moods & Releases")
        .task {
            isLoading = true
            defer { isLoading = false }
            async let g = try? InnerTubeAPI.shared.fetchMoodsAndGenres()
            async let nr = try? InnerTubeAPI.shared.fetchNewReleases()
            groups = await g ?? []
            newReleases = await nr ?? []
        }
    }
}

private struct MoodCategoryView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(\.lastWaveBottomClearance) private var bottomClearance
    let tile: InnerTubeAPI.MoodTile
    let theme: ResolvedTheme
    @State private var shelves: [HomeShelfModel] = []
    @State private var isLoading = true

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 18) {
                if isLoading {
                    ProgressView().frame(maxWidth: .infinity, minHeight: 160)
                } else {
                    ForEach(shelves) { shelf in
                        VStack(alignment: .leading, spacing: 10) {
                            Text(shelf.title).font(.headline)
                            ForEach(shelf.items) { item in
                                if let bid = item.browseId ?? item.playlistId {
                                    NavigationLink {
                                        BrowseEntityDetailView(
                                            entity: BrowseEntity(kind: .playlist, name: item.title, subtitle: item.subtitle, browseId: bid, playlistId: bid, artworkURL: item.artworkURL),
                                            theme: theme
                                        )
                                    } label: {
                                        HStack(spacing: 12) {
                                            AsyncImage(url: item.artworkURL.flatMap(URL.init)) { phase in
                                                if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                                                else { RoundedRectangle(cornerRadius: 8).fill(theme.surfaceElevated) }
                                            }
                                            .frame(width: 48, height: 48)
                                            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                            VStack(alignment: .leading, spacing: 2) {
                                                Text(item.title).font(.subheadline.weight(.semibold)).foregroundStyle(.primary).lineLimit(1)
                                                Text(item.subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                                            }
                                            Spacer()
                                            Image(systemName: "chevron.right").font(.caption).foregroundStyle(.secondary)
                                        }
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    }
                }
            }
            .padding(16)
            .padding(.bottom, bottomClearance)
        }
        .background(theme.background)
        .navigationTitle(tile.label)
        .task {
            isLoading = true; defer { isLoading = false }
            shelves = (try? await InnerTubeAPI.shared.fetchMoodCategory(browseId: tile.browseId, params: tile.params)) ?? []
        }
    }
}

// MARK: - Podcasts View (Uses existing SwiftData PodcastProgressModel)

public struct PodcastsView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(\.lastWaveBottomClearance) private var bottomClearance
    let theme: ResolvedTheme

    @State private var shelves: [HomeShelfModel] = []
    @State private var isLoading = true

    public init(theme: ResolvedTheme) { self.theme = theme }

    public var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 20) {
                if isLoading {
                    ProgressView("Loading Podcasts...").frame(maxWidth: .infinity, minHeight: 180)
                } else if shelves.isEmpty {
                    ContentUnavailableView("No Podcasts Found", systemImage: "mic", description: Text("Try searching for a podcast show in Search."))
                } else {
                    ForEach(shelves) { shelf in
                        VStack(alignment: .leading, spacing: 10) {
                            Text(shelf.title).font(.title3.bold())
                            ForEach(shelf.items) { item in
                                let vid = item.videoId ?? item.id
                                let saved = library.podcastProgress(episodeId: vid)
                                Button {
                                    UIHaptics.tap()
                                    if let t = item.toPlayableTrack() {
                                        let resumeMs = saved?.positionMs ?? 0
                                        player.playTrack(t, sourceLabel: "Podcasts", startAtMs: resumeMs)
                                    }
                                } label: {
                                    HStack(spacing: 12) {
                                        AsyncImage(url: item.artworkURL.flatMap(URL.init)) { phase in
                                            if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                                            else { RoundedRectangle(cornerRadius: 10).fill(theme.surfaceElevated) }
                                        }
                                        .frame(width: 54, height: 54)
                                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                        VStack(alignment: .leading, spacing: 3) {
                                            Text(item.title).font(.subheadline.weight(.semibold)).foregroundStyle(.primary).lineLimit(2)
                                            Text(item.subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                                            if let saved, saved.durationMs > 0 {
                                                ProgressView(value: Double(saved.positionMs), total: Double(saved.durationMs))
                                                    .tint(theme.accent)
                                            }
                                        }
                                        Spacer()
                                        Image(systemName: "play.circle.fill").font(.title3).foregroundStyle(theme.accent)
                                    }
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }
            }
            .padding(16)
            .padding(.bottom, bottomClearance)
        }
        .background(theme.background)
        .navigationTitle("Podcasts")
        .task {
            isLoading = true; defer { isLoading = false }
            shelves = (try? await InnerTubeAPI.shared.fetchPodcasts()) ?? []
        }
    }
}
