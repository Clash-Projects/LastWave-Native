import Foundation
import JavaScriptCore

public struct PlayerCipherContext: Sendable {
    public let playerURL: URL
    public let signatureTimestamp: Int
    public let playerJS: String
    public let fetchedAt: Date
}

/// Fetches YouTube player JavaScript, extracts `signatureTimestamp` (`sts`),
/// and executes signature deciphering (`signatureCipher`/`cipher`) + `n`-param transforms
/// inside an isolated `JavaScriptCore.JSContext` (zero third-party runtime dependencies).
public actor InnerTubeCipherService {
    public static let shared = InnerTubeCipherService()
    private static let cacheTTL: TimeInterval = 30 * 60

    private let http: HTTPClient
    private var cachedContext: PlayerCipherContext?

    public init(http: HTTPClient = .shared) {
        self.http = http
    }

    public func fetchContext(videoId: String, allowReuse: Bool = true) async -> PlayerCipherContext? {
        if allowReuse, let ctx = cachedContext, Date().timeIntervalSince(ctx.fetchedAt) < Self.cacheTTL {
            return ctx
        }
        let headers = ["User-Agent": InnerTubeConstants.webUserAgent, "Accept-Language": "en-US,en;q=0.9"]
        guard let watchURL = URL(string: "\(InnerTubeConstants.youtubeOrigin)/watch?v=\(videoId)&bpctr=9999999999&has_verified=1"),
              let (_, html) = try? await http.string(url: watchURL, headers: headers) else {
            return cachedContext
        }
        let stsStr = Self.firstMatch(in: html, pattern: #""(?:signatureTimestamp|STS)"\s*:\s*(\d+)"#)
            ?? Self.firstMatch(in: html, pattern: #""sts"\s*:\s*(\d+)"#)
        guard let relJS = Self.firstMatch(in: html, pattern: #""jsUrl"\s*:\s*"([^"]+base\.js[^"]*)""#)
            ?? Self.firstMatch(in: html, pattern: #"src="(/s/player/[^"]+base\.js)""#) else {
            return cachedContext
        }
        let cleanRel = relJS.replacingOccurrences(of: "\\/", with: "/")
        let jsURLString = cleanRel.hasPrefix("http") ? cleanRel : "\(InnerTubeConstants.youtubeOrigin)\(cleanRel)"
        guard let jsURL = URL(string: jsURLString),
              let (_, jsBody) = try? await http.string(url: jsURL, headers: headers, maxBytes: 8 * 1024 * 1024) else {
            return cachedContext
        }
        let sts = stsStr.flatMap(Int.init)
            ?? Self.firstMatch(in: jsBody, pattern: #"signatureTimestamp\s*:\s*(\d+)"#).flatMap(Int.init)
            ?? 0
        guard sts > 0 else { return cachedContext }
        let ctx = PlayerCipherContext(playerURL: jsURL, signatureTimestamp: sts, playerJS: jsBody, fetchedAt: Date())
        cachedContext = ctx
        return ctx
    }

    public func invalidateCache() {
        cachedContext = nil
    }

    /// Deciphers a `signatureCipher` / `cipher` query string (or direct URL with `n` challenge).
    public func decipherURL(rawCipherOrURL: String, context: PlayerCipherContext) -> URL? {
        if rawCipherOrURL.hasPrefix("https://") {
            let transformed = Self.applyNTransform(urlString: rawCipherOrURL, playerJS: context.playerJS)
            return URL(string: transformed)
        }
        let params = Self.parseQueryString(rawCipherOrURL)
        guard let baseURLString = params["url"], !baseURLString.isEmpty else { return nil }
        guard var components = URLComponents(string: baseURLString) else { return nil }
        let sp = params["sp"] ?? "signature"
        if let sig = params["s"], !sig.isEmpty {
            guard let decipheredSig = Self.decipherSignature(sig, playerJS: context.playerJS) else {
                return nil
            }
            var items = components.queryItems ?? []
            items.removeAll { $0.name == sp }
            items.append(URLQueryItem(name: sp, value: decipheredSig))
            components.queryItems = items
        }
        guard let withSig = components.url?.absoluteString else { return nil }
        return URL(string: Self.applyNTransform(urlString: withSig, playerJS: context.playerJS))
    }

    // MARK: - Pure JavaScriptCore Execution

    private static func decipherSignature(_ signature: String, playerJS: String) -> String? {
        let fnPatterns = [
            #"\b[cs]\s*&&\s*[adf]\.set\([^,]+\s*,\s*encodeURIComponent\(([a-zA-Z0-9$]+)\("#,
            #"\b[a-zA-Z0-9]+&&\s*[a-zA-Z0-9]+\.set\([^,]+\s*,\s*encodeURIComponent\(([a-zA-Z0-9$]+)\("#,
            #"\bm=([a-zA-Z0-9$]{2,})\(decodeURIComponent\(h\.s\)\)"#,
            #"\bc&&\(c=([a-zA-Z0-9$]{2,})\(decodeURIComponent\(c\)\)"#,
            #"(?:\b|[^a-zA-Z0-9$])([a-zA-Z0-9$]{2,})\s*=\s*function\(\s*a\s*\)\s*\{\s*a\s*=\s*a\.split\(\s*""\s*\)"#,
        ]
        guard let fnName = fnPatterns.compactMap({ firstMatch(in: playerJS, pattern: $0) }).first else {
            return nil
        }
        let escFn = NSRegularExpression.escapedPattern(for: fnName)
        guard let fnBody = firstMatch(
            in: playerJS,
            pattern: #"(?:function\s+\#(escFn)|(?:var\s+|[,;\s])\#(escFn)\s*=\s*function)\s*\([^)]*\)\s*(\{[\s\S]{10,450}?\})"#
        ) else {
            return nil
        }
        // Extract helper object referenced by `helperName.xx(...)` inside decipher body.
        var helperJS = ""
        if let helperName = firstMatch(in: fnBody, pattern: #"([a-zA-Z0-9$]+)\.[a-zA-Z0-9$]+\("#) {
            let escHelper = NSRegularExpression.escapedPattern(for: helperName)
            if let helperDef = firstMatch(
                in: playerJS,
                pattern: #"var\s+\#(escHelper)\s*=\s*(\{[\s\S]{10,1200}?\}\s*\});"#
            ) {
                helperJS = "var \(helperName)=\(helperDef);"
            }
        }
        guard let js = JSContext() else { return nil }
        let script = "\(helperJS) var _lwSig = function(a) \(fnBody);"
        js.evaluateScript(script)
        guard js.exception == nil,
              let fn = js.objectForKeyedSubscript("_lwSig"),
              let result = fn.call(withArguments: [signature])?.toString(),
              !result.isEmpty, result != "undefined" else {
            return nil
        }
        return result
    }

    private static func applyNTransform(urlString: String, playerJS: String) -> String {
        guard var comps = URLComponents(string: urlString),
              let nIndex = comps.queryItems?.firstIndex(where: { $0.name == "n" }),
              let nValue = comps.queryItems?[nIndex].value, !nValue.isEmpty else {
            return urlString
        }
        let nPatterns = [
            #"\b([a-zA-Z0-9$]+)\s*=\s*function\(a\)\s*\{\s*var\s+b\s*=\s*a\.split\([^)]*\)\s*,\s*c\s*=\s*\["#,
            #"\.get\("n"\)\)\s*&&\s*\([a-z]=([a-zA-Z0-9$]+)(?:\[(\d+)\])?\([a-z]\)"#,
        ]
        guard let fnName = nPatterns.compactMap({ firstMatch(in: playerJS, pattern: $0) }).first else {
            return urlString
        }
        let escFn = NSRegularExpression.escapedPattern(for: fnName)
        guard let fullFn = firstMatch(
            in: playerJS,
            pattern: #"(?:function\s+\#(escFn)\([^)]*\)|\#(escFn)\s*=\s*function\([^)]*\))\s*(\{[\s\S]{40,25000}?return\s+b\.join\(""\)\s*\})"#
        ) else {
            return urlString
        }
        guard let js = JSContext() else { return urlString }
        js.evaluateScript("var _lwN = function(a) \(fullFn);")
        guard js.exception == nil,
              let fn = js.objectForKeyedSubscript("_lwN"),
              let solved = fn.call(withArguments: [nValue])?.toString(),
              !solved.isEmpty, solved != "undefined", !solved.hasPrefix("enhanced_except_") else {
            return urlString
        }
        comps.queryItems?[nIndex] = URLQueryItem(name: "n", value: solved)
        return comps.url?.absoluteString ?? urlString
    }

    private static func parseQueryString(_ raw: String) -> [String: String] {
        var out: [String: String] = [:]
        for pair in raw.split(separator: "&") {
            let parts = pair.split(separator: "=", maxSplits: 1)
            guard parts.count == 2 else { continue }
            let key = String(parts[0]).removingPercentEncoding ?? String(parts[0])
            let val = String(parts[1]).replacingOccurrences(of: "+", with: " ").removingPercentEncoding ?? String(parts[1])
            out[key] = val
        }
        return out
    }

    private static func firstMatch(in text: String, pattern: String) -> String? {
        guard let rx = try? NSRegularExpression(pattern: pattern, options: []),
              let m = rx.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
              m.numberOfRanges > 1, let r = Range(m.range(at: 1), in: text) else { return nil }
        return String(text[r])
    }
}
