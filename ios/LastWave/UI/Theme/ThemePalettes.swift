import CoreImage
import SwiftUI
import UIKit

public struct LastWavePalette: Identifiable, Hashable, Sendable {
    public let id: String
    public let name: String
    public let accentHex: String
    public let surfaceHex: String
    public let secondaryHex: String

    public var accent: Color { Color(hex: accentHex) }
    public var surface: Color { Color(hex: surfaceHex) }
    public var secondary: Color { Color(hex: secondaryHex) }

    /// All 19 exact palettes grounded in Md3SchemeBuilder.kt, SettingsAppearanceSection.kt, and WrappedPalettes.kt.
    public static let all19: [LastWavePalette] = [
        LastWavePalette(id: "lastwave", name: "LastWave Signature", accentHex: "#C9FB00", surfaceHex: "#012226", secondaryHex: "#38E5B7"),
        LastWavePalette(id: "crimson", name: "Crimson", accentHex: "#E03030", surfaceHex: "#1A0A0B", secondaryHex: "#FF8A80"),
        LastWavePalette(id: "violet", name: "Violet", accentHex: "#7C4DFF", surfaceHex: "#110D1F", secondaryHex: "#B388FF"),
        LastWavePalette(id: "ocean", name: "Ocean", accentHex: "#2196C6", surfaceHex: "#091820", secondaryHex: "#67E8F9"),
        LastWavePalette(id: "sage", name: "Sage", accentHex: "#6B9E6B", surfaceHex: "#0D170E", secondaryHex: "#A5D6A7"),
        LastWavePalette(id: "amber", name: "Amber", accentHex: "#E0A030", surfaceHex: "#1A1308", secondaryHex: "#FFD54F"),
        LastWavePalette(id: "rose", name: "Rose", accentHex: "#E0507A", surfaceHex: "#1C0B12", secondaryHex: "#F48FB1"),
        LastWavePalette(id: "vanilla_gold", name: "Vanilla Gold", accentHex: "#D9BD82", surfaceHex: "#17140D", secondaryHex: "#FDE68A"),
        LastWavePalette(id: "monochrome", name: "Monochrome", accentHex: "#777777", surfaceHex: "#111113", secondaryHex: "#CBD5E1"),
        LastWavePalette(id: "oceanic_midnight", name: "Oceanic Midnight", accentHex: "#67E8F9", surfaceHex: "#080F1C", secondaryHex: "#467D91"),
        LastWavePalette(id: "emerald_silk", name: "Emerald Silk", accentHex: "#B5DF8E", surfaceHex: "#052E35", secondaryHex: "#147E70"),
        LastWavePalette(id: "supernova_crimson", name: "After Hours Crimson", accentHex: "#F29B58", surfaceHex: "#090E19", secondaryHex: "#8C252B"),
        LastWavePalette(id: "ultramarine_cascade", name: "Ultramarine Cascade", accentHex: "#818CF8", surfaceHex: "#0B1033", secondaryHex: "#1D4ED8"),
        LastWavePalette(id: "editorial_cover", name: "Cover Story", accentHex: "#FDE68A", surfaceHex: "#18181B", secondaryHex: "#3F1D24"),
        LastWavePalette(id: "oceanic_jade", name: "Oceanic Jade", accentHex: "#A8DFCD", surfaceHex: "#041826", secondaryHex: "#467B79"),
        LastWavePalette(id: "temporal_orbit", name: "Temporal Orbit", accentHex: "#FEF3C7", surfaceHex: "#090C18", secondaryHex: "#D97706"),
        LastWavePalette(id: "lunar_obsidian", name: "Night Rider Galaxy", accentHex: "#CBD5E1", surfaceHex: "#090C18", secondaryHex: "#475569"),
        LastWavePalette(id: "glass_archive", name: "Glass Archive", accentHex: "#FDE68A", surfaceHex: "#0A0E18", secondaryHex: "#F97316"),
        LastWavePalette(id: "verdict_poster", name: "Theatrical Poster", accentHex: "#D8B47A", surfaceHex: "#090D14", secondaryHex: "#702B32"),
    ]

    public static func byID(_ id: String) -> LastWavePalette {
        all19.first { $0.id == id } ?? all19[0]
    }
}

public struct ResolvedTheme: Sendable {
    public let accent: Color
    public let secondary: Color
    public let background: Color
    public let surface: Color
    public let surfaceElevated: Color
    public let isDark: Bool
    public let accentHex: String

