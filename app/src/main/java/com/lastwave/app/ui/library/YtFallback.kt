package com.lastwave.app.ui.library

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.download.TrackDownloadManager
import com.lastwave.app.data.jellyfin.JellyConnectivity
import com.lastwave.app.data.jellyfin.JellyfinRepository
import com.lastwave.app.data.jellyfin.jellyfinItemIdOrNull
import com.lastwave.app.data.jellyfin.download.JellyDownloads
import com.lastwave.app.data.jellyfin.importer.ImportTrack
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.taste.TasteEngine
import com.lastwave.app.playback.PlayableTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Songs an import couldn't find on your server (kept per playlist as "leftovers") still play: they're matched on YouTube
 * Music, shown at the end of the playlist with a YT badge, and downloaded along with a downloaded playlist (on Wi-Fi). When
 * one later turns up on your server it's added to the playlist, and the YouTube copy is deleted from the phone.
 */
@Singleton
class YtFallback @Inject constructor(
    @ApplicationContext private val context: Context,
    private val innerTube: InnerTubeMusicApi,
    private val repo: JellyfinRepository,
    private val downloads: JellyDownloads,
    private val tdm: TrackDownloadManager,
    private val connectivity: JellyConnectivity,
) {
    class Result(val matched: Int, val yt: List<PlayableTrack>)

    private fun cache() = context.getSharedPreferences("jw_yt_match", Context.MODE_PRIVATE)
    private fun rePrefs() = context.getSharedPreferences("jw_yt_rematch", Context.MODE_PRIVATE)
    private fun key(pid: String, t: ImportTrack) = pid + "|" + TasteEngine.norm(t.title) + "|" + TasteEngine.norm(t.artist)

    private fun unmetered(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
    }.getOrDefault(false)

    private fun build(t: ImportTrack, o: JSONObject) = PlayableTrack(
        title = t.title, artist = t.artist, album = t.album ?: o.optString("al").ifBlank { null },
        artworkUrl = o.optString("a").ifBlank { null }, videoId = o.getString("v"),
        durationMs = o.optLong("d", 0L).takeIf { it > 0 },
    )

    private suspend fun resolve(pid: String, t: ImportTrack, online: Boolean): PlayableTrack? {
        val k = key(pid, t)
        cache().getString(k, null)?.let { s -> runCatching { return build(t, JSONObject(s)) } }
        if (!online) return null
        // The strict matcher rejects anything that isn't clearly the same take; for a fallback a close hit beats a missing song,
        // so when it finds nothing the broader ranked search is used instead.
        val m = runCatching { innerTube.findBestMatchOrNull(t.title, t.artist, prefetchStreams = false) }.getOrNull()
            ?: runCatching { innerTube.findDownloadCandidates(t.title, t.artist, limit = 3).firstOrNull { it.videoId.isNotBlank() } }.getOrNull()
            ?: return null
        val o = JSONObject().put("v", m.videoId).put("a", m.artworkUrl ?: "https://i.ytimg.com/vi/${m.videoId}/hqdefault.jpg").put("al", m.album ?: "").put("d", (m.durationSeconds ?: 0) * 1000L)
        cache().edit().putString(k, o.toString()).apply()
        return build(t, o)
    }

    private suspend fun dropDownload(t: ImportTrack) {
        runCatching {
            val dao = tdm.downloadedTrackDao
            val e = dao.findByTrackKey(tdm.makeDownloadKey(t.title, t.artist)) ?: dao.findByTitleAndArtist(t.title.trim(), t.artist.trim())
            if (e != null) tdm.deleteDownloadedTrack(e)
        }
    }

    /** Saves one YouTube song to the phone now (the long-press "Download to phone"), whatever the network. */
    /** Adds one YouTube song to a playlist that is downloaded, so it's saved with it. False when the playlist isn't downloaded. */
    suspend fun addToDownload(pid: String, t: PlayableTrack): Boolean {
        if (downloads.collection(pid) == null) return false
        downloads.addYt(pid, listOf(t))
        return true
    }

    /** What's already matched for this playlist's leftovers (no network), so they can show up with the first screen. */
    fun cached(pid: String): List<PlayableTrack> = ImportLeftovers.load(context, pid).mapNotNull { t ->
        cache().getString(key(pid, t), null)?.let { s -> runCatching { build(t, JSONObject(s)) }.getOrNull() }
    }

    fun saveToPhone(t: PlayableTrack): Boolean {
        if (t.videoId.isNullOrBlank()) return false
        tdm.downloadTrack(t.title, t.artist, t.album, t.artworkUrl, videoId = t.videoId, durationMs = t.durationMs)
        return true
    }

    /**
     * For one playlist: checks the leftovers against your server again (at most every 12 hours) and swaps any that now
     * exist, then returns the rest as YouTube tracks (downloading them when the playlist is downloaded).
     */
    suspend fun process(pid: String): Result = withContext(Dispatchers.IO) {
        var left = ImportLeftovers.load(context, pid)
        if (left.isEmpty()) return@withContext Result(0, emptyList())
        val online = connectivity.online.value
        var matched = 0
        if (online && System.currentTimeMillis() - rePrefs().getLong(pid, 0L) > 6 * 3_600_000L) {
            // Only counts as a check when the server actually answered, so a server that was down doesn't hold off the next one.
            var answered = false
            for (t in left.take(60)) {
                val found = runCatching { repo.findSong(t.title, t.artist) }
                if (found.isFailure) { if (!answered) break else continue }
                answered = true
                val id = found.getOrNull()?.jellyfinItemIdOrNull() ?: continue
                if (runCatching { repo.addToPlaylist(pid, listOf(id)) }.isSuccess) {
                    ImportLeftovers.remove(context, pid, t); dropDownload(t); runCatching { downloads.dropYt(pid, t.title, t.artist) }; matched++
                }
            }
            if (answered) rePrefs().edit().putLong(pid, System.currentTimeMillis()).apply()
            left = ImportLeftovers.load(context, pid)
        }
        val gate = Semaphore(4)
        val yt = coroutineScope { left.take(80).map { t -> async { gate.withPermit { resolve(pid, t, online) } } }.awaitAll().filterNotNull() }
        if (yt.isNotEmpty() && runCatching { downloads.collection(pid) != null }.getOrDefault(false)) runCatching { downloads.addYt(pid, yt) }
        Result(matched, yt)
    }
}

/** Small YouTube Music mark for the corner of a cover: a red dot with a play triangle. */
@Composable
fun YtBadge(modifier: Modifier = Modifier) {
    Box(
        modifier.size(18.dp).clip(CircleShape).background(Color(0xFFFF0033)).border(1.5.dp, MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Filled.PlayArrow, contentDescription = "YouTube Music", tint = Color.White, modifier = Modifier.size(12.dp)) }
}
