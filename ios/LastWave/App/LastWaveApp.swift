import SwiftData
import SwiftUI
import UIKit

@MainActor
private enum QuickActionRouter {
    static func route(shortcutItem: UIApplicationShortcutItem) {
        switch shortcutItem.type {
        case "com.lastwave.ios.search":
            PlayerStore.shared.pendingQuickAction = "search"
        case "com.lastwave.ios.liked":
            PlayerStore.shared.pendingQuickAction = "liked"
        case "com.lastwave.ios.recognize":
            PlayerStore.shared.pendingQuickAction = "recognize"
        default:
            break
        }
    }
}

final class LastWaveSceneDelegate: NSObject, UIWindowSceneDelegate {
    func windowScene(
        _ windowScene: UIWindowScene,
        performActionFor shortcutItem: UIApplicationShortcutItem,
        completionHandler: @escaping (Bool) -> Void
    ) {
        Task { @MainActor in
            QuickActionRouter.route(shortcutItem: shortcutItem)
            completionHandler(true)
        }
    }
}

final class LastWaveAppDelegate: NSObject, UIApplicationDelegate {
    func application(
        _ application: UIApplication,
        configurationForConnecting connectingSceneSession: UISceneSession,
        options: UIScene.ConnectionOptions
    ) -> UISceneConfiguration {
        if let shortcut = options.shortcutItem {
            Task { @MainActor in QuickActionRouter.route(shortcutItem: shortcut) }
        }
        let cfg = UISceneConfiguration(name: nil, sessionRole: connectingSceneSession.role)
        cfg.delegateClass = LastWaveSceneDelegate.self
        return cfg
    }
}

@main
struct LastWaveApp: App {
    @UIApplicationDelegateAdaptor(LastWaveAppDelegate.self) private var appDelegate
    @State private var settings = AppSettingsStore.shared
    @State private var library = LibraryStore.shared
    @State private var player = PlayerStore.shared
    @State private var spotifyAuth = SpotifyAuthManager.shared
    @State private var spotifyImporter = SpotifyImportService.shared
    @State private var eqManager = EQManager.shared
    @State private var showOnboarding = false
    @Environment(\.scenePhase) private var scenePhase
    private let container: ModelContainer?

    init() {
        URLCache.shared = URLCache(
            memoryCapacity: 48 * 1024 * 1024,
            diskCapacity: 200 * 1024 * 1024,
            diskPath: "LastWaveURLCache"
        )
        guard DeviceSupportCheck.isCurrentHardwareSupported else {
            self.container = nil
            return
        }
        let c = try? LastWaveDatabase.makeContainer()
        self.container = c
        if let c {
            LibraryStore.shared.attachContainer(c)
            Task { await LyricsRepository.shared.attachContainer(c) }
        }
        let detected = DeviceCatalog.detectedSpec()
        DiagnosticsLog.shared.record(.device, .info, "Launched on \(detected.marketingName) (\(DeviceCatalog.currentMachineIdentifier)) · \(detected.chip)")
    }

    var body: some Scene {
        WindowGroup {
            if DeviceSupportCheck.isCurrentHardwareSupported {
                RootShellView()
                    .environment(settings)
                    .environment(library)
                    .environment(player)
                    .environment(spotifyAuth)
                    .environment(spotifyImporter)
                    .environment(eqManager)
                    .environment(\.lastWaveDeviceProfile, settings.layoutProfile())
                    .preferredColorScheme(resolvedColorScheme)
                    .fullScreenCover(isPresented: $showOnboarding) {
                        OnboardingView(isRerun: false) { showOnboarding = false }
                            .environment(settings)
                            .environment(player)
                            .environment(spotifyAuth)
                            .environment(spotifyImporter)
                    }
                    .onOpenURL { url in player.handleDeepLink(url) }
                    .onChange(of: scenePhase) { _, phase in
                        if phase == .active {
                            UIHaptics.prepare()
                            MusicHapticsEngine.shared.prepareIfNeeded()
                            player.checkClipboardForMusicLink()
                            DownloadQueueManager.shared.enqueueAutoDownloadsIfEligible()
                        } else if phase == .background || phase == .inactive {
                            player.saveSession()
                        }
                    }
                    .task {
                        UIHaptics.prepare()
                        MusicHapticsEngine.shared.setHighRefreshEnabled(settings.proMotionHighRefreshEnabled && settings.layoutProfile().isProMotion)
                        if !settings.hasCompletedOnboarding { showOnboarding = true }
                        player.handleWidgetCommandIfAny()
                        player.resumeSavedSessionIfEnabled()
                        DownloadQueueManager.shared.enqueueAutoDownloadsIfEligible()
                        await player.refreshHome()
                    }
            } else {
                ContentUnavailableView(
                    "Unsupported Device",
                    systemImage: "iphone.slash",
                    description: Text("LastWave supports iPhone 11 or newer (A13+) and iPad mini 6th gen / iPad 10th gen / iPad Air 4+ / iPad Pro M1+.\nDetected hardware: \(DeviceCatalog.currentMachineIdentifier)")
                )
                .preferredColorScheme(.dark)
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
