import Foundation

public enum MediaType: String, Codable, Sendable, CaseIterable {
    case song
    case podcastEpisode
}

public enum RepeatMode: Int, Codable, Sendable, CaseIterable {
    case off = 0
    case all = 1
    case one = 2

    public mutating func cycle() {
        switch self {
        case .off: self = .all
        case .all: self = .one
        case .one: self = .off
        }
    }

    public var systemImage: String {
        switch self {
        case .off: return "repeat"
        case .all: return "repeat"
        case .one: return "repeat.1"
        }
    }
}

public struct PlayableTrack: Identifiable, Codable, Hashable, Sendable {
    public var id: String {
        if let internalTrackId, !internalTrackId.isEmpty { return "internal:\(internalTrackId)" }
        if let videoId, !videoId.isEmpty { return "video:\(videoId)" }
        if let playbackURL, !playbackURL.isEmpty { return "media:\(playbackURL)" }
        return "song:\(title.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())|\(artist.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())"
    }

    public let title: String
    public let artist: String
    public let album: String?
    public let artworkURL: String?
    public let videoId: String?
    public let internalTrackId: String?
    public let playbackURL: String?
    public let playbackMimeType: String?
    public let durationMs: Int64?
    public let mediaType: MediaType
    public let showId: String?
    public let trackNumber: Int?

    public init(
        title: String,
        artist: String,
        album: String? = nil,
        artworkURL: String? = nil,
        videoId: String? = nil,
        internalTrackId: String? = nil,
        playbackURL: String? = nil,
        playbackMimeType: String? = nil,
        durationMs: Int64? = nil,
        mediaType: MediaType = .song,
        showId: String? = nil,
        trackNumber: Int? = nil
    ) {
        self.title = title
        self.artist = artist
        self.album = album
        self.artworkURL = artworkURL
        self.videoId = videoId
        self.internalTrackId = internalTrackId
        self.playbackURL = playbackURL
        self.playbackMimeType = playbackMimeType
        self.durationMs = durationMs
        self.mediaType = mediaType
        self.showId = showId
        self.trackNumber = trackNumber
    }

    public var normalizedKey: String {
        let t = title.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let a = artist.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return "\(a)_\(t)"
    }
}

public enum MixShape: String, Codable, CaseIterable, Sendable, Identifiable {
    case equalPower
    case holdOutgoing
    case bassSwap

    public var id: String { rawValue }

    public var displayName: String {
        switch self {
        case .equalPower: return "Equal Power"
        case .holdOutgoing: return "Hold Outgoing"
        case .bassSwap: return "Bass Swap"
        }
    }
}

public struct DeckBlendTelemetry: Equatable, Sendable {
    public var isActive: Bool
    public var progress: Double
    public var outgoingBPM: Double?
    public var incomingBPM: Double?
    public var outgoingKey: String?
    public var incomingKey: String?
    public var outgoingGain: Float
    public var incomingGain: Float
    public var mixShape: MixShape
    public var incomingTitle: String?
    public var incomingArtist: String?

    public init(
        isActive: Bool = false,
        progress: Double = 0,
        outgoingBPM: Double? = nil,
        incomingBPM: Double? = nil,
        outgoingKey: String? = nil,
        incomingKey: String? = nil,
        outgoingGain: Float = 1,
        incomingGain: Float = 0,
        mixShape: MixShape = .equalPower,
        incomingTitle: String? = nil,
        incomingArtist: String? = nil
    ) {
        self.isActive = isActive
        self.progress = progress
        self.outgoingBPM = outgoingBPM
        self.incomingBPM = incomingBPM
        self.outgoingKey = outgoingKey
        self.incomingKey = incomingKey
        self.outgoingGain = outgoingGain
        self.incomingGain = incomingGain
        self.mixShape = mixShape
        self.incomingTitle = incomingTitle
        self.incomingArtist = incomingArtist
    }

    public static let idle = DeckBlendTelemetry()
}

public struct QualityBadgeInfo: Equatable, Sendable {
    public let label: String
    public let isLossless: Bool
    public let isHiRes: Bool
    public let bitDepth: Int?
    public let samplingRateKHz: Double?
    public let codec: String?
    public let bitrateKbps: Int?
    public let outputRouteName: String
    public let isExternalDAC: Bool
    public let isDirectHardwarePath: Bool

