import SwiftUI

public struct QueueSheetView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(\.dismiss) private var dismiss
    let theme: ResolvedTheme

    @State private var showSavePlaylist = false
    @State private var playlistName = ""

    public var body: some View {
        NavigationStack {
            List {
                if let current = player.state.current {
                    Section("Now Playing · \(player.state.sourceLabel)") {
                        HStack(spacing: 12) {
                            AsyncImage(url: current.artworkURL.flatMap(URL.init)) { phase in
                                if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                                else { RoundedRectangle(cornerRadius: 8).fill(theme.surfaceElevated) }
                            }
                            .frame(width: 46, height: 46)
                            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                            VStack(alignment: .leading) {
                                Text(current.title).font(.subheadline.bold()).foregroundStyle(theme.accent)
                                Text(current.artist).font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            if player.state.isCrossfading {
                                Label("Automixing", systemImage: "arrow.triangle.merge")
                                    .font(.caption2.bold())
                                    .foregroundStyle(theme.accent)
                            }
                        }
                    }
                }

                Section {
                    ForEach(Array(player.state.queue.enumerated()), id: \.offset) { idx, track in
                        Button {
                            UIHaptics.tap()
                            player.playQueueIndex(idx)
                        } label: {
                            HStack(spacing: 12) {
                                AsyncImage(url: track.artworkURL.flatMap(URL.init)) { phase in
                                    if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                                    else { RoundedRectangle(cornerRadius: 8).fill(theme.surfaceElevated) }
                                }
                                .frame(width: 40, height: 40)
                                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(track.title)
                                        .font(.subheadline.weight(idx == player.state.currentIndex ? .bold : .regular))
                                        .foregroundStyle(idx == player.state.currentIndex ? theme.accent : .primary)
                                        .lineLimit(1)
                                    Text(track.artist).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                                }
                                Spacer()
                                if idx == player.state.currentIndex {
                                    Image(systemName: "waveform").font(.caption).foregroundStyle(theme.accent)
                                }
                            }
                        }
                        .buttonStyle(.plain)
                    }
                    .onMove { from, to in player.moveQueueItem(from: from, to: to) }
                    .onDelete { idxs in UIHaptics.warning(); for i in idxs.sorted(by: >) { player.removeQueueItem(at: i) } }
                } header: {
                    HStack {
                        Text("Up Next (\(player.state.queue.count))")
                        Spacer()
                        if !player.state.queue.isEmpty {
                            Button("Save Playlist") { UIHaptics.tap(); showSavePlaylist = true }
                                .font(.caption2.weight(.semibold))
                            Button("Clear", role: .destructive) {
                                UIHaptics.warning()
                                player.clearQueue()
                            }
                            .font(.caption2.weight(.semibold))
                        }
                    }
                }
            }
            .navigationTitle("Queue")
            .toolbar {
                ToolbarItem(placement: .topBarLeading) { EditButton() }
                ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
            }
            .alert("Save Queue as Playlist", isPresented: $showSavePlaylist) {
                TextField("Playlist name", text: $playlistName)
                Button("Save") {
                    let clean = playlistName.trimmingCharacters(in: .whitespacesAndNewlines)
                    let name = clean.isEmpty ? "Queue Mix" : clean
                    library.createPlaylist(title: name, subtitle: "Saved from Queue", tracks: player.state.queue)
                    UIHaptics.success()
                    player.showToast("Saved \(player.state.queue.count) tracks to \(name)")
                    playlistName = ""
                }
                Button("Cancel", role: .cancel) { playlistName = "" }
            }
        }
    }
}
