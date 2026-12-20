import Foundation

public struct SponsorSegment: Codable, Sendable, Equatable {
    public let category: String
    public let segment: [Double]
    public var startSeconds: Double { segment.first ?? 0 }
    public var endSeconds: Double { segment.count > 1 ? segment[1] : 0 }
}

public actor SponsorBlockClient {
    public static let shared = SponsorBlockClient()
    private let http: HTTPClient
    private var cache: [String: [SponsorSegment]] = [:]

    public init(http: HTTPClient = .shared) { self.http = http }

    /// Mirrors SyncedVideoRepository.fetchIntroOffsetMs(): SponsorBlock music_offtopic intro skip.
    public func fetchIntroOffsetMs(videoId: String) async -> Int64 {
        guard !videoId.isEmpty else { return 0 }
        let segments = await fetchSegments(videoId: videoId, categories: ["music_offtopic"])
        for seg in segments where seg.startSeconds <= 2.5 && seg.endSeconds > seg.startSeconds {
            return Int64((seg.endSeconds - seg.startSeconds) * 1000.0)
        }
        return 0
    }

    public func fetchSegments(videoId: String, categories: [String] = ["music_offtopic", "intro", "outro", "sponsor"]) async -> [SponsorSegment] {
        guard !videoId.isEmpty else { return [] }
        if let cached = cache[videoId] { return cached }
        guard var comps = URLComponents(string: "https://sponsor.ajay.app/api/skipSegments") else { return [] }
        comps.queryItems = [URLQueryItem(name: "videoID", value: videoId)] + categories.map { URLQueryItem(name: "category", value: $0) }
        guard let url = comps.url,
              let (code, body) = try? await http.string(url: url, headers: ["User-Agent": "LastWave-iOS/5.2.1"], allowErrorStatus: true),
              code == 200,
              let data = body.data(using: .utf8),
              let decoded = try? JSONDecoder().decode([SponsorSegment].self, from: data) else {
            cache[videoId] = []; return []
        }
        cache[videoId] = decoded
        return decoded
    }
}
