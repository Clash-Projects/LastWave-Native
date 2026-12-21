import SwiftUI
import UniformTypeIdentifiers

public struct LibraryView: View {
    @Environment(LibraryStore.self) private var library
    @Environment(PlayerStore.self) private var player
    @Environment(AppSettingsStore.self) private var settings
    @Environment(\.lastWaveBottomClearance) private var bottomClearance
    @Environment(\.lastWaveDeviceProfile) private var deviceProfile

    let theme: ResolvedTheme
    var onOpenEQ: () -> Void
    var onOpenJam: () -> Void

    @State private var showNewPlaylist = false
    @State private var newPlaylistTitle = ""
    @State private var showImporter = false
    @State private var showSpotifySync = false
    @State private var importSource: ExternalPlaylistSource = .spotify
    @State private var importInput = ""
    @State private var importProgress: MatchProgress?
    @State private var importStatus: String?
    @State private var editingTagTrack: DownloadedTrackDTO?
    @State private var trackForPlaylist: PlayableTrack?
    @State private var showLocalFilePicker = false
    @State private var showM3UImporter = false
    @State private var showDownloadManager = false

    public var body: some View {
        let accentFg = theme.accentOnSurface
        List {
            Section {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        actionChip("Spotify Sync", icon: "music.note.list", highlight: true) { UIHaptics.tap(); showSpotifySync = true }
                        actionChip("Local Files", icon: "folder.badge.plus") { UIHaptics.tap(); showLocalFilePicker = true }
                        actionChip("Import", icon: "square.and.arrow.down") { UIHaptics.tap(); showImporter = true }
                        actionChip("M3U", icon: "doc.badge.plus") { UIHaptics.tap(); showM3UImporter = true }
                        actionChip("15-Band EQ", icon: "slider.vertical.3") { UIHaptics.tap(); onOpenEQ() }
                        actionChip("Downloads", icon: "arrow.down.circle") { UIHaptics.tap(); showDownloadManager = true }
                        actionChip("Jam", icon: "person.2.wave.2") { UIHaptics.tap(); onOpenJam() }
                    }
                    .padding(.vertical, 2)
                }
                .listRowInsets(EdgeInsets(top: 6, leading: deviceProfile.horizontalPadding, bottom: 6, trailing: deviceProfile.horizontalPadding))
                .listRowBackground(Color.clear)
            }

            Section {
                // Spotify glass integration card inside Library
                Button { UIHaptics.tap(); showSpotifySync = true } label: {
                    HStack(spacing: 14) {
                        Image(systemName: SpotifyAuthManager.shared.isConnected ? "checkmark.seal.fill" : "waveform.badge.plus")
                            .font(.title2)
                            .foregroundStyle(accentFg)
                            .frame(width: 44, height: 44)
                            .background(theme.accent.opacity(0.16), in: RoundedRectangle(cornerRadius: LastWaveRadius.chip, style: .continuous))
                        VStack(alignment: .leading, spacing: 2) {
                            HStack(spacing: 6) {
                                Text(SpotifyAuthManager.shared.isConnected ? "Spotify Connected" : "Connect Spotify")
                                    .font(.headline)
                                    .foregroundStyle(.primary)
                                if SpotifyAuthManager.shared.isConnected {
                                    Circle()
                                        .fill(accentFg)
                                        .frame(width: 7, height: 7)
                                }
                            }
                            Text("Sync Liked Songs & playlists into LastWave")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Image(systemName: "chevron.right").font(.caption).foregroundStyle(.secondary)
                    }
                    .padding(12)
                    .frame(minHeight: 54)
                    .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.12, tintColor: theme.accent)
                }
                .pressScaleFeedback(scale: 0.98)
                .listRowInsets(EdgeInsets(top: 4, leading: deviceProfile.horizontalPadding, bottom: 8, trailing: deviceProfile.horizontalPadding))
                .listRowBackground(Color.clear)

                NavigationLink {
                    StatsWrappedView(theme: theme)
                } label: {
                    HStack(spacing: 12) {
                        iconBadge("chart.bar.fill", accentFg: accentFg)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Stats & Wrapped").font(.headline)
                            Text("\(library.stats.totalScrobbles) scrobbles · \(library.stats.estimatedMinutes)m")
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(.secondary)
                        }
                    }
                    .frame(minHeight: 44)
                }
                .listRowBackground(theme.surface)

