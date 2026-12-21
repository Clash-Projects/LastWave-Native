import Darwin
import SwiftData
import SwiftUI

private enum DeviceCompatibility {
    /// Apple hardware machine identifier for iPhone 17 base model (includes MG6N4HN/A).
    /// Note: iOS does not expose regional sales part numbers (e.g. MG6N4HN/A) via public APIs.
    static let allowedMachineIdentifier = "iPhone18,3"

    static let currentMachineIdentifier: String = {
        var sysInfo = utsname()
        uname(&sysInfo)
        let mirror = Mirror(reflecting: sysInfo.machine)
        return mirror.children.reduce(into: "") { identifier, element in
            guard let value = element.value as? Int8, value != 0 else { return }
            identifier.append(Character(UnicodeScalar(UInt8(bitPattern: value))))
        }
    }()

    static let isSupported: Bool = {
        #if targetEnvironment(simulator)
        return true
        #else
        return currentMachineIdentifier == allowedMachineIdentifier
        #endif
    }()
}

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
        guard DeviceCompatibility.isSupported else {
            self.container = nil
            return
        }
        let c = try? LastWaveDatabase.makeContainer()
        self.container = c
        if let c {
            LibraryStore.shared.attachContainer(c)
            Task { await LyricsRepository.shared.attachContainer(c) }
        }
    }

    var body: some Scene {
        WindowGroup {
            if DeviceCompatibility.isSupported {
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
                            player.checkClipboardForMusicLink()
                        } else if phase == .background || phase == .inactive {
                            player.saveSession()
                        }
                    }
                    .task {
                        UIHaptics.prepare()
                        player.handleWidgetCommandIfAny()
                        player.resumeSavedSessionIfEnabled()
                        await player.refreshHome()
                    }
            } else {
                ContentUnavailableView(
                    "Unsupported Device",
                    systemImage: "iphone.slash",
                    description: Text("This LastWave build is configured exclusively for iPhone 17 base model (MG6N4HN/A / \(DeviceCompatibility.allowedMachineIdentifier)).\nDetected device: \(DeviceCompatibility.currentMachineIdentifier)")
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
