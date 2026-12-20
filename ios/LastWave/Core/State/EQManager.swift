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

    public var bassBoostDb: Float {
        get { settings.bassBoostDb }
        set { settings.bassBoostDb = max(0, min(12, newValue)) }
    }

    public var virtualizerMix: Float {
        get { settings.virtualizerMix }
        set { settings.virtualizerMix = max(0, min(100, newValue)) }
    }

    public var studioMasterClarityEnabled: Bool {
        get { settings.studioMasterClarityEnabled }
        set { settings.studioMasterClarityEnabled = newValue }
    }

    public var clarityPresetIndex: Int {
        get { settings.clarityPresetIndex }
        set { settings.clarityPresetIndex = max(0, min(ClarityPreset.all.count - 1, newValue)) }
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
        next.bassBoostDb = 0
        next.virtualizerMix = 0
        next.studioMasterClarityEnabled = false
        next.clarityPresetIndex = ClarityPreset.reference.index
        settings = next
    }
}
