import SwiftUI

// MARK: - Free-Account Song Recognition Sheet (AudioSignature + AVAudioEngine mic, zero ShazamKit entitlement)

public struct SongRecognizerSheet: View {
    @Environment(PlayerStore.self) private var player
    @Environment(AppSettingsStore.self) private var settings
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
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
                        ForEach(0..<3, id: \.self) { ring in
                            Circle()
                                .stroke(theme.accent.opacity(reduceMotion ? (0.35 - Double(ring) * 0.08) : (pulse ? 0.0 : 0.42)), lineWidth: 2.4)
                                .frame(
                                    width: reduceMotion ? CGFloat(142 + ring * 26) : (pulse ? 236 : 118),
                                    height: reduceMotion ? CGFloat(142 + ring * 26) : (pulse ? 236 : 118)
                                )
                                .animation(
                                    reduceMotion
                                        ? nil
                                        : .easeOut(duration: 1.5).repeatForever(autoreverses: false).delay(Double(ring) * 0.42),
                                    value: pulse
                                )
                        }
                    } else {
                        Circle()
                            .fill(theme.accent.opacity(0.12))
                            .frame(width: 152, height: 152)
                    }

                    Button {
                        if !isListening { startListening() }
                    } label: {
                        Image(systemName: isListening ? "waveform" : "mic.fill")
                            .font(.system(size: 46, weight: .bold))
                            .foregroundStyle(theme.accent.contrastingForeground)
                            .frame(width: 118, height: 118)
                            .background(theme.accent, in: Circle())
                            .overlay(Circle().strokeBorder(.white.opacity(0.24), lineWidth: 0.9))
                            .shadow(color: theme.accent.opacity(0.45), radius: 24)
                    }
                    .pressScaleFeedback(scale: 0.92)
                    .disabled(isListening)
                    .accessibilityLabel(isListening ? "Listening for music" : "Identify Song")
                    .accessibilityHint("Hold near speaker for 4.5 seconds to recognize playing track")
                }
                .frame(height: 240)

                if isListening {
                    Text("Listening for music...").font(.headline)
                    Text("Hold near the speaker for ~4.5 seconds.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                } else if let song = result {
                    VStack(spacing: 14) {
                        AsyncImage(url: song.coverURL.flatMap(URL.init)) { phase in
                            if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                            else { RoundedRectangle(cornerRadius: LastWaveRadius.artworkMedium).fill(theme.surfaceElevated) }
                        }
                        .frame(width: 116, height: 116)
                        .clipShape(RoundedRectangle(cornerRadius: LastWaveRadius.artworkMedium, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.artworkMedium, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.8))

                        VStack(spacing: 4) {
                            Text(song.title).font(.title3.bold()).multilineTextAlignment(.center)
                            Text(song.artist).font(.subheadline).foregroundStyle(.secondary)
                        }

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
                                .frame(maxWidth: 240, minHeight: 48)
                                .background(theme.accent, in: Capsule())
                                .foregroundStyle(theme.accent.contrastingForeground)
                        }
                        .pressScaleFeedback(scale: 0.96)
                    }
                    .padding(20)
                    .liquidGlassChrome(cornerRadius: LastWaveRadius.hero, enabled: settings.liquidGlassEnabled, tintOpacity: 0.12, tintColor: theme.accent)
                    .padding(.horizontal, 24)
                } else if let err = errorMessage {
                    Text(err).font(.subheadline).foregroundStyle(.red).multilineTextAlignment(.center).padding(.horizontal, 24)
                    Button("Try Again") { startListening() }
                        .buttonStyle(.borderedProminent)
                        .tint(theme.accent)
                        .foregroundStyle(theme.accent.contrastingForeground)
                } else {
                    Text("Tap the microphone to identify a song").font(.headline)
                    Text("Uses local FFT audio fingerprinting — no paid developer entitlement required.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 32)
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
        pulse = !reduceMotion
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
    @Environment(LibraryStore.self) private var library
    @Environment(\.lastWaveBottomClearance) private var bottomClearance
    @Environment(\.lastWaveDeviceProfile) private var deviceProfile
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
                                                    else { RoundedRectangle(cornerRadius: LastWaveRadius.artworkMedium).fill(theme.surfaceElevated) }
                                                }
                                                .frame(width: 136, height: 136)
                                                .clipShape(RoundedRectangle(cornerRadius: LastWaveRadius.artworkMedium, style: .continuous))
                                                .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.artworkMedium, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.7))

                                                Text(item.title).font(.caption.weight(.semibold)).foregroundStyle(.primary).lineLimit(1)
                                                Text(item.subtitle).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                                            }
                                            .frame(width: 136, alignment: .leading)
                                        }
                                        .pressScaleFeedback(scale: 0.96)
                                        .contextMenu {
                                            if let track = item.toPlayableTrack() {
                                                Button("Play Next", systemImage: "text.line.first.and.arrowtriangle.forward") { UIHaptics.tap(); player.addToQueueNext(track) }
                                                Button("Add to Queue", systemImage: "text.append") { UIHaptics.tap(); player.appendToQueue(track) }
                                                Button("Start Radio", systemImage: "dot.radiowaves.left.and.right") { UIHaptics.heavyBeat(); player.startRadio(from: track) }
                                                Button("Download Offline", systemImage: "arrow.down.circle") { UIHaptics.tap(); library.downloadTrack(track) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ForEach(groups) { group in
                        VStack(alignment: .leading, spacing: 10) {
                            Text(group.title).font(.title3.bold())
                            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: max(2, deviceProfile.gridColumns)), spacing: 10) {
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
                                        .frame(height: 52)
                                        .background(theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.chip, style: .continuous))
                                        .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.chip, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
                                    }
                                    .pressScaleFeedback(scale: 0.97)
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
                                        .frame(minHeight: 52)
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
        let accentFg = theme.accentOnSurface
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
                                            else { RoundedRectangle(cornerRadius: LastWaveRadius.artworkThumb).fill(theme.surfaceElevated) }
                                        }
                                        .frame(width: 56, height: 56)
                                        .clipShape(RoundedRectangle(cornerRadius: LastWaveRadius.artworkThumb, style: .continuous))
                                        VStack(alignment: .leading, spacing: 4) {
                                            Text(item.title).font(.subheadline.weight(.semibold)).foregroundStyle(.primary).lineLimit(2)
                                            Text(item.subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                                            if let saved, saved.durationMs > 0 {
                                                VStack(alignment: .leading, spacing: 2) {
                                                    ProgressView(value: Double(saved.positionMs), total: Double(saved.durationMs))
                                                        .tint(accentFg)
                                                    Text("\(formatDurationMs(saved.positionMs)) / \(formatDurationMs(saved.durationMs))")
                                                        .font(.caption2.monospacedDigit())
                                                        .foregroundStyle(.secondary)
                                                }
                                            }
                                        }
                                        Spacer()
                                        Image(systemName: "play.circle.fill")
                                            .font(.title2)
                                            .foregroundStyle(accentFg)
                                    }
                                    .padding(10)
                                    .frame(minHeight: 68)
                                    .background(theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.row, style: .continuous))
                                    .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.row, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
                                }
                                .pressScaleFeedback(scale: 0.98)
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
