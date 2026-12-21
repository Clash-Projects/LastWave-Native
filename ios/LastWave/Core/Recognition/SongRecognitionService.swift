import AVFoundation
import Foundation

public struct RecognizedSong: Sendable, Equatable, Identifiable {
    public var id: String { "\(artist)|\(title)" }
    public let title: String
    public let artist: String
    public let album: String?
    public let coverURL: String?
    public let shazamURL: String?
}

public enum RecognitionError: Error, LocalizedError, Sendable {
    case permissionDenied
    case audioCaptureFailed
    case noMatch
    case rateLimited
    case serverError(Int)

    public var errorDescription: String? {
        switch self {
        case .permissionDenied: return "Microphone access denied. Enable it in Settings."
        case .audioCaptureFailed: return "Could not record audio snippet."
        case .noMatch: return "No matching song found. Try holding closer to the speaker."
        case .rateLimited: return "Too many requests. Please wait a moment and try again."
        case .serverError(let code): return "Recognition server returned HTTP \(code)."
        }
    }
}

/// 100% free-developer-account-safe song recognition (zero ShazamKit entitlement!).
/// Exact 1:1 port of Android's AudioSignature.kt + SpectralFft.kt + RecognitionClient.kt:
/// captures ~4.5s via AVAudioEngine mic, builds spectral-peak fingerprint + IEEE CRC-32,
/// and queries the recognition endpoint directly over HTTPS.
public enum AudioSignatureEncoder {
    public static let sampleRate = 16_000
    private static let frameSize = 2048
    private static let hop = 128
    private static let bins = frameSize / 2 + 1
    private static let history = 256
    private static let peakLag = 46
    private static let envelopeLag = 49
    private static let minPower = 1.0 / 64.0
    private static let powerScale = 1.0 / Double(1 << 17)
    private static let smoothingFrames = [-1, -3, -6]
    private static let sameFrameNeighbours = [-10, -7, -4, -3, 1, 2, 5, 8]
    private static let otherFrameOffsets = [-53, -45, 165, 172, 179, 186, 193, 200, 214, 221, 228, 235, 242, 249]
    private static let lowestHz = 250.0
    private static let bandEdgesHz: [Double] = [520.0, 1450.0, 3500.0, 5500.0]
    private static let magicFile: UInt32 = 0xCAFE2580
    private static let magicSection: UInt32 = 0x94119C00
    private static let magicBody: UInt32 = 0x40000000
    private static let bandTag: UInt32 = 0x60030040
    private static let rateId: UInt32 = 3

    private static let hann: [Double] = {
        let denom: Double = Double(frameSize + 1)
        let twoPi: Double = 2.0 * Double.pi
        var table = [Double](repeating: 0.0, count: frameSize)
        for i in 0..<frameSize {
            let angle: Double = twoPi * Double(i + 1) / denom
            table[i] = 0.5 * (1.0 - cos(angle))
        }
        return table
    }()
    private static let crcTable: [UInt32] = {
        var table = [UInt32](repeating: 0, count: 256)
        for i in 0..<256 {
            var c: UInt32 = UInt32(i)
            for _ in 0..<8 {
                if (c & 1) != 0 {
                    c = 0xEDB88320 ^ (c >> 1)
                } else {
                    c = c >> 1
                }
            }
            table[i] = c
        }
        return table
    }()

    private struct Peak { let frame: Int; let magnitude: Int; let bin: Int }

    public static func toDataURI(pcm: [Int16]) -> String {
        "data:audio/vnd.shazam.sig;base64," + encode(pcm: pcm).base64EncodedString()
    }

