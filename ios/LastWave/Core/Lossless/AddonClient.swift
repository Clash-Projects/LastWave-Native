import CryptoKit
import Foundation

/// HTTP client implementing LastWave's standard Addon protocol (`/manifest.json`, `/search`, `/stream/{id}`, `/prewarm/{id}`).
/// Compatible with clashflac and any self-hosted HTTP lossless addon.
public actor AddonClient {
    public let baseURL: String
    public let displayName: String
    private let clientSecret: String?
    private let http: HTTPClient

    private var cachedManifest: (at: Date, manifest: AddonManifest?)?
    private var searchCache: [String: (at: Date, tracks: [AddonTrack])] = [:]
    private var streamCache: [String: (at: Date, stream: AddonStream)] = [:]
    private var lastStatus: Int?

    private static let manifestTTL: TimeInterval = 600
    private static let manifestRetryTTL: TimeInterval = 60
    private static let searchTTL: TimeInterval = 600
    private static let streamTTL: TimeInterval = 120

    private static let qualityWords: [String: [String]] = [
        "atmos": ["atmos", "dolbyatmos", "spatial"],
        "hi_res": ["hires", "hireslossless", "max", "24bit", "hiresflac"],
        "lossless": ["lossless", "flac", "cd", "16bit"],
        "high": ["high", "320", "320kbps", "mp3320"],
        "low": ["low", "96", "128", "normal", "datasaver"],
    ]

    private static let qualityFallback: [String: [String]] = [
        "hi_res": ["hi_res", "lossless"],
        "lossless": ["lossless", "hi_res"],
    ]

    public init(config: AddonConfig, http: HTTPClient = .shared) {
        self.baseURL = Self.normalizeBase(config.url)
        let trimmed = config.name.trimmingCharacters(in: .whitespacesAndNewlines)
        self.displayName = trimmed.isEmpty ? "HTTP Addon" : trimmed
        self.clientSecret = config.clientSecret?.trimmingCharacters(in: .whitespacesAndNewlines)
        self.http = http
    }

    public func manifest() async -> AddonManifest? {
        if let c = cachedManifest {
            let ttl = c.manifest != nil ? Self.manifestTTL : Self.manifestRetryTTL
            if Date().timeIntervalSince(c.at) < ttl { return c.manifest }
        }
        guard !baseURL.isEmpty, let url = URL(string: baseURL.hasSuffix("/manifest.json") ? baseURL : "\(baseURL)/manifest.json") else {
            return nil
        }
        guard let (code, data) = await send(url: url, retryBusy: true) else {
            cachedManifest = (Date(), nil)
            return nil
        }
        lastStatus = code
        guard (200...299).contains(code), let parsed = AddonManifest.parse(from: data) else {
            cachedManifest = (Date(), nil)
            return nil
        }
        cachedManifest = (Date(), parsed)
        return parsed
    }

    public func search(query: String, quality: String, atmos: Bool = false, fresh: Bool = false) async throws -> [AddonTrack] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !baseURL.isEmpty, !q.isEmpty else { return [] }
        let params = await settingsQuery(quality: quality, atmos: atmos)
        let encodedQ = q.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? q
        let full = "\(baseURL)/search?q=\(encodedQ)&\(params)"
        if !fresh, let c = searchCache[full], Date().timeIntervalSince(c.at) < Self.searchTTL {
            return c.tracks
        }
        guard let url = URL(string: full) else { throw HTTPError.invalidURL(full) }
        guard let (code, data) = await send(url: url, retryBusy: true) else {
            throw HTTPError.invalidResponse
        }
        lastStatus = code
        guard (200...299).contains(code) else {
            throw HTTPError.httpStatus(code, "Addon search failed")
        }
        let tracks = AddonTrack.parseList(from: data)
        searchCache[full] = (Date(), tracks)
        return tracks
    }

    public func stream(trackId: String, quality: String, atmos: Bool = false, isDownload: Bool = false, fresh: Bool = false) async throws -> AddonStream {
        let cleanId = trackId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !baseURL.isEmpty, !cleanId.isEmpty else { throw HTTPError.invalidURL(trackId) }
        let params = await settingsQuery(quality: quality, atmos: atmos)
        let encodedId = cleanId.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? cleanId
        let full = "\(baseURL)/stream/\(encodedId)?\(params)"
        let useStreamIntent = !isDownload || atmos || quality.lowercased() == "atmos"
        let cacheKey = "\(full)|\(useStreamIntent)"
        if !fresh, let c = streamCache[cacheKey], Date().timeIntervalSince(c.at) < Self.streamTTL {
            return c.stream
        }
        guard let url = URL(string: full) else { throw HTTPError.invalidURL(full) }
        let extraHeaders = [
            "X-LW-Intent": useStreamIntent ? "stream" : "download",
            "User-Agent": useStreamIntent ? "LastWave-Player/1.0" : "LastWave-Downloader/1.0",
        ]
        guard let (code, data) = await send(url: url, extraHeaders: extraHeaders, retryBusy: true) else {
            throw HTTPError.invalidResponse
        }
        lastStatus = code
        guard (200...299).contains(code) else {
            throw HTTPError.httpStatus(code, "Addon stream failed")
        }
        guard let parsed = AddonStream.parse(from: data) else {
            throw HTTPError.emptyBody
        }
        streamCache[cacheKey] = (Date(), parsed)
        return parsed
    }

    public func prewarm(trackId: String, quality: String, atmos: Bool = false) async -> Bool {
        let cleanId = trackId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !baseURL.isEmpty, !cleanId.isEmpty else { return false }
        let params = await settingsQuery(quality: quality, atmos: atmos)
        let encodedId = cleanId.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? cleanId
        guard let url = URL(string: "\(baseURL)/prewarm/\(encodedId)?\(params)"),
              let (code, _) = await send(url: url, retryBusy: false) else {
            return false
        }
        return code == 202
    }

    public func health() async -> AddonHealth {
        guard !baseURL.isEmpty else { return .rejected("Addon URL cannot be empty") }
        if let m = await manifest() {
            let statusStr = lastStatus.map { "HTTP \($0)" } ?? "OK"
            let ver = m.version.isEmpty ? "" : " v\(m.version)"
            return .ok("\(statusStr) · \(m.displayName)\(ver)")
        }
        do {
            let results = try await search(query: "test", quality: "lossless", atmos: false, fresh: true)
            return .ok("HTTP \(lastStatus ?? 200) · search OK (\(results.count) hits)")
        } catch {
            return .unreachable(error.localizedDescription)
        }
    }

    private func settingsQuery(quality: String, atmos: Bool) async -> String {
        var params: [String: String] = [:]
        if let m = await manifest() {
            for s in m.settings {
                if let def = s.defaultValue { params[s.key] = def }
            }
            let opts = m.settings.first(where: { $0.key == "quality" })?.options ?? []
            params["quality"] = opts.isEmpty ? quality : (Self.matchQuality(quality, options: opts) ?? params["quality"] ?? quality)
        } else {
            params["quality"] = quality
        }
        params["atmos"] = atmos ? "auto" : "none"
        return params.sorted { $0.key < $1.key }.map { k, v in
            let ek = k.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? k
            let ev = v.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? v
            return "\(ek)=\(ev)"
        }.joined(separator: "&")
    }

    private func send(url: URL, extraHeaders: [String: String] = [:], retryBusy: Bool) async -> (Int, Data)? {
        func once() async -> (Int, Data, String?)? {
            var req = URLRequest(url: url)
            req.httpMethod = "GET"
            req.timeoutInterval = 12
            req.setValue("application/json", forHTTPHeaderField: "Accept")
            for (k, v) in extraHeaders { req.setValue(v, forHTTPHeaderField: k) }
            sign(request: &req, url: url)
            do {
                let (data, httpResp) = try await http.data(for: req, maxBytes: 4 * 1024 * 1024)
                return (httpResp.statusCode, data, httpResp.value(forHTTPHeaderField: "Retry-After"))
            } catch {
                return nil
            }
        }
        guard let first = await once() else { return nil }
        if !retryBusy || first.0 != 429 { return (first.0, first.1) }
        let waitSec = min(2.0, max(0.2, Double(first.2?.trimmingCharacters(in: .whitespaces) ?? "1") ?? 1.0))
        try? await Task.sleep(for: .milliseconds(Int(waitSec * 1000)))
        guard let second = await once() else { return (first.0, first.1) }
        return (second.0, second.1)
    }

    private func sign(request: inout URLRequest, url: URL) {
        guard let secret = clientSecret, !secret.isEmpty else { return }
        let path = url.path.isEmpty ? "/" : url.path
        let parts = path.split(separator: "/")
        guard let aIdx = parts.firstIndex(of: "a"), aIdx + 1 < parts.count else { return }
        let token = String(parts[aIdx + 1])
        let ts = String(Int64(Date().timeIntervalSince1970))
        let message = "\(ts)\nGET\n\(path)\n\(token)"
        let key = SymmetricKey(data: Data(secret.utf8))
        let sig = HMAC<SHA256>.authenticationCode(for: Data(message.utf8), using: key)
        let hex = sig.map { String(format: "%02x", $0) }.joined()
        request.setValue(ts, forHTTPHeaderField: "X-LW-TS")
        request.setValue(hex, forHTTPHeaderField: "X-LW-Sign")
    }

    public static func matchQuality(_ quality: String, options: [String]) -> String? {
        func norm(_ s: String) -> String { s.lowercased().filter { $0.isLetter || $0.isNumber } }
        for tier in qualityFallback[quality] ?? [quality] {
            for word in qualityWords[tier] ?? [norm(tier)] {
                if let hit = options.first(where: { norm($0) == word }) { return hit }
            }
        }
        return nil
    }

    public static func normalizeBase(_ raw: String) -> String {
        let stripped = raw.replacingOccurrences(of: #"[\u200B-\u200D\uFEFF\u00A0\u200E\u200F\u0000-\u001F]"#, with: "", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        guard !stripped.isEmpty else { return "" }
        let withScheme = (stripped.lowercased().hasPrefix("http://") || stripped.lowercased().hasPrefix("https://")) ? stripped : "https://\(stripped)"
        let noQuery = withScheme.components(separatedBy: "?")[0].components(separatedBy: "#")[0].trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        for suffix in ["/manifest.json", "/manifest", "/search", "/stream"] {
            if noQuery.lowercased().hasSuffix(suffix) {
                return String(noQuery.dropLast(suffix.count)).trimmingCharacters(in: CharacterSet(charactersIn: "/"))
            }
        }
        return noQuery
    }
}
