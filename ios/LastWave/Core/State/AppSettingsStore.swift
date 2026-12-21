import Foundation
import Observation

@MainActor
@Observable
public final class AppSettingsStore {
    public static let shared = AppSettingsStore()

    private let defaults: UserDefaults

    // Theme
    public var themeMode: ThemeMode { didSet { defaults.set(themeMode.rawValue, forKey: "lw_themeMode") } }
    public var amoledPureBlack: Bool { didSet { defaults.set(amoledPureBlack, forKey: "lw_amoled") } }
    public var accentMode: AccentMode { didSet { defaults.set(accentMode.rawValue, forKey: "lw_accentMode") } }
    public var selectedPaletteID: String { didSet { defaults.set(selectedPaletteID, forKey: "lw_palette_id") } }
    public var customAccentHex: String { didSet { defaults.set(customAccentHex, forKey: "lw_accent_hex") } }
    public var liquidGlassEnabled: Bool { didSet { defaults.set(liquidGlassEnabled, forKey: "lw_liquidGlass") } }
    public var boldUIText: Bool { didSet { defaults.set(boldUIText, forKey: "lw_bold_ui_text") } }
    public var uiHapticsEnabled: Bool { didSet { defaults.set(uiHapticsEnabled, forKey: "lw_ui_haptics") } }
    public var offlineOnlyMode: Bool { didSet { defaults.set(offlineOnlyMode, forKey: "lw_offline_only") } }
    public var hasCompletedOnboarding: Bool { didSet { defaults.set(hasCompletedOnboarding, forKey: "lw_has_completed_onboarding") } }
    public var selectedDeviceID: String {
        didSet {
            defaults.set(selectedDeviceID, forKey: "lw_selected_device_id")
            MusicHapticsEngine.shared.setHighRefreshEnabled(proMotionHighRefreshEnabled && layoutProfile().isProMotion)
        }
    }
    public var autoDownloadLiked: Bool { didSet { defaults.set(autoDownloadLiked, forKey: "lw_auto_download_liked") } }
    public var autoDownloadPinnedPlaylists: Bool { didSet { defaults.set(autoDownloadPinnedPlaylists, forKey: "lw_auto_download_pinned") } }
    public var perOutputLyricsOffsetEnabled: Bool { didSet { defaults.set(perOutputLyricsOffsetEnabled, forKey: "lw_per_output_lyrics_offset_on") } }
    public var perOutputLyricsOffsetsMs: [String: Int] { didSet { saveCodable(perOutputLyricsOffsetsMs, key: "lw_per_output_lyrics_offsets") } }
    public var musicPlaybackSpeed: Float { didSet { defaults.set(musicPlaybackSpeed, forKey: "lw_music_speed") } }
    public var podcastPlaybackSpeed: Float { didSet { defaults.set(podcastPlaybackSpeed, forKey: "lw_podcast_speed") } }
    public var spectrumVisualizerEnabled: Bool { didSet { defaults.set(spectrumVisualizerEnabled, forKey: "lw_spectrum_enabled") } }
    public var proMotionHighRefreshEnabled: Bool {
        didSet {
            defaults.set(proMotionHighRefreshEnabled, forKey: "lw_promotion_120hz")
            MusicHapticsEngine.shared.setHighRefreshEnabled(proMotionHighRefreshEnabled && layoutProfile().isProMotion)
        }
    }

