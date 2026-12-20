import SwiftUI

public struct LibraryView: View {
    @Environment(LibraryStore.self) private var library
    @Environment(PlayerStore.self) private var player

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

    public var body: some View {
        List {
            Section {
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

                Button { UIHaptics.tap(); onOpenEQ() } label: {
                    Label("15-Band EQ & AutoEQ", systemImage: "slider.vertical.3")
                }
                Button { UIHaptics.tap(); onOpenJam() } label: {
                    Label("Listen Together", systemImage: "person.2.wave.2")
                }
                Button { UIHaptics.tap(); showSpotifySync = true } label: {
                    Label("Sync Spotify Library & Liked Songs", systemImage: "music.note.list")
                }
                Button { UIHaptics.tap(); showImporter = true } label: {
                    Label("Import from Spotify / Apple Music / CSV", systemImage: "square.and.arrow.down.on.square")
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
                            Button {
                                editingTagTrack = dl
                            } label: {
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
                    Text("Create a playlist or import from Spotify/Apple Music.")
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

            Section { Spacer().frame(height: 120).listRowBackground(Color.clear) }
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