    public var detailSummary: String {
        var parts: [String] = []
        if isHiRes {
            parts.append("Hi-Res Lossless")
        } else if isLossless {
            parts.append("Lossless")
        } else if let codec, !codec.isEmpty {
            parts.append(codec.uppercased())
        }
        if let bitDepth, bitDepth > 0 { parts.append("\(bitDepth)-bit") }
        if let samplingRateKHz, samplingRateKHz > 0 {
            let rounded = samplingRateKHz.rounded()
            if abs(samplingRateKHz - rounded) < 0.05 {
                parts.append("\(Int(rounded)) kHz")
            } else {
                parts.append(String(format: "%.1f kHz", samplingRateKHz))
            }
        }
        if let bitrateKbps, bitrateKbps > 0, !isLossless {
            parts.append("\(bitrateKbps) kbps")
        }
        if isExternalDAC {
            parts.append("DAC")
        }
        return parts.isEmpty ? "Standard" : parts.joined(separator: " · ")
    }
}

public struct MusicPlayerState: Equatable, Sendable {
    public var current: PlayableTrack?
    public var queue: [PlayableTrack]
    public var currentIndex: Int
    public var sourceLabel: String
    public var isEndlessQueue: Bool
    public var isPlaying: Bool
    public var isBuffering: Bool
    public var positionMs: Int64
    public var bufferedPositionMs: Int64
    public var durationMs: Int64
    public var shuffleEnabled: Bool
    public var repeatMode: RepeatMode
    public var speed: Float
    public var pitchSemitones: Float
    public var bitrateKbps: Int?
    public var audioCodec: String?
    public var isLossless: Bool
    public var bitDepth: Int?
    public var samplingRateKHz: Double?
    public var sleepTimerRemainingMs: Int64?
    public var sleepAtEndOfTrack: Bool
    public var error: String?
    public var isJamActive: Bool
    public var isCrossfading: Bool
    public var deckBlendTelemetry: DeckBlendTelemetry
    public var appVolume: Float
    public var outputRouteName: String
    public var isExternalDAC: Bool

    public init(
        current: PlayableTrack? = nil,
        queue: [PlayableTrack] = [],
        currentIndex: Int = -1,
        sourceLabel: String = "LastWave",
        isEndlessQueue: Bool = false,
        isPlaying: Bool = false,
        isBuffering: Bool = false,
        positionMs: Int64 = 0,
        bufferedPositionMs: Int64 = 0,
        durationMs: Int64 = 0,
        shuffleEnabled: Bool = false,
        repeatMode: RepeatMode = .off,
        speed: Float = 1.0,
        pitchSemitones: Float = 0.0,
        bitrateKbps: Int? = nil,
        audioCodec: String? = nil,
        isLossless: Bool = false,
        bitDepth: Int? = nil,
        samplingRateKHz: Double? = nil,
        sleepTimerRemainingMs: Int64? = nil,
        sleepAtEndOfTrack: Bool = false,
        error: String? = nil,
        isJamActive: Bool = false,
        isCrossfading: Bool = false,
        deckBlendTelemetry: DeckBlendTelemetry = .idle,
        appVolume: Float = 1.0,
        outputRouteName: String = "iPhone",
        isExternalDAC: Bool = false
    ) {
        self.current = current
        self.queue = queue
        self.currentIndex = currentIndex
        self.sourceLabel = sourceLabel
        self.isEndlessQueue = isEndlessQueue
        self.isPlaying = isPlaying
        self.isBuffering = isBuffering
        self.positionMs = positionMs
        self.bufferedPositionMs = bufferedPositionMs
        self.durationMs = durationMs
        self.shuffleEnabled = shuffleEnabled
        self.repeatMode = repeatMode
        self.speed = speed
        self.pitchSemitones = pitchSemitones
        self.bitrateKbps = bitrateKbps
        self.audioCodec = audioCodec
        self.isLossless = isLossless
        self.bitDepth = bitDepth
        self.samplingRateKHz = samplingRateKHz
        self.sleepTimerRemainingMs = sleepTimerRemainingMs
        self.sleepAtEndOfTrack = sleepAtEndOfTrack
        self.error = error
        self.isJamActive = isJamActive
        self.isCrossfading = isCrossfading
        self.deckBlendTelemetry = deckBlendTelemetry
        self.appVolume = appVolume
        self.outputRouteName = outputRouteName
        self.isExternalDAC = isExternalDAC
    }

