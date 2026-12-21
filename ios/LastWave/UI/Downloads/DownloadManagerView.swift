import SwiftUI

public struct DownloadManagerView: View {
    @Environment(AppSettingsStore.self) private var settings
    @Environment(LibraryStore.self) private var library
    @Environment(PlayerStore.self) private var player
    @Environment(\.dismiss) private var dismiss

    let theme: ResolvedTheme
    @State private var queue = DownloadQueueManager.shared

    public init(theme: ResolvedTheme) { self.theme = theme }

    public var body: some View {
        let accentFg = theme.accentOnSurface
        List {
            Section("Automation (Wi-Fi Only)") {
                Toggle("Auto-Download Liked Songs", isOn: Bindable(settings).autoDownloadLiked)
                    .tint(accentFg)
                    .onChange(of: settings.autoDownloadLiked) { _, on in
                        UIHaptics.toggle(isOn: on)
                        if on { queue.enqueueAutoDownloadsIfEligible() }
                    }
                Toggle("Auto-Download Pinned Playlists", isOn: Bindable(settings).autoDownloadPinnedPlaylists)
                    .tint(accentFg)
                    .onChange(of: settings.autoDownloadPinnedPlaylists) { _, on in
                        UIHaptics.toggle(isOn: on)
                        if on { queue.enqueueAutoDownloadsIfEligible() }
                    }
                Button("Check & Queue Now") {
                    UIHaptics.tap()
                    queue.enqueueAutoDownloadsIfEligible()
                    player.showToast("Checked Wi-Fi auto-downloads")
                }
                .foregroundStyle(accentFg)
                LabeledContent("Concurrency Limit", value: "\(settings.layoutProfile().maxConcurrentDownloads)× (\(settings.selectedDeviceSpec().chip))")
                    .font(.caption)
            }
            .listRowBackground(theme.surface)

            Section("Active Queue (\(queue.items.count))") {
                if queue.items.isEmpty {
                    Text("Queue is empty. Download any track or enable Wi-Fi auto-download above.")
                        .font(.caption).foregroundStyle(.secondary)
                } else {
                    ForEach(queue.items) { item in
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(item.track.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                                    Text(item.track.artist).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                                }
                                Spacer()
                                statusBadge(item, accentFg: accentFg)
                            }
                            if item.status == .downloading { ProgressView(value: item.progress).tint(accentFg) }
                            if let err = item.error, item.status == .failed {
                                Text(err).font(.caption2).foregroundStyle(.red).lineLimit(2)
                            }
                        }
                        .swipeActions(edge: .trailing) {
                            if item.status == .downloading || item.status == .queued {
                                Button("Cancel", role: .destructive) { queue.cancel(id: item.id) }
                            } else if item.status == .failed || item.status == .cancelled {
                                Button("Retry") { queue.retry(id: item.id) }.tint(accentFg)
                            }
                        }
                    }
                }
                if queue.failedCount > 0 {
                    Button("Retry All Failed (\(queue.failedCount))") { UIHaptics.tap(); queue.retryAllFailed() }
                        .foregroundStyle(accentFg)
                }
                if queue.items.contains(where: { $0.status == .completed || $0.status == .cancelled }) {
                    Button("Clear Completed & Cancelled") { UIHaptics.selection(); queue.clearCompleted() }
                }
            }
            .listRowBackground(theme.surface)

            Section("Maintenance") {
                LabeledContent("Offline Tracks Saved", value: "\(library.downloads.count)")
                Button("Clean Missing Download Records") {
                    UIHaptics.warning()
                    let removed = library.cleanMissingDownloads()
                    player.showToast(removed == 0 ? "All download files look healthy" : "Removed \(removed) missing record(s)")
                }
                .foregroundStyle(accentFg)
            }
            .listRowBackground(theme.surface)
        }
        .scrollContentBackground(.hidden)
        .background(theme.background)
        .navigationTitle("Download Manager")
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
    }

    @ViewBuilder
    private func statusBadge(_ item: DownloadQueueItem, accentFg: Color) -> some View {
        switch item.status {
        case .queued: Text("QUEUED").font(.caption2.bold()).foregroundStyle(.secondary)
        case .downloading: Text("\(Int(item.progress * 100))%").font(.caption.bold().monospacedDigit()).foregroundStyle(accentFg)
        case .completed: Image(systemName: "checkmark.circle.fill").foregroundStyle(accentFg)
        case .failed:
            Button { queue.retry(id: item.id) } label: { Image(systemName: "arrow.clockwise.circle.fill").foregroundStyle(.red) }
                .buttonStyle(.plain)
        case .cancelled: Text("CANCELLED").font(.caption2.bold()).foregroundStyle(.secondary)
        }
    }
}
