import ActivityKit
import Foundation

public enum SharedConstants {
    public static let appGroupID = "group.com.lastwave.ios"
    public static let widgetSnapshotKey = "lastwave_widget_snapshot_v1"
    public static let pendingCommandKey = "lastwave_widget_pending_command_v1"
    public static let darwinCommandNotification = "com.lastwave.ios.widgetCommand"
    public static let widgetKindPlayback = "LastWavePlaybackWidget"
    public static let widgetKindLockScreen = "LastWaveLockScreenWidget"
    public static let urlScheme = "lastwave"
    public static let artworkFolderName = "SharedArtwork"
    public static let defaultAccentHex = "#C9FB00"
}

public struct WaveQueueTrack: Codable, Equatable, Hashable, Identifiable, Sendable {
    public var id: String { "\(trackId)#\(queueIndex)" }
    public let trackId: String
    public let queueIndex: Int
    public let title: String
    public let artist: String
    public let artworkURL: String?
    public let videoId: String?

    public init(trackId: String, queueIndex: Int, title: String, artist: String, artworkURL: String? = nil, videoId: String? = nil) {
        self.trackId = trackId
        self.queueIndex = queueIndex
        self.title = title
        self.artist = artist
        self.artworkURL = artworkURL
        self.videoId = videoId
    }
}

public struct WavePlaylistShortcut: Codable, Equatable, Hashable, Identifiable, Sendable {
    public let id: String
    public let title: String

    public init(id: String, title: String) {
        self.id = id
        self.title = title
    }

    public static let defaults: [WavePlaylistShortcut] = [
        WavePlaylistShortcut(id: "liked", title: "Liked"),
        WavePlaylistShortcut(id: "recent", title: "Recent"),
        WavePlaylistShortcut(id: "most_played", title: "Most played"),
    ]
}

public struct WaveWidgetSnapshot: Codable, Equatable, Sendable {
    public var trackId: String
    public var title: String
    public var artist: String
    public var album: String
    public var artworkURL: String?
    public var artworkFileName: String?
    public var isPlaying: Bool
    public var isLiked: Bool
    public var positionMs: Int64
    public var durationMs: Int64
    public var shuffleEnabled: Bool
    public var repeatMode: Int
    public var qualityBadge: String
    public var isLossless: Bool
    public var isAutomixing: Bool
    public var musicHapticsEnabled: Bool
    public var currentLyricLine: String
    public var accentHex: String
    public var nextTracks: [WaveQueueTrack]
    public var recentTracks: [WaveQueueTrack]
    public var playlists: [WavePlaylistShortcut]
    public var updatedAtEpochMs: Int64

    public init(
        trackId: String = "",
        title: String = "",
        artist: String = "",
        album: String = "",
        artworkURL: String? = nil,
        artworkFileName: String? = nil,
        isPlaying: Bool = false,
        isLiked: Bool = false,
        positionMs: Int64 = 0,
        durationMs: Int64 = 0,
        shuffleEnabled: Bool = false,
        repeatMode: Int = 0,
        qualityBadge: String = "",
        isLossless: Bool = false,
        isAutomixing: Bool = false,
        musicHapticsEnabled: Bool = false,
        currentLyricLine: String = "",
        accentHex: String = SharedConstants.defaultAccentHex,
        nextTracks: [WaveQueueTrack] = [],
        recentTracks: [WaveQueueTrack] = [],
        playlists: [WavePlaylistShortcut] = WavePlaylistShortcut.defaults,
        updatedAtEpochMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) {
        self.trackId = trackId
        self.title = title
        self.artist = artist
        self.album = album
        self.artworkURL = artworkURL
        self.artworkFileName = artworkFileName
        self.isPlaying = isPlaying
        self.isLiked = isLiked
        self.positionMs = positionMs
        self.durationMs = durationMs
        self.shuffleEnabled = shuffleEnabled
        self.repeatMode = repeatMode
        self.qualityBadge = qualityBadge
        self.isLossless = isLossless
        self.isAutomixing = isAutomixing
        self.musicHapticsEnabled = musicHapticsEnabled
        self.currentLyricLine = currentLyricLine
        self.accentHex = accentHex
        self.nextTracks = Array(nextTracks.prefix(4))
        self.recentTracks = Array(recentTracks.prefix(4))
        self.playlists = playlists.isEmpty ? WavePlaylistShortcut.defaults : Array(playlists.prefix(8))
        self.updatedAtEpochMs = updatedAtEpochMs
    }

    public var hasTrack: Bool {
        !trackId.isEmpty && !title.isEmpty
    }

    public func progress(at date: Date = Date()) -> Double {
        guard durationMs > 0 else { return 0 }
        let nowMs = Int64(date.timeIntervalSince1970 * 1000)
        let elapsed = (isPlaying && updatedAtEpochMs > 0) ? max(0, nowMs - updatedAtEpochMs) : 0
        let pos = min(durationMs, max(0, positionMs + elapsed))
        return min(1, max(0, Double(pos) / Double(durationMs)))
    }

    public var timerInterval: ClosedRange<Date> {
        let now = Date()
        guard durationMs > 0 else { return now...now.addingTimeInterval(1) }
        let posSec = Double(max(0, positionMs)) / 1000.0
        let durSec = Double(durationMs) / 1000.0
        let start = now.addingTimeInterval(-posSec)
        let end = start.addingTimeInterval(max(1, durSec))
        return start...max(start.addingTimeInterval(1), end)
    }

