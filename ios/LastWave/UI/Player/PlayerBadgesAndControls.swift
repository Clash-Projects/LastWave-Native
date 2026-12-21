import SwiftUI

public struct SignalPathSheet: View {
    @Environment(PlayerStore.self) private var player
    @Environment(AppSettingsStore.self) private var settings
    @Environment(EQManager.self) private var eqManager
    @Environment(\.dismiss) private var dismiss
    let theme: ResolvedTheme

    public var body: some View {
        let badge = player.state.qualityBadge
        let activeAccent = theme.accentOnSurface
        NavigationStack {
            Form {
                Section {
                    signalChainHeader(badge: badge, activeAccent: activeAccent)
                }
                .listRowInsets(EdgeInsets(top: 8, leading: 12, bottom: 8, trailing: 12))
                .listRowBackground(Color.clear)

                Section("Audio Quality") {
                    Picker("Streaming Tier", selection: Binding(
                        get: { settings.qualityTier },
                        set: { newTier in
                            UIHaptics.selection()
                            player.changeQualityTier(newTier, reloadCurrent: true)
                        }
                    )) {
                        ForEach(AudioQualityTier.allCases) { tier in
                            Text(tier.label).tag(tier)
                        }
                    }
                    Text(settings.qualityTier.subtitle)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                .listRowBackground(theme.surface)

                Section("A–B Loop & Sleep Timer") {
                    HStack(spacing: 10) {
                        Button(player.abLoopStartMs.map { "A: \(formatDurationMs($0))" } ?? "Set A") {
                            UIHaptics.selection()
                            player.setABLoopStart()
                        }
                        .font(.caption.weight(.semibold).monospacedDigit())
                        .buttonStyle(.bordered)
                        Button(player.abLoopEndMs.map { "B: \(formatDurationMs($0))" } ?? "Set B") {
                            UIHaptics.selection()
                            player.setABLoopEnd()
                        }
                        .font(.caption.weight(.semibold).monospacedDigit())
                        .buttonStyle(.bordered)
                        if player.abLoopStartMs != nil || player.abLoopEndMs != nil {
                            Button("Clear", role: .destructive) {
                                UIHaptics.warning()
                                player.clearABLoop()
                            }
                            .font(.caption.weight(.semibold))
                            .buttonStyle(.bordered)
                        }
                    }
                    HStack {
                        if let rem = player.state.sleepTimerRemainingMs {
                            Label(formatDurationMs(rem), systemImage: "moon.zzz.fill")
                                .font(.subheadline.monospacedDigit())
                        } else {
                            Label("Sleep Timer Off", systemImage: "moon.zzz")
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Button("+5 min") {
                            UIHaptics.success()
                            player.extendSleepTimer(byMinutes: 5)
                        }
                        .font(.caption.weight(.semibold))
                        .buttonStyle(.borderedProminent)
                        .tint(activeAccent)
                    }
                }
                .listRowBackground(theme.surface)

                Section("Signal Path") {
                    if !player.activeStreamSource.isEmpty {
                        LabeledContent("Source", value: player.activeStreamSource)
                    }
                    LabeledContent("Tier", value: badge.label)
                    LabeledContent("Detail", value: badge.detailSummary)
                    LabeledContent("Output Route", value: badge.outputRouteName)
                    LabeledContent("External DAC", value: badge.isExternalDAC ? "Detected" : "Internal / Wireless")
                    if let sr = badge.samplingRateKHz {
                        LabeledContent("Sample Rate") {
                            Text(String(format: "%.1f kHz", sr)).monospacedDigit().foregroundStyle(.secondary)
                        }
                    }
                    if let bd = badge.bitDepth {
                        LabeledContent("Bit Depth") {
                            Text("\(bd)-bit").monospacedDigit().foregroundStyle(.secondary)
                        }
                    }
                    VStack(alignment: .leading, spacing: 4) {
                        HStack {
                            Text("App Volume").font(.subheadline)
                            Spacer()
                            Text("\(Int(player.state.appVolume * 100))%").font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                        }
                        Slider(
                            value: Binding(
                                get: { Double(player.state.appVolume) },
                                set: { player.setVolume(Float($0)) }
                            ),
                            in: 0...1
                        )
                        .tint(activeAccent)
                    }
                }
                .listRowBackground(theme.surface)

                Section("Speed & Pitch") {
                    VStack(alignment: .leading, spacing: 4) {
                        HStack {
                            Text("Playback Speed").font(.subheadline)
                            Spacer()
                            Text(String(format: "%.2f×", player.state.speed)).font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                        }
                        Slider(
                            value: Binding(
                                get: { Double(player.state.speed) },
                                set: {
                                    UIHaptics.selectionThrottled(minInterval: 0.08)
                                    player.setSpeedAndPitch(speed: Float($0), pitch: player.state.pitchSemitones)
                                }
                            ),
                            in: 0.5...2.0,
                            step: 0.05
                        )
                        .tint(activeAccent)
                    }
                    VStack(alignment: .leading, spacing: 4) {
                        HStack {
                            Text("Pitch Shift").font(.subheadline)
                            Spacer()
                            Text(String(format: "%+.0f st", player.state.pitchSemitones)).font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                        }
                        Slider(
                            value: Binding(
                                get: { Double(player.state.pitchSemitones) },
                                set: {
                                    UIHaptics.selectionThrottled(minInterval: 0.08)
                                    player.setSpeedAndPitch(speed: player.state.speed, pitch: Float($0))
                                }
                            ),
                            in: -12...12,
                            step: 1
                        )
                        .tint(activeAccent)
                    }
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            speedPresetChip("Normal", isActive: abs(player.state.speed - 1.0) < 0.01 && abs(player.state.pitchSemitones) < 0.1) {
                                UIHaptics.selection()
                                player.setSpeedAndPitch(speed: 1.0, pitch: 0)
                                eqManager.virtualizerMix = 0
                            }
                            speedPresetChip("Slowed + Reverb", isActive: abs(player.state.speed - 0.85) < 0.02 && abs(player.state.pitchSemitones + 2) < 0.1) {
                                UIHaptics.selection()
                                player.setSpeedAndPitch(speed: 0.85, pitch: -2)
                                eqManager.virtualizerMix = 45
                            }
                            speedPresetChip("Nightcore", isActive: abs(player.state.speed - 1.25) < 0.02 && abs(player.state.pitchSemitones - 3) < 0.1) {
                                UIHaptics.selection()
                                player.setSpeedAndPitch(speed: 1.25, pitch: 3)
                                eqManager.virtualizerMix = 0
                            }
                        }
                        .padding(.vertical, 2)
                    }
                }
                .listRowBackground(theme.surface)

                Section("Automix & Crossfade") {
                    Toggle("Automix Dual Decks", isOn: Bindable(settings).automixEnabled)
                        .tint(activeAccent)
                        .onChange(of: settings.automixEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn); player.applyAutomixSettings() }
                    Picker("Curve", selection: Bindable(settings).mixShape) {
                        ForEach(MixShape.allCases) { shape in Text(shape.displayName).tag(shape) }
                    }
                    .onChange(of: settings.mixShape) { _, _ in UIHaptics.selection(); player.applyAutomixSettings() }
                    VStack(alignment: .leading) {
                        HStack {
                            Text("Crossfade").font(.subheadline)
                            Spacer()
                            Text("\(Int(settings.crossfadeSeconds))s").font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                        }
                        Slider(value: Bindable(settings).crossfadeSeconds, in: 0...12, step: 1)
                            .tint(activeAccent)
                            .onChange(of: settings.crossfadeSeconds) { _, _ in UIHaptics.selectionThrottled(minInterval: 0.055); player.applyAutomixSettings() }
                    }
                    Toggle("RMS Skip Silence", isOn: Bindable(settings).skipSilenceEnabled)
                        .tint(activeAccent)
                        .onChange(of: settings.skipSilenceEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn); player.applyAutomixSettings() }
                }
                .listRowBackground(theme.surface)

                Section("Music Haptics") {
                    Toggle("Enable Music Haptics", isOn: Bindable(settings).musicHaptics.enabled)
                        .tint(activeAccent)
                        .onChange(of: settings.musicHaptics.enabled) { _, isOn in if isOn { UIHaptics.doublePulse() } else { UIHaptics.toggle(isOn: false) } }
                        .onChange(of: settings.musicHaptics) { _, cfg in MusicHapticsEngine.shared.updateConfig(cfg) }
                    Picker("Mode", selection: Bindable(settings).musicHaptics.mode) {
                        ForEach(MusicHapticsMode.allCases) { m in Text(m.label).tag(m) }
                    }
                    .onChange(of: settings.musicHaptics) { _, cfg in MusicHapticsEngine.shared.updateConfig(cfg) }
                    Picker("Intensity", selection: Bindable(settings).musicHaptics.intensity) {
                        ForEach(MusicHapticsIntensity.allCases) { i in Text(i.label).tag(i) }
                    }
                    .onChange(of: settings.musicHaptics) { _, cfg in MusicHapticsEngine.shared.updateConfig(cfg) }
                    Button("Preview Beat Pulse") { player.previewMusicHaptics() }
                        .foregroundStyle(activeAccent)
                }
                .listRowBackground(theme.surface)

                Section("Sleep Timer") {
                    ForEach([5, 15, 30, 45, 60], id: \.self) { mins in
                        Button("Sleep in \(mins) minutes") { UIHaptics.success(); player.setSleepTimer(minutes: mins); dismiss() }
                    }
                    Button("Stop at end of track") { UIHaptics.success(); player.setSleepAtEndOfTrack(true); dismiss() }
                    if player.state.sleepTimerRemainingMs != nil || player.state.sleepAtEndOfTrack {
                        Button("Cancel Sleep Timer", role: .destructive) { UIHaptics.warning(); player.cancelSleepTimer(); dismiss() }
                    }
                }
                .listRowBackground(theme.surface)
            }
            .scrollContentBackground(.hidden)
            .background(theme.background)
            .navigationTitle("Audio & Signal Path")
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
    }

    private func signalChainHeader(badge: QualityBadgeInfo, activeAccent: Color) -> some View {
        HStack(spacing: 10) {
            signalStage(icon: "waveform", title: "Stream", detail: badge.label, highlighted: badge.isLossless, activeAccent: activeAccent)
            Image(systemName: "chevron.right").font(.caption2).foregroundStyle(.secondary)
            signalStage(icon: "slider.vertical.3", title: "DSP", detail: eqManager.enabled ? "EQ On" : "Bypass", highlighted: eqManager.enabled, activeAccent: activeAccent)
            Image(systemName: "chevron.right").font(.caption2).foregroundStyle(.secondary)
            signalStage(icon: badge.isExternalDAC ? "cable.connector" : "hifispeaker", title: "Output", detail: badge.outputRouteName, highlighted: badge.isExternalDAC, activeAccent: activeAccent)
        }
        .padding(14)
        .frame(maxWidth: .infinity)
        .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.12, tintColor: theme.accent)
    }

    private func signalStage(icon: String, title: String, detail: String, highlighted: Bool, activeAccent: Color) -> some View {
        VStack(spacing: 4) {
            Image(systemName: icon)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(highlighted ? activeAccent : .secondary)
            Text(title)
                .font(.caption2.weight(.bold))
                .foregroundStyle(.secondary)
            Text(detail)
                .font(.caption2.weight(.semibold))
                .lineLimit(1)
                .foregroundStyle(.primary)
        }
        .frame(maxWidth: .infinity)
    }

    private func speedPresetChip(_ title: String, isActive: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.caption.weight(.semibold))
                .padding(.horizontal, 12)
                .frame(minHeight: 44)
                .background(isActive ? theme.accent : theme.surfaceElevated, in: Capsule())
                .foregroundStyle(isActive ? theme.accent.contrastingForeground : .primary)
                .contentShape(Capsule())
        }
        .pressScaleFeedback(scale: 0.94)
    }
}

