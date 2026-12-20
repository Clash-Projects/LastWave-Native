import Foundation

public enum EqualizerConstants {
    /// Exact 15 ISO 2/3-octave center frequencies (Hz) from EqualizerPreferences.kt.
    public static let bandFrequenciesHz: [Double] = [
        25, 40, 63, 100, 160, 250, 400, 630, 1000, 1600, 2500, 4000, 6300, 10000, 16000
    ]
    public static let maxGainDb: Float = 12.0
    public static let maxUserPresets = 20
    public static let maxPresetNameLength = 30
    public static let customName = "Custom"

    public static func bandLabel(_ hz: Double) -> String {
        let i = Int(hz.rounded())
        if i < 1000 { return "\(i)" }
        if i % 1000 == 0 { return "\(i / 1000)K" }
        return String(format: "%.1fK", hz / 1000.0)
    }
}

public struct EqPreset: Identifiable, Codable, Equatable, Hashable, Sendable {
    public var id: String { name }
    public let name: String
    public let gainsDb: [Float]

    public init(name: String, gainsDb: [Float]) {
        self.name = name
        self.gainsDb = gainsDb
    }

    private static let refFreqs: [Double] = [31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000]

    private static func referenceCurve(name: String, gains: [Float]) -> EqPreset {
        let mapped = EqualizerConstants.bandFrequenciesHz.map { hz -> Float in
            if hz <= refFreqs.first! { return gains.first! }
            if hz >= refFreqs.last! { return gains.last! }
            guard let upper = refFreqs.firstIndex(where: { $0 >= hz }) else { return 0 }
            let lower = upper - 1
            let frac = log(hz / refFreqs[lower]) / log(refFreqs[upper] / refFreqs[lower])
            return Float(Double(gains[lower]) + Double(gains[upper] - gains[lower]) * frac)
        }
        return EqPreset(name: name, gainsDb: mapped)
    }

    public static let flat = EqPreset(name: "Default", gainsDb: Array(repeating: 0, count: 15))
    public static let studioMaster = EqPreset(name: "Studio Master", gainsDb: [2.6, 2.8, 2.2, 0.6, -1.8, -2.6, -1.2, 0.0, 1.2, 2.4, 3.6, 4.0, 4.2, 4.5, 4.8])
    public static let subBass = referenceCurve(name: "Sub Bass", gains: [9.4, 8.5, 4.5, 1.5, 0, 0, 0, 0, 0, 0])
    public static let bassHeavy = referenceCurve(name: "Bass Heavy", gains: [7, 6, 5, 3, 1, 0, -1, -1, 0, 0])
    public static let hardstyle = referenceCurve(name: "Hardstyle", gains: [6.6, 12, 0.6, -12, 0.3, 6.5, -1.1, -4.5, -7.7, -10])

    public static let builtIn: [EqPreset] = [
        flat,
        studioMaster,
        subBass,
        bassHeavy,
        hardstyle,
        EqPreset(name: "Acoustic", gainsDb: [3.0, 2.5, 2.0, 1.5, 0.5, 1.0, 1.5, 2.0, 2.0, 1.5, 1.0, 1.0, 1.0, 1.5, 1.5]),
        EqPreset(name: "Vocal Clarity", gainsDb: [-1.5, -1.0, -0.5, 0, 0.5, 1.0, 2.0, 3.0, 3.5, 3.0, 2.5, 2.0, 1.5, 1.5, 1.0]),
        EqPreset(name: "Classical", gainsDb: [3.0, 2.5, 2.0, 1.5, 0.5, 0, 0, 0, 0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 3.0]),
        EqPreset(name: "Jazz", gainsDb: [2.5, 2.0, 1.5, 1.0, 0, -0.5, 0, 0.5, 1.0, 1.5, 2.0, 2.0, 2.5, 2.5, 2.5]),
        EqPreset(name: "Rock", gainsDb: [4.0, 3.5, 3.0, 1.5, 0, -1.0, -1.0, -0.5, 0.5, 1.5, 2.5, 3.0, 3.5, 4.0, 4.0]),
        EqPreset(name: "Pop", gainsDb: [-1.0, -0.5, 0.0, 1.0, 1.5, 2.0, 2.0, 1.5, 1.0, 0.5, 0.5, 1.0, 1.5, 2.0, 2.5]),
        EqPreset(name: "Treble Air", gainsDb: [0, 0, 0, -0.5, -0.5, -0.5, 0, 0.5, 1.0, 1.5, 2.0, 3.0, 3.5, 4.5, 5.0]),
        EqPreset(name: "Deep Bass Clean", gainsDb: [5.0, 4.5, 3.5, 2.5, 1.0, 0, -0.5, -0.5, 0, 0, 0, 0, 0.5, 0.5, 0.5]),
        EqPreset(name: "Electronic", gainsDb: [4.5, 4.0, 3.0, 2.0, 0.5, -0.5, 0, 1.0, 2.0, 2.5, 2.5, 2.5, 3.0, 3.5, 4.0]),
        EqPreset(name: "R&B", gainsDb: [5.0, 4.5, 3.5, 2.0, 1.0, -0.5, -1.0, -0.5, 0.5, 1.5, 2.0, 2.5, 3.0, 3.0, 3.0]),
    ]
}

