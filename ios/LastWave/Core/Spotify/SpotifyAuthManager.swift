import AuthenticationServices
import CryptoKit
import Foundation
import Observation
import Security
import UIKit

public enum SpotifyAuthMode: String, Sendable, Equatable {
    case none
    case oauthPKCE
    case bearerToken
    case spDcCookie

    public var label: String {
        switch self {
        case .none: return "Not connected"
        case .oauthPKCE: return "Spotify OAuth (PKCE)"
        case .bearerToken: return "Bearer Token"
        case .spDcCookie: return "Spotify Web Session (sp_dc)"
        }
    }
}

/// Exact post-auth URL rules ported from Kotlin SpotifyLoginUrls.kt.
public enum SpotifyLoginURLs {
    public static let loginURLString = "https://accounts.spotify.com/en/login"
    public static let callbackURLScheme = "lastwave"
    public static let redirectURI = "lastwave://callback"

    public static func isPostAuth(_ urlString: String?) -> Bool {
        guard let urlString, !urlString.isEmpty else { return false }
        if matches(urlString, pattern: #"^https://accounts\.spotify\.com/(?:[^/]+/)?status(?:\?.*)?$"#) { return true }
        guard urlString.hasPrefix("https://accounts.spotify.com/") else { return false }
        let isAnon = matches(urlString, pattern: #"^https://accounts\.spotify\.com/(?:[^/]+/)?(?:login|signup|sign-up|reset-password|password-reset)(?:[/?#].*)?$"#)
        return !isAnon
    }

    private static func matches(_ text: String, pattern: String) -> Bool {
        guard let rx = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]) else { return false }
        return rx.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) != nil
    }
}

@MainActor
@Observable
public final class SpotifyAuthManager: NSObject {
    public static let shared = SpotifyAuthManager()

    public var isConnected: Bool = false
    public var authMode: SpotifyAuthMode = .none
    public var displayName: String?
    public var clientId: String {
        didSet { defaults.set(clientId.trimmingCharacters(in: .whitespacesAndNewlines), forKey: "lw_spotify_client_id") }
    }
    public var isAuthenticating: Bool = false
    public var lastError: String?

    private let defaults = UserDefaults(suiteName: SharedConstants.appGroupID) ?? .standard
    private var activeSession: ASWebAuthenticationSession?
    private let anchorProvider = PresentationAnchorProvider()

    private static let keyAccessToken = "spotify_oauth_access_token"
    private static let keyRefreshToken = "spotify_oauth_refresh_token"
    private static let keyExpiresAt = "spotify_oauth_expires_at"
    private static let keyBearerToken = "spotify_personal_token"
    private static let keySpDc = "spotify_sp_dc"
    private static let keyWebToken = "spotify_web_access_token"
    private static let keyWebExpires = "spotify_web_expires_at"
    private static let keyClientToken = "spotify_client_token"
    private static let keyClientTokenExpires = "spotify_client_token_expires"
    private static let keyDeviceId = "spotify_device_id"

    private static let scopes = "user-library-read playlist-read-private playlist-read-collaborative user-read-private"
    private static let oauthAuthorizeURL = "https://accounts.spotify.com/authorize"
    private static let oauthTokenURL = "https://accounts.spotify.com/api/token"
    private static let clientTokenURL = "https://clienttoken.spotify.com/v1/clienttoken"
    private static let serverTimeURL = "https://open.spotify.com/api/server-time"
    private static let sessionTokenURL = "https://open.spotify.com/api/token"
    private static let secretsDictURL = "https://raw.githubusercontent.com/xyloflake/spot-secrets-go/refs/heads/main/secrets/secretDict.json"
    private static let spotifyAppVersion = "1.2.62.476.g2ad6e7f3"
    private static let spotifyWebClientID = "d8a5ed958d274c2e8ee717e6a4b0971d"
    private static let webUA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private static let macUA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Safari/537.36"

    private override init() {
        self.clientId = (UserDefaults(suiteName: SharedConstants.appGroupID) ?? .standard).string(forKey: "lw_spotify_client_id") ?? ""
        super.init()
        refreshConnectionState()
    }

