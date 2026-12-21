import Foundation
import Observation

public enum DiagnosticCategory: String, CaseIterable, Identifiable, Sendable {
    case audio, stream, haptics, downloads, device, system
    public var id: String { rawValue }
    public var label: String { rawValue.capitalized }
}

public enum DiagnosticLevel: String, CaseIterable, Sendable {
    case info, warn, error
    public var badge: String {
        switch self {
        case .info: return "INFO"
        case .warn: return "WARN"
        case .error: return "ERR"
        }
    }
}

public struct DiagnosticEntry: Identifiable, Equatable, Sendable {
    public let id: UUID
    public let timestamp: Date
    public let category: DiagnosticCategory
    public let level: DiagnosticLevel
    public let message: String

    public init(id: UUID = UUID(), timestamp: Date = Date(), category: DiagnosticCategory, level: DiagnosticLevel, message: String) {
        self.id = id
        self.timestamp = timestamp
        self.category = category
        self.level = level
        self.message = message
    }

    private static let formatterLock = NSLock()
    private static let lineFormatter: DateFormatter = {
        let df = DateFormatter()
        df.dateFormat = "HH:mm:ss.SSS"
        return df
    }()

    public var formattedLine: String {
        let ts = Self.formatterLock.withLock { Self.lineFormatter.string(from: timestamp) }
        return "[\(ts)] [\(level.badge)] [\(category.rawValue)] \(message)"
    }
}

/// Crash-safe bounded ring-buffer diagnostics log for inspecting LiveContainer audio/haptics/stream events on-device.
public final class DiagnosticsLog: @unchecked Sendable {
    public static let shared = DiagnosticsLog()

    private let lock = NSLock()
    private let maxEntries = 250
    private var buffer: [DiagnosticEntry] = []
    public var onUpdate: (@Sendable () -> Void)?

    public init() {}

    public func record(_ category: DiagnosticCategory, _ level: DiagnosticLevel = .info, _ message: String) {
        let entry = DiagnosticEntry(category: category, level: level, message: message)
        lock.withLock {
            buffer.append(entry)
            if buffer.count > maxEntries {
                buffer.removeFirst(buffer.count - maxEntries)
            }
        }
        onUpdate?()
    }

    public func snapshot() -> [DiagnosticEntry] {
        lock.withLock { Array(buffer.reversed()) }
    }

    public func clear() {
        lock.withLock { buffer.removeAll() }
        onUpdate?()
    }

    public func exportText(header: String = "") -> String {
        let lines = snapshot().reversed().map(\.formattedLine)
        if header.isEmpty { return lines.joined(separator: "\n") }
        return header + "\n---\n" + lines.joined(separator: "\n")
    }
}
