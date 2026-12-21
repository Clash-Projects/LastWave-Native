import SwiftUI

public struct QueueSheetView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(AppSettingsStore.self) private var settings
    @Environment(\.dismiss) private var dismiss
    let theme: ResolvedTheme

    @State private var showSavePlaylist = false
    @State private var playlistName = ""

    public var body: some View {
        let activeAccent = theme.accentOnSurface
        NavigationStack {
            List {
                if let current = player.state.current {
                    Section("Now Playing · \(player.state.sourceLabel)") {
                        HStack(spacing: 12) {
                            AsyncImage(url: current.artworkURL.flatMap(URL.init)) { phase in
                                if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                                else { RoundedRectangle(cornerRadius: 10).fill(theme.surfaceElevated) }
                            }
                            .frame(width: 48, height: 48)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                            VStack(alignment: .leading, spacing: 3) {
                                Text(current.title)
                                    .font(.subheadline.bold())
                                    .foregroundStyle(activeAccent)
                                    .lineLimit(1)
                                Text(current.artist)
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                            Spacer()
                            VStack(alignment: .trailing, spacing: 2) {
                                if player.state.isCrossfading {
                                    Label("Automix", systemImage: "arrow.triangle.merge")
                                        .font(.caption2.bold())
                                        .foregroundStyle(activeAccent)
                                }
                                Text(player.state.qualityBadge.label)
                                    .font(.system(size: 9, weight: .bold))
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 2)
                                    .background(theme.accent.opacity(0.18), in: Capsule())
                                    .foregroundStyle(activeAccent)
                            }
                        }
                        .padding(.vertical, 2)
                    }
                    .listRowBackground(theme.surface)
                }

                if player.state.queue.isEmpty {
                    Section {
                        ContentUnavailableView(
                            "Queue is Empty",
                            systemImage: "list.bullet",
                            description: Text("Play a song or use Play Next on any track to build your queue.")
                        )
                    }
                    .listRowBackground(Color.clear)
                } else {
                    Section {
                        ForEach(Array(player.state.queue.enumerated()), id: \.offset) { idx, track in
                            let isCurrent = idx == player.state.currentIndex
                            let isPast = idx < player.state.currentIndex
                            Button {
                                UIHaptics.tap()
                                player.playQueueIndex(idx)
                            } label: {
                                HStack(spacing: 12) {
                                    AsyncImage(url: track.artworkURL.flatMap(URL.init)) { phase in
                                        if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                                        else { RoundedRectangle(cornerRadius: 8).fill(theme.surfaceElevated) }
                                    }
                                    .frame(width: 42, height: 42)
                                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                    .opacity(isPast ? 0.55 : 1.0)

                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(track.title)
                                            .font(.subheadline.weight(isCurrent ? .bold : .medium))
                                            .foregroundStyle(isCurrent ? activeAccent : (isPast ? .secondary : .primary))
                                            .lineLimit(1)
                                        Text(track.artist)
                                            .font(.caption)
                                            .foregroundStyle(.secondary)
                                            .lineLimit(1)
                                    }
                                    Spacer()
                                    if isCurrent {
                                        Image(systemName: "waveform")
                                            .font(.caption.weight(.bold))
                                            .foregroundStyle(activeAccent)
                                    } else if let dur = track.durationMs, dur > 0 {
                                        Text(formatDurationMs(dur))
                                            .font(.caption2.monospacedDigit())
                                            .foregroundStyle(.secondary)
                                    }
                                }
                                .frame(minHeight: 44)
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                        }
                        .onMove { from, to in player.moveQueueItem(from: from, to: to) }
                        .onDelete { idxs in UIHaptics.warning(); for i in idxs.sorted(by: >) { player.removeQueueItem(at: i) } }
                    } header: {
                        HStack {
                            Text("Up Next (\(player.state.queue.count))")
                                .monospacedDigit()
                            Spacer()
                            Button("Save Playlist") { UIHaptics.tap(); showSavePlaylist = true }
                                .font(.caption.weight(.semibold))
                                .frame(minHeight: 36)
                            Button("Clear", role: .destructive) {
                                UIHaptics.warning()
                                player.clearQueue()
                            }
                            .font(.caption.weight(.semibold))
                            .frame(minHeight: 36)
                        }
                    }
                    .listRowBackground(theme.surface)
                }
            }
            .scrollContentBackground(.hidden)
            .background(theme.background)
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
