import Foundation
import Observation

public enum DownloadItemStatus: String, Sendable {
    case queued
    case downloading
    case completed
    case failed
    case cancelled
}

public struct DownloadQueueItem: Identifiable, Sendable {
    public let id: String
    public let track: PlayableTrack
    public var status: DownloadItemStatus
    public var progress: Double
    public var error: String?
    public let addedAt: Date

    public init(track: PlayableTrack, status: DownloadItemStatus = .queued, progress: Double = 0, error: String? = nil, addedAt: Date = Date()) {
        self.id = track.normalizedKey
        self.track = track
        self.status = status
        self.progress = progress
        self.error = error
        self.addedAt = addedAt
    }
}

/// Dedicated download queue supporting concurrency capped by device DSP tier, cancel, retry, and Wi-Fi auto-download.
@MainActor
@Observable
public final class DownloadQueueManager {
    public static let shared = DownloadQueueManager()

    public var items: [DownloadQueueItem] = []
    private var activeTasks: [String: Task<Void, Never>] = [:]
    private var isAutoDownloadRunning = false

    public var activeCount: Int {
        items.filter { $0.status == .queued || $0.status == .downloading }.count
    }

    public var failedCount: Int {
        items.filter { $0.status == .failed }.count
    }

    public init() {}

    public func enqueue(_ track: PlayableTrack) {
        let key = track.normalizedKey
        if LibraryStore.shared.isDownloaded(track) { return }
        if AppSettingsStore.shared.wifiOnlyDownloads && CanvasRepository.isCellularOnlyNow() {
            LibraryStore.shared.lastError = "Wi-Fi-Only Downloads enabled"
            DiagnosticsLog.shared.record(.downloads, .warn, "Blocked on cellular: \(track.title)")
            return
        }
        if let idx = items.firstIndex(where: { $0.id == key }) {
            if items[idx].status == .failed || items[idx].status == .cancelled {
                items[idx].status = .queued
                items[idx].progress = 0
                items[idx].error = nil
            }
        } else {
            items.insert(DownloadQueueItem(track: track), at: 0)
        }
        pumpQueue()
    }

    public func enqueueBatch(_ tracks: [PlayableTrack]) {
        for t in tracks {
            let key = t.normalizedKey
            guard !LibraryStore.shared.isDownloaded(t),
                  !items.contains(where: { $0.id == key && ($0.status == .queued || $0.status == .downloading) }) else { continue }
            items.append(DownloadQueueItem(track: t))
        }
        pumpQueue()
    }

    public func cancel(id: String) {
        activeTasks[id]?.cancel()
        activeTasks.removeValue(forKey: id)
        LibraryStore.shared.activeDownloads.removeValue(forKey: id)
        if let idx = items.firstIndex(where: { $0.id == id }) {
            items[idx].status = .cancelled
            items[idx].error = "Cancelled"
        }
        pumpQueue()
    }

    public func retry(id: String) {
        guard let idx = items.firstIndex(where: { $0.id == id }) else { return }
        items[idx].status = .queued
        items[idx].progress = 0
        items[idx].error = nil
        pumpQueue()
    }

    public func retryAllFailed() {
        for idx in items.indices where items[idx].status == .failed || items[idx].status == .cancelled {
            items[idx].status = .queued
            items[idx].progress = 0
            items[idx].error = nil
        }
        pumpQueue()
    }

    public func clearCompleted() {
        items.removeAll { $0.status == .completed || $0.status == .cancelled }
    }

    public func enqueueAutoDownloadsIfEligible() {
        let settings = AppSettingsStore.shared
        guard (settings.autoDownloadLiked || settings.autoDownloadPinnedPlaylists),
              !settings.offlineOnlyMode,
              !CanvasRepository.isCellularOnlyNow(),
              !isAutoDownloadRunning else { return }
        isAutoDownloadRunning = true
        defer { isAutoDownloadRunning = false }

        var targets: [PlayableTrack] = []
        if settings.autoDownloadLiked {
            targets.append(contentsOf: LibraryStore.shared.likedTracks)
        }
        if settings.autoDownloadPinnedPlaylists {
            for pl in LibraryStore.shared.playlists where pl.isPinned {
                targets.append(contentsOf: pl.tracks)
            }
        }
        let missing = targets.filter { !LibraryStore.shared.isDownloaded($0) }
        if !missing.isEmpty {
            DiagnosticsLog.shared.record(.downloads, .info, "Auto-queued \(missing.count) track(s) on Wi-Fi")
            enqueueBatch(Array(missing.prefix(25)))
        }
    }

    private func pumpQueue() {
        let settings = AppSettingsStore.shared
        if settings.wifiOnlyDownloads && CanvasRepository.isCellularOnlyNow() { return }
        let limit = max(1, settings.layoutProfile().maxConcurrentDownloads)
        while activeTasks.count < limit,
              let nextIdx = items.firstIndex(where: { $0.status == .queued }) {
            let item = items[nextIdx]
            let key = item.id
            items[nextIdx].status = .downloading
            items[nextIdx].progress = 0.02
            LibraryStore.shared.activeDownloads[key] = 0.02

            let tier = settings.downloadQualityTier
            let addons = settings.addons
            let race = settings.addonRaceEnabled
            let track = item.track

            let task = Task { [weak self] in
                do {
                    let dto = try await DownloadManager.shared.download(
                        track: track, tier: tier, addons: addons, raceMode: race
                    ) { prog in
                        Task { @MainActor in
                            LibraryStore.shared.activeDownloads[key] = prog
                            if let s = self, let i = s.items.firstIndex(where: { $0.id == key }) {
                                s.items[i].progress = prog
                            }
                        }
                    }
                    guard !Task.isCancelled else { return }
                    LibraryStore.shared.persistDownloadedDTO(dto)
                    LibraryStore.shared.activeDownloads.removeValue(forKey: key)
                    if let s = self, let i = s.items.firstIndex(where: { $0.id == key }) {
                        s.items[i].status = .completed
                        s.items[i].progress = 1.0
                    }
                    DiagnosticsLog.shared.record(.downloads, .info, "Downloaded \(track.title) (\(dto.formatBadge))")
                } catch is CancellationError {
                    LibraryStore.shared.activeDownloads.removeValue(forKey: key)
                } catch {
                    LibraryStore.shared.activeDownloads.removeValue(forKey: key)
                    if let s = self, let i = s.items.firstIndex(where: { $0.id == key }) {
                        s.items[i].status = .failed
                        s.items[i].error = error.localizedDescription
                    }
                    LibraryStore.shared.lastError = error.localizedDescription
                    DiagnosticsLog.shared.record(.downloads, .error, "Failed \(track.title): \(error.localizedDescription)")
                }
                self?.activeTasks.removeValue(forKey: key)
                self?.pumpQueue()
            }
            activeTasks[key] = task
        }
    }
}
