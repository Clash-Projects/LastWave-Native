import Foundation

public actor LyricsTranslationService {
    public static let shared = LyricsTranslationService()
    private static let translateURL = "https://translate.googleapis.com/translate_a/single"
    private static let batchCharLimit = 3500
    private static let romanizeTag = "romanize-v2"
    private static let dividerRegex = try! NSRegularExpression(pattern: #"\[\s*#\s*\d+\s*#\s*\]"#)

    private struct CachedEntry: Codable, Sendable {
        let sourceLanguage: String
        let texts: [String]
    }

    private let http: HTTPClient
    private var memoryCache: [String: CachedEntry] = [:]

    public init(http: HTTPClient = .shared) { self.http = http }

    public func translate(trackId: String, lines: [LyricLine], targetLanguage: String) async -> (subLines: [String?], sourceLanguage: String)? {
        guard !lines.isEmpty, !targetLanguage.trimmingCharacters(in: .whitespaces).isEmpty else { return nil }
        let slots = lines.enumerated().compactMap { (idx, line) -> (Int, String)? in
            let t = line.text.trimmingCharacters(in: .whitespacesAndNewlines)
            return t.isEmpty ? nil : (idx, t)
        }
        guard !slots.isEmpty else { return nil }
        let key = cacheKey(trackId: trackId, tag: targetLanguage, texts: slots.map(\.1))
        if let cached = memoryCache[key] ?? loadDisk(key: key), cached.texts.count == slots.count {
            return (rebuild(lines: lines, slots: slots, outputs: cached.texts), cached.sourceLanguage)
        }
        guard let (outputs, srcLang) = await runBatches(slots: slots, detailType: "t", targetLang: targetLanguage) else { return nil }
        let entry = CachedEntry(sourceLanguage: srcLang, texts: outputs)
        memoryCache[key] = entry; saveDisk(key: key, entry: entry)
        return (rebuild(lines: lines, slots: slots, outputs: outputs), srcLang)
    }

    public func romanize(trackId: String, lines: [LyricLine]) async -> (subLines: [String?], sourceLanguage: String)? {
        let slots = lines.enumerated().compactMap { (idx, line) -> (Int, String)? in
            let t = line.text.trimmingCharacters(in: .whitespacesAndNewlines)
            return (!t.isEmpty && Self.hasNonLatinLetters(t)) ? (idx, t) : nil
        }
        guard !slots.isEmpty else { return nil }
        let key = cacheKey(trackId: trackId, tag: Self.romanizeTag, texts: slots.map(\.1))
        if let cached = memoryCache[key] ?? loadDisk(key: key), cached.texts.count == slots.count {
            return (rebuild(lines: lines, slots: slots, outputs: cached.texts), cached.sourceLanguage)
        }
        guard let (outputs, srcLang) = await runBatches(slots: slots, detailType: "rm", targetLang: "en") else { return nil }
        let entry = CachedEntry(sourceLanguage: srcLang, texts: outputs)
        memoryCache[key] = entry; saveDisk(key: key, entry: entry)
        return (rebuild(lines: lines, slots: slots, outputs: outputs), srcLang)
    }

    private func runBatches(slots: [(Int, String)], detailType: String, targetLang: String) async -> ([String], String)? {
        var batches: [[(Int, String)]] = []; var current: [(Int, String)] = []; var count = 0
        for s in slots {
            let delta = s.1.count + 10
            if !current.isEmpty && count + delta > Self.batchCharLimit { batches.append(current); current = []; count = 0 }
            current.append(s); count += delta
        }
        if !current.isEmpty { batches.append(current) }
        var all: [String] = []; var detected = ""
        for batch in batches {
            let payload = batch.enumerated().map { (i, s) in i == 0 ? s.1 : String(format: "\n[#%04d#]\n", i) + s.1 }.joined()
            guard let (chunk, lang) = await submit(text: payload, detailType: detailType, targetLang: targetLang, expected: batch.count) else { return nil }
            all.append(contentsOf: chunk)
            if detected.isEmpty { detected = lang }
        }
        return all.count == slots.count ? (all, detected) : nil
    }

    private func submit(text: String, detailType: String, targetLang: String, expected: Int) async -> ([String], String)? {
        guard let url = URL(string: Self.translateURL) else { return nil }
        var comps = URLComponents()
        comps.queryItems = [
            URLQueryItem(name: "client", value: "dict-chrome-ex"),
            URLQueryItem(name: "sl", value: "auto"),
            URLQueryItem(name: "tl", value: targetLang),
            URLQueryItem(name: "dt", value: detailType),
            URLQueryItem(name: "q", value: text),
        ]
        guard let body = comps.percentEncodedQuery?.data(using: .utf8),
              let (_, resp) = try? await http.string(url: url, method: "POST", headers: ["Content-Type": "application/x-www-form-urlencoded", "User-Agent": "LastWave/5.2.1", "Accept": "application/json"], body: body),
              let data = resp.data(using: .utf8),
              let root = try? JSONSerialization.jsonObject(with: data) as? [Any],
              let segments = root.first as? [Any] else { return nil }
        let cellIdx = detailType == "rm" ? 3 : 0
        let joined = segments.compactMap { seg -> String? in
            guard let arr = seg as? [Any], arr.count > cellIdx else { return nil }
            return arr[cellIdx] as? String
        }.joined()
        let srcLang = root.count > 2 ? (root[2] as? String ?? "") : ""
        let ns = joined as NSString
        let replaced = Self.dividerRegex.stringByReplacingMatches(in: joined, range: NSRange(location: 0, length: ns.length), withTemplate: "\u{E000}")
        let chunks = replaced.components(separatedBy: "\u{E000}").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
        guard chunks.count == expected else { return nil }
        return (chunks, srcLang)
    }

    private func rebuild(lines: [LyricLine], slots: [(Int, String)], outputs: [String]) -> [String?] {
        var map: [Int: String] = [:]
        for (s, o) in zip(slots, outputs) { map[s.0] = o }
        return lines.enumerated().map { (idx, line) in
            guard let cand = map[idx], cand.lowercased() != line.text.trimmingCharacters(in: .whitespaces).lowercased() else { return nil }
            return cand
        }
    }

    private static func hasNonLatinLetters(_ text: String) -> Bool {
        text.unicodeScalars.contains { scalar in
            guard CharacterSet.letters.contains(scalar) else { return false }
            return scalar.value > 0x024F
        }
    }

    private func cacheKey(trackId: String, tag: String, texts: [String]) -> String {
        HTTPClient.sha256Hex("\(trackId)|\(tag)|\(texts.joined(separator: "\0"))")
    }

    private func cacheURL(key: String) -> URL? {
        FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first?.appendingPathComponent("lyrics_trans_v1", isDirectory: true).appendingPathComponent("\(key).json")
    }

    private func loadDisk(key: String) -> CachedEntry? {
        guard let url = cacheURL(key: key), let data = try? Data(contentsOf: url) else { return nil }
        return try? JSONDecoder().decode(CachedEntry.self, from: data)
    }

    private func saveDisk(key: String, entry: CachedEntry) {
        guard let url = cacheURL(key: key) else { return }
        try? FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        if let data = try? JSONEncoder().encode(entry) { try? data.write(to: url, options: .atomic) }
    }
}