    public static func encode(pcm: [Int16]) -> Data {
        guard pcm.count >= frameSize else { return Data() }
        var bands = Array(repeating: [Peak](), count: bandEdgesHz.count)
        let fft = Radix2FFT(size: frameSize)
        var spectra = Array(repeating: [Double](repeating: 0, count: bins), count: history)
        var envelopes = Array(repeating: [Double](repeating: 0, count: bins), count: history)
        var frame = [Double](repeating: 0, count: frameSize)
        var power = [Double](repeating: 0, count: bins)
        var env = [Double](repeating: 0, count: bins)

        var written = 0
        var end = hop
        while end <= pcm.count {
            let begin = end - frameSize
            for i in 0..<frameSize {
                let src = begin + i
                frame[i] = src >= 0 ? Double(pcm[src]) * hann[i] : 0.0
            }
            fft.powerSpectrum(frame: frame, out: &power)
            let wSlot = written % history
            for k in 0..<bins {
                spectra[wSlot][k] = max(power[k] * powerScale, 1e-10)
                env[k] = spectra[wSlot][k]
            }
            for k in 0..<(bins - 2) {
                env[k] = max(env[k], max(env[k + 1], env[k + 2]))
            }
            for k in 0..<bins {
                var running = env[k]
                for back in smoothingFrames {
                    let slot = ((written + back) % history + history) % history
                    if envelopes[slot][k] > running { running = envelopes[slot][k] }
                    envelopes[slot][k] = running
                }
            }
            envelopes[wSlot] = env
            written += 1

            if written > peakLag {
                let specSlot = ((written - peakLag) % history + history) % history
                let envSlot = ((written - envelopeLag) % history + history) % history
                let frameNumber = written - peakLag
                for bin in 10..<(bins - 8) {
                    let pwr = spectra[specSlot][bin]
                    if pwr < minPower || pwr < envelopes[envSlot][bin] { continue }
                    var ceiling = 0.0
                    for n in sameFrameNeighbours {
                        let v = envelopes[envSlot][bin + n]
                        if v > ceiling { ceiling = v }
                    }
                    if pwr <= ceiling { continue }
                    for n in otherFrameOffsets {
                        let slot = ((written + n) % history + history) % history
                        let v = envelopes[slot][bin - 1]
                        if v > ceiling { ceiling = v }
                    }
                    if pwr <= ceiling { continue }
                    let below = logLevel(spectra[specSlot][bin - 1])
                    let above = logLevel(spectra[specSlot][bin + 1])
                    let level = logLevel(pwr)
                    let curve = level * 2.0 - below - above
                    if curve <= 0 { continue }
                    let refined = Double(bin) * 64.0 + (above - below) * 32.0 / curve
                    let hz = refined * (Double(sampleRate) / 2.0 / Double(frameSize / 2) / 64.0)
                    if hz < lowestHz || hz > bandEdgesHz.last! { continue }
                    let bandIdx = bandEdgesHz.firstIndex { hz < $0 } ?? (bandEdgesHz.count - 1)
                    bands[bandIdx].append(Peak(frame: frameNumber, magnitude: Int(level), bin: Int(refined)))
                }
            }
            end += hop
        }
        return serialize(bands: bands, sampleCount: (pcm.count / hop) * hop)
    }

    private static func logLevel(_ p: Double) -> Double {
        log(max(minPower, p)) * 1477.3 + 6144.0
    }

    private static func serialize(bands: [[Peak]], sampleCount: Int) -> Data {
        var body = Data()
        for (idx, peaks) in bands.enumerated() where !peaks.isEmpty {
            var enc = Data()
            var prev = 0
            for p in peaks {
                if p.frame - prev >= 255 {
                    enc.append(0xFF)
                    appendLE32(&enc, UInt32(bitPattern: Int32(p.frame)))
                    prev = p.frame
                }
                enc.append(UInt8(truncatingIfNeeded: p.frame - prev))
                appendLE16(&enc, UInt16(truncatingIfNeeded: p.magnitude))
                appendLE16(&enc, UInt16(truncatingIfNeeded: p.bin))
                prev = p.frame
            }
            appendLE32(&body, bandTag + UInt32(idx))
            appendLE32(&body, UInt32(enc.count))
            body.append(enc)
            let pad = (4 - (enc.count % 4)) % 4
            if pad > 0 { body.append(Data(repeating: 0, count: pad)) }
        }

        var out = Data()
        appendLE32(&out, magicFile)
        appendLE32(&out, 0) // CRC-32 placeholder
        appendLE32(&out, UInt32(body.count + 8))
        appendLE32(&out, magicSection)
        appendLE32(&out, 0); appendLE32(&out, 0); appendLE32(&out, 0)
        appendLE32(&out, rateId << 27)
        appendLE32(&out, 0); appendLE32(&out, 0)
        appendLE32(&out, UInt32(Int(Double(sampleCount) + Double(sampleRate) * 0.24)))
        appendLE32(&out, (15 << 19) + 0x40000)
        appendLE32(&out, magicBody)
        appendLE32(&out, UInt32(body.count + 8))
        out.append(body)

        var crc: UInt32 = 0xFFFFFFFF
        for byte in out.dropFirst(8) {
            crc = crcTable[Int((crc ^ UInt32(byte)) & 0xFF)] ^ (crc >> 8)
        }
        let finalCRC = crc ^ 0xFFFFFFFF
        out[4] = UInt8(finalCRC & 0xFF)
        out[5] = UInt8((finalCRC >> 8) & 0xFF)
        out[6] = UInt8((finalCRC >> 16) & 0xFF)
        out[7] = UInt8((finalCRC >> 24) & 0xFF)
        return out
    }

