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

    public init() {
        self.searchHistory = defaults.stringArray(forKey: "lw_search_history") ?? []
        self.likedTracks = (defaults.data(forKey: "lw_liked_tracks").flatMap { try? JSONDecoder().decode([PlayableTrack].self, from: $0) }) ?? []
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
        downloads = ((try? ctx.fetch(dlDesc)) ?? []).map { $0.toDTO() }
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
        likedTracks.contains { $0.id == track.id || $0.normalizedKey == track.normalizedKey }
    }

    public func toggleLike(_ track: PlayableTrack) {
        let nowLiked: Bool
        if let idx = likedTracks.firstIndex(where: { $0.id == track.id || $0.normalizedKey == track.normalizedKey }) {
            likedTracks.remove(at: idx); nowLiked = false
        } else {
            likedTracks.insert(track, at: 0); nowLiked = true
        }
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
        if added > 0, let data = try? JSONEncoder().encode(likedTracks) {
            defaults.set(data, forKey: "lw_liked_tracks")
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
        downloads.contains { $0.trackKey == track.normalizedKey }
    }

    public func localDownload(for track: PlayableTrack) -> DownloadedTrackDTO? {
        downloads.first { $0.trackKey == track.normalizedKey }
    }

    public func downloadTrack(_ track: PlayableTrack) {
        if AppSettingsStore.shared.wifiOnlyDownloads && CanvasRepository.isCellularOnlyNow() {
            lastError = "Wi-Fi-Only Downloads enabled"
            return
        }
        let key = track.normalizedKey
        guard activeDownloads[key] == nil else { return }
        activeDownloads[key] = 0.01
        let tier = AppSettingsStore.shared.downloadQualityTier
        let addons = AppSettingsStore.shared.addons
        let race = AppSettingsStore.shared.addonRaceEnabled
        Task {
            do {
                let dto = try await DownloadManager.shared.download(track: track, tier: tier, addons: addons, raceMode: race) { prog in
                    Task { @MainActor in LibraryStore.shared.activeDownloads[key] = prog }
                }
                activeDownloads.removeValue(forKey: key)
                if let ctx = container?.mainContext {
                    ctx.insert(DownloadedTrackModel(
                        trackKey: dto.trackKey, title: dto.title, artist: dto.artist, album: dto.album,
                        artworkURL: dto.artworkURL, filePath: dto.filePath, fileSizeBytes: dto.fileSizeBytes,
                        formatBadge: dto.formatBadge, durationMs: dto.durationMs, bitrateKbps: dto.bitrateKbps,
                        isLossless: dto.isLossless, syncedLyrics: dto.syncedLyrics, plainLyrics: dto.plainLyrics
                    ))
                    try? ctx.save()
                }
                reload()
            } catch {
                activeDownloads.removeValue(forKey: key)
                lastError = error.localizedDescription
            }
        }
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