    @MainActor public static func resolve(settings: AppSettingsStore, colorScheme: ColorScheme, artworkDominantHex: String) -> ResolvedTheme {
        let isDark: Bool = {
            switch settings.themeMode {
            case .system: return colorScheme == .dark
            case .light: return false
            case .dark: return true
            }
        }()
        let palette = LastWavePalette.byID(settings.selectedPaletteID)
        let accentHex: String = {
            switch settings.accentMode {
            case .monochrome: return isDark ? "#E4E4E7" : "#27272A"
            case .dynamic: return artworkDominantHex.isEmpty ? palette.accentHex : artworkDominantHex
            case .manual: return settings.customAccentHex.isEmpty ? palette.accentHex : settings.customAccentHex
            }
        }()
        let bg: Color = isDark
            ? (settings.amoledPureBlack ? .black : Color(hex: "#0C0C0E"))
            : Color(hex: "#F2F6F5")
        let surf: Color = isDark
            ? (settings.amoledPureBlack ? Color(hex: "#070707") : Color(hex: "#161619"))
            : Color(hex: "#FFFFFF")
        let elev: Color = isDark
            ? (settings.amoledPureBlack ? Color(hex: "#141414") : Color(hex: "#232328"))
            : Color(hex: "#E6ECEA")
        return ResolvedTheme(accent: Color(hex: accentHex), secondary: palette.secondary, background: bg, surface: surf, surfaceElevated: elev, isDark: isDark, accentHex: accentHex)
    }
}

public extension Color {
    init(hex: String) {
        let clean = hex.trimmingCharacters(in: CharacterSet.alphanumerics.inverted)
        var int: UInt64 = 0
        Scanner(string: clean).scanHexInt64(&int)
        let a, r, g, b: UInt64
        switch clean.count {
        case 3: (a, r, g, b) = (255, (int >> 8) * 17, (int >> 4 & 0xF) * 17, (int & 0xF) * 17)
        case 6: (a, r, g, b) = (255, int >> 16, int >> 8 & 0xFF, int & 0xFF)
        case 8: (a, r, g, b) = (int >> 24, int >> 16 & 0xFF, int >> 8 & 0xFF, int & 0xFF)
        default: (a, r, g, b) = (255, 201, 251, 0)
        }
        self.init(.sRGB, red: Double(r) / 255, green: Double(g) / 255, blue: Double(b) / 255, opacity: Double(a) / 255)
    }

    var toHex: String {
        let ui = UIColor(self)
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        ui.getRed(&r, green: &g, blue: &b, alpha: &a)
        return String(format: "#%02X%02X%02X", Int(r * 255), Int(g * 255), Int(b * 255))
    }

    /// WCAG 2.1 relative luminance matching ColorContrastHelper.kt.
    var relativeLuminance: Double {
        let ui = UIColor(self)
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        ui.getRed(&r, green: &g, blue: &b, alpha: &a)
        func lin(_ c: Double) -> Double { c <= 0.04045 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4) }
        return 0.2126 * lin(Double(r)) + 0.7152 * lin(Double(g)) + 0.0722 * lin(Double(b))
    }

    func contrastRatio(against other: Color) -> Double {
        let l1 = relativeLuminance, l2 = other.relativeLuminance
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    var contrastingForeground: Color {
        contrastRatio(against: .white) >= contrastRatio(against: .black) ? .white : .black
    }
}

public enum ArtworkPaletteExtractor {
    /// Extracts a 3x3 MeshGradient palette + dominant vibrant hex from remote artwork URL.
    public static func extract(from urlString: String?) async -> (dominant: String, mesh: [String]) {
        guard let urlString, let url = URL(string: urlString),
              let (data, _) = try? await HTTPClient.shared.data(for: URLRequest(url: url), maxBytes: 2 * 1024 * 1024),
              let image = UIImage(data: data), let cg = image.cgImage else {
            return ("#C9FB00", ["#012226", "#063E45", "#147E70", "#C9FB00", "#080F1C", "#38E5B7", "#01181B", "#23656E", "#0A444C"])
        }
        let width = 3, height = 3
        var bytes = [UInt8](repeating: 0, count: width * height * 4)
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        guard let ctx = CGContext(data: &bytes, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4, space: colorSpace, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else {
            return ("#C9FB00", Array(repeating: "#012226", count: 9))
        }
        ctx.interpolationQuality = .medium
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: width, height: height))
        var hexes: [String] = []
        var bestHex = "#C9FB00"; var bestSat: CGFloat = -1
        for i in 0..<(width * height) {
            let r = CGFloat(bytes[i * 4]) / 255.0
            let g = CGFloat(bytes[i * 4 + 1]) / 255.0
            let b = CGFloat(bytes[i * 4 + 2]) / 255.0
            let hex = String(format: "#%02X%02X%02X", bytes[i * 4], bytes[i * 4 + 1], bytes[i * 4 + 2])
            hexes.append(hex)
            var h: CGFloat = 0, s: CGFloat = 0, v: CGFloat = 0, a: CGFloat = 0
            UIColor(red: r, green: g, blue: b, alpha: 1).getHue(&h, saturation: &s, brightness: &v, alpha: &a)
            let score = s * (v > 0.25 && v < 0.92 ? 1.0 : 0.4)
            if score > bestSat { bestSat = score; bestHex = hex }
        }
        return (bestHex, hexes)
    }
}
