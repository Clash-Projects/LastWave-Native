import AudioToolbox
import UIKit

/// Centralized pre-warmed Taptic Engine helper for crisp, instant UI feedback
/// (inspired by SideInstaller's CZFHaptics tap feedback), gated by `AppSettingsStore.uiHapticsEnabled`.
@MainActor
public enum UIHaptics {
    private static let softGen = UIImpactFeedbackGenerator(style: .soft)
    private static let lightGen = UIImpactFeedbackGenerator(style: .light)
    private static let mediumGen = UIImpactFeedbackGenerator(style: .medium)
    private static let rigidGen = UIImpactFeedbackGenerator(style: .rigid)
    private static let heavyGen = UIImpactFeedbackGenerator(style: .heavy)
    private static let selectionGen = UISelectionFeedbackGenerator()
    private static let notificationGen = UINotificationFeedbackGenerator()

    private static var lastSelectionTime: TimeInterval = 0
    private static var lastSliderSnapBand: Int?

    private static var isEnabled: Bool {
        AppSettingsStore.shared.uiHapticsEnabled
    }

    private static var useSystemSoundFallback: Bool {
        AppSettingsStore.shared.musicHaptics.backend == .tapticFallback
    }

    /// Silent Taptic Engine system sound IDs (1519 = Peek, 1520 = Pop) that also pass through LiveContainer.
    private static func playSystemTaptic(_ id: SystemSoundID) {
        AudioServicesPlaySystemSound(id)
    }

    /// Pre-warms generators so the very first tap fires with minimal latency.
    public static func prepare() {
        guard isEnabled else { return }
        softGen.prepare()
        lightGen.prepare()
        mediumGen.prepare()
        rigidGen.prepare()
        heavyGen.prepare()
        selectionGen.prepare()
        notificationGen.prepare()
    }

    /// Crisp everyday tap for chips, cards, list rows, lyric jumps, and toolbar icons.
    public static func tap(intensity: CGFloat = 0.88) {
        guard isEnabled else { return }
        mediumGen.impactOccurred(intensity: intensity)
        mediumGen.prepare()
    }

    /// Cushion tap for sheets, expanding mini player, collapsing full player, and soft actions.
    public static func softTap(intensity: CGFloat = 0.86) {
        guard isEnabled else { return }
        softGen.impactOccurred(intensity: intensity)
        softGen.prepare()
    }

    /// Punchy mechanical click for transport actions (play/pause, next/prev) and primary confirmations.
    public static func firmTap(intensity: CGFloat = 1.0) {
        guard isEnabled else { return }
        rigidGen.impactOccurred(intensity: intensity)
        if useSystemSoundFallback { playSystemTaptic(1519) }
        rigidGen.prepare()
    }

    /// Deep thud for major highlights (liking a track, starting a station/radio).
    public static func heavyBeat(intensity: CGFloat = 1.0) {
        guard isEnabled else { return }
        heavyGen.impactOccurred(intensity: intensity)
        if useSystemSoundFallback { playSystemTaptic(1520) }
        heavyGen.prepare()
    }

    /// Crisp detent tick for tab switches, segment pickers, filter pills, and palette swatches.
    public static func selection() {
        guard isEnabled else { return }
        selectionGen.selectionChanged()
        selectionGen.prepare()
    }

    /// Throttled detent tick for continuous scrubbing (seek bar, EQ sliders, crossfade slider).
    public static func selectionThrottled(minInterval: TimeInterval = 0.05) {
        guard isEnabled else { return }
        let now = ProcessInfo.processInfo.systemUptime
        guard now - lastSelectionTime >= minInterval else { return }
        lastSelectionTime = now
        selectionGen.selectionChanged()
        selectionGen.prepare()
    }

    /// Slider tick with a firmer rigid snap when crossing a center/neutral value (e.g. EQ 0.0 dB).
    public static func sliderDetent(id: Int, value: Double, snapValue: Double = 0.0, tolerance: Double = 0.01) {
        guard isEnabled else { return }
        if abs(value - snapValue) <= tolerance {
            if lastSliderSnapBand != id {
                lastSliderSnapBand = id
                rigidGen.impactOccurred(intensity: 0.96)
                rigidGen.prepare()
            }
            return
        }
        if lastSliderSnapBand == id { lastSliderSnapBand = nil }
        selectionThrottled(minInterval: 0.048)
    }

    /// Distinct ON/OFF toggle feel: crisp max rigid click when enabling, defined release when disabling.
    public static func toggle(isOn: Bool) {
        guard isEnabled else { return }
        if isOn {
            rigidGen.impactOccurred(intensity: 1.0)
            rigidGen.prepare()
        } else {
            mediumGen.impactOccurred(intensity: 0.74)
            mediumGen.prepare()
        }
    }

    /// Punchy double-tap cadence for turning on Music Haptics or confirming special modes.
    public static func doublePulse() {
        guard isEnabled else { return }
        rigidGen.impactOccurred(intensity: 0.95)
        if useSystemSoundFallback { playSystemTaptic(1519) }
        rigidGen.prepare()
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(68))
            guard isEnabled else { return }
            heavyGen.impactOccurred(intensity: 1.0)
            if useSystemSoundFallback { playSystemTaptic(1520) }
            heavyGen.prepare()
        }
    }

    public static func success() {
        guard isEnabled else { return }
        notificationGen.notificationOccurred(.success)
        notificationGen.prepare()
    }

    public static func warning() {
        guard isEnabled else { return }
        notificationGen.notificationOccurred(.warning)
        notificationGen.prepare()
    }

    public static func error() {
        guard isEnabled else { return }
        notificationGen.notificationOccurred(.error)
        notificationGen.prepare()
    }
}
