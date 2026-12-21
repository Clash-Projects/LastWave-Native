import SwiftUI
import UIKit
import UniformTypeIdentifiers

public struct SyncedLyricsView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(AppSettingsStore.self) private var settings
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let theme: ResolvedTheme
    var onShareSelected: () -> Void
    @State private var manualScrollUntil = Date.distantPast
    @State private var showSyncButton = false
    @State private var showLyricsExport = false
    @State private var exportLyricsDoc: PlainTextDocument?
    @State private var exportLyricsFilename = "lyrics.lrc"

    public var body: some View {
        VStack(spacing: 8) {
            controlsBar
            content
        }
        .fileExporter(
            isPresented: $showLyricsExport,
            document: exportLyricsDoc,
            contentType: .plainText,
            defaultFilename: exportLyricsFilename
        ) { res in
            switch res {
            case .success: UIHaptics.success(); player.showToast("Lyrics exported")
            case .failure(let err): UIHaptics.error(); player.showToast("Export failed: \(err.localizedDescription)")
            }
        }
    }

    private var controlsBar: some View {
        HStack(spacing: 6) {
            Menu {
                ForEach(LyricsProvider.allCases) { prov in
                    Button {
                        UIHaptics.selection()
                        player.selectLyricsProvider(prov)
                    } label: {
                        if player.activeLyricsProvider == prov {
                            Label(prov.label, systemImage: "checkmark")
                        } else {
                            Text(prov.label)
                        }
                    }
                }
            } label: {
                let badgeText: String = {
                    if case .loaded(let payload) = player.lyrics, let src = payload.source { return src.uppercased() }
                    return player.activeLyricsProvider.label.uppercased()
                }()
                HStack(spacing: 3) {
                    Text(badgeText).font(.system(size: 9, weight: .bold)).lineLimit(1).minimumScaleFactor(0.8)
                    Image(systemName: "chevron.down").font(.system(size: 7, weight: .bold))
                }
                .padding(.horizontal, 8).padding(.vertical, 5)
                .background(.white.opacity(0.14), in: Capsule())
                .overlay(Capsule().strokeBorder(.white.opacity(0.18), lineWidth: 0.6))
                .foregroundStyle(.white)
            }
            .layoutPriority(0)
            .accessibilityLabel("Switch lyrics provider")

            Spacer(minLength: 4)

            Button {
                UIHaptics.toggle(isOn: !settings.autoRomanize)
                player.toggleRomanization()
            } label: {
                Text("ROM")
                    .font(.system(size: 10, weight: .bold))
                    .padding(.horizontal, 9)
                    .padding(.vertical, 6)
                    .background(settings.autoRomanize ? theme.accent : .white.opacity(0.14), in: Capsule())
                    .foregroundStyle(settings.autoRomanize ? theme.accent.contrastingForeground : .white)
                    .frame(minHeight: 40)
                    .contentShape(Rectangle())
            }
            .pressScaleFeedback(scale: 0.92)
            .accessibilityLabel("Romanize Lyrics")
            .accessibilityValue(settings.autoRomanize ? "On" : "Off")

            Button {
                UIHaptics.toggle(isOn: !settings.autoTranslate)
                player.toggleTranslation()
            } label: {
                Image(systemName: "translate")
                    .font(.caption.weight(.semibold))
                    .frame(width: 30, height: 30)
                    .background(settings.autoTranslate ? theme.accent : .white.opacity(0.14), in: Circle())
                    .foregroundStyle(settings.autoTranslate ? theme.accent.contrastingForeground : .white)
                    .frame(minWidth: 36, minHeight: 40)
                    .contentShape(Rectangle())
            }
            .pressScaleFeedback(scale: 0.92)
            .accessibilityLabel("Translate Lyrics")
            .accessibilityValue(settings.autoTranslate ? "On" : "Off")

            HStack(spacing: 2) {
                Button {
                    UIHaptics.selection()
                    player.adjustLyricsOffset(byMs: -250)
                } label: {
                    Image(systemName: "minus")
                        .font(.system(size: 10, weight: .bold))
                        .frame(width: 28, height: 28)
                        .background(.white.opacity(0.14), in: Circle())
                        .frame(minWidth: 32, minHeight: 40)
                        .contentShape(Rectangle())
                }
                .pressScaleFeedback(scale: 0.90)
                .accessibilityLabel("Delay lyrics by 0.25 seconds")

                Button {
                    UIHaptics.selection()
                    settings.lyricsOffsetMs = 0
                } label: {
                    let eff = player.effectiveLyricsOffsetMs
                    let sec = Double(eff) / 1000.0
                    Text(eff == 0 ? "0.0s" : String(format: "%+.2fs", sec))
                        .font(.system(size: 10, weight: .semibold).monospacedDigit())
                        .foregroundStyle(eff == 0 ? .white.opacity(0.78) : theme.accent)
                        .frame(minWidth: 38, minHeight: 40)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Reset lyrics sync offset")
                .accessibilityValue(String(format: "%.2f seconds", Double(settings.lyricsOffsetMs) / 1000.0))

                Button {
                    UIHaptics.selection()
                    player.adjustLyricsOffset(byMs: 250)
                } label: {
                    Image(systemName: "plus")
                        .font(.system(size: 10, weight: .bold))
                        .frame(width: 28, height: 28)
                        .background(.white.opacity(0.14), in: Circle())
                        .frame(minWidth: 32, minHeight: 40)
                        .contentShape(Rectangle())
                }
                .pressScaleFeedback(scale: 0.90)
                .accessibilityLabel("Advance lyrics by 0.25 seconds")
            }

            Button {
                UIHaptics.tap()
                onShareSelected()
            } label: {
                Image(systemName: "square.and.arrow.up")
                    .font(.caption.weight(.semibold))
                    .frame(width: 30, height: 30)
                    .background(.white.opacity(0.14), in: Circle())
                    .foregroundStyle(.white)
                    .frame(minWidth: 36, minHeight: 40)
                    .contentShape(Rectangle())
            }
            .pressScaleFeedback(scale: 0.92)
            .accessibilityLabel("Share Lyric Card")
        }
        .padding(.horizontal, 20)
    }

    @ViewBuilder
    private var content: some View {
        switch player.lyrics {
        case .idle, .loading:
            ProgressView("Fetching lyrics...")
                .tint(.white)
                .foregroundStyle(.white.opacity(0.84))
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        case .empty:
            ContentUnavailableView(
                "No Lyrics",
                systemImage: "text.quote",
                description: Text("No lyrics were found across available providers for this track.")
            )
            .foregroundStyle(.white.opacity(0.88))
        case .error(let msg):
            ContentUnavailableView(
                "Lyrics Unavailable",
                systemImage: "exclamationmark.triangle",
                description: Text(msg)
            )
            .foregroundStyle(.white.opacity(0.88))
        case .loaded(let payload):
            if payload.isInstrumental {
                VStack(spacing: 12) {
                    Image(systemName: "music.quarternote.3")
                        .font(.largeTitle)
                        .foregroundStyle(theme.accent)
                    Text("Instrumental")
                        .font(.title3.bold())
                        .foregroundStyle(.white)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ScrollViewReader { proxy in
                    ScrollView(showsIndicators: false) {
                        LazyVStack(alignment: payload.isRTL ? .trailing : .leading, spacing: 20) {
                            ForEach(Array(payload.lines.enumerated()), id: \.element.id) { idx, line in
                                let distance = payload.isSynced ? abs(idx - player.activeLyricIndex) : 0
                                lyricRow(
                                    line,
                                    isActive: payload.isSynced && idx == player.activeLyricIndex,
                                    isPast: payload.isSynced && idx < player.activeLyricIndex,
                                    distanceFromActive: distance,
                                    isManualBrowsing: showSyncButton || !payload.isSynced,
                                    syncedPosMs: player.state.positionMs + Int64(player.effectiveLyricsOffsetMs)
                                )
                                .id(idx)
                                .contentShape(Rectangle())
                                .onTapGesture {
                                    if payload.isSynced {
                                        UIHaptics.tap()
                                        manualScrollUntil = .distantPast
                                        if showSyncButton {
                                            withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.2)) { showSyncButton = false }
                                        }
                                        player.seek(toMs: line.timeMs)
                                    }
                                }
                                .contextMenu {
                                    Button("Copy Line", systemImage: "doc.on.doc") {
                                        UIPasteboard.general.string = line.text
                                        UIHaptics.success()
                                        player.showToast("Copied lyric line")
                                    }
                                    Button("Copy Full Lyrics", systemImage: "doc.on.doc.fill") {
                                        let all = payload.lines.map(\.text).joined(separator: "\n")
                                        UIPasteboard.general.string = all
                                        UIHaptics.success()
                                        player.showToast("Copied full lyrics")
                                    }
                                    Button("Export Lyrics (.lrc/.txt)", systemImage: "square.and.arrow.down") {
                                        UIHaptics.tap()
                                        let isSynced = payload.isSynced && !payload.lines.isEmpty
                                        let body = isSynced ? LRCParser.toLrc(payload.lines) : payload.lines.map(\.text).joined(separator: "\n")
                                        let safeTitle = (player.state.current?.title ?? "lyrics").replacingOccurrences(of: "/", with: "-")
                                        exportLyricsFilename = "\(safeTitle).\(isSynced ? "lrc" : "txt")"
                                        exportLyricsDoc = PlainTextDocument(text: body)
                                        showLyricsExport = true
                                    }
                                    Button("Share Lyric Card", systemImage: "square.and.arrow.up") {
                                        UIHaptics.tap()
                                        onShareSelected()
                                    }
                                }
                                .accessibilityHint(payload.isSynced ? "Tap to seek to this line, or press and hold to copy" : "Press and hold to copy lyrics")
                            }
                            Spacer(minLength: 140)
                        }
                        .padding(.horizontal, 24)
                        .padding(.vertical, 32)
                    }
                    .mask(
                        LinearGradient(
                            stops: [
                                .init(color: .clear, location: 0),
                                .init(color: .black, location: 0.10),
                                .init(color: .black, location: 0.88),
                                .init(color: .clear, location: 1),
                            ],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                    )
                    .simultaneousGesture(
                        DragGesture(minimumDistance: 12).onChanged { _ in
                            manualScrollUntil = Date().addingTimeInterval(4.5)
                            if !showSyncButton {
                                withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.2)) { showSyncButton = true }
                            }
                        }
                    )
                    .overlay(alignment: .bottomTrailing) {
                        if showSyncButton && payload.isSynced {
                            Button {
                                UIHaptics.selection()
                                manualScrollUntil = .distantPast
                                showSyncButton = false
                                withAnimation(reduceMotion ? nil : ExpressiveMotion.gentle) {
                                    proxy.scrollTo(player.activeLyricIndex, anchor: .center)
                                }
                            } label: {
                                Label("Sync", systemImage: "arrow.triangle.2.circlepath")
                                    .font(.caption.weight(.semibold))
                                    .padding(.horizontal, 14)
                                    .frame(minHeight: 40)
                                    .liquidGlassChrome(cornerRadius: 22, enabled: settings.liquidGlassEnabled, tintColor: theme.accent)
                                    .foregroundStyle(.white)
                            }
                            .pressScaleFeedback(scale: 0.94)
                            .padding(.trailing, 20)
                            .padding(.bottom, 16)
                            .transition(.opacity.combined(with: .scale(scale: 0.9)))
                            .accessibilityLabel("Resync lyrics to playback")
                        }
                    }
                    .onChange(of: player.activeLyricIndex) { _, newIdx in
                        if Date() >= manualScrollUntil {
                            if showSyncButton {
                                withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.2)) { showSyncButton = false }
                            }
                            withAnimation(reduceMotion ? nil : ExpressiveMotion.gentle) {
                                proxy.scrollTo(newIdx, anchor: .center)
                            }
                        }
                    }
                }
            }
        }
    }

    private func lyricRow(
        _ line: LyricLine,
        isActive: Bool,
        isPast: Bool,
        distanceFromActive: Int,
        isManualBrowsing: Bool,
        syncedPosMs: Int64
    ) -> some View {
        let horizontalAlign: HorizontalAlignment = {
            if line.isRTL || line.role == .duetRight { return .trailing }
            if line.role == .unisonCenter { return .center }
            return .leading
        }()
        let frameAlign: Alignment = {
            if line.isRTL || line.role == .duetRight { return .trailing }
            if line.role == .unisonCenter { return .center }
            return .leading
        }()
        let textAlign: TextAlignment = {
            if line.isRTL || line.role == .duetRight { return .trailing }
            if line.role == .unisonCenter { return .center }
            return .leading
        }()

        let activeSize = CGFloat(min(34.0, max(18.0, settings.lyricsFontSize)))
        let baseInactive = max(15.0, activeSize - 5.0)
        let roleAdjustedSize = line.role == .backgroundSubline
            ? max(14.0, (isActive ? activeSize : baseInactive) * 0.86)
            : (isActive ? activeSize : baseInactive)

        let inactiveOpacity: Double = {
            if isManualBrowsing { return 0.78 }
            if distanceFromActive == 1 { return isPast ? 0.48 : 0.64 }
            return isPast ? 0.28 : 0.38
        }()

        let blurAmount: CGFloat = {
            if isActive || isManualBrowsing || reduceMotion { return 0 }
            if distanceFromActive == 1 { return 0.35 }
            return min(1.6, 0.55 + CGFloat(max(0, distanceFromActive - 1)) * 0.45)
        }()

        let scaleAnchor: UnitPoint = {
            if line.isRTL || line.role == .duetRight { return .trailing }
            if line.role == .unisonCenter { return .center }
            return .leading
        }()

        return VStack(alignment: horizontalAlign, spacing: 5) {
            Group {
                if isActive && line.hasSyllables {
                    Text(karaokeAttributed(line: line, positionMs: syncedPosMs))
                        .font(.system(size: roleAdjustedSize, weight: .bold, design: .rounded))
                } else {
                    Text(line.text)
                        .font(.system(
                            size: roleAdjustedSize,
                            weight: (isActive || settings.boldLyricsFont) ? .bold : .semibold,
                            design: .rounded
                        ))
                        .foregroundStyle(isActive ? Color.white : Color.white.opacity(inactiveOpacity))
                }
            }
            .shadow(color: isActive ? theme.accent.opacity(0.52) : .clear, radius: isActive ? 15 : 0)
            .scaleEffect(isActive && !reduceMotion ? 1.025 : 1.0, anchor: scaleAnchor)
            .blur(radius: blurAmount)
            .multilineTextAlignment(textAlign)
            .animation(reduceMotion ? nil : ExpressiveMotion.spring, value: isActive)

            if settings.autoRomanize, let rom = line.transliteration, !rom.isEmpty {
                Text(rom)
                    .font(.caption.weight(.medium))
                    .foregroundStyle(theme.accent.opacity(isActive ? 0.94 : (isManualBrowsing ? 0.70 : 0.48)))
                    .multilineTextAlignment(textAlign)
            }
            if settings.autoTranslate, let tr = line.translation, !tr.isEmpty {
                Text(tr)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(.white.opacity(isActive ? 0.86 : (isManualBrowsing ? 0.68 : 0.42)))
                    .multilineTextAlignment(textAlign)
            }
        }
        .frame(maxWidth: .infinity, alignment: frameAlign)
    }

    private func karaokeAttributed(line: LyricLine, positionMs: Int64) -> AttributedString {
        var result = AttributedString()
        for (idx, syl) in line.syllables.enumerated() {
            if idx > 0 && !syl.appendToPrevious {
                var space = AttributedString(" ")
                space.foregroundColor = .white.opacity(0.45)
                result.append(space)
            }
            var chunk = AttributedString(syl.text)
            let dur = max(80, syl.durationMs)
            let endMs = syl.timeMs + dur
            let bgAlpha = syl.isBackground ? 0.76 : 1.0
            if positionMs >= endMs {
                chunk.foregroundColor = Color.white.opacity(bgAlpha)
            } else if positionMs >= syl.timeMs {
                let frac = Double(positionMs - syl.timeMs) / Double(dur)
                chunk.foregroundColor = theme.accent.mixed(with: .white, fraction: frac * 0.75).opacity(bgAlpha)
            } else {
                chunk.foregroundColor = Color.white.opacity(0.40 * bgAlpha)
            }
            result.append(chunk)
        }
        return result
    }
}
