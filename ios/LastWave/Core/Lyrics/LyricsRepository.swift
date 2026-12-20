import Foundation

public actor LyricsRepository: LyricsProviding {
    public static let shared = LyricsRepository()
    private let lrclib: LRCLIBClient
    private let translator: LyricsTranslationService
    private var cache: [String: LyricsState] = [:]

    public init(lrclib: LRCLIBClient = .shared, translator: LyricsTranslationService = .shared) {
        self.lrclib = lrclib
        self.translator = translator
    }

    public func fetchLyrics(for track: PlayableTrack, localSyncedLrc: String? = nil, localPlain: String? = nil) async -> LyricsState {
        let key = track.id
        if let local = localSyncedLrc, !local.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            let parsed = LRCParser.parseLrc(local)
            if !parsed.isEmpty {
                let state = LyricsState.loaded(LyricsPayload(lines: parsed, isSynced: true, isWordSynced: parsed.contains(where: \.hasSyllables), plainLyrics: localPlain, source: "Offline LRC"))
                cache[key] = state; return state
            }
        }
        if let cached = cache[key] { return cached }
        let durSec = track.durationMs.map { Int($0 / 1000) }
        if let rec = await lrclib.fetchLyrics(title: track.title, artist: track.artist, album: track.album, durationSeconds: durSec) {
            if rec.instrumental == true {
                let state = LyricsState.loaded(LyricsPayload(lines: [], isSynced: false, isInstrumental: true, source: "LRCLIB"))
                cache[key] = state; return state
            }
            if let synced = rec.syncedLyrics, !synced.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                let parsed = LRCParser.parseLrc(synced)
                let state = LyricsState.loaded(LyricsPayload(lines: parsed, isSynced: !parsed.isEmpty, isWordSynced: parsed.contains(where: \.hasSyllables), plainLyrics: rec.plainLyrics, source: "LRCLIB"))
                cache[key] = state; return state
            }
            if let plain = rec.plainLyrics, !plain.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                let lines = plain.components(separatedBy: .newlines).enumerated().map { (i, line) in
                    LyricLine(id: "plain|\(i)", timeMs: 0, text: line, isRTL: LRCParser.isRTLText(line))
                }
                let state = LyricsState.loaded(LyricsPayload(lines: lines, isSynced: false, plainLyrics: plain, source: "LRCLIB"))
                cache[key] = state; return state
            }
        }
        if let plain = localPlain, !plain.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            let lines = plain.components(separatedBy: .newlines).enumerated().map { (i, line) in
                LyricLine(id: "local|\(i)", timeMs: 0, text: line, isRTL: LRCParser.isRTLText(line))
            }
            let state = LyricsState.loaded(LyricsPayload(lines: lines, isSynced: false, plainLyrics: plain, source: "Local"))
            cache[key] = state; return state
        }
        return .empty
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
}