    public var qualityBadge: QualityBadgeInfo {
        let rate = samplingRateKHz ?? 0
        let depth = bitDepth ?? 0
        let hiRes = isLossless && (rate > 48.0 || depth > 16)
        let label: String
        if hiRes {
            label = "HI-RES"
        } else if isLossless {
            label = "LOSSLESS"
        } else if let codec = audioCodec?.lowercased(), codec.contains("flac") || codec.contains("alac") {
            label = "LOSSLESS"
        } else if let kbps = bitrateKbps, kbps >= 220 {
            label = "HQ \(kbps)"
        } else if let kbps = bitrateKbps, kbps > 0 {
            label = "\(kbps)k"
        } else {
            label = "OPUS"
        }
        return QualityBadgeInfo(
            label: label,
            isLossless: isLossless,
            isHiRes: hiRes,
            bitDepth: bitDepth,
            samplingRateKHz: samplingRateKHz,
            codec: audioCodec,
            bitrateKbps: bitrateKbps,
            outputRouteName: outputRouteName,
            isExternalDAC: isExternalDAC,
            isDirectHardwarePath: isExternalDAC && isLossless
        )
    }

    public var progressFraction: Double {
        guard durationMs > 0 else { return 0 }
        return min(1, max(0, Double(positionMs) / Double(durationMs)))
    }
}

public enum VocalRole: String, Codable, Sendable {
    case leadLeft
    case duetRight
    case unisonCenter
    case backgroundSubline
}

public struct LyricSyllable: Equatable, Hashable, Codable, Sendable {
    public let timeMs: Int64
    public let durationMs: Int64
    public let text: String
    public let isBackground: Bool
    public let appendToPrevious: Bool

    public init(timeMs: Int64, durationMs: Int64, text: String, isBackground: Bool = false, appendToPrevious: Bool = false) {
        self.timeMs = timeMs
        self.durationMs = durationMs
        self.text = text
        self.isBackground = isBackground
        self.appendToPrevious = appendToPrevious
    }
}

public struct LyricLine: Identifiable, Equatable, Hashable, Codable, Sendable {
    public let id: String
    public let timeMs: Int64
    public let durationMs: Int64
    public let text: String
    public let syllables: [LyricSyllable]
    public var transliteration: String?
    public var translation: String?
    public let role: VocalRole
    public let isRTL: Bool

    public var hasSyllables: Bool { !syllables.isEmpty }

    public init(
        id: String? = nil,
        timeMs: Int64,
        durationMs: Int64 = 0,
        text: String,
        syllables: [LyricSyllable] = [],
        transliteration: String? = nil,
        translation: String? = nil,
        role: VocalRole = .leadLeft,
        isRTL: Bool = false
    ) {
        self.id = id ?? "\(timeMs)|\(text.hashValue)"
        self.timeMs = timeMs
        self.durationMs = durationMs
        self.text = text
        self.syllables = syllables
        self.transliteration = transliteration
        self.translation = translation
        self.role = role
        self.isRTL = isRTL
    }
}

public struct LyricsPayload: Equatable, Sendable {
    public var lines: [LyricLine]
    public var isSynced: Bool
    public var isWordSynced: Bool
    public var plainLyrics: String?
    public var isInstrumental: Bool
    public var source: String?
    public var detectedLanguage: String?
    public var isTranslated: Bool
    public var isRomanized: Bool

    public var isRTL: Bool {
        lines.contains(where: \.isRTL) || (plainLyrics.map(LRCParser.isRTLText) ?? false)
    }

    public init(
        lines: [LyricLine],
        isSynced: Bool,
        isWordSynced: Bool = false,
        plainLyrics: String? = nil,
        isInstrumental: Bool = false,
        source: String? = nil,
        detectedLanguage: String? = nil,
        isTranslated: Bool = false,
        isRomanized: Bool = false
    ) {
        self.lines = lines
        self.isSynced = isSynced
        self.isWordSynced = isWordSynced
        self.plainLyrics = plainLyrics
        self.isInstrumental = isInstrumental
        self.source = source
        self.detectedLanguage = detectedLanguage
        self.isTranslated = isTranslated
        self.isRomanized = isRomanized
    }
}

public enum LyricsState: Equatable, Sendable {
    case idle
    case loading
    case loaded(LyricsPayload)
    case empty
    case error(String)
}