    private static func appendLE32(_ d: inout Data, _ v: UInt32) {
        d.append(contentsOf: [UInt8(v & 0xFF), UInt8((v >> 8) & 0xFF), UInt8((v >> 16) & 0xFF), UInt8((v >> 24) & 0xFF)])
    }
    private static func appendLE16(_ d: inout Data, _ v: UInt16) {
        d.append(contentsOf: [UInt8(v & 0xFF), UInt8((v >> 8) & 0xFF)])
    }
}

private final class Radix2FFT {
    let size: Int
    let cosT: [Double]
    let sinT: [Double]
    let rev: [Int]
    var re: [Double]
    var im: [Double]

    init(size: Int) {
        self.size = size
        self.cosT = (0..<(size / 2)).map { cos(-2.0 * .pi * Double($0) / Double(size)) }
        self.sinT = (0..<(size / 2)).map { sin(-2.0 * .pi * Double($0) / Double(size)) }
        let bits = size.trailingZeroBitCount
        self.rev = (0..<size).map { x -> Int in
            var v = x; var r = 0
            for _ in 0..<bits { r = (r << 1) | (v & 1); v >>= 1 }
            return r
        }
        self.re = [Double](repeating: 0, count: size)
        self.im = [Double](repeating: 0, count: size)
    }

    func powerSpectrum(frame: [Double], out: inout [Double]) {
        for i in 0..<size { re[rev[i]] = frame[i]; im[rev[i]] = 0 }
        var span = 1
        while span < size {
            let stride = size / (span * 2)
            var start = 0
            while start < size {
                for k in 0..<span {
                    let wr = cosT[k * stride]; let wi = sinT[k * stride]
                    let a = start + k; let b = a + span
                    let tr = re[b] * wr - im[b] * wi
                    let ti = re[b] * wi + im[b] * wr
                    re[b] = re[a] - tr; im[b] = im[a] - ti
                    re[a] += tr; im[a] += ti
                }
                start += span * 2
            }
            span *= 2
        }
        for k in 0...(size / 2) { out[k] = re[k] * re[k] + im[k] * im[k] }
    }
}

