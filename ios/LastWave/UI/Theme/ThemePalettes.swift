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
    public let isAMOLED: Bool
    public let accentHex: String

    public init(
        accent: Color,
        secondary: Color,
        background: Color,
        surface: Color,
        surfaceElevated: Color,
        isDark: Bool,
        isAMOLED: Bool = false,
        accentHex: String
    ) {
        self.accent = accent
        self.secondary = secondary
        self.background = background
        self.surface = surface
        self.surfaceElevated = surfaceElevated
        self.isDark = isDark
        self.isAMOLED = isAMOLED
        self.accentHex = accentHex
    }

    public var hairlineBorder: Color {
        isDark ? .white.opacity(isAMOLED ? 0.14 : 0.10) : .black.opacity(0.08)
    }

    public var subtleFill: Color {
        isDark ? .white.opacity(isAMOLED ? 0.08 : 0.06) : .black.opacity(0.045)
    }

    public var accentOnBackground: Color {
        readableAccent(against: background)
    }

    public var accentOnSurface: Color {
        readableAccent(against: surface)
    }

    public var accentOnElevated: Color {
        readableAccent(against: surfaceElevated)
    }

    /// Ensures accent-tinted text and glyphs meet WCAG AA contrast across Light, Dark, and AMOLED.
    public func readableAccent(against bg: Color, minimumRatio: Double = 4.5) -> Color {
        if accent.contrastRatio(against: bg) >= minimumRatio { return accent }
        let ui = UIColor(accent)
        var h: CGFloat = 0, s: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        guard ui.getHue(&h, saturation: &s, brightness: &b, alpha: &a) else {
            return bg.relativeLuminance > 0.5 ? Color(hex: "#18181B") : Color(hex: "#F4F4F5")
        }
        let lightBg = bg.relativeLuminance > 0.5
        if lightBg {
            var candB = b
            var candS = min(1.0, max(s, s > 0.08 ? 0.58 : 0.0))
            for _ in 0..<14 {
                candB = max(0.14, candB - 0.065)
                let candidate = Color(uiColor: UIColor(hue: h, saturation: candS, brightness: candB, alpha: 1.0))
                if candidate.contrastRatio(against: bg) >= minimumRatio { return candidate }
                candS = min(1.0, candS + 0.03)
            }
            return Color(uiColor: UIColor(hue: h, saturation: candS, brightness: 0.24, alpha: 1.0))
        } else {
            var candB = b
            var candS = s
            for _ in 0..<14 {
                candB = min(1.0, candB + 0.07)
                if candB >= 0.94 { candS = max(0.18, candS - 0.07) }
                let candidate = Color(uiColor: UIColor(hue: h, saturation: candS, brightness: candB, alpha: 1.0))
                if candidate.contrastRatio(against: bg) >= minimumRatio { return candidate }
            }
            return Color(uiColor: UIColor(hue: h, saturation: 0.24, brightness: 0.96, alpha: 1.0))
        }
    }

    @MainActor public static func resolve(settings: AppSettingsStore, colorScheme: ColorScheme, artworkDominantHex: String) -> ResolvedTheme {
        let isDark: Bool = {
            switch settings.themeMode {
            case .system: return colorScheme == .dark
            case .light: return false
            case .dark: return true
            }
        }()
        let isAMOLED = isDark && settings.amoledPureBlack
        let palette = LastWavePalette.byID(settings.selectedPaletteID)
        let accentHex: String = {
            switch settings.accentMode {
            case .monochrome: return isDark ? "#E4E4E7" : "#27272A"
            case .dynamic: return artworkDominantHex.isEmpty ? palette.accentHex : artworkDominantHex
            case .manual: return settings.customAccentHex.isEmpty ? palette.accentHex : settings.customAccentHex
            }
        }()
        let bg: Color = isDark
            ? (isAMOLED ? .black : Color(hex: "#0C0C0E"))
            : Color(hex: "#F2F6F5")
        let surf: Color = isDark
            ? (isAMOLED ? Color(hex: "#0B0B0D") : Color(hex: "#161619"))
            : Color(hex: "#FFFFFF")
        let elev: Color = isDark
            ? (isAMOLED ? Color(hex: "#16161B") : Color(hex: "#232328"))
            : Color(hex: "#E6ECEA")
        return ResolvedTheme(
            accent: Color(hex: accentHex),
            secondary: palette.secondary,
            background: bg,
            surface: surf,
            surfaceElevated: elev,
            isDark: isDark,
            isAMOLED: isAMOLED,
            accentHex: accentHex
        )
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
        if !ui.getRed(&r, green: &g, blue: &b, alpha: &a) {
            var w: CGFloat = 0
            ui.getWhite(&w, alpha: &a)
            r = w; g = w; b = w
        }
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

    func mixed(with other: Color, fraction: Double) -> Color {
        let t = min(1.0, max(0.0, fraction))
        let u1 = UIColor(self)
        let u2 = UIColor(other)
        var r1: CGFloat = 0, g1: CGFloat = 0, b1: CGFloat = 0, a1: CGFloat = 1
        var r2: CGFloat = 0, g2: CGFloat = 0, b2: CGFloat = 0, a2: CGFloat = 1
        if !u1.getRed(&r1, green: &g1, blue: &b1, alpha: &a1) {
            var w: CGFloat = 0; u1.getWhite(&w, alpha: &a1); r1 = w; g1 = w; b1 = w
        }
        if !u2.getRed(&r2, green: &g2, blue: &b2, alpha: &a2) {
            var w: CGFloat = 0; u2.getWhite(&w, alpha: &a2); r2 = w; g2 = w; b2 = w
        }
        return Color(
            .sRGB,
            red: Double(r1) + (Double(r2) - Double(r1)) * t,
            green: Double(g1) + (Double(g2) - Double(g1)) * t,
            blue: Double(b1) + (Double(b2) - Double(b1)) * t,
            opacity: Double(a1) + (Double(a2) - Double(a1)) * t
        )
    }
}

