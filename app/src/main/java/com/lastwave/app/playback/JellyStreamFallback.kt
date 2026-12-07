package com.lastwave.app.playback

import androidx.media3.common.MediaItem
import kotlinx.coroutines.flow.update

private val tried = java.util.Collections.synchronizedSet(HashSet<String>())

/**
 * JellyWave: a streamed Jellyfin song that fails as a server-side (HLS) transcode is retried once as the original file
 * before the player gives up and reports "Track unavailable". Returns true when a retry was started.
 */
internal fun MusicPlayer.tryJellyStreamFallback(index: Int, mediaId: String): Boolean {
    if (index !in 0 until player.mediaItemCount) return false
    val item = player.getMediaItemAt(index)
    if (item.mediaId != mediaId) return false
    val uri = item.localConfiguration?.uri ?: return false
    val path = uri.path ?: return false
    if (!uri.toString().startsWith("http") || !path.contains("/Audio/") || !path.endsWith("/universal")) return false
    if (!tried.add(mediaId)) return false
    val original = uri.buildUpon().path(path.removeSuffix("/universal") + "/stream").clearQuery().apply {
        appendQueryParameter("static", "true")
        uri.getQueryParameter("deviceId")?.let { appendQueryParameter("deviceId", it) }
        uri.getQueryParameter("api_key")?.let { appendQueryParameter("api_key", it) }
    }.build()
    val fixed: MediaItem = item.buildUpon().setUri(original).setMimeType(null).build()
    player.replaceMediaItem(index, fixed)
    _state.update { it.copy(error = null, isBuffering = true) }
    resolveAndPlayQueueItem(index)
    return true
}