    // Audio
    public var qualityTier: AudioQualityTier { didSet { defaults.set(qualityTier.rawValue, forKey: "lw_quality_tier") } }
    public var downloadQualityTier: AudioQualityTier { didSet { defaults.set(downloadQualityTier.rawValue, forKey: "lw_download_quality_tier") } }
    public var wifiOnlyDownloads: Bool { didSet { defaults.set(wifiOnlyDownloads, forKey: "lw_wifi_only_downloads") } }
    public var autoResumeOnLaunch: Bool { didSet { defaults.set(autoResumeOnLaunch, forKey: "lw_auto_resume_launch") } }
    public var clipboardLinkPromptEnabled: Bool { didSet { defaults.set(clipboardLinkPromptEnabled, forKey: "lw_clipboard_prompt") } }
    public var lowPowerCanvasPause: Bool { didSet { defaults.set(lowPowerCanvasPause, forKey: "lw_low_power_canvas") } }
    public var perOutputEQEnabled: Bool { didSet { defaults.set(perOutputEQEnabled, forKey: "lw_per_output_eq") } }
    public var perOutputEQProfiles: [String: PerOutputEQProfile] { didSet { saveCodable(perOutputEQProfiles, key: "lw_per_output_eq_profiles") } }
    public var addons: [AddonConfig] { didSet { saveCodable(addons, key: "lw_addons") } }
    public var addonRaceEnabled: Bool { didSet { defaults.set(addonRaceEnabled, forKey: "lw_addon_race") } }
    public var sponsorBlockSkipSegments: Bool { didSet { defaults.set(sponsorBlockSkipSegments, forKey: "lw_sponsorblock_segments") } }
    public var crossfadeSeconds: Double { didSet { defaults.set(crossfadeSeconds, forKey: "lw_crossfade") } }
    public var automixEnabled: Bool { didSet { defaults.set(automixEnabled, forKey: "lw_automix") } }
    public var gaplessAlbumProtect: Bool { didSet { defaults.set(gaplessAlbumProtect, forKey: "lw_gapless_album_protect") } }
    public var smartShuffleEnabled: Bool { didSet { defaults.set(smartShuffleEnabled, forKey: "lw_smart_shuffle") } }
    public var blockedTracks: [BlockedTrackEntry] { didSet { saveCodable(blockedTracks, key: "lw_blocked_tracks") } }
    public var trackBookmarks: [TrackBookmark] { didSet { saveCodable(trackBookmarks, key: "lw_track_bookmarks") } }
    public var mixShape: MixShape { didSet { defaults.set(mixShape.rawValue, forKey: "lw_mix_shape") } }
    public var skipSilenceEnabled: Bool { didSet { defaults.set(skipSilenceEnabled, forKey: "lw_skip_silence") } }
    public var replayGainEnabled: Bool { didSet { defaults.set(replayGainEnabled, forKey: "lw_replay_gain") } }
    public var volumeBoostDb: Double { didSet { defaults.set(volumeBoostDb, forKey: "lw_volume_boost_db") } }
    public var playbackStreamMode: PlaybackStreamMode { didSet { defaults.set(playbackStreamMode.rawValue, forKey: "lw_stream_mode") } }
    public var preferredHiResOutput: Bool { didSet { defaults.set(preferredHiResOutput, forKey: "lw_hires_output") } }
    public var sponsorBlockEnabled: Bool { didSet { defaults.set(sponsorBlockEnabled, forKey: "lw_sponsorblock") } }
    public var canvasVideoEnabled: Bool { didSet { defaults.set(canvasVideoEnabled, forKey: "lw_canvas_video") } }
    public var canvasOnCellular: Bool { didSet { defaults.set(canvasOnCellular, forKey: "lw_canvas_cellular") } }

    // Haptics
    public var musicHaptics: MusicHapticsConfig { didSet { saveCodable(musicHaptics, key: "lw_music_haptics") } }

    // Equalizer
    public var equalizer: EqualizerSettings { didSet { saveCodable(equalizer, key: "lw_eq_settings") } }

    // Lyrics
    public var lyricsOffsetMs: Int { didSet { defaults.set(lyricsOffsetMs, forKey: "lw_lyrics_offset") } }
    public var autoRomanize: Bool { didSet { defaults.set(autoRomanize, forKey: "lw_auto_romanize") } }
    public var autoTranslate: Bool { didSet { defaults.set(autoTranslate, forKey: "lw_auto_translate") } }
    public var translationTargetLanguage: String { didSet { defaults.set(translationTargetLanguage, forKey: "lw_trans_lang") } }
    public var boldLyricsFont: Bool { didSet { defaults.set(boldLyricsFont, forKey: "lw_bold_lyrics") } }
    public var keepScreenAwakeInLyrics: Bool { didSet { defaults.set(keepScreenAwakeInLyrics, forKey: "lw_keep_awake_lyrics") } }
    public var lyricsFontSize: Double { didSet { defaults.set(lyricsFontSize, forKey: "lw_lyrics_font_size") } }

