import SwiftUI

public enum ExpressiveMotion {
    public static let spring = Animation.spring(response: 0.36, dampingFraction: 0.78)
    public static let gentle = Animation.spring(response: 0.55, dampingFraction: 0.86)
    public static let snappy = Animation.spring(response: 0.26, dampingFraction: 0.72)
}

public struct LiquidGlassModifier: ViewModifier {
    var cornerRadius: CGFloat
    var enabled: Bool
    var tintOpacity: Double

    public func body(content: Content) -> some View {
        if enabled {
            content
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
                .visualEffect { view, proxy in
                    view.layerEffect(
                        ShaderLibrary.liquidGlassRefract(
                            .float2(proxy.size),
                            .float(5.5),
                            .float(0.18),
                            .float(0.16)
                        ),
                        maxSampleOffset: CGSize(width: 12, height: 12)
                    )
                }
                .overlay(
                    RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                        .strokeBorder(
                            LinearGradient(
                                colors: [.white.opacity(0.28), .white.opacity(0.06), .clear],
                                startPoint: .topLeading,
                                endPoint: .bottomTrailing
                            ),
                            lineWidth: 0.9
                        )
                )
                .shadow(color: .black.opacity(0.24), radius: 14, x: 0, y: 8)
        } else {
            content
                .background(Color.secondary.opacity(tintOpacity), in: RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                        .strokeBorder(.white.opacity(0.08), lineWidth: 0.6)
                )
        }
    }
}

public extension View {
    func liquidGlassChrome(cornerRadius: CGFloat = 24, enabled: Bool = true, tintOpacity: Double = 0.16) -> some View {
        modifier(LiquidGlassModifier(cornerRadius: cornerRadius, enabled: enabled, tintOpacity: tintOpacity))
    }

    func pressScaleFeedback() -> some View {
        buttonStyle(PressScaleButtonStyle())
    }
}

public struct PressScaleButtonStyle: ButtonStyle {
    public init() {}
    public func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.94 : 1.0)
            .animation(ExpressiveMotion.snappy, value: configuration.isPressed)
    }
}

public func formatDurationMs(_ ms: Int64) -> String {
    let totalSec = max(0, Int(ms / 1000))
    return String(format: "%d:%02d", totalSec / 60, totalSec % 60)
}
