import SwiftUI

public struct EqualizerView: View {
    @Environment(AppSettingsStore.self) private var settings
    @Environment(PlayerStore.self) private var player
    @Environment(EQManager.self) private var eqManager
    @Environment(\.dismiss) private var dismiss

    let theme: ResolvedTheme
    @State private var draftEQ: EqualizerSettings = EQManager.shared.settings
    @State private var autoEqQuery = ""
    @State private var autoEqResults: [AutoEqEntry] = []
    @State private var isSearchingAutoEq = false
    @State private var autoEqError: String?
    @State private var showSavePreset = false
    @State private var newPresetName = ""
    @State private var showImportText = false
    @State private var importText = ""
    @State private var bundledTargetFile: AutoEqTargetFile?
    @State private var useInEarTarget = false

    public var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                Toggle("Enable 15-Band Equalizer", isOn: $draftEQ.enabled)
                    .font(.headline)
                    .tint(theme.accent)
                    .onChange(of: draftEQ.enabled) { _, isOn in UIHaptics.toggle(isOn: isOn); apply() }

                responseCurveCanvas
                    .frame(height: 180)
                    .padding(12)
                    .background(theme.surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))

                clarityAndEnhancementsSection

                preampRow

                bandSliders

                presetsSection

                offlineTargetsSection

                autoEqSection
            }
            .padding(16)
        }
        .background(theme.background)
        .navigationTitle("Equalizer & AutoEQ")
        .task {
            if bundledTargetFile == nil {
                bundledTargetFile = await AutoEqCatalog.shared.loadBundledTargetFile()
            }
        }
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                Button("Reset") {
                    UIHaptics.warning()
                    eqManager.reset()
                    draftEQ = eqManager.settings
                    player.applyEqualizer(draftEQ)
                }
            }
            ToolbarItem(placement: .confirmationAction) {
                Button("Done") { dismiss() }
            }
        }
        .alert("Save EQ Preset", isPresented: $showSavePreset) {
            TextField("Preset name", text: $newPresetName)
            Button("Save") {
                player.applyEqualizer(draftEQ)
                if settings.saveUserEqPreset(name: newPresetName) { UIHaptics.success(); draftEQ = settings.equalizer; eqManager.settings = draftEQ }
                newPresetName = ""
            }
            Button("Cancel", role: .cancel) { newPresetName = "" }
        }
        .sheet(isPresented: $showImportText) {
            NavigationStack {
                Form {
                    Section("Paste AutoEQ / Equalizer APO ParametricEQ.txt") {
                        TextEditor(text: $importText).font(.system(.caption, design: .monospaced)).frame(minHeight: 220)
                    }
                    Button("Parse & Apply") {
                        if let parsed = PeqMath.parseParametricEqText(importText) {
                            UIHaptics.success()
                            eqManager.applyAutoEq(name: "Imported PEQ", peq: parsed)
                            draftEQ = eqManager.settings
                            showImportText = false
                        }
                    }
                }
                .navigationTitle("Import ParametricEQ")
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { showImportText = false } } }
            }
        }
    }

    private var responseCurveCanvas: some View {
        Canvas { ctx, size in
            let midY = size.height / 2
            var gridPath = Path()
            for db in [-12.0, -6.0, 0.0, 6.0, 12.0] {
                let y = midY - CGFloat(db / 12.0) * (size.height * 0.44)
                gridPath.move(to: CGPoint(x: 0, y: y))
                gridPath.addLine(to: CGPoint(x: size.width, y: y))
            }
            ctx.stroke(gridPath, with: .color(.secondary.opacity(0.2)), lineWidth: 0.7)

            var curve = Path()
            var fill = Path()
            let count = draftEQ.gainsDb.count
            guard count > 1 else { return }
            let pts: [CGPoint] = draftEQ.gainsDb.enumerated().map { (i, g) in
                let x = size.width * CGFloat(i) / CGFloat(count - 1)
                let y = midY - CGFloat(g / 12.0) * (size.height * 0.44)
                return CGPoint(x: x, y: y)
            }
            curve.move(to: pts[0]); fill.move(to: CGPoint(x: 0, y: midY)); fill.addLine(to: pts[0])
            for i in 1..<pts.count {
                let prev = pts[i - 1], cur = pts[i]
                let mid = CGPoint(x: (prev.x + cur.x) / 2, y: (prev.y + cur.y) / 2)
                curve.addQuadCurve(to: mid, control: prev)
                fill.addQuadCurve(to: mid, control: prev)
            }
            curve.addLine(to: pts.last!); fill.addLine(to: pts.last!)
            fill.addLine(to: CGPoint(x: size.width, y: midY)); fill.closeSubpath()

            ctx.fill(fill, with: .linearGradient(Gradient(colors: [theme.accent.opacity(0.32), .clear]), startPoint: .zero, endPoint: CGPoint(x: 0, y: size.height)))
            ctx.stroke(curve, with: .color(draftEQ.enabled ? theme.accent : .secondary), style: StrokeStyle(lineWidth: 2.6, lineCap: .round))
            for pt in pts {
                ctx.fill(Path(ellipseIn: CGRect(x: pt.x - 4, y: pt.y - 4, width: 8, height: 8)), with: .color(draftEQ.enabled ? theme.accent : .secondary))
            }
        }
    }

    private var clarityAndEnhancementsSection: some View {
        VStack(alignment: .leading, spacing: 14) {
            Toggle("Studio Master Clarity", isOn: $draftEQ.studioMasterClarityEnabled)
                .font(.subheadline.weight(.semibold))
                .tint(theme.accent)
                .onChange(of: draftEQ.studioMasterClarityEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn); apply() }

            if draftEQ.studioMasterClarityEnabled {
                Picker("Output Profile", selection: $draftEQ.clarityPresetIndex) {
                    ForEach(ClarityPreset.all) { preset in
                        Text(preset.displayName).tag(preset.index)
                    }
                }
                .pickerStyle(.segmented)
                .onChange(of: draftEQ.clarityPresetIndex) { _, _ in UIHaptics.selection(); apply() }
                Text(ClarityPreset.fromIndex(draftEQ.clarityPresetIndex).description)
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }

            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text("Bass Boost (72 Hz Shelf)").font(.subheadline.weight(.semibold))
                    Spacer()
                    Text(String(format: "+%.1f dB", draftEQ.bassBoostDb)).font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                }
                Slider(value: $draftEQ.bassBoostDb, in: 0...12, step: 0.5)
                    .tint(theme.accent)
                    .onChange(of: draftEQ.bassBoostDb) { _, val in UIHaptics.sliderDetent(id: -2, value: Double(val)); apply() }
            }

            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text("Spatial / Virtualizer").font(.subheadline.weight(.semibold))
                    Spacer()
                    Text("\(Int(draftEQ.virtualizerMix))%").font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                }
                Slider(value: $draftEQ.virtualizerMix, in: 0...100, step: 5)
                    .tint(theme.accent)
                    .onChange(of: draftEQ.virtualizerMix) { _, val in UIHaptics.sliderDetent(id: -3, value: Double(val)); apply() }
            }
        }
        .padding(14)
        .background(theme.surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }

    private var preampRow: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text("Preamp").font(.subheadline.weight(.semibold))
                Spacer()
                Text(String(format: "%+.1f dB", draftEQ.preampDb)).font(.caption.monospacedDigit()).foregroundStyle(.secondary)
            }
            Slider(value: $draftEQ.preampDb, in: -12...6, step: 0.5)
                .tint(theme.accent)
                .onChange(of: draftEQ.preampDb) { _, val in UIHaptics.sliderDetent(id: -1, value: Double(val)); apply() }
        }
    }

    private var bandSliders: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 12) {
                ForEach(0..<15, id: \.self) { idx in
                    VStack(spacing: 6) {
                        Text(String(format: "%+.0f", draftEQ.gainsDb[idx]))
                            .font(.system(size: 10, design: .monospaced))
                            .foregroundStyle(.secondary)
                        Slider(
                            value: Binding(
                                get: { draftEQ.gainsDb[idx] },
                                set: { val in
                                    draftEQ.gainsDb[idx] = val
                                    draftEQ.presetName = EqualizerConstants.customName
                                    UIHaptics.sliderDetent(id: idx, value: Double(val))
                                    apply()
                                }
                            ),
                            in: -12...12,
                            step: 0.5
                        )
                        .tint(theme.accent)
                        .frame(width: 140)
                        .rotationEffect(.degrees(-90))
                        .frame(width: 34, height: 145)
                        Text(EqualizerConstants.bandLabel(EqualizerConstants.bandFrequenciesHz[idx]))
                            .font(.system(size: 10, weight: .bold))
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .padding(.vertical, 8)
            .padding(.horizontal, 12)
        }
        .background(theme.surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }

    private var presetsSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Presets").font(.headline)
                Spacer()
                Button("Save Preset", systemImage: "plus.circle") { showSavePreset = true }
                    .font(.caption.weight(.semibold))
                Button("Import PEQ", systemImage: "doc.text") { showImportText = true }
                    .font(.caption.weight(.semibold))
            }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(EqPreset.builtIn + draftEQ.userPresets) { preset in
                        let selected = draftEQ.presetName == preset.name
                        Button {
                            UIHaptics.selection()
                            draftEQ.presetName = preset.name
                            draftEQ.gainsDb = preset.gainsDb
                            draftEQ.enabled = true
                            draftEQ.activeAutoEqName = nil
                            apply()
                        } label: {
                            Text(preset.name)
                                .font(.caption.weight(.semibold))
                                .padding(.horizontal, 14).padding(.vertical, 8)
                                .foregroundStyle(selected ? theme.accent.contrastingForeground : .primary)
                                .background(selected ? theme.accent : theme.surfaceElevated, in: Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private var offlineTargetsSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Offline Target Curves").font(.headline)
                Spacer()
                Picker("Fit", selection: $useInEarTarget) {
                    Text("Over-Ear").tag(false)
                    Text("In-Ear").tag(true)
                }
                .pickerStyle(.segmented)
                .frame(maxWidth: 160)
                .onChange(of: useInEarTarget) { _, _ in UIHaptics.selection() }
            }
            if let file = bundledTargetFile, !file.targets.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(file.targets) { target in
                            let selected = draftEQ.activeAutoEqName == target.name
                            Button {
                                UIHaptics.selection()
                                let deltas = useInEarTarget ? target.deltaInEar : target.deltaOverEar
                                let bands = AutoEqCatalog.fitTargetTo15Bands(frequencies: file.frequencies, deltas: deltas)
                                let maxBoost = bands.max() ?? 0
                                draftEQ.enabled = true
                                draftEQ.activeAutoEqName = target.name
                                draftEQ.presetName = target.name
                                draftEQ.peqFilters = []
                                draftEQ.gainsDb = bands
                                draftEQ.preampDb = maxBoost > 0 ? Float(-ceil(Double(maxBoost) * 2.0) / 2.0) : 0
                                apply()
                                player.showToast("Target: \(target.name)")
                            } label: {
                                Text(target.name)
                                    .font(.caption.weight(.semibold))
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 8)
                                    .foregroundStyle(selected ? theme.accent.contrastingForeground : .primary)
                                    .background(selected ? theme.accent : theme.surfaceElevated, in: Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                Text("Applied locally from bundled autoeq_targets.json — works offline.")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            } else {
                Text("No bundled target curves found.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .padding(14)
        .background(theme.surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }

    private var autoEqSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("AutoEQ Headphone Profiles").font(.headline)
            if let active = draftEQ.activeAutoEqName {
                Label("Active: \(active)", systemImage: "headphones")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(theme.accent)
            }
            HStack {
                TextField("Search headphones (e.g. HD 600, AirPods)", text: $autoEqQuery)
                    .textFieldStyle(.roundedBorder)
                    .onSubmit { Task { await searchAutoEq() } }
                Button("Search") { Task { await searchAutoEq() } }
                    .buttonStyle(.borderedProminent)
            }
            if isSearchingAutoEq { ProgressView().frame(maxWidth: .infinity) }
            if let err = autoEqError { Text(err).font(.caption).foregroundStyle(.red) }
            ForEach(autoEqResults.prefix(12)) { entry in
                Button {
                    Task { await applyAutoEqEntry(entry) }
                } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(entry.name).font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
                            Text(entry.subtitle).font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                        Image(systemName: "arrow.down.circle").foregroundStyle(theme.accent)
                    }
                    .padding(.vertical, 4)
                }
                .buttonStyle(.plain)
            }
        }
        .padding(14)
        .background(theme.surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }

    private func apply() { eqManager.settings = draftEQ }

    private func searchAutoEq() async {
        isSearchingAutoEq = true; autoEqError = nil; defer { isSearchingAutoEq = false }
        do { autoEqResults = try await AutoEqCatalog.shared.search(autoEqQuery) }
        catch { autoEqError = error.localizedDescription }
    }

    private func applyAutoEqEntry(_ entry: AutoEqEntry) async {
        do {
            let peq = try await AutoEqCatalog.shared.fetchProfile(for: entry)
            eqManager.applyAutoEq(name: entry.name, peq: peq)
            draftEQ = eqManager.settings
            UIHaptics.success()
            player.showToast("Applied AutoEQ: \(entry.name)")
        } catch {
            UIHaptics.error()
            autoEqError = error.localizedDescription
        }
    }
}