public enum BrowseEntityKind: String, Codable, Sendable {
    case track
    case video
    case artist
    case album
    case playlist
    case podcast
}

public struct BrowseEntity: Identifiable, Hashable, Codable, Sendable {
    public let id: String
    public let kind: BrowseEntityKind
    public let name: String
    public let subtitle: String?
    public let browseId: String
    public let playlistId: String?
    public let artworkURL: String?

    public init(id: String? = nil, kind: BrowseEntityKind, name: String, subtitle: String? = nil, browseId: String, playlistId: String? = nil, artworkURL: String? = nil) {
        self.id = id ?? "\(kind.rawValue):\(browseId)"
        self.kind = kind
        self.name = name
        self.subtitle = subtitle
        self.browseId = browseId
        self.playlistId = playlistId
        self.artworkURL = artworkURL
    }
}

public struct HomeCardItem: Identifiable, Hashable, Sendable {
    public let id: String
    public let title: String
    public let subtitle: String
    public let artworkURL: String?
    public let kind: BrowseEntityKind
    public let videoId: String?
    public let browseId: String?
    public let playlistId: String?
    public let durationSeconds: Int?

    public init(
        id: String? = nil,
        title: String,
        subtitle: String,
        artworkURL: String? = nil,
        kind: BrowseEntityKind = .track,
        videoId: String? = nil,
        browseId: String? = nil,
        playlistId: String? = nil,
        durationSeconds: Int? = nil
    ) {
        self.id = id ?? "\(kind.rawValue):\(videoId ?? browseId ?? playlistId ?? title)"
        self.title = title
        self.subtitle = subtitle
        self.artworkURL = artworkURL
        self.kind = kind
        self.videoId = videoId
        self.browseId = browseId
        self.playlistId = playlistId
        self.durationSeconds = durationSeconds
    }

    public func toPlayableTrack() -> PlayableTrack? {
        guard let videoId, !videoId.isEmpty else { return nil }
        return PlayableTrack(
            title: title,
            artist: subtitle,
            artworkURL: artworkURL,
            videoId: videoId,
            durationMs: durationSeconds.map { Int64($0) * 1000 }
        )
    }
}

public struct HomeShelfModel: Identifiable, Hashable, Sendable {
    public let id: String
    public let title: String
    public let items: [HomeCardItem]

    public init(id: String, title: String, items: [HomeCardItem]) {
        self.id = id
        self.title = title
        self.items = items
    }
}

public struct SearchResultsModel: Sendable {
    public var songs: [PlayableTrack]
    public var videos: [PlayableTrack]
    public var artists: [BrowseEntity]
    public var albums: [BrowseEntity]
    public var playlists: [BrowseEntity]

    public init(songs: [PlayableTrack] = [], videos: [PlayableTrack] = [], artists: [BrowseEntity] = [], albums: [BrowseEntity] = [], playlists: [BrowseEntity] = []) {
        self.songs = songs
        self.videos = videos
        self.artists = artists
        self.albums = albums
        self.playlists = playlists
    }

    public var isEmpty: Bool {
        songs.isEmpty && videos.isEmpty && artists.isEmpty && albums.isEmpty && playlists.isEmpty
    }
}

public struct SavedPlaylistDTO: Identifiable, Hashable, Sendable {
    public let id: String
    public var title: String
    public var subtitle: String
    public var mode: String
    public var tracks: [PlayableTrack]
    public var createdAt: Date
    public var isPinned: Bool
    public var customCoverPath: String?

    public init(id: String, title: String, subtitle: String = "", mode: String = "custom", tracks: [PlayableTrack] = [], createdAt: Date = Date(), isPinned: Bool = false, customCoverPath: String? = nil) {
        self.id = id
        self.title = title
        self.subtitle = subtitle
        self.mode = mode
        self.tracks = tracks
        self.createdAt = createdAt
        self.isPinned = isPinned
        self.customCoverPath = customCoverPath
    }
}

public struct DownloadedTrackDTO: Identifiable, Hashable, Sendable {
    public let id: String
    public let trackKey: String
    public let title: String
    public let artist: String
    public let album: String
    public let artworkURL: String?
    public let filePath: String
    public let fileSizeBytes: Int64
    public let formatBadge: String
    public let durationMs: Int64
    public let bitrateKbps: Int?
    public let isLossless: Bool
    public let syncedLyrics: String?
    public let plainLyrics: String?
    public let downloadedAt: Date

