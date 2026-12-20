import SwiftUI
import UniformTypeIdentifiers

public struct SettingsView: View {
    @Environment(AppSettingsStore.self) private var settings
    @Environment(PlayerStore.self) private var player
    @Environment(\.dismiss) private var dismiss

    let theme: ResolvedTheme
    @Environment(\.openURL) private var openURL
    @State private var showYTMWebLogin = false
    @State private var showSpotifySync = false
    @State private var showEQSheet = false
    @State private var showBackupExport = false
    @State private var showBackupImport = false
    @State private var backupDocument: LastWaveBackupDocument?
    @State private var backupStatus: String?
    @State private var newAddonName = ""
    @State private var newAddonURL = ""
    @State private var newAddonSecret = ""
    @State private var addonTestStatus: String?
    @State private var lastFmPendingToken: String?
    @State private var lastFmAuthStatus: String?
    @State private var spotifyTokenDraft = ""
    @State private var discordTokenDraft = ""
    @State private var lastFmKeyDraft = ""
    @State private var lastFmSecretDraft = ""
    @State private var lastFmSessionDraft = ""
    @State private var lastFmUserDraft = ""
    @State private var downloadsBytes: Int64 = 0
    @State private var streamCacheBytes: Int64 = 0
    @State private var artworkCacheBytes: Int64 = 0
    @State private var canvasCacheBytes: Int64 = 0

