import Foundation

public actor LastFmClient: ScrobblingService {
    public static let shared = LastFmClient()
    private static let baseURL = "https://ws.audioscrobbler.com/2.0/"
    private static let maxOfflineQueue = 500

    private struct PendingScrobble: Codable, Sendable {
        let artist: String; let track: String; let album: String?; let timestampSec: Int
    }

    private let http: HTTPClient
    private var lastNowPlayingKey: String?
    private var offlineQueue: [PendingScrobble] = []
    private var cooldownUntil: Date?

    public init(http: HTTPClient = .shared) { self.http = http }

    public func credentials() -> (apiKey: String, secret: String, sessionKey: String)? {
        guard let k = KeychainHelper.get(account: "lastfm_api_key"), !k.isEmpty,
              let s = KeychainHelper.get(account: "lastfm_api_secret"), !s.isEmpty,
              let sk = KeychainHelper.get(account: "lastfm_session_key"), !sk.isEmpty else { return nil }
        return (k, s, sk)
    }

    public func saveCredentials(apiKey: String, apiSecret: String, sessionKey: String) {
        KeychainHelper.set(apiKey, account: "lastfm_api_key")
        KeychainHelper.set(apiSecret, account: "lastfm_api_secret")
        KeychainHelper.set(sessionKey, account: "lastfm_session_key")
    }

    /// Step 1 of Last.fm desktop/mobile authentication: fetch a short-lived auth token.
    public func fetchAuthToken(apiKey: String, apiSecret: String) async -> String? {
        guard !apiKey.isEmpty, !apiSecret.isEmpty else { return nil }
        let params = ["method": "auth.getToken", "api_key": apiKey]
        guard let data = await signedGetData(params: params, secret: apiSecret),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        return obj["token"] as? String
    }

    /// Step 2: exchange authorized token for a permanent session key (`sk`) and username.
    public func exchangeSession(apiKey: String, apiSecret: String, token: String) async -> (sessionKey: String, username: String)? {
        guard !apiKey.isEmpty, !apiSecret.isEmpty, !token.isEmpty else { return nil }
        let params = ["method": "auth.getSession", "api_key": apiKey, "token": token]
        guard let data = await signedGetData(params: params, secret: apiSecret),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let sess = obj["session"] as? [String: Any],
              let sk = sess["key"] as? String, !sk.isEmpty else { return nil }
        let name = (sess["name"] as? String) ?? "Last.fm User"
        saveCredentials(apiKey: apiKey, apiSecret: apiSecret, sessionKey: sk)
        return (sk, name)
    }

    private func signedGetData(params: [String: String], secret: String) async -> Data? {
        var qp = params
        qp["api_sig"] = Self.sign(params: params, secret: secret)
        qp["format"] = "json"
        var comps = URLComponents(string: Self.baseURL)
        comps?.queryItems = qp.map { URLQueryItem(name: $0.key, value: $0.value) }
        guard let url = comps?.url,
              let (code, text) = try? await http.string(url: url, headers: ["User-Agent": "LastWave-iOS/5.2.1"], allowErrorStatus: true),
              (200...299).contains(code) else { return nil }
        return text.data(using: .utf8)
    }

    public func clearCredentials() {
        KeychainHelper.delete(account: "lastfm_api_key")
        KeychainHelper.delete(account: "lastfm_api_secret")
        KeychainHelper.delete(account: "lastfm_session_key")
    }

    /// Last.fm MD5 signing scheme: sorted params (excluding format, callback, api_sig) concatenated key+value + secret.
    public static func sign(params: [String: String], secret: String) -> String {
        let skip: Set<String> = ["format", "callback", "api_sig"]
        let base = params.filter { !skip.contains($0.key) }.sorted { $0.key < $1.key }.map { "\($0.key)\($0.value)" }.joined() + secret
        return HTTPClient.md5Hex(base)
    }

    public func updateNowPlaying(track: PlayableTrack) async {
        guard track.mediaType == .song else { return }
        let key = "\(track.artist.lowercased())|\(track.title.lowercased())"
        guard key != lastNowPlayingKey, let creds = credentials() else { return }
        var params = ["method": "track.updateNowPlaying", "api_key": creds.apiKey, "sk": creds.sessionKey, "artist": track.artist, "track": track.title]
        if let album = track.album, !album.isEmpty { params["album"] = album }
        if await signedPost(params: params, secret: creds.secret) { lastNowPlayingKey = key }
    }

    public func scrobble(track: PlayableTrack, startedAt: Date) async {
        guard track.mediaType == .song else { return }
        let ts = Int(startedAt.timeIntervalSince1970)
        guard let creds = credentials() else { return }
        await flushPending(creds: creds)
        var params = ["method": "track.scrobble", "api_key": creds.apiKey, "sk": creds.sessionKey, "artist": track.artist, "track": track.title, "timestamp": String(ts)]
        if let album = track.album, !album.isEmpty { params["album"] = album }
        if !(await signedPost(params: params, secret: creds.secret)) {
            offlineQueue.append(PendingScrobble(artist: track.artist, track: track.title, album: track.album, timestampSec: ts))
            if offlineQueue.count > Self.maxOfflineQueue { offlineQueue.removeFirst(offlineQueue.count - Self.maxOfflineQueue) }
        }
    }

    private func flushPending(creds: (apiKey: String, secret: String, sessionKey: String)) async {
        guard !offlineQueue.isEmpty else { return }
        let snapshot = offlineQueue; offlineQueue.removeAll()
        for item in snapshot {
            var p = ["method": "track.scrobble", "api_key": creds.apiKey, "sk": creds.sessionKey, "artist": item.artist, "track": item.track, "timestamp": String(item.timestampSec)]
            if let a = item.album { p["album"] = a }
            if !(await signedPost(params: p, secret: creds.secret)) { offlineQueue.append(item) }
        }
    }

    private func signedPost(params: [String: String], secret: String) async -> Bool {
        if let cd = cooldownUntil, cd > Date() { return false }
        var bodyParams = params
        bodyParams["api_sig"] = Self.sign(params: params, secret: secret)
        bodyParams["format"] = "json"
        var comps = URLComponents()
        comps.queryItems = bodyParams.map { URLQueryItem(name: $0.key, value: $0.value) }
        guard let url = URL(string: Self.baseURL), let data = comps.percentEncodedQuery?.data(using: .utf8) else { return false }
        do {
            let (code, _) = try await http.string(url: url, method: "POST", headers: ["Content-Type": "application/x-www-form-urlencoded", "User-Agent": "LastWave-iOS/5.2.1"], body: data, allowErrorStatus: true)
            if code == 429 { cooldownUntil = Date().addingTimeInterval(15); return false }
            return (200...299).contains(code)
        } catch {
            return false
        }
    }

    public func submitListenBrainz(token: String, server: String = "https://api.listenbrainz.org", track: PlayableTrack, startedAt: Date) async {
        guard !token.isEmpty, let url = URL(string: "\(server)/1/submit-listens") else { return }
        let payload: [String: Any] = [
            "listen_type": "single",
            "payload": [[
                "listened_at": Int(startedAt.timeIntervalSince1970),
                "track_metadata": ["artist_name": track.artist, "track_name": track.title, "release_name": track.album ?? ""],
            ]],
        ]
        guard let body = try? JSONSerialization.data(withJSONObject: payload) else { return }
        _ = try? await http.string(url: url, method: "POST", headers: ["Authorization": "Token \(token)", "Content-Type": "application/json", "User-Agent": "LastWave-iOS/5.2.1"], body: body, allowErrorStatus: true)
    }
}
