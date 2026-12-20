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
        let posSec = Double(max(0, playerState.positionMs)) / 1000.0
        let durSec = Double(max(1000, playerState.durationMs)) / 1000.0
        let startEpoch = now.timeIntervalSince1970 - posSec
        let endEpoch = startEpoch + durSec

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

        guard ActivityAuthorizationInfo().areActivitiesEnabled else { return }
        let contentState = LastWavePlaybackAttributes.ContentState(
            trackId: track.id,
            title: track.title,
            artist: track.artist,
            album: track.album ?? "",
            artworkFileName: artFileName,
            artworkURL: track.artworkURL,
            isPlaying: playerState.isPlaying,
            isFavorite: isFavorite,
            musicHapticsEnabled: musicHapticsEnabled,
            isAutomixing: playerState.isCrossfading || playerState.deckBlendTelemetry.isActive,
            isLossless: playerState.isLossless,
            qualityBadge: playerState.qualityBadge.label,
            currentLyricLine: currentLyricLine,
            timerStartEpoch: startEpoch,
            timerEndEpoch: endEpoch,
            accentHex: accentHex,
            waveformSeed: abs(track.title.hashValue % 997)
        )
        currentActivityID = await Self.upsertActivity(
            existingID: currentActivityID,
            contentState: contentState,
            staleDate: now.addingTimeInterval(30)
        )
    }

    public func endActivity() async {
        let existingID = currentActivityID
        currentActivityID = nil
        await Self.endActivity(existingID: existingID)
    }

    nonisolated private static func upsertActivity(
        existingID: String?,
        contentState: LastWavePlaybackAttributes.ContentState,
        staleDate: Date
    ) async -> String? {
        let content = ActivityContent(state: contentState, staleDate: staleDate)
        let activities = Activity<LastWavePlaybackAttributes>.activities
        let active: Activity<LastWavePlaybackAttributes>?
        if let existingID {
            active = activities.first { $0.id == existingID } ?? activities.first
        } else {
            active = activities.first
        }
        if let active {
            let id = active.id
            await active.update(content)
            return id
        }
        do {
            let created = try Activity.request(
                attributes: LastWavePlaybackAttributes(sessionId: "active"),
                content: content,
                pushType: nil
            )
            return created.id
        } catch {
            return nil
        }
    }

    nonisolated private static func endActivity(existingID: String?) async {
        let activities = Activity<LastWavePlaybackAttributes>.activities
        let active: Activity<LastWavePlaybackAttributes>?
        if let existingID {
            active = activities.first { $0.id == existingID } ?? activities.first
        } else {
            active = activities.first
        }
        if let active {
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
