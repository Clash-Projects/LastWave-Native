import Foundation

public struct TrackBookmark: Identifiable, Codable, Equatable, Sendable {
    public let id: String
    public let trackKey: String
    public let trackTitle: String
    public let trackArtist: String
    public let positionMs: Int64
    public let note: String
    public let createdAt: Date

    public init(
        id: String = UUID().uuidString,
        trackKey: String,
        trackTitle: String,
        trackArtist: String,
        positionMs: Int64,
        note: String,
        createdAt: Date = Date()
    ) {
        self.id = id
        self.trackKey = trackKey
        self.trackTitle = trackTitle
        self.trackArtist = trackArtist
        self.positionMs = positionMs
        self.note = note
        self.createdAt = createdAt
    }
}

public struct BlockedTrackEntry: Identifiable, Codable, Equatable, Sendable {
    public var id: String { key }
    public let key: String
    public let title: String
    public let artist: String
    public let blockedAt: Date

    public init(track: PlayableTrack, blockedAt: Date = Date()) {
        self.key = DuplicateFinder.normalizedKey(for: track)
        self.title = track.title
        self.artist = track.artist
        self.blockedAt = blockedAt
    }
}

public enum SmartShuffle {
    public static func primaryArtist(of track: PlayableTrack) -> String {
        let first = track.artist
            .components(separatedBy: CharacterSet(charactersIn: ",&/"))
            .first ?? track.artist
        return first.lowercased().filter { $0.isLetter || $0.isNumber }
    }

    /// Greedily orders shuffled tracks so the same primary artist does not repeat
    /// back-to-back whenever another artist remains in the pool.
    public static func shuffle(_ tracks: [PlayableTrack], avoidArtistOf current: PlayableTrack? = nil) -> [PlayableTrack] {
        guard tracks.count > 1 else { return tracks }
        var pool = tracks.shuffled()
        var result: [PlayableTrack] = []
        result.reserveCapacity(pool.count)
        var lastArtist = current.map(primaryArtist(of:)) ?? ""

        while !pool.isEmpty {
            if let idx = pool.firstIndex(where: { primaryArtist(of: $0) != lastArtist }) {
                let pick = pool.remove(at: idx)
                lastArtist = primaryArtist(of: pick)
                result.append(pick)
            } else {
                let pick = pool.removeFirst()
                lastArtist = primaryArtist(of: pick)
                result.append(pick)
            }
        }
        return result
    }

    public static func sharesAlbum(_ a: PlayableTrack?, _ b: PlayableTrack?) -> Bool {
        guard let albumA = a?.album?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
              let albumB = b?.album?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
              !albumA.isEmpty, !albumB.isEmpty else { return false }
        return albumA == albumB
    }
}
