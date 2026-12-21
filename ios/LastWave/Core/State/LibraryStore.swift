import AVFoundation
import Foundation
import Observation
import SwiftData

@MainActor
@Observable
public final class LibraryStore {
    public static let shared = LibraryStore()

    public var playlists: [SavedPlaylistDTO] = []
    public var likedTracks: [PlayableTrack] = []
    public var downloads: [DownloadedTrackDTO] = []
    public var history: [ListeningHistoryDTO] = []
    public var stats = ListeningStatsDTO()
    public var searchHistory: [String] = []
    public var activeDownloads: [String: Double] = [:]
    public var isSyncingYTM = false
    public var lastError: String?

    private var container: ModelContainer?
    private let defaults = UserDefaults(suiteName: SharedConstants.appGroupID) ?? .standard
    private var likedKeys: Set<String> = []
    private var downloadsByKey: [String: DownloadedTrackDTO] = [:]

    public init() {
        self.searchHistory = defaults.stringArray(forKey: "lw_search_history") ?? []
        let loadedLikes = (defaults.data(forKey: "lw_liked_tracks").flatMap { try? JSONDecoder().decode([PlayableTrack].self, from: $0) }) ?? []
        self.likedTracks = loadedLikes
        self.likedKeys = Set(loadedLikes.flatMap { [$0.id, $0.normalizedKey] })
        self.container = try? LastWaveDatabase.makeContainer()
        reload()
    }

    public func attachContainer(_ container: ModelContainer) {
        self.container = container
        reload()
    }

    public func reload() {
        guard let ctx = container?.mainContext else { return }
        let plDesc = FetchDescriptor<SavedPlaylistModel>(sortBy: [SortDescriptor(\.createdAt, order: .reverse)])
        playlists = ((try? ctx.fetch(plDesc)) ?? []).map { $0.toDTO() }
        let dlDesc = FetchDescriptor<DownloadedTrackModel>(sortBy: [SortDescriptor(\.downloadedAt, order: .reverse)])
        let loadedDls = ((try? ctx.fetch(dlDesc)) ?? []).map { $0.toDTO() }
        downloads = loadedDls
        var dlMap: [String: DownloadedTrackDTO] = [:]
        dlMap.reserveCapacity(loadedDls.count)
        for d in loadedDls where dlMap[d.trackKey] == nil { dlMap[d.trackKey] = d }
        downloadsByKey = dlMap
        let hiDesc = FetchDescriptor<ListeningHistoryModel>(sortBy: [SortDescriptor(\.listenedAt, order: .reverse)])
        history = Array(((try? ctx.fetch(hiDesc)) ?? []).prefix(200).map { $0.toDTO() })
        let stDesc = FetchDescriptor<SongPlayStatsModel>(sortBy: [SortDescriptor(\.totalPlayTimeMs, order: .reverse)])
        let statRows = ((try? ctx.fetch(stDesc)) ?? []).prefix(50).map {
            TrackStatRow(id: $0.trackKey, title: $0.title, artist: $0.artist, artworkURL: $0.artworkURL, playCount: $0.playCount, totalPlayTimeMs: $0.totalPlayTimeMs)
        }
        let totalMs = statRows.reduce(Int64(0)) { $0 + $1.totalPlayTimeMs }
        stats = ListeningStatsDTO(totalScrobbles: history.count, estimatedMinutes: Int(totalMs / 60_000), topTracks: Array(statRows), recentListens: history)
    }

    public func isLiked(_ track: PlayableTrack) -> Bool {
        likedKeys.contains(track.id) || likedKeys.contains(track.normalizedKey)
    }

    private func rebuildLikedIndex() {
        var keys = Set<String>()
        keys.reserveCapacity(likedTracks.count * 2)
        for t in likedTracks {
            keys.insert(t.id)
            keys.insert(t.normalizedKey)
        }
        likedKeys = keys
    }

