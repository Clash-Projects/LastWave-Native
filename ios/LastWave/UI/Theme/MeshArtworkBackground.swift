import SwiftUI

public struct MeshArtworkBackground: View {
    public let paletteHexes: [String]
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    public var pulseLevel: Float = 0
    public var amoled: Bool = false

    public init(paletteHexes: [String], pulseLevel: Float = 0, amoled: Bool = false) {
        self.paletteHexes = paletteHexes
        self.pulseLevel = pulseLevel
        self.amoled = amoled
    }

    public var body: some View {
        let colors = normalizedColors()
        let p: Float = reduceMotion ? 0 : min(0.08, max(0, Float(pulseLevel) * 0.06))
        MeshGradient(
            width: 3,
            height: 3,
            points: [
                SIMD2(0.0, 0.0), SIMD2(0.5, 0.0), SIMD2(1.0, 0.0),
                SIMD2(0.0, 0.5), SIMD2(0.5 + p * 0.5, 0.5 - p * 0.4), SIMD2(1.0, 0.5),
                SIMD2(0.0, 1.0), SIMD2(0.5, 1.0), SIMD2(1.0, 1.0),
            ],
            colors: colors
        )
        .overlay(Color.black.opacity(amoled ? 0.68 : 0.36))
        .overlay(
            LinearGradient(
                stops: [
                    .init(color: .black.opacity(amoled ? 0.36 : 0.22), location: 0.0),
                    .init(color: .clear, location: 0.35),
                    .init(color: .black.opacity(amoled ? 0.48 : 0.34), location: 1.0),
                ],
                startPoint: .top,
                endPoint: .bottom
            )
        )
        .ignoresSafeArea()
        .animation(reduceMotion ? nil : .easeInOut(duration: 0.9), value: paletteHexes)
    }

    private func normalizedColors() -> [Color] {
        var list = paletteHexes.prefix(9).map { Color(hex: $0) }
        while list.count < 9 { list.append(Color(hex: "#012226")) }
        return list
    }
}
