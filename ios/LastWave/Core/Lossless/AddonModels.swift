import Foundation

/// User-configured HTTP Lossless Addon (compatible with LastWave / clashflac / HTTP addon protocol).
public struct AddonConfig: Identifiable, Codable, Equatable, Hashable, Sendable {
    public var id: String
    public var name: String
    public var url: String
    public var enabled: Bool
    public var clientSecret: String?

    public init(id: String = UUID().uuidString, name: String, url: String, enabled: Bool = true, clientSecret: String? = nil) {
        self.id = id
        self.name = name
        self.url = url
        self.enabled = enabled
        self.clientSecret = clientSecret
    }
}

public struct AddonSetting: Sendable, Equatable {
    public let key: String
    public let defaultValue: String?
    public let options: [String]
}

public struct AddonManifest: Sendable, Equatable {
    public let id: String
    public let name: String
    public let version: String
    public let resources: [String]
    public let settings: [AddonSetting]

    public var displayName: String { name.isEmpty ? id : name }
    public var isPlayable: Bool {
        resources.isEmpty || resources.contains { $0.caseInsensitiveCompare("search") == .orderedSame || $0.caseInsensitiveCompare("stream") == .orderedSame }
    }

    public static func parse(from data: Data) -> AddonManifest? {
        guard let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        let id = (obj["id"] as? String) ?? ""
        let name = (obj["name"] as? String) ?? ""
        let version = (obj["version"] as? String) ?? ""
        let resources = (obj["resources"] as? [String]) ?? []
        var settings: [AddonSetting] = []
        if let rawSettings = obj["settings"] as? [[String: Any]] {
            for s in rawSettings {
                guard let key = s["key"] as? String, !key.isEmpty else { continue }
                let def = AddonValueParser.queryString(s["default"])
                var opts: [String] = []
                if let rawOpts = s["options"] as? [Any] {
                    for o in rawOpts {
                        if let dict = o as? [String: Any], let v = AddonValueParser.queryString(dict["value"]) {
                            opts.append(v)
                        } else if let v = AddonValueParser.queryString(o) {
                            opts.append(v)
                        }
                    }
                }
                settings.append(AddonSetting(key: key, defaultValue: def, options: opts))
            }
        }
        return AddonManifest(id: id, name: name, version: version, resources: resources, settings: settings)
    }
}

public struct AddonTrack: Sendable, Equatable {
    public let id: String
    public let title: String
    public let artist: String
    public let album: String
    public let durationSeconds: Double
    public let format: String
    public let audioQuality: String
    public let bitDepth: Int?
    public let sampleRateHz: Double?
    public let isAtmos: Bool
    public let directStreamURL: String?

    public var isHiResFlagged: Bool {
        if let bitDepth, bitDepth > 16 { return true }
        let q = "\(audioQuality) \(format)".uppercased()
        return q.contains("HI_RES") || q.contains("HI-RES") || q.contains("HIRES") || q.contains("24-BIT") || q.contains("24BIT") || q.contains("24/")
    }

    public static func parseList(from data: Data) -> [AddonTrack] {
        guard let root = try? JSONSerialization.jsonObject(with: data) else { return [] }
        let arr: [[String: Any]]
        if let a = root as? [[String: Any]] {
            arr = a
        } else if let obj = root as? [String: Any] {
            arr = (obj["tracks"] as? [[String: Any]])
                ?? (obj["data"] as? [[String: Any]])
                ?? (obj["results"] as? [[String: Any]])
                ?? (obj["items"] as? [[String: Any]])
                ?? []
        } else {
            return []
        }
        return arr.compactMap { parse(dict: $0) }
    }

    public static func parse(dict: [String: Any]) -> AddonTrack? {
        let id = AddonValueParser.queryString(dict["id"]) ?? ""
        let title = (dict["title"] as? String)?.trimmingCharacters(in: .whitespaces) ?? ""
        guard !id.isEmpty, !title.isEmpty else { return nil }
        let artist: String
        if let s = dict["artist"] as? String {
            artist = s
        } else if let artists = dict["artists"] as? [[String: Any]] {
            artist = artists.compactMap { $0["name"] as? String }.joined(separator: ", ")
        } else {
            artist = ""
        }
        let album = (dict["album"] as? String) ?? ((dict["album"] as? [String: Any])?["title"] as? String) ?? ""
        let duration = AddonValueParser.double(dict["duration"]) ?? 0
        let format = (dict["format"] as? String) ?? ""
        let quality = (dict["audioQuality"] as? String) ?? (dict["audio_quality"] as? String) ?? (dict["quality"] as? String) ?? ""
        let modes = (dict["audioModes"] as? [String]) ?? []
        let modeStr = (dict["audioMode"] as? String) ?? ""
        let atmosFlag = (dict["atmos"] as? Bool) ?? false
        let combined = "\(quality) \(format) \(modeStr) \(modes.joined(separator: " "))".lowercased()
        let isAtmos = atmosFlag || combined.contains("atmos") || combined.contains("dolby") || combined.contains("eac3") || combined.contains("ec-3")
        let bitDepth = AddonValueParser.extractBitDepth(from: dict)
            ?? AddonValueParser.parseDepth(from: quality)
            ?? AddonValueParser.parseDepth(from: format)
        let sampleRate = AddonValueParser.extractSampleRate(from: dict)
            ?? AddonValueParser.parseRate(from: quality)
            ?? AddonValueParser.parseRate(from: format)
        let direct = (dict["streamURL"] as? String) ?? (dict["streamUrl"] as? String)
        return AddonTrack(
            id: id, title: title, artist: artist, album: album, durationSeconds: duration,
            format: format, audioQuality: quality, bitDepth: bitDepth, sampleRateHz: sampleRate,
            isAtmos: isAtmos, directStreamURL: (direct?.isEmpty == false ? direct : nil)
        )
    }
}