    public func refreshConnectionState() {
        if let _ = KeychainHelper.get(account: Self.keyRefreshToken), !clientId.isEmpty {
            authMode = .oauthPKCE; isConnected = true
        } else if let t = KeychainHelper.get(account: Self.keyAccessToken), !t.isEmpty, !clientId.isEmpty {
            authMode = .oauthPKCE; isConnected = true
        } else if let b = KeychainHelper.get(account: Self.keyBearerToken), !b.isEmpty {
            authMode = .bearerToken; isConnected = true
        } else if let spdc = KeychainHelper.get(account: Self.keySpDc), !spdc.isEmpty {
            authMode = .spDcCookie; isConnected = true
        } else {
            authMode = .none; isConnected = false; displayName = nil
        }
        AppSettingsStore.shared.spotifyIsConnected = isConnected
    }

    // MARK: - 1. OAuth 2.0 PKCE Login (ASWebAuthenticationSession + lastwave://callback)

    public func signInWithPKCE() async -> Bool {
        let cid = clientId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cid.isEmpty else {
            lastError = "Enter your Spotify Developer App Client ID first (Redirect URI: \(SpotifyLoginURLs.redirectURI))."
            return false
        }
        isAuthenticating = true
        lastError = nil
        defer { isAuthenticating = false }

        let verifier = Self.generateCodeVerifier()
        let challenge = Self.codeChallenge(for: verifier)
        let state = Self.generateCodeVerifier().prefix(24)

        var comps = URLComponents(string: Self.oauthAuthorizeURL)!
        comps.queryItems = [
            URLQueryItem(name: "client_id", value: cid),
            URLQueryItem(name: "response_type", value: "code"),
            URLQueryItem(name: "redirect_uri", value: SpotifyLoginURLs.redirectURI),
            URLQueryItem(name: "code_challenge_method", value: "S256"),
            URLQueryItem(name: "code_challenge", value: challenge),
            URLQueryItem(name: "state", value: String(state)),
            URLQueryItem(name: "scope", value: Self.scopes),
        ]
        guard let authURL = comps.url else { lastError = "Invalid Spotify authorize URL."; return false }

        let callbackURL: URL? = await withCheckedContinuation { cont in
            let session = ASWebAuthenticationSession(
                url: authURL,
                callbackURLScheme: SpotifyLoginURLs.callbackURLScheme
            ) { [weak self] url, error in
                Task { @MainActor in
                    self?.activeSession = nil
                    if let error {
                        if (error as NSError).code != ASWebAuthenticationSessionError.canceledLogin.rawValue {
                            self?.lastError = error.localizedDescription
                        }
                        cont.resume(returning: nil)
                    } else {
                        cont.resume(returning: url)
                    }
                }
            }
            session.presentationContextProvider = self.anchorProvider
            session.prefersEphemeralWebBrowserSession = false
            self.activeSession = session
            session.start()
        }

        guard let callbackURL,
              let items = URLComponents(url: callbackURL, resolvingAgainstBaseURL: false)?.queryItems else {
            return false
        }
        if let err = items.first(where: { $0.name == "error" })?.value {
            lastError = "Spotify login error: \(err)"
            return false
        }
        guard items.first(where: { $0.name == "state" })?.value == String(state),
              let code = items.first(where: { $0.name == "code" })?.value else {
            lastError = "Invalid OAuth callback state or missing authorization code."
            return false
        }
        return await exchangeAuthorizationCode(code: code, verifier: verifier, clientId: cid)
    }

    private func exchangeAuthorizationCode(code: String, verifier: String, clientId: String) async -> Bool {
        let params: [String: String] = [
            "client_id": clientId,
            "grant_type": "authorization_code",
            "code": code,
            "redirect_uri": SpotifyLoginURLs.redirectURI,
            "code_verifier": verifier,
        ]
        return await performOAuthTokenRequest(params: params)
    }

    private func refreshOAuthTokenIfNeeded() async -> String? {
        guard !clientId.isEmpty else { return nil }
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        if let access = KeychainHelper.get(account: Self.keyAccessToken), !access.isEmpty,
           let expStr = KeychainHelper.get(account: Self.keyExpiresAt), let exp = Int64(expStr),
           nowMs < exp - 60_000 {
            return access
        }
        guard let refresh = KeychainHelper.get(account: Self.keyRefreshToken), !refresh.isEmpty else {
            return KeychainHelper.get(account: Self.keyAccessToken)
        }
        let params: [String: String] = [
            "client_id": clientId,
            "grant_type": "refresh_token",
            "refresh_token": refresh,
        ]
        if await performOAuthTokenRequest(params: params) {
            return KeychainHelper.get(account: Self.keyAccessToken)
        }
        return nil
    }

