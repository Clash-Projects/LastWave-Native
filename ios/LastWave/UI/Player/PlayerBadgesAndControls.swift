import SwiftUI

public struct SignalPathSheet: View {
    @Environment(PlayerStore.self) private var player
    @Environment(AppSettingsStore.self) private var settings
    @Environment(\.dismiss) private var dismiss
    let theme: ResolvedTheme

    public var body: some View {
        let badge = player.state.qualityBadge
        NavigationStack {
            Form {
                Section("Signal Path") {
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
                }
                Section("Automix & Crossfade") {
                    Toggle("Automix Dual Decks", isOn: Bindable(settings).automixEnabled)
                        .onChange(of: settings.automixEnabled) { _, _ in player.applyAutomixSettings() }
                    Picker("Curve", selection: Bindable(settings).mixShape) {
                        ForEach(MixShape.allCases) { shape in Text(shape.displayName).tag(shape) }
                    }
                    .onChange(of: settings.mixShape) { _, _ in player.applyAutomixSettings() }
                    VStack(alignment: .leading) {
                        Text("Crossfade: \(Int(settings.crossfadeSeconds))s").font(.subheadline)
                        Slider(value: Bindable(settings).crossfadeSeconds, in: 0...12, step: 1)
                            .onChange(of: settings.crossfadeSeconds) { _, _ in player.applyAutomixSettings() }
                    }
                    Toggle("RMS Skip Silence", isOn: Bindable(settings).skipSilenceEnabled)
                        .onChange(of: settings.skipSilenceEnabled) { _, _ in player.applyAutomixSettings() }
                }
                Section("Music Haptics") {
                    Toggle("Enable Music Haptics", isOn: Bindable(settings).musicHaptics.enabled)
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
                        Button("Sleep in \(mins) minutes") { player.setSleepTimer(minutes: mins); dismiss() }
                    }
                    Button("Stop at end of track") { player.setSleepAtEndOfTrack(true); dismiss() }
                    if player.state.sleepTimerRemainingMs != nil || player.state.sleepAtEndOfTrack {
                        Button("Cancel Sleep Timer", role: .destructive) { player.cancelSleepTimer(); dismiss() }
                    }
                }
            }
            .navigationTitle("Audio & Signal Path")
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
    }
}