    // Integrations
    public var ytAccountName: String?
    public var ytChannelHandle: String?
    public var ytIsConnected: Bool = false
    public var lastFmUsername: String? { didSet { defaults.set(lastFmUsername, forKey: "lw_lastfm_user") } }
    public var lastFmIsConnected: Bool = false
    public var spotifyIsConnected: Bool = false
    public var listenBrainzToken: String { didSet { KeychainHelper.set(listenBrainzToken, account: "listenbrainz_token") } }
    public var discordPresenceEnabled: Bool { didSet { defaults.set(discordPresenceEnabled, forKey: "lw_discord_enabled") } }
    public var discordShowWhenPaused: Bool { didSet { defaults.set(discordShowWhenPaused, forKey: "lw_discord_paused") } }
    public var discordIsConnected: Bool = false
    public var jamServerURL: String { didSet { defaults.set(jamServerURL, forKey: "lw_jam_server") } }
    public var jamDisplayName: String { didSet { defaults.set(jamDisplayName, forKey: "lw_jam_name") } }

    public init() {
        let d = UserDefaults(suiteName: SharedConstants.appGroupID) ?? .standard
        self.defaults = d
        self.themeMode = ThemeMode(rawValue: d.string(forKey: "lw_themeMode") ?? "") ?? .dark
        self.amoledPureBlack = d.bool(forKey: "lw_amoled")
        self.accentMode = AccentMode(rawValue: d.string(forKey: "lw_accentMode") ?? "") ?? .dynamic
        self.selectedPaletteID = d.string(forKey: "lw_palette_id") ?? "lastwave"
        self.customAccentHex = d.string(forKey: "lw_accent_hex") ?? "#C9FB00"
        self.liquidGlassEnabled = d.object(forKey: "lw_liquidGlass") as? Bool ?? true
        self.boldUIText = d.bool(forKey: "lw_bold_ui_text")
        self.uiHapticsEnabled = d.object(forKey: "lw_ui_haptics") as? Bool ?? true
        self.offlineOnlyMode = d.bool(forKey: "lw_offline_only")
        self.hasCompletedOnboarding = d.bool(forKey: "lw_has_completed_onboarding")
        self.selectedDeviceID = d.string(forKey: "lw_selected_device_id") ?? DeviceCatalog.detectedSpec().machineIdentifier
        self.autoDownloadLiked = d.bool(forKey: "lw_auto_download_liked")
        self.autoDownloadPinnedPlaylists = d.bool(forKey: "lw_auto_download_pinned")
        self.perOutputLyricsOffsetEnabled = d.object(forKey: "lw_per_output_lyrics_offset_on") as? Bool ?? true
        self.perOutputLyricsOffsetsMs = Self.loadCodable([String: Int].self, key: "lw_per_output_lyrics_offsets", from: d) ?? [:]
        self.musicPlaybackSpeed = d.object(forKey: "lw_music_speed") as? Float ?? 1.0
        self.podcastPlaybackSpeed = d.object(forKey: "lw_podcast_speed") as? Float ?? 1.5
        self.spectrumVisualizerEnabled = d.object(forKey: "lw_spectrum_enabled") as? Bool ?? true
        self.proMotionHighRefreshEnabled = d.object(forKey: "lw_promotion_120hz") as? Bool ?? true
        self.qualityTier = AudioQualityTier(rawValue: d.string(forKey: "lw_quality_tier") ?? "") ?? .hiResLossless
        self.downloadQualityTier = AudioQualityTier(rawValue: d.string(forKey: "lw_download_quality_tier") ?? "") ?? .cdLossless
        self.wifiOnlyDownloads = d.bool(forKey: "lw_wifi_only_downloads")
        self.autoResumeOnLaunch = d.bool(forKey: "lw_auto_resume_launch")
        self.clipboardLinkPromptEnabled = d.object(forKey: "lw_clipboard_prompt") as? Bool ?? true
        self.lowPowerCanvasPause = d.object(forKey: "lw_low_power_canvas") as? Bool ?? true
        self.perOutputEQEnabled = d.bool(forKey: "lw_per_output_eq")
        self.perOutputEQProfiles = Self.loadCodable([String: PerOutputEQProfile].self, key: "lw_per_output_eq_profiles", from: d) ?? [:]
        self.addons = Self.loadCodable([AddonConfig].self, key: "lw_addons", from: d) ?? []
        self.addonRaceEnabled = d.object(forKey: "lw_addon_race") as? Bool ?? true
        self.sponsorBlockSkipSegments = d.object(forKey: "lw_sponsorblock_segments") as? Bool ?? true
        self.crossfadeSeconds = d.object(forKey: "lw_crossfade") as? Double ?? 6.0
        self.automixEnabled = d.object(forKey: "lw_automix") as? Bool ?? true
        self.gaplessAlbumProtect = d.object(forKey: "lw_gapless_album_protect") as? Bool ?? true
        self.smartShuffleEnabled = d.object(forKey: "lw_smart_shuffle") as? Bool ?? true
        self.blockedTracks = Self.loadCodable([BlockedTrackEntry].self, key: "lw_blocked_tracks", from: d) ?? []
        self.trackBookmarks = Self.loadCodable([TrackBookmark].self, key: "lw_track_bookmarks", from: d) ?? []
        self.mixShape = MixShape(rawValue: d.string(forKey: "lw_mix_shape") ?? "") ?? .equalPower
        self.skipSilenceEnabled = d.bool(forKey: "lw_skip_silence")
        self.replayGainEnabled = d.object(forKey: "lw_replay_gain") as? Bool ?? false
        self.volumeBoostDb = min(6.0, max(0.0, d.object(forKey: "lw_volume_boost_db") as? Double ?? 0.0))
        self.playbackStreamMode = PlaybackStreamMode(rawValue: d.string(forKey: "lw_stream_mode") ?? "") ?? .auto
        self.preferredHiResOutput = d.object(forKey: "lw_hires_output") as? Bool ?? true
        self.sponsorBlockEnabled = d.object(forKey: "lw_sponsorblock") as? Bool ?? true
        self.canvasVideoEnabled = d.object(forKey: "lw_canvas_video") as? Bool ?? true
        self.canvasOnCellular = d.bool(forKey: "lw_canvas_cellular")
        self.musicHaptics = Self.loadCodable(MusicHapticsConfig.self, key: "lw_music_haptics", from: d) ?? MusicHapticsConfig()
        self.equalizer = Self.loadCodable(EqualizerSettings.self, key: "lw_eq_settings", from: d) ?? EqualizerSettings()
        self.lyricsOffsetMs = d.integer(forKey: "lw_lyrics_offset")
        self.autoRomanize = d.bool(forKey: "lw_auto_romanize")
        self.autoTranslate = d.bool(forKey: "lw_auto_translate")
        self.translationTargetLanguage = d.string(forKey: "lw_trans_lang") ?? "en"
        self.boldLyricsFont = d.bool(forKey: "lw_bold_lyrics")
        self.keepScreenAwakeInLyrics = d.object(forKey: "lw_keep_awake_lyrics") as? Bool ?? true
        self.lyricsFontSize = d.object(forKey: "lw_lyrics_font_size") as? Double ?? 24.0
        self.lastFmUsername = d.string(forKey: "lw_lastfm_user")
        self.listenBrainzToken = KeychainHelper.get(account: "listenbrainz_token") ?? ""
        self.discordPresenceEnabled = d.bool(forKey: "lw_discord_enabled")
        self.discordShowWhenPaused = d.bool(forKey: "lw_discord_paused")
        self.jamServerURL = d.string(forKey: "lw_jam_server") ?? JamClient.defaultWSURL
        self.jamDisplayName = d.string(forKey: "lw_jam_name") ?? "Listener"
        self.spotifyIsConnected = !(KeychainHelper.get(account: "spotify_personal_token") ?? "").isEmpty
        self.lastFmIsConnected = !(KeychainHelper.get(account: "lastfm_session_key") ?? "").isEmpty
        Task { await refreshAuthStatuses() }
    }

