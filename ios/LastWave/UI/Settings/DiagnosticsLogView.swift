import SwiftUI
import UIKit

public struct DiagnosticsLogView: View {
    @Environment(AppSettingsStore.self) private var settings
    @Environment(PlayerStore.self) private var player
    @Environment(\.dismiss) private var dismiss

    let theme: ResolvedTheme
    @State private var entries: [DiagnosticEntry] = DiagnosticsLog.shared.snapshot()
    @State private var selectedCategory: DiagnosticCategory?
    @State private var errorsOnly = false

    public init(theme: ResolvedTheme) { self.theme = theme }

    private var filtered: [DiagnosticEntry] {
        entries.filter { e in
            if let cat = selectedCategory, e.category != cat { return false }
            if errorsOnly && e.level != .error && e.level != .warn { return false }
            return true
        }
    }

    private var snapshotHeader: String {
        let spec = settings.selectedDeviceSpec()
        return """
        Device: \(spec.marketingName) (\(DeviceCatalog.currentMachineIdentifier)) · \(spec.chip)
        Audio Tier: \(settings.qualityTier.label) · Stream: \(player.activeStreamSource.isEmpty ? "Idle" : player.activeStreamSource)
        Codec: \(player.state.audioCodec ?? "—") · Route: \(player.state.outputRouteName)
        Haptics: \(MusicHapticsEngine.shared.activeBackendLabel)
        """
    }

    public var body: some View {
        let accentFg = theme.accentOnSurface
        List {
            Section("Live Snapshot") {
                Text(snapshotHeader).font(.system(.caption, design: .monospaced)).textSelection(.enabled)
                HStack(spacing: 12) {
                    Button("Copy Logs") {
                        UIPasteboard.general.string = DiagnosticsLog.shared.exportText(header: snapshotHeader)
                        UIHaptics.success()
                        player.showToast("Diagnostics copied")
                    }
                    .foregroundStyle(accentFg)
                    Spacer()
                    Button("Refresh") { entries = DiagnosticsLog.shared.snapshot() }
                    Spacer()
                    Button("Clear", role: .destructive) { DiagnosticsLog.shared.clear(); entries = [] }
                }
            }
            .listRowBackground(theme.surface)

            Section("Filters") {
                Toggle("Warnings & Errors Only", isOn: $errorsOnly).tint(accentFg)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        filterChip("All", isSelected: selectedCategory == nil) { selectedCategory = nil }
                        ForEach(DiagnosticCategory.allCases) { cat in
                            filterChip(cat.label, isSelected: selectedCategory == cat) { selectedCategory = cat }
                        }
                    }
                }
            }
            .listRowBackground(theme.surface)

            Section("Events (\(filtered.count))") {
                if filtered.isEmpty {
                    Text("No diagnostic events recorded yet.").font(.caption).foregroundStyle(.secondary)
                } else {
                    ForEach(filtered) { e in
                        VStack(alignment: .leading, spacing: 2) {
                            HStack(spacing: 6) {
                                Text(e.level.badge)
                                    .font(.system(size: 9, weight: .black, design: .monospaced))
                                    .foregroundStyle(e.level == .error ? .red : (e.level == .warn ? .orange : accentFg))
                                Text(e.category.rawValue.uppercased())
                                    .font(.system(size: 9, weight: .semibold, design: .monospaced)).foregroundStyle(.secondary)
                                Spacer()
                                Text(e.timestamp, style: .time).font(.system(size: 9, design: .monospaced)).foregroundStyle(.secondary)
                            }
                            Text(e.message).font(.system(.caption, design: .monospaced)).textSelection(.enabled)
                        }
                        .padding(.vertical, 2)
                    }
                }
            }
            .listRowBackground(theme.surface)
        }
        .scrollContentBackground(.hidden)
        .background(theme.background)
        .navigationTitle("Diagnostics Log")
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        .onAppear { entries = DiagnosticsLog.shared.snapshot() }
    }

    private func filterChip(_ title: String, isSelected: Bool, action: @escaping () -> Void) -> some View {
        Button { UIHaptics.selection(); action() } label: {
            Text(title).font(.caption.weight(.semibold)).padding(.horizontal, 12).padding(.vertical, 6)
                .background(isSelected ? theme.accent : theme.subtleFill, in: Capsule())
                .foregroundStyle(isSelected ? theme.accent.contrastingForeground : .primary)
        }
        .buttonStyle(.plain)
    }
}