    private func performOAuthTokenRequest(params: [String: String]) async -> Bool {
        guard let url = URL(string: Self.oauthTokenURL) else { return false }
        var comps = URLComponents()
        comps.queryItems = params.map { URLQueryItem(name: $0.key, value: $0.value) }
        guard let body = comps.percentEncodedQuery?.data(using: .utf8) else { return false }
        do {
            let (code, text) = try await HTTPClient.shared.string(
                url: url, method: "POST",
                headers: ["Content-Type": "application/x-www-form-urlencoded", "Accept": "application/json"],
                body: body, allowErrorStatus: true
            )
            guard (200...299).contains(code),
                  let data = text.data(using: .utf8),
                  let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let access = obj["access_token"] as? String, !access.isEmpty else {
                lastError = "Spotify token exchange failed (HTTP \(code))."
                return false
            }
            let expiresIn = (obj["expires_in"] as? NSNumber)?.intValue ?? 3600
            let expiresAt = Int64(Date().timeIntervalSince1970 * 1000) + Int64(expiresIn) * 1000
            KeychainHelper.set(access, account: Self.keyAccessToken)
            KeychainHelper.set(String(expiresAt), account: Self.keyExpiresAt)
            if let refresh = obj["refresh_token"] as? String, !refresh.isEmpty {
                KeychainHelper.set(refresh, account: Self.keyRefreshToken)
            }
            refreshConnectionState()
            Task { await fetchProfileDisplayName() }
            return true
        } catch {
            lastError = error.localizedDescription
            return false
        }
    }

    // MARK: - 2. Manual Bearer Token & sp_dc Cookie (with TOTP Handshake)

    public func saveBearerToken(_ rawToken: String) {
        let trimmed = rawToken.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty {
            KeychainHelper.delete(account: Self.keyBearerToken)
        } else {
            KeychainHelper.set(trimmed, account: Self.keyBearerToken)
            lastError = nil
        }
        refreshConnectionState()
        if !trimmed.isEmpty { Task { await fetchProfileDisplayName() } }
    }

