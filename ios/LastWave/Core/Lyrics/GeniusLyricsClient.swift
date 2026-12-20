import Foundation

/// Genius plain-lyrics fallback client ported from GeniusLyricsApi.kt without Jsoup.
/// Uses balanced `<div>` scanning for `data-lyrics-container="true"` blocks.
public actor GeniusLyricsClient {
    public static let shared = GeniusLyricsClient()

    private static let userAgent = "LastWave"
    private static let splitSepRegex = try! NSRegularExpression(pattern: #"\s*[-–—:]\s*"#)
    private static let recommendedRegex = try! NSRegularExpression(pattern: #"\d*You might also like"#, options: [.caseInsensitive])
    private static let embedFooterRegex = try! NSRegularExpression(pattern: #"\d*Embed\s*$"#, options: [.caseInsensitive])
    private static let tagStripRegex = try! NSRegularExpression(pattern: #"<[^>]+>"#)
    private static let brRegex = try! NSRegularExpression(pattern: #"<br\b[^>]*/?>"#, options: [.caseInsensitive])
    private static let pOpenRegex = try! NSRegularExpression(pattern: #"<p\b[^>]*>"#, options: [.caseInsensitive])
    private static let skipBlockRegex = try! NSRegularExpression(
        pattern: #"<(script|style|button)\b[^>]*>.*?</\1>"#,
        options: [.dotMatchesLineSeparators, .caseInsensitive]
    )

    private let http: HTTPClient
    public init(http: HTTPClient = .shared) { self.http = http }

    public func fetchPlainLyrics(title: String, artist: String) async -> String? {
        let cleanTitle = Self.sanitize(title)
        let cleanArtist = Self.sanitize(artist)
        guard !cleanTitle.isEmpty else { return nil }

        let (songTitle, songArtist) = Self.extractPair(cleanTitle: cleanTitle, cleanArtist: cleanArtist)
        var candidates: [(String, String, String)] = []
        if !songArtist.isEmpty && !songTitle.isEmpty {
            candidates.append(("\(songArtist) \(songTitle)", songTitle, songArtist))
        }
        let strippedTitle = songTitle
            .replacingOccurrences(of: #"\s*[\(\[].*?[\)\]]"#, with: " ", options: .regularExpression)
            .replacingOccurrences(of: #"\s+"#, with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespaces)
        if !strippedTitle.isEmpty && strippedTitle != songTitle && !songArtist.isEmpty {
            candidates.append(("\(songArtist) \(strippedTitle)", strippedTitle, songArtist))
        }
        if !strippedTitle.isEmpty { candidates.append((strippedTitle, strippedTitle, songArtist)) }

        var matchedURL: String?
        var seen: Set<String> = []
        for (q, wt, wa) in candidates where seen.insert(q).inserted {
            if let url = await findTrackURL(query: q, wantTitle: wt, wantArtist: wa) {
                matchedURL = url
                break
            }
        }
        guard let pageStr = matchedURL, let pageURL = URL(string: pageStr),
              let (_, html) = try? await http.string(url: pageURL, headers: [
                "User-Agent": Self.userAgent,
                "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                "Accept-Language": "en-US,en;q=0.9",
              ]) else { return nil }

        return Self.extractLyricsText(from: html)
    }

    private func findTrackURL(query: String, wantTitle: String, wantArtist: String) async -> String? {
        guard var comps = URLComponents(string: "https://genius.com/api/search/multi") else { return nil }
        comps.queryItems = [URLQueryItem(name: "q", value: query)]
        guard let url = comps.url,
              let (_, body) = try? await http.string(url: url, headers: ["User-Agent": Self.userAgent, "Accept": "application/json"]),
              let data = body.data(using: .utf8),
              let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let sections = (root["response"] as? [String: Any])?["sections"] as? [[String: Any]],
              let songBlock = sections.first(where: { ($0["type"] as? String) == "song" }),
              let hits = songBlock["hits"] as? [[String: Any]] else { return nil }

        let targetT = wantTitle.lowercased()
        let targetA = wantArtist.lowercased()
        var bestURL: String?
        var bestScore = 0
        for hit in hits {
            guard let res = hit["result"] as? [String: Any], let resURL = res["url"] as? String else { continue }
            let ht = (res["title"] as? String ?? "").lowercased()
            let ha = (res["artist_names"] as? String ?? "").lowercased()
            let tMatch = !targetT.isEmpty && (ht == targetT || ht.contains(targetT) || targetT.contains(ht))
            let aMatch = !targetA.isEmpty && (ha == targetA || ha.contains(targetA) || targetA.contains(ha))
            guard tMatch || aMatch else { continue }
            var score = (ht == targetT ? 50 : (tMatch ? 25 : 0)) + (ha == targetA ? 40 : (aMatch ? 20 : 0))
            let slug = (res["path"] as? String ?? "").lowercased()
            if slug.contains("translation") && !targetT.contains("translation") { score -= 30 }
            if slug.contains("tracklist") || slug.contains("album-art") { score -= 50 }
            if score > bestScore { bestScore = score; bestURL = resURL }
        }
        return bestURL
    }

    public static func extractLyricsText(from html: String) -> String? {
        let blocks = extractBalancedDivs(in: html, matchingMarker: "data-lyrics-container=\"true\"")
        guard !blocks.isEmpty else { return nil }
        var pieces: [String] = []
        for rawBlock in blocks {
            var s = removeExcludedHeaderDivs(rawBlock)
            s = skipBlockRegex.stringByReplacingMatches(in: s, range: NSRange(location: 0, length: (s as NSString).length), withTemplate: "")
            s = brRegex.stringByReplacingMatches(in: s, range: NSRange(location: 0, length: (s as NSString).length), withTemplate: "\n")
            s = pOpenRegex.stringByReplacingMatches(in: s, range: NSRange(location: 0, length: (s as NSString).length), withTemplate: "\n")
            s = tagStripRegex.stringByReplacingMatches(in: s, range: NSRange(location: 0, length: (s as NSString).length), withTemplate: "")
            s = decodeEntities(s)
            let cleaned = stripArtifacts(s)
            if !cleaned.isEmpty { pieces.append(cleaned) }
        }
        let joined = pieces.joined(separator: "\n")
            .replacingOccurrences(of: #"\n{3,}"#, with: "\n\n", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return joined.isEmpty ? nil : joined
    }

    private static func extractBalancedDivs(in html: String, matchingMarker marker: String) -> [String] {
        var results: [String] = []
        var searchStart = html.startIndex
        let lower = html.lowercased()
        let markerLower = marker.lowercased()
        while let markerRange = lower.range(of: markerLower, range: searchStart..<lower.endIndex) {
            guard let openStart = lower.range(of: "<div", options: .backwards, range: html.startIndex..<markerRange.lowerBound)?.lowerBound,
                  let openEnd = lower.range(of: ">", range: markerRange.upperBound..<lower.endIndex)?.upperBound else {
                searchStart = markerRange.upperBound
                continue
            }
            var depth = 1
            var cursor = openEnd
            while depth > 0 && cursor < lower.endIndex {
                let nextOpen = lower.range(of: "<div", range: cursor..<lower.endIndex)
                let nextClose = lower.range(of: "</div", range: cursor..<lower.endIndex)
                if let c = nextClose, nextOpen == nil || c.lowerBound < nextOpen!.lowerBound {
                    depth -= 1
                    if depth == 0 {
                        results.append(String(html[openEnd..<c.lowerBound]))
                        searchStart = lower.range(of: ">", range: c.upperBound..<lower.endIndex)?.upperBound ?? c.upperBound
                    } else {
                        cursor = c.upperBound
                    }
                } else if let o = nextOpen {
                    depth += 1
                    cursor = o.upperBound
                } else {
                    break
                }
            }
            if depth > 0 { searchStart = markerRange.upperBound }
            if openStart >= html.endIndex { break }
        }
        return results
    }

    private static func removeExcludedHeaderDivs(_ html: String) -> String {
        var out = html
        for marker in ["data-exclude-from-selection=\"true\"", "LyricsHeader__Container", "SongBioPreview__Container", "InreadAd__Container"] {
            while let mr = out.lowercased().range(of: marker.lowercased()),
                  let openStart = out.lowercased().range(of: "<div", options: .backwards, range: out.startIndex..<mr.lowerBound)?.lowerBound,
                  let openEnd = out.range(of: ">", range: mr.upperBound..<out.endIndex)?.upperBound {
                let lower = out.lowercased()
                var depth = 1
                var cursor = openEnd
                var removeEnd: String.Index?
                while depth > 0 && cursor < lower.endIndex {
                    let nextOpen = lower.range(of: "<div", range: cursor..<lower.endIndex)
                    let nextClose = lower.range(of: "</div", range: cursor..<lower.endIndex)
                    if let c = nextClose, nextOpen == nil || c.lowerBound < nextOpen!.lowerBound {
                        depth -= 1
                        if depth == 0 {
                            removeEnd = lower.range(of: ">", range: c.upperBound..<lower.endIndex)?.upperBound ?? c.upperBound
                        } else { cursor = c.upperBound }
                    } else if let o = nextOpen { depth += 1; cursor = o.upperBound }
                    else { break }
                }
                if let end = removeEnd { out.removeSubrange(openStart..<end) } else { break }
            }
        }
        return out
    }

    private static func stripArtifacts(_ raw: String) -> String {
        var s = raw
            .replacingOccurrences(of: "\u{00A0}", with: " ")
            .replacingOccurrences(of: "\u{200B}", with: " ")
            .replacingOccurrences(of: "\u{FEFF}", with: " ")
        s = recommendedRegex.stringByReplacingMatches(in: s, range: NSRange(location: 0, length: (s as NSString).length), withTemplate: "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        s = embedFooterRegex.stringByReplacingMatches(in: s, range: NSRange(location: 0, length: (s as NSString).length), withTemplate: "")
        return s.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static func extractPair(cleanTitle: String, cleanArtist: String) -> (String, String) {
        let ns = cleanTitle as NSString
        guard let m = splitSepRegex.firstMatch(in: cleanTitle, range: NSRange(location: 0, length: ns.length)),
              let r = Range(m.range, in: cleanTitle) else {
            return (cleanTitle, cleanArtist)
        }
        let left = String(cleanTitle[..<r.lowerBound]).trimmingCharacters(in: .whitespaces)
        let right = String(cleanTitle[r.upperBound...]).trimmingCharacters(in: .whitespaces)
        let title = left.lowercased() == cleanArtist.lowercased() ? right : (right.lowercased() == cleanArtist.lowercased() ? left : (!right.isEmpty ? right : cleanTitle))
        let artist = (left.lowercased() == cleanArtist.lowercased() || right.lowercased() == cleanArtist.lowercased()) ? cleanArtist : (cleanArtist.isEmpty ? left : cleanArtist)
        return (title, artist)
    }

    private static func sanitize(_ input: String) -> String {
        let out = input
            .replacingOccurrences(of: #"[♪♫★☆【】《》「」~_]"#, with: " ", options: .regularExpression)
            .replacingOccurrences(of: #"\s*[(\[]\s*(?:from|feat\.?|ft\.?|featuring|with|prod\.?|produced by|official|lyrical|video|audio|remix|music video|visualizer|mv|hd|4k|hq|full song)[^)\]]*[)\]]"#, with: " ", options: [.regularExpression, .caseInsensitive])
            .replacingOccurrences(of: #"\s*\b(?:official\s+(?:music\s+)?(?:video|audio)|lyrical(?:\s+video)?|full\s+song|4k\s+video|hd\s+video|music\s+video)\b"#, with: " ", options: [.regularExpression, .caseInsensitive])
            .components(separatedBy: " | ")[0]
            .replacingOccurrences(of: #"\s+"#, with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespaces)
        return out.isEmpty ? input.trimmingCharacters(in: .whitespaces) : out
    }

    private static func decodeEntities(_ raw: String) -> String {
        var s = raw
            .replacingOccurrences(of: "&amp;", with: "&")
            .replacingOccurrences(of: "&lt;", with: "<")
            .replacingOccurrences(of: "&gt;", with: ">")
            .replacingOccurrences(of: "&quot;", with: "\"")
            .replacingOccurrences(of: "&apos;", with: "'")
            .replacingOccurrences(of: "&#39;", with: "'")
            .replacingOccurrences(of: "&#x27;", with: "'")
        if let rx = try? NSRegularExpression(pattern: #"&#(\d+);"#) {
            let matches = rx.matches(in: s, range: NSRange(s.startIndex..., in: s)).reversed()
            for m in matches {
                if let r = Range(m.range(at: 1), in: s), let full = Range(m.range, in: s),
                   let code = UInt32(s[r]), let scalar = UnicodeScalar(code) {
                    s.replaceSubrange(full, with: String(scalar))
                }
            }
        }
        return s
    }
}
