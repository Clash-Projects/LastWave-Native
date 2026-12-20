import Foundation

/// NetEase Cloud Music lyrics client (YRC word-sync + LRC line-sync fallback).
/// Ported from NetEaseLyricsApi.kt.
public actor NetEaseLyricsClient {
    public static let shared = NetEaseLyricsClient()

    private static let userAgent = "LastWave-iOS/5.2.1"
    private static let yrcLineRegex = try! NSRegularExpression(pattern: #"^\[(\d+),(\d+)\](.*)$"#)
    private static let yrcWordRegex = try! NSRegularExpression(pattern: #"\((\d+),(\d+),-?\d+\)(.*?)(?=\(\d+,\d+,-?\d+\)|$)"#)
    private static let lrcLineRegex = try! NSRegularExpression(pattern: #"^\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?\](.*)$"#)
    private static let decorationsRegex = try! NSRegularExpression(pattern: #"\s*[(（\[【「『《].*?[)）\]】」』》]"#)
    private static let creditRegex = try! NSRegularExpression(pattern: #"^[^:\uFF1A]{1,24}[:\uFF1A].+$"#)
    private static let instrumentalMarker = "\u{7EAF}\u{97F3}\u{4E50}"

    private struct SearchResponse: Decodable { let result: SearchResult? }
    private struct SearchResult: Decodable { let songs: [Song]? }
    private struct Song: Decodable {
        let id: Int64
        let name: String?
        let duration: Int64?
        let artists: [Artist]?
        let alias: [String]?
    }
    private struct Artist: Decodable { let name: String? }
    private struct LyricResponse: Decodable {
        let lrc: LyricBlob?
        let yrc: LyricBlob?
    }
    private struct LyricBlob: Decodable { let lyric: String? }

    private let http: HTTPClient
    public init(http: HTTPClient = .shared) { self.http = http }

    public func fetchLyrics(title: String, artist: String, durationSeconds: Int? = nil) async -> LyricsPayload? {
        let t = title.trimmingCharacters(in: .whitespacesAndNewlines)
        let a = artist.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty, !a.isEmpty else { return nil }

        guard let songId = await searchBestSongID(title: t, artist: a, durationSeconds: durationSeconds ?? 0),
              var comps = URLComponents(string: "https://music.163.com/api/song/lyric") else { return nil }
        comps.queryItems = [
            URLQueryItem(name: "id", value: String(songId)),
            URLQueryItem(name: "lv", value: "1"),
            URLQueryItem(name: "yv", value: "1"),
        ]
        guard let url = comps.url,
              let (_, body) = try? await http.string(url: url, headers: ["User-Agent": Self.userAgent, "Accept": "application/json"]),
              let data = body.data(using: .utf8),
              let resp = try? JSONDecoder().decode(LyricResponse.self, from: data) else { return nil }

        let yrcLines = resp.yrc?.lyric.map(Self.parseYRC) ?? []
        let rawLines = !yrcLines.isEmpty ? yrcLines : (resp.lrc?.lyric.map(Self.parseLRC) ?? [])
        let cleaned = Self.stripCredits(rawLines)
        guard !cleaned.isEmpty, cleaned.allSatisfy({ !$0.text.contains(Self.instrumentalMarker) }) else { return nil }

        let isWordSynced = cleaned.contains(where: \.hasSyllables)
        let plain = cleaned.map(\.text).joined(separator: "\n")
        return LyricsPayload(
            lines: cleaned,
            isSynced: true,
            isWordSynced: isWordSynced,
            plainLyrics: plain,
            source: isWordSynced ? "NetEase (Word-Sync)" : "NetEase (Line-Sync)"
        )
    }

    private func searchBestSongID(title: String, artist: String, durationSeconds: Int) async -> Int64? {
        guard var comps = URLComponents(string: "https://music.163.com/api/search/get") else { return nil }
        comps.queryItems = [
            URLQueryItem(name: "s", value: "\(title) \(artist)"),
            URLQueryItem(name: "type", value: "1"),
            URLQueryItem(name: "limit", value: "10"),
        ]
        guard let url = comps.url,
              let (_, body) = try? await http.string(url: url, headers: ["User-Agent": Self.userAgent, "Accept": "application/json"]),
              let data = body.data(using: .utf8),
              let songs = (try? JSONDecoder().decode(SearchResponse.self, from: data))?.result?.songs,
              !songs.isEmpty else { return nil }

        let wantT = Self.normalize(title)
        let wantA = Self.normalize(artist)
        guard !wantT.isEmpty else { return nil }

        return songs
            .filter { durationSeconds <= 0 || abs(Int(($0.duration ?? 0) / 1000) - durationSeconds) <= 8 }
            .compactMap { song -> (Int64, Int)? in
                let titles = ([song.name ?? ""] + (song.alias ?? [])).map(Self.normalize).filter { !$0.isEmpty }
                let tScore = titles.map { n -> Int in
                    if n == wantT { return 2 }
                    if n.contains(wantT) || wantT.contains(n) { return 1 }
                    return 0
                }.max() ?? 0
                let aMatch = !wantA.isEmpty && (song.artists ?? []).compactMap(\.name).map(Self.normalize).contains { n in
                    !n.isEmpty && (wantA.contains(n) || n.contains(wantA))
                }
                let score = tScore + (aMatch ? 2 : 0)
                return score > 0 ? (song.id, score) : nil
            }
            .max { $0.1 < $1.1 }?.0
    }

    private static func parseYRC(_ raw: String) -> [LyricLine] {
        var out: [LyricLine] = []
        for source in raw.components(separatedBy: .newlines) {
            let line = source.trimmingCharacters(in: .whitespaces)
            let ns = line as NSString
            guard let m = yrcLineRegex.firstMatch(in: line, range: NSRange(location: 0, length: ns.length)),
                  let start = Int64(ns.substring(with: m.range(at: 1))) else { continue }
            let dur = Int64(ns.substring(with: m.range(at: 2))) ?? 0
            let body = ns.substring(with: m.range(at: 3))
            let bns = body as NSString
            var syllables: [LyricSyllable] = []
            var full = ""
            for wm in yrcWordRegex.matches(in: body, range: NSRange(location: 0, length: bns.length)) {
                let ws = Int64(bns.substring(with: wm.range(at: 1))) ?? start
                let wd = max(0, Int64(bns.substring(with: wm.range(at: 2))) ?? 0)
                let wt = bns.substring(with: wm.range(at: 3))
                full += wt
                let trimmed = wt.trimmingCharacters(in: .whitespaces)
                if !trimmed.isEmpty {
                    syllables.append(LyricSyllable(timeMs: ws, durationMs: wd, text: trimmed))
                }
            }
            let text = full.trimmingCharacters(in: .whitespaces)
            guard !text.isEmpty else { continue }
            out.append(LyricLine(id: "ne|\(out.count)|\(start)", timeMs: start, durationMs: max(0, dur), text: text, syllables: syllables, isRTL: LRCParser.isRTLText(text)))
        }
        return out.sorted { $0.timeMs < $1.timeMs }
    }

    private static func parseLRC(_ raw: String) -> [LyricLine] {
        var rawLines: [(Int64, String)] = []
        for source in raw.components(separatedBy: .newlines) {
            let line = source.trimmingCharacters(in: .whitespaces)
            let ns = line as NSString
            guard let m = lrcLineRegex.firstMatch(in: line, range: NSRange(location: 0, length: ns.length)),
                  let minV = Int64(ns.substring(with: m.range(at: 1))),
                  let secV = Int64(ns.substring(with: m.range(at: 2))) else { continue }
            var msV: Int64 = 0
            if m.range(at: 3).location != NSNotFound {
                let frac = ns.substring(with: m.range(at: 3)).padding(toLength: 3, withPad: "0", startingAt: 0)
                msV = Int64(frac.prefix(3)) ?? 0
            }
            let text = ns.substring(with: m.range(at: 4)).trimmingCharacters(in: .whitespaces)
            guard !text.isEmpty else { continue }
            rawLines.append((minV * 60_000 + secV * 1000 + msV, text))
        }
        rawLines.sort { $0.0 < $1.0 }
        return rawLines.enumerated().map { idx, pair in
            let next = idx + 1 < rawLines.count ? rawLines[idx + 1].0 : pair.0
            return LyricLine(id: "ne|\(idx)|\(pair.0)", timeMs: pair.0, durationMs: max(0, next - pair.0), text: pair.1, isRTL: LRCParser.isRTLText(pair.1))
        }
    }

    private static func stripCredits(_ lines: [LyricLine]) -> [LyricLine] {
        func isCredit(_ s: String) -> Bool {
            creditRegex.firstMatch(in: s, range: NSRange(location: 0, length: (s as NSString).length)) != nil
        }
        let headLimit = min(15, lines.count)
        let lastHeadCredit = (0..<headLimit).last { isCredit(lines[$0].text) } ?? -1
        let body = Array(lines.dropFirst(lastHeadCredit + 1))
        let tailStart = max(0, body.count - 6)
        if let firstTailCredit = (tailStart..<body.count).first(where: { isCredit(body[$0].text) }) {
            return Array(body.prefix(firstTailCredit))
        }
        return body
    }

    private static func normalize(_ s: String) -> String {
        let ns = s as NSString
        let stripped = decorationsRegex.stringByReplacingMatches(in: s, range: NSRange(location: 0, length: ns.length), withTemplate: "")
        return stripped.lowercased().filter { $0.isLetter || $0.isNumber }
    }
}