public actor SongRecognitionService {
    public static let shared = SongRecognitionService()
    private static let endpoint = "https://amp.shazam.com/discovery/v5/en/US/android/-/tag"
    private static let userAgent = "Dalvik/2.1.0 (Linux; U; Android 6.0.1; SM-G920F Build/MMB29K)"

    public func listenAndRecognize(durationSeconds: TimeInterval = 4.5) async throws -> RecognizedSong {
        let granted = await AVAudioApplication.requestRecordPermission()
        guard granted else { throw RecognitionError.permissionDenied }

        let pcm = try await Self.capture16kMonoPCM(durationSeconds: durationSeconds)
        guard pcm.count >= 4096 else { throw RecognitionError.audioCaptureFailed }

        let sampleMs = Int64((Double(pcm.count) / Double(AudioSignatureEncoder.sampleRate)) * 1000.0)
        let uri = AudioSignatureEncoder.toDataURI(pcm: pcm)
        return try await recognize(signatureURI: uri, sampleMs: sampleMs)
    }

    public func recognize(signatureURI: String, sampleMs: Int64) async throws -> RecognizedSong {
        let now = Int64(Date().timeIntervalSince1970)
        let bodyDict: [String: Any] = [
            "geolocation": ["altitude": 300.0, "latitude": 45.0, "longitude": 2.0],
            "signature": ["samplems": sampleMs, "timestamp": now, "uri": signatureURI],
            "timestamp": now,
            "timezone": TimeZone.current.identifier,
        ]
        guard let body = try? JSONSerialization.data(withJSONObject: bodyDict),
              var comps = URLComponents(string: "\(Self.endpoint)/\(UUID().uuidString.uppercased())/\(UUID().uuidString.lowercased())") else {
            throw RecognitionError.audioCaptureFailed
        }
        comps.queryItems = [
            URLQueryItem(name: "sync", value: "true"),
            URLQueryItem(name: "webv3", value: "true"),
            URLQueryItem(name: "sampling", value: "true"),
            URLQueryItem(name: "connected", value: ""),
            URLQueryItem(name: "shazamapiversion", value: "v3"),
            URLQueryItem(name: "sharehub", value: "true"),
            URLQueryItem(name: "video", value: "v3"),
        ]
        guard let url = comps.url else { throw RecognitionError.audioCaptureFailed }
        let (code, text) = try await HTTPClient.shared.string(
            url: url,
            method: "POST",
            headers: ["User-Agent": Self.userAgent, "Content-Language": "en_US", "Content-Type": "application/json"],
            body: body,
            allowErrorStatus: true
        )
        if code == 429 { throw RecognitionError.rateLimited }
        if code == 404 { throw RecognitionError.noMatch }
        guard (200...299).contains(code) else { throw RecognitionError.serverError(code) }
        guard let data = text.data(using: .utf8),
              let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let track = root["track"] as? [String: Any],
              let title = track["title"] as? String, !title.isEmpty else {
            throw RecognitionError.noMatch
        }
        let artist = (track["subtitle"] as? String) ?? ""
        let images = track["images"] as? [String: Any]
        let cover = (images?["coverarthq"] as? String) ?? (images?["coverart"] as? String)
        let sections = (track["sections"] as? [[String: Any]]) ?? []
        let album = sections.first { ($0["type"] as? String) == "SONG" }
            .flatMap { $0["metadata"] as? [[String: Any]] }?
            .first { ($0["title"] as? String) == "Album" }?["text"] as? String
        return RecognizedSong(title: title, artist: artist, album: album, coverURL: cover, shazamURL: track["url"] as? String)
    }

    private static func capture16kMonoPCM(durationSeconds: TimeInterval) async throws -> [Int16] {
        let session = AVAudioSession.sharedInstance()
        try session.setCategory(.playAndRecord, mode: .measurement, options: [.defaultToSpeaker, .allowBluetoothA2DP])
        try session.setActive(true)
        defer {
            try? session.setCategory(.playback, mode: .default, options: [.allowAirPlay, .allowBluetoothA2DP])
            try? session.setActive(true)
        }

        final class Collector: @unchecked Sendable {
            private let lock = NSLock()
            var samples: [Float] = []
            var srcRate: Double = 48_000
            func append(_ floats: [Float], rate: Double) {
                lock.withLock {
                    srcRate = rate
                    samples.append(contentsOf: floats)
                }
            }
            func snapshot() -> ([Float], Double) { lock.withLock { (samples, srcRate) } }
        }

        let engine = AVAudioEngine()
        let input = engine.inputNode
        let format = input.outputFormat(forBus: 0)
        guard format.sampleRate > 0 else { throw RecognitionError.audioCaptureFailed }
        let collector = Collector()
        input.installTap(onBus: 0, bufferSize: 2048, format: format) { buffer, _ in
            guard let ch = buffer.floatChannelData?[0], buffer.frameLength > 0 else { return }
            collector.append(Array(UnsafeBufferPointer(start: ch, count: Int(buffer.frameLength))), rate: buffer.format.sampleRate)
        }
        try engine.start()
        try? await Task.sleep(for: .milliseconds(Int(durationSeconds * 1000)))
        input.removeTap(onBus: 0)
        engine.stop()

        let (raw, srcRate) = collector.snapshot()
        guard !raw.isEmpty else { throw RecognitionError.audioCaptureFailed }
        let targetRate = Double(AudioSignatureEncoder.sampleRate)
        let ratio = srcRate / targetRate
        let outCount = Int(Double(raw.count) / ratio)
        var out = [Int16](repeating: 0, count: max(0, outCount))
        for i in 0..<out.count {
            let pos = Double(i) * ratio
            let idx = min(raw.count - 1, Int(pos))
            let scaled = max(-1.0, min(1.0, raw[idx])) * 32767.0
            out[i] = Int16(scaled)
        }
        return out
    }
}
