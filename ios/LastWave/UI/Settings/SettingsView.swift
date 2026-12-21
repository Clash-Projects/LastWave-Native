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
    @State private var showOnboarding = false
    @State private var showDiagnostics = false
    @State private var showDownloadManager = false
    @State private var showBackupExport = false
    @State private var showBackupImport = false
    @State private var backupDocument: LastWaveBackupDocument?
    @State private var backupStatus: String?
    @State private var newAddonName = ""
    @State private var newAddonURL = ""
    @State private var newAddonSecret = ""
    @State private var addonTestStatus: String?
    @State private var showAddonFileImporter = false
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
        let accentFg = theme.accentOnSurface
        Form {
            Section("Device Profile & Setup") {
                let spec = settings.selectedDeviceSpec()
                LabeledContent("Active Device", value: spec.marketingName)
                LabeledContent("Hardware", value: "\(spec.chip) · \(spec.screenBadge)")
                    .font(.caption)
                NavigationLink {
                    DevicePickerView(theme: theme)
                } label: {
                    Label("Change Apple Device", systemImage: spec.family == .iPad ? "ipad" : "iphone")
                        .foregroundStyle(accentFg)
                }
                Button("Re-run Setup Onboarding") {
                    UIHaptics.tap()
                    showOnboarding = true
                }
                .foregroundStyle(accentFg)
            }
            .listRowBackground(theme.surface)

            Section("Appearance & Liquid Glass") {
                Picker("Theme", selection: Bindable(settings).themeMode) {
                    ForEach(ThemeMode.allCases) { m in Text(m.label).tag(m) }
                }
                .pickerStyle(.segmented)
                .onChange(of: settings.themeMode) { _, _ in UIHaptics.selection() }

                Toggle("Pure Black AMOLED", isOn: Bindable(settings).amoledPureBlack)
                    .tint(accentFg)
                    .onChange(of: settings.amoledPureBlack) { _, isOn in UIHaptics.toggle(isOn: isOn) }

                Toggle("Liquid Glass Navigation & Surfaces", isOn: Bindable(settings).liquidGlassEnabled)
                    .tint(accentFg)
                    .onChange(of: settings.liquidGlassEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn) }

                Toggle("Bold Text Scaling", isOn: Bindable(settings).boldUIText)
                    .tint(accentFg)
                    .onChange(of: settings.boldUIText) { _, isOn in UIHaptics.toggle(isOn: isOn) }

                let specSupports120 = settings.layoutProfile().isProMotion
                Toggle("ProMotion 120Hz Animations", isOn: Bindable(settings).proMotionHighRefreshEnabled)
                    .tint(accentFg)
                    .disabled(!specSupports120)
                    .onChange(of: settings.proMotionHighRefreshEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn) }
                Text(specSupports120
                    ? (settings.proMotionHighRefreshEnabled ? "120Hz wave & visualizer pacing (drops to 60Hz in Low Power Mode)." : "Capped at 60Hz to save battery.")
                    : "Your selected device uses a 60Hz display.")
                    .font(.caption)
                    .foregroundStyle(.secondary)

                Picker("Accent Source", selection: Bindable(settings).accentMode) {
                    ForEach(AccentMode.allCases) { m in Text(m.label).tag(m) }
                }

                VStack(alignment: .leading, spacing: 10) {
                    Text("19 Color Palettes")
                        .font(.caption.bold())
                        .foregroundStyle(.secondary)
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 56), spacing: 8)], spacing: 10) {
                        ForEach(LastWavePalette.all19) { palette in
                            let selected = settings.selectedPaletteID == palette.id && settings.accentMode == .manual
                            Button {
                                UIHaptics.selection()
                                settings.selectPalette(palette.id, accentHex: palette.accentHex)
                            } label: {
                                VStack(spacing: 4) {
                                    ZStack {
                                        Circle()
                                            .fill(palette.surface)
                                            .frame(width: 38, height: 38)
                                        Circle()
                                            .fill(palette.accent)
                                            .frame(width: 22, height: 22)
                                        if selected {
                                            Circle()
                                                .strokeBorder(accentFg, lineWidth: 2.5)
                                                .frame(width: 44, height: 44)
                                        }
                                    }
                                    Text(palette.name.components(separatedBy: " ").first ?? palette.name)
                                        .font(.system(size: 10, weight: selected ? .bold : .medium))
                                        .lineLimit(1)
                                        .foregroundStyle(selected ? accentFg : .primary)
                                }
                                .frame(minWidth: 52, minHeight: 58)
                                .contentShape(Rectangle())
                            }
                            .pressScaleFeedback(scale: 0.92)
                            .accessibilityLabel(palette.name)
                            .accessibilityAddTraits(selected ? .isSelected : [])
                        }
                    }
                }
                .padding(.vertical, 4)
            }
            .listRowBackground(theme.surface)

            Section("Audio & Bit-Perfect / Lossless Addons") {
                Toggle("Offline-Only Mode", isOn: Bindable(settings).offlineOnlyMode)
                    .tint(accentFg)
                    .onChange(of: settings.offlineOnlyMode) { _, isOn in UIHaptics.toggle(isOn: isOn) }
                if settings.offlineOnlyMode {
                    Label("Skips network streams, Canvas, SponsorBlock, lyrics fetches, and scrobbling. Plays only downloaded tracks and cached lyrics.", systemImage: "wifi.slash")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }

                Picker("Streaming Quality Tier", selection: Bindable(settings).qualityTier) {
                    ForEach(AudioQualityTier.allCases) { tier in
                        Text(tier.label).tag(tier)
                    }
                }
                .onChange(of: settings.qualityTier) { _, tier in
                    UIHaptics.selection()
                    player.changeQualityTier(tier, reloadCurrent: player.state.current != nil)
                }
                Text(settings.qualityTier.subtitle).font(.caption).foregroundStyle(.secondary)

                Picker("Download Quality Tier", selection: Bindable(settings).downloadQualityTier) {
                    ForEach(AudioQualityTier.allCases) { tier in
                        Text(tier.label).tag(tier)
                    }
                }
                .onChange(of: settings.downloadQualityTier) { _, _ in UIHaptics.selection() }

                Toggle("Wi-Fi-Only Downloads", isOn: Bindable(settings).wifiOnlyDownloads)
                    .tint(accentFg)
                    .onChange(of: settings.wifiOnlyDownloads) { _, isOn in UIHaptics.toggle(isOn: isOn) }
                Toggle("Auto-Download Liked Songs (Wi-Fi)", isOn: Bindable(settings).autoDownloadLiked)
                    .tint(accentFg)
                    .onChange(of: settings.autoDownloadLiked) { _, on in
                        UIHaptics.toggle(isOn: on)
                        if on { DownloadQueueManager.shared.enqueueAutoDownloadsIfEligible() }
                    }
                Toggle("Auto-Download Pinned Playlists (Wi-Fi)", isOn: Bindable(settings).autoDownloadPinnedPlaylists)
                    .tint(accentFg)
                    .onChange(of: settings.autoDownloadPinnedPlaylists) { _, on in
                        UIHaptics.toggle(isOn: on)
                        if on { DownloadQueueManager.shared.enqueueAutoDownloadsIfEligible() }
                    }
                Button("Open Download Manager") {
                    UIHaptics.tap()
                    showDownloadManager = true
                }
                .foregroundStyle(accentFg)
                Toggle("Live Audio Spectrum Visualizer", isOn: Bindable(settings).spectrumVisualizerEnabled)
                    .tint(accentFg)
                    .onChange(of: settings.spectrumVisualizerEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn) }

                Toggle("Auto-Resume Last Session on Launch", isOn: Bindable(settings).autoResumeOnLaunch)
                    .tint(accentFg)
                    .onChange(of: settings.autoResumeOnLaunch) { _, isOn in UIHaptics.toggle(isOn: isOn) }

                Toggle("Prompt for Copied Music Links", isOn: Bindable(settings).clipboardLinkPromptEnabled)
                    .tint(accentFg)
                    .onChange(of: settings.clipboardLinkPromptEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn) }

                Toggle("Race Enabled Addons in Parallel", isOn: Bindable(settings).addonRaceEnabled)
                    .tint(accentFg)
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
                        .buttonStyle(.plain)
                        .foregroundStyle(accentFg)
                        .frame(minHeight: 36)

                        Toggle("", isOn: Binding(
                            get: { addon.enabled },
                            set: { _ in UIHaptics.toggle(isOn: !addon.enabled); settings.toggleAddon(id: addon.id) }
                        ))
                        .tint(accentFg)
                        .labelsHidden()
                    }
                    .swipeActions {
                        Button(role: .destructive) {
                            UIHaptics.warning()
                            settings.removeAddon(id: addon.id)
                        } label: { Label("Delete", systemImage: "trash") }
                    }
                }
                .onMove { from, to in
                    settings.moveAddon(from: from, to: to)
                }
                if let addonTestStatus {
                    Text(addonTestStatus).font(.caption).foregroundStyle(accentFg)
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
                .foregroundStyle(accentFg)
                .disabled(newAddonURL.trimmingCharacters(in: .whitespaces).isEmpty)

                Button("Import Addon JSON / .lwp File") {
                    UIHaptics.tap()
                    showAddonFileImporter = true
                }
                .foregroundStyle(accentFg)
            }
            .listRowBackground(theme.surface)

            Section("AutoEQ Presets") {
                Button {
                    UIHaptics.tap()
                    showEQSheet = true
                } label: {
                    LabeledContent("15-Band EQ & AutoEQ", value: settings.equalizer.activeAutoEqName ?? settings.equalizer.presetName)
                }
            }
            .listRowBackground(theme.surface)

            Section("Canvas Video Backgrounds") {
                Toggle("Spotify-Style Video Canvas", isOn: Bindable(settings).canvasVideoEnabled)
                    .tint(accentFg)
                    .onChange(of: settings.canvasVideoEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn); Task { await player.refreshCanvas() } }
                Toggle("Allow Canvas on Cellular", isOn: Bindable(settings).canvasOnCellular)
                    .tint(accentFg)
                Toggle("Pause Canvas in Low Power Mode", isOn: Bindable(settings).lowPowerCanvasPause)
                    .tint(accentFg)
                    .onChange(of: settings.lowPowerCanvasPause) { _, isOn in UIHaptics.toggle(isOn: isOn); Task { await player.refreshCanvas() } }
            }
            .listRowBackground(theme.surface)

            if !settings.blockedTracks.isEmpty {
                Section("Hidden / Blocked Tracks (\(settings.blockedTracks.count))") {
                    ForEach(settings.blockedTracks) { item in
                        VStack(alignment: .leading, spacing: 2) {
                            Text(item.title).font(.subheadline.weight(.semibold))
                            Text(item.artist).font(.caption).foregroundStyle(.secondary)
                        }
                        .swipeActions {
                            Button("Unblock") {
                                UIHaptics.success()
                                settings.unblockTrack(key: item.key)
                            }
                            .tint(accentFg)
                        }
                    }
                    Button("Clear All Blocked Tracks", role: .destructive) {
                        UIHaptics.warning()
                        settings.blockedTracks = []
                    }
                }
                .listRowBackground(theme.surface)
            }

            Section("SponsorBlock") {
                Toggle("Skip Non-Music Intros", isOn: Bindable(settings).sponsorBlockEnabled)
                    .tint(accentFg)
                    .onChange(of: settings.sponsorBlockEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn) }
                Toggle("Skip Mid-Track Sponsor Segments", isOn: Bindable(settings).sponsorBlockSkipSegments)
                    .tint(accentFg)
                    .onChange(of: settings.sponsorBlockSkipSegments) { _, isOn in UIHaptics.toggle(isOn: isOn) }
            }
            .listRowBackground(theme.surface)

            Section("Audio Engine & Hi-Res") {
                Picker("Streaming Start Mode", selection: Bindable(settings).playbackStreamMode) {
                    ForEach(PlaybackStreamMode.allCases) { m in Text(m.label).tag(m) }
                }
                .onChange(of: settings.playbackStreamMode) { _, _ in UIHaptics.selection() }
                Text(settings.playbackStreamMode.subtitle).font(.caption).foregroundStyle(.secondary)
                Toggle("Preferred Hi-Res DAC Output", isOn: Bindable(settings).preferredHiResOutput)
                    .tint(accentFg)
                    .onChange(of: settings.preferredHiResOutput) { _, isOn in UIHaptics.toggle(isOn: isOn); player.applyAudioPreferences() }
                Toggle("Automix Transitions", isOn: Bindable(settings).automixEnabled)
                    .tint(accentFg)
                    .onChange(of: settings.automixEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn); player.applyAutomixSettings() }
                Toggle("Gapless Album Protect", isOn: Bindable(settings).gaplessAlbumProtect)
                    .tint(accentFg)
                    .onChange(of: settings.gaplessAlbumProtect) { _, isOn in UIHaptics.toggle(isOn: isOn); player.applyAutomixSettings() }
                Toggle("Smart Shuffle (Avoid Same Artist)", isOn: Bindable(settings).smartShuffleEnabled)
                    .tint(accentFg)
                    .onChange(of: settings.smartShuffleEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn) }
                Picker("Mix Curve", selection: Bindable(settings).mixShape) {
                    ForEach(MixShape.allCases) { s in Text(s.displayName).tag(s) }
                }
                .onChange(of: settings.mixShape) { _, _ in UIHaptics.selection(); player.applyAutomixSettings() }
                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text("Crossfade")
                        Spacer()
                        Text("\(Int(settings.crossfadeSeconds))s")
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(.secondary)
                    }
                    Slider(value: Bindable(settings).crossfadeSeconds, in: 0...12, step: 1)
                        .tint(accentFg)
                        .onChange(of: settings.crossfadeSeconds) { _, _ in UIHaptics.selectionThrottled(minInterval: 0.055); player.applyAutomixSettings() }
                }
                Toggle("RMS Skip Silence", isOn: Bindable(settings).skipSilenceEnabled)
                    .tint(accentFg)
                    .onChange(of: settings.skipSilenceEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn); player.applyAutomixSettings() }
                Toggle("ReplayGain / LUFS Normalization", isOn: Bindable(settings).replayGainEnabled)
                    .tint(accentFg)
                    .onChange(of: settings.replayGainEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn); player.applyAudioPreferences() }
                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text("Output Gain Boost")
                        Spacer()
                        Text(String(format: "+%.1f dB", settings.volumeBoostDb))
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(.secondary)
                    }
                    Slider(value: Bindable(settings).volumeBoostDb, in: 0...6, step: 0.5)
                        .tint(accentFg)
                        .onChange(of: settings.volumeBoostDb) { _, _ in UIHaptics.selectionThrottled(minInterval: 0.055); player.applyAudioPreferences() }
                }
            }
            .listRowBackground(theme.surface)

            Section("Haptics (Tactile UI + CoreHaptics Music)") {
                Toggle("UI Touch Haptics", isOn: Bindable(settings).uiHapticsEnabled)
                    .tint(accentFg)
                    .onChange(of: settings.uiHapticsEnabled) { _, isOn in if isOn { UIHaptics.prepare(); UIHaptics.doublePulse() } }
                Button("Test UI Tap") { UIHaptics.firmTap() }
                    .foregroundStyle(accentFg)
                Toggle("Enable Music Haptics", isOn: Bindable(settings).musicHaptics.enabled)
                    .tint(accentFg)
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
                Picker("Haptics Engine", selection: Bindable(settings).musicHaptics.backend) {
                    ForEach(MusicHapticsBackend.allCases) { b in Text(b.label).tag(b) }
                }
                .onChange(of: settings.musicHaptics.backend) { _, _ in UIHaptics.selection() }
                LabeledContent("Active Backend") {
                    Text(MusicHapticsEngine.shared.activeBackendLabel)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Toggle("Pause in Low Power Mode", isOn: Bindable(settings).musicHaptics.pauseOnLowPowerMode)
                    .tint(accentFg)
                    .onChange(of: settings.musicHaptics.pauseOnLowPowerMode) { _, isOn in UIHaptics.toggle(isOn: isOn) }
                Toggle("Prefer iOS 18 System Music Haptics", isOn: Bindable(settings).musicHaptics.preferSystemMusicHaptics)
                    .tint(accentFg)
                    .onChange(of: settings.musicHaptics.preferSystemMusicHaptics) { _, isOn in UIHaptics.toggle(isOn: isOn) }
                Button("Preview Beat Groove") { UIHaptics.tap(); player.previewMusicHaptics() }
                    .foregroundStyle(accentFg)
            }
            .listRowBackground(theme.surface)

            Section("Lyrics") {
                Toggle("Auto-Romanize Non-Latin", isOn: Bindable(settings).autoRomanize)
                    .tint(accentFg)
                Toggle("Auto-Translate", isOn: Bindable(settings).autoTranslate)
                    .tint(accentFg)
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
                    .tint(accentFg)
                Toggle("Per-Output Lyrics Latency Offset", isOn: Bindable(settings).perOutputLyricsOffsetEnabled)
                    .tint(accentFg)
                Button("Save Current Offset for \(player.state.outputRouteName)") {
                    settings.setLyricsOffsetMs(settings.lyricsOffsetMs, forRoute: player.state.outputRouteName)
                    UIHaptics.success()
                    player.showToast("Saved \(settings.lyricsOffsetMs)ms for \(player.state.outputRouteName)")
                }
                .foregroundStyle(accentFg)
                Toggle("Keep Screen Awake in Lyrics / Canvas", isOn: Bindable(settings).keepScreenAwakeInLyrics)
                    .tint(accentFg)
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
                        .tint(accentFg)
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
            .listRowBackground(theme.surface)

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
                        .foregroundStyle(accentFg)
                }
            }
            .listRowBackground(theme.surface)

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
                .foregroundStyle(accentFg)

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
                    .foregroundStyle(accentFg)
                }
                if let lastFmAuthStatus {
                    Text(lastFmAuthStatus).font(.caption).foregroundStyle(.secondary)
                }
                Button("Save Last.fm Credentials") {
                    UIHaptics.success()
                    Task { await settings.saveLastFmCredentials(apiKey: lastFmKeyDraft, apiSecret: lastFmSecretDraft, sessionKey: lastFmSessionDraft, username: lastFmUserDraft) }
                }
                .foregroundStyle(accentFg)
                SecureField("ListenBrainz User Token", text: Bindable(settings).listenBrainzToken)
            }
            .listRowBackground(theme.surface)

            Section("Spotify Account & Library Sync") {
                LabeledContent("Status", value: SpotifyAuthManager.shared.isConnected ? SpotifyAuthManager.shared.authMode.label : "Not connected")
                Button("Open Spotify Login & Library Sync") {
                    UIHaptics.tap()
                    showSpotifySync = true
                }
                .foregroundStyle(accentFg)
                SecureField("Quick Bearer Token Paste (Optional)", text: $spotifyTokenDraft)
                Button("Save Spotify Token") {
                    UIHaptics.success()
                    SpotifyAuthManager.shared.saveBearerToken(spotifyTokenDraft)
                    settings.saveSpotifyToken(spotifyTokenDraft)
                    spotifyTokenDraft = ""
                }
                .foregroundStyle(accentFg)
            }
            .listRowBackground(theme.surface)

            Section("Discord Rich Presence (Gateway WS)") {
                Toggle("Enable Rich Presence", isOn: Bindable(settings).discordPresenceEnabled)
                    .tint(accentFg)
                Toggle("Show When Paused (10m TTL)", isOn: Bindable(settings).discordShowWhenPaused)
                    .tint(accentFg)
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
                .foregroundStyle(accentFg)
            }
            .listRowBackground(theme.surface)

            Section("Listen Together Server") {
                TextField("WebSocket URL", text: Bindable(settings).jamServerURL)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)
            }
            .listRowBackground(theme.surface)

            Section("Storage & Cache Manager") {
                storageBreakdownBar(accentFg: accentFg)
                storageRow("Offline Downloads (Kept)", bytes: downloadsBytes, color: accentFg)
                storageRow("Temp Stream Cache", bytes: streamCacheBytes, color: .orange)
                storageRow("Artwork URLCache", bytes: artworkCacheBytes, color: .blue)
                storageRow("Canvas Video Cache", bytes: canvasCacheBytes, color: .purple)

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
            .listRowBackground(theme.surface)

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
                .foregroundStyle(accentFg)

                Button("Restore from Backup JSON") {
                    UIHaptics.tap()
                    showBackupImport = true
                }
                .foregroundStyle(accentFg)

                if let backupStatus {
                    Text(backupStatus).font(.caption).foregroundStyle(accentFg)
                }
            }
            .listRowBackground(theme.surface)

            Section("Diagnostics") {
                Button("View Diagnostics Log") {
                    UIHaptics.tap()
                    showDiagnostics = true
                }
                .foregroundStyle(accentFg)
                LabeledContent("Speed Memory") {
                    Text(String(format: "Music %.2f× · Pod %.2f×", settings.musicPlaybackSpeed, settings.podcastPlaybackSpeed))
                        .font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                }
            }
            .listRowBackground(theme.surface)

            Section("About") {
                LabeledContent("Version") {
                    Text("5.2.1 (33)").monospacedDigit().foregroundStyle(.secondary)
                }
                LabeledContent("Engine", value: "AVAudioEngine Dual-Deck + CoreHaptics vDSP")
                LabeledContent("Bundle ID", value: "com.lastwave.ios")
            }
            .listRowBackground(theme.surface)
        }
        .scrollContentBackground(.hidden)
        .background(theme.background)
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
        .background(
            Color.clear.fileImporter(isPresented: $showAddonFileImporter, allowedContentTypes: [.json, .data]) { res in
                guard case .success(let url) = res else { return }
                let scoped = url.startAccessingSecurityScopedResource()
                defer { if scoped { url.stopAccessingSecurityScopedResource() } }
                guard let data = try? Data(contentsOf: url) else {
                    UIHaptics.error(); addonTestStatus = "Could not read selected addon file."; return
                }
                switch AddonPackageParser.parse(data: data, fileExtension: url.pathExtension) {
                case .addons(let list):
                    for a in list { settings.addAddon(name: a.name, url: a.url, secret: a.clientSecret) }
                    UIHaptics.success()
                    addonTestStatus = "Imported \(list.count) addon\(list.count == 1 ? "" : "s")."
                case .encryptedLWP(let msg):
                    UIHaptics.warning()
                    addonTestStatus = msg
                case .invalid(let msg):
                    UIHaptics.error()
                    addonTestStatus = msg
                }
            }
        )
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
        .sheet(isPresented: $showOnboarding) { OnboardingView(isRerun: true) }
        .sheet(isPresented: $showDiagnostics) { NavigationStack { DiagnosticsLogView(theme: theme) } }
        .sheet(isPresented: $showDownloadManager) { NavigationStack { DownloadManagerView(theme: theme) } }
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

    @ViewBuilder
    private func storageBreakdownBar(accentFg: Color) -> some View {
        let total = max(1, downloadsBytes + streamCacheBytes + artworkCacheBytes + canvasCacheBytes)
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text("Total Used")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.secondary)
                Spacer()
                Text(formatBytes(downloadsBytes + streamCacheBytes + artworkCacheBytes + canvasCacheBytes))
                    .font(.caption.bold().monospacedDigit())
            }
            GeometryReader { geo in
                let w = max(1, geo.size.width)
                HStack(spacing: 2) {
                    if downloadsBytes > 0 {
                        Capsule().fill(accentFg).frame(width: max(4, w * CGFloat(downloadsBytes) / CGFloat(total)))
                    }
                    if streamCacheBytes > 0 {
                        Capsule().fill(Color.orange).frame(width: max(4, w * CGFloat(streamCacheBytes) / CGFloat(total)))
                    }
                    if artworkCacheBytes > 0 {
                        Capsule().fill(Color.blue).frame(width: max(4, w * CGFloat(artworkCacheBytes) / CGFloat(total)))
                    }
                    if canvasCacheBytes > 0 {
                        Capsule().fill(Color.purple).frame(width: max(4, w * CGFloat(canvasCacheBytes) / CGFloat(total)))
                    }
                    if downloadsBytes + streamCacheBytes + artworkCacheBytes + canvasCacheBytes == 0 {
                        Capsule().fill(theme.subtleFill)
                    }
                }
            }
            .frame(height: 8)
            .clipShape(Capsule())
        }
        .padding(.vertical, 4)
    }

    private func storageRow(_ title: String, bytes: Int64, color: Color) -> some View {
        LabeledContent {
            Text(formatBytes(bytes))
                .font(.subheadline.monospacedDigit())
                .foregroundStyle(.secondary)
        } label: {
            HStack(spacing: 8) {
                Circle().fill(color).frame(width: 8, height: 8)
                Text(title)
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
                let animDir = AnimatedArtworkCache.cacheDirectory()
                let cv = (canvasURL.map { Self.storageSize(at: $0) } ?? 0) + Self.storageSize(at: animDir)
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
