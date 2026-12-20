import CryptoKit
import Foundation
import Security

public enum HTTPError: Error, LocalizedError, Sendable {
    case invalidURL(String)
    case httpStatus(Int, String)
    case emptyBody
    case responseTooLarge(Int)
    case invalidResponse

    public var errorDescription: String? {
        switch self {
        case .invalidURL(let raw): return "Invalid URL: \(raw)"
        case .httpStatus(let code, let body): return "HTTP \(code): \(body.prefix(160))"
        case .emptyBody: return "Empty server response"
        case .responseTooLarge(let max): return "Response exceeded \(max) bytes"
        case .invalidResponse: return "Invalid HTTP response"
        }
    }
}

public actor HTTPClient {
    public static let shared = HTTPClient()
    /// Bounded range chunk size matching AGENTS.md / ChunkedRangeDataSource (<= 512 KB).
    public static let youTubeRangeBytes: Int64 = 524_288

    private let session: URLSession

    public init(timeout: TimeInterval = 15) {
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = timeout
        config.timeoutIntervalForResource = 30
        config.httpMaximumConnectionsPerHost = 8
        config.waitsForConnectivity = false
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        self.session = URLSession(configuration: config)
    }

    public func data(for request: URLRequest, maxBytes: Int = 16 * 1024 * 1024) async throws -> (Data, HTTPURLResponse) {
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else {
            throw HTTPError.invalidResponse
        }
        if data.count > maxBytes {
            throw HTTPError.responseTooLarge(maxBytes)
        }
        return (data, http)
    }

    public func string(
        url: URL,
        method: String = "GET",
        headers: [String: String] = [:],
        body: Data? = nil,
        maxBytes: Int = 16 * 1024 * 1024,
        allowErrorStatus: Bool = false
    ) async throws -> (Int, String) {
        var req = URLRequest(url: url)
        req.httpMethod = method
        req.httpBody = body
        for (k, v) in headers {
            req.setValue(v, forHTTPHeaderField: k)
        }
        let (data, http) = try await data(for: req, maxBytes: maxBytes)
        let text = String(data: data, encoding: .utf8) ?? String(decoding: data, as: UTF8.self)
        if !allowErrorStatus && !(200...299).contains(http.statusCode) {
            throw HTTPError.httpStatus(http.statusCode, text)
        }
        return (http.statusCode, text)
    }

    public func headFinalURL(_ url: URL, headers: [String: String] = [:]) async -> URL {
        var req = URLRequest(url: url)
        req.httpMethod = "HEAD"
        for (k, v) in headers { req.setValue(v, forHTTPHeaderField: k) }
        guard let (_, resp) = try? await session.data(for: req), let final = resp.url else {
            return url
        }
        return final
    }

    /// Probes googlevideo URLs with a bounded 0-1 byte range using the minting client's User-Agent.
    public func probeStreamURL(_ url: URL, headers: [String: String]) async -> (ok: Bool, totalLength: Int64?) {
        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        req.timeoutInterval = 10
        for (k, v) in headers { req.setValue(v, forHTTPHeaderField: k) }
        req.setValue("bytes=0-1", forHTTPHeaderField: "Range")
        do {
            let (_, resp) = try await session.data(for: req)
            guard let http = resp as? HTTPURLResponse else { return (false, nil) }
            let ok = http.statusCode == 200 || http.statusCode == 206
            let total = parseTotalLength(from: http.value(forHTTPHeaderField: "Content-Range"))
                ?? http.value(forHTTPHeaderField: "Content-Length").flatMap(Int64.init)
            return (ok, total)
        } catch {
            return (false, nil)
        }
    }

    /// Downloads a bounded byte range (`start...end`, always <= 512 KB for googlevideo).
    public func fetchRange(url: URL, start: Int64, end: Int64, headers: [String: String]) async throws -> (Data, Int64?) {
        let clampedEnd = min(end, start + Self.youTubeRangeBytes - 1)
        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        for (k, v) in headers { req.setValue(v, forHTTPHeaderField: k) }
        req.setValue("bytes=\(start)-\(clampedEnd)", forHTTPHeaderField: "Range")
        let (data, http) = try await data(for: req, maxBytes: Int(Self.youTubeRangeBytes) + 65_536)
        guard http.statusCode == 200 || http.statusCode == 206 else {
            throw HTTPError.httpStatus(http.statusCode, "Range fetch failed")
        }
        let total = parseTotalLength(from: http.value(forHTTPHeaderField: "Content-Range"))
        return (data, total)
    }

    private func parseTotalLength(from contentRange: String?) -> Int64? {
        guard let contentRange, let slash = contentRange.lastIndex(of: "/") else { return nil }
        return Int64(contentRange[contentRange.index(after: slash)...].trimmingCharacters(in: .whitespaces))
    }

    public static func sha1Hex(_ input: String) -> String {
        Insecure.SHA1.hash(data: Data(input.utf8)).map { String(format: "%02x", $0) }.joined()
    }

    public static func sha256Hex(_ input: String) -> String {
        SHA256.hash(data: Data(input.utf8)).map { String(format: "%02x", $0) }.joined()
    }

    public static func md5Hex(_ input: String) -> String {
        Insecure.MD5.hash(data: Data(input.utf8)).map { String(format: "%02x", $0) }.joined()
    }
}

public enum KeychainHelper {
    private static let service = "com.lastwave.ios.secrets"

    public static func set(_ value: String, account: String) {
        let data = Data(value.utf8)
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
        ]
        SecItemDelete(query as CFDictionary)
        var attributes = query
        attributes[kSecValueData as String] = data
        attributes[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlock
        SecItemAdd(attributes as CFDictionary, nil)
    }

    public static func get(account: String) -> String? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var result: AnyObject?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
              let data = result as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    public static func delete(account: String) {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
        ]
        SecItemDelete(query as CFDictionary)
    }
}