public enum PeqFilterType: Int, Codable, CaseIterable, Sendable {
    case peaking = 0
    case lowShelf = 1
    case highShelf = 2
    case lowPass = 3
    case highPass = 4

    public var code: String {
        switch self {
        case .peaking: return "PK"
        case .lowShelf: return "LSC"
        case .highShelf: return "HSC"
        case .lowPass: return "LPQ"
        case .highPass: return "HPQ"
        }
    }

    public var hasGain: Bool { self != .lowPass && self != .highPass }

    public static func fromCode(_ raw: String) -> PeqFilterType? {
        switch raw.uppercased() {
        case "PK", "PEQ", "PEAK", "PEAKING": return .peaking
        case "LSC", "LS", "LSQ", "LOWSHELF": return .lowShelf
        case "HSC", "HS", "HSQ", "HIGHSHELF": return .highShelf
        case "LP", "LPQ", "LOWPASS": return .lowPass
        case "HP", "HPQ", "HIGHPASS": return .highPass
        default: return nil
        }
    }
}

public struct PeqFilter: Identifiable, Codable, Equatable, Hashable, Sendable {
    public var id: String
    public var type: PeqFilterType
    public var frequencyHz: Double
    public var gainDb: Double
    public var q: Double
    public var enabled: Bool

    public init(id: String = UUID().uuidString, type: PeqFilterType = .peaking, frequencyHz: Double = 1000, gainDb: Double = 0, q: Double = 0.7071, enabled: Bool = true) {
        self.id = id; self.type = type; self.frequencyHz = frequencyHz; self.gainDb = gainDb; self.q = q; self.enabled = enabled
    }
}

public struct PeqSettings: Codable, Equatable, Sendable {
    public var preampDb: Double
    public var filters: [PeqFilter]
    public static let maxFilters = 20

    public init(preampDb: Double = 0, filters: [PeqFilter] = []) {
        self.preampDb = preampDb; self.filters = filters
    }
}

/// Output preset trims for Studio Master Clarity, ported 1:1 from ClarityPresets.kt.
public struct ClarityPreset: Identifiable, Sendable, Equatable {
    public var id: Int { index }
    public let index: Int
    public let key: String
    public let displayName: String
    public let description: String
    /// Stage order 0..7: sub-HPF, bass(72Hz), low-mid(280Hz), boxiness(750Hz), presence(3.4kHz), air(10.5kHz), mono-bass, exciter.
    public let trimsDb: [Float]

    public static let reference = ClarityPreset(index: 0, key: "reference", displayName: "Reference", description: "Unmodified Studio Master curve.", trimsDb: [0, 0, 0, 0, 0, 0, 0, 0])
    public static let speaker = ClarityPreset(index: 1, key: "speaker", displayName: "Speaker", description: "Gentler 72 Hz (-1.5 dB) and air (-0.5 dB) for small drivers.", trimsDb: [0, -1.5, 0, 0, 0, -0.5, 0, 0])
    public static let headphone = ClarityPreset(index: 2, key: "headphone", displayName: "Headphone", description: "Lighter bass (-0.5 dB) and softer presence (-1.0 dB).", trimsDb: [0, -0.5, 0, 0, -1.0, 0, 0, 0])
    public static let dac = ClarityPreset(index: 3, key: "dac", displayName: "DAC", description: "Calmer air (-1.5 dB) and exciter (-1.0 dB) for revealing chains.", trimsDb: [0, 0, 0, 0, 0, -1.5, 0, -1.0])
    public static let all: [ClarityPreset] = [reference, speaker, headphone, dac]

