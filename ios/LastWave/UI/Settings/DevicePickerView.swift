import SwiftUI

/// Direct Apple device profile switcher accessible from Settings -> Device Profile & Setup.
public struct DevicePickerView: View {
    @Environment(AppSettingsStore.self) private var settings
    @Environment(PlayerStore.self) private var player
    @Environment(\.dismiss) private var dismiss

    let theme: ResolvedTheme
    @State private var search = ""
    @State private var familyFilter = 0 // 0=All, 1=iPhone 11+, 2=iPad mini 6+

    public init(theme: ResolvedTheme) { self.theme = theme }

    private var filtered: [AppleDeviceSpec] {
        let base: [AppleDeviceSpec]
        switch familyFilter {
        case 1: base = DeviceCatalog.iPhones
        case 2: base = DeviceCatalog.iPads
        default: base = DeviceCatalog.all
        }
        let q = search.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !q.isEmpty else { return base }
        return base.filter {
            $0.marketingName.lowercased().contains(q)
            || $0.chip.lowercased().contains(q)
            || $0.machineIdentifier.lowercased().contains(q)
        }
    }

    public var body: some View {
        let accentFg = theme.accentOnSurface
        let detected = DeviceCatalog.detectedSpec()
        let active = settings.selectedDeviceSpec()

        List {
            Section {
                HStack(spacing: 12) {
                    Image(systemName: detected.family == .iPad ? "ipad" : "iphone")
                        .font(.title3).foregroundStyle(accentFg)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Detected: \(detected.marketingName)")
                            .font(.subheadline.weight(.semibold))
                        Text("\(detected.chip) · \(detected.screenBadge)")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button("Auto") {
                        UIHaptics.selection()
                        settings.selectedDeviceID = detected.machineIdentifier
                        DiagnosticsLog.shared.record(.device, .info, "Device profile reset to detected: \(detected.marketingName)")
                        player.showToast("Using \(detected.marketingName)")
                    }
                    .font(.caption.bold())
                    .padding(.horizontal, 12).padding(.vertical, 6)
                    .background(active.matches(detected.machineIdentifier) ? accentFg : theme.subtleFill, in: Capsule())
                    .foregroundStyle(active.matches(detected.machineIdentifier) ? theme.accent.contrastingForeground : .primary)
                }
            } header: {
                Text("Hardware Detection")
            }
            .listRowBackground(theme.surface)

            Section {
                Picker("Device Family", selection: $familyFilter) {
                    Text("All").tag(0)
                    Text("iPhone 11+").tag(1)
                    Text("iPad mini 6+").tag(2)
                }
                .pickerStyle(.segmented)
                .onChange(of: familyFilter) { _, _ in UIHaptics.selection() }
            }
            .listRowBackground(Color.clear)
            .listRowInsets(EdgeInsets(top: 4, leading: 0, bottom: 4, trailing: 0))

            Section("Supported Devices (\(filtered.count))") {
                ForEach(filtered) { spec in
                    let isSelected = active.machineIdentifier == spec.machineIdentifier
                    Button {
                        UIHaptics.selection()
                        settings.selectedDeviceID = spec.machineIdentifier
                        DiagnosticsLog.shared.record(.device, .info, "Device profile changed to: \(spec.marketingName) (\(spec.machineIdentifier))")
                        player.showToast("Device set to \(spec.marketingName)")
                        dismiss()
                    } label: {
                        HStack(spacing: 12) {
                            Image(systemName: spec.family == .iPad ? "ipad" : "iphone")
                                .font(.title3)
                                .foregroundStyle(isSelected ? accentFg : .secondary)
                                .frame(width: 28)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(spec.marketingName)
                                    .font(.subheadline.weight(isSelected ? .bold : .medium))
                                    .foregroundStyle(.primary)
                                Text("\(spec.chip) · \(spec.screenBadge) · \(spec.layoutProfile.maxConcurrentDownloads)× DL" + (spec.supportsHaptics ? " · Taptic" : " · Audio"))
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            Spacer()
                            if isSelected {
                                Image(systemName: "checkmark.circle.fill")
                                    .foregroundStyle(accentFg)
                            }
                        }
                        .frame(minHeight: 44)
                    }
                    .listRowBackground(isSelected ? theme.accent.opacity(0.12) : theme.surface)
                }
            }
        }
        .searchable(text: $search, prompt: "Search model or chip (iPhone 17, mini 6, M4)")
        .scrollContentBackground(.hidden)
        .background(theme.background)
        .navigationTitle("Apple Device Profile")
    }
}
