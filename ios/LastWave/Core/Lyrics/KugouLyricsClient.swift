import Foundation

/// Kugou KRC encrypted word-sync lyrics client (HTTPS).
/// Ported 1:1 from KugouLyricsApi.kt (search -> duration-tiered match -> download -> XOR + zlib KRC parse).
public actor KugouLyricsClient {
    public static let shared = KugouLyricsClient()

    private static let userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
    private static let krcKey: [UInt8] = [
        0x40, 0x47, 0x61, 0x77, 0x5E, 0x32, 0x74, 0x47,
        0x51, 0x36, 0x31, 0x2D, 0xCE, 0xD2, 0x6E, 0x69
    ]
    private static let offsetRegex = try! NSRegularExpression(pattern: #"^\[offset:\s*([+-]?\d+)\s*\]"#, options: [.caseInsensitive])
    private static let lineRegex = try! NSRegularExpression(pattern: #"^\[(\d+),(\d+)\](.*)$"#)
    private static let syllableRegex = try! NSRegularExpression(pattern: #"<(\d+),(\d+),\d+>([^<]*)"#)
    private static let creditRegex = try! NSRegularExpression(
        pattern: #"^\s*(?:lyrics\s*by|written\s*by|composed\s*by|produced\s*by|arranged\s*by|recorded\s*(?:at|by)|mixed\s*by|remixed\s*by|mixing\s*(?:assistant|engineer)?|mastered\s*by|mastering|drums|guitar|bass|keyboards|strings|vocals?|作\s*词|作\s*曲|编\s*曲|制\s*作(?:人)?|演\s*唱|录\s*音|混\s*音|母\s*带|吉\s*他|贝\s*斯|鼓)\s*[:：]"#,
        options: [.caseInsensitive]
    )

    private struct SearchResponse: Decodable { let candidates: [Candidate]? }
    private struct Candidate: Decodable {
        let id: String
        let accesskey: String
        let song: String?
        let singer: String?
        let duration: Int64?
    }
    private struct DownloadResponse: Decodable { let content: String? }

    private let http: HTTPClient
    public init(http: HTTPClient = .shared) { self.http = http }

    public func fetchWordLyrics(title: String, artist: String, durationSeconds: Int? = nil) async -> [LyricLine]? {
        let cleanedTitle = LRCLIBClient.cleanTrackTitle(title)
        let cleanedArtist = LRCLIBClient.cleanArtistName(artist)
        guard !cleanedTitle.isEmpty, !cleanedArtist.isEmpty else { return nil }
        let stripped = cleanedTitle.replacingOccurrences(of: #"^\s*.+?\s*[-–—:]\s+(?=\S)"#, with: "", options: .regularExpression).trimmingCharacters(in: .whitespaces)
        let searchTitle = stripped.isEmpty ? cleanedTitle : stripped

        guard var searchComps = URLComponents(string: "https://lyrics.kugou.com/search") else { return nil }
        searchComps.queryItems = [
            URLQueryItem(name: "ver", value: "1"),
            URLQueryItem(name: "man", value: "yes"),
            URLQueryItem(name: "client", value: "pc"),
            URLQueryItem(name: "keyword", value: "\(cleanedArtist) - \(searchTitle)"),
            URLQueryItem(name: "duration", value: (durationSeconds ?? 0) > 0 ? String((durationSeconds ?? 0) * 1000) : ""),
            URLQueryItem(name: "hash", value: ""),
        ]
        guard let searchURL = searchComps.url,
              let (_, searchBody) = try? await http.string(url: searchURL, headers: ["User-Agent": Self.userAgent]),
              let searchData = searchBody.data(using: .utf8),
              let parsed = try? JSONDecoder().decode(SearchResponse.self, from: searchData),
              let candidates = parsed.candidates, !candidates.isEmpty else { return nil }

        func delta(_ c: Candidate) -> Int64 {
            guard let ds = durationSeconds, ds > 0, let cd = c.duration, cd > 0 else { return 0 }
            return abs(cd - Int64(ds) * 1000)
        }

        let matched = candidates.filter { cand in
            let song = cand.song ?? ""
            let singer = cand.singer ?? ""
            guard LRCLIBClient.sameVersion(title, song) else { return false }
            guard LRCLIBClient.artistMatches(LRCLIBClient.cleanArtistName(singer), cleanedArtist) else { return false }
            let cs = LRCLIBClient.cleanTrackTitle(song)
            return LRCLIBClient.titlesMatch(cs, cleanedTitle) || LRCLIBClient.titlesMatch(cs, searchTitle)
        }.sorted { delta($0) < delta($1) }

        guard let pick = matched.first(where: { delta($0) <= 8_000 })
            ?? matched.first(where: { delta($0) <= 30_000 })
            ?? matched.first else { return nil }

        guard var dlComps = URLComponents(string: "https://lyrics.kugou.com/download") else { return nil }
        dlComps.queryItems = [
            URLQueryItem(name: "ver", value: "1"),
            URLQueryItem(name: "client", value: "pc"),
            URLQueryItem(name: "id", value: pick.id),
            URLQueryItem(name: "accesskey", value: pick.accesskey),
            URLQueryItem(name: "fmt", value: "krc"),
            URLQueryItem(name: "charset", value: "utf8"),
        ]
        guard let dlURL = dlComps.url,
              let (_, dlBody) = try? await http.string(url: dlURL, headers: ["User-Agent": Self.userAgent]),
              let dlData = dlBody.data(using: .utf8),
              let dl = try? JSONDecoder().decode(DownloadResponse.self, from: dlData),
              let b64 = dl.content,
              let krc = Self.decryptKRC(base64Content: b64) else { return nil }

        let lines = Self.parseKRC(krc)
        return lines.isEmpty ? nil : lines
    }

    public static func decryptKRC(base64Content: String) -> String? {
        guard let enc = Data(base64Encoded: base64Content, options: .ignoreUnknownCharacters), enc.count > 4 else { return nil }
        var xorBytes = [UInt8](repeating: 0, count: enc.count - 4)
        enc.withUnsafeBytes { rawBuf in
            let ptr = rawBuf.bindMemory(to: UInt8.self)
            for i in 4..<enc.count {
                xorBytes[i - 4] = ptr[i] ^ krcKey[(i - 4) % krcKey.count]
            }
        }
        let payload = Data(xorBytes)
        // Foundation's .zlib expects raw RFC 1951 deflate; KRC wraps RFC 1950 zlib (0x78 xx header + 4-byte Adler-32).
        var attempts: [Data] = []
        if payload.count > 6 && payload[0] == 0x78 {
            attempts.append(Data(payload[2..<(payload.count - 4)]))
            attempts.append(Data(payload[2...]))
        }
        attempts.append(payload)
        for cand in attempts {
            if let decompressed = try? (cand as NSData).decompressed(using: .zlib) as Data,
               let text = String(data: decompressed, encoding: .utf8), !text.isEmpty {
                return text
            }
        }
        return nil
    }

    public static func parseKRC(_ krcText: String) -> [LyricLine] {
        var lines: [LyricLine] = []
        var offsetMs: Int64 = 0
        var isFirstRaw = true

        for rawLine in krcText.components(separatedBy: .newlines) {
            let trimmed = rawLine.trimmingCharacters(in: .whitespaces)
            guard !trimmed.isEmpty, trimmed.hasPrefix("[") else { continue }
            let ns = trimmed as NSString
            let fullRange = NSRange(location: 0, length: ns.length)

            if let om = offsetRegex.firstMatch(in: trimmed, range: fullRange) {
                offsetMs = Int64(ns.substring(with: om.range(at: 1))) ?? 0
                continue
            }
            guard let lm = lineRegex.firstMatch(in: trimmed, range: fullRange),
                  let rawStart = Int64(ns.substring(with: lm.range(at: 1))) else { continue }
            let dur = Int64(ns.substring(with: lm.range(at: 2))) ?? 0
            let body = ns.substring(with: lm.range(at: 3))
            let lineStart = max(0, rawStart + offsetMs)

            let bns = body as NSString
            let sMatches = syllableRegex.matches(in: body, range: NSRange(location: 0, length: bns.length))
            var syllables: [LyricSyllable] = []
            var fullText = ""
            for sm in sMatches {
                let sOff = Int64(bns.substring(with: sm.range(at: 1))) ?? 0
                let sDur = Int64(bns.substring(with: sm.range(at: 2))) ?? 0
                let sylText = bns.substring(with: sm.range(at: 3))
                fullText += sylText
                if sylText.trimmingCharacters(in: .whitespaces).isEmpty { continue }
                syllables.append(LyricSyllable(timeMs: max(0, lineStart + sOff), durationMs: max(0, sDur), text: sylText))
            }
            let cleanText = fullText.trimmingCharacters(in: .whitespaces)
            guard !cleanText.isEmpty, !syllables.isEmpty else { continue }

            let cRange = NSRange(location: 0, length: (cleanText as NSString).length)
            let isCredit = creditRegex.firstMatch(in: cleanText, range: cRange) != nil
                || (isFirstRaw && (cleanText.contains(" - ") || cleanText.contains(" – ") || cleanText.contains(" — ")))
            isFirstRaw = false
            if isCredit { continue }

            lines.append(LyricLine(
                id: "kugou|\(lines.count)|\(lineStart)",
                timeMs: lineStart,
                durationMs: max(0, dur),
                text: cleanText,
                syllables: syllables,
                isRTL: LRCParser.isRTLText(cleanText)
            ))
        }
        return lines.sorted { $0.timeMs < $1.timeMs }
    }
}
