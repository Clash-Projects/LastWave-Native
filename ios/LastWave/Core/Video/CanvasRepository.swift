import Foundation
import Network

/// Looping video Canvas resolver with persistent disk cache:
/// Apple Music animated artwork (song + album) -> Spotify Canvas (Pathfinder + canvaz protobuf) -> Tidal videoCover.
public actor CanvasRepository {
    public static let shared = CanvasRepository()
    private let http: HTTPClient
    private var cache: [String: DiskEntry] = [:]
    private var diskLoaded = false
    private let maxCacheEntries = 256
    private let ttlSeconds: TimeInterval = 7 * 24 * 3600

    private static let spotifySearchHash = "bc1ca2fcd0ba1013a0fc88e6cc4f190af501851e3dafd3e1ef85840297694428"
    private static let spotifyPathfinder = "https://api-partner.spotify.com/pathfinder/v1/query"
    private static let spotifyCanvasEndpoint = "https://spclient.wg.spotify.com/canvaz-cache/v0/canvases"
    private static let spotifyWebUA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private static let spotifyIOSUA = "Spotify/9.0.34.593 iOS/18.4 (iPhone15,3)"

    private struct DiskEntry: Codable, Sendable {
        let videoURL: String?
        let provider: String?
        let title: String?
        let artist: String?
        let savedAt: TimeInterval

        var artwork: CanvasArtwork? {
            guard let raw = videoURL, let url = URL(string: raw), let prov = provider else { return nil }
            return CanvasArtwork(videoURL: url, provider: prov, title: title, artist: artist)
        }
    }

    public init(http: HTTPClient = .shared) { self.http = http }

    private static var cacheFileURL: URL? {
        FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first?.appendingPathComponent("LastWaveCanvasCache.json")
    }

    private func loadDiskCacheIfNeeded() {
        guard !diskLoaded else { return }
        diskLoaded = true
        guard let url = Self.cacheFileURL,
              let data = try? Data(contentsOf: url),
              let decoded = try? JSONDecoder().decode([String: DiskEntry].self, from: data) else { return }
        let now = Date().timeIntervalSince1970
        cache = decoded.filter { now - $0.value.savedAt < ttlSeconds }
    }

    private func saveDiskCache() {
        guard let url = Self.cacheFileURL,
              let data = try? JSONEncoder().encode(cache) else { return }
        try? data.write(to: url, options: .atomic)
    }

    public func canvasFor(track: PlayableTrack, allowCellular: Bool = true) async -> CanvasArtwork? {
        loadDiskCacheIfNeeded()
        let title = Self.stripNoise(track.title)
        let artist = Self.stripNoise(track.artist)
        guard !title.isEmpty, !artist.isEmpty else { return nil }
        let key = "song|\(track.videoId ?? "\(artist)-\(title)")"
        let now = Date().timeIntervalSince1970
        if let existing = cache[key], now - existing.savedAt < ttlSeconds {
            return existing.artwork
        }
        if !allowCellular && Self.isCurrentlyOnCellular() { return nil }

        let found: CanvasArtwork?
        if let apple = await queryAppleMusicAnimatedArtwork(title: title, artist: artist, album: track.album) {
            found = apple
        } else if let spotify = await querySpotifyCanvas(title: title, artist: artist, durationMs: track.durationMs) {
            found = spotify
        } else {
            found = await queryTidalCanvas(title: title, artist: artist)
        }

        if cache.count >= maxCacheEntries {
            let sorted = cache.sorted { $0.value.savedAt < $1.value.savedAt }
            for (k, _) in sorted.prefix(max(1, cache.count - maxCacheEntries + 1)) {
                cache.removeValue(forKey: k)
            }
        }
        cache[key] = DiskEntry(
            videoURL: found?.videoURL.absoluteString,
            provider: found?.provider,
            title: found?.title,
            artist: found?.artist,
            savedAt: now
        )
        saveDiskCache()
        return found
    }

    public func cached(for track: PlayableTrack) -> CanvasArtwork? {
        loadDiskCacheIfNeeded()
        let key = "song|\(track.videoId ?? "\(Self.stripNoise(track.artist))-\(Self.stripNoise(track.title))")"
        return cache[key]?.artwork
    }

    public func clearCache() {
        cache.removeAll()
        diskLoaded = true
        if let url = Self.cacheFileURL {
            try? FileManager.default.removeItem(at: url)
        }
        Task { await AnimatedArtworkCache.shared.clearCache() }
    }

    /// Direct `.mp4` resolver for Apple's iOS 26+ `MPMediaItemAnimatedArtwork` Lock Screen API.
    /// Prefers Spotify Canvas (portrait 9:16 -> 3:4 full-screen Lock Screen) then Tidal (1:1 square).
    public func mp4CanvasForLockScreen(track: PlayableTrack, allowCellular: Bool = true) async -> CanvasArtwork? {
        loadDiskCacheIfNeeded()
        let title = Self.stripNoise(track.title)
        let artist = Self.stripNoise(track.artist)
        guard !title.isEmpty, !artist.isEmpty else { return nil }
        let key = "mp4|\(track.videoId ?? "\(artist)-\(title)")"
        let now = Date().timeIntervalSince1970
        if let existing = cache[key], now - existing.savedAt < ttlSeconds {
            return existing.artwork
        }
        if !allowCellular && Self.isCurrentlyOnCellular() { return nil }

        let found: CanvasArtwork?
        if let spotify = await querySpotifyCanvas(title: title, artist: artist, durationMs: track.durationMs) {
            found = spotify
        } else {
            found = await queryTidalCanvas(title: title, artist: artist)
        }

        if cache.count >= maxCacheEntries {
            let sorted = cache.sorted { $0.value.savedAt < $1.value.savedAt }
            for (k, _) in sorted.prefix(max(1, cache.count - maxCacheEntries + 1)) {
                cache.removeValue(forKey: k)
            }
        }
        cache[key] = DiskEntry(
            videoURL: found?.videoURL.absoluteString,
            provider: found?.provider,
            title: found?.title,
            artist: found?.artist,
            savedAt: now
        )
        saveDiskCache()
        return found
    }

    // MARK: - Apple Music Animated Artwork (Song + Album)

    private func queryAppleMusicAnimatedArtwork(title: String, artist: String, album: String?) async -> CanvasArtwork? {
        let queries: [(term: String, entity: String, urlKey: String)] = [
            ("\(artist) \(title)", "song", "collectionViewUrl"),
            ("\(artist) \(album ?? title)", "album", "collectionViewUrl"),
        ]
        for q in queries {
            guard var comps = URLComponents(string: "https://itunes.apple.com/search") else { continue }
            comps.queryItems = [
                URLQueryItem(name: "term", value: q.term),
                URLQueryItem(name: "entity", value: q.entity),
                URLQueryItem(name: "limit", value: "3"),
            ]
            guard let url = comps.url,
                  let (_, body) = try? await http.string(url: url, headers: ["User-Agent": "LastWave-iOS/5.2.1"]),
                  let data = body.data(using: .utf8),
                  let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let results = root["results"] as? [[String: Any]] else { continue }
            for item in results {
                guard let collURLStr = item[q.urlKey] as? String, let collURL = URL(string: collURLStr),
                      let (_, html) = try? await http.string(url: collURL, headers: ["User-Agent": "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_6) AppleWebKit/605.1.15"]),
                      let m3u8 = Self.firstMatch(in: html, pattern: #"https://mvod\.itunes\.apple\.com/[^"'\s]+\.m3u8"#),
                      let videoURL = URL(string: m3u8) else { continue }
                return CanvasArtwork(videoURL: videoURL, provider: "Apple Music", title: (item["collectionName"] as? String) ?? title, artist: (item["artistName"] as? String) ?? artist)
            }
        }
        return nil
    }

    // MARK: - Spotify Canvas (Pathfinder searchTracks + canvaz protobuf)

    private func querySpotifyCanvas(title: String, artist: String, durationMs: Int64?) async -> CanvasArtwork? {
        guard let personalToken = await SpotifyAuthManager.shared.validAccessToken(),
              let clientToken = await SpotifyAuthManager.shared.webClientToken() else { return nil }
        guard let trackId = await searchSpotifyTrackId(personalToken: personalToken, clientToken: clientToken, title: title, artist: artist, durationMs: durationMs) else { return nil }
        guard let canvasURL = await fetchSpotifyCanvasMP4(personalToken: personalToken, clientToken: clientToken, trackUri: "spotify:track:\(trackId)") else { return nil }
        return CanvasArtwork(videoURL: canvasURL, provider: "Spotify", title: title, artist: artist)
    }

    private func searchSpotifyTrackId(personalToken: String, clientToken: String, title: String, artist: String, durationMs: Int64?) async -> String? {
        let primaryArtist = artist.components(separatedBy: CharacterSet(charactersIn: ",&")).first?.trimmingCharacters(in: .whitespaces) ?? artist
        let term = "\(title) \(primaryArtist)".trimmingCharacters(in: .whitespaces)
        guard let varsData = try? JSONSerialization.data(withJSONObject: [
            "searchTerm": term, "offset": 0, "limit": 5, "numberOfTopResults": 5,
            "includeAudiobooks": false, "includePreReleases": false,
        ] as [String: Any]),
              let varsStr = String(data: varsData, encoding: .utf8),
              var comps = URLComponents(string: Self.spotifyPathfinder) else { return nil }
        let extStr = "{\"persistedQuery\":{\"version\":1,\"sha256Hash\":\"\(Self.spotifySearchHash)\"}}"
        comps.queryItems = [
            URLQueryItem(name: "operationName", value: "searchTracks"),
            URLQueryItem(name: "variables", value: varsStr),
            URLQueryItem(name: "extensions", value: extStr),
        ]
        guard let url = comps.url,
              let (code, body) = try? await http.string(
                url: url,
                headers: [
                    "Authorization": "Bearer \(personalToken)",
                    "Client-Token": clientToken,
                    "User-Agent": Self.spotifyWebUA,
                    "Accept": "application/json",
                ],
                allowErrorStatus: true
              ), (200...299).contains(code),
              let data = body.data(using: .utf8),
              let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let items = ((((root["data"] as? [String: Any])?["searchV2"] as? [String: Any])?["tracksV2"] as? [String: Any])?["items"] as? [[String: Any]]) else { return nil }

        let tracks = items.compactMap { ($0["item"] as? [String: Any])?["data"] as? [String: Any] }
        let best: [String: Any]?
        if let dur = durationMs, dur > 0 {
            best = tracks.min { a, b in
                let da = (((a["duration"] as? [String: Any])?["totalMilliseconds"] as? NSNumber)?.int64Value) ?? 0
                let db = (((b["duration"] as? [String: Any])?["totalMilliseconds"] as? NSNumber)?.int64Value) ?? 0
                return (da > 0 ? abs(da - dur) : Int64.max) < (db > 0 ? abs(db - dur) : Int64.max)
            }
        } else {
            best = tracks.first { (($0["name"] as? String) ?? "").lowercased() == title.lowercased() } ?? tracks.first
        }
        guard let chosen = best else { return nil }
        if let id = chosen["id"] as? String, !id.isEmpty { return id }
        if let uri = chosen["uri"] as? String, uri.hasPrefix("spotify:track:") {
            return String(uri.dropFirst("spotify:track:".count))
        }
        return nil
    }

    private func fetchSpotifyCanvasMP4(personalToken: String, clientToken: String, trackUri: String) async -> URL? {
        guard let url = URL(string: Self.spotifyCanvasEndpoint) else { return nil }
        // Wire-format protobuf for CanvasRequest { tracks: [TrackRequest { track_uri: trackUri }] }
        let uriBytes = Array(trackUri.utf8)
        let inner = [UInt8(0x0A)] + Self.encodeVarint(uriBytes.count) + uriBytes
        let payload = Data([UInt8(0x0A)] + Self.encodeVarint(inner.count) + inner)

        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.httpBody = payload
        req.setValue("Bearer \(personalToken)", forHTTPHeaderField: "Authorization")
        req.setValue(clientToken, forHTTPHeaderField: "Client-Token")
        req.setValue("application/protobuf", forHTTPHeaderField: "Accept")
        req.setValue("application/protobuf", forHTTPHeaderField: "Content-Type")
        req.setValue(Self.spotifyIOSUA, forHTTPHeaderField: "User-Agent")

        guard let (data, resp) = try? await http.data(for: req, maxBytes: 1024 * 1024),
              (200...299).contains(resp.statusCode),
              !data.isEmpty else { return nil }
        let latin = String(decoding: data, as: UTF8.self)
        let iso = String(data: data, encoding: .isoLatin1) ?? latin
        if let mp4 = Self.firstMatch(in: iso, pattern: #"https://[^\x00-\x20"']+\.mp4[^\x00-\x20"']*"#) {
            return URL(string: mp4)
        }
        return nil
    }

    private static func encodeVarint(_ value: Int) -> [UInt8] {
        var v = value
        var out: [UInt8] = []
        while v >= 0x80 {
            out.append(UInt8((v & 0x7F) | 0x80))
            v >>= 7
        }
        out.append(UInt8(v))
        return out
    }

    // MARK: - Tidal Video Cover Fallback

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

    nonisolated public static func isCellularOnlyNow() -> Bool {
        NetworkPathTracker.shared.isCellularOnly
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
