import Foundation

public struct LRCLIBRecord: Codable, Sendable, Equatable {
    public let id: Int64?
    public let name: String?
    public let trackName: String?
    public let artistName: String?
    public let albumName: String?
    public let duration: Double?
    public let instrumental: Bool?
    public let plainLyrics: String?
    public let syncedLyrics: String?
}

public actor LRCLIBClient {
    public static let shared = LRCLIBClient()
    private static let strictDurationDelta = 8.0
    private static let relaxedDurationDelta = 30.0
    private static let userAgent = "LastWave-iOS/5.2.1 (https://github.com/Clash-Projects/LastWave-Native)"
    private static let versionKeywords: [String: String] = [
        "live": "live", "concert": "live", "session": "live", "unplugged": "unplugged",
        "acoustic": "acoustic", "remix": "remix", "cover": "cover", "karaoke": "karaoke",
        "instrumental": "instrumental", "slowed": "slowed", "sped up": "sped",
        "speed up": "sped", "spedup": "sped", "sped": "sped", "nightcore": "sped",
        "demo": "demo", "lullaby": "lullaby", "8d": "8d",
    ]

    private let http: HTTPClient
    public init(http: HTTPClient = .shared) { self.http = http }

    public func fetchLyrics(title: String, artist: String, album: String? = nil, durationSeconds: Int? = nil) async -> LRCLIBRecord? {
        guard !title.trimmingCharacters(in: .whitespaces).isEmpty, !artist.trimmingCharacters(in: .whitespaces).isEmpty else { return nil }
        for attempt in [(title, artist, album, durationSeconds), (title, artist, nil, durationSeconds), (title, artist, nil, nil)] {
            if let rec = await getExact(title: attempt.0, artist: attempt.1, album: attempt.2, durationSeconds: attempt.3), hasUsableContent(rec) { return rec }
        }
        let cleanTitle = Self.cleanTrackTitle(title), cleanArtist = Self.cleanArtistName(artist)
        if cleanTitle != title || cleanArtist != artist {
            for params in [(album, durationSeconds), (nil, durationSeconds), (nil, nil)] {
                if let rec = await getExact(title: cleanTitle, artist: cleanArtist, album: params.0, durationSeconds: params.1), hasUsableContent(rec) { return rec }
            }
        }
        if let rec = await search(title: cleanTitle, artist: cleanArtist, durationSeconds: durationSeconds, rawTitle: title) { return rec }
        return await search(title: title, artist: artist, durationSeconds: durationSeconds, rawTitle: title)
    }

    private func hasUsableContent(_ r: LRCLIBRecord) -> Bool {
        !(r.syncedLyrics ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        || !(r.plainLyrics ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        || r.instrumental == true
    }

    private func getExact(title: String, artist: String, album: String?, durationSeconds: Int?) async -> LRCLIBRecord? {
        var comps = URLComponents(string: "https://lrclib.net/api/get")
        var items = [URLQueryItem(name: "track_name", value: title.trimmingCharacters(in: .whitespaces)), URLQueryItem(name: "artist_name", value: artist.trimmingCharacters(in: .whitespaces))]
        if let album, !album.trimmingCharacters(in: .whitespaces).isEmpty { items.append(URLQueryItem(name: "album_name", value: album.trimmingCharacters(in: .whitespaces))) }
        if let durationSeconds, durationSeconds > 0 { items.append(URLQueryItem(name: "duration", value: String(durationSeconds))) }
        comps?.queryItems = items
        guard let url = comps?.url,
              let (_, body) = try? await http.string(url: url, headers: ["User-Agent": Self.userAgent]),
              let data = body.data(using: .utf8) else { return nil }
        return try? JSONDecoder().decode(LRCLIBRecord.self, from: data)
    }

    private func search(title: String, artist: String, durationSeconds: Int?, rawTitle: String) async -> LRCLIBRecord? {
        var comps = URLComponents(string: "https://lrclib.net/api/search")
        comps?.queryItems = [URLQueryItem(name: "q", value: "\(artist) \(title)".trimmingCharacters(in: .whitespaces))]
        guard let url = comps?.url,
              let (_, body) = try? await http.string(url: url, headers: ["User-Agent": Self.userAgent]),
              let data = body.data(using: .utf8),
              let list = try? JSONDecoder().decode([LRCLIBRecord].self, from: data), !list.isEmpty else { return nil }

        let reqArtist = Self.cleanArtistName(artist), reqTitle = Self.cleanTrackTitle(title)
        let matched = list.compactMap { cand -> (LRCLIBRecord, Double)? in
            guard Self.artistMatches(Self.cleanArtistName(cand.artistName ?? ""), reqArtist) else { return nil }
            let candRaw = cand.trackName ?? cand.name ?? ""
            guard Self.sameVersion(rawTitle, candRaw) else { return nil }
            guard Self.titlesMatch(Self.cleanTrackTitle(candRaw), reqTitle) else { return nil }
            let delta = (durationSeconds ?? 0) > 0 && (cand.duration ?? 0) > 0 ? abs((cand.duration ?? 0) - Double(durationSeconds!)) : 0
            return (cand, delta)
        }.sorted { $0.1 < $1.1 }

        func pick(_ maxDelta: Double, _ pred: (LRCLIBRecord) -> Bool) -> LRCLIBRecord? {
            matched.first { $0.1 <= maxDelta && pred($0.0) }?.0
        }
        let hasSynced: (LRCLIBRecord) -> Bool = { !($0.syncedLyrics ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        let hasPlain: (LRCLIBRecord) -> Bool = { !($0.plainLyrics ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        return pick(Self.strictDurationDelta, hasSynced) ?? pick(Self.relaxedDurationDelta, hasSynced) ?? matched.first { hasSynced($0.0) }?.0
            ?? pick(Self.strictDurationDelta, hasPlain) ?? pick(Self.relaxedDurationDelta, hasPlain) ?? matched.first { hasPlain($0.0) }?.0
            ?? matched.first { $0.0.instrumental == true }?.0
    }

    public static func sameVersion(_ a: String, _ b: String) -> Bool { versionTags(a) == versionTags(b) }

    public static func versionTags(_ raw: String) -> Set<String> {
        var segments: [String] = []
        if let rx = try? NSRegularExpression(pattern: #"[\(\[](.*?)[\)\]]"#) {
            for m in rx.matches(in: raw, range: NSRange(raw.startIndex..., in: raw)) {
                if let r = Range(m.range(at: 1), in: raw) { segments.append(String(raw[r])) }
            }
        }
        if let rx = try? NSRegularExpression(pattern: #"\s*[-–—:]\s*([^-–—:\(\[]+)\s*$"#),
           let m = rx.firstMatch(in: raw, range: NSRange(raw.startIndex..., in: raw)),
           let r = Range(m.range(at: 1), in: raw) { segments.append(String(raw[r])) }
        var tags: Set<String> = []
        for seg in segments {
            let lower = " \(seg.lowercased()) "
            for (kw, tag) in versionKeywords where lower.contains(kw) { tags.insert(tag) }
        }
        return tags
    }

    public static func titlesMatch(_ cand: String, _ req: String) -> Bool {
        let stripped = cand.replacingOccurrences(of: #"^\s*.+?\s*[-–—:]\s+(?=\S)"#, with: "", options: .regularExpression).trimmingCharacters(in: .whitespaces)
        return [cand, stripped.count >= 2 ? stripped : cand].contains { ratioMatch($0, req, minRatio: 0.7) }
    }

    public static func artistMatches(_ cand: String, _ req: String) -> Bool {
        ratioMatch(cand, req, minRatio: 0.6, minSubLen: 4)
    }

    private static func ratioMatch(_ a: String, _ b: String, minRatio: Double, minSubLen: Int = 1) -> Bool {
        let ca = a.trimmingCharacters(in: .whitespaces).lowercased(), cb = b.trimmingCharacters(in: .whitespaces).lowercased()
        guard !ca.isEmpty, !cb.isEmpty else { return false }
        if ca == cb { return true }
        if (ca.contains(cb) || cb.contains(ca)) && min(ca.count, cb.count) >= minSubLen {
            if Double(min(ca.count, cb.count)) / Double(max(ca.count, cb.count)) >= minRatio { return true }
        }
        let at = Set(ca.split(whereSeparator: \.isWhitespace)), bt = Set(cb.split(whereSeparator: \.isWhitespace))
        let union = at.union(bt).count
        return union > 0 && Double(at.intersection(bt).count) / Double(union) >= 0.5
    }

    public static func cleanTrackTitle(_ raw: String) -> String {
        var out = raw
        out = out.replacingOccurrences(of: #"\s*[\(\[]?(?:feat\.?|ft\.?|featuring|with)[^\)\]]*[\)\]]"#, with: "", options: [.regularExpression, .caseInsensitive])
        out = out.replacingOccurrences(of: #"\s+(?:feat\.?|ft\.?|featuring)\s+.*$"#, with: "", options: [.regularExpression, .caseInsensitive])
        out = out.replacingOccurrences(of: #"\s*[\(\[]\s*(?:official\s*)?(?:music\s*)?(?:video|audio|visualizer|lyrics?\s*video|lyrics?|m/?v|hd|hq|4k|full\s*song)\s*[\)\]]"#, with: "", options: [.regularExpression, .caseInsensitive])
        let trimmed = out.replacingOccurrences(of: #"\s+"#, with: " ", options: .regularExpression).trimmingCharacters(in: .whitespaces)
        return trimmed.isEmpty ? raw.trimmingCharacters(in: .whitespaces) : trimmed
    }

    public static func cleanArtistName(_ raw: String) -> String {
        raw.replacingOccurrences(of: #"\s*[\(\[](?:feat\.?|ft\.?)[^\)\]]*[\)\]]"#, with: "", options: [.regularExpression, .caseInsensitive])
            .replacingOccurrences(of: #"\s*(?:feat\.?|ft\.?)\s+.*$"#, with: "", options: [.regularExpression, .caseInsensitive])
            .trimmingCharacters(in: .whitespaces)
    }
}