public enum ArtworkPaletteExtractor {
    private final class PaletteCache: @unchecked Sendable {
        private let lock = NSLock()
        private var store: [String: (dominant: String, mesh: [String])] = [:]
        func get(_ key: String) -> (dominant: String, mesh: [String])? {
            lock.withLock { store[key] }
        }
        func set(_ key: String, value: (dominant: String, mesh: [String])) {
            lock.withLock {
                if store.count > 80 { store.removeAll(keepingCapacity: true) }
                store[key] = value
            }
        }
    }

    private static let cache = PaletteCache()
    private static let defaultPalette: (dominant: String, mesh: [String]) = (
        "#C9FB00",
        ["#012226", "#063E45", "#147E70", "#C9FB00", "#080F1C", "#38E5B7", "#01181B", "#23656E", "#0A444C"]
    )

    /// Extracts a 3x3 MeshGradient palette + dominant vibrant hex with memory & URLCache reuse.
    public static func extract(from urlString: String?) async -> (dominant: String, mesh: [String]) {
        guard let urlString, !urlString.isEmpty, let url = URL(string: urlString) else {
            return defaultPalette
        }
        if let hit = cache.get(urlString) {
            return hit
        }
        let req = URLRequest(url: url, cachePolicy: .returnCacheDataElseLoad, timeoutInterval: 10)
        let rawData: Data?
        if let cached = URLCache.shared.cachedResponse(for: req)?.data, !cached.isEmpty {
            rawData = cached
        } else {
            rawData = try? await HTTPClient.shared.data(for: req, maxBytes: 2 * 1024 * 1024).0
        }
        guard let data = rawData, let image = UIImage(data: data), let cg = image.cgImage else {
            return defaultPalette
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
        let result = (bestHex, hexes)
        cache.set(urlString, value: result)
        return result
    }
}