    public func toPlayableTrack() -> PlayableTrack {
        PlayableTrack(
            title: title,
            artist: artist,
            album: album.isEmpty ? nil : album,
            artworkURL: artworkURL,
            internalTrackId: trackKey,
            playbackURL: URL(fileURLWithPath: filePath).absoluteString,
            durationMs: durationMs > 0 ? durationMs : nil
        )
    }
}

public struct ListeningHistoryDTO: Identifiable, Hashable, Sendable {
    public let id: String
    public let trackKey: String
    public let title: String
    public let artist: String
    public let album: String
    public let listenedAt: Date
    public let durationMs: Int64
    public let source: String
}

public struct TrackStatRow: Identifiable, Hashable, Sendable {
    public let id: String
    public let title: String
    public let artist: String
    public let artworkURL: String?
    public let playCount: Int
    public let totalPlayTimeMs: Int64
}

public struct ListeningStatsDTO: Sendable {
    public var totalScrobbles: Int
    public var estimatedMinutes: Int
    public var topTracks: [TrackStatRow]
    public var recentListens: [ListeningHistoryDTO]

    public init(totalScrobbles: Int = 0, estimatedMinutes: Int = 0, topTracks: [TrackStatRow] = [], recentListens: [ListeningHistoryDTO] = []) {
        self.totalScrobbles = totalScrobbles
        self.estimatedMinutes = estimatedMinutes
        self.topTracks = topTracks
        self.recentListens = recentListens
    }
}

public struct AudioTagData: Equatable, Sendable {
    public var filePath: String
    public var title: String
    public var artist: String
    public var album: String
    public var genre: String
    public var date: String
    public var trackNumber: String
    public var lyrics: String
    public var artworkURL: String?

    public init(filePath: String, title: String = "", artist: String = "", album: String = "", genre: String = "", date: String = "", trackNumber: String = "", lyrics: String = "", artworkURL: String? = nil) {
        self.filePath = filePath
        self.title = title
        self.artist = artist
        self.album = album
        self.genre = genre
        self.date = date
        self.trackNumber = trackNumber
        self.lyrics = lyrics
        self.artworkURL = artworkURL
    }
}

public enum MusicHapticsMode: String, Codable, CaseIterable, Sendable, Identifiable {
    case wholeSong
    case bassAndBeats
    case vocalsOnly

    public var id: String { rawValue }
    public var label: String {
        switch self {
        case .wholeSong: return "Whole Song"
        case .bassAndBeats: return "Bass & Beats"
        case .vocalsOnly: return "Vocals Only"
        }
    }
    public var subtitle: String {
        switch self {
        case .wholeSong: return "Full-range taps, bass kicks, and rhythmic textures"
        case .bassAndBeats: return "Deep sub-bass drops and drum transients (40-130 Hz)"
        case .vocalsOnly: return "Follows lead vocal phrasing and emphasis (300-3,200 Hz)"
        }
    }
}

public enum MusicHapticsIntensity: String, Codable, CaseIterable, Sendable, Identifiable {
    case light
    case medium
    case strong

    public var id: String { rawValue }
    public var label: String { rawValue.capitalized }
    public var amplitudeScale: Float {
        switch self {
        case .light: return 0.62
        case .medium: return 0.88
        case .strong: return 1.00
        }
    }
}

public enum MusicHapticsBackend: String, Codable, CaseIterable, Sendable, Identifiable {
    case auto
    case coreHaptics
    case tapticFallback

    public var id: String { rawValue }
    public var label: String {
        switch self {
        case .auto: return "Auto (CoreHaptics → Taptic)"
        case .coreHaptics: return "CoreHaptics Only"
        case .tapticFallback: return "Taptic Fallback (LiveContainer)"
        }
    }
    public var subtitle: String {
        switch self {
        case .auto: return "Uses CoreHaptics and falls back automatically if the host blocks it"
        case .coreHaptics: return "Full layered CoreHaptics patterns (best when sideloaded directly)"
        case .tapticFallback: return "Uses UIImpactFeedback + system Taptic pops (reliable inside LiveContainer)"
        }
    }
}

public struct MusicHapticsConfig: Equatable, Codable, Sendable {
    public var enabled: Bool
    public var mode: MusicHapticsMode
    public var intensity: MusicHapticsIntensity
    public var pauseOnLowPowerMode: Bool
    public var preferSystemMusicHaptics: Bool
    public var backend: MusicHapticsBackend

