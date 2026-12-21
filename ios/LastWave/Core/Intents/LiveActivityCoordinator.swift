import ActivityKit
import Foundation
import WidgetKit

@MainActor
public final class LiveActivityCoordinator {
    public static let shared = LiveActivityCoordinator()
    private var currentActivityID: String?
    private var cachedArtworkTrackId: String?
    private var cachedArtworkFileName: String?
    private var lastWidgetReloadSignature: String?

    private init() {}

    public func sync(
        playerState: MusicPlayerState,
        isFavorite: Bool,
        musicHapticsEnabled: Bool,
        currentLyricLine: String,
        accentHex: String
    ) async {
        guard let track = playerState.current else {
            await endActivity()
            return
        }

        let artFileName = await cacheArtworkIfNeeded(track: track)
        let now = Date()
        let snapshot = WaveWidgetSnapshot(
            trackId: track.id,
            title: track.title,
            artist: track.artist,
            album: track.album ?? "",
            artworkURL: track.artworkURL,
            artworkFileName: artFileName,
            isPlaying: playerState.isPlaying,
            isLiked: isFavorite,
            positionMs: playerState.positionMs,
            durationMs: playerState.durationMs,
            shuffleEnabled: playerState.shuffleEnabled,
            repeatMode: playerState.repeatMode.rawValue,
            qualityBadge: playerState.qualityBadge.label,
            isLossless: playerState.isLossless,
            isAutomixing: playerState.isCrossfading || playerState.deckBlendTelemetry.isActive,
            musicHapticsEnabled: musicHapticsEnabled,
            currentLyricLine: currentLyricLine,
            accentHex: accentHex,
            nextTracks: Array(playerState.queue.dropFirst(max(0, playerState.currentIndex + 1)).prefix(4).enumerated().map { (idx, t) in
                WaveQueueTrack(trackId: t.id, queueIndex: playerState.currentIndex + 1 + idx, title: t.title, artist: t.artist, artworkURL: t.artworkURL, videoId: t.videoId)
            }),
            updatedAtEpochMs: Int64(now.timeIntervalSince1970 * 1000)
        )
        SharedStateStore.writeSnapshot(snapshot)
        let nextSig = "\(track.id)|\(playerState.isPlaying)|\(isFavorite)|\(musicHapticsEnabled)|\(snapshot.nextTracks.map(\.trackId).joined(separator: ","))"
        if nextSig != lastWidgetReloadSignature {
            lastWidgetReloadSignature = nextSig
            WidgetCenter.shared.reloadAllTimelines()
        }

        // Custom Dynamic Island and custom Lock Screen Live Activity are intentionally disabled
        // so iOS uses only the native system Now Playing player (with static + iOS 26 animated artwork).
        await endActivity()
    }

    public func endActivity() async {
        let existingID = currentActivityID
        currentActivityID = nil
        await Self.endActivity(existingID: existingID)
    }

    nonisolated private static func endActivity(existingID: String?) async {
        let activities = Activity<LastWavePlaybackAttributes>.activities
        for active in activities {
            await active.end(nil, dismissalPolicy: .immediate)
        }
    }

    private func cacheArtworkIfNeeded(track: PlayableTrack) async -> String? {
        if cachedArtworkTrackId == track.id, let existing = cachedArtworkFileName { return existing }
        guard let urlStr = track.artworkURL, let url = URL(string: urlStr),
              let (data, _) = try? await HTTPClient.shared.data(for: URLRequest(url: url), maxBytes: 2 * 1024 * 1024) else {
            return nil
        }
        let saved = SharedStateStore.saveArtworkData(data, fileName: "current_artwork.jpg")
        cachedArtworkTrackId = track.id
        cachedArtworkFileName = saved
        return saved
    }
}
