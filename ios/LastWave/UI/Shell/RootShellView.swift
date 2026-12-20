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
    @Namespace private var playerNamespace

    @State private var selectedTab: MainTab = .home
    @State private var showSettings = false
    @State private var showJam = false
    @State private var showEQ = false
    @State private var tabFrames: [MainTab: CGRect] = [:]

    public init() {}

    public var body: some View {
        let theme = ResolvedTheme.resolve(settings: settings, colorScheme: colorScheme, artworkDominantHex: player.artworkDominantHex)
        let hasMiniPlayer = player.state.current != nil && !player.hidePlaybackChrome
        let navBase: CGFloat = settings.liquidGlassEnabled ? 82 : 76
        let bottomClearance: CGFloat = navBase + (hasMiniPlayer ? 76 : 0) + 18

        ZStack(alignment: .bottom) {
            theme.background.ignoresSafeArea()

            TabView(selection: $selectedTab) {
                NavigationStack {
                    HomeView(theme: theme, onOpenSettings: { showSettings = true }, onOpenJam: { showJam = true }, onOpenEQ: { showEQ = true })
                }
                .tag(MainTab.home)

                NavigationStack {
                    SearchView(theme: theme)
                }
                .tag(MainTab.search)

                NavigationStack {
                    LibraryView(theme: theme, onOpenEQ: { showEQ = true }, onOpenJam: { showJam = true })
                }
                .tag(MainTab.library)
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            .environment(\.lastWaveBottomClearance, bottomClearance)

            if !player.isFullPlayerPresented && !player.hidePlaybackChrome {
                VStack(spacing: 10) {
                    MiniPlayerPill(namespace: playerNamespace, accent: theme.accent) {
                        UIHaptics.softTap()
                        withAnimation(ExpressiveMotion.spring) { player.isFullPlayerPresented = true }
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
                    withAnimation(ExpressiveMotion.spring) { player.isFullPlayerPresented = false }
                }
                .transition(.move(edge: .bottom).combined(with: .opacity))
                .zIndex(20)
            }

            if let toast = player.toastMessage {
                Text(toast)
                    .font(.caption.weight(.semibold))
                    .padding(.horizontal, 16).padding(.vertical, 10)
                    .liquidGlassChrome(cornerRadius: 20, enabled: settings.liquidGlassEnabled, tintColor: theme.accent)
                    .padding(.bottom, bottomClearance + 8)
                    .transition(.opacity.combined(with: .scale(scale: 0.92)))
                    .zIndex(30)
            }
        }
        .tint(theme.accent)
        .fontWeight(settings.boldUIText ? .semibold : nil)
        .sheet(isPresented: $showSettings) { NavigationStack { SettingsView(theme: theme) } }
        .sheet(isPresented: $showJam) { NavigationStack { JamView(theme: theme) } }
        .sheet(isPresented: $showEQ) { NavigationStack { EqualizerView(theme: theme) } }
        .onChange(of: player.state.current?.artworkURL) { _, newURL in
            Task {
                let extracted = await ArtworkPaletteExtractor.extract(from: newURL)
                withAnimation(.easeInOut(duration: 0.45)) {
                    player.artworkDominantHex = extracted.dominant
                    player.artworkPaletteHexes = extracted.mesh
                }
            }
        }
        .onChange(of: player.pendingDeepLinkRoute) { _, route in
            if route == "jam" { showJam = true; player.pendingDeepLinkRoute = nil }
        }
    }

    private func floatingPillDock(theme: ResolvedTheme) -> some View {
        HStack(spacing: 6) {
            ForEach(MainTab.allCases) { tab in
                let isSelected = selectedTab == tab
                Button {
                    if selectedTab != tab { UIHaptics.selection() }
                    withAnimation(ExpressiveMotion.spring) { selectedTab = tab }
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
                    .foregroundStyle(isSelected ? theme.accent : .primary.opacity(0.72))
                    .padding(.horizontal, isSelected ? 20 : 16)
                    .frame(height: 48)
                    .background(isSelected ? theme.accent.opacity(0.18) : .clear, in: Capsule())
                }
                .buttonStyle(.plain)
                .background(
                    GeometryReader { geo in
                        Color.clear.preference(key: TabFramePreferenceKey.self, value: [tab: geo.frame(in: .named("FloatingDockSpace"))])
                    }
                )
                .accessibilityLabel(tab.label)
            }
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 6)
        .liquidGlassChrome(cornerRadius: 32, enabled: true, tintColor: theme.accent)
        .coordinateSpace(name: "FloatingDockSpace")
        .onPreferenceChange(TabFramePreferenceKey.self) { tabFrames = $0 }
        .simultaneousGesture(
            DragGesture(minimumDistance: 10, coordinateSpace: .named("FloatingDockSpace"))
                .onChanged { value in
                    if let hit = tabFrames.first(where: { $0.value.insetBy(dx: -8, dy: -8).contains(value.location) })?.key,
                       hit != selectedTab {
                        UIHaptics.selection()
                        withAnimation(ExpressiveMotion.spring) { selectedTab = hit }
                    }
                }
        )
        .padding(.horizontal, 20)
        .animation(.easeInOut(duration: 0.4), value: theme.accentHex)
    }

    private func classicBottomBar(theme: ResolvedTheme) -> some View {
        HStack(spacing: 0) {
            ForEach(MainTab.allCases) { tab in
                let isSelected = selectedTab == tab
                Button {
                    if selectedTab != tab { UIHaptics.selection() }
                    withAnimation(ExpressiveMotion.snappy) { selectedTab = tab }
                } label: {
                    VStack(spacing: 4) {
                        Capsule()
                            .fill(isSelected ? theme.accent.opacity(0.24) : .clear)
                            .frame(width: isSelected ? 64 : 32, height: 30)
                            .overlay(
                                Image(systemName: isSelected ? tab.selectedIcon : tab.icon)
                                    .font(.system(size: 17, weight: isSelected ? .bold : .medium))
                            )
                        Text(tab.label)
                            .font(.caption2.weight(isSelected ? .bold : .medium))
                    }
                    .foregroundStyle(isSelected ? theme.accent : .primary.opacity(0.68))
                    .frame(maxWidth: .infinity)
                    .padding(.top, 8)
                    .padding(.bottom, 6)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(tab.label)
            }
        }
        .background(theme.surface.opacity(0.96).ignoresSafeArea(edges: .bottom))
        .overlay(alignment: .top) { Divider().opacity(0.35) }
    }
}

private struct TabFramePreferenceKey: PreferenceKey {
    static let defaultValue: [MainTab: CGRect] = [:]
    static func reduce(value: inout [MainTab: CGRect], nextValue: () -> [MainTab: CGRect]) {
        value.merge(nextValue(), uniquingKeysWith: { $1 })
    }
}