    public init(
        enabled: Bool = false,
        mode: MusicHapticsMode = .wholeSong,
        intensity: MusicHapticsIntensity = .medium,
        pauseOnLowPowerMode: Bool = true,
        preferSystemMusicHaptics: Bool = true,
        backend: MusicHapticsBackend = .auto
    ) {
        self.enabled = enabled
        self.mode = mode
        self.intensity = intensity
        self.pauseOnLowPowerMode = pauseOnLowPowerMode
        self.preferSystemMusicHaptics = preferSystemMusicHaptics
        self.backend = backend
    }

    private enum CodingKeys: String, CodingKey {
        case enabled, mode, intensity, pauseOnLowPowerMode, preferSystemMusicHaptics, backend
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.enabled = try c.decodeIfPresent(Bool.self, forKey: .enabled) ?? false
        self.mode = try c.decodeIfPresent(MusicHapticsMode.self, forKey: .mode) ?? .wholeSong
        self.intensity = try c.decodeIfPresent(MusicHapticsIntensity.self, forKey: .intensity) ?? .medium
        self.pauseOnLowPowerMode = try c.decodeIfPresent(Bool.self, forKey: .pauseOnLowPowerMode) ?? true
        self.preferSystemMusicHaptics = try c.decodeIfPresent(Bool.self, forKey: .preferSystemMusicHaptics) ?? true
        self.backend = try c.decodeIfPresent(MusicHapticsBackend.self, forKey: .backend) ?? .auto
    }
}

public enum PlaybackStreamMode: String, Codable, CaseIterable, Sendable, Identifiable {
    case auto
    case instantAVPlayer
    case fullDSPEngine

    public var id: String { rawValue }
    public var label: String {
        switch self {
        case .auto: return "Auto (Fast + DSP)"
        case .instantAVPlayer: return "Instant Start (AVPlayer)"
        case .fullDSPEngine: return "Full DSP Buffer (AVAudioEngine)"
        }
    }
    public var subtitle: String {
        switch self {
        case .auto: return "Streams immediately when EQ/Haptics are off; parallel-caches for full DSP when enabled"
        case .instantAVPlayer: return "Starts remote songs in ~0.4s via native streaming (EQ/Haptics on cached tracks)"
        case .fullDSPEngine: return "Always parallel-caches into AVAudioEngine for 15-band EQ, Haptics & Automix"
        }
    }
}

public enum ThemeMode: String, Codable, CaseIterable, Sendable, Identifiable {
    case system
    case light
    case dark

    public var id: String { rawValue }
    public var label: String { rawValue.capitalized }
}

public enum AccentMode: String, Codable, CaseIterable, Sendable, Identifiable {
    case dynamic
    case manual
    case monochrome

    public var id: String { rawValue }
    public var label: String { rawValue.capitalized }
}

public struct CanvasArtwork: Equatable, Sendable {
    public let videoURL: URL
    public let provider: String
    public let title: String?
    public let artist: String?

    public init(videoURL: URL, provider: String, title: String? = nil, artist: String? = nil) {
        self.videoURL = videoURL
        self.provider = provider
        self.title = title
        self.artist = artist
    }
}

// MARK: - Protocols

public protocol AudioEngineProtocol: AnyObject, Sendable {
    var onStateChange: (@Sendable (MusicPlayerState) -> Void)? { get set }
    var onTrackFinished: (@Sendable () -> Void)? { get set }
    var onPositionTick: (@Sendable (Int64, Int64) -> Void)? { get set }
    var onRhythmLevel: (@Sendable (Float, Float) -> Void)? { get set }
    func play(track: PlayableTrack, streamURL: URL, headers: [String: String], startMs: Int64) async throws
    func queueNext(track: PlayableTrack, streamURL: URL, headers: [String: String]) async
    func pause()
    func resume()
    func seek(toMs: Int64)
    func setVolume(_ volume: Float)
    func setSpeedAndPitch(speed: Float, pitchSemitones: Float)
    func applyEqualizer(_ settings: EqualizerSettings)
    func setReplayGain(trackGainDb: Float, enabled: Bool)
    func setSkipSilenceEnabled(_ enabled: Bool)
    func setAutomix(enabled: Bool, crossfadeSeconds: Double, mixShape: MixShape)
    func stop()
}

