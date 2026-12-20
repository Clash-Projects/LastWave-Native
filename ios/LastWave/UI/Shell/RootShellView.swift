import SwiftUI

public enum MainTab: String, CaseIterable, Identifiable {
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

    public init() {}

    public var body: some View {
        let theme = ResolvedTheme.resolve(settings: settings, colorScheme: colorScheme, artworkDominantHex: player.artworkDominantHex)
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

            // Floating MiniPlayer + Glass Bottom Dock
            VStack(spacing: 10) {
                MiniPlayerPill(namespace: playerNamespace, accent: theme.accent) {
                    UIHaptics.softTap()
                    withAnimation(ExpressiveMotion.spring) { player.isFullPlayerPresented = true }
                }

                glassDock(theme: theme)
            }
            .padding(.bottom, 8)

            // Full-Screen Now Playing with matchedGeometryEffect
            if player.isFullPlayerPresented {
                FullPlayerView(theme: theme, namespace: playerNamespace, onOpenEQ: { showEQ = true }, onOpenJam: { showJam = true }) {
                    UIHaptics.softTap()
                    withAnimation(ExpressiveMotion.spring) { player.isFullPlayerPresented = false }
                }
                .transition(.move(edge: .bottom).combined(with: .opacity))
                .zIndex(20)
            }

            // Toast overlay
            if let toast = player.toastMessage {
                Text(toast)
                    .font(.caption.weight(.semibold))
                    .padding(.horizontal, 16).padding(.vertical, 10)
                    .liquidGlassChrome(cornerRadius: 20, enabled: settings.liquidGlassEnabled)
                    .padding(.bottom, 150)
                    .transition(.opacity.combined(with: .scale(scale: 0.92)))
                    .zIndex(30)
            }
        }
        .tint(theme.accent)
        .sheet(isPresented: $showSettings) { NavigationStack { SettingsView(theme: theme) } }
        .sheet(isPresented: $showJam) { NavigationStack { JamView(theme: theme) } }
        .sheet(isPresented: $showEQ) { NavigationStack { EqualizerView(theme: theme) } }
        .onChange(of: player.state.current?.artworkURL) { _, newURL in
            Task {
                let extracted = await ArtworkPaletteExtractor.extract(from: newURL)
                player.artworkDominantHex = extracted.dominant
                player.artworkPaletteHexes = extracted.mesh
            }
        }
        .onChange(of: player.pendingDeepLinkRoute) { _, route in
            if route == "jam" { showJam = true; player.pendingDeepLinkRoute = nil }
        }
    }

    private func glassDock(theme: ResolvedTheme) -> some View {
        HStack(spacing: 4) {
            ForEach(MainTab.allCases) { tab in
                let isSelected = selectedTab == tab
                Button {
                    if selectedTab != tab { UIHaptics.selection() }
                    withAnimation(ExpressiveMotion.snappy) { selectedTab = tab }
                } label: {
                    VStack(spacing: 3) {
                        Image(systemName: isSelected ? tab.selectedIcon : tab.icon)
                            .font(.system(size: 18, weight: isSelected ? .bold : .medium))
                        Text(tab.label)
                            .font(.system(size: 10, weight: isSelected ? .bold : .medium))
                    }
                    .foregroundStyle(isSelected ? theme.accent : .primary.opacity(0.68))
                    .frame(maxWidth: .infinity, minHeight: 50)
                    .background(isSelected ? theme.accent.opacity(0.14) : .clear, in: Capsule())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(tab.label)
            }
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 6)
        .liquidGlassChrome(cornerRadius: 30, enabled: settings.liquidGlassEnabled)
        .padding(.horizontal, 24)
    }
}
