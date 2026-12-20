import SwiftUI

public struct SignalPathSheet: View {
    @Environment(PlayerStore.self) private var player
    @Environment(AppSettingsStore.self) private var settings
    @Environment(EQManager.self) private var eqManager
    @Environment(\.dismiss) private var dismiss
    let theme: ResolvedTheme

    public var body: some View {
        let badge = player.state.qualityBadge
        NavigationStack {
            Form {
                Section("Signal Path") {
                    if !player.activeStreamSource.isEmpty {
                        LabeledContent("Source", value: player.activeStreamSource)
                    }
                    LabeledContent("Tier", value: badge.label)
                    LabeledContent("Detail", value: badge.detailSummary)
                    LabeledContent("Output Route", value: badge.outputRouteName)
                    LabeledContent("External DAC", value: badge.isExternalDAC ? "Detected" : "Internal / Wireless")
                    if let sr = badge.samplingRateKHz {
                        LabeledContent("Sample Rate", value: String(format: "%.1f kHz", sr))
                    }
                    if let bd = badge.bitDepth {
                        LabeledContent("Bit Depth", value: "\(bd)-bit")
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
                        .tint(theme.accent)
                    }
                }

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
                        .tint(theme.accent)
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
                        .tint(theme.accent)
                    }
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            Button("Normal") {
                                UIHaptics.selection()
                                player.setSpeedAndPitch(speed: 1.0, pitch: 0)
                                eqManager.virtualizerMix = 0
                            }
                            .buttonStyle(.bordered)
                            Button("Slowed + Reverb") {
                                UIHaptics.selection()
                                player.setSpeedAndPitch(speed: 0.85, pitch: -2)
                                eqManager.virtualizerMix = 45
                            }
                            .buttonStyle(.bordered)
                            Button("Nightcore") {
                                UIHaptics.selection()
                                player.setSpeedAndPitch(speed: 1.25, pitch: 3)
                                eqManager.virtualizerMix = 0
                            }
                            .buttonStyle(.bordered)
                        }
                    }
                }

                Section("Automix & Crossfade") {
                    Toggle("Automix Dual Decks", isOn: Bindable(settings).automixEnabled)
                        .onChange(of: settings.automixEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn); player.applyAutomixSettings() }
                    Picker("Curve", selection: Bindable(settings).mixShape) {
                        ForEach(MixShape.allCases) { shape in Text(shape.displayName).tag(shape) }
                    }
                    .onChange(of: settings.mixShape) { _, _ in UIHaptics.selection(); player.applyAutomixSettings() }
                    VStack(alignment: .leading) {
                        Text("Crossfade: \(Int(settings.crossfadeSeconds))s").font(.subheadline)
                        Slider(value: Bindable(settings).crossfadeSeconds, in: 0...12, step: 1)
                            .onChange(of: settings.crossfadeSeconds) { _, _ in UIHaptics.selectionThrottled(minInterval: 0.055); player.applyAutomixSettings() }
                    }
                    Toggle("RMS Skip Silence", isOn: Bindable(settings).skipSilenceEnabled)
                        .onChange(of: settings.skipSilenceEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn); player.applyAutomixSettings() }
                }

                Section("Music Haptics") {
                    Toggle("Enable Music Haptics", isOn: Bindable(settings).musicHaptics.enabled)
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
                }

                Section("Sleep Timer") {
                    ForEach([5, 15, 30, 45, 60], id: \.self) { mins in
                        Button("Sleep in \(mins) minutes") { UIHaptics.success(); player.setSleepTimer(minutes: mins); dismiss() }
                    }
                    Button("Stop at end of track") { UIHaptics.success(); player.setSleepAtEndOfTrack(true); dismiss() }
                    if player.state.sleepTimerRemainingMs != nil || player.state.sleepAtEndOfTrack {
                        Button("Cancel Sleep Timer", role: .destructive) { UIHaptics.warning(); player.cancelSleepTimer(); dismiss() }
                    }
                }
            }
            .navigationTitle("Audio & Signal Path")
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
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
        NavigationStack {
            List {
                Section {
                    Button {
                        showCreate = true
                    } label: {
                        Label("New Playlist with Track", systemImage: "plus.circle.fill")
                            .foregroundStyle(theme.accent)
                    }
                }
                Section("Your Playlists") {
                    if library.playlists.isEmpty {
                        Text("No playlists yet.").font(.caption).foregroundStyle(.secondary)
                    } else {
                        ForEach(library.playlists) { pl in
                            Button {
                                UIHaptics.success()
                                library.addTrack(track, toPlaylistId: pl.id)
                                player.showToast("Added to \(pl.title)")
                                dismiss()
                            } label: {
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(pl.title).foregroundStyle(.primary)
                                        Text("\(pl.tracks.count) tracks").font(.caption).foregroundStyle(.secondary)
                                    }
                                    Spacer()
                                    if pl.tracks.contains(where: { $0.id == track.id }) {
                                        Image(systemName: "checkmark").foregroundStyle(theme.accent)
                                    }
                                }
                            }
                        }
                    }
                }
            }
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
