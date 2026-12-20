import Foundation

public enum JamRoomMode: String, Codable, Sendable, CaseIterable {
    case hostOnly = "host_only"
    case collaborative = "collaborative"
    public var label: String { self == .hostOnly ? "Host Only" : "Collaborative" }
}

public struct JamStation: Identifiable, Sendable, Hashable {
    public var id: String { code }
    public let code: String
    public let title: String
    public let blurb: String
    public static let all: [JamStation] = [
        JamStation(code: "INDIA", title: "India", blurb: "Always-on room for India"),
        JamStation(code: "WORLD", title: "International", blurb: "Always-on room for everyone else"),
    ]
}

public struct JamRoomSummary: Identifiable, Codable, Sendable, Equatable {
    public var id: String { code }
    public let code: String
    public let name: String
    public let participants: Int
}

public struct JamParticipant: Identifiable, Codable, Sendable, Equatable {
    public var id: String { userId }
    public let userId: String
    public let name: String
    public let isHost: Bool
    public let isCoHost: Bool
    public enum CodingKeys: String, CodingKey {
        case userId = "user_id", name
        case isHost = "is_host", isCoHost = "is_cohost"
    }
}

public struct JamChatMessage: Identifiable, Codable, Sendable, Equatable {
    public let id: String
    public let userId: String
    public let userName: String
    public let isHost: Bool
    public let text: String
    public let timestamp: Int64
    public enum CodingKeys: String, CodingKey {
        case id, text, timestamp
        case userId = "user_id", userName = "user_name", isHost = "is_host"
    }
}

public enum JamConnectionState: String, Sendable, Equatable {
    case disconnected, connecting, connected, reconnecting
}

public struct JamRoomState: Equatable, Sendable {
    public var connectionState: JamConnectionState = .disconnected
    public var roomCode: String = ""
    public var roomName: String = ""
    public var userId: String = ""
    public var userName: String = ""
    public var hostId: String = ""
    public var coHostId: String = ""
    public var isHost: Bool = false
    public var isCoHost: Bool = false
    public var isPermanent: Bool = false
    public var isAutoStation: Bool = true
    public var roomMode: JamRoomMode = .collaborative
    public var participants: [JamParticipant] = []
    public var messages: [JamChatMessage] = []
    public var syncedQueue: [PlayableTrack] = []
    public var lastError: String?
    public var isInRoom: Bool { connectionState == .connected && !roomCode.isEmpty }
    public init() {}
}

