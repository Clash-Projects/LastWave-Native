import SwiftUI

public struct QueueSheetView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(\.dismiss) private var dismiss
    let theme: ResolvedTheme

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
                            .clipShape(RoundedRectangle(cornerRadius: 8))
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

                Section("Up Next (\(player.state.queue.count))") {
                    ForEach(Array(player.state.queue.enumerated()), id: \.offset) { idx, track in
                        Button {
                            UIHaptics.tap()
                            player.playQueueIndex(idx)
                        } label: {
                            HStack(spacing: 12) {
                                Text("\(idx + 1)")
                                    .font(.caption.monospacedDigit())
                                    .foregroundStyle(idx == player.state.currentIndex ? theme.accent : .secondary)
                                    .frame(width: 24)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(track.title)
                                        .font(.subheadline.weight(idx == player.state.currentIndex ? .bold : .regular))
                                        .foregroundStyle(idx == player.state.currentIndex ? theme.accent : .primary)
                                        .lineLimit(1)
                                    Text(track.artist).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                                }
                                Spacer()
                            }
                        }
                        .buttonStyle(.plain)
                    }
                    .onMove { from, to in player.moveQueueItem(from: from, to: to) }
                    .onDelete { idxs in UIHaptics.warning(); for i in idxs.sorted(by: >) { player.removeQueueItem(at: i) } }
                }
            }
            .navigationTitle("Queue")
            .toolbar {
                ToolbarItem(placement: .topBarLeading) { EditButton() }
                ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
            }
        }
    }
}
