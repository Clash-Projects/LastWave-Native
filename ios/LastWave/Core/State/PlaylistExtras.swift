import Foundation
import SwiftUI
import UniformTypeIdentifiers

public enum PlaylistSortMode: String, CaseIterable, Identifiable, Sendable {
    case recent = "Recent"
    case title = "Title"
    case artist = "Artist"
    case duration = "Duration"

    public var id: String { rawValue }

    public func sort(_ tracks: [PlayableTrack]) -> [PlayableTrack] {
        switch self {
        case .recent:
            return tracks
        case .title:
            return tracks.sorted { $0.title.localizedCaseInsensitiveCompare($1.title) == .orderedAscending }
        case .artist:
            return tracks.sorted {
                let cmp = $0.artist.localizedCaseInsensitiveCompare($1.artist)
                return cmp == .orderedSame
                    ? $0.title.localizedCaseInsensitiveCompare($1.title) == .orderedAscending
                    : cmp == .orderedAscending
            }
        case .duration:
            return tracks.sorted { ($0.durationMs ?? 0) > ($1.durationMs ?? 0) }
        }
    }
}

public enum DuplicateFinder {
    public static func normalizedKey(for track: PlayableTrack) -> String {
        if let vid = track.videoId?.trimmingCharacters(in: .whitespacesAndNewlines), !vid.isEmpty {
            return "vid:\(vid)"
        }
        let t = track.title.lowercased().filter { $0.isLetter || $0.isNumber }
        let a = track.artist.lowercased().filter { $0.isLetter || $0.isNumber }
        return "meta:\(a)|\(t)"
    }

    public static func uniqueTracks(_ tracks: [PlayableTrack]) -> (kept: [PlayableTrack], removedCount: Int) {
        var seen = Set<String>()
        var kept: [PlayableTrack] = []
        kept.reserveCapacity(tracks.count)
        for track in tracks {
            let k = normalizedKey(for: track)
            if seen.insert(k).inserted {
                kept.append(track)
            }
        }
        return (kept, tracks.count - kept.count)
    }

    public static func duplicateCount(in tracks: [PlayableTrack]) -> Int {
        uniqueTracks(tracks).removedCount
    }
}

public struct M3UEntry: Sendable, Equatable {
    public let title: String
    public let artist: String
    public let durationSeconds: Int
    public let url: String?
}

public enum M3UCodec {
    public static func export(title: String, tracks: [PlayableTrack]) -> String {
        var lines: [String] = ["#EXTM3U", "#PLAYLIST:\(title)"]
        for t in tracks {
            let dur = Int((t.durationMs ?? 0) / 1000)
            lines.append("#EXTINF:\(dur),\(t.artist) - \(t.title)")
            if let vid = t.videoId, !vid.isEmpty {
                lines.append("https://music.youtube.com/watch?v=\(vid)")
            } else if let raw = t.playbackURL, !raw.isEmpty {
                lines.append(raw)
            } else {
                lines.append("lastwave://track/\(t.id)")
            }
        }
        return lines.joined(separator: "\n") + "\n"
    }

    public static func parse(from raw: String) -> (playlistTitle: String?, entries: [M3UEntry]) {
        var playlistTitle: String?
        var entries: [M3UEntry] = []
        var pendingInfo: (artist: String, title: String, dur: Int)?

        for rawLine in raw.components(separatedBy: .newlines) {
            let line = rawLine.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !line.isEmpty else { continue }
            if line.hasPrefix("#PLAYLIST:") {
                let name = String(line.dropFirst("#PLAYLIST:".count)).trimmingCharacters(in: .whitespaces)
                if !name.isEmpty { playlistTitle = name }
            } else if line.hasPrefix("#EXTINF:") {
                let rest = String(line.dropFirst("#EXTINF:".count))
                let parts = rest.split(separator: ",", maxSplits: 1).map(String.init)
                let dur = Int(parts.first?.trimmingCharacters(in: .whitespaces) ?? "-1") ?? -1
                let label = (parts.count > 1 ? parts[1] : "").trimmingCharacters(in: .whitespaces)
                if let sep = label.range(of: " - ") {
                    let artist = String(label[..<sep.lowerBound]).trimmingCharacters(in: .whitespaces)
                    let title = String(label[sep.upperBound...]).trimmingCharacters(in: .whitespaces)
                    pendingInfo = (artist.isEmpty ? "Unknown Artist" : artist, title.isEmpty ? label : title, dur)
                } else {
                    pendingInfo = ("Unknown Artist", label.isEmpty ? "Track" : label, dur)
                }
            } else if !line.hasPrefix("#") {
                if let info = pendingInfo {
                    entries.append(M3UEntry(title: info.title, artist: info.artist, durationSeconds: max(0, info.dur), url: line))
                    pendingInfo = nil
                } else {
                    let fallbackName = URL(string: line)?.deletingPathExtension().lastPathComponent ?? line
                    entries.append(M3UEntry(title: fallbackName, artist: "Imported", durationSeconds: 0, url: line))
                }
            }
        }
        return (playlistTitle, entries)
    }

