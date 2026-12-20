import Foundation

/// BetterLyrics word-sync provider (https://lyrics-api.boidu.dev).
/// Ported from BetterLyricsApi.kt: queries /getLyrics, /ttml/getLyrics, and /qq/getLyrics,
/// parses Apple-Music TTML (`<p>/<span begin end>`) and karaoke `[ms,dur](ms,dur)word` formats,
/// and suppresses repeat lookups for songs returning HTTP 401 (uncached in keyless mode).
public actor BetterLyricsClient {
    public static let shared = BetterLyricsClient()

    private static let userAgent = "LastWave-iOS/5.2.1 (https://github.com/Clash-Projects/LastWave-Native)"
    private static let endpoints = [
        "https://lyrics-api.boidu.dev/getLyrics",
        "https://lyrics-api.boidu.dev/ttml/getLyrics",
        "https://lyrics-api.boidu.dev/qq/getLyrics",
    ]
    private static let pTagRegex = try! NSRegularExpression(pattern: #"<p\b[^>]*>(.*?)</p>"#, options: [.dotMatchesLineSeparators, .caseInsensitive])
    private static let spanTagRegex = try! NSRegularExpression(pattern: #"<span\b[^>]*>(.*?)</span>"#, options: [.dotMatchesLineSeparators, .caseInsensitive])
    private static let attrRegex = try! NSRegularExpression(pattern: #"\b(begin|end|dur)\s*=\s*"([^"]+)""#, options: [.caseInsensitive])
    private static let xmlTagRegex = try! NSRegularExpression(pattern: #"<[^>]+>"#)
    private static let karaokeLineRegex = try! NSRegularExpression(pattern: #"^\[(\d{1,8}),(\d{1,8})\](.*)$"#)
    private static let karaokeWordRegex = try! NSRegularExpression(pattern: #"\((\d{1,8}),(\d{1,8})(?:,\d{1,8})?\)([^()]*)"#)
    private static let karaokeStampRegex = try! NSRegularExpression(pattern: #"\(\d{1,8},\d{1,8}(?:,\d{1,8})?\)"#)

    private let http: HTTPClient
    private var uncachedKeys: Set<String> = []

    public init(http: HTTPClient = .shared) {
        self.http = http
    }

    public func fetchWordLyrics(title: String, artist: String, durationSeconds: Int? = nil, album: String? = nil) async -> [LyricLine]? {
        let t = title.trimmingCharacters(in: .whitespacesAndNewlines)
        let a = artist.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty, !a.isEmpty else { return nil }

        if let lines = await queryEndpoints(title: t, artist: a, durationSeconds: durationSeconds, album: album) {
            return lines
        }
        let ct = LRCLIBClient.cleanTrackTitle(t)
        let ca = LRCLIBClient.cleanArtistName(a)
        if ct != t || ca != a {
            return await queryEndpoints(title: ct, artist: ca, durationSeconds: durationSeconds, album: album)
        }
        return nil
    }

    private func queryEndpoints(title: String, artist: String, durationSeconds: Int?, album: String?) async -> [LyricLine]? {
        let key = "\(LRCLIBClient.cleanTrackTitle(title).lowercased())\u{0}\(LRCLIBClient.cleanArtistName(artist).lowercased())"
        if uncachedKeys.contains(key) { return nil }

        for base in Self.endpoints {
            guard var comps = URLComponents(string: base) else { continue }
            var items = [
                URLQueryItem(name: "s", value: title),
                URLQueryItem(name: "a", value: artist),
            ]
            if let durationSeconds, durationSeconds > 0 {
                items.append(URLQueryItem(name: "d", value: String(durationSeconds)))
            }
            if let album, !album.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                items.append(URLQueryItem(name: "al", value: album.trimmingCharacters(in: .whitespacesAndNewlines)))
            }
            comps.queryItems = items
            guard let url = comps.url else { continue }

            guard let (code, body) = try? await http.string(
                url: url,
                headers: ["User-Agent": Self.userAgent, "Accept": "application/json"],
                allowErrorStatus: true
            ) else { continue }

            if code == 401 {
                if uncachedKeys.count >= 256 { uncachedKeys.removeAll() }
                uncachedKeys.insert(key)
                return nil
            }
            guard (200...299).contains(code),
                  let parsed = Self.parseDocument(body), !parsed.isEmpty else { continue }
            return parsed
        }
        return nil
    }

    public static func parseDocument(_ raw: String) -> [LyricLine]? {
        guard let payload = unwrapPayload(raw), !payload.isEmpty else { return nil }
        let lower = payload.lowercased()
        if lower.contains("<tt") || lower.contains("http://www.w3.org/ns/ttml") || lower.contains("<p ") {
            let ttml = parseTTML(payload)
            if !ttml.isEmpty { return ttml }
        }
        let karaoke = parseKaraokeLRC(payload)
        if !karaoke.isEmpty { return karaoke }
        let lrc = LRCParser.parseLrc(payload)
        if !lrc.isEmpty { return lrc }
        return nil
    }

    private static func unwrapPayload(_ raw: String) -> String? {
        let trimmed = raw.replacingOccurrences(of: "\u{FEFF}", with: "").trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        guard trimmed.hasPrefix("{") || trimmed.hasPrefix("[") else { return trimmed }
        guard let data = trimmed.data(using: .utf8),
              let json = try? JSONSerialization.jsonObject(with: data) else { return trimmed }
        return extractContent(from: json)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? trimmed
    }

    private static func extractContent(from obj: Any) -> String? {
        if let str = obj as? String {
            let t = str.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !t.isEmpty else { return nil }
            if (t.hasPrefix("{") || t.hasPrefix("[")),
               let data = t.data(using: .utf8),
               let nested = try? JSONSerialization.jsonObject(with: data) {
                return extractContent(from: nested) ?? t
            }
            return t
        }
        if let arr = obj as? [Any] {
            let joined = arr.compactMap { extractContent(from: $0) }.joined(separator: "\n")
            return joined.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : joined
        }
        if let dict = obj as? [String: Any] {
            if (dict["isError"] as? Bool) == true || (dict["ok"] as? Bool) == false { return nil }
            for key in ["ttml", "ttmlContent", "lyrics", "lrc", "content", "text", "syncedLyrics", "plainLyrics", "line", "lines", "lyric", "data", "result", "response"] {
                if let val = dict[key], let extracted = extractContent(from: val) { return extracted }
            }
        }
        return nil
    }

    public static func parseKaraokeLRC(_ raw: String) -> [LyricLine] {
        guard raw.contains("["), raw.contains("(") else { return [] }
        var rows: [LyricLine] = []
        for source in raw.components(separatedBy: .newlines) {
            let line = source.trimmingCharacters(in: .whitespaces)
            let ns = line as NSString
            let range = NSRange(location: 0, length: ns.length)
            guard let m = karaokeLineRegex.firstMatch(in: line, range: range),
                  let start = Int64(ns.substring(with: m.range(at: 1))) else { continue }
            let dur = Int64(ns.substring(with: m.range(at: 2))) ?? 0
            let body = ns.substring(with: m.range(at: 3))
            let bns = body as NSString
            let matches = karaokeWordRegex.matches(in: body, range: NSRange(location: 0, length: bns.length))
            guard !matches.isEmpty else { continue }

            var syllables: [LyricSyllable] = []
            if matches[0].range.location > 0 {
                let lead = decodeXML(bns.substring(to: matches[0].range.location)).trimmingCharacters(in: .whitespaces)
                if !lead.isEmpty {
                    let firstStart = Int64(bns.substring(with: matches[0].range(at: 1))) ?? start
                    syllables.append(LyricSyllable(timeMs: min(start, firstStart), durationMs: max(0, firstStart - min(start, firstStart)), text: lead))
                }
            }
            for wm in matches {
                let text = decodeXML(bns.substring(with: wm.range(at: 3))).trimmingCharacters(in: .whitespaces)
                guard !text.isEmpty, let ws = Int64(bns.substring(with: wm.range(at: 1))) else { continue }
                let wd = max(0, Int64(bns.substring(with: wm.range(at: 2))) ?? 0)
                syllables.append(LyricSyllable(timeMs: ws, durationMs: wd, text: text))
            }
            guard !syllables.isEmpty else { continue }
            let stripped = karaokeStampRegex.stringByReplacingMatches(in: body, range: NSRange(location: 0, length: bns.length), withTemplate: "")
            let clean = decodeXML(stripped).trimmingCharacters(in: .whitespaces)
            let finalText = clean.isEmpty ? syllables.map(\.text).joined(separator: " ") : clean
            rows.append(LyricLine(
                id: "bl|\(rows.count)|\(start)",
                timeMs: min(start, syllables[0].timeMs),
                durationMs: max(0, dur),
                text: finalText,
                syllables: syllables,
                isRTL: LRCParser.isRTLText(finalText)
            ))
        }
        return rows.sorted { $0.timeMs < $1.timeMs }
    }

    public static func parseTTML(_ ttml: String) -> [LyricLine] {
        let ns = ttml as NSString
        let matches = pTagRegex.matches(in: ttml, range: NSRange(location: 0, length: ns.length))
        var lines: [LyricLine] = []
        for (idx, pm) in matches.enumerated() {
            let fullTag = ns.substring(with: pm.range)
            guard let gt = fullTag.firstIndex(of: ">") else { continue }
            let openTag = String(fullTag[..<gt])
            let attrs = parseAttributes(openTag)
            guard let startMs = attrs["begin"].flatMap(parseTTMLTime) else { continue }
            let endMs = attrs["end"].flatMap(parseTTMLTime)
                ?? attrs["dur"].flatMap(parseTTMLTime).map { startMs + $0 }
                ?? (startMs + 1500)
            let inner = ns.substring(with: pm.range(at: 1))
            let ins = inner as NSString
            let spanMatches = spanTagRegex.matches(in: inner, range: NSRange(location: 0, length: ins.length))

            var syllables: [LyricSyllable] = []
            if let first = spanMatches.first, first.range.location > 0 {
                let rawLead = ins.substring(to: first.range.location)
                let lead = decodeXML(xmlTagRegex.stringByReplacingMatches(in: rawLead, range: NSRange(location: 0, length: (rawLead as NSString).length), withTemplate: "")).trimmingCharacters(in: .whitespacesAndNewlines)
                if !lead.isEmpty {
                    let sFull = ins.substring(with: first.range)
                    let sAttrs = sFull.firstIndex(of: ">").map { parseAttributes(String(sFull[..<$0])) } ?? [:]
                    let fs = sAttrs["begin"].flatMap(parseTTMLTime) ?? startMs
                    syllables.append(LyricSyllable(timeMs: min(startMs, fs), durationMs: max(0, fs - min(startMs, fs)), text: lead))
                }
            }
            for sm in spanMatches {
                let sFull = ins.substring(with: sm.range)
                guard let sgt = sFull.firstIndex(of: ">") else { continue }
                let sAttrs = parseAttributes(String(sFull[..<sgt]))
                guard let ws = sAttrs["begin"].flatMap(parseTTMLTime) else { continue }
                let we = sAttrs["end"].flatMap(parseTTMLTime) ?? sAttrs["dur"].flatMap(parseTTMLTime).map { ws + $0 } ?? ws
                let rawWord = ins.substring(with: sm.range(at: 1))
                let word = decodeXML(xmlTagRegex.stringByReplacingMatches(in: rawWord, range: NSRange(location: 0, length: (rawWord as NSString).length), withTemplate: "")).trimmingCharacters(in: .whitespacesAndNewlines)
                guard !word.isEmpty else { continue }
                let prevEnd = sm.range.location > 0 ? ins.substring(with: NSRange(location: sm.range.location - 1, length: 1)) : " "
                syllables.append(LyricSyllable(timeMs: ws, durationMs: max(0, we - ws), text: word, appendToPrevious: !syllables.isEmpty && prevEnd != " " && prevEnd != "\n" && prevEnd != "\t"))
            }
            let rawText = xmlTagRegex.stringByReplacingMatches(in: inner, range: NSRange(location: 0, length: ins.length), withTemplate: "")
            let clean = decodeXML(rawText)
                .replacingOccurrences(of: #"\s+"#, with: " ", options: .regularExpression)
                .trimmingCharacters(in: .whitespacesAndNewlines)
            guard !clean.isEmpty else { continue }
            lines.append(LyricLine(
                id: "ttml|\(idx)|\(startMs)",
                timeMs: startMs,
                durationMs: max(0, endMs - startMs),
                text: clean,
                syllables: syllables,
                isRTL: LRCParser.isRTLText(clean)
            ))
        }
        return lines.sorted { $0.timeMs < $1.timeMs }
    }

    private static func parseAttributes(_ openTag: String) -> [String: String] {
        let ns = openTag as NSString
        var map: [String: String] = [:]
        for m in attrRegex.matches(in: openTag, range: NSRange(location: 0, length: ns.length)) {
            map[ns.substring(with: m.range(at: 1)).lowercased()] = ns.substring(with: m.range(at: 2))
        }
        return map
    }

    public static func parseTTMLTime(_ raw: String) -> Int64? {
        let v = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !v.isEmpty else { return nil }
        if v.contains(":") {
            let parts = v.split(separator: ":")
            var totalMs = 0.0
            for (i, part) in parts.enumerated() {
                guard let n = Double(part) else { return nil }
                totalMs += n * pow(60.0, Double(parts.count - 1 - i)) * 1000.0
            }
            return Int64(totalMs)
        }
        return Double(v).map { Int64($0 * 1000.0) }
    }

    private static func decodeXML(_ raw: String) -> String {
        raw.replacingOccurrences(of: "&amp;", with: "&")
            .replacingOccurrences(of: "&lt;", with: "<")
            .replacingOccurrences(of: "&gt;", with: ">")
            .replacingOccurrences(of: "&quot;", with: "\"")
            .replacingOccurrences(of: "&apos;", with: "'")
            .replacingOccurrences(of: "&#39;", with: "'")
    }
}
