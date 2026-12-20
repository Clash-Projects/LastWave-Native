import SwiftUI

public struct PlaylistDetailView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(\.lastWaveBottomClearance) private var bottomClearance

    let title: String
    let tracks: [PlayableTrack]
    let playlistID: String?
    let theme: ResolvedTheme

    @State private var filterText = ""
    @State private var trackForPlaylist: PlayableTrack?

    private var filteredTracks: [PlayableTrack] {
        let q = filterText.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !q.isEmpty else { return tracks }
        return tracks.filter { $0.title.lowercased().contains(q) || $0.artist.lowercased().contains(q) }
    }

    public var body: some View {
        List {
            Section {
                HStack(spacing: 12) {
                    Button {
                        if let first = tracks.first {
                            UIHaptics.firmTap()
                            player.playTrack(first, queue: tracks, sourceLabel: title)
                        }
                    } label: {
                        Label("Play", systemImage: "play.fill")
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .background(theme.accent, in: Capsule())
                            .foregroundStyle(theme.accent.contrastingForeground)
                    }
                    .buttonStyle(.plain)

                    Button {
                        let shuffled = tracks.shuffled()
                        if let first = shuffled.first {
                            UIHaptics.firmTap()
                            player.state.shuffleEnabled = true
                            player.playTrack(first, queue: shuffled, sourceLabel: title)
                        }
                    } label: {
                        Label("Shuffle", systemImage: "shuffle")
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .background(theme.surfaceElevated, in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
                .listRowBackground(Color.clear)

                let pending = tracks.filter { !library.isDownloaded($0) }
                if !pending.isEmpty {
                    Button {
                        UIHaptics.firmTap()
                        for t in pending { library.downloadTrack(t) }
                        player.showToast("Downloading \(pending.count) tracks")
                    } label: {
                        Label("Download All (\(pending.count))", systemImage: "arrow.down.circle")
                            .frame(maxWidth: .infinity, minHeight: 40)
                            .background(theme.surfaceElevated.opacity(0.7), in: Capsule())
                            .foregroundStyle(theme.accent)
                    }
                    .buttonStyle(.plain)
                    .listRowBackground(Color.clear)
                }
            }

            ForEach(Array(filteredTracks.enumerated()), id: \.offset) { idx, track in
                Button {
                    UIHaptics.tap()
                    player.playTrack(track, queue: filteredTracks, sourceLabel: title)
                } label: {
                    HStack(spacing: 12) {
                        AsyncImage(url: track.artworkURL.flatMap(URL.init)) { phase in
                            if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                            else { RoundedRectangle(cornerRadius: 8).fill(theme.surfaceElevated) }
                        }
                        .frame(width: 44, height: 44)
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
                }
                .buttonStyle(.plain)
                .swipeActions {
                    if let pid = playlistID, let origIdx = tracks.firstIndex(where: { $0.id == track.id }) {
                        Button(role: .destructive) { UIHaptics.warning(); library.removeTrack(at: origIdx, fromPlaylistId: pid) } label: {
                            Label("Remove", systemImage: "trash")
                        }
                    }
                    if library.isDownloaded(track) {
                        Button(role: .destructive) { UIHaptics.warning(); library.deleteDownload(trackKey: track.normalizedKey) } label: {
                            Label("Remove Download", systemImage: "arrow.down.circle.badge.xmark")
                        }
                    } else {
                        Button { UIHaptics.tap(); library.downloadTrack(track) } label: {
                            Label("Download", systemImage: "arrow.down")
                        }
                        .tint(theme.accent)
                    }
                }
                .contextMenu {
                    Button("Play Next", systemImage: "text.line.first.and.arrowtriangle.forward") { UIHaptics.tap(); player.addToQueueNext(track) }
                    Button("Add to Queue", systemImage: "text.append") { UIHaptics.tap(); player.appendToQueue(track) }
                    Button("Add to Playlist", systemImage: "text.badge.plus") { UIHaptics.tap(); trackForPlaylist = track }
                    Button("Start Radio", systemImage: "dot.radiowaves.left.and.right") { UIHaptics.heavyBeat(); player.startRadio(from: track) }
                    if let vid = track.videoId, !vid.isEmpty,
                       let shareURL = URL(string: "https://music.youtube.com/watch?v=\(vid)") {
                        ShareLink(item: shareURL, message: Text("\(track.title) — \(track.artist)")) {
                            Label("Share Song Link", systemImage: "link")
                        }
                    }
                }
            }

            Section { Spacer().frame(height: bottomClearance).listRowBackground(Color.clear) }
        }
        .scrollContentBackground(.hidden)
        .background(theme.background)
        .navigationTitle(title)
        .searchable(text: $filterText, prompt: "Filter tracks...")
        .sheet(item: $trackForPlaylist) { t in
            AddToPlaylistSheet(track: t, theme: theme)
        }
    }
}
