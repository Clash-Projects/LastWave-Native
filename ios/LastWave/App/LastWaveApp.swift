import SwiftData
import SwiftUI

@main
struct LastWaveApp: App {
    @State private var settings = AppSettingsStore.shared
    @State private var library = LibraryStore.shared
    @State private var player = PlayerStore.shared
    @State private var spotifyAuth = SpotifyAuthManager.shared
    @State private var spotifyImporter = SpotifyImportService.shared
    @State private var eqManager = EQManager.shared
    @Environment(\.scenePhase) private var scenePhase
    private let container: ModelContainer?

    init() {
        let c = try? LastWaveDatabase.makeContainer()
        self.container = c
        if let c {
            LibraryStore.shared.attachContainer(c)
            Task { await LyricsRepository.shared.attachContainer(c) }
        }
    }

    var body: some Scene {
        WindowGroup {
            RootShellView()
                .environment(settings)
                .environment(library)
                .environment(player)
                .environment(spotifyAuth)
                .environment(spotifyImporter)
                .environment(eqManager)
                .preferredColorScheme(resolvedColorScheme)
                .onOpenURL { url in player.handleDeepLink(url) }
                .onChange(of: scenePhase) { _, phase in
                    if phase == .active {
                        UIHaptics.prepare()
                        MusicHapticsEngine.shared.prepareIfNeeded()
                    } else if phase == .background || phase == .inactive {
                        player.saveSession()
                    }
                }
                .task {
                    UIHaptics.prepare()
                    player.handleWidgetCommandIfAny()
                    await player.refreshHome()
                }
        }
    }

    private var resolvedColorScheme: ColorScheme? {
        switch settings.themeMode {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }
}
