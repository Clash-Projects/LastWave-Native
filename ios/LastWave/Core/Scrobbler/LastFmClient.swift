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
