import Foundation
import Network

public actor CanvasRepository {
    public static let shared = CanvasRepository()
    private let http: HTTPClient
    private var cache: [String: CanvasArtwork?] = [:]
    private let maxCacheEntries = 64

    public init(http: HTTPClient = .shared) { self.http = http }

    public func canvasFor(track: PlayableTrack, allowCellular: Bool = true) async -> CanvasArtwork? {
        let title = Self.stripNoise(track.title)
        let artist = Self.stripNoise(track.artist)
        guard !title.isEmpty, !artist.isEmpty else { return nil }
        let key = "song|\(track.videoId ?? "\(artist)-\(title)")"
        if let existing = cache[key] { return existing }
        if !allowCellular && Self.isCurrentlyOnCellular() { return nil }

        // Mirror CanvasRepository.kt order: Apple Music animated artwork -> Tidal -> fallback query
        let found: CanvasArtwork?
        if let apple = await queryAppleMusicAnimatedArtwork(title: title, artist: artist, album: track.album) {
            found = apple
        } else {
            found = await queryTidalCanvas(title: title, artist: artist)
        }
        if cache.count >= maxCacheEntries, let first = cache.keys.first { cache.removeValue(forKey: first) }
        cache[key] = .some(found)
        return found
    }

    public func cached(for track: PlayableTrack) -> CanvasArtwork? {
        let key = "song|\(track.videoId ?? "\(Self.stripNoise(track.artist))-\(Self.stripNoise(track.title))")"
        return cache[key] ?? nil
    }

    private func queryAppleMusicAnimatedArtwork(title: String, artist: String, album: String?) async -> CanvasArtwork? {
        guard var comps = URLComponents(string: "https://itunes.apple.com/search") else { return nil }
        comps.queryItems = [
            URLQueryItem(name: "term", value: "\(artist) \(album ?? title)"),
            URLQueryItem(name: "entity", value: "album"),
            URLQueryItem(name: "limit", value: "3"),
        ]
        guard let url = comps.url,
              let (_, body) = try? await http.string(url: url, headers: ["User-Agent": "LastWave-iOS/5.2.1"]),
              let data = body.data(using: .utf8),
              let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let results = root["results"] as? [[String: Any]] else { return nil }
        for item in results {
            guard let collURLStr = item["collectionViewUrl"] as? String, let collURL = URL(string: collURLStr),
                  let (_, html) = try? await http.string(url: collURL, headers: ["User-Agent": "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_6) AppleWebKit/605.1.15"]),
                  let m3u8 = Self.firstMatch(in: html, pattern: #"https://mvod\.itunes\.apple\.com/[^"'\s]+\.m3u8"#),
                  let videoURL = URL(string: m3u8) else { continue }
            return CanvasArtwork(videoURL: videoURL, provider: "Apple Music", title: item["collectionName"] as? String, artist: item["artistName"] as? String)
        }
        return nil
    }

    private func queryTidalCanvas(title: String, artist: String) async -> CanvasArtwork? {
        guard var comps = URLComponents(string: "https://api.tidal.com/v1/search/tracks") else { return nil }
        comps.queryItems = [URLQueryItem(name: "query", value: "\(artist) \(title)"), URLQueryItem(name: "limit", value: "3"), URLQueryItem(name: "countryCode", value: "US")]
        guard let url = comps.url,
              let (code, body) = try? await http.string(url: url, headers: ["x-tidal-token": "CzET4vdadNUFQ5JU"], allowErrorStatus: true),
              code == 200,
              let data = body.data(using: .utf8),
              let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let items = root["items"] as? [[String: Any]] else { return nil }
        for item in items {
            guard let album = item["album"] as? [String: Any],
                  let coverId = album["videoCover"] as? String, !coverId.isEmpty else { continue }
            let path = coverId.replacingOccurrences(of: "-", with: "/")
            if let videoURL = URL(string: "https://resources.tidal.com/videos/\(path)/750x750.mp4") {
                return CanvasArtwork(videoURL: videoURL, provider: "Tidal", title: item["title"] as? String, artist: artist)
            }
        }
        return nil
    }

    private static func stripNoise(_ raw: String) -> String {
        let cleaned = raw
            .replacingOccurrences(of: #"\((?:from|official|lyrical|video|audio)[^)]*\)|\[[^\]]*\]"#, with: " ", options: [.regularExpression, .caseInsensitive])
            .replacingOccurrences(of: #"\s+"#, with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespaces)
        return cleaned.isEmpty ? raw : cleaned
    }

    private static func firstMatch(in text: String, pattern: String) -> String? {
        guard let rx = try? NSRegularExpression(pattern: pattern),
              let m = rx.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
              let r = Range(m.range, in: text) else { return nil }
        return String(text[r])
    }

    private static func isCurrentlyOnCellular() -> Bool {
        NetworkPathTracker.shared.isCellularOnly
    }
}

private final class NetworkPathTracker: @unchecked Sendable {
    static let shared = NetworkPathTracker()
    private let monitor = NWPathMonitor()
    private let lock = NSLock()
    private var cellularOnly = false

    private init() {
        monitor.pathUpdateHandler = { [weak self] path in
            let onCell = path.usesInterfaceType(.cellular) && !path.usesInterfaceType(.wifi)
            self?.lock.withLock { self?.cellularOnly = onCell }
        }
        monitor.start(queue: DispatchQueue(label: "com.lastwave.ios.networkpath"))
    }

    var isCellularOnly: Bool { lock.withLock { cellularOnly } }
}