    public static func extractYouTubeVideoId(from rawURL: String?) -> String? {
        guard let rawURL, let url = URL(string: rawURL) else { return nil }
        let host = (url.host ?? "").lowercased()
        if host.contains("youtu.be") {
            let id = url.lastPathComponent
            return id.count == 11 ? id : nil
        }
        if host.contains("youtube.com") {
            if let comps = URLComponents(url: url, resolvingAgainstBaseURL: false),
               let v = comps.queryItems?.first(where: { $0.name == "v" })?.value,
               !v.isEmpty {
                return v
            }
        }
        return nil
    }
}

public struct PlainTextDocument: FileDocument {
    public static var readableContentTypes: [UTType] { [.plainText, .data] }
    public var text: String

    public init(text: String) {
        self.text = text
    }

    public init(configuration: ReadConfiguration) throws {
        if let data = configuration.file.regularFileContents,
           let str = String(data: data, encoding: .utf8) {
            self.text = str
        } else {
            self.text = ""
        }
    }

    public func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: Data(text.utf8))
    }
}

public enum PlaylistCoverStore {
    private static func folder() -> URL {
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first!
        let dir = docs.appendingPathComponent("PlaylistCovers", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    public static func url(for playlistID: String) -> URL {
        let safe = playlistID.filter { $0.isLetter || $0.isNumber || $0 == "-" || $0 == "_" }
        return folder().appendingPathComponent("\(safe).jpg")
    }

    public static func exists(for playlistID: String) -> Bool {
        FileManager.default.fileExists(atPath: url(for: playlistID).path)
    }

    public static func save(_ data: Data, for playlistID: String) -> Bool {
        do {
            try data.write(to: url(for: playlistID), options: .atomic)
            return true
        } catch {
            return false
        }
    }

    public static func delete(for playlistID: String) {
        try? FileManager.default.removeItem(at: url(for: playlistID))
    }
}

public struct PerOutputEQProfile: Codable, Equatable, Sendable {
    public var routeName: String
    public var presetName: String
    public var activeAutoEqName: String?
    public var preampDb: Float
    public var gainsDb: [Float]
    public var bassBoostDb: Float
    public var virtualizerMix: Float

    public init(routeName: String, from settings: EqualizerSettings) {
        self.routeName = routeName
        self.presetName = settings.presetName
        self.activeAutoEqName = settings.activeAutoEqName
        self.preampDb = settings.preampDb
        self.gainsDb = settings.gainsDb
        self.bassBoostDb = settings.bassBoostDb
        self.virtualizerMix = settings.virtualizerMix
    }

    public func applying(onto base: EqualizerSettings) -> EqualizerSettings {
        var next = base
        next.enabled = true
        next.presetName = presetName
        next.activeAutoEqName = activeAutoEqName
        next.preampDb = preampDb
        next.gainsDb = gainsDb
        next.bassBoostDb = bassBoostDb
        next.virtualizerMix = virtualizerMix
        return next
    }
}

public enum DetectedMusicLinkKind: Sendable, Equatable {
    case youtubeTrack(videoId: String)
    case youtubePlaylist(playlistId: String)
    case spotifyLink(url: String)
}

public struct DetectedMusicLink: Identifiable, Sendable, Equatable {
    public var id: String { rawURL }
    public let rawURL: String
    public let label: String
    public let kind: DetectedMusicLinkKind
}

public enum ClipboardLinkDetector {
    public static func detect(from raw: String?) -> DetectedMusicLink? {
        guard let trimmed = raw?.trimmingCharacters(in: .whitespacesAndNewlines),
              trimmed.count >= 12,
              trimmed.count <= 300,
              let url = URL(string: trimmed),
              let scheme = url.scheme?.lowercased(),
              scheme == "https" || scheme == "http" else { return nil }
        let host = (url.host ?? "").lowercased()
        let comps = URLComponents(url: url, resolvingAgainstBaseURL: false)

        if host.contains("youtube.com") || host.contains("youtu.be") {
            if let list = comps?.queryItems?.first(where: { $0.name == "list" })?.value, !list.isEmpty,
               (url.path.contains("/playlist") || comps?.queryItems?.first(where: { $0.name == "v" }) == nil) {
                return DetectedMusicLink(rawURL: trimmed, label: "YouTube Music Playlist", kind: .youtubePlaylist(playlistId: list))
            }
            if let vid = M3UCodec.extractYouTubeVideoId(from: trimmed) {
                return DetectedMusicLink(rawURL: trimmed, label: "YouTube Music Track", kind: .youtubeTrack(videoId: vid))
            }
        }
        if host.contains("open.spotify.com") && (url.path.contains("/track/") || url.path.contains("/playlist/") || url.path.contains("/album/")) {
            let label = url.path.contains("/playlist/") ? "Spotify Playlist" : (url.path.contains("/album/") ? "Spotify Album" : "Spotify Track")
            return DetectedMusicLink(rawURL: trimmed, label: label, kind: .spotifyLink(url: trimmed))
        }
        return nil
    }
}

public enum AddonPackageParser {
    public enum Result: Sendable {
        case addons([AddonConfig])
        case encryptedLWP(String)
        case invalid(String)
    }

    public static func parse(data: Data, fileExtension: String) -> Result {
        if fileExtension.lowercased() == "lwp" {
            return .encryptedLWP("Official encrypted .lwp (LWP2) packages are tied to the signed Android build's private key and cannot be decrypted on iOS. Paste the addon's HTTP URL or import a plaintext JSON config instead.")
        }
        guard let root = try? JSONSerialization.jsonObject(with: data) else {
            return .invalid("File is not valid JSON.")
        }
        if let arr = root as? [[String: Any]] {
            let parsed = arr.compactMap(parseOne)
            return parsed.isEmpty ? .invalid("No addon entries found in JSON array.") : .addons(parsed)
        }
        if let obj = root as? [String: Any] {
            if let nested = obj["addons"] as? [[String: Any]] {
                let parsed = nested.compactMap(parseOne)
                return parsed.isEmpty ? .invalid("No addon entries found.") : .addons(parsed)
            }
            if let single = parseOne(obj) {
                return .addons([single])
            }
            if (obj["encrypted"] as? Bool) == true {
                return .encryptedLWP("This JSON references an encrypted LWP2 package bound to the signed Android build. Paste the HTTP addon URL instead.")
            }
        }
        return .invalid("Expected JSON with url/baseUrl, name, and optional clientSecret.")
    }

    private static func parseOne(_ dict: [String: Any]) -> AddonConfig? {
        let rawURL = (dict["url"] as? String) ?? (dict["baseUrl"] as? String) ?? (dict["base_url"] as? String) ?? ""
        let norm = AddonClient.normalizeBase(rawURL)
        guard !norm.isEmpty else { return nil }
        let name = ((dict["name"] as? String) ?? (dict["id"] as? String) ?? "HTTP Addon").trimmingCharacters(in: .whitespacesAndNewlines)
        let secret = (dict["clientSecret"] as? String) ?? (dict["client_secret"] as? String) ?? (dict["secret"] as? String)
        return AddonConfig(
            name: name.isEmpty ? "HTTP Addon" : name,
            url: norm,
            enabled: (dict["enabled"] as? Bool) ?? true,
            clientSecret: (secret?.isEmpty == false ? secret : nil)
        )
    }
}
