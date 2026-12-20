import Foundation

/// Exact Discord Rich Presence payload builder ported from DiscordPresence.kt,
/// delivered over the Discord Gateway WebSocket (`wss://gateway.discord.gg/?v=10&encoding=json`).
public actor DiscordPresenceClient {
    public static let shared = DiscordPresenceClient()
    public static let applicationID = "1552563991426105414"
    public static let projectURL = "https://github.com/Clash-Projects/LastWave-Native"
    public static let releasesURL = "\(projectURL)/releases"
    public static let logoURL = "https://raw.githubusercontent.com/Clash-Projects/LastWave-Native/main/assets/lastwave_logo.png"
    public static let maxField = 120
    public static let maxState = 125
    public static let pausedTTL: TimeInterval = 600

    private let session = URLSession(configuration: .default)
    private var socket: URLSessionWebSocketTask?
    private var heartbeatTask: Task<Void, Never>?
    private var receiveTask: Task<Void, Never>?
    private var isConnected = false
    private var lastSignature = ""
    private var lastPushDate = Date.distantPast

    public func connectionStatus() -> Bool { isConnected }

    public func saveToken(_ token: String) {
        if token.trimmingCharacters(in: .whitespaces).isEmpty {
            KeychainHelper.delete(account: "discord_user_token")
            disconnect()
        } else {
            KeychainHelper.set(token.trimmingCharacters(in: .whitespaces), account: "discord_user_token")
        }
    }

    public func hasToken() -> Bool {
        !(KeychainHelper.get(account: "discord_user_token") ?? "").isEmpty
    }

    public func connectIfNeeded() async {
        guard !isConnected, let token = KeychainHelper.get(account: "discord_user_token"), !token.isEmpty,
              let url = URL(string: "wss://gateway.discord.gg/?v=10&encoding=json") else { return }
        let ws = session.webSocketTask(with: url)
        socket = ws
        ws.resume()
        isConnected = true
        sendJSON(["op": 2, "d": ["token": token, "properties": ["os": "iOS", "browser": "LastWave", "device": "LastWave"], "intents": 0]])
        receiveTask?.cancel()
        receiveTask = Task { [weak self] in await self?.receiveLoop() }
    }

    public func disconnect() {
        heartbeatTask?.cancel(); heartbeatTask = nil
        receiveTask?.cancel(); receiveTask = nil
        socket?.cancel(with: .normalClosure, reason: nil); socket = nil
        isConnected = false; lastSignature = ""
    }

    public func update(state: MusicPlayerState, enabled: Bool, showWhenPaused: Bool) async {
        guard enabled, hasToken() else { disconnect(); return }
        guard let track = state.current else { clear(); return }
        let playing = state.isPlaying || state.isBuffering
        if !playing && !showWhenPaused { clear(); return }
        await connectIfNeeded()
        let sig = "\(track.id)|\(playing)|\(state.qualityBadge.detailSummary)"
        if sig == lastSignature && Date().timeIntervalSince(lastPushDate) < 15 { return }
        lastSignature = sig; lastPushDate = Date()
        let activity = Self.buildActivity(state: state)
        sendJSON(["op": 3, "d": ["since": NSNull(), "activities": [activity], "status": "online", "afk": false]])
    }

    public func clear() {
        lastSignature = ""
        guard isConnected else { return }
        sendJSON(["op": 3, "d": ["since": NSNull(), "activities": [], "status": "online", "afk": false]])
    }

    public static func clip(_ value: String, limit: Int = maxField) -> String {
        let t = value.trimmingCharacters(in: .whitespacesAndNewlines)
        return t.count > limit ? String(t.prefix(limit - 1)) + "..." : t
    }

    public static func buildActivity(state: MusicPlayerState, now: Date = Date()) -> [String: Any] {
        guard let track = state.current else { return [:] }
        let title = clip(track.title)
        let quality = state.qualityBadge.detailSummary
        let artistHead = track.artist.trimmingCharacters(in: .whitespaces).isEmpty ? (track.album ?? "LastWave") : track.artist
        let rawState = quality.isEmpty ? artistHead : "\(artistHead) · \(quality)"
        let playing = state.isPlaying || state.isBuffering
        let displayState = playing ? clip(rawState, limit: maxState) : clip("Paused · \(rawState)", limit: maxState)
        let art = (track.artworkURL?.hasPrefix("http") == true) ? track.artworkURL! : logoURL
        var obj: [String: Any] = [
            "type": 2,
            "name": title.isEmpty ? "LastWave" : "LastWave · \(title)",
            "details": title,
            "state": displayState,
            "assets": [
                "large_image": art,
                "large_text": clip(track.album?.isEmpty == false ? track.album! : title),
                "small_image": logoURL,
                "small_text": clip("LastWave\(playing ? "" : " · Paused")\(quality.isEmpty ? "" : " · \(quality)")"),
            ],
            "buttons": ["Listen On LastWave", "Get LastWave"],
            "instance": true,
        ]
        if playing && state.durationMs > 0 {
            let nowMs = Int64(now.timeIntervalSince1970 * 1000)
            let pos = min(state.durationMs, max(0, state.positionMs))
            let endMs = nowMs + (state.durationMs - pos)
            obj["timestamps"] = ["start": (endMs - state.durationMs) / 1000, "end": endMs / 1000]
        }
        return obj
    }

    private func sendJSON(_ obj: [String: Any]) {
        guard let data = try? JSONSerialization.data(withJSONObject: obj),
              let text = String(data: data, encoding: .utf8) else { return }
        socket?.send(.string(text)) { _ in }
    }

    private func receiveLoop() async {
        while let ws = socket, isConnected {
            do {
                let message = try await ws.receive()
                if case .string(let text) = message, let data = text.data(using: .utf8),
                   let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                   let op = json["op"] as? Int, op == 10,
                   let intervalMs = (json["d"] as? [String: Any])?["heartbeat_interval"] as? Double {
                    startHeartbeat(interval: max(5, intervalMs / 1000.0))
                }
            } catch {
                disconnect(); return
            }
        }
    }

    private func startHeartbeat(interval: TimeInterval) {
        heartbeatTask?.cancel()
        heartbeatTask = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(interval))
                await self?.sendJSON(["op": 1, "d": NSNull()])
            }
        }
    }
}
