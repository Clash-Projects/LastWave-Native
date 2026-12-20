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