public struct AddonStream: Sendable, Equatable {
    public let directURLs: [String]
    public let dataURL: String?
    public let manifestXML: String?
    public let format: String
    public let codec: String
    public let quality: String
    public let bitDepth: Int?
    public let sampleRateHz: Double
    public let bitrate: Int?
    public let isAtmos: Bool
    public let encrypted: Bool

    public static func parse(from data: Data) -> AddonStream? {
        guard let rootObj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        let obj = (rootObj["stream"] as? [String: Any]) ?? (rootObj["data"] as? [String: Any]) ?? rootObj
        let urls = ["url", "directUrl", "streamUrl", "streamURL", "downloadUrl", "mediaUrl"].compactMap { key -> String? in
            guard let v = obj[key] as? String, !v.trimmingCharacters(in: .whitespaces).isEmpty else { return nil }
            return v.trimmingCharacters(in: .whitespaces)
        }
        let dataURL = (obj["dataUrl"] as? String).flatMap { $0.isEmpty ? nil : $0 }
        let manifestXML = (obj["manifestXml"] as? String).flatMap { $0.isEmpty ? nil : $0 }
        let format = (obj["format"] as? String) ?? "flac"
        let codec = (obj["codec"] as? String) ?? "flac"
        let quality = (obj["quality"] as? String) ?? (obj["audioQuality"] as? String) ?? (obj["audio_quality"] as? String) ?? ""
        let modes = (obj["audioModes"] as? [String]) ?? []
        let modeStr = (obj["audioMode"] as? String) ?? ""
        let atmosFlag = (obj["atmos"] as? Bool) ?? false
        let combined = "\(quality) \(format) \(codec) \(modeStr) \(modes.joined(separator: " "))".lowercased()
        let isAtmos = atmosFlag || combined.contains("atmos") || combined.contains("dolby") || combined.contains("eac3") || combined.contains("ec-3")
        let depth = AddonValueParser.extractBitDepth(from: obj)
            ?? AddonValueParser.extractBitDepth(from: rootObj)
            ?? AddonValueParser.parseDepth(from: quality)
            ?? AddonValueParser.parseDepth(from: format)
        let rate = AddonValueParser.extractSampleRate(from: obj)
            ?? AddonValueParser.extractSampleRate(from: rootObj)
            ?? AddonValueParser.parseRate(from: quality)
            ?? AddonValueParser.parseRate(from: format)
            ?? 44_100.0
        let bitrate = AddonValueParser.double(obj["bitrate"]).map { Int($0) }
        let encrypted = (obj["encrypted"] as? Bool) ?? false
        return AddonStream(
            directURLs: urls, dataURL: dataURL, manifestXML: manifestXML, format: format,
            codec: codec, quality: quality, bitDepth: depth, sampleRateHz: rate,
            bitrate: bitrate, isAtmos: isAtmos, encrypted: encrypted
        )
    }
}

public enum AddonHealth: Sendable, Equatable {
    case ok(String)
    case unreachable(String)
    case rejected(String)
}

public struct LosslessAudioStream: Sendable, Equatable {
    public let url: URL
    public let mimeType: String
    public let bitDepth: Int
    public let samplingRateKHz: Double
    public let formatId: Int
    public let bitrateKbps: Int?
    public let trackId: String
    public let durationSeconds: Int
    public let sourceName: String
    public let isHiRes: Bool
    public let isLossless: Bool