public actor JamClient {
    public static let shared = JamClient()
    public static let defaultWSURL = "wss://jam.clashgram.org/ws"
    public static let defaultHTTPURL = "https://jam.clashgram.org"

    private let http: HTTPClient
    private let session = URLSession(configuration: .default)
    private var socket: URLSessionWebSocketTask?
    private var receiveTask: Task<Void, Never>?
    private var pingTask: Task<Void, Never>?
    private var state = JamRoomState()
    public var onStateChange: (@Sendable (JamRoomState) -> Void)?
    public var onRemotePlaybackAction: (@Sendable (String, Int64, PlayableTrack?) -> Void)?

    public init(http: HTTPClient = .shared) { self.http = http }

    public func setCallbacks(
        onState: @escaping @Sendable (JamRoomState) -> Void,
        onPlayback: @escaping @Sendable (String, Int64, PlayableTrack?) -> Void
    ) {
        self.onStateChange = onState
        self.onRemotePlaybackAction = onPlayback
    }

    public static func parseJamCode(_ raw: String) -> String {
        let t = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        let tail = t.range(of: "code=", options: .caseInsensitive).map { String(t[$0.upperBound...]) } ?? t
        return String(tail.prefix { $0 != "&" && $0 != "#" && !$0.isWhitespace }).uppercased()
    }

    public func fetchActiveRooms(serverWS: String = defaultWSURL) async -> [JamRoomSummary] {
        let httpBase = serverWS.replacingOccurrences(of: "wss://", with: "https://").replacingOccurrences(of: "ws://", with: "http://").replacingOccurrences(of: "/ws", with: "")
        guard let url = URL(string: "\(httpBase)/rooms"),
              let (_, body) = try? await http.string(url: url, headers: ["User-Agent": "LastWave-iOS/5.2.1"]),
              let data = body.data(using: .utf8),
              let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let rooms = root["rooms"] as? [[String: Any]] else { return [] }
        return rooms.compactMap { r in
            guard let code = r["code"] as? String else { return nil }
            return JamRoomSummary(code: code, name: (r["name"] as? String) ?? code, participants: (r["participants"] as? Int) ?? 0)
        }
    }

    public func createRoom(name: String, mode: JamRoomMode, serverWS: String = defaultWSURL) async {
        await connect(serverWS: serverWS)
        sendEnvelope(type: "create_room", payload: ["name": name, "room_mode": mode.rawValue])
    }

    public func joinRoom(codeOrURL: String, name: String, serverWS: String = defaultWSURL) async {
        let code = Self.parseJamCode(codeOrURL)
        guard !code.isEmpty else { return }
        await connect(serverWS: serverWS)
        sendEnvelope(type: "join_room", payload: ["room_code": code, "name": name])
    }

    public func leaveRoom() {
        sendEnvelope(type: "leave_room", payload: [:])
        pingTask?.cancel(); receiveTask?.cancel()
        socket?.cancel(with: .normalClosure, reason: nil); socket = nil
        state = JamRoomState(); onStateChange?(state)
    }

    public func sendChat(_ text: String, replyToId: String? = nil) {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        var p: [String: Any] = ["text": trimmed]
        if let replyToId { p["reply_to_id"] = replyToId }
        sendEnvelope(type: "send_chat", payload: p)
    }

    public func sendPlaybackAction(_ action: String, positionMs: Int64 = 0, track: PlayableTrack? = nil) {
        var p: [String: Any] = ["action": action, "position_ms": positionMs, "client_time_ms": Int64(Date().timeIntervalSince1970 * 1000)]
        if let track {
            p["track"] = ["id": track.videoId ?? track.id, "title": track.title, "artist": track.artist, "artwork_url": track.artworkURL ?? ""]
        }
        sendEnvelope(type: "playback_action", payload: p)
    }

    public func setRoomMode(_ mode: JamRoomMode) {
        sendEnvelope(type: "change_room_mode", payload: ["room_mode": mode.rawValue])
    }

    private func connect(serverWS: String) async {
        guard let url = URL(string: serverWS) else { return }
        state.connectionState = .connecting; onStateChange?(state)
        let ws = session.webSocketTask(with: url); socket = ws; ws.resume()
        state.connectionState = .connected; onStateChange?(state)
        receiveTask?.cancel()
        receiveTask = Task { [weak self] in await self?.receiveLoop() }
        pingTask?.cancel()
        pingTask = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(20))
                await self?.sendEnvelope(type: "ping", payload: [:])
            }
        }
    }

    private func sendEnvelope(type: String, payload: [String: Any]) {
        guard let data = try? JSONSerialization.data(withJSONObject: ["type": type, "payload": payload]),
              let text = String(data: data, encoding: .utf8) else { return }
        socket?.send(.string(text)) { _ in }
    }

    private func receiveLoop() async {
        while let ws = socket, state.connectionState == .connected {
            do {
                let msg = try await ws.receive()
                if case .string(let text) = msg { handleFrame(text) }
            } catch {
                state.connectionState = .disconnected; state.lastError = error.localizedDescription; onStateChange?(state); return
            }
        }
    }

    private func handleFrame(_ text: String) {
        guard let data = text.data(using: .utf8),
              let env = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let type = env["type"] as? String else { return }
        let p = env["payload"] as? [String: Any] ?? [:]
        switch type {
        case "room_created":
            state.roomCode = (p["room_code"] as? String) ?? ""
            state.userId = (p["user_id"] as? String) ?? ""
            state.roomName = (p["name"] as? String) ?? ""
            state.isHost = (p["is_host"] as? Bool) ?? true
            state.roomMode = JamRoomMode(rawValue: (p["room_mode"] as? String) ?? "collaborative") ?? .collaborative
        case "sync_state":
            state.roomCode = (p["room_code"] as? String) ?? state.roomCode
            state.userId = (p["user_id"] as? String) ?? state.userId
            state.roomName = (p["room_name"] as? String) ?? state.roomName
            state.isHost = (p["is_host"] as? Bool) ?? false
            state.hostId = (p["host_id"] as? String) ?? ""
            state.coHostId = (p["cohost_id"] as? String) ?? ""
            state.isPermanent = (p["permanent"] as? Bool) ?? false
            state.isAutoStation = (p["station_auto"] as? Bool) ?? true
            state.roomMode = JamRoomMode(rawValue: (p["room_mode"] as? String) ?? "collaborative") ?? .collaborative
            if let pd = try? JSONSerialization.data(withJSONObject: p["participants"] ?? []),
               let parts = try? JSONDecoder().decode([JamParticipant].self, from: pd) { state.participants = parts }
            if let cd = try? JSONSerialization.data(withJSONObject: p["chat_history"] ?? []),
               let msgs = try? JSONDecoder().decode([JamChatMessage].self, from: cd) { state.messages = msgs }
        case "chat_message":
            if let cd = try? JSONSerialization.data(withJSONObject: p),
               let m = try? JSONDecoder().decode(JamChatMessage.self, from: cd) { state.messages.append(m) }
        case "sync_playback":
            let action = (p["action"] as? String) ?? ""
            let pos = (p["position_ms"] as? NSNumber)?.int64Value ?? 0
            let tr: PlayableTrack? = (p["track"] as? [String: Any]).flatMap { td in
                guard let id = td["id"] as? String, let title = td["title"] as? String else { return nil }
                return PlayableTrack(title: title, artist: (td["artist"] as? String) ?? "", artworkURL: td["artwork_url"] as? String, videoId: id)
            }
            onRemotePlaybackAction?(action, pos, tr)
        case "room_mode_changed":
            state.roomMode = JamRoomMode(rawValue: (p["room_mode"] as? String) ?? "collaborative") ?? .collaborative
        case "error":
            state.lastError = (p["message"] as? String) ?? "Jam error"
        default: break
        }
        onStateChange?(state)
    }
}
