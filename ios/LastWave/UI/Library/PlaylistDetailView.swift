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

    private var totalDurationText: String? {
        let totalMs = tracks.compactMap(\.durationMs).reduce(Int64(0), +)
        guard totalMs > 0 else { return nil }
        let mins = Int(totalMs / 60_000)
        return mins >= 60 ? "\(mins / 60)h \(mins % 60)m" : "\(mins)m"
    }

    public var body: some View {
        let accentFg = theme.accentOnSurface
        List {
            Section {
                VStack(spacing: 14) {
                    playlistArtworkHeader(accentFg: accentFg)

                    VStack(spacing: 3) {
                        Text(title)
                            .font(.title2.bold())
                            .multilineTextAlignment(.center)
                        HStack(spacing: 6) {
                            Text("\(tracks.count) tracks")
                            if let dur = totalDurationText {
                                Text("·")
                                Text(dur)
                            }
                        }
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(.secondary)
                    }

                    HStack(spacing: 12) {
                        Button {
                            if let first = tracks.first {
                                UIHaptics.firmTap()
                                player.playTrack(first, queue: tracks, sourceLabel: title)
                            }
                        } label: {
                            Label("Play", systemImage: "play.fill")
                                .font(.subheadline.weight(.semibold))
                                .frame(maxWidth: .infinity, minHeight: 46)
                                .background(theme.accent, in: Capsule())
                                .foregroundStyle(theme.accent.contrastingForeground)
                        }
                        .pressScaleFeedback(scale: 0.96)
                        .disabled(tracks.isEmpty)

                        Button {
                            let shuffled = tracks.shuffled()
                            if let first = shuffled.first {
                                UIHaptics.firmTap()
                                player.state.shuffleEnabled = true
                                player.playTrack(first, queue: shuffled, sourceLabel: title)
                            }
                        } label: {
                            Label("Shuffle", systemImage: "shuffle")
                                .font(.subheadline.weight(.semibold))
                                .frame(maxWidth: .infinity, minHeight: 46)
                                .background(theme.surfaceElevated, in: Capsule())
                                .overlay(Capsule().strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
                                .foregroundStyle(.primary)
                        }
                        .pressScaleFeedback(scale: 0.96)
                        .disabled(tracks.isEmpty)
                    }

                    let pending = tracks.filter { !library.isDownloaded($0) }
                    if !pending.isEmpty {
                        Button {
                            UIHaptics.firmTap()
                            for t in pending { library.downloadTrack(t) }
                            player.showToast("Downloading \(pending.count) tracks")
                        } label: {
                            Label("Download All (\(pending.count))", systemImage: "arrow.down.circle")
                                .font(.caption.weight(.semibold).monospacedDigit())
                                .frame(maxWidth: .infinity, minHeight: 44)
                                .background(theme.surfaceElevated.opacity(0.75), in: Capsule())
                                .overlay(Capsule().strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
                                .foregroundStyle(theme.accentOnElevated)
                        }
                        .pressScaleFeedback(scale: 0.97)
                    }
                }
                .padding(.vertical, 6)
                .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 10, trailing: 16))
                .listRowSeparator(.hidden)
                .listRowBackground(Color.clear)
            }

            if filteredTracks.isEmpty {
                Section {
                    ContentUnavailableView(
                        tracks.isEmpty ? "Playlist is Empty" : "No Matching Tracks",
                        systemImage: "music.note.list",
                        description: Text(tracks.isEmpty ? "Add songs from Search or Now Playing." : "Try another search filter.")
                    )
                }
                .listRowBackground(Color.clear)
            } else {
                ForEach(Array(filteredTracks.enumerated()), id: \.offset) { _, track in
                    let isPlayingTrack = player.state.current?.id == track.id
                    HStack(spacing: 10) {
                        Button {
                            UIHaptics.tap()
                            player.playTrack(track, queue: filteredTracks, sourceLabel: title)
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
                                    Image(systemName: "waveform")
                                        .font(.caption.weight(.bold))
                                        .foregroundStyle(accentFg)
                                } else if library.isDownloaded(track) {
                                    Image(systemName: "arrow.down.circle.fill")
                                        .font(.caption)
                                        .foregroundStyle(accentFg)
                                }
                                if let dur = track.durationMs, dur > 0 {
                                    Text(formatDurationMs(dur))
                                        .font(.caption2.monospacedDigit())
                                        .foregroundStyle(.secondary)
                                }
                            }
                            .frame(minHeight: 44)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)

                        Menu {
                            trackMenuItems(track)
                        } label: {
                            Image(systemName: "ellipsis")
                                .frame(width: 44, height: 44)
                                .foregroundStyle(.secondary)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.borderless)
                        .accessibilityLabel("More options for \(track.title)")
                    }
                    .listRowBackground(theme.surface)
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
                    .contextMenu { trackMenuItems(track) }
                }
            }

            Section { Spacer().frame(height: bottomClearance).listRowBackground(Color.clear) }
        }
        .scrollContentBackground(.hidden)
        .background(theme.background)
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
        .searchable(text: $filterText, prompt: "Filter tracks...")
        .sheet(item: $trackForPlaylist) { t in
            AddToPlaylistSheet(track: t, theme: theme)
        }
    }

    @ViewBuilder
    private func playlistArtworkHeader(accentFg: Color) -> some View {
        let arts = Array(Set(tracks.compactMap(\.artworkURL)).prefix(4))
        if arts.count >= 4 {
            VStack(spacing: 2) {
                HStack(spacing: 2) {
                    collageTile(arts[0])
                    collageTile(arts[1])
                }
                HStack(spacing: 2) {
                    collageTile(arts[2])
                    collageTile(arts[3])
                }
            }
            .frame(width: 148, height: 148)
            .clipShape(RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.8))
            .shadow(color: .black.opacity(theme.isDark ? 0.36 : 0.12), radius: 16, y: 8)
        } else if let first = arts.first ?? tracks.first?.artworkURL {
            AsyncImage(url: URL(string: first)) { phase in
                if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                else { RoundedRectangle(cornerRadius: LastWaveRadius.card).fill(theme.surfaceElevated) }
            }
            .frame(width: 148, height: 148)
            .clipShape(RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.8))
            .shadow(color: .black.opacity(theme.isDark ? 0.36 : 0.12), radius: 16, y: 8)
        } else {
            RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous)
                .fill(LinearGradient(colors: [theme.accent.opacity(0.28), theme.secondary.opacity(0.20)], startPoint: .topLeading, endPoint: .bottomTrailing))
                .frame(width: 132, height: 132)
                .overlay(Image(systemName: playlistID == nil ? "heart.fill" : "music.note.list").font(.system(size: 44)).foregroundStyle(accentFg))
                .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.8))
        }
    }

    private func collageTile(_ urlString: String) -> some View {
        AsyncImage(url: URL(string: urlString)) { phase in
            if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
            else { Rectangle().fill(theme.surfaceElevated) }
        }
        .frame(width: 73, height: 73)
        .clipped()
    }

    @ViewBuilder
    private func trackMenuItems(_ track: PlayableTrack) -> some View {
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