    public static let placeholder = WaveWidgetSnapshot(
        trackId: "preview",
        title: "Midnight Signal",
        artist: "LastWave",
        album: "Hi-Res Session",
        isPlaying: true,
        isLiked: true,
        positionMs: 74_000,
        durationMs: 226_000,
        qualityBadge: "HI-RES",
        isLossless: true,
        isAutomixing: false,
        musicHapticsEnabled: true,
        currentLyricLine: "Feel every waveform shimmer in glass",
        accentHex: SharedConstants.defaultAccentHex
    )
}

public enum WidgetPendingCommandKind: String, Codable, Sendable {
    case playPause
    case nextTrack
    case previousTrack
    case toggleFavorite
    case toggleMusicHaptics
    case playQueueIndex
    case playTrack
}

public struct WidgetPendingCommand: Codable, Sendable {
    public let kind: WidgetPendingCommandKind
    public let queueIndex: Int?
    public let trackId: String?
    public let timestampMs: Int64

    public init(kind: WidgetPendingCommandKind, queueIndex: Int? = nil, trackId: String? = nil) {
        self.kind = kind
        self.queueIndex = queueIndex
        self.trackId = trackId
        self.timestampMs = Int64(Date().timeIntervalSince1970 * 1000)
    }
}

public struct LastWavePlaybackAttributes: ActivityAttributes, Sendable {
    public struct ContentState: Codable, Hashable, Sendable {
        public var trackId: String
        public var title: String
        public var artist: String
        public var album: String
        public var artworkFileName: String?
        public var artworkURL: String?
        public var isPlaying: Bool
        public var isFavorite: Bool
        public var musicHapticsEnabled: Bool
        public var isAutomixing: Bool
        public var isLossless: Bool
        public var qualityBadge: String
        public var currentLyricLine: String
        public var timerStartEpoch: Double
        public var timerEndEpoch: Double
        public var accentHex: String
        public var waveformSeed: Int

        public init(
            trackId: String,
            title: String,
            artist: String,
            album: String = "",
            artworkFileName: String? = nil,
            artworkURL: String? = nil,
            isPlaying: Bool,
            isFavorite: Bool,
            musicHapticsEnabled: Bool,
            isAutomixing: Bool = false,
            isLossless: Bool = false,
            qualityBadge: String = "",
            currentLyricLine: String = "",
            timerStartEpoch: Double,
            timerEndEpoch: Double,
            accentHex: String = SharedConstants.defaultAccentHex,
            waveformSeed: Int = 1
        ) {
            self.trackId = trackId
            self.title = title
            self.artist = artist
            self.album = album
            self.artworkFileName = artworkFileName
            self.artworkURL = artworkURL
            self.isPlaying = isPlaying
            self.isFavorite = isFavorite
            self.musicHapticsEnabled = musicHapticsEnabled
            self.isAutomixing = isAutomixing
            self.isLossless = isLossless
            self.qualityBadge = qualityBadge
            self.currentLyricLine = currentLyricLine
            self.timerStartEpoch = timerStartEpoch
            self.timerEndEpoch = max(timerStartEpoch + 1, timerEndEpoch)
            self.accentHex = accentHex
            self.waveformSeed = waveformSeed
        }

        public var timerRange: ClosedRange<Date> {
            let start = Date(timeIntervalSince1970: timerStartEpoch)
            let end = Date(timeIntervalSince1970: max(timerStartEpoch + 1, timerEndEpoch))
            return start...end
        }
    }

    public var sessionId: String

    public init(sessionId: String = "active") {
        self.sessionId = sessionId
    }
}

public enum SharedStateStore {
    private static var defaults: UserDefaults {
        UserDefaults(suiteName: SharedConstants.appGroupID) ?? .standard
    }

    public static func containerURL() -> URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: SharedConstants.appGroupID)
    }

    public static func artworkURL(fileName: String?) -> URL? {
        guard let fileName, !fileName.isEmpty, let container = containerURL() else { return nil }
        let url = container.appendingPathComponent(SharedConstants.artworkFolderName).appendingPathComponent(fileName)
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    public static func saveArtworkData(_ data: Data, fileName: String) -> String? {
        guard let container = containerURL() else { return nil }
        let dir = container.appendingPathComponent(SharedConstants.artworkFolderName, isDirectory: true)
        do {
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            let url = dir.appendingPathComponent(fileName)
            try data.write(to: url, options: .atomic)
            return fileName
        } catch {
            return nil
        }
    }

    public static func readSnapshot() -> WaveWidgetSnapshot {
        guard let data = defaults.data(forKey: SharedConstants.widgetSnapshotKey),
              let decoded = try? JSONDecoder().decode(WaveWidgetSnapshot.self, from: data) else {
            return WaveWidgetSnapshot()
        }
        return decoded
    }

    public static func writeSnapshot(_ snapshot: WaveWidgetSnapshot) {
        guard let data = try? JSONEncoder().encode(snapshot) else { return }
        defaults.set(data, forKey: SharedConstants.widgetSnapshotKey)
    }

    public static func enqueueCommand(_ command: WidgetPendingCommand) {
        guard let data = try? JSONEncoder().encode(command) else { return }
        defaults.set(data, forKey: SharedConstants.pendingCommandKey)
        let center = CFNotificationCenterGetDarwinNotifyCenter()
        let name = CFNotificationName(SharedConstants.darwinCommandNotification as CFString)
        CFNotificationCenterPostNotification(center, name, nil, nil, true)
    }

    public static func dequeueCommand() -> WidgetPendingCommand? {
        guard let data = defaults.data(forKey: SharedConstants.pendingCommandKey) else { return nil }
        defaults.removeObject(forKey: SharedConstants.pendingCommandKey)
        return try? JSONDecoder().decode(WidgetPendingCommand.self, from: data)
    }
}
