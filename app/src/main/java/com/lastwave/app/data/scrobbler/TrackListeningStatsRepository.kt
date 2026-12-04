package com.lastwave.app.data.scrobbler

import com.lastwave.app.data.local.db.listeningTrackKey
import com.lastwave.app.data.repository.LocalStatsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.putJsonArray
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class TrackListeningStats(
    val plays: Long = 0,
    val lastPlayedMs: Long? = null,
    val globalPlays: Long = 0,
    val listeners: Long = 0,
)

/** Details work for device and ListenBrainz accounts without a Last.fm API key. */
@Singleton
class TrackListeningStatsRepository @Inject constructor(
    private val local: LocalStatsRepository,
    private val preferences: ExtraScrobblerPreferences,
    private val extraStats: ExtraStatsRepository,
    private val brainz: ListenBrainzClient,
) {
    suspend fun load(title: String, artist: String): TrackListeningStats = coroutineScope {
        val key = listeningTrackKey(title, artist)
        val snapshot = local.load()
        val saved = snapshot.topTracks.firstOrNull { listeningTrackKey(it.name, it.artist) == key }
        val account = preferences.account(ExtraService.LISTENBRAINZ).first()
        val remote = async {
            try {
                if (account.connected) extraStats.fetch(ExtraService.LISTENBRAINZ, account).getOrNull() else null
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                null
            }
        }
        val popularity = async {
            try {
                popularity(title, artist, account)
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                null
            }
        }
        val data = remote.await()
        val remoteTrack = data?.topTracks?.firstOrNull { listeningTrackKey(it.name, it.artist) == key }
        val recentMatches = data?.recent.orEmpty().filter { listeningTrackKey(it.name, it.artist) == key }
        val lastRemote = recentMatches.maxOfOrNull { it.timestampMillis ?: 0L }
        val global = popularity.await()
        TrackListeningStats(
            plays = maxOf(saved?.playCount?.toLong() ?: 0L, remoteTrack?.playCount?.toLong() ?: 0L, recentMatches.size.toLong()),
            lastPlayedMs = maxOf(saved?.timestampMillis ?: 0L, lastRemote ?: 0L).takeIf { it > 0L },
            globalPlays = global?.number("total_listen_count") ?: 0L,
            listeners = global?.number("total_user_count") ?: 0L,
        )
    }

    private suspend fun popularity(title: String, artist: String, account: ScrobblerAccount): JsonObject? {
        val (cleanTitle, cleanArtist) = com.lastwave.app.util.cleanScrobbleMetadata(title, artist)
        val base = normalizeServer(account.server, ListenBrainzClient.DEFAULT_SERVER).toHttpUrl()
        val lookup = if (account.connected) {
            val url = base.newBuilder().addPathSegments("1/metadata/lookup/")
                .addQueryParameter("recording_name", cleanTitle)
                .addQueryParameter("artist_name", cleanArtist).build()
            brainz.call(Request.Builder().url(url).header("Authorization", "Token ${account.credential}").build())?.body
        } else null
        val mbid = lookup?.text("recording_mbid") ?: run {
            val queryTitle = cleanTitle.replace("\"", "")
            val queryArtist = cleanArtist.replace("\"", "")
            val url = "https://musicbrainz.org/ws/2/recording/".toHttpUrl().newBuilder()
                .addQueryParameter("query", "recording:\"$queryTitle\" AND artist:\"$queryArtist\"")
                .addQueryParameter("fmt", "json").addQueryParameter("limit", "3").build()
            val results = brainz.call(Request.Builder().url(url).build())?.body?.get("recordings") as? JsonArray
            results?.filterIsInstance<JsonObject>()?.firstOrNull { result ->
                val credits = result["artist-credit"] as? JsonArray
                val credit = credits?.firstOrNull() as? JsonObject
                val resultArtist = credit?.text("name") ?: (credit?.get("artist") as? JsonObject)?.text("name")
                listeningTrackKey(result.text("title").orEmpty(), resultArtist.orEmpty()) == listeningTrackKey(cleanTitle, cleanArtist)
            }?.text("id")
        } ?: return null
        val body = buildJsonObject { putJsonArray("recording_mbids") { add(JsonPrimitive(mbid)) } }
        val request = Request.Builder().url(base.newBuilder().addPathSegments("1/popularity/recording").build())
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        return (brainz.call(request)?.element as? JsonArray)?.firstOrNull() as? JsonObject
    }
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.number(key: String): Long? = text(key)?.toLongOrNull()
