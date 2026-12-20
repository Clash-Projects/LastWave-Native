import Foundation
import SwiftData

/// SwiftData mirror of Android Room AppDatabase v17 (all 8 entities).

@Model
public final class DownloadedTrackModel {
    @Attribute(.unique) public var trackKey: String
    public var title: String
    public var artist: String
    public var album: String
    public var artworkURL: String?
    public var filePath: String
    public var fileSizeBytes: Int64
    public var formatBadge: String
    public var durationMs: Int64
    public var bitrateKbps: Int?
    public var isLossless: Bool
    public var hasLyrics: Bool
    public var syncedLyrics: String?
    public var plainLyrics: String?
    public var lrcFilePath: String?
    public var downloadedAt: Date

    public init(trackKey: String, title: String, artist: String, album: String = "", artworkURL: String? = nil, filePath: String, fileSizeBytes: Int64 = 0, formatBadge: String = "AUDIO", durationMs: Int64 = 0, bitrateKbps: Int? = nil, isLossless: Bool = false, syncedLyrics: String? = nil, plainLyrics: String? = nil, lrcFilePath: String? = nil, downloadedAt: Date = Date()) {
        self.trackKey = trackKey; self.title = title; self.artist = artist; self.album = album
        self.artworkURL = artworkURL; self.filePath = filePath; self.fileSizeBytes = fileSizeBytes
        self.formatBadge = formatBadge; self.durationMs = durationMs; self.bitrateKbps = bitrateKbps
        self.isLossless = isLossless; self.hasLyrics = !(syncedLyrics ?? plainLyrics ?? "").isEmpty
        self.syncedLyrics = syncedLyrics; self.plainLyrics = plainLyrics
        self.lrcFilePath = lrcFilePath; self.downloadedAt = downloadedAt
    }

    public func toDTO() -> DownloadedTrackDTO {
        DownloadedTrackDTO(
            id: trackKey, trackKey: trackKey, title: title, artist: artist, album: album,
            artworkURL: artworkURL, filePath: filePath, fileSizeBytes: fileSizeBytes,
            formatBadge: formatBadge, durationMs: durationMs, bitrateKbps: bitrateKbps,
            isLossless: isLossless, syncedLyrics: syncedLyrics, plainLyrics: plainLyrics,
            downloadedAt: downloadedAt
        )
    }
}

@Model
public final class SavedPlaylistModel {
    @Attribute(.unique) public var playlistId: String
    public var title: String
    public var subtitle: String
    public var mode: String
    public var tracksJSON: String
    public var createdAt: Date
    public var discoverSignature: String?
    public var customCoverPath: String?
    public var isPinned: Bool
    public var companionId: String?

    public init(playlistId: String = UUID().uuidString, title: String, subtitle: String = "", mode: String = "custom", tracksJSON: String = "[]", createdAt: Date = Date(), discoverSignature: String? = nil, customCoverPath: String? = nil, isPinned: Bool = false, companionId: String? = nil) {
        self.playlistId = playlistId; self.title = title; self.subtitle = subtitle; self.mode = mode
        self.tracksJSON = tracksJSON; self.createdAt = createdAt; self.discoverSignature = discoverSignature
        self.customCoverPath = customCoverPath; self.isPinned = isPinned; self.companionId = companionId
    }

    public func toDTO() -> SavedPlaylistDTO {
        let tracks = (tracksJSON.data(using: .utf8).flatMap { try? JSONDecoder().decode([PlayableTrack].self, from: $0) }) ?? []
        return SavedPlaylistDTO(id: playlistId, title: title, subtitle: subtitle, mode: mode, tracks: tracks, createdAt: createdAt, isPinned: isPinned, customCoverPath: customCoverPath)
    }
}

@Model
public final class ListeningHistoryModel {
    @Attribute(.unique) public var eventId: String
    public var trackKey: String
    public var title: String
    public var artist: String
    public var album: String
    public var listenedAt: Date
    public var durationMs: Int64
    public var source: String
    public var sourceAccount: String

    public init(eventId: String, trackKey: String, title: String, artist: String, album: String = "", listenedAt: Date = Date(), durationMs: Int64 = 0, source: String = "local", sourceAccount: String = "") {
        self.eventId = eventId; self.trackKey = trackKey; self.title = title; self.artist = artist
        self.album = album; self.listenedAt = listenedAt; self.durationMs = durationMs
        self.source = source; self.sourceAccount = sourceAccount
    }