    public func saveSpDcCookie(_ rawSpDc: String) async -> Bool {
        let clean = rawSpDc.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "sp_dc=", with: "")
            .components(separatedBy: ";")[0]
            .trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { lastError = "Empty sp_dc cookie."; return false }
        KeychainHelper.set(clean, account: Self.keySpDc)
        KeychainHelper.delete(account: Self.keyWebToken)
        KeychainHelper.delete(account: Self.keyWebExpires)
        guard let token = await refreshSpDcPersonalToken(spdc: clean), !token.isEmpty else {
            lastError = "Signed in, but Spotify refused the sp_dc session. Try signing in again or pasting a fresh cookie."
            return false
        }
        lastError = nil
        refreshConnectionState()
        return true
    }

    public func disconnect() {
        for k in [Self.keyAccessToken, Self.keyRefreshToken, Self.keyExpiresAt, Self.keyBearerToken, Self.keySpDc, Self.keyWebToken, Self.keyWebExpires, Self.keyClientToken, Self.keyClientTokenExpires] {
            KeychainHelper.delete(account: k)
        }
        displayName = nil
        lastError = nil
        refreshConnectionState()
    }

    /// Returns the best currently usable Spotify access token (auto-refreshing OAuth PKCE or sp_dc TOTP).
    public func validAccessToken() async -> String? {
        if let oauth = await refreshOAuthTokenIfNeeded(), !oauth.isEmpty { return oauth }
        if let bearer = KeychainHelper.get(account: Self.keyBearerToken), !bearer.isEmpty { return bearer }
        if let spdc = KeychainHelper.get(account: Self.keySpDc), !spdc.isEmpty {
            return await refreshSpDcPersonalToken(spdc: spdc)
        }
        return nil
    }

    public func webClientToken() async -> String? {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        if let cached = KeychainHelper.get(account: Self.keyClientToken), !cached.isEmpty,
           let expStr = KeychainHelper.get(account: Self.keyClientTokenExpires), let exp = Int64(expStr),
           nowMs < exp - 60_000 {
            return cached
        }
        let deviceId = KeychainHelper.get(account: Self.keyDeviceId) ?? {
            let id = UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased()
            KeychainHelper.set(id, account: Self.keyDeviceId)
            return id
        }()
        let payload: [String: Any] = [
            "client_data": [
                "client_version": Self.spotifyAppVersion,
                "client_id": Self.spotifyWebClientID,
                "js_sdk_data": [
                    "device_brand": "Apple",
                    "device_model": "unknown",
                    "os": "macos",
                    "os_version": "10.15.7",
                    "device_id": deviceId,
                    "device_type": "computer",
                ],
            ]
        ]
        guard let url = URL(string: Self.clientTokenURL),
              let body = try? JSONSerialization.data(withJSONObject: payload),
              let (code, text) = try? await HTTPClient.shared.string(
                url: url, method: "POST",
                headers: ["User-Agent": Self.macUA, "Content-Type": "application/json", "Accept": "application/json"],
                body: body, allowErrorStatus: true
              ), (200...299).contains(code),
              let data = text.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let granted = obj["granted_token"] as? [String: Any],
              let token = granted["token"] as? String, !token.isEmpty else {
            return nil
        }
        let sec = (granted["expires_after_seconds"] as? NSNumber)?.int64Value ?? 7200
        KeychainHelper.set(token, account: Self.keyClientToken)
        KeychainHelper.set(String(nowMs + sec * 1000), account: Self.keyClientTokenExpires)
        return token
    }

    private func fetchProfileDisplayName() async {
        guard let token = await validAccessToken(), let url = URL(string: "https://api.spotify.com/v1/me"),
              let (code, text) = try? await HTTPClient.shared.string(url: url, headers: ["Authorization": "Bearer \(token)"], allowErrorStatus: true),
              (200...299).contains(code),
              let data = text.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return }
        displayName = (obj["display_name"] as? String) ?? (obj["id"] as? String)
    }

    private func refreshSpDcPersonalToken(spdc: String) async -> String? {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        if let cached = KeychainHelper.get(account: Self.keyWebToken), cached.count >= 100,
           let expStr = KeychainHelper.get(account: Self.keyWebExpires), let exp = Int64(expStr),
           nowMs < exp - 60_000 {
            return cached
        }
        guard let secret = await fetchLiveTotpSecret() else { return nil }
        let decodedDigits = secret.bytes.enumerated().map { idx, val in String(val ^ ((idx % 33) + 9)) }.joined()
        let keyData = Data(decodedDigits.utf8)

        let baseHeaders = [
            "User-Agent": Self.webUA,
            "Cookie": "sp_dc=\(spdc)",
            "App-platform": "WebPlayer",
            "Spotify-App-Version": Self.spotifyAppVersion,
            "Origin": "https://open.spotify.com",
            "Referer": "https://open.spotify.com/",
            "Accept": "application/json",
        ]
        var serverSec = Int64(Date().timeIntervalSince1970)
        if let stURL = URL(string: Self.serverTimeURL),
           let (_, text) = try? await HTTPClient.shared.string(url: stURL, headers: baseHeaders, allowErrorStatus: true),
           let data = text.data(using: .utf8),
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
           let st = (obj["serverTime"] as? NSNumber)?.int64Value {
            serverSec = st
        }
        let clientSec = Int64(Date().timeIntervalSince1970)
        let otpClient = Self.generateTOTP(key: keyData, timestampSeconds: clientSec)
        let otpServer = Self.generateTOTP(key: keyData, timestampSeconds: serverSec)

        for reason in ["transport", "init"] {
            let uStr = "\(Self.sessionTokenURL)?reason=\(reason)&productType=web-player&totp=\(otpClient)&totpServer=\(otpServer)&totpVer=\(secret.version)"
            guard let url = URL(string: uStr),
                  let (code, text) = try? await HTTPClient.shared.string(url: url, headers: baseHeaders, allowErrorStatus: true),
                  (200...299).contains(code),
                  let data = text.data(using: .utf8),
                  let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let access = obj["accessToken"] as? String,
                  access.count >= 100,
                  (obj["isAnonymous"] as? Bool) != true else { continue }
            let exp = (obj["accessTokenExpirationTimestampMs"] as? NSNumber)?.int64Value ?? (nowMs + 3_600_000)
            KeychainHelper.set(access, account: Self.keyWebToken)
            KeychainHelper.set(String(exp), account: Self.keyWebExpires)
            return access
        }
        return nil
    }

    private func fetchLiveTotpSecret() async -> (bytes: [Int], version: Int)? {
        // 1. Live scrape from open.spotify.com web player bundle (matches SpotifyWebPlayer.kt)
        if let pageURL = URL(string: "https://open.spotify.com/"),
           let (_, html) = try? await HTTPClient.shared.string(url: pageURL, headers: ["User-Agent": Self.webUA], maxBytes: 4 * 1024 * 1024),
           let rx = try? NSRegularExpression(pattern: #"https://open\.spotifycdn\.com/cdn/build/web-player/[A-Za-z0-9._~-]+\.(?:js|mjs)"#) {
            let matches = rx.matches(in: html, range: NSRange(html.startIndex..., in: html))
            var seen: Set<String> = []
            for m in matches.prefix(6) {
                guard let r = Range(m.range, in: html) else { continue }
                let bStr = String(html[r])
                guard seen.insert(bStr).inserted, let bURL = URL(string: bStr),
                      let (_, js) = try? await HTTPClient.shared.string(url: bURL, headers: ["User-Agent": Self.webUA, "Referer": "https://open.spotify.com/"], maxBytes: 8 * 1024 * 1024),
                      let srx = try? NSRegularExpression(pattern: #"secret:\s*['"]([^'"]+)['"]\s*,\s*version:\s*(\d+)"#) else { continue }
                let sMatches = srx.matches(in: js, range: NSRange(js.startIndex..., in: js))
                let best = sMatches.compactMap { sm -> ([Int], Int)? in
                    guard let r1 = Range(sm.range(at: 1), in: js), let r2 = Range(sm.range(at: 2), in: js),
                          let ver = Int(js[r2]) else { return nil }
                    return (Array(String(js[r1]).utf8).map(Int.init), ver)
                }.max { $0.1 < $1.1 }
                if let best { return best }
            }
        }
        // 2. Published secretDict.json fallback
        guard let url = URL(string: Self.secretsDictURL),
              let (_, body) = try? await HTTPClient.shared.string(url: url, headers: ["User-Agent": Self.webUA]),
              let data = body.data(using: .utf8),
              let dict = try? JSONSerialization.jsonObject(with: data) as? [String: [Int]],
              let latest = dict.keys.compactMap({ Int($0) }).max(),
              let arr = dict[String(latest)] else { return nil }
        return (arr, latest)
    }

    private static func generateTOTP(key: Data, timestampSeconds: Int64) -> String {
        let counter = (timestampSeconds / 30).bigEndian
        let counterData = withUnsafeBytes(of: counter) { Data($0) }
        let symKey = SymmetricKey(data: key)
        let mac = Array(HMAC<Insecure.SHA1>.authenticationCode(for: counterData, using: symKey))
        let offset = Int(mac[mac.count - 1] & 0x0F)
        let binary = (UInt32(mac[offset] & 0x7F) << 24)
            | (UInt32(mac[offset + 1]) << 16)
            | (UInt32(mac[offset + 2]) << 8)
            | UInt32(mac[offset + 3])
        return String(format: "%06u", binary % 1_000_000)
    }

    private static func generateCodeVerifier() -> String {
        var bytes = [UInt8](repeating: 0, count: 64)
        _ = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
        return Data(bytes).base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    private static func codeChallenge(for verifier: String) -> String {
        let hash = SHA256.hash(data: Data(verifier.utf8))
        return Data(hash).base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    @MainActor
    private final class PresentationAnchorProvider: NSObject, ASWebAuthenticationPresentationContextProviding {
        func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor {
            let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
            if let key = scenes.flatMap(\.windows).first(where: \.isKeyWindow) { return key }
            if let any = scenes.flatMap(\.windows).first { return any }
            if let active = scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first {
                return ASPresentationAnchor(windowScene: active)
            }
            return ASPresentationAnchor()
        }
    }
}
