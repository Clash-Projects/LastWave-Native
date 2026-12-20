import Foundation
import SwiftUI
import UniformTypeIdentifiers

public struct LastWaveBackupDocument: FileDocument {
    public static var readableContentTypes: [UTType] { [.json] }
    public var data: Data

    public init(data: Data) { self.data = data }
    public init(configuration: ReadConfiguration) throws {
        guard let d = configuration.file.regularFileContents else {
            throw CocoaError(.fileReadCorruptFile)
        }
        self.data = d
    }
    public func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: data)
    }
}

public struct LastWaveBackupPayload: Codable, Sendable {
    public var schemaVersion: Int = 1
    public var exportedAt: Date = Date()
    public var playlists: [BackupPlaylist]
    public var likedTracks: [PlayableTrack]
    public var searchHistory: [String]
    public var equalizer: EqualizerSettings
    public var addons: [AddonConfig]
    public var qualityTier: AudioQualityTier
    public var themeMode: ThemeMode
    public var amoledPureBlack: Bool
    public var accentMode: AccentMode
    public var selectedPaletteID: String
    public var customAccentHex: String
    public var liquidGlassEnabled: Bool
    public var boldUIText: Bool
    public var musicHaptics: MusicHapticsConfig
    public var automixEnabled: Bool
    public var crossfadeSeconds: Double
    public var mixShape: MixShape
    public var replayGainEnabled: Bool
    public var skipSilenceEnabled: Bool
    public var sponsorBlockEnabled: Bool
    public var sponsorBlockSkipSegments: Bool
    public var canvasVideoEnabled: Bool
    public var autoRomanize: Bool
    public var autoTranslate: Bool
    public var translationTargetLanguage: String
    public var lyricsOffsetMs: Int

    public struct BackupPlaylist: Codable, Sendable {
        public let id: String
        public let title: String
        public let subtitle: String
        public let mode: String
        public let tracks: [PlayableTrack]
    }
}

@MainActor
public enum BackupService {
    public static func exportData(settings: AppSettingsStore = .shared, library: LibraryStore = .shared) throws -> Data {
        let payload = LastWaveBackupPayload(
            playlists: library.playlists.map {
                .init(id: $0.id, title: $0.title, subtitle: $0.subtitle, mode: $0.mode, tracks: $0.tracks)
            },
            likedTracks: library.likedTracks,
            searchHistory: library.searchHistory,
            equalizer: settings.equalizer,
            addons: settings.addons,
            qualityTier: settings.qualityTier,
            themeMode: settings.themeMode,
            amoledPureBlack: settings.amoledPureBlack,
            accentMode: settings.accentMode,
            selectedPaletteID: settings.selectedPaletteID,
            customAccentHex: settings.customAccentHex,
            liquidGlassEnabled: settings.liquidGlassEnabled,
            boldUIText: settings.boldUIText,
            musicHaptics: settings.musicHaptics,
            automixEnabled: settings.automixEnabled,
            crossfadeSeconds: settings.crossfadeSeconds,
            mixShape: settings.mixShape,
            replayGainEnabled: settings.replayGainEnabled,
            skipSilenceEnabled: settings.skipSilenceEnabled,
            sponsorBlockEnabled: settings.sponsorBlockEnabled,
            sponsorBlockSkipSegments: settings.sponsorBlockSkipSegments,
            canvasVideoEnabled: settings.canvasVideoEnabled,
            autoRomanize: settings.autoRomanize,
            autoTranslate: settings.autoTranslate,
            translationTargetLanguage: settings.translationTargetLanguage,
            lyricsOffsetMs: settings.lyricsOffsetMs
        )
        let enc = JSONEncoder()
        enc.outputFormatting = [.prettyPrinted, .sortedKeys]
        enc.dateEncodingStrategy = .iso8601
        return try enc.encode(payload)
    }

    public static func restore(
        from data: Data,
        settings: AppSettingsStore = .shared,
        library: LibraryStore = .shared,
        player: PlayerStore = .shared
    ) throws -> String {
        let dec = JSONDecoder()
        dec.dateDecodingStrategy = .iso8601
        let payload = try dec.decode(LastWaveBackupPayload.self, from: data)

        settings.equalizer = payload.equalizer
        settings.addons = payload.addons
        settings.qualityTier = payload.qualityTier
        settings.themeMode = payload.themeMode
        settings.amoledPureBlack = payload.amoledPureBlack
        settings.accentMode = payload.accentMode
        settings.selectedPaletteID = payload.selectedPaletteID
        settings.customAccentHex = payload.customAccentHex
        settings.liquidGlassEnabled = payload.liquidGlassEnabled
        settings.boldUIText = payload.boldUIText
        settings.musicHaptics = payload.musicHaptics
        settings.automixEnabled = payload.automixEnabled
        settings.crossfadeSeconds = payload.crossfadeSeconds
        settings.mixShape = payload.mixShape
        settings.replayGainEnabled = payload.replayGainEnabled
        settings.skipSilenceEnabled = payload.skipSilenceEnabled
        settings.sponsorBlockEnabled = payload.sponsorBlockEnabled
        settings.sponsorBlockSkipSegments = payload.sponsorBlockSkipSegments
        settings.canvasVideoEnabled = payload.canvasVideoEnabled
        settings.autoRomanize = payload.autoRomanize
        settings.autoTranslate = payload.autoTranslate
        settings.translationTargetLanguage = payload.translationTargetLanguage
        settings.lyricsOffsetMs = payload.lyricsOffsetMs

        player.applyEqualizer(payload.equalizer)
        player.applyAudioPreferences()
        MusicHapticsEngine.shared.updateConfig(payload.musicHaptics)

        library.mergeLikedTracks(payload.likedTracks)
        for pl in payload.playlists {
            library.upsertSyncedPlaylist(title: pl.title, subtitle: pl.subtitle, mode: pl.mode, tracks: pl.tracks)
        }
        for q in payload.searchHistory.reversed() { library.recordSearchQuery(q) }
        return "Restored \(payload.playlists.count) playlists, \(payload.likedTracks.count) likes & settings."
    }
}