                NavigationLink {
                    PodcastsView(theme: theme)
                } label: {
                    HStack(spacing: 12) {
                        iconBadge("waveform.and.mic", accentFg: accentFg)
                        Text("Podcasts").font(.headline)
                    }
                    .frame(minHeight: 44)
                }
                .listRowBackground(theme.surface)

                NavigationLink {
                    PlaylistDetailView(title: "Liked Songs", tracks: library.likedTracks, playlistID: nil, theme: theme)
                } label: {
                    HStack(spacing: 12) {
                        iconBadge("heart.fill", accentFg: accentFg)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Liked Songs").font(.headline)
                            Text("\(library.likedTracks.count) tracks")
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(.secondary)
                        }
                    }
                    .frame(minHeight: 44)
                }
                .listRowBackground(theme.surface)

                Button {
                    UIHaptics.tap()
                    showDownloadManager = true
                } label: {
                    HStack(spacing: 12) {
                        iconBadge("arrow.down.circle.fill", accentFg: accentFg)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Download Manager").font(.headline).foregroundStyle(.primary)
                            Text(DownloadQueueManager.shared.activeCount > 0 ? "\(DownloadQueueManager.shared.activeCount) queued/active" : "\(library.downloads.count) offline")
                                .font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                        }
                        Spacer()
                        Image(systemName: "chevron.right").font(.caption).foregroundStyle(.secondary)
                    }
                    .frame(minHeight: 44)
                }
                .listRowBackground(theme.surface)

                Button {
                    UIHaptics.tap()
                    Task { await library.syncWithYouTubeMusic() }
                } label: {
                    HStack(spacing: 12) {
                        iconBadge("arrow.triangle.2.circlepath", accentFg: accentFg)
                        Text("Sync YouTube Music Library")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.primary)
                        Spacer()
                        if library.isSyncingYTM { ProgressView().controlSize(.small) }
                    }
                    .frame(minHeight: 44)
                }
                .listRowBackground(theme.surface)
            }

            if !library.activeDownloads.isEmpty {
                Section("Downloading") {
                    ForEach(Array(library.activeDownloads.keys.sorted()), id: \.self) { key in
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                Text(key).font(.caption.weight(.medium)).lineLimit(1)
                                Spacer()
                                Text("\(Int((library.activeDownloads[key] ?? 0) * 100))%")
                                    .font(.caption2.monospacedDigit())
                                    .foregroundStyle(.secondary)
                            }
                            ProgressView(value: library.activeDownloads[key] ?? 0)
                                .tint(accentFg)
                        }
                    }
                }
                .listRowBackground(theme.surface)
            }

            Section("Offline Downloads (\(library.downloads.count))") {
                if library.downloads.isEmpty {
                    Text("No offline tracks yet. Tap the menu on any song to download or import local files.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                } else {
                    ForEach(library.downloads) { dl in
                        let track = dl.toPlayableTrack()
                        let isPlayingTrack = player.state.current?.id == track.id
                        HStack(spacing: 10) {
                            Button {
                                UIHaptics.tap()
                                player.playTrack(track, queue: library.downloads.map { $0.toPlayableTrack() }, sourceLabel: "Downloads")
                            } label: {
                                HStack(spacing: 12) {
                                    AsyncImage(url: dl.artworkURL.flatMap(URL.init)) { phase in
                                        if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                                        else {
                                            RoundedRectangle(cornerRadius: LastWaveRadius.artworkThumb)
                                                .fill(theme.surfaceElevated)
                                                .overlay(Image(systemName: dl.isLossless ? "waveform" : "music.note").font(.caption).foregroundStyle(accentFg))
                                        }
                                    }
                                    .frame(width: 44, height: 44)
                                    .clipShape(RoundedRectangle(cornerRadius: LastWaveRadius.artworkThumb, style: .continuous))

                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(dl.title)
                                            .font(.subheadline.weight(.semibold))
                                            .foregroundStyle(isPlayingTrack ? accentFg : .primary)
                                            .lineLimit(1)
                                        HStack(spacing: 6) {
                                            Text(dl.artist)
                                                .font(.caption)
                                                .foregroundStyle(.secondary)
                                                .lineLimit(1)
                                            Text(dl.formatBadge)
                                                .font(.system(size: 9, weight: .bold))
                                                .padding(.horizontal, 5)
                                                .padding(.vertical, 1)
                                                .background(theme.accent.opacity(0.20), in: Capsule())
                                                .foregroundStyle(accentFg)
                                            if dl.fileSizeBytes > 0 {
                                                Text(ByteCountFormatter.string(fromByteCount: dl.fileSizeBytes, countStyle: .file))
                                                    .font(.system(size: 9).monospacedDigit())
                                                    .foregroundStyle(.secondary)
                                            }
                                        }
                                    }
                                    Spacer(minLength: 4)
                                }
                                .frame(minHeight: 44)
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)

                            Button {
                                UIHaptics.tap()
                                editingTagTrack = dl
                            } label: {
                                Image(systemName: "tag")
                                    .foregroundStyle(.secondary)
                                    .frame(width: 44, height: 44)
                                    .contentShape(Rectangle())
                            }
                            .buttonStyle(.borderless)
                            .accessibilityLabel("Edit Tags for \(dl.title)")
                        }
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
                            Button(role: .destructive) {
                                UIHaptics.warning()
                                library.deleteDownload(trackKey: dl.trackKey)
                            } label: {
                                Label("Delete", systemImage: "trash")
                            }
                        }
                        .contextMenu {
                            Button("Play Next", systemImage: "text.line.first.and.arrowtriangle.forward") { UIHaptics.tap(); player.addToQueueNext(track) }
                            Button("Add to Queue", systemImage: "text.append") { UIHaptics.tap(); player.appendToQueue(track) }
                            Button("Add to Playlist", systemImage: "text.badge.plus") { UIHaptics.tap(); trackForPlaylist = track }
                            Button("Edit Tags", systemImage: "tag") { UIHaptics.tap(); editingTagTrack = dl }
                            Button("Remove Download", systemImage: "trash", role: .destructive) { UIHaptics.warning(); library.deleteDownload(trackKey: dl.trackKey) }
                        }
                    }
                }
            }
            .listRowBackground(theme.surface)

            Section("Playlists (\(library.playlists.count))") {
                if library.playlists.isEmpty {
                    Text("Create a playlist or sync from Spotify / Apple Music.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .listRowBackground(theme.surface)
                } else {
                    let cols = Array(repeating: GridItem(.flexible(), spacing: 12), count: max(2, deviceProfile.gridColumns))
                    LazyVGrid(columns: cols, spacing: 12) {
                        ForEach(library.playlists) { pl in
                            NavigationLink {
                                PlaylistDetailView(title: pl.title, tracks: pl.tracks, playlistID: pl.id, theme: theme)
                            } label: {
                                VStack(alignment: .leading, spacing: 6) {
                                    Color.clear
                                        .aspectRatio(1, contentMode: .fit)
                                        .overlay {
                                            AsyncImage(url: pl.tracks.first?.artworkURL.flatMap(URL.init)) { phase in
                                                if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                                                else {
                                                    theme.surfaceElevated
                                                        .overlay(Image(systemName: "music.note.list").font(.title3).foregroundStyle(accentFg))
                                                }
                                            }
                                        }
                                        .clipShape(RoundedRectangle(cornerRadius: LastWaveRadius.artworkMedium, style: .continuous))
                                    .overlay(
                                        RoundedRectangle(cornerRadius: LastWaveRadius.artworkMedium, style: .continuous)
                                            .strokeBorder(theme.hairlineBorder, lineWidth: 0.7)
                                    )

                                    Text(pl.title)
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(.primary)
                                        .lineLimit(1)
                                    Text("\(pl.tracks.count) tracks")
                                        .font(.caption.monospacedDigit())
                                        .foregroundStyle(.secondary)
                                        .lineLimit(1)
                                }
                                .padding(10)
                                .background(theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous))
                                .overlay(
                                    RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous)
                                        .strokeBorder(theme.hairlineBorder, lineWidth: 0.7)
                                )
                            }
                            .pressScaleFeedback(scale: 0.97)
                            .contextMenu {
                                Button("Delete Playlist", systemImage: "trash", role: .destructive) {
                                    UIHaptics.warning()
                                    library.deletePlaylist(id: pl.id)
                                }
                            }
                        }
                    }
                    .listRowInsets(EdgeInsets(top: 6, leading: deviceProfile.horizontalPadding, bottom: 8, trailing: deviceProfile.horizontalPadding))
                    .listRowSeparator(.hidden)
                    .listRowBackground(Color.clear)
                }
            }

            if !library.history.isEmpty {
                Section("Listening History") {
                    ForEach(library.history.prefix(15)) { entry in
                        Button {
                            UIHaptics.tap()
                            playHistoryEntry(entry)
                        } label: {
                            HStack(spacing: 10) {
                                Image(systemName: "clock")
                                    .font(.caption)
                                    .foregroundStyle(accentFg)
                                    .frame(width: 28, height: 28)
                                    .background(theme.accent.opacity(0.14), in: Circle())
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(entry.title).font(.subheadline.weight(.medium)).foregroundStyle(.primary).lineLimit(1)
                                    Text(entry.artist).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                                }
                                Spacer()
                                Text(entry.listenedAt, style: .relative)
                                    .font(.caption2.monospacedDigit())
                                    .foregroundStyle(.secondary)
                            }
                            .frame(minHeight: 44)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
                .listRowBackground(theme.surface)
            }

            Section { Spacer().frame(height: bottomClearance).listRowBackground(Color.clear) }
        }
        .scrollContentBackground(.hidden)
        .background(theme.background)
        .navigationTitle("Library")
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { showNewPlaylist = true } label: { Image(systemName: "plus") }
                    .accessibilityLabel("New Playlist")
            }
        }
        .alert("New Playlist", isPresented: $showNewPlaylist) {
            TextField("Playlist title", text: $newPlaylistTitle)
            Button("Create") {
                let name = newPlaylistTitle.trimmingCharacters(in: .whitespaces)
                if !name.isEmpty { UIHaptics.success(); library.createPlaylist(title: name) }
                newPlaylistTitle = ""
            }
            Button("Cancel", role: .cancel) { newPlaylistTitle = "" }
        }
        .sheet(isPresented: $showImporter) { importerSheet }
        .sheet(isPresented: $showDownloadManager) { NavigationStack { DownloadManagerView(theme: theme) } }
        .sheet(isPresented: $showSpotifySync) {
            NavigationStack { SpotifyLoginView(theme: theme) }
        }
        .sheet(item: $editingTagTrack) { dl in
            NavigationStack {
                TagEditorView(initialFilePath: dl.filePath, theme: theme)
            }
        }
        .sheet(item: $trackForPlaylist) { t in
            AddToPlaylistSheet(track: t, theme: theme)
        }
        .background(
            Color.clear.fileImporter(isPresented: $showM3UImporter, allowedContentTypes: [.plainText, .data]) { res in
                guard case .success(let url) = res else { return }
                let scoped = url.startAccessingSecurityScopedResource()
                defer { if scoped { url.stopAccessingSecurityScopedResource() } }
                guard let raw = try? String(contentsOf: url, encoding: .utf8) else {
                    UIHaptics.error(); player.showToast("Could not read M3U file"); return
                }
                let parsed = M3UCodec.parse(from: raw)
                let fallbackTitle = url.deletingPathExtension().lastPathComponent
                let count = library.importM3UPlaylist(title: parsed.playlistTitle ?? fallbackTitle, entries: parsed.entries)
                if count > 0 { UIHaptics.success(); player.showToast("Imported \(count) tracks from M3U") }
                else { UIHaptics.error(); player.showToast("No playable entries found in M3U") }
            }
        )
        .fileImporter(isPresented: $showLocalFilePicker, allowedContentTypes: [.audio], allowsMultipleSelection: true) { res in
            guard case .success(let urls) = res else { return }
            Task {
                var imported = 0
                for u in urls {
                    if await library.importLocalAudioFile(url: u) { imported += 1 }
                }
                if imported > 0 {
                    UIHaptics.success()
                    player.showToast("Imported \(imported) local file(s)")
                } else {
                    UIHaptics.error()
                    player.showToast(library.lastError ?? "Could not import selected file")
                }
            }
        }
    }

    private func iconBadge(_ systemName: String, accentFg: Color) -> some View {
        Image(systemName: systemName)
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(accentFg)
            .frame(width: 34, height: 34)
            .background(theme.accent.opacity(0.15), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
    }

    private func actionChip(_ title: String, icon: String, highlight: Bool = false, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Label(title, systemImage: icon)
                .font(.caption.weight(.semibold))
                .padding(.horizontal, 14)
                .padding(.vertical, 9)
                .foregroundStyle(highlight ? theme.accent.contrastingForeground : .primary)
                .background(highlight ? theme.accent : theme.surfaceElevated, in: Capsule())
                .overlay(Capsule().strokeBorder(highlight ? .clear : theme.hairlineBorder, lineWidth: 0.7))
                .frame(minHeight: 44)
                .contentShape(Capsule())
        }
        .pressScaleFeedback(scale: 0.95)
    }

    private func playHistoryEntry(_ entry: ListeningHistoryDTO) {
        if let dl = library.downloads.first(where: { $0.trackKey == entry.trackKey }) {
            player.playTrack(dl.toPlayableTrack(), sourceLabel: "History")
            return
        }
        if settings.offlineOnlyMode {
            player.showToast("Offline-Only Mode: track not downloaded")
            return
        }
        Task {
            if let match = await InnerTubeAPI.shared.findBestMatch(title: entry.title, artist: entry.artist) {
                player.playTrack(match, sourceLabel: "History")
            } else {
                player.showToast("Could not find stream for \(entry.title)")
            }
        }
    }

    private var importerSheet: some View {
        NavigationStack {
            Form {
                Picker("Source", selection: $importSource) {
                    ForEach(ExternalPlaylistSource.allCases, id: \.self) { src in
                        Text(src.rawValue).tag(src)
                    }
                }
                .pickerStyle(.segmented)

                if importSource == .csv {
                    TextEditor(text: $importInput).frame(minHeight: 160)
                } else {
                    TextField("Paste \(importSource.rawValue) playlist URL or ID", text: $importInput)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                }

                if let prog = importProgress {
                    VStack(alignment: .leading) {
                        ProgressView(value: Double(prog.done), total: max(1, Double(prog.total)))
                            .tint(theme.accentOnSurface)
                        Text("Matching \(prog.done) / \(prog.total)")
                            .font(.caption.monospacedDigit())
                    }
                }
                if let status = importStatus {
                    Text(status).font(.caption).foregroundStyle(.secondary)
                }

                Button("Import & Match Tracks") {
                    Task { await runImport() }
                }
                .disabled(importInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
            .navigationTitle("Import Playlist")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Close") { showImporter = false } }
            }
        }
    }

    private func runImport() async {
        importStatus = "Fetching playlist..."
        do {
            let res: ExternalImportResult
            switch importSource {
            case .spotify:
                res = try await library.importSpotifyPlaylist(urlOrId: importInput) { p in
                    Task { @MainActor in importProgress = p }
                }
            case .appleMusic:
                res = try await library.importAppleMusicPlaylist(urlOrId: importInput) { p in
                    Task { @MainActor in importProgress = p }
                }
            case .csv:
                res = await library.importCSVPlaylist(title: "CSV Import", csv: importInput)
            }
            UIHaptics.success()
            importStatus = "Imported \(res.matchedCount) of \(res.totalRows) tracks into \(res.suggestedTitle)."
            importProgress = nil
        } catch {
            UIHaptics.error()
            importStatus = "Failed: \(error.localizedDescription)"
            importProgress = nil
        }
    }
}
