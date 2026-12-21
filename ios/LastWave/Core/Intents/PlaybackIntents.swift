import AppIntents
import Foundation
import WidgetKit

/// Shared AppIntents compiled into BOTH `LastWave` and `LastWaveWidgets`.
/// Main-app singletons are guarded with `#if !WIDGET_EXTENSION` so the widget
/// extension compiles cleanly and routes actions via the App Group command queue.

public struct PlayPauseIntent: AudioPlaybackIntent {
    public static let title: LocalizedStringResource = "Play or Pause"
    public static let description = IntentDescription("Toggle LastWave playback.")
    public static let openAppWhenRun = false

    public init() {}

    public func perform() async throws -> some IntentResult {
        #if !WIDGET_EXTENSION
        await MainActor.run { PlayerStore.shared.togglePlayPause() }
        #else
        var snap = SharedStateStore.readSnapshot()
        snap.isPlaying.toggle()
        snap.updatedAtEpochMs = Int64(Date().timeIntervalSince1970 * 1000)
        SharedStateStore.writeSnapshot(snap)
        SharedStateStore.enqueueCommand(WidgetPendingCommand(kind: .playPause))
        WidgetCenter.shared.reloadAllTimelines()
        #endif
        return .result()
    }
}

public struct NextTrackIntent: AudioPlaybackIntent {
    public static let title: LocalizedStringResource = "Next Track"
    public static let description = IntentDescription("Skip to the next track in LastWave.")
    public static let openAppWhenRun = false

    public init() {}

    public func perform() async throws -> some IntentResult {
        #if !WIDGET_EXTENSION
        await MainActor.run { PlayerStore.shared.skipNext() }
        #else
        SharedStateStore.enqueueCommand(WidgetPendingCommand(kind: .nextTrack))
        WidgetCenter.shared.reloadAllTimelines()
        #endif
        return .result()
    }
}

public struct PreviousTrackIntent: AudioPlaybackIntent {
    public static let title: LocalizedStringResource = "Previous Track"
    public static let description = IntentDescription("Return to the previous track in LastWave.")
    public static let openAppWhenRun = false

    public init() {}

    public func perform() async throws -> some IntentResult {
        #if !WIDGET_EXTENSION
        await MainActor.run { PlayerStore.shared.skipPrevious() }
        #else
        SharedStateStore.enqueueCommand(WidgetPendingCommand(kind: .previousTrack))
        WidgetCenter.shared.reloadAllTimelines()
        #endif
        return .result()
    }
}

public struct ToggleFavoriteIntent: AppIntent {
    public static let title: LocalizedStringResource = "Toggle Favorite"
    public static let description = IntentDescription("Like or unlike the current LastWave track.")
    public static let openAppWhenRun = false

    public init() {}

    public func perform() async throws -> some IntentResult {
        #if !WIDGET_EXTENSION
        await MainActor.run { PlayerStore.shared.toggleFavoriteCurrent() }
        #else
        var snap = SharedStateStore.readSnapshot()
        snap.isLiked.toggle()
        snap.updatedAtEpochMs = Int64(Date().timeIntervalSince1970 * 1000)
        SharedStateStore.writeSnapshot(snap)
        SharedStateStore.enqueueCommand(WidgetPendingCommand(kind: .toggleFavorite))
        WidgetCenter.shared.reloadAllTimelines()
        #endif
        return .result()
    }
}

public struct ToggleMusicHapticsIntent: AppIntent {
    public static let title: LocalizedStringResource = "Toggle Music Haptics"
    public static let description = IntentDescription("Enable or disable beat-synced Music Haptics in LastWave.")
    public static let openAppWhenRun = false

    public init() {}

    public func perform() async throws -> some IntentResult {
        #if !WIDGET_EXTENSION
        await MainActor.run { PlayerStore.shared.toggleMusicHaptics() }
        #else
        var snap = SharedStateStore.readSnapshot()
        snap.musicHapticsEnabled.toggle()
        snap.updatedAtEpochMs = Int64(Date().timeIntervalSince1970 * 1000)
        SharedStateStore.writeSnapshot(snap)
        SharedStateStore.enqueueCommand(WidgetPendingCommand(kind: .toggleMusicHaptics))
        WidgetCenter.shared.reloadAllTimelines()
        #endif
        return .result()
    }
}


#if !WIDGET_EXTENSION
public struct IdentifySongIntent: AppIntent {
    public static let title: LocalizedStringResource = "Identify Song"
    public static let description = IntentDescription("Open LastWave and listen to identify the song playing around you.")
    public static let openAppWhenRun = true

    public init() {}

    public func perform() async throws -> some IntentResult {
        await MainActor.run {
            PlayerStore.shared.pendingDeepLinkRoute = "recognize"
        }
        return .result()
    }
}

public struct PlayLikedMixIntent: AppIntent {
    public static let title: LocalizedStringResource = "Play Liked Mix"
    public static let description = IntentDescription("Shuffle and play your Liked Songs in LastWave.")
    public static let openAppWhenRun = true

    public init() {}

    public func perform() async throws -> some IntentResult {
        await MainActor.run {
            PlayerStore.shared.pendingDeepLinkRoute = "play-liked"
        }
        return .result()
    }
}

public struct LastWaveShortcuts: AppShortcutsProvider {
    public static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: PlayPauseIntent(),
            phrases: ["Play or pause \(.applicationName)", "Toggle playback in \(.applicationName)"],
            shortTitle: "Play / Pause",
            systemImageName: "playpause.fill"
        )
        AppShortcut(
            intent: NextTrackIntent(),
            phrases: ["Next track in \(.applicationName)", "Skip song in \(.applicationName)"],
            shortTitle: "Next Track",
            systemImageName: "forward.fill"
        )
        AppShortcut(
            intent: ToggleMusicHapticsIntent(),
            phrases: ["Toggle music haptics in \(.applicationName)"],
            shortTitle: "Music Haptics",
            systemImageName: "iphone.radiowaves.left.and.right"
        )
        AppShortcut(
            intent: IdentifySongIntent(),
            phrases: ["Identify song with \(.applicationName)", "What song is this in \(.applicationName)"],
            shortTitle: "Identify Song",
            systemImageName: "waveform.badge.mic"
        )
        AppShortcut(
            intent: PlayLikedMixIntent(),
            phrases: ["Play liked mix in \(.applicationName)", "Shuffle liked songs in \(.applicationName)"],
            shortTitle: "Play Liked Mix",
            systemImageName: "heart.fill"
        )
    }
}
#endif
