import SwiftUI
import UIKit

public struct SyncedLyricsView: View {
    @Environment(PlayerStore.self) private var player
    @Environment(AppSettingsStore.self) private var settings

    let theme: ResolvedTheme
    var onShareSelected: () -> Void
    @State private var manualScrollUntil = Date.distantPast
    @State private var showSyncButton = false

    public var body: some View {
        VStack(spacing: 8) {
            controlsBar
            content
        }
    }

    private var controlsBar: some View {
        HStack(spacing: 8) {
            if case .loaded(let payload) = player.lyrics, let src = payload.source {
                Text(src.uppercased())
                    .font(.system(size: 9, weight: .bold))
                    .lineLimit(1)
                    .padding(.horizontal, 8).padding(.vertical, 4)
                    .background(.white.opacity(0.14), in: Capsule())
            }
            Spacer()
            Button { UIHaptics.toggle(isOn: !settings.autoRomanize); player.toggleRomanization() } label: {
                Text("ROM")
                    .font(.system(size: 10, weight: .bold))
                    .padding(.horizontal, 8).padding(.vertical, 5)
                    .background(settings.autoRomanize ? theme.accent : .white.opacity(0.12), in: Capsule())
                    .foregroundStyle(settings.autoRomanize ? theme.accent.contrastingForeground : .white)
            }
            Button { UIHaptics.toggle(isOn: !settings.autoTranslate); player.toggleTranslation() } label: {
                Image(systemName: "translate")
                    .font(.caption.weight(.semibold))
                    .padding(6)
                    .background(settings.autoTranslate ? theme.accent : .white.opacity(0.12), in: Circle())
                    .foregroundStyle(settings.autoTranslate ? theme.accent.contrastingForeground : .white)
            }
            Button { UIHaptics.selection(); player.adjustLyricsOffset(byMs: -250) } label: {
                Text("-").font(.caption.bold()).frame(width: 22, height: 22).background(.white.opacity(0.12), in: Circle())
            }
            Button {
                UIHaptics.selection()
                settings.lyricsOffsetMs = 0
            } label: {
                let sec = Double(settings.lyricsOffsetMs) / 1000.0
                Text(settings.lyricsOffsetMs == 0 ? "0.0s" : String(format: "%+.2fs", sec))
                    .font(.system(size: 10, weight: .semibold).monospacedDigit())
                    .foregroundStyle(settings.lyricsOffsetMs == 0 ? .white.opacity(0.75) : theme.accent)
            }
            Button { UIHaptics.selection(); player.adjustLyricsOffset(byMs: 250) } label: {
                Text("+").font(.caption.bold()).frame(width: 22, height: 22).background(.white.opacity(0.12), in: Circle())
            }
            Button { UIHaptics.tap(); onShareSelected() } label: {
                Image(systemName: "square.and.arrow.up")
                    .font(.caption.weight(.semibold))
                    .padding(6)
                    .background(.white.opacity(0.12), in: Circle())
                    .foregroundStyle(.white)
            }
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
                .foregroundStyle(.white.opacity(0.8))
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        case .empty:
            ContentUnavailableView("No Lyrics", systemImage: "text.quote", description: Text("No lyrics were found across available providers for this track."))
                .foregroundStyle(.white.opacity(0.85))
        case .error(let msg):
            ContentUnavailableView("Lyrics Unavailable", systemImage: "exclamationmark.triangle", description: Text(msg))
                .foregroundStyle(.white.opacity(0.85))
        case .loaded(let payload):
            if payload.isInstrumental {
                VStack(spacing: 10) {
                    Image(systemName: "music.quarternote.3").font(.largeTitle).foregroundStyle(theme.accent)
                    Text("Instrumental").font(.title3.bold()).foregroundStyle(.white)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ScrollViewReader { proxy in
                    ScrollView(showsIndicators: false) {
                        LazyVStack(alignment: payload.isRTL ? .trailing : .leading, spacing: 18) {
                            ForEach(Array(payload.lines.enumerated()), id: \.element.id) { idx, line in
                                lyricRow(
                                    line,
                                    isActive: payload.isSynced && idx == player.activeLyricIndex,
                                    isPast: payload.isSynced && idx < player.activeLyricIndex,
                                    syncedPosMs: player.state.positionMs + Int64(settings.lyricsOffsetMs)
                                )
                                .id(idx)
                                .onTapGesture {
                                    if payload.isSynced { UIHaptics.tap(); player.seek(toMs: line.timeMs) }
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
                                }
                            }
                            Spacer(minLength: 140)
                        }
                        .padding(.horizontal, 24)
                        .padding(.vertical, 28)
                    }
                    .mask(
                        LinearGradient(
                            stops: [
                                .init(color: .clear, location: 0),
                                .init(color: .black, location: 0.12),
                                .init(color: .black, location: 0.88),
                                .init(color: .clear, location: 1),
                            ],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                    )
                    .simultaneousGesture(
                        DragGesture(minimumDistance: 12).onChanged { _ in
                            manualScrollUntil = Date().addingTimeInterval(4.0)
                            if !showSyncButton { withAnimation(.easeInOut(duration: 0.2)) { showSyncButton = true } }
                        }
                    )
                    .overlay(alignment: .bottomTrailing) {
                        if showSyncButton && payload.isSynced {
                            Button {
                                UIHaptics.selection()
                                manualScrollUntil = .distantPast
                                showSyncButton = false
                                withAnimation(ExpressiveMotion.gentle) {
                                    proxy.scrollTo(player.activeLyricIndex, anchor: .center)
                                }
                            } label: {
                                Label("Sync", systemImage: "arrow.triangle.2.circlepath")
                                    .font(.caption.weight(.semibold))
                                    .padding(.horizontal, 12).padding(.vertical, 8)
                                    .background(.ultraThinMaterial, in: Capsule())
                                    .foregroundStyle(.white)
                            }
                            .padding(.trailing, 20)
                            .padding(.bottom, 16)
                            .transition(.opacity.combined(with: .scale(scale: 0.9)))
                        }
                    }
                    .onChange(of: player.activeLyricIndex) { _, newIdx in
                        if Date() >= manualScrollUntil {
                            if showSyncButton { withAnimation(.easeInOut(duration: 0.2)) { showSyncButton = false } }
                            withAnimation(ExpressiveMotion.gentle) {
                                proxy.scrollTo(newIdx, anchor: .center)
                            }
                        }
                    }
                }
            }
        }
    }

    private func lyricRow(_ line: LyricLine, isActive: Bool, isPast: Bool, syncedPosMs: Int64) -> some View {
        let align: HorizontalAlignment = line.isRTL ? .trailing : (line.role == .duetRight ? .trailing : .leading)
        let activeSize = CGFloat(min(34.0, max(18.0, settings.lyricsFontSize)))
        let inactiveSize = max(15.0, activeSize - 5.0)
        return VStack(alignment: align, spacing: 4) {
            Group {
                if isActive && line.hasSyllables {
                    Text(karaokeAttributed(line: line, positionMs: syncedPosMs))
                        .font(.system(size: activeSize, weight: .bold, design: .rounded))
                } else {
                    Text(line.text)
                        .font(.system(size: isActive ? activeSize : inactiveSize, weight: (isActive || settings.boldLyricsFont) ? .bold : .semibold, design: .rounded))
                        .foregroundStyle(isActive ? Color.white : Color.white.opacity(isPast ? 0.36 : 0.48))
                }
            }
            .shadow(color: isActive ? theme.accent.opacity(0.60) : .clear, radius: isActive ? 14 : 0)
            .scaleEffect(isActive ? 1.02 : 1.0, anchor: line.isRTL ? .trailing : .leading)
            .blur(radius: isActive ? 0 : 0.7)
            .multilineTextAlignment(line.isRTL ? .trailing : .leading)
            .animation(ExpressiveMotion.spring, value: isActive)

            if settings.autoRomanize, let rom = line.transliteration, !rom.isEmpty {
                Text(rom)
                    .font(.caption.weight(.medium))
                    .foregroundStyle(theme.accent.opacity(isActive ? 0.92 : 0.50))
            }
            if settings.autoTranslate, let tr = line.translation, !tr.isEmpty {
                Text(tr)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(.white.opacity(isActive ? 0.82 : 0.42))
            }
        }
        .frame(maxWidth: .infinity, alignment: line.isRTL ? .trailing : (line.role == .duetRight ? .trailing : .leading))
    }

    private func karaokeAttributed(line: LyricLine, positionMs: Int64) -> AttributedString {
        var result = AttributedString()
        for (idx, syl) in line.syllables.enumerated() {
            if idx > 0 && !syl.appendToPrevious {
                var space = AttributedString(" ")
                space.foregroundColor = .white.opacity(0.5)
                result.append(space)
            }
            var chunk = AttributedString(syl.text)
            let endMs = syl.timeMs + max(80, syl.durationMs)
            if positionMs >= endMs {
                chunk.foregroundColor = .white
            } else if positionMs >= syl.timeMs {
                chunk.foregroundColor = theme.accent
            } else {
                chunk.foregroundColor = .white.opacity(0.42)
            }
            result.append(chunk)
        }
        return result
    }
}
