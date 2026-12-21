import Darwin
import Foundation
import SwiftUI
import UIKit

public enum DeviceFamily: String, Codable, Sendable {
    case iPhone
    case iPad

    public var label: String {
        switch self {
        case .iPhone: return "iPhone"
        case .iPad: return "iPad"
        }
    }
}

public enum AudioPerformanceTier: String, Codable, Sendable {
    case balanced
    case pro
    case flagship

    public var label: String {
        switch self {
        case .balanced: return "Balanced DSP (A13–A14)"
        case .pro: return "Pro DSP (A15–A16)"
        case .flagship: return "Flagship DSP (A17 Pro+ / M-Series)"
        }
    }
}

public struct AppleDeviceSpec: Identifiable, Hashable, Sendable {
    public var id: String { machineIdentifier }
    public let machineIdentifier: String
    public let aliases: [String]
    public let marketingName: String
    public let family: DeviceFamily
    public let chip: String
    public let logicalWidthPt: CGFloat
    public let logicalHeightPt: CGFloat
    public let hasDynamicIsland: Bool
    public let hasNotch: Bool
    public let isProMotion: Bool
    public let supportsHaptics: Bool
    public let performanceTier: AudioPerformanceTier

    public init(
        machineIdentifier: String,
        aliases: [String] = [],
        marketingName: String,
        family: DeviceFamily,
        chip: String,
        logicalWidthPt: CGFloat,
        logicalHeightPt: CGFloat,
        hasDynamicIsland: Bool = false,
        hasNotch: Bool = false,
        isProMotion: Bool = false,
        supportsHaptics: Bool,
        performanceTier: AudioPerformanceTier
    ) {
        self.machineIdentifier = machineIdentifier
        self.aliases = aliases
        self.marketingName = marketingName
        self.family = family
        self.chip = chip
        self.logicalWidthPt = logicalWidthPt
        self.logicalHeightPt = logicalHeightPt
        self.hasDynamicIsland = hasDynamicIsland
        self.hasNotch = hasNotch
        self.isProMotion = isProMotion
        self.supportsHaptics = supportsHaptics
        self.performanceTier = performanceTier
    }

    public func matches(_ identifier: String) -> Bool {
        machineIdentifier == identifier || aliases.contains(identifier)
    }

    public var screenBadge: String {
        "\(Int(logicalWidthPt))×\(Int(logicalHeightPt)) pt" + (isProMotion ? " · 120Hz" : "")
    }

    public var layoutProfile: DeviceLayoutProfile {
        let isPad = family == .iPad
        let hPad: CGFloat
        let artMax: CGFloat
        let gridCols: Int
        let navH: CGFloat
        let miniH: CGFloat

        if isPad {
            hPad = logicalWidthPt >= 1000 ? 32 : 24
            artMax = logicalWidthPt >= 1000 ? 400 : 340
            gridCols = logicalWidthPt >= 1000 ? 5 : 4
            navH = 74
            miniH = 68
        } else if logicalWidthPt >= 428 {
            hPad = 20
            artMax = 372
            gridCols = 2
            navH = 82
            miniH = 66
        } else if logicalWidthPt >= 400 {
            hPad = 18
            artMax = 344
            gridCols = 2
            navH = 82
            miniH = 64
        } else if logicalHeightPt <= 667 {
            hPad = 14
            artMax = 248
            gridCols = 2
            navH = 70
            miniH = 58
        } else {
            hPad = 16
            artMax = 312
            gridCols = 2
            navH = 80
            miniH = 62
        }

        let maxConcurrent: Int
        let sampleRate: Double
        let fftSize: Int
        switch performanceTier {
        case .balanced:
            maxConcurrent = 2; sampleRate = 48_000; fftSize = 1024
        case .pro:
            maxConcurrent = 3; sampleRate = 96_000; fftSize = 1024
        case .flagship:
            maxConcurrent = 4; sampleRate = 96_000; fftSize = 1024
        }

        return DeviceLayoutProfile(
            spec: self,
            artworkMaxSize: artMax,
            horizontalPadding: hPad,
            gridColumns: gridCols,
            bottomNavHeight: navH,
            miniPlayerHeight: miniH,
            prefersSideBySidePlayer: isPad || logicalWidthPt >= 540,
            maxDockWidth: isPad ? 460 : .infinity,
            preferredSampleRate: sampleRate,
            maxConcurrentDownloads: maxConcurrent,
            recommendedFFTSize: fftSize
        )
    }
}

