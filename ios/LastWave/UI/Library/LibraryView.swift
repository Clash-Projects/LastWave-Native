import SwiftUI
import UniformTypeIdentifiers

public struct LibraryView: View {
    @Environment(LibraryStore.self) private var library
    @Environment(PlayerStore.self) private var player
    @Environment(AppSettingsStore.self) private var settings
    @Environment(\.lastWaveBottomClearance) private var bottomClearance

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
    @State private var showLocalFilePicker = false

    public var body: some View {
        List {
            Section {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        actionChip("Spotify Sync", icon: "music.note.list", highlight: true) { UIHaptics.tap(); showSpotifySync = true }
                        actionChip("Local Files", icon: "folder.badge.plus") { UIHaptics.tap(); showLocalFilePicker = true }
                        actionChip("Import", icon: "square.and.arrow.down") { UIHaptics.tap(); showImporter = true }
                        actionChip("15-Band EQ", icon: "slider.vertical.3") { UIHaptics.tap(); onOpenEQ() }
                        actionChip("Jam", icon: "person.2.wave.2") { UIHaptics.tap(); onOpenJam() }
                    }
                    .padding(.vertical, 2)
                }
                .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16))
                .listRowBackground(Color.clear)
            }

            Section {
                // Spotify glass integration card inside Library
                Button { UIHaptics.tap(); showSpotifySync = true } label: {
                    HStack(spacing: 14) {
                        Image(systemName: "waveform.badge.plus")
                            .font(.title2)
                            .foregroundStyle(theme.accent)
                            .frame(width: 44, height: 44)
                            .background(theme.accent.opacity(0.16), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        VStack(alignment: .leading, spacing: 2) {
                            Text(SpotifyAuthManager.shared.isConnected ? "Spotify Connected" : "Connect Spotify")
                                .font(.headline).foregroundStyle(.primary)
                            Text("Sync Liked Songs & playlists into LastWave")
                                .font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                        Image(systemName: "chevron.right").font(.caption).foregroundStyle(.secondary)
                    }
                    .padding(12)
                    .liquidGlassChrome(cornerRadius: 18, enabled: settings.liquidGlassEnabled, tintOpacity: 0.12, tintColor: theme.accent)
                }
                .buttonStyle(.plain)
                .listRowInsets(EdgeInsets(top: 4, leading: 16, bottom: 6, trailing: 16))
                .listRowBackground(Color.clear)

                NavigationLink {
                    StatsWrappedView(theme: theme)
                } label: {
                    Label {
                        VStack(alignment: .leading) {
                            Text("Stats & Wrapped").font(.headline)
                            Text("\(library.stats.totalScrobbles) scrobbles · \(library.stats.estimatedMinutes)m").font(.caption).foregroundStyle(.secondary)
                        }
                    } icon: {
                        Image(systemName: "chart.bar.fill").foregroundStyle(theme.accent)
                    }
                }
                NavigationLink {
                    PodcastsView(theme: theme)
                } label: {
                    Label("Podcasts", systemImage: "waveform.and.mic")
                }
                NavigationLink {
                    PlaylistDetailView(title: "Liked Songs", tracks: library.likedTracks, playlistID: nil, theme: theme)
                } label: {
                    Label {
                        VStack(alignment: .leading) {
                            Text("Liked Songs").font(.headline)
                            Text("\(library.likedTracks.count) tracks").font(.caption).foregroundStyle(.secondary)
                        }
                    } icon: {
                        Image(systemName: "heart.fill").foregroundStyle(theme.accent)
                    }
                }

                Button {
                    UIHaptics.tap()
                    Task { await library.syncWithYouTubeMusic() }
                } label: {
                    HStack {
                        Label("Sync YouTube Music Library", systemImage: "arrow.triangle.2.circlepath")
                        Spacer()
                        if library.isSyncingYTM { ProgressView().controlSize(.small) }
                    }
                }
            }

            if !library.activeDownloads.isEmpty {
                Section("Downloading") {
                    ForEach(Array(library.activeDownloads.keys.sorted()), id: \.self) { key in
                        VStack(alignment: .leading, spacing: 4) {
                            Text(key).font(.caption.weight(.medium)).lineLimit(1)
                            ProgressView(value: library.activeDownloads[key] ?? 0)
                                .tint(theme.accent)
                        }
                    }
                }
            }

            Section("Offline Downloads (\(library.downloads.count))") {
                if library.downloads.isEmpty {
                    Text("No offline tracks yet. Tap the menu on any song to download.")
                        .font(.caption).foregroundStyle(.secondary)
                } else {
                    ForEach(library.downloads) { dl in
                        HStack(spacing: 12) {
                            Button {
                                UIHaptics.tap()
                                player.playTrack(dl.toPlayableTrack(), queue: library.downloads.map { $0.toPlayableTrack() }, sourceLabel: "Downloads")
                            } label: {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(dl.title).font(.subheadline.weight(.semibold)).foregroundStyle(.primary).lineLimit(1)
                                    HStack(spacing: 6) {
                                        Text(dl.artist).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                                        Text(dl.formatBadge)
                                            .font(.system(size: 9, weight: .bold))
                                            .padding(.horizontal, 5).padding(.vertical, 1)
                                            .background(theme.accent.opacity(0.22), in: Capsule())
                                            .foregroundStyle(theme.accent)
                                    }
                                }
                            }
                            .buttonStyle(.plain)
                            Spacer()
                            Button { editingTagTrack = dl } label: {
                                Image(systemName: "tag").foregroundStyle(.secondary)
                            }
                            .buttonStyle(.borderless)
                            .accessibilityLabel("Edit Tags")
                        }
                        .swipeActions {
                            Button(role: .destructive) { UIHaptics.warning(); library.deleteDownload(trackKey: dl.trackKey) } label: {
                                Label("Delete", systemImage: "trash")
                            }
                        }
                    }
                }
            }

            Section("Playlists (\(library.playlists.count))") {
                if library.playlists.isEmpty {
                    Text("Create a playlist or sync from Spotify / Apple Music.")
                        .font(.caption).foregroundStyle(.secondary)
                } else {
                    ForEach(library.playlists) { pl in
                        NavigationLink {
                            PlaylistDetailView(title: pl.title, tracks: pl.tracks, playlistID: pl.id, theme: theme)
                        } label: {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(pl.title).font(.headline)
                                Text("\(pl.tracks.count) tracks · \(pl.subtitle.isEmpty ? pl.mode : pl.subtitle)")
                                    .font(.caption).foregroundStyle(.secondary)
                            }
                        }
                        .swipeActions {
                            Button(role: .destructive) { UIHaptics.warning(); library.deletePlaylist(id: pl.id) } label: {
                                Label("Delete", systemImage: "trash")
                            }
                        }
                    }
                }
            }

            if !library.history.isEmpty {
                Section("Listening History") {
                    ForEach(library.history.prefix(15)) { entry in
                        HStack {
                            Image(systemName: "clock").font(.caption).foregroundStyle(.secondary)
                            VStack(alignment: .leading, spacing: 1) {
                                Text(entry.title).font(.subheadline.weight(.medium)).lineLimit(1)
                                Text(entry.artist).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                            }
                            Spacer()
                            Text(entry.listenedAt, style: .relative)
                                .font(.caption2).foregroundStyle(.secondary)
                        }
                    }
                }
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
        .sheet(isPresented: $showSpotifySync) {
            NavigationStack { SpotifyLoginView(theme: theme) }
        }
        .sheet(item: $editingTagTrack) { dl in
            NavigationStack {
                TagEditorView(initialFilePath: dl.filePath, theme: theme)
            }
        }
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

    private func actionChip(_ title: String, icon: String, highlight: Bool = false, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Label(title, systemImage: icon)
                .font(.caption.weight(.semibold))
                .padding(.horizontal, 14).padding(.vertical, 9)
                .foregroundStyle(highlight ? theme.accent.contrastingForeground : .primary)
                .background(highlight ? theme.accent : theme.surfaceElevated, in: Capsule())
        }
        .buttonStyle(.plain)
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
                        Text("Matching \(prog.done) / \(prog.total)").font(.caption)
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