public protocol MusicHapticsControlling: AnyObject, Sendable {
    func updateConfig(_ config: MusicHapticsConfig)
    func setPlaybackActive(_ isPlaying: Bool)
    func processPCMBuffer(samples: [Float], sampleRate: Double, channelCount: Int)
    func triggerPreviewPulse()
    func stop()
}

public protocol LyricsProviding: Sendable {
    func fetchLyrics(for track: PlayableTrack, localSyncedLrc: String?, localPlain: String?) async -> LyricsState
}

public protocol ScrobblingService: Sendable {
    func updateNowPlaying(track: PlayableTrack) async
    func scrobble(track: PlayableTrack, startedAt: Date) async
}


// MARK: - Quality Tier & Unified Resolved Stream

public enum AudioQualityTier: String, Codable, CaseIterable, Sendable, Identifiable {
    case dataSaver
    case standard
    case cdLossless
    case hiResLossless

    public var id: String { rawValue }

    public var label: String {
        switch self {
        case .dataSaver: return "Data Saver"
        case .standard: return "Standard"
        case .cdLossless: return "CD Lossless"
        case .hiResLossless: return "Hi-Res Lossless"
        }
    }

    public var subtitle: String {
        switch self {
        case .dataSaver: return "AAC up to 96 kbps"
        case .standard: return "AAC 128-256 kbps (YouTube Music)"
        case .cdLossless: return "16-bit / 44.1 kHz FLAC (Addon -> AAC fallback)"
        case .hiResLossless: return "24-bit / up to 192 kHz FLAC (Addon -> AAC fallback)"
        }
    }

    /// Maps to Kotlin LosslessMusicApi quality constants.
    public var losslessQualityCode: Int {
        switch self {
        case .dataSaver: return 4
        case .standard: return -1
        case .cdLossless: return 6
        case .hiResLossless: return 27
        }
    }

    /// Max bitrate cap for InnerTube AAC selection.
    public var maxYouTubeBitrateBps: Int? {
        switch self {
        case .dataSaver: return 96_000
        case .standard, .cdLossless, .hiResLossless: return nil
        }
    }

    public var usesLosslessAddon: Bool {
        self == .cdLossless || self == .hiResLossless
    }
}

public struct ResolvedAudioStream: Sendable, Equatable {
    public let url: URL
    public let mimeType: String
    public let codec: String?
    public let bitrateKbps: Int?
    public let bitDepth: Int?
    public let samplingRateKHz: Double?
    public let durationMs: Int64?
    public let contentLength: Int64?
    public let requestHeaders: [String: String]
    public let isLossless: Bool
    public let isHiRes: Bool
    public let sourceName: String
    public let clientProfile: String
    public let videoId: String?
    public let isHLS: Bool
    public let isLocalFile: Bool

    public init(
        url: URL,
        mimeType: String,
        codec: String? = nil,
        bitrateKbps: Int? = nil,
        bitDepth: Int? = nil,
        samplingRateKHz: Double? = nil,
        durationMs: Int64? = nil,
        contentLength: Int64? = nil,
        requestHeaders: [String: String] = [:],
        isLossless: Bool = false,
        isHiRes: Bool = false,
        sourceName: String = "YouTube Music",
        clientProfile: String = "",
        videoId: String? = nil,
        isHLS: Bool = false,
        isLocalFile: Bool = false
    ) {
        self.url = url
        self.mimeType = mimeType
        self.codec = codec
        self.bitrateKbps = bitrateKbps
        self.bitDepth = bitDepth
        self.samplingRateKHz = samplingRateKHz
        self.durationMs = durationMs
        self.contentLength = contentLength
        self.requestHeaders = requestHeaders
        self.isLossless = isLossless
        self.isHiRes = isHiRes
        self.sourceName = sourceName
        self.clientProfile = clientProfile
        self.videoId = videoId
        self.isHLS = isHLS
        self.isLocalFile = isLocalFile
    }
}

public enum AudioPlaybackError: Error, LocalizedError, Sendable {
    case unsupportedContainer(String)
    case streamRejected(Int)
    case decoderFailed(String)

    public var errorDescription: String? {
        switch self {
        case .unsupportedContainer(let detail): return "Unsupported iOS audio format: \(detail)"
        case .streamRejected(let code): return "Audio CDN rejected stream (HTTP \(code))"
        case .decoderFailed(let detail): return "Audio playback failed: \(detail)"
        }
    }
}