    public var body: some View {
        Form {
            Section("Appearance & Liquid Glass") {
                Picker("Theme", selection: Bindable(settings).themeMode) {
                    ForEach(ThemeMode.allCases) { m in Text(m.label).tag(m) }
                }
                .pickerStyle(.segmented)
                .onChange(of: settings.themeMode) { _, _ in UIHaptics.selection() }
                Toggle("Pure Black AMOLED", isOn: Bindable(settings).amoledPureBlack)
                    .onChange(of: settings.amoledPureBlack) { _, isOn in UIHaptics.toggle(isOn: isOn) }
                Toggle("Liquid Glass Navigation & Surfaces", isOn: Bindable(settings).liquidGlassEnabled)
                    .onChange(of: settings.liquidGlassEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn) }
                Toggle("Bold Text Scaling", isOn: Bindable(settings).boldUIText)
                    .onChange(of: settings.boldUIText) { _, isOn in UIHaptics.toggle(isOn: isOn) }
                Picker("Accent Source", selection: Bindable(settings).accentMode) {
                    ForEach(AccentMode.allCases) { m in Text(m.label).tag(m) }
                }

                VStack(alignment: .leading, spacing: 10) {
                    Text("19 Color Palettes").font(.caption.bold()).foregroundStyle(.secondary)
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 56))], spacing: 10) {
                        ForEach(LastWavePalette.all19) { palette in
                            let selected = settings.selectedPaletteID == palette.id && settings.accentMode == .manual
                            Button {
                                UIHaptics.selection()
                                settings.selectPalette(palette.id, accentHex: palette.accentHex)
                            } label: {
                                VStack(spacing: 4) {
                                    ZStack {
                                        Circle().fill(palette.surface).frame(width: 38, height: 38)
                                        Circle().fill(palette.accent).frame(width: 22, height: 22)
                                        if selected {
                                            Circle().strokeBorder(.primary, lineWidth: 2.5).frame(width: 44, height: 44)
                                        }
                                    }
                                    Text(palette.name.components(separatedBy: " ").first ?? palette.name)
                                        .font(.system(size: 9))
                                        .lineLimit(1)
                                        .foregroundStyle(.primary)
                                }
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .padding(.vertical, 4)
            }

            Section("Audio & Bit-Perfect / Lossless Addons") {
                Toggle("Offline-Only Mode", isOn: Bindable(settings).offlineOnlyMode)
                    .onChange(of: settings.offlineOnlyMode) { _, isOn in UIHaptics.toggle(isOn: isOn) }
                if settings.offlineOnlyMode {
                    Text("Skips network streams, Canvas, SponsorBlock, lyrics fetches, and scrobbling. Plays only downloaded tracks and cached lyrics.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Picker("Streaming Quality Tier", selection: Bindable(settings).qualityTier) {
                    ForEach(AudioQualityTier.allCases) { tier in
                        Text(tier.label).tag(tier)
                    }
                }
                .onChange(of: settings.qualityTier) { _, _ in UIHaptics.selection() }
                Text(settings.qualityTier.subtitle).font(.caption).foregroundStyle(.secondary)

                Toggle("Race Enabled Addons in Parallel", isOn: Bindable(settings).addonRaceEnabled)
                    .onChange(of: settings.addonRaceEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn) }

                ForEach(settings.addons) { addon in
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(addon.name).font(.subheadline.weight(.semibold))
                            Text(addon.url).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                        }
                        Spacer()
                        Button("Test") {
                            UIHaptics.tap()
                            Task {
                                let res = await AddonClient(config: addon).health()
                                switch res {
                                case .ok(let info): addonTestStatus = "\(addon.name): \(info)"; UIHaptics.success()
                                case .unreachable(let r): addonTestStatus = "\(addon.name) unreachable: \(r)"; UIHaptics.error()
                                case .rejected(let r): addonTestStatus = "\(addon.name) rejected: \(r)"; UIHaptics.error()
                                }
                            }
                        }
                        .font(.caption.bold())
                        Toggle("", isOn: Binding(
                            get: { addon.enabled },
                            set: { _ in UIHaptics.toggle(isOn: !addon.enabled); settings.toggleAddon(id: addon.id) }
                        )).labelsHidden()
                    }
                    .swipeActions {
                        Button(role: .destructive) {
                            UIHaptics.warning()
                            settings.removeAddon(id: addon.id)
                        } label: { Label("Delete", systemImage: "trash") }
                    }
                }
                if let addonTestStatus {
                    Text(addonTestStatus).font(.caption).foregroundStyle(theme.accent)
                }
                TextField("Addon Name (e.g. clashflac)", text: $newAddonName)
                TextField("Addon URL (https://...)", text: $newAddonURL)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)
                    .keyboardType(.URL)
                SecureField("Client Secret (Optional HMAC)", text: $newAddonSecret)
                Button("Add HTTP Lossless Addon") {
                    UIHaptics.success()
                    settings.addAddon(name: newAddonName, url: newAddonURL, secret: newAddonSecret)
                    newAddonName = ""; newAddonURL = ""; newAddonSecret = ""
                }
                .disabled(newAddonURL.trimmingCharacters(in: .whitespaces).isEmpty)
            }

            Section("AutoEQ Presets") {
                Button {
                    UIHaptics.tap()
                    showEQSheet = true
                } label: {
                    LabeledContent("15-Band EQ & AutoEQ", value: settings.equalizer.activeAutoEqName ?? settings.equalizer.presetName)
                }
            }

            Section("Canvas Video Backgrounds") {
                Toggle("Spotify-Style Video Canvas", isOn: Bindable(settings).canvasVideoEnabled)
                    .onChange(of: settings.canvasVideoEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn); Task { await player.refreshCanvas() } }
                Toggle("Allow Canvas on Cellular", isOn: Bindable(settings).canvasOnCellular)
            }

            Section("SponsorBlock") {
                Toggle("Skip Non-Music Intros", isOn: Bindable(settings).sponsorBlockEnabled)
                    .onChange(of: settings.sponsorBlockEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn) }
                Toggle("Skip Mid-Track Sponsor Segments", isOn: Bindable(settings).sponsorBlockSkipSegments)
                    .onChange(of: settings.sponsorBlockSkipSegments) { _, isOn in UIHaptics.toggle(isOn: isOn) }
            }

            Section("Audio Engine & Hi-Res") {
                Toggle("Preferred Hi-Res DAC Output", isOn: Bindable(settings).preferredHiResOutput)
                    .onChange(of: settings.preferredHiResOutput) { _, isOn in UIHaptics.toggle(isOn: isOn); player.applyAudioPreferences() }
                Toggle("Automix Transitions", isOn: Bindable(settings).automixEnabled)
                    .onChange(of: settings.automixEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn); player.applyAutomixSettings() }
                Picker("Mix Curve", selection: Bindable(settings).mixShape) {
                    ForEach(MixShape.allCases) { s in Text(s.displayName).tag(s) }
                }
                .onChange(of: settings.mixShape) { _, _ in UIHaptics.selection(); player.applyAutomixSettings() }
                VStack(alignment: .leading) {
                    Text("Crossfade: \(Int(settings.crossfadeSeconds))s")
                    Slider(value: Bindable(settings).crossfadeSeconds, in: 0...12, step: 1)
                        .onChange(of: settings.crossfadeSeconds) { _, _ in UIHaptics.selectionThrottled(minInterval: 0.055); player.applyAutomixSettings() }
                }
                Toggle("RMS Skip Silence", isOn: Bindable(settings).skipSilenceEnabled)
                    .onChange(of: settings.skipSilenceEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn); player.applyAutomixSettings() }
                Toggle("ReplayGain / LUFS Normalization", isOn: Bindable(settings).replayGainEnabled)
                    .onChange(of: settings.replayGainEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn); player.applyAudioPreferences() }
            }

            Section("Haptics (Tactile UI + CoreHaptics Music)") {
                Toggle("UI Touch Haptics", isOn: Bindable(settings).uiHapticsEnabled)
                    .onChange(of: settings.uiHapticsEnabled) { _, isOn in if isOn { UIHaptics.prepare(); UIHaptics.doublePulse() } }
                Button("Test UI Tap") { UIHaptics.firmTap() }
                Toggle("Enable Music Haptics", isOn: Bindable(settings).musicHaptics.enabled)
                    .onChange(of: settings.musicHaptics.enabled) { _, isOn in if isOn { UIHaptics.doublePulse() } else { UIHaptics.toggle(isOn: false) } }
                    .onChange(of: settings.musicHaptics) { _, cfg in MusicHapticsEngine.shared.updateConfig(cfg) }
                Picker("Mode", selection: Bindable(settings).musicHaptics.mode) {
                    ForEach(MusicHapticsMode.allCases) { m in Text(m.label).tag(m) }
                }
                .onChange(of: settings.musicHaptics.mode) { _, _ in UIHaptics.selection() }
                Picker("Intensity", selection: Bindable(settings).musicHaptics.intensity) {
                    ForEach(MusicHapticsIntensity.allCases) { i in Text(i.label).tag(i) }
                }
                .onChange(of: settings.musicHaptics.intensity) { _, _ in UIHaptics.selection() }
                Toggle("Pause in Low Power Mode", isOn: Bindable(settings).musicHaptics.pauseOnLowPowerMode)
                    .onChange(of: settings.musicHaptics.pauseOnLowPowerMode) { _, isOn in UIHaptics.toggle(isOn: isOn) }
                Toggle("Prefer iOS 18 System Music Haptics", isOn: Bindable(settings).musicHaptics.preferSystemMusicHaptics)
                    .onChange(of: settings.musicHaptics.preferSystemMusicHaptics) { _, isOn in UIHaptics.toggle(isOn: isOn) }
                Button("Preview Beat Groove") { UIHaptics.tap(); player.previewMusicHaptics() }
            }

            Section("Lyrics") {
                Toggle("Auto-Romanize Non-Latin", isOn: Bindable(settings).autoRomanize)
                Toggle("Auto-Translate", isOn: Bindable(settings).autoTranslate)
                Picker("Target Language", selection: Bindable(settings).translationTargetLanguage) {
                    Text("English").tag("en")
                    Text("Spanish").tag("es")
                    Text("French").tag("fr")
                    Text("German").tag("de")
                    Text("Italian").tag("it")
                    Text("Portuguese").tag("pt")
                    Text("Japanese").tag("ja")
                    Text("Korean").tag("ko")
                    Text("Chinese (Simplified)").tag("zh-Hans")
                    Text("Hindi").tag("hi")
                    Text("Telugu").tag("te")
                    Text("Tamil").tag("ta")
                    Text("Kannada").tag("kn")
                    Text("Malayalam").tag("ml")
                    Text("Arabic").tag("ar")
                    Text("Russian").tag("ru")
                    Text("Turkish").tag("tr")
                    Text("Indonesian").tag("id")
                }
                .onChange(of: settings.translationTargetLanguage) { _, _ in UIHaptics.selection() }
                Toggle("Bold Lyrics Typography", isOn: Bindable(settings).boldLyricsFont)
                Toggle("Keep Screen Awake in Lyrics / Canvas", isOn: Bindable(settings).keepScreenAwakeInLyrics)
                    .onChange(of: settings.keepScreenAwakeInLyrics) { _, isOn in UIHaptics.toggle(isOn: isOn) }
                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text("Lyrics Font Size")
                        Spacer()
                        Text("\(Int(settings.lyricsFontSize)) pt")
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(.secondary)
                    }
                    Slider(value: Bindable(settings).lyricsFontSize, in: 18...34, step: 1)
                        .onChange(of: settings.lyricsFontSize) { _, _ in UIHaptics.selectionThrottled(minInterval: 0.06) }
                }
                Button("Clear Cached Lyrics") {
                    UIHaptics.warning()
                    Task {
                        await LyricsRepository.shared.clearCache()
                        player.showToast("Lyrics cache cleared")
                    }
                }
            }

            Section("YouTube Music Account") {
                if settings.ytIsConnected {
                    LabeledContent("Signed in", value: settings.ytAccountName ?? "Connected")
                    Button("Sign Out", role: .destructive) {
                        Task {
                            await InnerTubeAuthManager.shared.signOut()
                            await settings.refreshAuthStatuses()
                        }
                    }
                } else {
                    Button("Sign In with YouTube Music") { showYTMWebLogin = true }
                }
            }

            Section("Last.fm & ListenBrainz") {
                LabeledContent("Last.fm", value: settings.lastFmIsConnected ? (settings.lastFmUsername ?? "Connected") : "Not connected")
                TextField("API Key", text: $lastFmKeyDraft).autocorrectionDisabled().textInputAutocapitalization(.never)
                SecureField("API Secret", text: $lastFmSecretDraft)
                SecureField("Session Key", text: $lastFmSessionDraft)
                TextField("Username", text: $lastFmUserDraft).autocorrectionDisabled().textInputAutocapitalization(.never)
                Button("Authorize Last.fm in Browser") {
                    UIHaptics.tap()
                    Task {
                        if let tok = await LastFmClient.shared.fetchAuthToken(apiKey: lastFmKeyDraft, apiSecret: lastFmSecretDraft),
                           let url = URL(string: "https://www.last.fm/api/auth/?api_key=\(lastFmKeyDraft)&token=\(tok)") {
                            lastFmPendingToken = tok
                            lastFmAuthStatus = "Approve in browser, then tap Complete Last.fm Login."
                            openURL(url)
                        } else {
                            UIHaptics.error()
                            lastFmAuthStatus = "Could not fetch Last.fm auth token. Check API key/secret."
                        }
                    }
                }
                if let pendingTok = lastFmPendingToken {
                    Button("Complete Last.fm Login") {
                        UIHaptics.tap()
                        Task {
                            if let res = await LastFmClient.shared.exchangeSession(apiKey: lastFmKeyDraft, apiSecret: lastFmSecretDraft, token: pendingTok) {
                                await settings.saveLastFmCredentials(apiKey: lastFmKeyDraft, apiSecret: lastFmSecretDraft, sessionKey: res.sessionKey, username: res.username)
                                lastFmPendingToken = nil
                                lastFmAuthStatus = "Connected as \(res.username)"
                                UIHaptics.success()
                            } else {
                                lastFmAuthStatus = "Authorization not completed yet."
                                UIHaptics.error()
                            }
                        }
                    }
                }
                if let lastFmAuthStatus {
                    Text(lastFmAuthStatus).font(.caption).foregroundStyle(.secondary)
                }
                Button("Save Last.fm Credentials") {
                    UIHaptics.success()
                    Task { await settings.saveLastFmCredentials(apiKey: lastFmKeyDraft, apiSecret: lastFmSecretDraft, sessionKey: lastFmSessionDraft, username: lastFmUserDraft) }
                }
                SecureField("ListenBrainz User Token", text: Bindable(settings).listenBrainzToken)
            }

            Section("Spotify Account & Library Sync") {
                LabeledContent("Status", value: SpotifyAuthManager.shared.isConnected ? SpotifyAuthManager.shared.authMode.label : "Not connected")
                Button("Open Spotify Login & Library Sync") {
                    UIHaptics.tap()
                    showSpotifySync = true
                }
                SecureField("Quick Bearer Token Paste (Optional)", text: $spotifyTokenDraft)
                Button("Save Spotify Token") {
                    UIHaptics.success()
                    SpotifyAuthManager.shared.saveBearerToken(spotifyTokenDraft)
                    settings.saveSpotifyToken(spotifyTokenDraft)
                    spotifyTokenDraft = ""
                }
            }

            Section("Discord Rich Presence (Gateway WS)") {
                Toggle("Enable Rich Presence", isOn: Bindable(settings).discordPresenceEnabled)
                Toggle("Show When Paused (10m TTL)", isOn: Bindable(settings).discordShowWhenPaused)
                LabeledContent("Status", value: settings.discordIsConnected ? "Connected" : "Idle")
                SecureField("Discord Token (stored in Keychain)", text: $discordTokenDraft)
                Button("Save Token & Connect") {
                    UIHaptics.success()
                    Task {
                        await settings.saveDiscordToken(discordTokenDraft)
                        discordTokenDraft = ""
                        await DiscordPresenceClient.shared.update(state: player.state, enabled: settings.discordPresenceEnabled, showWhenPaused: settings.discordShowWhenPaused)
                    }
                }
            }

            Section("Listen Together Server") {
                TextField("WebSocket URL", text: Bindable(settings).jamServerURL)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)
            }

            Section("Storage & Cache Manager") {
                LabeledContent("Offline Downloads (Kept)", value: formatBytes(downloadsBytes))
                LabeledContent("Temp Stream Cache", value: formatBytes(streamCacheBytes))
                LabeledContent("Artwork URLCache", value: formatBytes(artworkCacheBytes))
                LabeledContent("Canvas Video Cache", value: formatBytes(canvasCacheBytes))
                Button("Clear Stream Cache") {
                    UIHaptics.warning()
                    clearStreamCache()
                    refreshStorageSizes()
                    player.showToast("Stream cache cleared")
                }
                Button("Clear Artwork Cache") {
                    UIHaptics.warning()
                    URLCache.shared.removeAllCachedResponses()
                    refreshStorageSizes()
                    player.showToast("Artwork cache cleared")
                }
                Button("Clear Canvas Cache") {
                    UIHaptics.warning()
                    Task {
                        await CanvasRepository.shared.clearCache()
                        refreshStorageSizes()
                        player.showToast("Canvas cache cleared")
                    }
                }
                Button("Clear All Caches (Keep Downloads)", role: .destructive) {
                    UIHaptics.warning()
                    clearStreamCache()
                    URLCache.shared.removeAllCachedResponses()
                    Task {
                        await CanvasRepository.shared.clearCache()
                        await LyricsRepository.shared.clearCache()
                        refreshStorageSizes()
                        player.showToast("All caches cleared")
                    }
                }
            }

            Section("Backup & Restore (Sideload-Safe)") {
                Button("Export Library & Settings Backup") {
                    UIHaptics.tap()
                    do {
                        let data = try BackupService.exportData()
                        backupDocument = LastWaveBackupDocument(data: data)
                        showBackupExport = true
                    } catch {
                        UIHaptics.error()
                        backupStatus = "Export failed: \(error.localizedDescription)"
                    }
                }
                Button("Restore from Backup JSON") {
                    UIHaptics.tap()
                    showBackupImport = true
                }
                if let backupStatus {
                    Text(backupStatus).font(.caption).foregroundStyle(theme.accent)
                }
            }

            Section("About") {
                LabeledContent("Version", value: "5.2.1 (33)")
                LabeledContent("Engine", value: "AVAudioEngine Dual-Deck + CoreHaptics vDSP")
                LabeledContent("Bundle ID", value: "com.lastwave.ios")
            }
        }
        .navigationTitle("Settings")
        .task { refreshStorageSizes() }
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        .sheet(isPresented: $showEQSheet) {
            NavigationStack { EqualizerView(theme: theme) }
        }
        .fileExporter(
            isPresented: $showBackupExport,
            document: backupDocument,
            contentType: .json,
            defaultFilename: "LastWave-Backup.json"
        ) { res in
            switch res {
            case .success: UIHaptics.success(); backupStatus = "Backup saved successfully."
            case .failure(let err): UIHaptics.error(); backupStatus = "Save failed: \(err.localizedDescription)"
            }
        }
        .fileImporter(isPresented: $showBackupImport, allowedContentTypes: [.json]) { res in
            guard case .success(let url) = res else { return }
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            do {
                let data = try Data(contentsOf: url)
                let msg = try BackupService.restore(from: data)
                UIHaptics.success()
                backupStatus = msg
            } catch {
                UIHaptics.error()
                backupStatus = "Restore failed: \(error.localizedDescription)"
            }
        }
        .sheet(isPresented: $showSpotifySync) {
            NavigationStack { SpotifyLoginView(theme: theme) }
        }
        .sheet(isPresented: $showYTMWebLogin, onDismiss: { player.hidePlaybackChrome = false }) {
            NavigationStack {
                YouTubeSignInView { showYTMWebLogin = false; player.hidePlaybackChrome = false }
                    .onAppear { player.hidePlaybackChrome = true }
                    .navigationTitle("YouTube Music Sign In")
                    .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { showYTMWebLogin = false } } }
            }
        }
    }

    private func formatBytes(_ bytes: Int64) -> String {
        ByteCountFormatter.string(fromByteCount: max(0, bytes), countStyle: .file)
    }

    private func refreshStorageSizes() {
        let dlURL = DownloadManager.downloadsDirectory()
        let streamURL = FileManager.default.temporaryDirectory.appendingPathComponent("LastWaveStreamCache", isDirectory: true)
        let canvasURL = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first?.appendingPathComponent("LastWaveCanvasCache.json")
        artworkCacheBytes = Int64(URLCache.shared.currentDiskUsage)
        Task {
            let sizes = await Task.detached(priority: .utility) {
                let dl = Self.storageSize(at: dlURL)
                let st = Self.storageSize(at: streamURL)
                let cv = canvasURL.map { Self.storageSize(at: $0) } ?? 0
                return (dl, st, cv)
            }.value
            downloadsBytes = sizes.0
            streamCacheBytes = sizes.1
            canvasCacheBytes = sizes.2
        }
    }

    private func clearStreamCache() {
        let fm = FileManager.default
        let streamURL = fm.temporaryDirectory.appendingPathComponent("LastWaveStreamCache", isDirectory: true)
        if fm.fileExists(atPath: streamURL.path) {
            try? fm.removeItem(at: streamURL)
        }
    }

    nonisolated private static func storageSize(at url: URL) -> Int64 {
        let fm = FileManager.default
        var isDir: ObjCBool = false
        guard fm.fileExists(atPath: url.path, isDirectory: &isDir) else { return 0 }
        if !isDir.boolValue {
            let attrs = try? fm.attributesOfItem(atPath: url.path)
            return (attrs?[.size] as? NSNumber)?.int64Value ?? 0
        }
        guard let enumerator = fm.enumerator(at: url, includingPropertiesForKeys: [.fileSizeKey, .isRegularFileKey], options: [.skipsHiddenFiles]) else { return 0 }
        var total: Int64 = 0
        for case let fileURL as URL in enumerator {
            if let values = try? fileURL.resourceValues(forKeys: [.fileSizeKey, .isRegularFileKey]),
               values.isRegularFile == true,
               let sz = values.fileSize {
                total += Int64(sz)
            }
        }
        return total
    }
}