    public func toggleLike(_ track: PlayableTrack) {
        let nowLiked: Bool
        if let idx = likedTracks.firstIndex(where: { $0.id == track.id || $0.normalizedKey == track.normalizedKey }) {
            likedTracks.remove(at: idx); nowLiked = false
        } else {
            likedTracks.insert(track, at: 0); nowLiked = true
        }
        rebuildLikedIndex()
        if let data = try? JSONEncoder().encode(likedTracks) { defaults.set(data, forKey: "lw_liked_tracks") }
        if let vid = track.videoId {
            Task { _ = await InnerTubeAPI.shared.setVideoLike(videoId: vid, liked: nowLiked) }
        }
    }

    public func mergeLikedTracks(_ incoming: [PlayableTrack]) {
        var added = 0
        for track in incoming.reversed() {
            if !likedTracks.contains(where: { $0.id == track.id || $0.normalizedKey == track.normalizedKey }) {
                likedTracks.insert(track, at: 0)
                added += 1
            }
        }
        if added > 0 {
            rebuildLikedIndex()
            if let data = try? JSONEncoder().encode(likedTracks) { defaults.set(data, forKey: "lw_liked_tracks") }
        }
    }

    public func upsertSyncedPlaylist(title: String, subtitle: String, mode: String, tracks: [PlayableTrack]) {
        guard !tracks.isEmpty, let ctx = container?.mainContext else { return }
        let json = (try? JSONEncoder().encode(tracks)).flatMap { String(data: $0, encoding: .utf8) } ?? "[]"
        let desc = FetchDescriptor<SavedPlaylistModel>(predicate: #Predicate { $0.title == title && $0.mode == mode })
        if let existing = (try? ctx.fetch(desc))?.first {
            existing.tracksJSON = json
            existing.subtitle = subtitle
        } else {
            ctx.insert(SavedPlaylistModel(title: title, subtitle: subtitle, mode: mode, tracksJSON: json))
        }
        try? ctx.save(); reload()
    }

    public func createPlaylist(title: String, subtitle: String = "", mode: String = "custom", tracks: [PlayableTrack] = []) {
        guard let ctx = container?.mainContext else { return }
        let json = (try? JSONEncoder().encode(tracks)).flatMap { String(data: $0, encoding: .utf8) } ?? "[]"
        let model = SavedPlaylistModel(title: title, subtitle: subtitle, mode: mode, tracksJSON: json)
        ctx.insert(model); try? ctx.save(); reload()
    }

    public func deletePlaylist(id: String) {
        guard let ctx = container?.mainContext else { return }
        let desc = FetchDescriptor<SavedPlaylistModel>(predicate: #Predicate { $0.playlistId == id })
        if let found = try? ctx.fetch(desc) { for m in found { ctx.delete(m) }; try? ctx.save(); reload() }
    }

    public func addTrack(_ track: PlayableTrack, toPlaylistId id: String) {
        guard let ctx = container?.mainContext else { return }
        let desc = FetchDescriptor<SavedPlaylistModel>(predicate: #Predicate { $0.playlistId == id })
        guard let model = (try? ctx.fetch(desc))?.first else { return }
        var current = model.toDTO().tracks
        if !current.contains(where: { $0.id == track.id }) { current.append(track) }
        model.tracksJSON = (try? JSONEncoder().encode(current)).flatMap { String(data: $0, encoding: .utf8) } ?? model.tracksJSON
        try? ctx.save(); reload()
    }

    public func removeTrack(at index: Int, fromPlaylistId id: String) {
        guard let ctx = container?.mainContext else { return }
        let desc = FetchDescriptor<SavedPlaylistModel>(predicate: #Predicate { $0.playlistId == id })
        guard let model = (try? ctx.fetch(desc))?.first else { return }
        var current = model.toDTO().tracks
        guard current.indices.contains(index) else { return }
        current.remove(at: index)
        model.tracksJSON = (try? JSONEncoder().encode(current)).flatMap { String(data: $0, encoding: .utf8) } ?? model.tracksJSON
        try? ctx.save(); reload()
    }

    public func deduplicatePlaylist(playlistId id: String) -> Int {
        guard let ctx = container?.mainContext else { return 0 }
        let desc = FetchDescriptor<SavedPlaylistModel>(predicate: #Predicate { $0.playlistId == id })
        guard let model = (try? ctx.fetch(desc))?.first else { return 0 }
        let result = DuplicateFinder.uniqueTracks(model.toDTO().tracks)
        guard result.removedCount > 0 else { return 0 }
        model.tracksJSON = (try? JSONEncoder().encode(result.kept)).flatMap { String(data: $0, encoding: .utf8) } ?? model.tracksJSON
        try? ctx.save(); reload()
        return result.removedCount
    }

    public func importM3UPlaylist(title: String, entries: [M3UEntry]) -> Int {
        var tracks: [PlayableTrack] = []
        for (idx, e) in entries.enumerated() {
            let vid = M3UCodec.extractYouTubeVideoId(from: e.url)
            let safeURL = (e.url?.hasPrefix("http") == true && vid == nil) ? e.url : nil
            let t = PlayableTrack(
                title: e.title,
                artist: e.artist,
                videoId: vid,
                internalTrackId: vid == nil ? "m3u_\(idx)_\(HTTPClient.sha1Hex("\(e.artist)|\(e.title)").prefix(8))" : nil,
                playbackURL: safeURL,
                durationMs: e.durationSeconds > 0 ? Int64(e.durationSeconds) * 1000 : nil
            )
            tracks.append(t)
        }
        guard !tracks.isEmpty else { return 0 }
        createPlaylist(title: title, subtitle: "Imported M3U · \(tracks.count) tracks", mode: "m3u", tracks: tracks)
        return tracks.count
    }

    public func recordListen(track: PlayableTrack, durationMs: Int64) {
        guard let ctx = container?.mainContext else { return }
        let key = track.normalizedKey
        let eventId = HTTPClient.sha256Hex("local|\(key)|\(Int(Date().timeIntervalSince1970))")
        ctx.insert(ListeningHistoryModel(eventId: eventId, trackKey: key, title: track.title, artist: track.artist, album: track.album ?? "", listenedAt: Date(), durationMs: durationMs))
        let stDesc = FetchDescriptor<SongPlayStatsModel>(predicate: #Predicate { $0.trackKey == key })
        if let existing = (try? ctx.fetch(stDesc))?.first {
            existing.playCount += 1; existing.totalPlayTimeMs += max(0, durationMs); existing.lastPlayedAt = Date()
        } else {
            ctx.insert(SongPlayStatsModel(trackKey: key, title: track.title, artist: track.artist, videoId: track.videoId, artworkURL: track.artworkURL, totalPlayTimeMs: max(0, durationMs), playCount: 1, lastPlayedAt: Date()))
        }
        try? ctx.save(); reload()
    }

    public func isDownloaded(_ track: PlayableTrack) -> Bool {
        downloadsByKey[track.normalizedKey] != nil
    }

    public func localDownload(for track: PlayableTrack) -> DownloadedTrackDTO? {
        downloadsByKey[track.normalizedKey]
    }

    public func downloadTrack(_ track: PlayableTrack) {
        DownloadQueueManager.shared.enqueue(track)
    }

    public func persistDownloadedDTO(_ dto: DownloadedTrackDTO) {
        guard let ctx = container?.mainContext else { return }
        let key = dto.trackKey
        let desc = FetchDescriptor<DownloadedTrackModel>(predicate: #Predicate { $0.trackKey == key })
        if let existing = (try? ctx.fetch(desc))?.first {
            existing.filePath = dto.filePath
            existing.fileSizeBytes = dto.fileSizeBytes
            existing.formatBadge = dto.formatBadge
            existing.durationMs = dto.durationMs
            existing.bitrateKbps = dto.bitrateKbps
            existing.isLossless = dto.isLossless
            existing.syncedLyrics = dto.syncedLyrics
            existing.plainLyrics = dto.plainLyrics
            existing.downloadedAt = dto.downloadedAt
        } else {
            ctx.insert(DownloadedTrackModel(
                trackKey: dto.trackKey, title: dto.title, artist: dto.artist, album: dto.album,
                artworkURL: dto.artworkURL, filePath: dto.filePath, fileSizeBytes: dto.fileSizeBytes,
                formatBadge: dto.formatBadge, durationMs: dto.durationMs, bitrateKbps: dto.bitrateKbps,
                isLossless: dto.isLossless, syncedLyrics: dto.syncedLyrics, plainLyrics: dto.plainLyrics
            ))
        }
        try? ctx.save()
        reload()
    }

    public func cleanMissingDownloads() -> Int {
        guard let ctx = container?.mainContext else { return 0 }
        let desc = FetchDescriptor<DownloadedTrackModel>()
        guard let rows = try? ctx.fetch(desc) else { return 0 }
        var removed = 0
        for row in rows {
            if !FileManager.default.fileExists(atPath: row.filePath) {
                ctx.delete(row)
                removed += 1
            }
        }
        if removed > 0 {
            try? ctx.save()
            reload()
            DiagnosticsLog.shared.record(.downloads, .info, "Cleaned \(removed) missing download record(s)")
        }
        return removed
    }

    public func dailyListeningHeatmap(days: Int = 84) -> (cells: [(date: Date, minutes: Int)], currentStreak: Int, bestStreak: Int) {
        let cal = Calendar.current
        let today = cal.startOfDay(for: Date())
        var buckets: [Date: Int64] = [:]
        if let ctx = container?.mainContext {
            let desc = FetchDescriptor<ListeningHistoryModel>()
            if let rows = try? ctx.fetch(desc) {
                for r in rows {
                    let day = cal.startOfDay(for: r.listenedAt)
                    buckets[day, default: 0] += max(0, r.durationMs)
                }
            }
        } else {
            for r in history {
                let day = cal.startOfDay(for: r.listenedAt)
                buckets[day, default: 0] += max(0, r.durationMs)
            }
        }
        var cells: [(date: Date, minutes: Int)] = []
        cells.reserveCapacity(days)
        var best = 0
        var run = 0
        for offset in stride(from: days - 1, through: 0, by: -1) {
            let d = cal.date(byAdding: .day, value: -offset, to: today) ?? today
            let mins = Int((buckets[d] ?? 0) / 60_000)
            let displayMins = (buckets[d] ?? 0) > 0 ? max(1, mins) : 0
            cells.append((date: d, minutes: displayMins))
            if displayMins > 0 {
                run += 1
                if run > best { best = run }
            } else {
                run = 0
            }
        }
        var cur = 0
        for c in cells.reversed() {
            if c.minutes > 0 { cur += 1 }
            else if c.date == today { continue }
            else { break }
        }
        return (cells, cur, best)
    }

    public func importLocalAudioFile(url: URL) async -> Bool {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let ext = url.pathExtension.lowercased()
        guard ["flac", "alac", "m4a", "mp4", "mp3", "wav", "aiff"].contains(ext) else {
            lastError = "Unsupported audio format: .\(ext)"
            return false
        }
        let dst = DownloadManager.downloadsDirectory().appendingPathComponent(url.lastPathComponent)
        do {
            if FileManager.default.fileExists(atPath: dst.path) {
                try FileManager.default.removeItem(at: dst)
            }
            try FileManager.default.copyItem(at: url, to: dst)
            let tags = await AudioTagWriter.readTags(from: dst)
            let fallbackTitle = url.deletingPathExtension().lastPathComponent
            let title = tags.title.isEmpty ? fallbackTitle : tags.title
            let artist = tags.artist.isEmpty ? "Local Artist" : tags.artist
            let asset = AVURLAsset(url: dst)
            let durSec = (try? await asset.load(.duration)).map(CMTimeGetSeconds) ?? 0
            let durMs = durSec.isFinite && durSec > 0 ? Int64(durSec * 1000.0) : 0
            let attrs = (try? FileManager.default.attributesOfItem(atPath: dst.path)) ?? [:]
            let sizeBytes = (attrs[.size] as? NSNumber)?.int64Value ?? 0
            let isLossless = ["flac", "alac", "wav", "aiff"].contains(ext)
            let key = "\(artist.lowercased())_\(title.lowercased())"
            if let ctx = container?.mainContext {
                ctx.insert(DownloadedTrackModel(
                    trackKey: key, title: title, artist: artist, album: tags.album,
                    filePath: dst.path, fileSizeBytes: sizeBytes, formatBadge: ext.uppercased(),
                    durationMs: durMs, isLossless: isLossless,
                    syncedLyrics: tags.lyrics.contains("[") ? tags.lyrics : nil,
                    plainLyrics: tags.lyrics.isEmpty ? nil : tags.lyrics
                ))
                try? ctx.save()
            }
            reload()
            return true
        } catch {
            lastError = error.localizedDescription
            return false
        }
    }

    public func deleteDownload(trackKey: String) {
        guard let ctx = container?.mainContext else { return }
        let desc = FetchDescriptor<DownloadedTrackModel>(predicate: #Predicate { $0.trackKey == trackKey })
        if let found = try? ctx.fetch(desc) {
            for m in found {
                let path = m.filePath
                Task { await DownloadManager.shared.deleteFile(at: path) }
                ctx.delete(m)
            }
            try? ctx.save(); reload()
        }
    }

    public func saveEditedTags(_ tags: AudioTagData) async -> Bool {
        let url = URL(fileURLWithPath: tags.filePath)
        let ok = AudioTagWriter.embedMetadata(
            fileURL: url, title: tags.title, artist: tags.artist, album: tags.album,
            lyrics: tags.lyrics, date: tags.date, genre: tags.genre, trackNumber: Int(tags.trackNumber)
        )
        if ok, let ctx = container?.mainContext {
            let path = tags.filePath
            let desc = FetchDescriptor<DownloadedTrackModel>(predicate: #Predicate { $0.filePath == path })
            if let model = (try? ctx.fetch(desc))?.first {
                model.title = tags.title; model.artist = tags.artist; model.album = tags.album
                model.syncedLyrics = tags.lyrics.contains("[") ? tags.lyrics : model.syncedLyrics
                model.plainLyrics = tags.lyrics
                try? ctx.save(); reload()
            }
        }
        return ok
    }

    public func importSpotifyPlaylist(urlOrId: String, onProgress: @escaping @Sendable (MatchProgress) -> Void) async throws -> ExternalImportResult {
        let token = await SpotifyAuthManager.shared.validAccessToken()
        let preview = try await PlaylistImporters.shared.fetchSpotifyPlaylist(urlOrId: urlOrId, personalToken: token ?? AppSettingsStore.shared.spotifyToken())
        let res = await PlaylistImporters.shared.matchRows(preview, onProgress: onProgress)
        if !res.tracks.isEmpty { createPlaylist(title: res.suggestedTitle, subtitle: "Imported from Spotify", mode: "imported", tracks: res.tracks) }
        return res
    }

    public func importAppleMusicPlaylist(urlOrId: String, onProgress: @escaping @Sendable (MatchProgress) -> Void = { _ in }) async throws -> ExternalImportResult {
        let preview = try await PlaylistImporters.shared.fetchAppleMusicPlaylist(urlOrId: urlOrId)
        let res = await PlaylistImporters.shared.matchRows(preview, onProgress: onProgress)
        if !res.tracks.isEmpty { createPlaylist(title: res.suggestedTitle, subtitle: "Imported from Apple Music", mode: "imported", tracks: res.tracks) }
        return res
    }

    public func importCSVPlaylist(title: String, csv: String) async -> ExternalImportResult {
        let preview = PlaylistImporters.parseCSV(title: title, csv: csv)
        let res = await PlaylistImporters.shared.matchRows(preview)
        if !res.tracks.isEmpty { createPlaylist(title: title, subtitle: "Imported from CSV", mode: "imported", tracks: res.tracks) }
        return res
    }

    public func syncWithYouTubeMusic() async {
        guard await InnerTubeAuthManager.shared.isConnected() else { return }
        isSyncingYTM = true; defer { isSyncingYTM = false }
        let remote = await InnerTubeAPI.shared.fetchLibraryPlaylists()
        for entity in remote.prefix(12) {
            guard let pl = try? await InnerTubeAPI.shared.fetchPlaylist(entity.browseId, maxTracks: 100) else { continue }
            if !playlists.contains(where: { $0.title == pl.title }) {
                createPlaylist(title: pl.title, subtitle: "YouTube Music", mode: "ytm_sync", tracks: pl.tracks)
            }
        }
    }

    public func recordSearchQuery(_ q: String) {
        let t = q.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty else { return }
        searchHistory.removeAll { $0.lowercased() == t.lowercased() }
        searchHistory.insert(t, at: 0)
        searchHistory = Array(searchHistory.prefix(15))
        defaults.set(searchHistory, forKey: "lw_search_history")
    }

    public func clearSearchHistory() {
        searchHistory = []
        defaults.removeObject(forKey: "lw_search_history")
    }

    // MARK: - Additional SwiftData Entities (Room AppDatabase v17 Parity)

    public func cachedArtworkURL(forKey key: String) -> String? {
        guard let ctx = container?.mainContext else { return nil }
        let desc = FetchDescriptor<ArtworkCacheModel>(predicate: #Predicate { $0.cacheKey == key })
        return (try? ctx.fetch(desc))?.first?.artworkURL
    }

    public func cacheArtworkURL(_ url: String, forKey key: String) {
        guard let ctx = container?.mainContext, !url.isEmpty else { return }
        let desc = FetchDescriptor<ArtworkCacheModel>(predicate: #Predicate { $0.cacheKey == key })
        if let existing = (try? ctx.fetch(desc))?.first {
            existing.artworkURL = url; existing.updatedAt = Date()
        } else {
            ctx.insert(ArtworkCacheModel(cacheKey: key, artworkURL: url, updatedAt: Date()))
        }
        try? ctx.save()
    }

    public func excludeFromRecommendations(_ track: PlayableTrack) {
        guard let ctx = container?.mainContext else { return }
        let key = track.normalizedKey
        let desc = FetchDescriptor<RecommendationExclusionModel>(predicate: #Predicate { $0.trackKey == key })
        if (try? ctx.fetch(desc))?.isEmpty ?? true {
            ctx.insert(RecommendationExclusionModel(trackKey: key, title: track.title, artist: track.artist))
            try? ctx.save()
        }
    }

    public func isExcludedFromRecommendations(_ track: PlayableTrack) -> Bool {
        guard let ctx = container?.mainContext else { return false }
        let key = track.normalizedKey
        let desc = FetchDescriptor<RecommendationExclusionModel>(predicate: #Predicate { $0.trackKey == key })
        return !((try? ctx.fetch(desc)) ?? []).isEmpty
    }

    public func recordRelatedEdge(from source: PlayableTrack, to target: PlayableTrack, weight: Double = 1.0) {
        guard let ctx = container?.mainContext, let tVid = target.videoId, !tVid.isEmpty else { return }
        let sKey = source.normalizedKey
        let eKey = "\(sKey)|\(tVid)"
        let desc = FetchDescriptor<RelatedGraphEdgeModel>(predicate: #Predicate { $0.edgeKey == eKey })
        if let existing = (try? ctx.fetch(desc))?.first {
            existing.weight += weight
        } else {
            ctx.insert(RelatedGraphEdgeModel(edgeKey: eKey, sourceTrackKey: sKey, targetVideoId: tVid, targetTitle: target.title, targetArtist: target.artist, weight: weight))
        }
        try? ctx.save()
    }

    public func savePodcastProgress(episodeId: String, showId: String, positionMs: Int64, durationMs: Int64) {
        guard let ctx = container?.mainContext, !episodeId.isEmpty else { return }
        let desc = FetchDescriptor<PodcastProgressModel>(predicate: #Predicate { $0.episodeId == episodeId })
        if let existing = (try? ctx.fetch(desc))?.first {
            existing.positionMs = positionMs; existing.durationMs = durationMs; existing.updatedAt = Date()
        } else {
            ctx.insert(PodcastProgressModel(episodeId: episodeId, showId: showId, positionMs: positionMs, durationMs: durationMs))
        }
        try? ctx.save()
    }

    public func podcastProgress(episodeId: String) -> (positionMs: Int64, durationMs: Int64)? {
        guard let ctx = container?.mainContext else { return nil }
        let desc = FetchDescriptor<PodcastProgressModel>(predicate: #Predicate { $0.episodeId == episodeId })
        guard let row = (try? ctx.fetch(desc))?.first else { return nil }
        return (row.positionMs, row.durationMs)
    }
}
