import SwiftUI
import UniformTypeIdentifiers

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
    @State private var showExportEQ = false
    @State private var exportEQDoc: PlainTextDocument?
    @State private var showImportEQFile = false
    @State private var isComparingBypass = false
    @State private var savedABEnabledState = true

    public var body: some View {
        let accentFg = theme.accentOnSurface
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                VStack(alignment: .leading, spacing: 6) {
                    Toggle("Enable 15-Band Equalizer", isOn: $draftEQ.enabled)
                        .font(.headline)
                        .tint(accentFg)
                        .onChange(of: draftEQ.enabled) { _, isOn in UIHaptics.toggle(isOn: isOn); apply() }

                    HStack(spacing: 8) {
                        Text(draftEQ.activeAutoEqName ?? draftEQ.presetName)
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(accentFg)
                        Text("·")
                            .foregroundStyle(.secondary)
                        Text(String(format: "Preamp %+.1f dB", draftEQ.preampDb))
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(.secondary)
                        Spacer()
                        Button {
                            UIHaptics.selection()
                            if !isComparingBypass {
                                savedABEnabledState = draftEQ.enabled
                                isComparingBypass = true
                                var bypassed = draftEQ
                                bypassed.enabled = false
                                bypassed.studioMasterClarityEnabled = false
                                player.applyEqualizer(bypassed)
                            } else {
                                isComparingBypass = false
                                draftEQ.enabled = savedABEnabledState
                                player.applyEqualizer(draftEQ)
                            }
                        } label: {
                            Text(isComparingBypass ? "B: FLAT" : "A: EQ")
                                .font(.system(size: 10, weight: .bold))
                                .padding(.horizontal, 10)
                                .padding(.vertical, 5)
                                .background(isComparingBypass ? theme.subtleFill : theme.accent, in: Capsule())
                                .foregroundStyle(isComparingBypass ? .primary : theme.accent.contrastingForeground)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("A/B Compare EQ against flat bypass")
                    }
                }
                .padding(14)
                .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintOpacity: 0.12, tintColor: theme.accent)

                responseCurveSection(accentFg: accentFg)

                clarityAndEnhancementsSection(accentFg: accentFg)

                preampRow(accentFg: accentFg)

                bandSliders(accentFg: accentFg)

                presetsSection(accentFg: accentFg)

                VStack(alignment: .leading, spacing: 10) {
                    Toggle("Per-Output EQ Memory", isOn: Bindable(settings).perOutputEQEnabled)
                        .font(.subheadline.weight(.semibold))
                        .tint(accentFg)
                        .onChange(of: settings.perOutputEQEnabled) { _, isOn in UIHaptics.toggle(isOn: isOn) }
                    HStack(spacing: 10) {
                        Text("Route: \(player.state.qualityBadge.outputRouteName)")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                        Spacer()
                        Button {
                            UIHaptics.success()
                            settings.saveOutputEQProfile(routeName: player.state.qualityBadge.outputRouteName, settings: draftEQ)
                            player.showToast("Saved EQ for \(player.state.qualityBadge.outputRouteName)")
                        } label: {
                            Label("Save for Route", systemImage: "bookmark.fill")
                                .font(.caption.weight(.semibold))
                                .lineLimit(1)
                                .padding(.horizontal, 11)
                                .padding(.vertical, 6)
                                .background(theme.accent.opacity(0.16), in: Capsule())
                                .overlay(Capsule().strokeBorder(accentFg.opacity(0.24), lineWidth: 0.7))
                                .foregroundStyle(accentFg)
                                .frame(minHeight: 36)
                                .contentShape(Capsule())
                        }
                        .pressScaleFeedback(scale: 0.94)
                    }
                    if !settings.perOutputEQProfiles.isEmpty {
                        Text("Saved routes: \(settings.perOutputEQProfiles.values.map(\.routeName).sorted().joined(separator: ", "))")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                }
                .padding(14)
                .background(theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.7))

                offlineTargetsSection(accentFg: accentFg)

                autoEqSection(accentFg: accentFg)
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
        .fileExporter(
            isPresented: $showExportEQ,
            document: exportEQDoc,
            contentType: .plainText,
            defaultFilename: "\(draftEQ.presetName.replacingOccurrences(of: "/", with: "-")) ParametricEQ.txt"
        ) { res in
            if case .success = res { UIHaptics.success(); player.showToast("EQ preset exported") }
        }
        .fileImporter(isPresented: $showImportEQFile, allowedContentTypes: [.plainText, .data]) { res in
            guard case .success(let url) = res else { return }
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            guard let text = try? String(contentsOf: url, encoding: .utf8),
                  let parsed = PeqMath.parseParametricEqText(text) else {
                UIHaptics.error(); player.showToast("Invalid ParametricEQ file"); return
            }
            let name = url.deletingPathExtension().lastPathComponent
            eqManager.applyAutoEq(name: name, peq: parsed)
            draftEQ = eqManager.settings
            UIHaptics.success()
            player.showToast("Imported EQ: \(name)")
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
                if settings.saveUserEqPreset(name: newPresetName) {
                    UIHaptics.success()
                    draftEQ = settings.equalizer
                    eqManager.settings = draftEQ
                }
                newPresetName = ""
            }
            Button("Cancel", role: .cancel) { newPresetName = "" }
        }
        .sheet(isPresented: $showImportText) {
            NavigationStack {
                Form {
                    Section("Paste AutoEQ / Equalizer APO ParametricEQ.txt") {
                        TextEditor(text: $importText)
                            .font(.system(.caption, design: .monospaced))
                            .frame(minHeight: 220)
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

    private func responseCurveSection(accentFg: Color) -> some View {
        VStack(spacing: 6) {
            HStack(alignment: .center, spacing: 6) {
                VStack(alignment: .trailing) {
                    Text("+12")
                    Spacer()
                    Text("0 dB")
                    Spacer()
                    Text("-12")
                }
                .font(.system(size: 9, weight: .semibold).monospacedDigit())
                .foregroundStyle(.secondary)
                .frame(width: 28, height: 150)

                Canvas { ctx, size in
                    let midY = size.height / 2
                    for db in [-12.0, -6.0, 0.0, 6.0, 12.0] {
                        let y = midY - CGFloat(db / 12.0) * (size.height * 0.44)
                        var gridPath = Path()
                        gridPath.move(to: CGPoint(x: 0, y: y))
                        gridPath.addLine(to: CGPoint(x: size.width, y: y))
                        let isZero = db == 0.0
                        ctx.stroke(gridPath, with: .color(.secondary.opacity(isZero ? 0.36 : 0.16)), lineWidth: isZero ? 1.0 : 0.6)
                    }

                    let count = draftEQ.gainsDb.count
                    guard count > 1 else { return }
                    for i in stride(from: 0, to: count, by: 2) {
                        let x = size.width * CGFloat(i) / CGFloat(count - 1)
                        var vGrid = Path()
                        vGrid.move(to: CGPoint(x: x, y: 0))
                        vGrid.addLine(to: CGPoint(x: x, y: size.height))
                        ctx.stroke(vGrid, with: .color(.secondary.opacity(0.10)), lineWidth: 0.6)
                    }

                    if abs(draftEQ.preampDb) > 0.1 {
                        let preY = midY - CGFloat(Double(draftEQ.preampDb) / 12.0) * (size.height * 0.44)
                        var prePath = Path()
                        prePath.move(to: CGPoint(x: 0, y: preY))
                        prePath.addLine(to: CGPoint(x: size.width, y: preY))
                        ctx.stroke(prePath, with: .color(accentFg.opacity(0.42)), style: StrokeStyle(lineWidth: 1.0, dash: [4, 4]))
                    }

                    var curve = Path()
                    var fill = Path()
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

                    let strokeCol = draftEQ.enabled ? accentFg : .secondary
                    ctx.fill(fill, with: .linearGradient(Gradient(colors: [theme.accent.opacity(draftEQ.enabled ? 0.30 : 0.10), .clear]), startPoint: .zero, endPoint: CGPoint(x: 0, y: size.height)))
                    ctx.stroke(curve, with: .color(strokeCol), style: StrokeStyle(lineWidth: 2.6, lineCap: .round, lineJoin: .round))
                    for (idx, pt) in pts.enumerated() {
                        let activeNode = abs(draftEQ.gainsDb[idx]) > 0.2
                        let r: CGFloat = activeNode ? 4.0 : 2.8
                        ctx.fill(Path(ellipseIn: CGRect(x: pt.x - r, y: pt.y - r, width: r * 2, height: r * 2)), with: .color(strokeCol))
                    }
                }
                .frame(height: 150)
            }

            HStack {
                Spacer().frame(width: 34)
                HStack {
                    Text("25 Hz")
                    Spacer()
                    Text("100")
                    Spacer()
                    Text("400")
                    Spacer()
                    Text("1K")
                    Spacer()
                    Text("4K")
                    Spacer()
                    Text("16K")
                }
                .font(.system(size: 9, weight: .semibold).monospacedDigit())
                .foregroundStyle(.secondary)
            }
        }
        .padding(14)
        .background(theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
    }

    private func clarityAndEnhancementsSection(accentFg: Color) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            Toggle("Studio Master Clarity", isOn: $draftEQ.studioMasterClarityEnabled)
                .font(.subheadline.weight(.semibold))
                .tint(accentFg)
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
                    Text(String(format: "+%.1f dB", draftEQ.bassBoostDb))
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(draftEQ.bassBoostDb > 0 ? accentFg : .secondary)
                }
                Slider(value: $draftEQ.bassBoostDb, in: 0...12, step: 0.5)
                    .tint(accentFg)
                    .onChange(of: draftEQ.bassBoostDb) { _, val in UIHaptics.sliderDetent(id: -2, value: Double(val)); apply() }
            }

            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text("Spatial / Virtualizer").font(.subheadline.weight(.semibold))
                    Spacer()
                    Text("\(Int(draftEQ.virtualizerMix))%")
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(draftEQ.virtualizerMix > 0 ? accentFg : .secondary)
                }
                Slider(value: $draftEQ.virtualizerMix, in: 0...100, step: 5)
                    .tint(accentFg)
                    .onChange(of: draftEQ.virtualizerMix) { _, val in UIHaptics.sliderDetent(id: -3, value: Double(val)); apply() }
            }
        }
        .padding(14)
        .background(theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
    }

    private func preampRow(accentFg: Color) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text("Preamp").font(.subheadline.weight(.semibold))
                Spacer()
                Text(String(format: "%+.1f dB", draftEQ.preampDb))
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(abs(draftEQ.preampDb) > 0.1 ? accentFg : .secondary)
            }
            Slider(value: $draftEQ.preampDb, in: -12...6, step: 0.5)
                .tint(accentFg)
                .onChange(of: draftEQ.preampDb) { _, val in UIHaptics.sliderDetent(id: -1, value: Double(val)); apply() }
        }
        .padding(14)
        .background(theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
    }

    private func bandSliders(accentFg: Color) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text("15-Band Graphic EQ").font(.subheadline.weight(.semibold))
                Spacer()
                Text("Double-tap dB to zero")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }
            .padding(.horizontal, 14)
            .padding(.top, 12)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    ForEach(0..<15, id: \.self) { idx in
                        let gain = draftEQ.gainsDb[idx]
                        let freqLabel = EqualizerConstants.bandLabel(EqualizerConstants.bandFrequenciesHz[idx])
                        let frac = CGFloat(gain / 12.0)

                        VStack(spacing: 6) {
                            Text(String(format: "%+.1f", gain))
                                .font(.system(size: 10, weight: .semibold, design: .monospaced).monospacedDigit())
                                .foregroundStyle(abs(gain) > 0.1 ? accentFg : .secondary)
                                .frame(width: 44, height: 22)
                                .contentShape(Rectangle())
                                .onTapGesture(count: 2) {
                                    draftEQ.gainsDb[idx] = 0
                                    draftEQ.presetName = EqualizerConstants.customName
                                    UIHaptics.sliderDetent(id: idx, value: 0)
                                    apply()
                                }

                            ZStack {
                                Capsule()
                                    .fill(theme.subtleFill)
                                    .frame(width: 4, height: 136)
                                Rectangle()
                                    .fill(theme.hairlineBorder)
                                    .frame(width: 14, height: 1.5)
                                Capsule()
                                    .fill(accentFg.opacity(draftEQ.enabled ? 0.55 : 0.25))
                                    .frame(width: 4, height: max(2, abs(frac) * 64))
                                    .offset(y: gain >= 0 ? -(abs(frac) * 32) : (abs(frac) * 32))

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
                                .tint(accentFg)
                                .frame(width: 152)
                                .rotationEffect(.degrees(-90))
                            }
                            .frame(width: 44, height: 160)
                            .accessibilityLabel("\(freqLabel) Hz band")
                            .accessibilityValue(String(format: "%+.1f dB", gain))

                            Text(freqLabel)
                                .font(.system(size: 10, weight: .bold).monospacedDigit())
                                .foregroundStyle(.secondary)
                        }
                    }
                }
                .padding(.bottom, 12)
                .padding(.horizontal, 10)
            }
        }
        .background(theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
    }

    private func presetsSection(accentFg: Color) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Presets").font(.headline)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    eqActionPill("Save Preset", systemImage: "plus.circle", accentFg: accentFg) { showSavePreset = true }
                    eqActionPill("Import", systemImage: "square.and.arrow.down", accentFg: accentFg) { showImportEQFile = true }
                    eqActionPill("Export", systemImage: "square.and.arrow.up", accentFg: accentFg) {
                        UIHaptics.tap()
                        let peq: PeqSettings
                        if !draftEQ.peqFilters.isEmpty {
                            peq = PeqSettings(preampDb: Double(draftEQ.preampDb), filters: draftEQ.peqFilters)
                        } else {
                            let filters = EqualizerConstants.bandFrequenciesHz.enumerated().map { (i, hz) in
                                PeqFilter(type: .peaking, frequencyHz: hz, gainDb: Double(draftEQ.gainsDb[i]), q: 1.41, enabled: true)
                            }
                            peq = PeqSettings(preampDb: Double(draftEQ.preampDb), filters: filters)
                        }
                        exportEQDoc = PlainTextDocument(text: PeqMath.formatParametricEqText(peq))
                        showExportEQ = true
                    }
                    eqActionPill("Paste", systemImage: "doc.text", accentFg: accentFg) { showImportText = true }
                }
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
                                .padding(.horizontal, 14)
                                .padding(.vertical, 8)
                                .foregroundStyle(selected ? theme.accent.contrastingForeground : .primary)
                                .background(selected ? theme.accent : theme.surfaceElevated, in: Capsule())
                                .overlay(Capsule().strokeBorder(selected ? .clear : theme.hairlineBorder, lineWidth: 0.7))
                                .frame(minHeight: 44)
                                .contentShape(Capsule())
                        }
                        .pressScaleFeedback(scale: 0.95)
                        .accessibilityAddTraits(selected ? .isSelected : [])
                    }
                }
            }
        }
    }

    private func eqActionPill(_ title: String, systemImage: String, accentFg: Color, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Label(title, systemImage: systemImage)
                .font(.caption.weight(.semibold))
                .lineLimit(1)
                .padding(.horizontal, 11)
                .padding(.vertical, 7)
                .foregroundStyle(accentFg)
                .background(theme.accent.opacity(0.14), in: Capsule())
                .overlay(Capsule().strokeBorder(accentFg.opacity(0.24), lineWidth: 0.7))
                .frame(minHeight: 38)
                .contentShape(Capsule())
        }
        .pressScaleFeedback(scale: 0.94)
    }

    private func offlineTargetsSection(accentFg: Color) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Offline Target Curves")
                    .font(.headline)
                    .lineLimit(1)
                    .minimumScaleFactor(0.85)
                Spacer()
                Picker("Fit", selection: $useInEarTarget) {
                    Text("Over-Ear").tag(false)
                    Text("In-Ear").tag(true)
                }
                .pickerStyle(.segmented)
                .frame(maxWidth: 168)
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
                                    .overlay(Capsule().strokeBorder(selected ? .clear : theme.hairlineBorder, lineWidth: 0.7))
                                    .frame(minHeight: 44)
                                    .contentShape(Capsule())
                            }
                            .pressScaleFeedback(scale: 0.95)
                            .accessibilityAddTraits(selected ? .isSelected : [])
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
        .background(theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
    }

    private func autoEqSection(accentFg: Color) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("AutoEQ Headphone Profiles").font(.headline)
            if let active = draftEQ.activeAutoEqName {
                Label("Active: \(active)", systemImage: "headphones")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(accentFg)
            }
            HStack {
                TextField("Search headphones (e.g. HD 600, AirPods)", text: $autoEqQuery)
                    .textFieldStyle(.roundedBorder)
                    .onSubmit { Task { await searchAutoEq() } }
                Button("Search") { Task { await searchAutoEq() } }
                    .buttonStyle(.borderedProminent)
                    .tint(theme.accent)
                    .foregroundStyle(theme.accent.contrastingForeground)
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
                        Image(systemName: "arrow.down.circle").foregroundStyle(accentFg)
                    }
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(14)
        .background(theme.surface, in: RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: LastWaveRadius.card, style: .continuous).strokeBorder(theme.hairlineBorder, lineWidth: 0.7))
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
