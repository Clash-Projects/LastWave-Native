package com.lastwave.app.data.playlist

import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.LocalAudioFormats
import com.lastwave.app.data.generate.youtubeVideoIdOrNull
import com.lastwave.app.data.local.db.DownloadedTrackDao
import com.lastwave.app.data.localmusic.LocalOfflineRepository
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.isLocalTrack
import com.lastwave.app.playback.toGeneratedTrack
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Coordinates local heart state and optional YouTube Music account likes:
 *
 * - Device-local files (no YouTube id) persist into [LocalOfflineRepository],
 *   isolated from online Liked Songs, Spotify, Last.fm, and YouTube sync.
 * - Online/streaming tracks persist into the local Liked Songs playlist via
 *   [LikedSongsManager].
 * - Both player controls use this same desired state; account sync follows it.
 */
@Singleton
class TrackLikeController @Inject constructor(
    private val likedSongsManager: LikedSongsManager,
    private val localOfflineRepository: LocalOfflineRepository,
    private val ytAuth: YtMusicAuthManager,
    private val downloadedTrackDao: DownloadedTrackDao,
    applicationScope: CoroutineScope,
) {
    /** One change at a time: a quick second tap must see what the first one saved, not half of it. */
    private val changes = Mutex()

    val youTubeConnection = ytAuth.connection

    val likedTrackKeys: StateFlow<Set<String>> = combine(
        likedSongsManager.likedTrackKeys,
        localOfflineRepository.likedUrls,
    ) { onlineKeys, offlineUrls ->
        if (offlineUrls.isEmpty()) onlineKeys
        else onlineKeys + offlineUrls.map { "local:$it" }
    }.stateIn(
        scope = applicationScope,
        started = SharingStarted.Eagerly,
        initialValue = likedSongsManager.likedTrackKeys.value +
            localOfflineRepository.likedUrls.value.map { "local:$it" },
    )

    fun isLiked(track: PlayableTrack, likedKeys: Set<String> = likedTrackKeys.value): Boolean =
        if (isDeviceLocalTrack(track)) {
            val norm = LocalAudioFormats.importedPathOrNull(track.playbackUrl) ?: return false
            // A downloaded copy of a song in Liked Songs is still that liked song.
            localOfflineRepository.isLiked(norm) || "local:$norm" in likedKeys ||
                track.onlineSong().isLikedIn(likedKeys)
        } else {
            track.onlineSong().isLikedIn(likedKeys)
        }

    /** Flips the local heart. Returns the new state; throws when storage could not be updated. */
    suspend fun toggle(track: PlayableTrack): Boolean = changes.withLock {
        val localUrl = deviceLocalUrl(track)
        if (localUrl != null) {
            // A downloaded copy stays tied to its Liked Songs entry in both directions.
            if (isInLikedSongs(track) || isDownloadedCopy(track)) return@withLock applyLiked(track, !isLiked(track, likedSongsManager.likedTrackKeys.value))
            return@withLock localOfflineRepository.toggleLike(localUrl)
        }
        likedSongsManager.toggle(track.onlineSong())
    }

    /** Idempotent local like for artwork double-tap: it never unlikes. */
    suspend fun like(track: PlayableTrack): Boolean = changes.withLock {
        val localUrl = deviceLocalUrl(track)
        if (localUrl != null) {
            localOfflineRepository.setLiked(localUrl, true)
            if (isDownloadedCopy(track)) likedSongsManager.like(track.onlineSong())
            return@withLock true
        }
        likedSongsManager.like(track.onlineSong())
    }

    /** Idempotent media rating / explicit like command. */
    suspend fun setLiked(track: PlayableTrack, liked: Boolean): Boolean =
        changes.withLock { applyLiked(track, liked) }

    private suspend fun applyLiked(track: PlayableTrack, liked: Boolean): Boolean {
        val localUrl = deviceLocalUrl(track)
        if (localUrl != null) {
            localOfflineRepository.setLiked(localUrl, liked)
            if (!liked && isInLikedSongs(track)) likedSongsManager.setLiked(track.onlineSong(), false)
            else if (liked && isDownloadedCopy(track)) likedSongsManager.setLiked(track.onlineSong(), true)
            return liked
        }
        return likedSongsManager.setLiked(track.onlineSong(), liked)
    }

    /** A local file that matches a download is the downloaded copy of an online song, not a user's own file. */
    private suspend fun isDownloadedCopy(track: PlayableTrack): Boolean =
        runCatching { downloadedTrackDao.findByTitleAndArtist(track.title, track.artist) != null }.getOrDefault(false)

    private fun isInLikedSongs(track: PlayableTrack): Boolean =
        track.onlineSong().isLikedIn(likedSongsManager.likedTrackKeys.value)

    /** The song without its file path: a path would hide the title and YouTube id from the liked check. */
    private fun PlayableTrack.onlineSong(): GeneratedTrack = toGeneratedTrack().copy(
        url = videoId?.takeIf { it.isNotBlank() }?.let { "https://music.youtube.com/watch?v=$it" }.orEmpty(),
    )

    fun canUseYouTubeLike(track: PlayableTrack?): Boolean =
        track != null && ytAuth.connection.value.isConnected && youTubeIdOf(track) != null

    private fun isDeviceLocalTrack(track: PlayableTrack): Boolean = deviceLocalUrl(track) != null

    private fun deviceLocalUrl(track: PlayableTrack): String? {
        if (!track.videoId.isNullOrBlank() || !track.isLocalTrack()) return null
        return LocalAudioFormats.importedPathOrNull(track.playbackUrl)
    }

    private fun youTubeIdOf(track: PlayableTrack): String? =
        track.videoId?.takeIf { it.isNotBlank() } ?: track.toGeneratedTrack().youtubeVideoIdOrNull()

}