/// Curated device layout + audio DSP profile derived from the user's confirmed Apple device (instead of raw guessing).
public struct DeviceLayoutProfile: Equatable, Sendable {
    public let spec: AppleDeviceSpec
    public let artworkMaxSize: CGFloat
    public let horizontalPadding: CGFloat
    public let gridColumns: Int
    public let bottomNavHeight: CGFloat
    public let miniPlayerHeight: CGFloat
    public let prefersSideBySidePlayer: Bool
    public let maxDockWidth: CGFloat
    public let preferredSampleRate: Double
    public let maxConcurrentDownloads: Int
    public let recommendedFFTSize: Int

    public var isPad: Bool { spec.family == .iPad }
    public var isProMotion: Bool { spec.isProMotion }
    public var hasDynamicIsland: Bool { spec.hasDynamicIsland }
    public var supportsHaptics: Bool { spec.supportsHaptics }
}

private struct DeviceProfileEnvironmentKey: EnvironmentKey {
    static let defaultValue: DeviceLayoutProfile = DeviceCatalog.detectedSpec().layoutProfile
}

public extension EnvironmentValues {
    var lastWaveDeviceProfile: DeviceLayoutProfile {
        get { self[DeviceProfileEnvironmentKey.self] }
        set { self[DeviceProfileEnvironmentKey.self] = newValue }
    }
}