    public func toResolvedAudioStream(videoId: String?) -> ResolvedAudioStream {
        ResolvedAudioStream(
            url: url,
            mimeType: mimeType,
            codec: mimeType.contains("flac") ? "flac" : (mimeType.contains("mpeg") ? "mp3" : "aac"),
            bitrateKbps: bitrateKbps,
            bitDepth: bitDepth > 0 ? bitDepth : nil,
            samplingRateKHz: samplingRateKHz,
            durationMs: durationSeconds > 0 ? Int64(durationSeconds) * 1000 : nil,
            contentLength: nil,
            requestHeaders: ["User-Agent": "LastWave-iOS/5.2.1"],
            isLossless: isLossless,
            isHiRes: isHiRes,
            sourceName: sourceName,
            clientProfile: "ADDON:\(sourceName)",
            videoId: videoId,
            isHLS: mimeType.contains("mpegurl"),
            isLocalFile: false
        )
    }
}

enum AddonValueParser {
    private static let depthKeys = ["bitDepth", "bit_depth", "bitdepth", "bitType", "bit_type", "bitsPerSample", "bits_per_sample", "depth", "bits"]
    private static let rateKeys = ["clockRate", "clock_rate", "sampleRate", "sample_rate", "samplingRate", "sampling_rate", "audioSamplingRate", "rate"]
    private static let nestedKeys = ["metadata", "meta", "mediaMetadata", "media_metadata", "audio", "stream", "track", "data", "info", "streamInfo", "stream_info", "streamMetadata", "stream_metadata"]

    static func queryString(_ any: Any?) -> String? {
        if let s = any as? String {
            let t = s.trimmingCharacters(in: .whitespacesAndNewlines)
            return t.isEmpty ? nil : t
        }
        if let n = any as? NSNumber { return n.stringValue }
        return nil
    }

    static func double(_ any: Any?) -> Double? {
        if let d = any as? Double { return d }
        if let i = any as? Int { return Double(i) }
        if let n = any as? NSNumber { return n.doubleValue }
        if let s = any as? String { return Double(s.trimmingCharacters(in: .whitespaces)) }
        return nil
    }

    static func extractBitDepth(from dict: [String: Any], depth: Int = 0) -> Int? {
        guard depth <= 4 else { return nil }
        for k in depthKeys {
            if let v = dict[k] {
                if let i = v as? Int, (8...32).contains(i) { return i }
                if let d = double(v), (8...32).contains(Int(d)) { return Int(d) }
                if let s = v as? String, let p = parseDepth(from: s) { return p }
            }
        }
        for k in nestedKeys {
            if let sub = dict[k] as? [String: Any], let p = extractBitDepth(from: sub, depth: depth + 1) { return p }
        }
        return nil
    }

    static func extractSampleRate(from dict: [String: Any], depth: Int = 0) -> Double? {
        guard depth <= 4 else { return nil }
        for k in rateKeys {
            if let v = dict[k] {
                if let d = double(v), d > 0 { return d < 1000 ? d * 1000.0 : d }
                if let s = v as? String, let p = parseRate(from: s) { return p }
            }
        }
        for k in nestedKeys {
            if let sub = dict[k] as? [String: Any], let p = extractSampleRate(from: sub, depth: depth + 1) { return p }
        }
        return nil
    }

    static func parseDepth(from raw: String?) -> Int? {
        guard let raw, !raw.isEmpty else { return nil }
        let u = raw.uppercased()
        if u.contains("24-BIT") || u.contains("24BIT") || u.contains("24 BIT") || u.contains("24_BIT") || u.contains("24/") { return 24 }
        if u.contains("32-BIT") || u.contains("32BIT") || u.contains("32/") { return 32 }
        if u.contains("16-BIT") || u.contains("16BIT") || u.contains("16 BIT") || u.contains("16_BIT") || u.contains("16/") { return 16 }
        if u.contains("HI_RES") || u.contains("HI-RES") || u.contains("HIRES") || u.contains("ULTRA_HD") { return 24 }
        if u.contains("LOSSLESS") || u.contains("CD") || u == "FLAC" { return 16 }
        return nil
    }

    static func parseRate(from raw: String?) -> Double? {
        guard let raw, !raw.isEmpty else { return nil }
        if let rx = try? NSRegularExpression(pattern: #"\b(44\.1|48|88\.2|96|176\.4|192|384)\s*k(?:hz)?\b"#, options: [.caseInsensitive]),
           let m = rx.firstMatch(in: raw, range: NSRange(raw.startIndex..., in: raw)),
           let r = Range(m.range(at: 1), in: raw), let khz = Double(raw[r]) {
            return khz * 1000.0
        }
        if let rx = try? NSRegularExpression(pattern: #"\b(44100|48000|88200|96000|176400|192000|352800|384000)\b"#),
           let m = rx.firstMatch(in: raw, range: NSRange(raw.startIndex..., in: raw)),
           let r = Range(m.range(at: 1), in: raw), let hz = Double(raw[r]) {
            return hz
        }
        let u = raw.uppercased()
        if u.contains("LOSSLESS") || u == "FLAC" || u.contains("CD") { return 44_100.0 }
        return nil
    }
}