    public static func fromIndex(_ idx: Int) -> ClarityPreset {
        all.first { $0.index == idx } ?? reference
    }
}

public struct EqualizerSettings: Codable, Equatable, Sendable {
    public var enabled: Bool
    public var presetName: String
    public var gainsDb: [Float]
    public var preampDb: Float
    public var userPresets: [EqPreset]
    public var activeAutoEqName: String?
    public var peqFilters: [PeqFilter]
    public var bassBoostDb: Float
    public var virtualizerMix: Float
    public var studioMasterClarityEnabled: Bool
    public var clarityPresetIndex: Int

    public init(
        enabled: Bool = false,
        presetName: String = EqPreset.flat.name,
        gainsDb: [Float] = EqPreset.flat.gainsDb,
        preampDb: Float = 0,
        userPresets: [EqPreset] = [],
        activeAutoEqName: String? = nil,
        peqFilters: [PeqFilter] = [],
        bassBoostDb: Float = 0,
        virtualizerMix: Float = 0,
        studioMasterClarityEnabled: Bool = false,
        clarityPresetIndex: Int = ClarityPreset.reference.index
    ) {
        self.enabled = enabled; self.presetName = presetName
        self.gainsDb = gainsDb.count == 15 ? gainsDb : EqPreset.flat.gainsDb
        self.preampDb = preampDb; self.userPresets = userPresets
        self.activeAutoEqName = activeAutoEqName; self.peqFilters = peqFilters
        self.bassBoostDb = max(0, min(12, bassBoostDb))
        self.virtualizerMix = max(0, min(100, virtualizerMix))
        self.studioMasterClarityEnabled = studioMasterClarityEnabled
        self.clarityPresetIndex = max(0, min(ClarityPreset.all.count - 1, clarityPresetIndex))
    }

    private enum CodingKeys: String, CodingKey {
        case enabled, presetName, gainsDb, preampDb, userPresets, activeAutoEqName, peqFilters
        case bassBoostDb, virtualizerMix, studioMasterClarityEnabled, clarityPresetIndex
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.enabled = try c.decodeIfPresent(Bool.self, forKey: .enabled) ?? false
        self.presetName = try c.decodeIfPresent(String.self, forKey: .presetName) ?? EqPreset.flat.name
        let g = try c.decodeIfPresent([Float].self, forKey: .gainsDb) ?? EqPreset.flat.gainsDb
        self.gainsDb = g.count == 15 ? g : EqPreset.flat.gainsDb
        self.preampDb = try c.decodeIfPresent(Float.self, forKey: .preampDb) ?? 0
        self.userPresets = try c.decodeIfPresent([EqPreset].self, forKey: .userPresets) ?? []
        self.activeAutoEqName = try c.decodeIfPresent(String.self, forKey: .activeAutoEqName)
        self.peqFilters = try c.decodeIfPresent([PeqFilter].self, forKey: .peqFilters) ?? []
        self.bassBoostDb = max(0, min(12, try c.decodeIfPresent(Float.self, forKey: .bassBoostDb) ?? 0))
        self.virtualizerMix = max(0, min(100, try c.decodeIfPresent(Float.self, forKey: .virtualizerMix) ?? 0))
        self.studioMasterClarityEnabled = try c.decodeIfPresent(Bool.self, forKey: .studioMasterClarityEnabled) ?? false
        self.clarityPresetIndex = max(0, min(ClarityPreset.all.count - 1, try c.decodeIfPresent(Int.self, forKey: .clarityPresetIndex) ?? 0))
    }
}

public enum PeqMath {
    public static let defaultSampleRate = 48_000.0
    public static let logGrid: [Double] = (0..<121).map { 20.0 * pow(2.0, Double($0) / 12.0) }

