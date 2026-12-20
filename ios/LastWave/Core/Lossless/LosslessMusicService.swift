import Foundation

/// Port of Kotlin LosslessMusicApi.kt:
/// Resolves 24-bit/192kHz Hi-Res FLAC and 16-bit CD FLAC via configured HTTP Addons (clashflac / standard addon protocol)
/// with Order/Race scheduling, cooldown circuit-breaker, strict version/artist/language verification,
/// and automatic fallback to iOS-native YouTube Music AAC/M4A/HLS streams.
public actor LosslessMusicService {
    public static let shared = LosslessMusicService()

    public static let qualityDolbyAtmos = 28
    public static let qualityMaxHiRes = 27
    public static let qualityHiRes96 = 7
    public static let qualityCDLossless = 6
    public static let qualityMP3_320 = 5
    public static let qualityDataSaver = 4
    public static let qualityYouTube = -1

    private static let failureCooldownThreshold = 3
    private static let failureCooldownSeconds: TimeInterval = 30
    private static let languageTokens: Set<String> = [
        "telugu", "tamil", "hindi", "kannada", "malayalam", "punjabi", "marathi", "gujarati", "bengali",
        "urdu", "english", "spanish", "french", "german", "italian", "portuguese", "japanese", "korean",
        "chinese", "mandarin", "cantonese", "arabic", "turkish", "russian", "indonesian", "malay", "thai",
    ]
    private static let versionWords: Set<String> = Set([
        "remix", "remixes", "rmx", "refix", "flip", "bootleg", "mashup", "live", "concert", "unplugged",
        "acoustic", "instrumental", "karaoke", "acapella", "acappella", "backing", "stems", "tribute",
        "cover", "demo", "reprise", "extended", "edit", "version", "mix", "dub", "vip", "session",
        "sped", "slowed", "reverb", "nightcore", "lofi", "orchestral", "symphonic", "atmos", "dolby", "spatial",
    ]).union(languageTokens)
    private static let severeMismatchVariants: Set<String> = [
        "instrumental", "karaoke", "tribute", "cover", "acapella", "backing", "8d", "orchestral",
    ]

    private let innerTube: InnerTubeAPI
    private var clients: [String: AddonClient] = [:]
    private var consecutiveFailures = 0
    private var cooldownUntil: Date?

    public init(innerTube: InnerTubeAPI = .shared) {
        self.innerTube = innerTube
    }

    public func invalidateCache() {
        clients.removeAll()
        consecutiveFailures = 0
        cooldownUntil = nil
    }

    public var isCoolingDown: Bool {
        guard let until = cooldownUntil else { return false }
        if Date() < until { return true }
        cooldownUntil = nil
        consecutiveFailures = 0
        return false
    }

    /// Unified stream resolver for playback & downloads:
    /// Lossless Addon (Hi-Res / CD FLAC) when enabled & tier requests lossless -> automatic InnerTube AAC/M4A/HLS fallback.
    public func resolveBestStream(
        for track: PlayableTrack,
        tier: AudioQualityTier,
        addons: [AddonConfig],
        raceMode: Bool,
        isDownload: Bool = false
    ) async throws -> ResolvedAudioStream {
        // 1. Direct local/explicit URL plays directly without network lookup
        if let rawURL = track.playbackURL, let parsed = URL(string: rawURL), parsed.isFileURL {
            let ext = parsed.pathExtension.lowercased()
            let isLossless = ext == "flac" || ext == "alac" || ext == "wav"
            return ResolvedAudioStream(
                url: parsed,
                mimeType: track.playbackMimeType ?? (isLossless ? "audio/flac" : "audio/mp4"),
                codec: ext.isEmpty ? "aac" : ext,
                durationMs: track.durationMs,
                isLossless: isLossless,
                sourceName: "Local File",
                videoId: track.videoId,
                isHLS: false,
                isLocalFile: true
            )
        }

        // 2. Lossless HTTP Addon pipeline (CD Lossless 16-bit FLAC / Hi-Res 24-bit up to 192 kHz FLAC)
        let enabledAddons = addons.filter { $0.enabled && !AddonClient.normalizeBase($0.url).isEmpty }
        if tier.usesLosslessAddon && !enabledAddons.isEmpty && !isCoolingDown {
            let expectedSec = track.durationMs.map { Int($0 / 1000) }
            if let lossless = await resolveLossless(
                title: track.title,
                artist: track.artist,
                expectedAlbum: track.album,
                expectedDurationSeconds: expectedSec,
                preferredQuality: tier.losslessQualityCode,
                addons: enabledAddons,
                raceMode: raceMode,
                isDownload: isDownload
            ) {
                return lossless.toResolvedAudioStream(videoId: track.videoId)
            }
        }

        // 3. Explicit remote URL if present
        if let rawURL = track.playbackURL, let parsed = URL(string: rawURL) {
            let ext = parsed.pathExtension.lowercased()
            let isLossless = ext == "flac" || ext == "alac" || ext == "wav"
            return ResolvedAudioStream(
                url: parsed,
                mimeType: track.playbackMimeType ?? (isLossless ? "audio/flac" : "audio/mp4"),
                codec: ext.isEmpty ? "aac" : ext,
                durationMs: track.durationMs,
                isLossless: isLossless,
                sourceName: "Direct URL",
                videoId: track.videoId,
                isHLS: ext == "m3u8",
                isLocalFile: false
            )
        }

        // 4. YouTube Music InnerTube resolver (native M4A/AAC/HLS first — never raw WebM/Opus).
        guard let vid = track.videoId, !vid.isEmpty else {
            throw InnerTubeError.noPlayableStream(track.title)
        }
        let ytStream = try await innerTube.resolveAudioStream(videoId: vid, maxBitrateBps: tier.maxYouTubeBitrateBps, allowOpusFallback: false)
        return ytStream.toResolvedAudioStream()
    }

    public func resolveLossless(
        title: String,
        artist: String,
        expectedAlbum: String?,
        expectedDurationSeconds: Int?,
        preferredQuality: Int,
        addons: [AddonConfig],
        raceMode: Bool,
        isDownload: Bool
    ) async -> LosslessAudioStream? {
        guard preferredQuality != Self.qualityYouTube, !title.isEmpty, !artist.isEmpty, !isCoolingDown else {
            return nil
        }
        let winner: LosslessAudioStream?
        if addons.count > 1 && raceMode {
            winner = await raceAddons(addons: addons, title: title, artist: artist, expectedAlbum: expectedAlbum, expectedDurationSeconds: expectedDurationSeconds, preferredQuality: preferredQuality, isDownload: isDownload)
        } else {
            winner = await addonsInOrder(addons: addons, title: title, artist: artist, expectedAlbum: expectedAlbum, expectedDurationSeconds: expectedDurationSeconds, preferredQuality: preferredQuality, isDownload: isDownload)
        }
        if winner != nil {
            consecutiveFailures = 0
            cooldownUntil = nil
        }
        return winner
    }

    private func client(for config: AddonConfig) -> AddonClient {
        let key = "\(AddonClient.normalizeBase(config.url))|\(config.name)|\(config.clientSecret ?? "")"
        if let existing = clients[key] { return existing }
        let created = AddonClient(config: config)
        clients[key] = created
        return created
    }

    private func addonsInOrder(
        addons: [AddonConfig], title: String, artist: String, expectedAlbum: String?,
        expectedDurationSeconds: Int?, preferredQuality: Int, isDownload: Bool
    ) async -> LosslessAudioStream? {
        for cfg in addons {
            if let hit = await resolveFromAddon(cfg: cfg, title: title, artist: artist, expectedAlbum: expectedAlbum, expectedDurationSeconds: expectedDurationSeconds, preferredQuality: preferredQuality, isDownload: isDownload, noteFailures: addons.count == 1) {
                return hit
            }
        }
        return nil
    }

    private func raceAddons(
        addons: [AddonConfig], title: String, artist: String, expectedAlbum: String?,
        expectedDurationSeconds: Int?, preferredQuality: Int, isDownload: Bool
    ) async -> LosslessAudioStream? {
        await withTaskGroup(of: LosslessAudioStream?.self) { group in
            for cfg in addons {
                group.addTask {
                    await self.resolveFromAddon(cfg: cfg, title: title, artist: artist, expectedAlbum: expectedAlbum, expectedDurationSeconds: expectedDurationSeconds, preferredQuality: preferredQuality, isDownload: isDownload, noteFailures: false)
                }
            }
            for await result in group {
                if let hit = result {
                    group.cancelAll()
                    return hit
                }
            }
            return nil
        }
    }

    private func resolveFromAddon(
        cfg: AddonConfig, title: String, artist: String, expectedAlbum: String?,
        expectedDurationSeconds: Int?, preferredQuality: Int, isDownload: Bool, noteFailures: Bool
    ) async -> LosslessAudioStream? {
        let addon = client(for: cfg)
        let qualityParam: String
        switch preferredQuality {
        case Self.qualityMaxHiRes, Self.qualityHiRes96: qualityParam = "hi_res"
        case Self.qualityCDLossless: qualityParam = "lossless"
        case Self.qualityMP3_320: qualityParam = "high"
        case Self.qualityDataSaver: qualityParam = "low"
        default: qualityParam = "lossless"
        }

        let queries = Self.buildSearchQueries(title: title, artist: artist)
        var matched: [AddonTrack] = []
        for q in queries {
            if Task.isCancelled { return nil }
            do {
                let hits = try await addon.search(query: q, quality: qualityParam, atmos: false)
                let verified = Self.verifyCandidates(hits, title: title, artist: artist, expectedAlbum: expectedAlbum, expectedDurationSeconds: expectedDurationSeconds)
                if !verified.isEmpty { matched = verified; break }
            } catch {
                if noteFailures { noteFailure() }
                continue
            }
        }
        guard !matched.isEmpty else { return nil }

        let tiers: [String]
        switch qualityParam {
        case "hi_res": tiers = ["hi_res", "lossless", "high"]
        case "lossless": tiers = ["lossless", "hi_res", "high"]
        case "high": tiers = ["high"]
        case "low": tiers = ["low"]
        default: tiers = ["lossless", "high"]
        }

        let ordered = qualityParam == "hi_res"
            ? matched.sorted { ($0.isHiResFlagged ? 0 : 1) < ($1.isHiResFlagged ? 0 : 1) }
            : matched

        for tier in tiers {
            let budget = (tier == "hi_res") ? 4 : 2
            for cand in ordered.prefix(budget) {
                if Task.isCancelled { return nil }
                var stream = try? await addon.stream(trackId: cand.id, quality: tier, atmos: false, isDownload: isDownload)
                if stream == nil && isDownload {
                    stream = try? await addon.stream(trackId: cand.id, quality: tier, atmos: false, isDownload: false)
                }
                guard let s = stream else { continue }
                let playableURLString = s.directURLs.first(where: { Self.isPlayableOnIOS($0) })
                    ?? cand.directStreamURL.flatMap { Self.isPlayableOnIOS($0) ? $0 : nil }
                guard let rawURL = playableURLString, !Self.isDecoyStream(rawURL), let parsedURL = URL(string: rawURL) else {
                    continue
                }
                if s.isAtmos { continue }

                let codecLower = s.codec.lowercased()
                let urlPath = rawURL.components(separatedBy: "?")[0].lowercased()
                let isLossy = codecLower.contains("mp4a") || codecLower.contains("aac") || codecLower.contains("mp3") || tier == "high" || tier == "low"
                let isFLAC = !isLossy && (codecLower.contains("flac") || urlPath.hasSuffix(".flac") || (s.bitDepth ?? cand.bitDepth ?? 0) >= 16)
                let rateHz = s.sampleRateHz > 1000 ? s.sampleRateHz : (s.sampleRateHz > 0 ? s.sampleRateHz * 1000.0 : 44_100.0)
                let depth = isLossy ? 0 : (s.bitDepth ?? cand.bitDepth ?? (rateHz > 48_000 ? 24 : 16))
                let isHiRes = isFLAC && (depth > 16 || rateHz > 48_000)

                if tier == "hi_res" && !isHiRes { continue }

                let mimeType: String
                if urlPath.hasSuffix(".m3u8") { mimeType = "application/vnd.apple.mpegurl" }
                else if urlPath.hasSuffix(".flac") || isFLAC { mimeType = "audio/flac" }
                else if urlPath.hasSuffix(".mp3") || codecLower.contains("mp3") { mimeType = "audio/mpeg" }
                else { mimeType = "audio/mp4" }

                let formatId: Int
                if isHiRes { formatId = rateHz > 96_000 ? Self.qualityMaxHiRes : Self.qualityHiRes96 }
                else if isFLAC { formatId = Self.qualityCDLossless }
                else if tier == "low" { formatId = Self.qualityDataSaver }
                else { formatId = Self.qualityMP3_320 }

                let kbps = s.bitrate.map { $0 > 10_000 ? $0 / 1000 : $0 }
                    ?? (formatId == Self.qualityMP3_320 ? 320 : (formatId == Self.qualityDataSaver ? 96 : nil))

                return LosslessAudioStream(
                    url: parsedURL,
                    mimeType: mimeType,
                    bitDepth: depth,
                    samplingRateKHz: rateHz / 1000.0,
                    formatId: formatId,
                    bitrateKbps: kbps,
                    trackId: cand.id,
                    durationSeconds: Int(cand.durationSeconds),
                    sourceName: cfg.name.isEmpty ? "Lossless Addon" : cfg.name,
                    isHiRes: isHiRes,
                    isLossless: isFLAC
                )
            }
        }
        return nil
    }

    private func noteFailure() {
        consecutiveFailures += 1
        if consecutiveFailures >= Self.failureCooldownThreshold {
            cooldownUntil = Date().addingTimeInterval(Self.failureCooldownSeconds)
        }
    }

    private static func isPlayableOnIOS(_ raw: String) -> Bool {
        let lower = raw.lowercased()
        guard lower.hasPrefix("https://") || lower.hasPrefix("http://") else { return false }
        let path = lower.components(separatedBy: "?")[0]
        if path.hasSuffix(".mpd") || lower.contains("eac3") || lower.contains("ec-3") || lower.contains("atmos") || path.hasSuffix(".webm") || path.hasSuffix(".ogg") || path.hasSuffix(".opus") {
            return false
        }
        return true
    }

    private static func isDecoyStream(_ raw: String) -> Bool {
        let l = raw.lowercased()
        return l.contains("pranks-cdn") || l.contains("definatelynagato")
    }

    // MARK: - Search Query & Strict Identity Verification

    private static func buildSearchQueries(title: String, artist: String) -> [String] {
        let cleanTitle = stripDisplayNoise(title)
        let cleanArtist = artist.replacingOccurrences(of: #"(?i)\s*[-–—]\s*topic\s*$"#, with: "", options: .regularExpression).trimmingCharacters(in: .whitespaces)
        let primaryArtist = cleanArtist.components(separatedBy: CharacterSet(charactersIn: ",&/")).first?.trimmingCharacters(in: .whitespaces) ?? cleanArtist
        var list = [
            "\(cleanTitle) \(primaryArtist)".trimmingCharacters(in: .whitespaces),
            "\(cleanTitle) \(cleanArtist)".trimmingCharacters(in: .whitespaces),
            cleanTitle,
        ]
        var seen: Set<String> = []
        list = list.filter { !$0.isEmpty && seen.insert($0.lowercased()).inserted }
        return list
    }

    private static func verifyCandidates(_ tracks: [AddonTrack], title: String, artist: String, expectedAlbum: String?, expectedDurationSeconds: Int?) -> [AddonTrack] {
        let targetTitle = normalize(stripDisplayNoise(title))
        let targetArtist = normalize(artist)
        let targetVersions = extractVersionTags(title)
        let targetLangs = extractLanguages("\(title) \(expectedAlbum ?? "")")

        let scored = tracks.compactMap { cand -> (AddonTrack, Int)? in
            let candTitle = normalize(stripDisplayNoise(cand.title))
            let candArtist = normalize(cand.artist)
            guard !candTitle.isEmpty, !targetTitle.isEmpty else { return nil }

            let candVersions = extractVersionTags(cand.title)
            if Self.severeMismatchVariants.contains(where: { candVersions.contains($0) && !targetVersions.contains($0) }) { return nil }
            if targetVersions != candVersions {
                let diff = candVersions.symmetricDifference(targetVersions)
                if diff.contains(where: { $0 != "version" && $0 != "reprise" }) { return nil }
            }

            let candLangs = extractLanguages("\(cand.title) \(cand.album)")
            if !targetLangs.isEmpty && !candLangs.isEmpty && targetLangs.isDisjoint(with: candLangs) { return nil }

            let exact = candTitle == targetTitle
            let collapsed = candTitle.replacingOccurrences(of: " ", with: "") == targetTitle.replacingOccurrences(of: " ", with: "")
            let dist = levenshtein(targetTitle, candTitle)
            let minLen = min(targetTitle.count, candTitle.count)
            let fuzzy = minLen >= 7 && dist <= (minLen >= 14 ? 2 : 1)
            guard exact || collapsed || fuzzy else { return nil }

            let targetTokens = Set(targetArtist.split(separator: " ").filter { $0.count > 1 }.map(String.init))
            let candTokens = Set(candArtist.split(separator: " ").filter { $0.count > 1 }.map(String.init))
            let artistMatched = !targetTokens.isEmpty && (!targetTokens.isDisjoint(with: candTokens) || candArtist.contains(targetArtist) || targetArtist.contains(candArtist))
            guard artistMatched else { return nil }

            var score = 1000 - dist * 25 + (exact ? 400 : (collapsed ? 300 : 0))
            if let exp = expectedDurationSeconds, exp > 0, cand.durationSeconds > 0 {
                let delta = abs(Int(cand.durationSeconds) - exp)
                if delta > 45 { return nil }
                score += (45 - delta) * 5
            }
            if let expAlb = expectedAlbum, !expAlb.isEmpty, !cand.album.isEmpty {
                let na = normalize(expAlb); let nb = normalize(cand.album)
                if na == nb { score += 400 } else if na.contains(nb) || nb.contains(na) { score += 200 }
            }
            return (cand, score)
        }.sorted { $0.1 > $1.1 }

        guard let best = scored.first?.1 else { return [] }
        return scored.filter { $0.1 >= best - 250 }.map(\.0)
    }

    private static func stripDisplayNoise(_ raw: String) -> String {
        raw.replacingOccurrences(of: #"(?i)\s*[\[\(]\s*(?:official\s*)?(?:music\s*)?(?:audio|video|lyrics?|visualizer|hd|4k|mv|remaster(?:ed)?(?:\s*\d{2,4})?|explicit|clean|from\s+[^\]\)]+)\s*[\]\)]"#, with: " ", options: .regularExpression)
            .replacingOccurrences(of: #"(?i)\s*[-–—|]\s*(?:official\s*)?(?:music\s*)?(?:audio|video|lyrics?|visualizer|mv)\s*$"#, with: "", options: .regularExpression)
            .replacingOccurrences(of: #"(?i)\s*\b(?:feat\.?|ft\.?|featuring)\b.*$"#, with: "", options: .regularExpression)
            .replacingOccurrences(of: #"\s+"#, with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespaces)
    }

    private static func normalize(_ raw: String) -> String {
        raw.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "en_US_POSIX"))
            .lowercased()
            .replacingOccurrences(of: "$", with: "s")
            .replacingOccurrences(of: #"[^\p{L}\p{N}]+"#, with: " ", options: .regularExpression)
            .replacingOccurrences(of: #"\s+"#, with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespaces)
    }

    private static func extractVersionTags(_ raw: String) -> Set<String> {
        Set(normalize(raw).split(separator: " ").map(String.init)).intersection(Self.versionWords)
    }

    private static func extractLanguages(_ raw: String) -> Set<String> {
        Set(normalize(raw).split(separator: " ").map(String.init)).intersection(Self.languageTokens)
    }

    private static func levenshtein(_ a: String, _ b: String) -> Int {
        let s = Array(a); let t = Array(b)
        if s.isEmpty { return t.count }
        if t.isEmpty { return s.count }
        var prev = Array(0...t.count)
        var cur = Array(repeating: 0, count: t.count + 1)
        for i in 1...s.count {
            cur[0] = i
            for j in 1...t.count {
                cur[j] = min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (s[i - 1] == t[j - 1] ? 0 : 1))
            }
            swap(&prev, &cur)
        }
        return prev[t.count]
    }
}