    public func refreshAuthStatuses() async {
        let conn = await InnerTubeAuthManager.shared.currentConnection()
        ytIsConnected = conn.isConnected
        ytAccountName = conn.isConnected ? conn.accountName : nil
        ytChannelHandle = conn.channelHandle
        discordIsConnected = await DiscordPresenceClient.shared.connectionStatus()
    }

    public func selectPalette(_ id: String, accentHex: String? = nil) {
        selectedPaletteID = id
        accentMode = .manual
        if let hex = accentHex { customAccentHex = hex }
    }

    public func toggleMusicHaptics() {
        var cfg = musicHaptics
        cfg.enabled.toggle()
        musicHaptics = cfg
    }

    public func addAddon(name: String, url: String, secret: String? = nil) {
        let normalized = AddonClient.normalizeBase(url)
        guard !normalized.isEmpty else { return }
        let label = name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "Lossless Addon" : name.trimmingCharacters(in: .whitespacesAndNewlines)
        addons.append(AddonConfig(name: label, url: normalized, enabled: true, clientSecret: (secret?.isEmpty == false ? secret : nil)))
        Task { await LosslessMusicService.shared.invalidateCache() }
    }

    public func toggleAddon(id: String) {
        guard let idx = addons.firstIndex(where: { $0.id == id }) else { return }
        addons[idx].enabled.toggle()
        Task { await LosslessMusicService.shared.invalidateCache() }
    }