    /// Exact RBJ biquad magnitude math ported from PeqModel.kt.
    public static func filterDb(_ filter: PeqFilter, frequency: Double, sampleRate: Double = defaultSampleRate) -> Double {
        guard filter.enabled else { return 0 }
        if filter.type.hasGain && abs(filter.gainDb) < 0.001 { return 0 }
        if filter.frequencyHz >= sampleRate * 0.49 { return 0 }
        let c = coefficients(filter, sampleRate: sampleRate)
        let w = 2.0 * .pi * min(max(frequency, 1.0), sampleRate * 0.49) / sampleRate
        let c1 = cos(w), s1 = sin(w), c2 = cos(2 * w), s2 = sin(2 * w)
        let nr = c.0 + c.1 * c1 + c.2 * c2
        let ni = -c.1 * s1 - c.2 * s2
        let dr = 1.0 + c.3 * c1 + c.4 * c2
        let di = -c.3 * s1 - c.4 * s2
        let mag = sqrt((nr * nr + ni * ni) / max(dr * dr + di * di, 1e-24))
        return 20.0 * log10(max(mag, 1e-12))
    }

    public static func responseDb(settings: PeqSettings, frequency: Double, sampleRate: Double = defaultSampleRate) -> Double {
        settings.preampDb + settings.filters.reduce(0) { $0 + filterDb($1, frequency: frequency, sampleRate: sampleRate) }
    }

    public static func autoPreampDb(filters: [PeqFilter]) -> Double {
        let maxBoost = logGrid.map { f in filters.reduce(0) { $0 + filterDb($1, frequency: f) } }.max() ?? 0
        guard maxBoost > 0 else { return 0 }
        return -(ceil(maxBoost * 10.0) / 10.0)
    }

    /// Maps arbitrary AutoEQ parametric filters onto LastWave's 15-band ISO graphic curve.
    public static func fitTo15Bands(_ settings: PeqSettings) -> [Float] {
        EqualizerConstants.bandFrequenciesHz.map { hz in
            let db = settings.filters.reduce(0) { $0 + filterDb($1, frequency: hz) }
            return Float(min(Double(EqualizerConstants.maxGainDb), max(Double(-EqualizerConstants.maxGainDb), db)))
        }
    }