    public func toDTO() -> ListeningHistoryDTO {
        ListeningHistoryDTO(id: eventId, trackKey: trackKey, title: title, artist: artist, album: album, listenedAt: listenedAt, durationMs: durationMs, source: source)
    }
}

@Model
public final class SongPlayStatsModel {
    @Attribute(.unique) public var trackKey: String
    public var title: String
    public var artist: String
    public var videoId: String?
    public var artworkURL: String?
    public var totalPlayTimeMs: Int64
    public var playCount: Int
    public var skipCount: Int
    public var lastPlayedAt: Date

    public init(trackKey: String, title: String, artist: String, videoId: String? = nil, artworkURL: String? = nil, totalPlayTimeMs: Int64 = 0, playCount: Int = 0, skipCount: Int = 0, lastPlayedAt: Date = Date()) {
        self.trackKey = trackKey; self.title = title; self.artist = artist; self.videoId = videoId
        self.artworkURL = artworkURL; self.totalPlayTimeMs = totalPlayTimeMs
        self.playCount = playCount; self.skipCount = skipCount; self.lastPlayedAt = lastPlayedAt
    }
}

@Model
public final class ArtworkCacheModel {
    @Attribute(.unique) public var cacheKey: String
    public var artworkURL: String
    public var updatedAt: Date

    public init(cacheKey: String, artworkURL: String, updatedAt: Date = Date()) {
        self.cacheKey = cacheKey; self.artworkURL = artworkURL; self.updatedAt = updatedAt
    }
}

@Model
public final class RecommendationExclusionModel {
    @Attribute(.unique) public var trackKey: String
    public var title: String
    public var artist: String
    public var excludedAt: Date

    public init(trackKey: String, title: String, artist: String, excludedAt: Date = Date()) {
        self.trackKey = trackKey; self.title = title; self.artist = artist; self.excludedAt = excludedAt
    }
}

@Model
public final class RelatedGraphEdgeModel {
    @Attribute(.unique) public var edgeKey: String
    public var sourceTrackKey: String
    public var targetVideoId: String
    public var targetTitle: String
    public var targetArtist: String
    public var weight: Double

    public init(edgeKey: String, sourceTrackKey: String, targetVideoId: String, targetTitle: String, targetArtist: String, weight: Double = 1.0) {
        self.edgeKey = edgeKey; self.sourceTrackKey = sourceTrackKey; self.targetVideoId = targetVideoId
        self.targetTitle = targetTitle; self.targetArtist = targetArtist; self.weight = weight
    }
}

@Model
public final class PodcastProgressModel {
    @Attribute(.unique) public var episodeId: String
    public var showId: String
    public var positionMs: Int64
    public var durationMs: Int64
    public var updatedAt: Date

    public init(episodeId: String, showId: String, positionMs: Int64, durationMs: Int64, updatedAt: Date = Date()) {
        self.episodeId = episodeId; self.showId = showId; self.positionMs = positionMs
        self.durationMs = durationMs; self.updatedAt = updatedAt
    }
}

@Model
public final class LyricsCacheModel {
    @Attribute(.unique) public var trackKey: String
    public var syncedLrc: String?
    public var plainLyrics: String?
    public var isWordSynced: Bool
    public var isInstrumental: Bool
    public var source: String
    public var updatedAt: Date

    public init(trackKey: String, syncedLrc: String? = nil, plainLyrics: String? = nil, isWordSynced: Bool = false, isInstrumental: Bool = false, source: String = "Cached", updatedAt: Date = Date()) {
        self.trackKey = trackKey; self.syncedLrc = syncedLrc; self.plainLyrics = plainLyrics
        self.isWordSynced = isWordSynced; self.isInstrumental = isInstrumental
        self.source = source; self.updatedAt = updatedAt
    }
}

public enum LastWaveDatabase {
    public static func makeContainer() throws -> ModelContainer {
        let schema = Schema([
            DownloadedTrackModel.self,
            SavedPlaylistModel.self,
            ListeningHistoryModel.self,
            SongPlayStatsModel.self,
            ArtworkCacheModel.self,
            RecommendationExclusionModel.self,
            RelatedGraphEdgeModel.self,
            PodcastProgressModel.self,
            LyricsCacheModel.self,
        ])
        let config = ModelConfiguration(schema: schema, isStoredInMemoryOnly: false)
        return try ModelContainer(for: schema, configurations: [config])
    }
}
