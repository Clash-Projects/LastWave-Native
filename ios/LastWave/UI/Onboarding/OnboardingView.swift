import SwiftUI
import UniformTypeIdentifiers

/// First-run Liquid Glass onboarding supporting iPhone 11+ and iPad mini 6+ / A13–A19 Pro / M1–M4.
public struct OnboardingView: View {
    @Environment(AppSettingsStore.self) private var settings
    @Environment(PlayerStore.self) private var player
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.lastWaveDeviceProfile) private var deviceProfile
    @Environment(\.dismiss) private var dismiss

    let isRerun: Bool
    var onComplete: () -> Void

    @State private var step = 0
    @State private var goingForward = true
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

    private var ambientHexes: [String] {
        if !player.artworkPaletteHexes.isEmpty { return player.artworkPaletteHexes }
        let pal = LastWavePalette.byID(settings.selectedPaletteID)
        return [
            pal.surfaceHex, theme.accentHex, pal.surfaceHex,
            pal.secondaryHex, "#071E22", theme.accentHex,
            pal.surfaceHex, pal.secondaryHex, "#08141A",
        ]
    }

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
        let stepTransition: AnyTransition = reduceMotion
            ? .opacity
            : .asymmetric(
                insertion: .move(edge: goingForward ? .trailing : .leading).combined(with: .opacity),
                removal: .move(edge: goingForward ? .leading : .trailing).combined(with: .opacity)
            )

        NavigationStack {
            ZStack {
                onboardingBackdrop

                VStack(spacing: 0) {
                    stepProgressHeader(accentFg: accentFg)

                    ZStack {
                        switch step {
                        case 0:
                            deviceStep(accentFg: accentFg).id(0).transition(stepTransition)
                        case 1:
                            audioAddonStep(accentFg: accentFg).id(1).transition(stepTransition)
                        case 2:
                            accountsStep(accentFg: accentFg).id(2).transition(stepTransition)
                        default:
                            finishStep(accentFg: accentFg).id(3).transition(stepTransition)
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .animation(reduceMotion ? nil : ExpressiveMotion.spring, value: step)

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

    @ViewBuilder
    private var onboardingBackdrop: some View {
        ZStack {
            theme.background.ignoresSafeArea()
            MeshArtworkBackground(
                paletteHexes: ambientHexes,
                pulseLevel: player.state.isPlaying ? player.rhythmBassLevel : 0,
                amoled: settings.amoledPureBlack
            )
            .opacity(theme.isDark ? (settings.amoledPureBlack ? 0.34 : 0.62) : 0.14)
            .ignoresSafeArea()

            RadialGradient(
                colors: [theme.accent.opacity(theme.isDark ? 0.16 : 0.10), .clear],
                center: .top,
                startRadius: 20,
                endRadius: 420
            )
            .ignoresSafeArea()
        }
    }

    private func stepProgressHeader(accentFg: Color) -> some View {
        HStack(spacing: 8) {
            ForEach(0..<4, id: \.self) { idx in
                let active = idx == step
                let done = idx < step
                Capsule()
                    .fill(active || done ? accentFg : theme.subtleFill)
                    .opacity(done ? 0.55 : 1.0)
                    .frame(height: active ? 6 : 5)
                    .shadow(color: (!reduceMotion && active) ? accentFg.opacity(0.45) : .clear, radius: 6, y: 1)
                    .animation(reduceMotion ? nil : ExpressiveMotion.spring, value: step)
            }
        }
        .padding(.horizontal, deviceProfile.horizontalPadding)
        .padding(.top, 12)
        .padding(.bottom, 8)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Onboarding step \(step + 1) of 4")
    }

    private func deviceStep(accentFg: Color) -> some View {
        let detected = DeviceCatalog.detectedSpec()
        let hPad = deviceProfile.horizontalPadding
        let usingDetected = selectedSpec.matches(detected.machineIdentifier)

        return VStack(alignment: .leading, spacing: 12) {
            VStack(alignment: .leading, spacing: 6) {
                Label("Step 1 of 4 · Device Profile", systemImage: "iphone.and.ipad")
                    .font(.caption.bold())
                    .foregroundStyle(accentFg)
                Text("Select Your Apple Device")
                    .font(.largeTitle.bold())
                Text("Tunes layout sizing, dock width, download speed, and haptics from your exact Apple hardware.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            .padding(.horizontal, hPad)

            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 12) {
                    Image(systemName: detected.family == .iPad ? "ipad" : "iphone")
                        .font(.title2.weight(.semibold))
                        .foregroundStyle(accentFg)
                        .frame(width: 44, height: 44)
                        .background(theme.accent.opacity(0.16), in: RoundedRectangle(cornerRadius: LastWaveRadius.chip, style: .continuous))
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Detected: \(detected.marketingName)")
                            .font(.subheadline.weight(.bold))
                            .lineLimit(1)
                        Text(detected.performanceTier.label)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                    Spacer(minLength: 6)
                    Button {
                        UIHaptics.selection()
                        settings.selectedDeviceID = detected.machineIdentifier
                    } label: {
                        Label(usingDetected ? "Active" : "Use", systemImage: usingDetected ? "checkmark" : "sparkles")
                            .font(.caption.bold())
                            .padding(.horizontal, 12)
                            .frame(minWidth: 64, minHeight: 38)
                            .background(usingDetected ? theme.accent : theme.subtleFill, in: Capsule())
                            .overlay(Capsule().strokeBorder(usingDetected ? .clear : theme.hairlineBorder, lineWidth: 0.7))
                            .foregroundStyle(usingDetected ? theme.accent.contrastingForeground : .primary)
                            .contentShape(Capsule())
                    }
                    .pressScaleFeedback(scale: 0.94)
                    .accessibilityLabel("Use detected \(detected.marketingName)")
                }

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        capabilityPill(detected.chip, icon: "cpu", highlight: true, accentFg: accentFg)
                        capabilityPill(detected.isProMotion ? "120Hz ProMotion" : "60Hz Display", icon: "sparkles", highlight: detected.isProMotion, accentFg: accentFg)
                        capabilityPill(detected.supportsHaptics ? "Taptic Engine" : "Audio-Only", icon: detected.supportsHaptics ? "hand.tap" : "speaker.wave.2", highlight: detected.supportsHaptics, accentFg: accentFg)
                        capabilityPill(detected.screenBadge, icon: detected.family == .iPad ? "ipad" : "iphone", highlight: false, accentFg: accentFg)
                    }
                }
            }
            .padding(14)
            .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.14, tintColor: theme.accent)
            .padding(.horizontal, hPad)

            Picker("Family", selection: $familyFilter) {
                Text("All").tag(0)
                Text("iPhone 11+").tag(1)
                Text("iPad mini 6+").tag(2)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, hPad)
            .onChange(of: familyFilter) { _, _ in UIHaptics.selection() }

            TextField("Search model or chip (A13–A19 Pro, M1–M4)", text: $deviceSearch)
                .textFieldStyle(.roundedBorder)
                .padding(.horizontal, hPad)

            if filteredDevices.isEmpty {
                ContentUnavailableView.search(text: deviceSearch)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                List(filteredDevices) { spec in
                    let isSelected = selectedSpec.machineIdentifier == spec.machineIdentifier
                    Button {
                        UIHaptics.selection()
                        settings.selectedDeviceID = spec.machineIdentifier
                    } label: {
                        HStack(spacing: 12) {
                            Image(systemName: spec.family == .iPad ? "ipad" : "iphone")
                                .font(.title3)
                                .foregroundStyle(isSelected ? accentFg : .secondary)
                                .frame(width: 28)
                            VStack(alignment: .leading, spacing: 3) {
                                HStack(spacing: 6) {
                                    Text(spec.marketingName)
                                        .font(.subheadline.weight(isSelected ? .bold : .medium))
                                        .foregroundStyle(.primary)
                                        .lineLimit(1)
                                    Text(spec.chip)
                                        .font(.system(size: 10, weight: .bold))
                                        .padding(.horizontal, 6)
                                        .padding(.vertical, 2)
                                        .background(isSelected ? theme.accent.opacity(0.20) : theme.subtleFill, in: Capsule())
                                        .foregroundStyle(isSelected ? accentFg : .secondary)
                                }
                                HStack(spacing: 6) {
                                    Text(spec.screenBadge)
                                    Text("·")
                                    Text(spec.supportsHaptics ? "Taptic" : "Audio-Only")
                                        .foregroundStyle(spec.supportsHaptics ? accentFg : .secondary)
                                }
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                            }
                            Spacer(minLength: 4)
                            if isSelected {
                                Image(systemName: "checkmark.circle.fill")
                                    .foregroundStyle(accentFg)
                            }
                        }
                        .frame(minHeight: 46)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .listRowBackground(isSelected ? theme.accent.opacity(0.12) : theme.surface)
                }
                .listStyle(.insetGrouped)
                .scrollContentBackground(.hidden)
            }
        }
        .padding(.top, 6)
    }

    private func capabilityPill(_ text: String, icon: String, highlight: Bool, accentFg: Color) -> some View {
        Label(text, systemImage: icon)
            .font(.system(size: 10, weight: .semibold).monospacedDigit())
            .lineLimit(1)
            .padding(.horizontal, 9)
            .padding(.vertical, 5)
            .background(highlight ? theme.accent.opacity(0.18) : theme.subtleFill, in: Capsule())
            .overlay(Capsule().strokeBorder(highlight ? accentFg.opacity(0.24) : theme.hairlineBorder, lineWidth: 0.6))
            .foregroundStyle(highlight ? accentFg : .secondary)
    }

    private func audioAddonStep(accentFg: Color) -> some View {
        let hPad = deviceProfile.horizontalPadding
        return ScrollView {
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
                                Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                                    .foregroundStyle(selected ? accentFg : .secondary)
                            }
                            .padding(14)
                            .frame(minHeight: 54)
                            .background(selected ? theme.accent.opacity(0.14) : theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous).strokeBorder(selected ? accentFg : theme.hairlineBorder, lineWidth: selected ? 1.4 : 0.7))
                        }
                        .pressScaleFeedback(scale: 0.98)
                    }
                }
                VStack(alignment: .leading, spacing: 10) {
                    Text("Add Lossless Addon (Optional)").font(.headline)
                    TextField("Addon Name (e.g. clashflac)", text: $addonName).textFieldStyle(.roundedBorder)
                    TextField("Base URL (https://...)", text: $addonURL).textFieldStyle(.roundedBorder).autocorrectionDisabled().textInputAutocapitalization(.never)
                    SecureField("Client Secret (Optional)", text: $addonSecret).textFieldStyle(.roundedBorder)
                    HStack(spacing: 10) {
                        let emptyURL = addonURL.trimmingCharacters(in: .whitespaces).isEmpty
                        Button {
                            UIHaptics.success()
                            settings.addAddon(name: addonName, url: addonURL, secret: addonSecret)
                            addonStatus = "Added \(addonName.isEmpty ? "Lossless Addon" : addonName)."
                            addonName = ""; addonURL = ""; addonSecret = ""
                        } label: {
                            Text("Add Addon")
                                .font(.caption.weight(.bold))
                                .padding(.horizontal, 14)
                                .frame(minHeight: 44)
                                .background(emptyURL ? theme.subtleFill : theme.accent, in: Capsule())
                                .foregroundStyle(emptyURL ? .secondary : theme.accent.contrastingForeground)
                                .contentShape(Capsule())
                        }
                        .pressScaleFeedback(scale: 0.95)
                        .disabled(emptyURL)

                        Button {
                            UIHaptics.tap()
                            showAddonFileImporter = true
                        } label: {
                            Text("Import JSON / .lwp")
                                .font(.caption.weight(.semibold))
                                .padding(.horizontal, 14)
                                .frame(minHeight: 44)
                                .background(theme.surfaceElevated, in: Capsule())
                                .overlay(Capsule().strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
                                .foregroundStyle(.primary)
                                .contentShape(Capsule())
                        }
                        .pressScaleFeedback(scale: 0.95)
                    }
                    if let addonStatus { Text(addonStatus).font(.caption).foregroundStyle(accentFg) }
                    if !settings.addons.isEmpty {
                        Text("Configured: \(settings.addons.map(\.name).joined(separator: ", "))").font(.caption).foregroundStyle(.secondary)
                    }
                }
                .padding(16)
                .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.10, tintColor: theme.accent)
            }
            .padding(hPad)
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
            .padding(deviceProfile.horizontalPadding)
        }
    }

    private func accountCard(title: String, subtitle: String, icon: String, connected: Bool, accentFg: Color, action: @escaping () -> Void) -> some View {
        Button { UIHaptics.tap(); action() } label: {
            HStack(spacing: 14) {
                Image(systemName: connected ? "checkmark.seal.fill" : icon).font(.title2).foregroundStyle(accentFg)
                    .frame(width: 46, height: 46).background(theme.accent.opacity(0.16), in: RoundedRectangle(cornerRadius: LastWaveRadius.chip, style: .continuous))
                VStack(alignment: .leading, spacing: 3) {
                    Text(title).font(.headline).foregroundStyle(.primary)
                    Text(subtitle).font(.caption).foregroundStyle(.secondary)
                }
                Spacer()
                Image(systemName: "chevron.right").font(.caption).foregroundStyle(.secondary)
            }
            .padding(14)
            .frame(minHeight: 60)
            .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.12, tintColor: theme.accent)
        }
        .pressScaleFeedback(scale: 0.98)
    }

    private func finishStep(accentFg: Color) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                VStack(alignment: .leading, spacing: 6) {
                    Label("Step 4 of 4 · Ready", systemImage: "sparkles").font(.caption.bold()).foregroundStyle(accentFg)
                    Text("Appearance & Haptics").font(.title.bold())
                    HStack(spacing: 6) {
                        Text("Configured for \(selectedSpec.marketingName)")
                        Text(selectedSpec.chip)
                            .font(.system(size: 10, weight: .bold))
                            .padding(.horizontal, 7).padding(.vertical, 2)
                            .background(theme.accent.opacity(0.18), in: Capsule())
                            .foregroundStyle(accentFg)
                    }
                    .font(.subheadline).foregroundStyle(.secondary)
                }
                VStack(alignment: .leading, spacing: 12) {
                    Picker("Theme", selection: Bindable(settings).themeMode) { ForEach(ThemeMode.allCases) { m in Text(m.label).tag(m) } }.pickerStyle(.segmented)
                    Toggle("Pure Black AMOLED", isOn: Bindable(settings).amoledPureBlack).tint(accentFg)
                    Toggle("Liquid Glass Surfaces", isOn: Bindable(settings).liquidGlassEnabled).tint(accentFg)
                    Toggle("Live Audio Spectrum Bars", isOn: Bindable(settings).spectrumVisualizerEnabled).tint(accentFg)
                }
                .padding(16)
                .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.10, tintColor: theme.accent)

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
                .padding(16)
                .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.10, tintColor: theme.accent)
            }
            .padding(deviceProfile.horizontalPadding)
        }
    }

    private func bottomNavBar(accentFg: Color) -> some View {
        HStack(spacing: 12) {
            if step > 0 {
                Button {
                    UIHaptics.softTap()
                    goingForward = false
                    withAnimation(reduceMotion ? nil : ExpressiveMotion.spring) { step -= 1 }
                } label: {
                    Text("Back")
                        .font(.subheadline.weight(.semibold))
                        .padding(.horizontal, 18)
                        .frame(minHeight: 48)
                        .background(theme.surfaceElevated, in: Capsule())
                        .overlay(Capsule().strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
                        .foregroundStyle(.primary)
                        .contentShape(Capsule())
                }
                .pressScaleFeedback(scale: 0.95)
            }
            Spacer()
            if step == 1 || step == 2 {
                Button {
                    UIHaptics.softTap()
                    goingForward = true
                    withAnimation(reduceMotion ? nil : ExpressiveMotion.spring) { step += 1 }
                } label: {
                    Text("Skip")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(.secondary)
                        .frame(minWidth: 56, minHeight: 48)
                        .contentShape(Rectangle())
                }
                .pressScaleFeedback(scale: 0.95)
            }
            Button {
                UIHaptics.firmTap()
                if step < 3 {
                    goingForward = true
                    withAnimation(reduceMotion ? nil : ExpressiveMotion.spring) { step += 1 }
                } else {
                    settings.hasCompletedOnboarding = true
                    DiagnosticsLog.shared.record(.device, .info, "Profile confirmed: \(selectedSpec.marketingName) (\(selectedSpec.machineIdentifier))")
                    onComplete(); dismiss()
                }
            } label: {
                Text(step < 3 ? "Continue" : "Start Listening")
                    .font(.subheadline.weight(.bold))
                    .padding(.horizontal, 24)
                    .frame(minHeight: 48)
                    .background(theme.accent, in: Capsule())
                    .foregroundStyle(theme.accent.contrastingForeground)
                    .contentShape(Capsule())
            }
            .pressScaleFeedback(scale: 0.96)
        }
        .padding(.horizontal, deviceProfile.horizontalPadding)
        .padding(.vertical, 12)
        .background(theme.surface.opacity(settings.liquidGlassEnabled ? 0.85 : 0.96))
        .overlay(alignment: .top) {
            Rectangle().fill(theme.hairlineBorder).frame(height: 0.6)
        }
    }
}
