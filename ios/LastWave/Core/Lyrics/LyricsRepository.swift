import Foundation
import SwiftData

/// Persistent multi-provider lyrics repository (SwiftData cache + memory cache + waterfall):
/// Offline LRC -> Memory -> SwiftData cache -> BetterLyrics (TTML/Karaoke) -> LRCLIB (Synced)
/// -> YouTube Music timed lyrics -> Kugou (KRC word-sync) -> NetEase (YRC/LRC)
/// -> YouTube Captions -> Plain fallback (LRCLIB / YouTube / Genius / Local).
public enum LyricsProvider: String, CaseIterable, Identifiable, Sendable {
    case auto
    case betterLyrics
    case lrclib
    case youtubeMusic
    case kugou
    case netEase
    case youtubeCaptions
    case genius

    public var id: String { rawValue }
    public var label: String {
        switch self {
        case .auto: return "Auto (Best)"
        case .betterLyrics: return "BetterLyrics"
        case .lrclib: return "LRCLIB"
        case .youtubeMusic: return "YouTube Music"
        case .kugou: return "Kugou (Word)"
        case .netEase: return "NetEase"
        case .youtubeCaptions: return "YT Captions"
        case .genius: return "Genius (Plain)"
        }
    }
}

public actor LyricsRepository: LyricsProviding {
    public static let shared = LyricsRepository()
    private let lrclib: LRCLIBClient
    private let betterLyrics: BetterLyricsClient
    private let kugou: KugouLyricsClient
    private let netEase: NetEaseLyricsClient
    private let genius: GeniusLyricsClient
    private let innerTube: InnerTubeAPI
    private let translator: LyricsTranslationService
    private var cache: [String: LyricsState] = [:]
    private var container: ModelContainer?

    public init(
        lrclib: LRCLIBClient = .shared,
        betterLyrics: BetterLyricsClient = .shared,
        kugou: KugouLyricsClient = .shared,
        netEase: NetEaseLyricsClient = .shared,
        genius: GeniusLyricsClient = .shared,
        innerTube: InnerTubeAPI = .shared,
        translator: LyricsTranslationService = .shared
    ) {
        self.lrclib = lrclib
        self.betterLyrics = betterLyrics
        self.kugou = kugou
        self.netEase = netEase
        self.genius = genius
        self.innerTube = innerTube
        self.translator = translator
    }

    public func attachContainer(_ container: ModelContainer) {
        self.container = container
    }

    public func fetchOfflineLyrics(for track: PlayableTrack, localSyncedLrc: String? = nil, localPlain: String? = nil) -> LyricsState {
        let key = track.id
        if let local = localSyncedLrc, !local.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            let parsed = LRCParser.parseLrc(local)
            if !parsed.isEmpty {
                let state = LyricsState.loaded(LyricsPayload(lines: parsed, isSynced: true, isWordSynced: parsed.contains(where: \.hasSyllables), plainLyrics: localPlain, source: "Offline LRC"))
                cache[key] = state
                return state
            }
        }
        if let cached = cache[key] { return cached }
        if let persisted = loadPersistedLyrics(forKey: key) {
            let state = LyricsState.loaded(persisted)
            cache[key] = state
            return state
        }
        if let plain = localPlain, !plain.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            let state = LyricsState.loaded(Self.plainPayload(plain, prefix: "local", source: "Offline Lyrics"))
            cache[key] = state
            return state
        }
        return .error("Offline-Only Mode is enabled and no cached lyrics were found.")
    }

    public func clearCache() {
        cache.removeAll()
        guard let container else { return }
        let ctx = ModelContext(container)
        let desc = FetchDescriptor<LyricsCacheModel>()
        if let rows = try? ctx.fetch(desc) {
            for r in rows { ctx.delete(r) }
            try? ctx.save()
        }
    }

    public func fetchLyrics(for track: PlayableTrack, localSyncedLrc: String? = nil, localPlain: String? = nil) async -> LyricsState {
        let key = track.id

        // 1. Offline local synced LRC
        if let local = localSyncedLrc, !local.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            let parsed = LRCParser.parseLrc(local)
            if !parsed.isEmpty {
                let state = LyricsState.loaded(LyricsPayload(lines: parsed, isSynced: true, isWordSynced: parsed.contains(where: \.hasSyllables), plainLyrics: localPlain, source: "Offline LRC"))
                cache[key] = state
                return state
            }
        }

        // 2. In-memory cache
        if let cached = cache[key] { return cached }

        // 3. Persistent SwiftData cache
        if let persisted = loadPersistedLyrics(forKey: key) {
            let state = LyricsState.loaded(persisted)
            cache[key] = state
            return state
        }

        let durSec = track.durationMs.map { Int($0 / 1000) }
        var plainFallback: LyricsPayload?

        // 4. BetterLyrics (TTML / Karaoke word-sync; fast 401 skip when uncached)
        if let blLines = await betterLyrics.fetchWordLyrics(title: track.title, artist: track.artist, durationSeconds: durSec, album: track.album), !blLines.isEmpty {
            let payload = LyricsPayload(
                lines: blLines,
                isSynced: true,
                isWordSynced: blLines.contains(where: \.hasSyllables),
                plainLyrics: blLines.map(\.text).joined(separator: "\n"),
                source: "BetterLyrics"
            )
            return storeAndReturn(key: key, payload: payload)
        }

        // 5. LRCLIB (prefer synced or instrumental; hold plain as fallback)
        if let rec = await lrclib.fetchLyrics(title: track.title, artist: track.artist, album: track.album, durationSeconds: durSec) {
            if rec.instrumental == true {
                return storeAndReturn(key: key, payload: LyricsPayload(lines: [], isSynced: false, isInstrumental: true, source: "LRCLIB"))
            }
            if let synced = rec.syncedLyrics, !synced.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                let parsed = LRCParser.parseLrc(synced)
                if !parsed.isEmpty {
                    let payload = LyricsPayload(
                        lines: parsed,
                        isSynced: true,
                        isWordSynced: parsed.contains(where: \.hasSyllables),
                        plainLyrics: rec.plainLyrics,
                        source: "LRCLIB"
                    )
                    return storeAndReturn(key: key, payload: payload)
                }
            }
            if let plain = rec.plainLyrics, !plain.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                plainFallback = Self.plainPayload(plain, prefix: "lrclib", source: "LRCLIB")
            }
        }

        // 6. YouTube Music Lyrics Tab (timed lyrics tied directly to videoId)
        if let vid = track.videoId, !vid.isEmpty,
           let ytTab = await innerTube.fetchLyricsTabContent(videoId: vid) {
            if !ytTab.timedEntries.isEmpty {
                let lines = ytTab.timedEntries.enumerated().map { idx, entry in
                    LyricLine(id: "ytm|\(idx)|\(entry.startMs)", timeMs: entry.startMs, durationMs: entry.durationMs, text: entry.line, isRTL: LRCParser.isRTLText(entry.line))
                }
                let payload = LyricsPayload(lines: lines, isSynced: true, plainLyrics: ytTab.untimedText, source: "YouTube Music")
                return storeAndReturn(key: key, payload: payload)
            }
            if plainFallback == nil, let plain = ytTab.untimedText, !plain.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                plainFallback = Self.plainPayload(plain, prefix: "ytm", source: "YouTube Music")
            }
        }

        // 7. Kugou KRC (word-synced)
        if let kLines = await kugou.fetchWordLyrics(title: track.title, artist: track.artist, durationSeconds: durSec), !kLines.isEmpty {
            let payload = LyricsPayload(
                lines: kLines,
                isSynced: true,
                isWordSynced: kLines.contains(where: \.hasSyllables),
                plainLyrics: kLines.map(\.text).joined(separator: "\n"),
                source: "Kugou (Word-Sync)"
            )
            return storeAndReturn(key: key, payload: payload)
        }

        // 8. NetEase (YRC word-sync / LRC line-sync)
        if let nePayload = await netEase.fetchLyrics(title: track.title, artist: track.artist, durationSeconds: durSec) {
            return storeAndReturn(key: key, payload: nePayload)
        }

        // 9. YouTube timed captions (transcript cues)
        if let vid = track.videoId, !vid.isEmpty,
           let cues = await innerTube.fetchTranscriptCues(videoId: vid), !cues.isEmpty {
            let lines = cues.enumerated().map { idx, cue in
                let next = idx + 1 < cues.count ? cues[idx + 1].0 : cue.0
                return LyricLine(id: "ytcap|\(idx)|\(cue.0)", timeMs: cue.0, durationMs: max(0, next - cue.0), text: cue.1, isRTL: LRCParser.isRTLText(cue.1))
            }
            let payload = LyricsPayload(lines: lines, isSynced: true, plainLyrics: lines.map(\.text).joined(separator: "\n"), source: "YouTube Captions")
            return storeAndReturn(key: key, payload: payload)
        }

        // 10. Plain text fallbacks
        if let plainFallback { return storeAndReturn(key: key, payload: plainFallback) }
        if let geniusPlain = await genius.fetchPlainLyrics(title: track.title, artist: track.artist), !geniusPlain.isEmpty {
            return storeAndReturn(key: key, payload: Self.plainPayload(geniusPlain, prefix: "genius", source: "Genius"))
        }
        if let plain = localPlain, !plain.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return storeAndReturn(key: key, payload: Self.plainPayload(plain, prefix: "local", source: "Local"))
        }
        return .empty
    }

    public func fetchLyrics(for track: PlayableTrack, provider: LyricsProvider, localSyncedLrc: String? = nil, localPlain: String? = nil) async -> LyricsState {
        if provider == .auto {
            return await fetchLyrics(for: track, localSyncedLrc: localSyncedLrc, localPlain: localPlain)
        }
        let key = track.id
        let durSec = track.durationMs.map { Int($0 / 1000) }
        switch provider {
        case .auto:
            return await fetchLyrics(for: track, localSyncedLrc: localSyncedLrc, localPlain: localPlain)
        case .betterLyrics:
            if let bl = await betterLyrics.fetchWordLyrics(title: track.title, artist: track.artist, durationSeconds: durSec, album: track.album), !bl.isEmpty {
                return storeAndReturn(key: key, payload: LyricsPayload(lines: bl, isSynced: true, isWordSynced: bl.contains(where: \.hasSyllables), plainLyrics: bl.map(\.text).joined(separator: "\n"), source: "BetterLyrics"))
            }
        case .lrclib:
            if let rec = await lrclib.fetchLyrics(title: track.title, artist: track.artist, album: track.album, durationSeconds: durSec) {
                if rec.instrumental == true {
                    return storeAndReturn(key: key, payload: LyricsPayload(lines: [], isSynced: false, isInstrumental: true, source: "LRCLIB"))
                }
                if let synced = rec.syncedLyrics, !synced.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    let parsed = LRCParser.parseLrc(synced)
                    if !parsed.isEmpty {
                        return storeAndReturn(key: key, payload: LyricsPayload(lines: parsed, isSynced: true, isWordSynced: parsed.contains(where: \.hasSyllables), plainLyrics: rec.plainLyrics, source: "LRCLIB"))
                    }
                }
                if let plain = rec.plainLyrics, !plain.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    return storeAndReturn(key: key, payload: Self.plainPayload(plain, prefix: "lrclib", source: "LRCLIB"))
                }
            }
        case .youtubeMusic:
            if let vid = track.videoId, !vid.isEmpty, let ytTab = await innerTube.fetchLyricsTabContent(videoId: vid) {
                if !ytTab.timedEntries.isEmpty {
                    let lines = ytTab.timedEntries.enumerated().map { idx, entry in
                        LyricLine(id: "ytm|\(idx)|\(entry.startMs)", timeMs: entry.startMs, durationMs: entry.durationMs, text: entry.line, isRTL: LRCParser.isRTLText(entry.line))
                    }
                    return storeAndReturn(key: key, payload: LyricsPayload(lines: lines, isSynced: true, plainLyrics: ytTab.untimedText, source: "YouTube Music"))
                }
                if let plain = ytTab.untimedText, !plain.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    return storeAndReturn(key: key, payload: Self.plainPayload(plain, prefix: "ytm", source: "YouTube Music"))
                }
            }
        case .kugou:
            if let kl = await kugou.fetchWordLyrics(title: track.title, artist: track.artist, durationSeconds: durSec), !kl.isEmpty {
                return storeAndReturn(key: key, payload: LyricsPayload(lines: kl, isSynced: true, isWordSynced: kl.contains(where: \.hasSyllables), plainLyrics: kl.map(\.text).joined(separator: "\n"), source: "Kugou (Word-Sync)"))
            }
        case .netEase:
            if let ne = await netEase.fetchLyrics(title: track.title, artist: track.artist, durationSeconds: durSec) {
                return storeAndReturn(key: key, payload: ne)
            }
        case .youtubeCaptions:
            if let vid = track.videoId, !vid.isEmpty, let cues = await innerTube.fetchTranscriptCues(videoId: vid), !cues.isEmpty {
                let lines = cues.enumerated().map { idx, cue in
                    let next = idx + 1 < cues.count ? cues[idx + 1].0 : cue.0
                    return LyricLine(id: "ytcap|\(idx)|\(cue.0)", timeMs: cue.0, durationMs: max(0, next - cue.0), text: cue.1, isRTL: LRCParser.isRTLText(cue.1))
                }
                return storeAndReturn(key: key, payload: LyricsPayload(lines: lines, isSynced: true, plainLyrics: lines.map(\.text).joined(separator: "\n"), source: "YouTube Captions"))
            }
        case .genius:
            if let g = await genius.fetchPlainLyrics(title: track.title, artist: track.artist), !g.isEmpty {
                return storeAndReturn(key: key, payload: Self.plainPayload(g, prefix: "genius", source: "Genius"))
            }
        }
        return .error("No lyrics found on \(provider.label)")
    }

    public func applyTranslation(trackId: String, payload: LyricsPayload, targetLanguage: String) async -> LyricsPayload {
        guard let res = await translator.translate(trackId: trackId, lines: payload.lines, targetLanguage: targetLanguage) else { return payload }
        var updated = payload
        updated.lines = payload.lines.enumerated().map { (i, line) in
            var copy = line
            copy.translation = i < res.subLines.count ? res.subLines[i] : nil
            return copy
        }
        updated.detectedLanguage = res.sourceLanguage
        updated.isTranslated = true
        return updated
    }

    public func applyRomanization(trackId: String, payload: LyricsPayload) async -> LyricsPayload {
        guard let res = await translator.romanize(trackId: trackId, lines: payload.lines) else { return payload }
        var updated = payload
        updated.lines = payload.lines.enumerated().map { (i, line) in
            var copy = line
            copy.transliteration = i < res.subLines.count ? res.subLines[i] : nil
            return copy
        }
        updated.detectedLanguage = res.sourceLanguage
        updated.isRomanized = true
        return updated
    }

    private func storeAndReturn(key: String, payload: LyricsPayload) -> LyricsState {
        let state = LyricsState.loaded(payload)
        cache[key] = state
        persistLyrics(key: key, payload: payload)
        return state
    }

    private func loadPersistedLyrics(forKey key: String) -> LyricsPayload? {
        guard let container else { return nil }
        let ctx = ModelContext(container)
        let desc = FetchDescriptor<LyricsCacheModel>(predicate: #Predicate { $0.trackKey == key })
        guard let row = (try? ctx.fetch(desc))?.first else { return nil }
        if row.isInstrumental {
            return LyricsPayload(lines: [], isSynced: false, isInstrumental: true, source: row.source)
        }
        if let synced = row.syncedLrc, !synced.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            let parsed = LRCParser.parseLrc(synced)
            if !parsed.isEmpty {
                return LyricsPayload(
                    lines: parsed,
                    isSynced: true,
                    isWordSynced: row.isWordSynced || parsed.contains(where: \.hasSyllables),
                    plainLyrics: row.plainLyrics,
                    source: row.source
                )
            }
        }
        if let plain = row.plainLyrics, !plain.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return Self.plainPayload(plain, prefix: "cache", source: row.source)
        }
        return nil
    }

    private func persistLyrics(key: String, payload: LyricsPayload) {
        guard let container else { return }
        let ctx = ModelContext(container)
        let lrc = payload.isSynced && !payload.lines.isEmpty ? LRCParser.toLrc(payload.lines) : nil
        let plain = payload.plainLyrics ?? (payload.lines.isEmpty ? nil : payload.lines.map(\.text).joined(separator: "\n"))
        let desc = FetchDescriptor<LyricsCacheModel>(predicate: #Predicate { $0.trackKey == key })
        if let existing = (try? ctx.fetch(desc))?.first {
            existing.syncedLrc = lrc
            existing.plainLyrics = plain
            existing.isWordSynced = payload.isWordSynced
            existing.isInstrumental = payload.isInstrumental
            existing.source = payload.source ?? "Cached"
            existing.updatedAt = Date()
        } else {
            ctx.insert(LyricsCacheModel(
                trackKey: key,
                syncedLrc: lrc,
                plainLyrics: plain,
                isWordSynced: payload.isWordSynced,
                isInstrumental: payload.isInstrumental,
                source: payload.source ?? "Cached",
                updatedAt: Date()
            ))
        }
        try? ctx.save()
    }

    private static func plainPayload(_ plain: String, prefix: String, source: String) -> LyricsPayload {
        let lines = plain.components(separatedBy: .newlines).enumerated().map { (i, line) in
            LyricLine(id: "\(prefix)|\(i)", timeMs: 0, text: line, isRTL: LRCParser.isRTLText(line))
        }
        return LyricsPayload(lines: lines, isSynced: false, plainLyrics: plain, source: source)
    }
}