    public func removeAddon(id: String) {
        addons.removeAll { $0.id == id }
        Task { await LosslessMusicService.shared.invalidateCache() }
    }

    public func moveAddon(from source: IndexSet, to destination: Int) {
        var next = addons
        var moving: [AddonConfig] = []
        for idx in source.sorted(by: >) {
            if next.indices.contains(idx) { moving.insert(next.remove(at: idx), at: 0) }
        }
        let adjusted = max(0, min(next.count, destination - source.filter { $0 < destination }.count))
        next.insert(contentsOf: moving, at: adjusted)
        addons = next
        Task { await LosslessMusicService.shared.invalidateCache() }
    }

    public func saveOutputEQProfile(routeName: String, settings eq: EqualizerSettings) {
        let key = routeName.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !key.isEmpty else { return }
        perOutputEQProfiles[key] = PerOutputEQProfile(routeName: routeName, from: eq)
    }

    public func outputEQProfile(for routeName: String) -> PerOutputEQProfile? {
        let key = routeName.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return perOutputEQProfiles[key]
    }

    public func selectedDeviceSpec() -> AppleDeviceSpec {
        DeviceCatalog.spec(for: selectedDeviceID) ?? DeviceCatalog.detectedSpec()
    }

    public func layoutProfile() -> DeviceLayoutProfile {
        selectedDeviceSpec().layoutProfile
    }

    public func lyricsOffsetMs(forRoute routeName: String) -> Int {
        let key = routeName.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return perOutputLyricsOffsetsMs[key] ?? 0
    }

    public func setLyricsOffsetMs(_ ms: Int, forRoute routeName: String) {
        let key = routeName.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !key.isEmpty else { return }
        perOutputLyricsOffsetsMs[key] = max(-3000, min(3000, ms))
    }

    public func isTrackBlocked(_ track: PlayableTrack) -> Bool {
        let key = DuplicateFinder.normalizedKey(for: track)
        return blockedTracks.contains { $0.key == key }
    }

