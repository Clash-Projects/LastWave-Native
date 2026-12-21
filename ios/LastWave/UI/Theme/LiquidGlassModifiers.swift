import SwiftUI

public enum ExpressiveMotion {
    public static let spring = Animation.spring(response: 0.36, dampingFraction: 0.78)
    public static let gentle = Animation.spring(response: 0.55, dampingFraction: 0.86)
    public static let snappy = Animation.spring(response: 0.26, dampingFraction: 0.72)
}

/// Unified geometric corner radius tokens across LastWave iOS surfaces.
public enum LastWaveRadius {
    public static let dock: CGFloat = 32
    public static let miniPlayer: CGFloat = 26
    public static let hero: CGFloat = 24
    public static let card: CGFloat = 20
    public static let row: CGFloat = 14
    public static let chip: CGFloat = 12
    public static let artworkHero: CGFloat = 28
    public static let artworkMedium: CGFloat = 16
    public static let artworkThumb: CGFloat = 10
}

/// Shared bottom scroll clearance injected by `RootShellView` so every list/grid
/// scrolls cleanly above the floating navigation pill and mini-player.
private struct LastWaveBottomClearanceKey: EnvironmentKey {
    static let defaultValue: CGFloat = 156
}

public extension EnvironmentValues {
    var lastWaveBottomClearance: CGFloat {
        get { self[LastWaveBottomClearanceKey.self] }
        set { self[LastWaveBottomClearanceKey.self] = newValue }
    }
}

public struct LiquidGlassModifier: ViewModifier {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency

    var cornerRadius: CGFloat
    var enabled: Bool
    var tintOpacity: Double
    var tintColor: Color?

    public func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
        let isDark = colorScheme == .dark
        if enabled && !reduceTransparency {
            content
                .background {
                    ZStack {
                        shape.fill(.ultraThinMaterial)
                        if let tintColor {
                            shape.fill(tintColor.opacity(isDark ? 0.08 : 0.06))
                        }
                        LinearGradient(
                            colors: [
                                Color.white.opacity(isDark ? 0.07 : 0.24),
                                .clear,
                                Color.black.opacity(isDark ? 0.10 : 0.03),
                            ],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                        .clipShape(shape)
                    }
                    .visualEffect { view, proxy in
                        view.layerEffect(
                            ShaderLibrary.liquidGlassRefract(
                                .float2(proxy.size),
                                .float(cornerRadius),
                                .float(2.8),
                                .float(0.09),
                                .float(isDark ? 0.14 : 0.18)
                            ),
                            maxSampleOffset: CGSize(width: 8, height: 8)
                        )
                    }
                    .clipShape(shape)
                }
                .overlay(
                    shape.strokeBorder(
                        LinearGradient(
                            colors: isDark
                                ? [.white.opacity(0.32), .white.opacity(0.10), .black.opacity(0.22)]
                                : [.white.opacity(0.86), .white.opacity(0.28), .black.opacity(0.08)],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        ),
                        lineWidth: 0.85
                    )
                )
                .overlay(
                    shape.inset(by: 0.8)
                        .stroke(Color.black.opacity(isDark ? 0.22 : 0.04), lineWidth: 0.8)
                )
                .shadow(color: .black.opacity(isDark ? 0.28 : 0.09), radius: 16, x: 0, y: 8)
        } else {
            let baseSurface = isDark ? Color(hex: "#141418") : Color.white
            content
                .background {
                    ZStack {
                        shape.fill(baseSurface.opacity(reduceTransparency ? 1.0 : 0.96))
                        if let tintColor {
                            shape.fill(tintColor.opacity(isDark ? tintOpacity * 0.55 : tintOpacity * 0.30))
                        }
                    }
                }
                .overlay(
                    shape.strokeBorder(
                        isDark ? Color.white.opacity(0.12) : Color.black.opacity(0.08),
                        lineWidth: 0.75
                    )
                )
                .shadow(color: .black.opacity(isDark ? 0.0 : 0.05), radius: 10, x: 0, y: 4)
        }
    }
}

public extension View {
    func liquidGlassChrome(
        cornerRadius: CGFloat = LastWaveRadius.hero,
        enabled: Bool = true,
        tintOpacity: Double = 0.16,
        tintColor: Color? = nil
    ) -> some View {
        modifier(LiquidGlassModifier(cornerRadius: cornerRadius, enabled: enabled, tintOpacity: tintOpacity, tintColor: tintColor))
    }

    func pressScaleFeedback(scale: CGFloat = 0.95) -> some View {
        buttonStyle(PressScaleButtonStyle(pressedScale: scale))
    }
}

public struct PressScaleButtonStyle: ButtonStyle {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    public var pressedScale: CGFloat

    public init(pressedScale: CGFloat = 0.95) {
        self.pressedScale = pressedScale
    }

    public func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? (reduceMotion ? 0.99 : pressedScale) : 1.0)
            .opacity(configuration.isPressed ? 0.88 : 1.0)
            .animation(reduceMotion ? nil : ExpressiveMotion.snappy, value: configuration.isPressed)
    }
}

public func formatDurationMs(_ ms: Int64) -> String {
    let totalSec = max(0, Int(ms / 1000))
    return String(format: "%d:%02d", totalSec / 60, totalSec % 60)
}
