import SwiftUI

public enum MainTab: String, CaseIterable, Identifiable, Sendable {
    case home, search, library
    public var id: String { rawValue }
    public var label: String {
        switch self {
        case .home: return "Home"
        case .search: return "Search"
        case .library: return "Library"
        }
    }
    public var icon: String {
        switch self {
        case .home: return "house"
        case .search: return "magnifyingglass"
        case .library: return "square.stack"
        }
    }
    public var selectedIcon: String {
        switch self {
        case .home: return "house.fill"
        case .search: return "magnifyingglass"
        case .library: return "square.stack.fill"
        }
    }
}

public struct RootShellView: View {
    @Environment(AppSettingsStore.self) private var settings
    @Environment(LibraryStore.self) private var library
    @Environment(PlayerStore.self) private var player
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.lastWaveDeviceProfile) private var deviceProfile
    @Namespace private var playerNamespace

    @State private var selectedTab: MainTab = .home
    @State private var showSettings = false
    @State private var showJam = false
    @State private var showEQ = false
    @State private var showRecognizer = false
    @State private var showSpotifySync = false
    @State private var tabFrames: [MainTab: CGRect] = [:]

    public init() {}

    public var body: some View {
        let theme = ResolvedTheme.resolve(settings: settings, colorScheme: colorScheme, artworkDominantHex: player.artworkDominantHex)
        let hasMiniPlayer = player.state.current != nil && !player.hidePlaybackChrome
        let navBase: CGFloat = settings.liquidGlassEnabled ? deviceProfile.bottomNavHeight : max(70, deviceProfile.bottomNavHeight - 6)
        let bottomClearance: CGFloat = navBase + (hasMiniPlayer ? deviceProfile.miniPlayerHeight + 12 : 0) + 18

        ZStack(alignment: .bottom) {
            theme.background.ignoresSafeArea()

            // Persistent sibling NavigationStacks avoid iOS 26 UIPageViewController
            // navigation-bar reparenting crashes caused by TabView(.page) + NavigationStack.
            ZStack {
                NavigationStack {
                    HomeView(theme: theme, onOpenSettings: { showSettings = true }, onOpenJam: { showJam = true }, onOpenEQ: { showEQ = true })
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .opacity(selectedTab == .home ? 1 : 0)
                .allowsHitTesting(selectedTab == .home)
                .accessibilityHidden(selectedTab != .home)
                .zIndex(selectedTab == .home ? 1 : 0)

                NavigationStack {
                    SearchView(theme: theme)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .opacity(selectedTab == .search ? 1 : 0)
                .allowsHitTesting(selectedTab == .search)
                .accessibilityHidden(selectedTab != .search)
                .zIndex(selectedTab == .search ? 1 : 0)

                NavigationStack {
                    LibraryView(theme: theme, onOpenEQ: { showEQ = true }, onOpenJam: { showJam = true })
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .opacity(selectedTab == .library ? 1 : 0)
                .allowsHitTesting(selectedTab == .library)
                .accessibilityHidden(selectedTab != .library)
                .zIndex(selectedTab == .library ? 1 : 0)
            }
            .environment(\.lastWaveBottomClearance, bottomClearance)

            if !player.isFullPlayerPresented && !player.hidePlaybackChrome {
                VStack(spacing: 10) {
                    MiniPlayerPill(namespace: playerNamespace, accent: theme.accent, theme: theme) {
                        UIHaptics.softTap()
                        withAnimation(reduceMotion ? nil : ExpressiveMotion.spring) { player.isFullPlayerPresented = true }
                    }

                    if settings.liquidGlassEnabled {
                        floatingPillDock(theme: theme)
                    } else {
                        classicBottomBar(theme: theme)
                    }
                }
                .padding(.bottom, settings.liquidGlassEnabled ? 8 : 0)
                .transition(.opacity.combined(with: .move(edge: .bottom)))
                .zIndex(10)
            }

            if player.isFullPlayerPresented {
                FullPlayerView(theme: theme, namespace: playerNamespace, onOpenEQ: { showEQ = true }, onOpenJam: { showJam = true }) {
                    UIHaptics.softTap()
                    withAnimation(reduceMotion ? nil : ExpressiveMotion.spring) { player.isFullPlayerPresented = false }
                }
                .transition(.move(edge: .bottom).combined(with: .opacity))
                .zIndex(20)
            }

            if let clip = player.pendingClipboardLink, !player.isFullPlayerPresented {
                HStack(spacing: 10) {
                    Image(systemName: "link.circle.fill")
                        .font(.title3)
                        .foregroundStyle(theme.accentOnSurface)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(clip.label)
                            .font(.caption.weight(.bold))
                            .lineLimit(1)
                        Text(clip.rawURL)
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                            .truncationMode(.middle)
                    }
                    Spacer(minLength: 4)
                    Button {
                        UIHaptics.firmTap()
                        player.acceptClipboardLink()
                    } label: {
                        Text("Open")
                            .font(.caption.weight(.bold))
                            .lineLimit(1)
                            .foregroundStyle(theme.accent.contrastingForeground)
                            .padding(.horizontal, 13)
                            .padding(.vertical, 7)
                            .background(theme.accent, in: Capsule())
                            .frame(minHeight: 36)
                            .contentShape(Capsule())
                    }
                    .pressScaleFeedback(scale: 0.94)
                    .accessibilityLabel("Open copied \(clip.label)")
                    Button {
                        UIHaptics.softTap()
                        player.dismissClipboardLink()
                    } label: {
                        Image(systemName: "xmark")
                            .font(.caption2.weight(.bold))
                            .foregroundStyle(.secondary)
                            .frame(width: 26, height: 26)
                            .background(theme.subtleFill, in: Circle())
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                    }
                    .pressScaleFeedback(scale: 0.90)
                    .accessibilityLabel("Dismiss copied link")
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintColor: theme.accent)
                .frame(maxWidth: min(deviceProfile.maxDockWidth, 560))
                .padding(.horizontal, deviceProfile.horizontalPadding)
                .padding(.bottom, bottomClearance + (player.toastMessage != nil ? 62 : 10))
                .transition(.move(edge: .bottom).combined(with: .opacity))
                .zIndex(28)
            }

            if let toast = player.toastMessage {
                HStack(spacing: 8) {
                    Image(systemName: "waveform")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(theme.accentOnSurface)
                    Text(toast)
                        .font(.caption.weight(.semibold))
                        .multilineTextAlignment(.center)
                        .lineLimit(2)
                    if let undoLabel = player.toastUndoLabel {
                        Button {
                            UIHaptics.selection()
                            player.triggerUndo()
                        } label: {
                            Text(undoLabel)
                                .font(.caption.weight(.bold))
                                .lineLimit(1)
                                .foregroundStyle(theme.accentOnSurface)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 5)
                                .background(theme.accent.opacity(0.18), in: Capsule())
                                .overlay(Capsule().strokeBorder(theme.accentOnSurface.opacity(0.26), lineWidth: 0.7))
                                .frame(minHeight: 34)
                                .contentShape(Capsule())
                        }
                        .pressScaleFeedback(scale: 0.94)
                        .accessibilityLabel(undoLabel)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .liquidGlassChrome(cornerRadius: LastWaveRadius.card, enabled: settings.liquidGlassEnabled, tintColor: theme.accent)
                .frame(maxWidth: deviceProfile.maxDockWidth)
                .padding(.horizontal, deviceProfile.horizontalPadding + 4)
                .padding(.bottom, bottomClearance + 8)
                .allowsHitTesting(player.toastUndoAction != nil)
                .transition(.opacity.combined(with: .scale(scale: 0.92)))
                .zIndex(30)
            }
        }
        .tint(theme.accentOnSurface)
        .fontWeight(settings.boldUIText ? .semibold : nil)
        .sheet(isPresented: $showSettings) { NavigationStack { SettingsView(theme: theme) } }
        .sheet(isPresented: $showJam) { NavigationStack { JamView(theme: theme) } }
        .sheet(isPresented: $showEQ) { NavigationStack { EqualizerView(theme: theme) } }
        .sheet(isPresented: $showRecognizer) { SongRecognizerSheet(theme: theme) }
        .sheet(isPresented: $showSpotifySync) { NavigationStack { SpotifyLoginView(theme: theme) } }
        .onChange(of: player.state.current?.artworkURL) { _, newURL in
            Task {
                let extracted = await ArtworkPaletteExtractor.extract(from: newURL)
                withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.45)) {
                    player.artworkDominantHex = extracted.dominant
                    player.artworkPaletteHexes = extracted.mesh
                }
            }
        }
        .onChange(of: player.pendingDeepLinkRoute) { _, route in
            guard let route else { return }
            switch route {
            case "jam":
                showJam = true
            case "recognize":
                showRecognizer = true
            case "spotify":
                showSpotifySync = true
            case "play-liked":
                let liked = library.likedTracks
                if !liked.isEmpty {
                    let shuffled = liked.shuffled()
                    player.state.shuffleEnabled = true
                    player.playTrack(shuffled[0], queue: shuffled, sourceLabel: "Liked Songs")
                    player.isFullPlayerPresented = true
                } else {
                    player.showToast("No liked songs yet")
                }
            default:
                break
            }
            player.pendingDeepLinkRoute = nil
        }
        .onChange(of: player.pendingQuickAction) { _, action in
            guard let action else { return }
            switch action {
            case "search":
                selectedTab = .search
            case "liked":
                let liked = library.likedTracks
                if !liked.isEmpty {
                    let shuffled = liked.shuffled()
                    player.state.shuffleEnabled = true
                    player.playTrack(shuffled[0], queue: shuffled, sourceLabel: "Liked Songs")
                    player.isFullPlayerPresented = true
                } else {
                    player.showToast("No liked songs yet")
                }
            case "recognize":
                showRecognizer = true
            default:
                break
            }
            player.pendingQuickAction = nil
        }
    }

    private func floatingPillDock(theme: ResolvedTheme) -> some View {
        let activeFg = theme.accentOnSurface
        return HStack(spacing: 6) {
            ForEach(MainTab.allCases) { tab in
                let isSelected = selectedTab == tab
                Button {
                    if selectedTab != tab { UIHaptics.selection() }
                    withAnimation(reduceMotion ? nil : ExpressiveMotion.spring) { selectedTab = tab }
                } label: {
                    HStack(spacing: isSelected ? 8 : 0) {
                        Image(systemName: isSelected ? tab.selectedIcon : tab.icon)
                            .font(.system(size: 18, weight: isSelected ? .semibold : .medium))
                        if isSelected {
                            Text(tab.label)
                                .font(.subheadline.weight(.semibold))
                                .lineLimit(1)
                                .fixedSize()
                                .transition(.opacity.combined(with: .scale(scale: 0.86, anchor: .leading)))
                        }
                    }
                    .foregroundStyle(isSelected ? activeFg : .primary.opacity(0.72))
                    .padding(.horizontal, isSelected ? 20 : 16)
                    .frame(minWidth: 48, minHeight: 48)
                    .background(isSelected ? theme.accent.opacity(theme.isDark ? 0.20 : 0.16) : .clear, in: Capsule())
                    .overlay(
                        Capsule()
                            .strokeBorder(isSelected ? activeFg.opacity(0.24) : .clear, lineWidth: 0.75)
                    )
                    .contentShape(Capsule())
                }
                .pressScaleFeedback(scale: 0.96)
                .background(
                    GeometryReader { geo in
                        Color.clear.preference(key: TabFramePreferenceKey.self, value: [tab: geo.frame(in: .named("FloatingDockSpace"))])
                    }
                )
                .accessibilityLabel(tab.label)
                .accessibilityAddTraits(isSelected ? .isSelected : [])
                .accessibilityHint("Switch to \(tab.label) tab")
            }
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 6)
        .liquidGlassChrome(cornerRadius: LastWaveRadius.dock, enabled: true, tintColor: theme.accent)
        .coordinateSpace(name: "FloatingDockSpace")
        .onPreferenceChange(TabFramePreferenceKey.self) { tabFrames = $0 }
        .simultaneousGesture(
            DragGesture(minimumDistance: 10, coordinateSpace: .named("FloatingDockSpace"))
                .onChanged { value in
                    if let hit = tabFrames.first(where: { $0.value.insetBy(dx: -8, dy: -8).contains(value.location) })?.key,
                       hit != selectedTab {
                        UIHaptics.selection()
                        withAnimation(reduceMotion ? nil : ExpressiveMotion.spring) { selectedTab = hit }
                    }
                }
        )
        .frame(maxWidth: deviceProfile.maxDockWidth)
        .padding(.horizontal, deviceProfile.horizontalPadding)
        .animation(reduceMotion ? nil : .easeInOut(duration: 0.4), value: theme.accentHex)
    }

    private func classicBottomBar(theme: ResolvedTheme) -> some View {
        let activeFg = theme.accentOnSurface
        return HStack(spacing: 0) {
            ForEach(MainTab.allCases) { tab in
                let isSelected = selectedTab == tab
                Button {
                    if selectedTab != tab { UIHaptics.selection() }
                    withAnimation(reduceMotion ? nil : ExpressiveMotion.snappy) { selectedTab = tab }
                } label: {
                    VStack(spacing: 4) {
                        Capsule()
                            .fill(isSelected ? theme.accent.opacity(theme.isDark ? 0.24 : 0.18) : .clear)
                            .frame(width: isSelected ? 64 : 32, height: 30)
                            .overlay(
                                Image(systemName: isSelected ? tab.selectedIcon : tab.icon)
                                    .font(.system(size: 17, weight: isSelected ? .bold : .medium))
                            )
                        Text(tab.label)
                            .font(.caption2.weight(isSelected ? .bold : .medium))
                    }
                    .foregroundStyle(isSelected ? activeFg : .primary.opacity(0.68))
                    .frame(maxWidth: .infinity, minHeight: 50)
                    .padding(.top, 8)
                    .padding(.bottom, 6)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(tab.label)
                .accessibilityAddTraits(isSelected ? .isSelected : [])
                .accessibilityHint("Switch to \(tab.label) tab")
            }
        }
        .background(theme.surface.opacity(0.98).ignoresSafeArea(edges: .bottom))
        .overlay(alignment: .top) {
            Rectangle()
                .fill(theme.hairlineBorder)
                .frame(height: 0.6)
        }
    }
}

private struct TabFramePreferenceKey: PreferenceKey {
    static let defaultValue: [MainTab: CGRect] = [:]
    static func reduce(value: inout [MainTab: CGRect], nextValue: () -> [MainTab: CGRect]) {
        value.merge(nextValue(), uniquingKeysWith: { $1 })
    }
}
