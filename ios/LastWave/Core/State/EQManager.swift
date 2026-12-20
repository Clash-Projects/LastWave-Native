import Foundation
import Observation

@MainActor
@Observable
public final class EQManager {
    public static let shared = EQManager()

    public var settings: EqualizerSettings {
        didSet {
            AppSettingsStore.shared.updateEqualizer(settings)
            LastWaveAudioEngine.shared.applyEqualizer(settings)
        }
    }

    public var enabled: Bool {
        get { settings.enabled }
        set { settings.enabled = newValue }
    }

    public var preampDb: Float {
        get { settings.preampDb }
        set { settings.preampDb = max(-12, min(6, newValue)) }
    }

    public var gainsDb: [Float] {
        get { settings.gainsDb }
        set { settings.gainsDb = newValue }
    }

    public var presetName: String { settings.presetName }
    public var activeAutoEqName: String? { settings.activeAutoEqName }

    private init() {
        self.settings = AppSettingsStore.shared.equalizer
        LastWaveAudioEngine.shared.applyEqualizer(self.settings)
    }

    public func setBandGain(index: Int, gainDb: Float) {
        guard settings.gainsDb.indices.contains(index) else { return }
        var next = settings
        next.gainsDb[index] = max(-12, min(12, gainDb))
        next.presetName = EqualizerConstants.customName
        settings = next
    }

    public func applyPreset(_ preset: EqPreset) {
        var next = settings
        next.enabled = true
        next.presetName = preset.name
        next.gainsDb = preset.gainsDb
        next.activeAutoEqName = nil
        settings = next
    }

    public func applyAutoEq(name: String, peq: PeqSettings) {
        AppSettingsStore.shared.applyAutoEq(name: name, peq: peq)
        settings = AppSettingsStore.shared.equalizer
    }

    public func saveUserPreset(name: String) -> Bool {
        AppSettingsStore.shared.updateEqualizer(settings)
        let ok = AppSettingsStore.shared.saveUserEqPreset(name: name)
        if ok { settings = AppSettingsStore.shared.equalizer }
        return ok
    }

    public func reset() {
        var next = settings
        next.gainsDb = EqPreset.flat.gainsDb
        next.preampDb = 0
        next.presetName = EqPreset.flat.name
        next.activeAutoEqName = nil
        settings = next
    }
}