public enum DeviceCatalog {
    /// Supported iPhones: iPhone 11 (A13) through latest iPhone 17 / Air / 17 Pro Max.
    public static let iPhones: [AppleDeviceSpec] = [
        // iPhone 17 Series (2025–2026)
        AppleDeviceSpec(machineIdentifier: "iPhone18,3", marketingName: "iPhone 17", family: .iPhone, chip: "A19", logicalWidthPt: 402, logicalHeightPt: 874, hasDynamicIsland: true, isProMotion: true, supportsHaptics: true, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPhone18,1", marketingName: "iPhone 17 Pro", family: .iPhone, chip: "A19 Pro", logicalWidthPt: 402, logicalHeightPt: 874, hasDynamicIsland: true, isProMotion: true, supportsHaptics: true, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPhone18,2", marketingName: "iPhone 17 Pro Max", family: .iPhone, chip: "A19 Pro", logicalWidthPt: 440, logicalHeightPt: 956, hasDynamicIsland: true, isProMotion: true, supportsHaptics: true, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPhone18,4", marketingName: "iPhone Air", family: .iPhone, chip: "A19 Pro", logicalWidthPt: 420, logicalHeightPt: 912, hasDynamicIsland: true, isProMotion: true, supportsHaptics: true, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPhone18,5", marketingName: "iPhone 17e", family: .iPhone, chip: "A19", logicalWidthPt: 390, logicalHeightPt: 844, hasNotch: true, supportsHaptics: true, performanceTier: .flagship),
        // iPhone 16 Series (2024–2025)
        AppleDeviceSpec(machineIdentifier: "iPhone17,3", marketingName: "iPhone 16", family: .iPhone, chip: "A18", logicalWidthPt: 393, logicalHeightPt: 852, hasDynamicIsland: true, supportsHaptics: true, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPhone17,4", marketingName: "iPhone 16 Plus", family: .iPhone, chip: "A18", logicalWidthPt: 430, logicalHeightPt: 932, hasDynamicIsland: true, supportsHaptics: true, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPhone17,1", marketingName: "iPhone 16 Pro", family: .iPhone, chip: "A18 Pro", logicalWidthPt: 402, logicalHeightPt: 874, hasDynamicIsland: true, isProMotion: true, supportsHaptics: true, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPhone17,2", marketingName: "iPhone 16 Pro Max", family: .iPhone, chip: "A18 Pro", logicalWidthPt: 440, logicalHeightPt: 956, hasDynamicIsland: true, isProMotion: true, supportsHaptics: true, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPhone17,5", marketingName: "iPhone 16e", family: .iPhone, chip: "A18", logicalWidthPt: 390, logicalHeightPt: 844, hasNotch: true, supportsHaptics: true, performanceTier: .flagship),
        // iPhone 15 Series (2023)
        AppleDeviceSpec(machineIdentifier: "iPhone15,4", marketingName: "iPhone 15", family: .iPhone, chip: "A16 Bionic", logicalWidthPt: 393, logicalHeightPt: 852, hasDynamicIsland: true, supportsHaptics: true, performanceTier: .pro),
        AppleDeviceSpec(machineIdentifier: "iPhone15,5", marketingName: "iPhone 15 Plus", family: .iPhone, chip: "A16 Bionic", logicalWidthPt: 430, logicalHeightPt: 932, hasDynamicIsland: true, supportsHaptics: true, performanceTier: .pro),
        AppleDeviceSpec(machineIdentifier: "iPhone16,1", marketingName: "iPhone 15 Pro", family: .iPhone, chip: "A17 Pro", logicalWidthPt: 393, logicalHeightPt: 852, hasDynamicIsland: true, isProMotion: true, supportsHaptics: true, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPhone16,2", marketingName: "iPhone 15 Pro Max", family: .iPhone, chip: "A17 Pro", logicalWidthPt: 430, logicalHeightPt: 932, hasDynamicIsland: true, isProMotion: true, supportsHaptics: true, performanceTier: .flagship),
        // iPhone 14 Series (2022–2023)
        AppleDeviceSpec(machineIdentifier: "iPhone14,7", marketingName: "iPhone 14", family: .iPhone, chip: "A15 Bionic", logicalWidthPt: 390, logicalHeightPt: 844, hasNotch: true, supportsHaptics: true, performanceTier: .pro),
        AppleDeviceSpec(machineIdentifier: "iPhone14,8", marketingName: "iPhone 14 Plus", family: .iPhone, chip: "A15 Bionic", logicalWidthPt: 428, logicalHeightPt: 926, hasNotch: true, supportsHaptics: true, performanceTier: .pro),
        AppleDeviceSpec(machineIdentifier: "iPhone15,2", marketingName: "iPhone 14 Pro", family: .iPhone, chip: "A16 Bionic", logicalWidthPt: 393, logicalHeightPt: 852, hasDynamicIsland: true, isProMotion: true, supportsHaptics: true, performanceTier: .pro),
        AppleDeviceSpec(machineIdentifier: "iPhone15,3", marketingName: "iPhone 14 Pro Max", family: .iPhone, chip: "A16 Bionic", logicalWidthPt: 430, logicalHeightPt: 932, hasDynamicIsland: true, isProMotion: true, supportsHaptics: true, performanceTier: .pro),
        AppleDeviceSpec(machineIdentifier: "iPhone14,6", marketingName: "iPhone SE (3rd gen)", family: .iPhone, chip: "A15 Bionic", logicalWidthPt: 375, logicalHeightPt: 667, supportsHaptics: true, performanceTier: .pro),
        // iPhone 13 Series (2021)
        AppleDeviceSpec(machineIdentifier: "iPhone14,4", marketingName: "iPhone 13 mini", family: .iPhone, chip: "A15 Bionic", logicalWidthPt: 375, logicalHeightPt: 812, hasNotch: true, supportsHaptics: true, performanceTier: .pro),
        AppleDeviceSpec(machineIdentifier: "iPhone14,5", marketingName: "iPhone 13", family: .iPhone, chip: "A15 Bionic", logicalWidthPt: 390, logicalHeightPt: 844, hasNotch: true, supportsHaptics: true, performanceTier: .pro),
        AppleDeviceSpec(machineIdentifier: "iPhone14,2", marketingName: "iPhone 13 Pro", family: .iPhone, chip: "A15 Bionic", logicalWidthPt: 390, logicalHeightPt: 844, hasNotch: true, isProMotion: true, supportsHaptics: true, performanceTier: .pro),
        AppleDeviceSpec(machineIdentifier: "iPhone14,3", marketingName: "iPhone 13 Pro Max", family: .iPhone, chip: "A15 Bionic", logicalWidthPt: 428, logicalHeightPt: 926, hasNotch: true, isProMotion: true, supportsHaptics: true, performanceTier: .pro),
        // iPhone 12 Series (2020)
        AppleDeviceSpec(machineIdentifier: "iPhone13,1", marketingName: "iPhone 12 mini", family: .iPhone, chip: "A14 Bionic", logicalWidthPt: 375, logicalHeightPt: 812, hasNotch: true, supportsHaptics: true, performanceTier: .balanced),
        AppleDeviceSpec(machineIdentifier: "iPhone13,2", marketingName: "iPhone 12", family: .iPhone, chip: "A14 Bionic", logicalWidthPt: 390, logicalHeightPt: 844, hasNotch: true, supportsHaptics: true, performanceTier: .balanced),
        AppleDeviceSpec(machineIdentifier: "iPhone13,3", marketingName: "iPhone 12 Pro", family: .iPhone, chip: "A14 Bionic", logicalWidthPt: 390, logicalHeightPt: 844, hasNotch: true, supportsHaptics: true, performanceTier: .balanced),
        AppleDeviceSpec(machineIdentifier: "iPhone13,4", marketingName: "iPhone 12 Pro Max", family: .iPhone, chip: "A14 Bionic", logicalWidthPt: 428, logicalHeightPt: 926, hasNotch: true, supportsHaptics: true, performanceTier: .balanced),
        // iPhone 11 Series (2019–2020, A13 Bionic minimum)
        AppleDeviceSpec(machineIdentifier: "iPhone12,1", marketingName: "iPhone 11", family: .iPhone, chip: "A13 Bionic", logicalWidthPt: 414, logicalHeightPt: 896, hasNotch: true, supportsHaptics: true, performanceTier: .balanced),
        AppleDeviceSpec(machineIdentifier: "iPhone12,3", marketingName: "iPhone 11 Pro", family: .iPhone, chip: "A13 Bionic", logicalWidthPt: 375, logicalHeightPt: 812, hasNotch: true, supportsHaptics: true, performanceTier: .balanced),
        AppleDeviceSpec(machineIdentifier: "iPhone12,5", marketingName: "iPhone 11 Pro Max", family: .iPhone, chip: "A13 Bionic", logicalWidthPt: 414, logicalHeightPt: 896, hasNotch: true, supportsHaptics: true, performanceTier: .balanced),
        AppleDeviceSpec(machineIdentifier: "iPhone12,8", marketingName: "iPhone SE (2nd gen)", family: .iPhone, chip: "A13 Bionic", logicalWidthPt: 375, logicalHeightPt: 667, supportsHaptics: true, performanceTier: .balanced),
    ]

    /// Supported iPads: iPad mini (6th gen) / A14+ Air & standard / M1–M4 Air & Pro (fast audio DSP chips).
    public static let iPads: [AppleDeviceSpec] = [
        // iPad mini
        AppleDeviceSpec(machineIdentifier: "iPad16,1", aliases: ["iPad16,2"], marketingName: "iPad mini (A17 Pro)", family: .iPad, chip: "A17 Pro", logicalWidthPt: 744, logicalHeightPt: 1133, supportsHaptics: false, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPad14,1", aliases: ["iPad14,2"], marketingName: "iPad mini (6th gen)", family: .iPad, chip: "A15 Bionic", logicalWidthPt: 744, logicalHeightPt: 1133, supportsHaptics: false, performanceTier: .pro),
        // iPad Pro M4 / M2 / M1
        AppleDeviceSpec(machineIdentifier: "iPad16,5", aliases: ["iPad16,6"], marketingName: "iPad Pro 13-inch (M4)", family: .iPad, chip: "M4", logicalWidthPt: 1032, logicalHeightPt: 1376, isProMotion: true, supportsHaptics: false, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPad16,3", aliases: ["iPad16,4"], marketingName: "iPad Pro 11-inch (M4)", family: .iPad, chip: "M4", logicalWidthPt: 834, logicalHeightPt: 1210, isProMotion: true, supportsHaptics: false, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPad14,5", aliases: ["iPad14,6"], marketingName: "iPad Pro 12.9-inch (M2)", family: .iPad, chip: "M2", logicalWidthPt: 1024, logicalHeightPt: 1366, isProMotion: true, supportsHaptics: false, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPad14,3", aliases: ["iPad14,4"], marketingName: "iPad Pro 11-inch (M2)", family: .iPad, chip: "M2", logicalWidthPt: 834, logicalHeightPt: 1194, isProMotion: true, supportsHaptics: false, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPad13,8", aliases: ["iPad13,9", "iPad13,10", "iPad13,11"], marketingName: "iPad Pro 12.9-inch (M1)", family: .iPad, chip: "M1", logicalWidthPt: 1024, logicalHeightPt: 1366, isProMotion: true, supportsHaptics: false, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPad13,4", aliases: ["iPad13,5", "iPad13,6", "iPad13,7"], marketingName: "iPad Pro 11-inch (M1)", family: .iPad, chip: "M1", logicalWidthPt: 834, logicalHeightPt: 1194, isProMotion: true, supportsHaptics: false, performanceTier: .flagship),
        // iPad Air M4 / M3 / M2 / M1 / A14
        AppleDeviceSpec(machineIdentifier: "iPad16,10", aliases: ["iPad16,11"], marketingName: "iPad Air 13-inch (M4)", family: .iPad, chip: "M4", logicalWidthPt: 1024, logicalHeightPt: 1366, supportsHaptics: false, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPad16,8", aliases: ["iPad16,9"], marketingName: "iPad Air 11-inch (M4)", family: .iPad, chip: "M4", logicalWidthPt: 820, logicalHeightPt: 1180, supportsHaptics: false, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPad15,5", aliases: ["iPad15,6"], marketingName: "iPad Air 13-inch (M3)", family: .iPad, chip: "M3", logicalWidthPt: 1024, logicalHeightPt: 1366, supportsHaptics: false, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPad15,3", aliases: ["iPad15,4"], marketingName: "iPad Air 11-inch (M3)", family: .iPad, chip: "M3", logicalWidthPt: 820, logicalHeightPt: 1180, supportsHaptics: false, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPad14,10", aliases: ["iPad14,11"], marketingName: "iPad Air 13-inch (M2)", family: .iPad, chip: "M2", logicalWidthPt: 1024, logicalHeightPt: 1366, supportsHaptics: false, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPad14,8", aliases: ["iPad14,9"], marketingName: "iPad Air 11-inch (M2)", family: .iPad, chip: "M2", logicalWidthPt: 820, logicalHeightPt: 1180, supportsHaptics: false, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPad13,16", aliases: ["iPad13,17"], marketingName: "iPad Air (5th gen, M1)", family: .iPad, chip: "M1", logicalWidthPt: 820, logicalHeightPt: 1180, supportsHaptics: false, performanceTier: .flagship),
        AppleDeviceSpec(machineIdentifier: "iPad13,1", aliases: ["iPad13,2"], marketingName: "iPad Air (4th gen)", family: .iPad, chip: "A14 Bionic", logicalWidthPt: 820, logicalHeightPt: 1180, supportsHaptics: false, performanceTier: .balanced),
        // iPad (10th gen & A16)
        AppleDeviceSpec(machineIdentifier: "iPad15,7", aliases: ["iPad15,8"], marketingName: "iPad (A16)", family: .iPad, chip: "A16 Bionic", logicalWidthPt: 820, logicalHeightPt: 1180, supportsHaptics: false, performanceTier: .pro),
        AppleDeviceSpec(machineIdentifier: "iPad13,18", aliases: ["iPad13,19"], marketingName: "iPad (10th gen)", family: .iPad, chip: "A14 Bionic", logicalWidthPt: 820, logicalHeightPt: 1180, supportsHaptics: false, performanceTier: .balanced),
    ]

    public static var all: [AppleDeviceSpec] { iPhones + iPads }

    public static func spec(for id: String) -> AppleDeviceSpec? {
        all.first { $0.matches(id) }
    }

    public static let currentMachineIdentifier: String = {
        var sysInfo = utsname()
        uname(&sysInfo)
        let mirror = Mirror(reflecting: sysInfo.machine)
        return mirror.children.reduce(into: "") { identifier, element in
            guard let value = element.value as? Int8, value != 0 else { return }
            identifier.append(Character(UnicodeScalar(UInt8(bitPattern: value))))
        }
    }()

    public static func detectedSpec() -> AppleDeviceSpec {
        #if targetEnvironment(simulator)
        let isPadSim = UIDevice.current.userInterfaceIdiom == .pad
        return isPadSim
            ? (spec(for: "iPad14,1") ?? iPads[0])
            : (spec(for: "iPhone18,3") ?? iPhones[0])
        #else
        if let exact = spec(for: currentMachineIdentifier) { return exact }
        // Future unknown newer devices: derive safe flagship fallback by family
        if currentMachineIdentifier.hasPrefix("iPad") {
            return AppleDeviceSpec(
                machineIdentifier: currentMachineIdentifier,
                marketingName: "iPad (\(currentMachineIdentifier))",
                family: .iPad,
                chip: "Apple Silicon",
                logicalWidthPt: 834,
                logicalHeightPt: 1194,
                isProMotion: true,
                supportsHaptics: false,
                performanceTier: .flagship
            )
        }
        return AppleDeviceSpec(
            machineIdentifier: currentMachineIdentifier,
            marketingName: "iPhone (\(currentMachineIdentifier))",
            family: .iPhone,
            chip: "Apple Silicon",
            logicalWidthPt: 402,
            logicalHeightPt: 874,
            hasDynamicIsland: true,
            isProMotion: true,
            supportsHaptics: true,
            performanceTier: .flagship
        )
        #endif
    }
}

public enum DeviceSupportCheck {
    /// Parses major generation number from identifiers like "iPhone12,1" -> 12 or "iPad14,1" -> 14.
    private static func majorNumber(prefix: String, from id: String) -> Int? {
        guard id.hasPrefix(prefix) else { return nil }
        let rest = id.dropFirst(prefix.count)
        let head = rest.split(separator: ",").first ?? rest[...]
        return Int(head)
    }

    public static var isCurrentHardwareSupported: Bool {
        #if targetEnvironment(simulator)
        return true
        #else
        let id = DeviceCatalog.currentMachineIdentifier
        if DeviceCatalog.spec(for: id) != nil { return true }
        if let maj = majorNumber(prefix: "iPhone", from: id) {
            return maj >= 12 // iPhone 11 / A13 Bionic and newer
        }
        if let maj = majorNumber(prefix: "iPad", from: id) {
            return maj >= 13 // iPad Air 4 (A14), iPad 10 (A14), iPad mini 6 (A15), Pro M1+ and newer
        }
        return false
        #endif
    }
}