    public func blockTrack(_ track: PlayableTrack) {
        let entry = BlockedTrackEntry(track: track)
        guard !blockedTracks.contains(where: { $0.key == entry.key }) else { return }
        blockedTracks.insert(entry, at: 0)
    }

    public func unblockTrack(key: String) {
        blockedTracks.removeAll { $0.key == key }
    }

    public func bookmarks(for track: PlayableTrack) -> [TrackBookmark] {
        let key = DuplicateFinder.normalizedKey(for: track)
        return trackBookmarks.filter { $0.trackKey == key }.sorted { $0.positionMs < $1.positionMs }
    }

    public func addBookmark(track: PlayableTrack, positionMs: Int64, note: String) {
        let clean = note.trimmingCharacters(in: .whitespacesAndNewlines)
        let entry = TrackBookmark(
            trackKey: DuplicateFinder.normalizedKey(for: track),
            trackTitle: track.title,
            trackArtist: track.artist,
            positionMs: max(0, positionMs),
            note: clean.isEmpty ? "Bookmark" : clean
        )
        trackBookmarks.insert(entry, at: 0)
    }

    public func removeBookmark(id: String) {
        trackBookmarks.removeAll { $0.id == id }
    }

    public func updateEqualizer(_ settings: EqualizerSettings) {
        equalizer = settings
    }

    public func saveUserEqPreset(name: String) -> Bool {
        let clean = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty, clean.count <= EqualizerConstants.maxPresetNameLength,
              equalizer.userPresets.count < EqualizerConstants.maxUserPresets else { return false }
        var next = equalizer
        next.userPresets.removeAll { $0.name.lowercased() == clean.lowercased() }
        next.userPresets.append(EqPreset(name: clean, gainsDb: next.gainsDb))
        next.presetName = clean
        equalizer = next
        return true
    }

    public func deleteUserEqPreset(name: String) {
        var next = equalizer
        next.userPresets.removeAll { $0.name == name }
        if next.presetName == name { next.presetName = EqualizerConstants.customName }
        equalizer = next
    }

    public func applyAutoEq(name: String, peq: PeqSettings) {
        var next = equalizer
        next.enabled = true
        next.activeAutoEqName = name
        next.presetName = name
        next.peqFilters = peq.filters
        next.preampDb = Float(peq.preampDb)
        next.gainsDb = PeqMath.fitTo15Bands(peq)
        equalizer = next
    }

    public func saveSpotifyToken(_ token: String) {
        let trimmed = token.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty { KeychainHelper.delete(account: "spotify_personal_token"); spotifyIsConnected = false }
        else { KeychainHelper.set(trimmed, account: "spotify_personal_token"); spotifyIsConnected = true }
    }

    public func spotifyToken() -> String? { KeychainHelper.get(account: "spotify_personal_token") }

    public func saveLastFmCredentials(apiKey: String, apiSecret: String, sessionKey: String, username: String) async {
        await LastFmClient.shared.saveCredentials(apiKey: apiKey, apiSecret: apiSecret, sessionKey: sessionKey)
        lastFmUsername = username
        lastFmIsConnected = !sessionKey.isEmpty
    }

    public func saveDiscordToken(_ token: String) async {
        await DiscordPresenceClient.shared.saveToken(token)
        discordIsConnected = await DiscordPresenceClient.shared.connectionStatus()
    }

    private func saveCodable<T: Encodable>(_ value: T, key: String) {
        if let data = try? JSONEncoder().encode(value) { defaults.set(data, forKey: key) }
    }

    private static func loadCodable<T: Decodable>(_ type: T.Type, key: String, from defaults: UserDefaults) -> T? {
        guard let data = defaults.data(forKey: key) else { return nil }
        return try? JSONDecoder().decode(T.self, from: data)
    }
}

/// Alias exposing SettingsStore name for UI bindings.
public typealias SettingsStore = AppSettingsStore