    private static func coefficients(_ filter: PeqFilter, sampleRate: Double) -> (Double, Double, Double, Double, Double) {
        let f = min(max(filter.frequencyHz, 10.0), sampleRate * 0.49)
        let w = 2.0 * .pi * f / sampleRate
        let cs = cos(w)
        let alpha = sin(w) / (2.0 * max(filter.q, 0.05))
        let a = pow(10.0, filter.gainDb / 40.0)
        let b0, b1, b2, a0, a1, a2: Double
        switch filter.type {
        case .lowShelf:
            let k = 2 * sqrt(a) * alpha
            b0 = a * ((a + 1) - (a - 1) * cs + k); b1 = 2 * a * ((a - 1) - (a + 1) * cs); b2 = a * ((a + 1) - (a - 1) * cs - k)
            a0 = (a + 1) + (a - 1) * cs + k; a1 = -2 * ((a - 1) + (a + 1) * cs); a2 = (a + 1) + (a - 1) * cs - k
        case .highShelf:
            let k = 2 * sqrt(a) * alpha
            b0 = a * ((a + 1) + (a - 1) * cs + k); b1 = -2 * a * ((a - 1) + (a + 1) * cs); b2 = a * ((a + 1) + (a - 1) * cs - k)
            a0 = (a + 1) - (a - 1) * cs + k; a1 = 2 * ((a - 1) - (a + 1) * cs); a2 = (a + 1) - (a - 1) * cs - k
        case .lowPass:
            b0 = (1 - cs) / 2; b1 = 1 - cs; b2 = (1 - cs) / 2; a0 = 1 + alpha; a1 = -2 * cs; a2 = 1 - alpha
        case .highPass:
            b0 = (1 + cs) / 2; b1 = -(1 + cs); b2 = (1 + cs) / 2; a0 = 1 + alpha; a1 = -2 * cs; a2 = 1 - alpha
        case .peaking:
            b0 = 1 + alpha * a; b1 = -2 * cs; b2 = 1 - alpha * a; a0 = 1 + alpha / a; a1 = -2 * cs; a2 = 1 - alpha / a
        }
        return (b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
    }

    public static func parseParametricEqText(_ text: String) -> PeqSettings? {
        let preampRx = try? NSRegularExpression(pattern: #"^\s*Preamp:\s*([-+]?\d+(?:\.\d+)?)\s*dB"#, options: [.caseInsensitive])
        let filterRx = try? NSRegularExpression(pattern: #"^\s*Filter\s*\d*\s*:\s*(ON|OFF)\s+([A-Z]+)\s+Fc\s+([-+]?\d+(?:\.\d+)?)\s*Hz(?:\s+Gain\s+([-+]?\d+(?:\.\d+)?)\s*dB)?(?:\s+Q\s+([-+]?\d+(?:\.\d+)?))?"#, options: [.caseInsensitive])
        var preamp = 0.0; var filters: [PeqFilter] = []
        for raw in text.components(separatedBy: .newlines) {
            let ns = raw as NSString; let range = NSRange(location: 0, length: ns.length)
            if let pm = preampRx?.firstMatch(in: raw, range: range), let val = Double(ns.substring(with: pm.range(at: 1))) { preamp = val }
            guard let fm = filterRx?.firstMatch(in: raw, range: range),
                  let type = PeqFilterType.fromCode(ns.substring(with: fm.range(at: 2))),
                  let fc = Double(ns.substring(with: fm.range(at: 3))) else { continue }
            let enabled = ns.substring(with: fm.range(at: 1)).uppercased() == "ON"
            let gain = fm.range(at: 4).location != NSNotFound ? (Double(ns.substring(with: fm.range(at: 4))) ?? 0) : 0
            let q = fm.range(at: 5).location != NSNotFound ? (Double(ns.substring(with: fm.range(at: 5))) ?? 0.7071) : 0.7071
            filters.append(PeqFilter(type: type, frequencyHz: fc, gainDb: gain, q: q, enabled: enabled))
            if filters.count >= PeqSettings.maxFilters { break }
        }
        return filters.isEmpty ? nil : PeqSettings(preampDb: preamp, filters: filters)
    }

    public static func formatParametricEqText(_ settings: PeqSettings) -> String {
        var lines = [String(format: "Preamp: %.1f dB", settings.preampDb)]
        for (i, f) in settings.filters.enumerated() {
            var line = "Filter \(i + 1): \(f.enabled ? "ON" : "OFF") \(f.type.code) Fc \(Int(f.frequencyHz.rounded())) Hz"
            if f.type.hasGain { line += String(format: " Gain %.1f dB", f.gainDb) }
            line += String(format: " Q %.2f", f.q)
            lines.append(line)
        }
        return lines.joined(separator: "\n")
    }
}

public struct AutoEqEntry: Identifiable, Hashable, Codable, Sendable {
    public var id: String { encodedPath }
    public let name: String
    public let source: String
    public let rig: String?
    public let encodedPath: String
    public var subtitle: String { rig.map { "\(source) • \($0)" } ?? source }
    public var folderName: String {
        (encodedPath.components(separatedBy: "/").last ?? encodedPath).removingPercentEncoding ?? encodedPath
    }
}

public struct AutoEqTarget: Identifiable, Codable, Sendable {
    public let id: String
    public let name: String
    public let family: String
    public let deltaOverEar: [Double]
    public let deltaInEar: [Double]
}

public struct AutoEqTargetFile: Codable, Sendable {
    public let frequencies: [Double]
    public let targets: [AutoEqTarget]
}

public actor AutoEqCatalog {
    public static let shared = AutoEqCatalog()
    public static let baseURL = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results"
    private let http: HTTPClient
    private var cachedEntries: [AutoEqEntry]?

    public init(http: HTTPClient = .shared) { self.http = http }

    public func loadBundledTargetFile() -> AutoEqTargetFile? {
        guard let url = Bundle.main.url(forResource: "autoeq_targets", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let file = try? JSONDecoder().decode(AutoEqTargetFile.self, from: data) else { return nil }
        return file
    }

    public func loadBundledTargets() -> [AutoEqTarget] {
        loadBundledTargetFile()?.targets ?? []
    }

    public static func fitTargetTo15Bands(frequencies: [Double], deltas: [Double]) -> [Float] {
        guard !frequencies.isEmpty, frequencies.count == deltas.count else {
            return [Float](repeating: 0, count: EqualizerConstants.bandFrequenciesHz.count)
        }
        let logFreqs = frequencies.map { log10(max(1.0, $0)) }
        return EqualizerConstants.bandFrequenciesHz.map { hz in
            let targetLog = log10(max(1.0, hz))
            let val: Double
            if targetLog <= logFreqs[0] {
                val = deltas[0]
            } else if targetLog >= logFreqs[logFreqs.count - 1] {
                val = deltas[deltas.count - 1]
            } else if let upper = logFreqs.firstIndex(where: { $0 >= targetLog }), upper > 0 {
                let lower = upper - 1
                let span = logFreqs[upper] - logFreqs[lower]
                let t = span > 0 ? (targetLog - logFreqs[lower]) / span : 0
                val = deltas[lower] + (deltas[upper] - deltas[lower]) * t
            } else {
                val = 0
            }
            let clamped = min(Double(EqualizerConstants.maxGainDb), max(Double(-EqualizerConstants.maxGainDb), val))
            return Float((clamped * 2.0).rounded() / 2.0)
        }
    }

    public func entries() async throws -> [AutoEqEntry] {
        if let cachedEntries { return cachedEntries }
        let cacheURL = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first?.appendingPathComponent("autoeq_INDEX.md")
        let markdown: String
        if let url = URL(string: "\(Self.baseURL)/INDEX.md"),
           let (_, body) = try? await http.string(url: url, headers: ["User-Agent": "LastWave-AutoEQ-iOS"]) {
            markdown = body
            if let cacheURL { try? body.write(to: cacheURL, atomically: true, encoding: .utf8) }
        } else if let cacheURL, let local = try? String(contentsOf: cacheURL, encoding: .utf8) {
            markdown = local
        } else {
            throw HTTPError.emptyBody
        }
        let parsed = Self.parseIndex(markdown)
        cachedEntries = parsed
        return parsed
    }

    public func search(_ query: String) async throws -> [AutoEqEntry] {
        let words = query.lowercased().split(whereSeparator: \.isWhitespace).map(String.init)
        guard !words.isEmpty else { return [] }
        let all = try await entries()
        return Array(all.filter { e in
            let hay = "\(e.name) \(e.source) \(e.rig ?? "")".lowercased()
            return words.allSatisfy { hay.contains($0) }
        }.sorted { $0.name.count < $1.name.count }.prefix(120))
    }

    public func fetchProfile(for entry: AutoEqEntry) async throws -> PeqSettings {
        let fileName = "\(entry.folderName) ParametricEQ.txt".addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? ""
        guard let url = URL(string: "\(Self.baseURL)/\(entry.encodedPath)/\(fileName)") else { throw HTTPError.invalidURL(entry.encodedPath) }
        let (_, body) = try await http.string(url: url, headers: ["User-Agent": "LastWave-AutoEQ-iOS"])
        guard let parsed = PeqMath.parseParametricEqText(body) else { throw HTTPError.emptyBody }
        return parsed
    }

    public static func parseIndex(_ markdown: String) -> [AutoEqEntry] {
        guard let rx = try? NSRegularExpression(pattern: #"^- \[(.+)\]\(\./(.+)\) by (.+?)(?: on (.+))?\s*$"#) else { return [] }
        return markdown.components(separatedBy: .newlines).compactMap { line in
            let trimmed = line.trimmingCharacters(in: .whitespaces)
            let ns = trimmed as NSString
            guard let m = rx.firstMatch(in: trimmed, range: NSRange(location: 0, length: ns.length)) else { return nil }
            let rig = m.range(at: 4).location != NSNotFound ? ns.substring(with: m.range(at: 4)).trimmingCharacters(in: .whitespaces) : nil
            return AutoEqEntry(
                name: ns.substring(with: m.range(at: 1)).trimmingCharacters(in: .whitespaces),
                source: ns.substring(with: m.range(at: 3)).trimmingCharacters(in: .whitespaces),
                rig: (rig?.isEmpty == true) ? nil : rig,
                encodedPath: ns.substring(with: m.range(at: 2)).trimmingCharacters(in: .whitespaces)
            )
        }
    }
}
