import Foundation

public actor InnerTubeAuthManager {
    public static let shared = InnerTubeAuthManager()
    private static let keychainAccount = "ytmusic_connection_v1"

    private var connection: YtConnection

    public init() {
        if let raw = KeychainHelper.get(account: Self.keychainAccount),
           let data = raw.data(using: .utf8),
           let decoded = try? JSONDecoder().decode(YtConnection.self, from: data) {
            self.connection = decoded
        } else {
            self.connection = .disconnected
        }
    }

    public func currentConnection() -> YtConnection { connection }
    public func isConnected() -> Bool { connection.isConnected }

    public func sapisid(for account: YtConnection? = nil) -> String? {
        let acc = account ?? connection
        return acc.cookies["SAPISID"] ?? acc.cookies["__Secure-3PAPISID"] ?? acc.cookies["APISID"]
    }

    public func cookieHeaderValue(for account: YtConnection? = nil) -> String? {
        let acc = account ?? connection
        guard !acc.cookies.isEmpty else { return nil }
        return acc.cookies.map { "\($0.key)=\($0.value)" }.joined(separator: "; ")
    }

    /// Generates `SAPISIDHASH <unix_ts>_<sha1(ts SP sapisid SP origin)>`.
    public func authorizationHeaderValue(origin: String = InnerTubeConstants.musicOrigin, account: YtConnection? = nil) -> String? {
        guard let token = sapisid(for: account) else { return nil }
        let timestamp = Int(Date().timeIntervalSince1970)
        let digest = HTTPClient.sha1Hex("\(timestamp) \(token) \(origin)")
        return "SAPISIDHASH \(timestamp)_\(digest)"
    }

    public func authHeaders(origin: String = InnerTubeConstants.musicOrigin) -> [String: String] {
        guard connection.isConnected else { return [:] }
        var headers: [String: String] = ["Origin": origin, "Referer": "\(origin)/"]
        if let cookie = cookieHeaderValue() { headers["Cookie"] = cookie }
        if let auth = authorizationHeaderValue(origin: origin) { headers["Authorization"] = auth }
        if !connection.pageId.isEmpty {
            headers["X-Goog-PageId"] = connection.pageId
            headers["X-Goog-AuthUser"] = "0"
        } else if let idx = connection.authUserIndex {
            headers["X-Goog-AuthUser"] = String(idx)
        }
        return headers
    }

    public func connect(rawCookieHeader: String, accountName: String = "Google account", channelHandle: String? = nil, photoURL: String? = nil) {
        let parsed = Self.parseCookieHeader(rawCookieHeader)
        guard !parsed.isEmpty else { return }
        let next = YtConnection(
            cookies: parsed,
            accountName: accountName.isEmpty ? "Google account" : accountName,
            channelHandle: channelHandle,
            photoURL: photoURL,
            onBehalfOfUser: nil,
            authUserIndex: nil,
            pageId: ""
        )
        connection = next
        persist(next)
    }

    public func updateAccountInfo(_ info: YtAccountInfo) {
        guard connection.isConnected else { return }
        let next = YtConnection(
            cookies: connection.cookies,
            accountName: info.accountName,
            channelHandle: info.channelHandle,
            photoURL: info.photoURL,
            onBehalfOfUser: connection.onBehalfOfUser,
            authUserIndex: connection.authUserIndex,
            pageId: connection.pageId
        )
        connection = next
        persist(next)
    }

    public func signOut() {
        connection = .disconnected
        KeychainHelper.delete(account: Self.keychainAccount)
    }

    private func persist(_ value: YtConnection) {
        if let data = try? JSONEncoder().encode(value), let str = String(data: data, encoding: .utf8) {
            KeychainHelper.set(str, account: Self.keychainAccount)
        }
    }

    public static func parseCookieHeader(_ raw: String) -> [String: String] {
        var map: [String: String] = [:]
        for pair in raw.split(separator: ";") {
            guard let eq = pair.firstIndex(of: "=") else { continue }
            let k = pair[..<eq].trimmingCharacters(in: .whitespacesAndNewlines)
            let v = pair[pair.index(after: eq)...].trimmingCharacters(in: .whitespacesAndNewlines)
            if !k.isEmpty && !v.isEmpty { map[k] = v }
        }
        return map
    }
}