/// Reusable sheet to add any track to an existing or newly created playlist.
public struct AddToPlaylistSheet: View {
    @Environment(LibraryStore.self) private var library
    @Environment(PlayerStore.self) private var player
    @Environment(\.dismiss) private var dismiss

    let track: PlayableTrack
    let theme: ResolvedTheme
    @State private var newName = ""
    @State private var showCreate = false

    public init(track: PlayableTrack, theme: ResolvedTheme) {
        self.track = track
        self.theme = theme
    }

    public var body: some View {
        let activeAccent = theme.accentOnSurface
        NavigationStack {
            List {
                Section {
                    Button {
                        showCreate = true
                    } label: {
                        Label("New Playlist with Track", systemImage: "plus.circle.fill")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(activeAccent)
                            .frame(minHeight: 44)
                    }
                }
                .listRowBackground(theme.surface)

                Section("Your Playlists") {
                    if library.playlists.isEmpty {
                        Text("No playlists yet.").font(.caption).foregroundStyle(.secondary)
                    } else {
                        ForEach(library.playlists) { pl in
                            let alreadyAdded = pl.tracks.contains(where: { $0.id == track.id })
                            Button {
                                UIHaptics.success()
                                library.addTrack(track, toPlaylistId: pl.id)
                                player.showToast("Added to \(pl.title)")
                                dismiss()
                            } label: {
                                HStack(spacing: 12) {
                                    AsyncImage(url: pl.tracks.first?.artworkURL.flatMap(URL.init)) { phase in
                                        if let img = phase.image { img.resizable().aspectRatio(contentMode: .fill) }
                                        else {
                                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                                .fill(theme.surfaceElevated)
                                                .overlay(Image(systemName: "music.note.list").font(.caption).foregroundStyle(activeAccent))
                                        }
                                    }
                                    .frame(width: 42, height: 42)
                                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))

                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(pl.title).foregroundStyle(.primary).lineLimit(1)
                                        Text("\(pl.tracks.count) tracks")
                                            .font(.caption.monospacedDigit())
                                            .foregroundStyle(.secondary)
                                    }
                                    Spacer()
                                    if alreadyAdded {
                                        Image(systemName: "checkmark.circle.fill")
                                            .foregroundStyle(activeAccent)
                                    }
                                }
                                .frame(minHeight: 44)
                            }
                        }
                    }
                }
                .listRowBackground(theme.surface)
            }
            .scrollContentBackground(.hidden)
            .background(theme.background)
            .navigationTitle("Add to Playlist")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
            .alert("New Playlist", isPresented: $showCreate) {
                TextField("Playlist title", text: $newName)
                Button("Create") {
                    let clean = newName.trimmingCharacters(in: .whitespacesAndNewlines)
                    guard !clean.isEmpty else { return }
                    library.createPlaylist(title: clean, tracks: [track])
                    UIHaptics.success()
                    player.showToast("Created \(clean)")
                    dismiss()
                }
                Button("Cancel", role: .cancel) { newName = "" }
            }
        }
    }
}
