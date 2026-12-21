import SwiftUI
import UniformTypeIdentifiers

/// First-run Liquid Glass onboarding supporting iPhone 11+ and iPad mini 6+ / A14+ / M-series.
public struct OnboardingView: View {
    @Environment(AppSettingsStore.self) private var settings
    @Environment(PlayerStore.self) private var player
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.dismiss) private var dismiss

    let isRerun: Bool
    var onComplete: () -> Void

    @State private var step = 0
    @State private var deviceSearch = ""
    @State private var familyFilter: Int = 0
    @State private var addonName = ""
    @State private var addonURL = ""
    @State private var addonSecret = ""
    @State private var addonStatus: String?
    @State private var showAddonFileImporter = false
    @State private var showSpotifySheet = false
    @State private var showYTMSheet = false

    public init(isRerun: Bool = false, onComplete: @escaping () -> Void = {}) {
        self.isRerun = isRerun
        self.onComplete = onComplete
    }

    private var theme: ResolvedTheme {
        ResolvedTheme.resolve(settings: settings, colorScheme: colorScheme, artworkDominantHex: player.artworkDominantHex)
    }

    private var selectedSpec: AppleDeviceSpec { settings.selectedDeviceSpec() }

    private var filteredDevices: [AppleDeviceSpec] {
        let base: [AppleDeviceSpec]
        switch familyFilter {
        case 1: base = DeviceCatalog.iPhones
        case 2: base = DeviceCatalog.iPads
        default: base = DeviceCatalog.all
        }
        let q = deviceSearch.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !q.isEmpty else { return base }
        return base.filter {
            $0.marketingName.lowercased().contains(q)
            || $0.chip.lowercased().contains(q)
            || $0.machineIdentifier.lowercased().contains(q)
        }
    }

    public var body: some View {
        let accentFg = theme.accentOnSurface
        NavigationStack {
            ZStack {
                theme.background.ignoresSafeArea()
                VStack(spacing: 0) {
                    HStack(spacing: 8) {
                        ForEach(0..<4, id: \.self) { idx in
                            Capsule().fill(idx <= step ? accentFg : theme.subtleFill).frame(height: 5)
                        }
                    }
                    .padding(.horizontal, 20).padding(.top, 12).padding(.bottom, 8)

                    Group {
                        switch step {
                        case 0: deviceStep(accentFg: accentFg)
                        case 1: audioAddonStep(accentFg: accentFg)
                        case 2: accountsStep(accentFg: accentFg)
                        default: finishStep(accentFg: accentFg)
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .animation(.easeInOut(duration: 0.25), value: step)

                    bottomNavBar(accentFg: accentFg)
                }
                .frame(maxWidth: 680)
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                if isRerun {
                    ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } }
                }
            }
        }
        .sheet(isPresented: $showSpotifySheet) { NavigationStack { SpotifyLoginView(theme: theme) } }
        .sheet(isPresented: $showYTMSheet) {
            NavigationStack {
                YouTubeSignInView { showYTMSheet = false }
                    .navigationTitle("YouTube Music Sign In")
                    .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { showYTMSheet = false } } }
            }
        }
        .fileImporter(isPresented: $showAddonFileImporter, allowedContentTypes: [.json, .data]) { res in
            guard case .success(let url) = res else { return }
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            guard let data = try? Data(contentsOf: url) else {
                UIHaptics.error(); addonStatus = "Could not read addon file."; return
            }
            switch AddonPackageParser.parse(data: data, fileExtension: url.pathExtension) {
            case .addons(let list):
                for a in list { settings.addAddon(name: a.name, url: a.url, secret: a.clientSecret) }
                UIHaptics.success()
                addonStatus = "Imported \(list.count) addon\(list.count == 1 ? "" : "s")."
            case .encryptedLWP(let msg): UIHaptics.warning(); addonStatus = msg
            case .invalid(let msg): UIHaptics.error(); addonStatus = msg
            }
        }
    }

    private func deviceStep(accentFg: Color) -> some View {
        let detected = DeviceCatalog.detectedSpec()
        return VStack(alignment: .leading, spacing: 12) {
            VStack(alignment: .leading, spacing: 6) {
                Label("Step 1 of 4 · Device Profile", systemImage: "iphone.and.ipad").font(.caption.bold()).foregroundStyle(accentFg)
                Text("Select Your Apple Device").font(.largeTitle.bold())
                Text("Tunes layout sizing, dock width, download speed, and haptics from your exact Apple device spec instead of guessing.")
                    .font(.subheadline).foregroundStyle(.secondary)
            }
            .padding(.horizontal, 20)

            HStack(spacing: 10) {
                Image(systemName: detected.family == .iPad ? "ipad" : "iphone").font(.title3).foregroundStyle(accentFg)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Detected: \(detected.marketingName)").font(.subheadline.weight(.semibold))
                    Text("\(detected.chip) · \(detected.screenBadge) · \(detected.performanceTier.label)").font(.caption).foregroundStyle(.secondary)
                }
                Spacer()
                Button("Use") { UIHaptics.selection(); settings.selectedDeviceID = detected.machineIdentifier }
                    .font(.caption.bold())
                    .padding(.horizontal, 12).padding(.vertical, 6)
                    .background(selectedSpec.matches(detected.machineIdentifier) ? accentFg : theme.subtleFill, in: Capsule())
                    .foregroundStyle(selectedSpec.matches(detected.machineIdentifier) ? theme.accent.contrastingForeground : .primary)
            }
            .padding(12)
            .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.14, tintColor: theme.accent)
            .padding(.horizontal, 20)

            Picker("Family", selection: $familyFilter) {
                Text("All").tag(0)
                Text("iPhone 11+").tag(1)
                Text("iPad mini 6+").tag(2)
            }
            .pickerStyle(.segmented).padding(.horizontal, 20)
            .onChange(of: familyFilter) { _, _ in UIHaptics.selection() }

            TextField("Search model or chip (iPhone 17, mini 6, M4)", text: $deviceSearch)
                .textFieldStyle(.roundedBorder).padding(.horizontal, 20)

            List(filteredDevices) { spec in
                let isSelected = selectedSpec.machineIdentifier == spec.machineIdentifier
                Button { UIHaptics.selection(); settings.selectedDeviceID = spec.machineIdentifier } label: {
                    HStack(spacing: 12) {
                        Image(systemName: spec.family == .iPad ? "ipad" : "iphone")
                            .font(.title3).foregroundStyle(isSelected ? accentFg : .secondary).frame(width: 28)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(spec.marketingName).font(.subheadline.weight(isSelected ? .bold : .medium)).foregroundStyle(.primary)
                            Text("\(spec.chip) · \(spec.screenBadge)" + (spec.supportsHaptics ? " · Taptic" : " · Audio Only"))
                                .font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                        if isSelected { Image(systemName: "checkmark.circle.fill").foregroundStyle(accentFg) }
                    }
                    .frame(minHeight: 44)
                }
                .listRowBackground(isSelected ? theme.accent.opacity(0.12) : theme.surface)
            }
            .listStyle(.insetGrouped).scrollContentBackground(.hidden)
        }
        .padding(.top, 6)
    }

    private func audioAddonStep(accentFg: Color) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                VStack(alignment: .leading, spacing: 6) {
                    Label("Step 2 of 4 · Optional", systemImage: "waveform").font(.caption.bold()).foregroundStyle(accentFg)
                    Text("Audio Quality & Lossless Addon").font(.title.bold())
                    Text("Choose your quality tier. Lossless addons are optional — YouTube Music works out of the box.")
                        .font(.subheadline).foregroundStyle(.secondary)
                }
                VStack(spacing: 10) {
                    ForEach(AudioQualityTier.allCases) { tier in
                        let selected = settings.qualityTier == tier
                        Button { UIHaptics.selection(); settings.qualityTier = tier } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(tier.label).font(.subheadline.weight(.bold)).foregroundStyle(.primary)
                                    Text(tier.subtitle).font(.caption).foregroundStyle(.secondary)
                                }
                                Spacer()
                                Image(systemName: selected ? "checkmark.circle.fill" : "circle").foregroundStyle(selected ? accentFg : .secondary)
                            }
                            .padding(14)
                            .background(selected ? theme.accent.opacity(0.14) : theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous).strokeBorder(selected ? accentFg : theme.hairlineBorder, lineWidth: selected ? 1.4 : 0.7))
                        }
                        .buttonStyle(.plain)
                    }
                }
                VStack(alignment: .leading, spacing: 10) {
                    Text("Add Lossless Addon (Optional)").font(.headline)
                    TextField("Addon Name (e.g. clashflac)", text: $addonName).textFieldStyle(.roundedBorder)
                    TextField("Base URL (https://...)", text: $addonURL).textFieldStyle(.roundedBorder).autocorrectionDisabled().textInputAutocapitalization(.never)
                    SecureField("Client Secret (Optional)", text: $addonSecret).textFieldStyle(.roundedBorder)
                    HStack(spacing: 10) {
                        Button("Add Addon") {
                            UIHaptics.success()
                            settings.addAddon(name: addonName, url: addonURL, secret: addonSecret)
                            addonStatus = "Added \(addonName.isEmpty ? "Lossless Addon" : addonName)."
                            addonName = ""; addonURL = ""; addonSecret = ""
                        }
                        .buttonStyle(.borderedProminent).tint(theme.accent).foregroundStyle(theme.accent.contrastingForeground)
                        .disabled(addonURL.trimmingCharacters(in: .whitespaces).isEmpty)
                        Button("Import JSON / .lwp") { UIHaptics.tap(); showAddonFileImporter = true }.buttonStyle(.bordered)
                    }
                    if let addonStatus { Text(addonStatus).font(.caption).foregroundStyle(accentFg) }
                    if !settings.addons.isEmpty {
                        Text("Configured: \(settings.addons.map(\.name).joined(separator: ", "))").font(.caption).foregroundStyle(.secondary)
                    }
                }
                .padding(16)
                .background(theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
            }
            .padding(20)
        }
    }

    private func accountsStep(accentFg: Color) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                VStack(alignment: .leading, spacing: 6) {
                    Label("Step 3 of 4 · Optional", systemImage: "person.crop.circle.badge.plus").font(.caption.bold()).foregroundStyle(accentFg)
                    Text("Connect Your Accounts").font(.title.bold())
                    Text("All logins are optional and stored locally in Keychain. Skip anytime and configure later in Settings.")
                        .font(.subheadline).foregroundStyle(.secondary)
                }
                accountCard(title: "Spotify Login & Import", subtitle: SpotifyAuthManager.shared.isConnected ? "Connected (\(SpotifyAuthManager.shared.authMode.label))" : "OAuth PKCE, Bearer token, or sp_dc cookie", icon: "music.note.list", connected: SpotifyAuthManager.shared.isConnected, accentFg: accentFg) { showSpotifySheet = true }
                accountCard(title: "YouTube Music Account", subtitle: settings.ytIsConnected ? "Connected as \(settings.ytAccountName ?? "Account")" : "Sync likes, history, and personal playlists", icon: "play.rectangle.fill", connected: settings.ytIsConnected, accentFg: accentFg) { showYTMSheet = true }
                Text("Last.fm, ListenBrainz, and Discord Rich Presence are available in Settings → Integrations.").font(.caption).foregroundStyle(.secondary)
            }
            .padding(20)
        }
    }

    private func accountCard(title: String, subtitle: String, icon: String, connected: Bool, accentFg: Color, action: @escaping () -> Void) -> some View {
        Button { UIHaptics.tap(); action() } label: {
            HStack(spacing: 14) {
                Image(systemName: connected ? "checkmark.seal.fill" : icon).font(.title2).foregroundStyle(accentFg)
                    .frame(width: 46, height: 46).background(theme.accent.opacity(0.16), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                VStack(alignment: .leading, spacing: 3) {
                    Text(title).font(.headline).foregroundStyle(.primary)
                    Text(subtitle).font(.caption).foregroundStyle(.secondary)
                }
                Spacer()
                Image(systemName: "chevron.right").font(.caption).foregroundStyle(.secondary)
            }
            .padding(14)
            .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.12, tintColor: theme.accent)
        }
        .buttonStyle(.plain)
    }

    private func finishStep(accentFg: Color) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                VStack(alignment: .leading, spacing: 6) {
                    Label("Step 4 of 4 · Ready", systemImage: "sparkles").font(.caption.bold()).foregroundStyle(accentFg)
                    Text("Appearance & Haptics").font(.title.bold())
                    Text("Configured for \(selectedSpec.marketingName) (\(selectedSpec.chip)).").font(.subheadline).foregroundStyle(.secondary)
                }
                VStack(alignment: .leading, spacing: 12) {
                    Picker("Theme", selection: Bindable(settings).themeMode) { ForEach(ThemeMode.allCases) { m in Text(m.label).tag(m) } }.pickerStyle(.segmented)
                    Toggle("Pure Black AMOLED", isOn: Bindable(settings).amoledPureBlack).tint(accentFg)
                    Toggle("Liquid Glass Surfaces", isOn: Bindable(settings).liquidGlassEnabled).tint(accentFg)
                    Toggle("Live Audio Spectrum Bars", isOn: Bindable(settings).spectrumVisualizerEnabled).tint(accentFg)
                }
                .padding(16).background(theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous))

                VStack(alignment: .leading, spacing: 12) {
                    Text("Music Haptics").font(.headline)
                    if selectedSpec.supportsHaptics {
                        Toggle("Beat-Synced Music Haptics", isOn: Bindable(settings).musicHaptics.enabled).tint(accentFg)
                            .onChange(of: settings.musicHaptics) { _, cfg in MusicHapticsEngine.shared.updateConfig(cfg) }
                        Picker("Haptics Engine", selection: Bindable(settings).musicHaptics.backend) { ForEach(MusicHapticsBackend.allCases) { b in Text(b.label).tag(b) } }
                        Text("Tip: On LiveContainer, choose Taptic Fallback if Auto feels quiet.").font(.caption).foregroundStyle(.secondary)
                    } else {
                        Label("Selected iPad profile has no Taptic Engine — music haptics are bypassed automatically.", systemImage: "ipad").font(.caption).foregroundStyle(.secondary)
                    }
                }
                .padding(16).background(theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous))
            }
            .padding(20)
        }
    }

    private func bottomNavBar(accentFg: Color) -> some View {
        HStack(spacing: 12) {
            if step > 0 { Button("Back") { UIHaptics.softTap(); step -= 1 }.buttonStyle(.bordered).frame(minHeight: 48) }
            Spacer()
            if step == 1 || step == 2 { Button("Skip") { UIHaptics.softTap(); step += 1 }.foregroundStyle(.secondary).frame(minHeight: 48) }
            Button(step < 3 ? "Continue" : "Start Listening") {
                UIHaptics.firmTap()
                if step < 3 { step += 1 } else {
                    settings.hasCompletedOnboarding = true
                    DiagnosticsLog.shared.record(.device, .info, "Profile confirmed: \(selectedSpec.marketingName) (\(selectedSpec.machineIdentifier))")
                    onComplete(); dismiss()
                }
            }
            .font(.subheadline.weight(.bold)).padding(.horizontal, 24).frame(minHeight: 48)
            .background(theme.accent, in: Capsule()).foregroundStyle(theme.accent.contrastingForeground)
        }
        .padding(.horizontal, 20).padding(.vertical, 12).background(theme.surface.opacity(0.95))
    }
}
