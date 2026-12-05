package com.lastwave.app.data.scrobbler

import com.lastwave.app.data.local.db.listeningTrackKey
import com.lastwave.app.data.music.TextMatch
import com.lastwave.app.data.repository.HomeTrack
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.util.ArtistHelper
import com.lastwave.app.util.cleanScrobbleMetadata
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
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

/** Details work for device and ListenBrainz/Libre.fm accounts without a Last.fm API key. */
@Singleton
class TrackListeningStatsRepository @Inject constructor(
    private val local: LocalStatsRepository,
    private val preferences: ExtraScrobblerPreferences,
    private val extraStats: ExtraStatsRepository,
    private val brainz: ListenBrainzClient,
) {
    private fun primaryKey(title: String, artist: String): String {
        val (cleanTitle, cleanArtist) = cleanScrobbleMetadata(title, artist)
        val primary = ArtistHelper.primaryArtist(cleanArtist).ifBlank { cleanArtist }
        val baseTitle = TextMatch.normalize(TextMatch.baseTitle(cleanTitle))
        return "$baseTitle|${TextMatch.normalize(primary)}"
    }

    private fun trackMatches(candidateTitle: String, candidateArtist: String, exactKey: String, looseKey: String): Boolean {
        if (listeningTrackKey(candidateTitle, candidateArtist) == exactKey) return true
        return looseKey.isNotBlank() && primaryKey(candidateTitle, candidateArtist) == looseKey
    }

    private fun aggregateTrackMatch(
        topTracks: List<HomeTrack>,
        recent: List<HomeTrack>,
        exactKey: String,
        looseKey: String,
    ): Pair<Long, Long?> {
        val topMatch = topTracks.firstOrNull { trackMatches(it.name, it.artist, exactKey, looseKey) }
        val recentMatches = recent.filter { trackMatches(it.name, it.artist, exactKey, looseKey) }
        val lastMs = maxOf(
            topMatch?.timestampMillis ?: 0L,
            recentMatches.maxOfOrNull { it.timestampMillis ?: 0L } ?: 0L,
        ).takeIf { it > 0L }
        val plays = maxOf(topMatch?.playCount?.toLong() ?: 0L, recentMatches.size.toLong())
        return plays to lastMs
    }

    /** Fast local + in-memory scrobbler cache lookup (<5ms) so Details opens with personal counts immediately. */
    suspend fun loadFastPersonal(title: String, artist: String): Pair<Long, Long?> = coroutineScope {
        val exactKey = listeningTrackKey(title, artist)
        val looseKey = primaryKey(title, artist)
        val (localPlays, localLastMs) = runCatching { local.loadTrackStats(title, artist) }.getOrDefault(0 to null)
        val brainzAccount = runCatching { preferences.account(ExtraService.LISTENBRAINZ).first() }.getOrDefault(ScrobblerAccount())
        val libreAccount = runCatching { preferences.account(ExtraService.LIBREFM).first() }.getOrNull()
        val cachedBrainz = extraStats.cachedStats(ExtraService.LISTENBRAINZ, brainzAccount)
        val cachedLibre = if (libreAccount?.connected == true) extraStats.cachedStats(ExtraService.LIBREFM, libreAccount) else null
        val (bPlays, bLastMs) = cachedBrainz?.let { aggregateTrackMatch(it.topTracks, it.recent, exactKey, looseKey) } ?: (0L to null)
        val (lPlays, lLastMs) = cachedLibre?.let { aggregateTrackMatch(it.topTracks, it.recent, exactKey, looseKey) } ?: (0L to null)
        maxOf(localPlays.toLong(), bPlays, lPlays) to maxOf(localLastMs ?: 0L, bLastMs ?: 0L, lLastMs ?: 0L).takeIf { it > 0L }
    }

    /** Remote ListenBrainz/Libre.fm personal counts without waiting for MusicBrainz popularity. */
    suspend fun loadPersonalRemote(title: String, artist: String): Pair<Long, Long?> = coroutineScope {
        val exactKey = listeningTrackKey(title, artist)
        val looseKey = primaryKey(title, artist)
        val brainzAccount = runCatching { preferences.account(ExtraService.LISTENBRAINZ).first() }.getOrDefault(ScrobblerAccount())
        val libreAccount = runCatching { preferences.account(ExtraService.LIBREFM).first() }.getOrNull()
        val brainzRemote = async {
            withTimeoutOrNull(4_000L) {
                try {
                    if (brainzAccount.connected) extraStats.fetch(ExtraService.LISTENBRAINZ, brainzAccount).getOrNull() else null
                } catch (_: Exception) {
                    currentCoroutineContext().ensureActive()
                    null
                }
            }
        }
        val libreRemote = async {
            withTimeoutOrNull(4_000L) {
                try {
                    if (libreAccount?.connected == true) extraStats.fetch(ExtraService.LIBREFM, libreAccount).getOrNull() else null
                } catch (_: Exception) {
                    currentCoroutineContext().ensureActive()
                    null
                }
            }
        }
        val (bPlays, bLastMs) = brainzRemote.await()?.let { aggregateTrackMatch(it.topTracks, it.recent, exactKey, looseKey) } ?: (0L to null)
        val (lPlays, lLastMs) = libreRemote.await()?.let { aggregateTrackMatch(it.topTracks, it.recent, exactKey, looseKey) } ?: (0L to null)
        maxOf(bPlays, lPlays) to maxOf(bLastMs ?: 0L, lLastMs ?: 0L).takeIf { it > 0L }
    }

    /** Public ListenBrainz/MusicBrainz global popularity with tight timeout so UI never stalls. */
    suspend fun loadGlobalPopularity(title: String, artist: String): Pair<Long, Long> {
        val brainzAccount = runCatching { preferences.account(ExtraService.LISTENBRAINZ).first() }.getOrDefault(ScrobblerAccount())
        val global = withTimeoutOrNull(4_000L) {
            try {
                popularity(title, artist, brainzAccount)
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                null
            }
        }
        return (global?.number("total_listen_count") ?: 0L) to (global?.number("total_user_count") ?: 0L)
    }

    suspend fun load(title: String, artist: String): TrackListeningStats = coroutineScope {
        val exactKey = listeningTrackKey(title, artist)
        val looseKey = primaryKey(title, artist)
        val localDeferred = async { runCatching { local.load() }.getOrNull() }
        val brainzAccount = runCatching { preferences.account(ExtraService.LISTENBRAINZ).first() }.getOrDefault(ScrobblerAccount())
        val libreAccount = runCatching { preferences.account(ExtraService.LIBREFM).first() }.getOrNull()

        val brainzRemote = async {
            try {
                if (brainzAccount.connected) extraStats.fetch(ExtraService.LISTENBRAINZ, brainzAccount).getOrNull() else null
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                null
            }
        }
        val libreRemote = async {
            try {
                if (libreAccount?.connected == true) extraStats.fetch(ExtraService.LIBREFM, libreAccount).getOrNull() else null
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                null
            }
        }
        val popularity = async {
            withTimeoutOrNull(4_000L) {
                try {
                    popularity(title, artist, brainzAccount)
                } catch (_: Exception) {
                    currentCoroutineContext().ensureActive()
                    null
                }
            }
        }

        val snapshot = localDeferred.await()
        val localTopMatch = snapshot?.topTracks?.firstOrNull { trackMatches(it.name, it.artist, exactKey, looseKey) }
        val localHistoryMatches = snapshot?.history.orEmpty().filter { trackMatches(it.title, it.artist, exactKey, looseKey) }
        val localPlays = maxOf(localTopMatch?.playCount?.toLong() ?: 0L, localHistoryMatches.size.toLong())
        val localLastMs = maxOf(
            localTopMatch?.timestampMillis ?: 0L,
            localHistoryMatches.maxOfOrNull { it.listenedAtMillis } ?: 0L,
        ).takeIf { it > 0L }

        val brainzData = brainzRemote.await()
        val (brainzPlays, brainzLastMs) = if (brainzData != null) {
            aggregateTrackMatch(brainzData.topTracks, brainzData.recent, exactKey, looseKey)
        } else 0L to null

        val libreData = libreRemote.await()
        val (librePlays, libreLastMs) = if (libreData != null) {
            aggregateTrackMatch(libreData.topTracks, libreData.recent, exactKey, looseKey)
        } else 0L to null

        val global = popularity.await()
        TrackListeningStats(
            plays = maxOf(localPlays, brainzPlays, librePlays),
            lastPlayedMs = maxOf(localLastMs ?: 0L, brainzLastMs ?: 0L, libreLastMs ?: 0L).takeIf { it > 0L },
            globalPlays = global?.number("total_listen_count") ?: 0L,
            listeners = global?.number("total_user_count") ?: 0L,
        )
    }

    private suspend fun lookupRecordingMbid(
        base: okhttp3.HttpUrl,
        account: ScrobblerAccount,
        titleQuery: String,
        artistQuery: String,
    ): String? {
        if (titleQuery.isBlank() || artistQuery.isBlank()) return null
        val url = base.newBuilder().addPathSegments("1/metadata/lookup/")
            .addQueryParameter("recording_name", titleQuery)
            .addQueryParameter("artist_name", artistQuery)
            .build()
        val request = Request.Builder().url(url).apply {
            if (account.connected) header("Authorization", "Token ${account.credential}")
        }.build()
        return brainz.call(request)?.body?.text("recording_mbid")?.takeIf(String::isNotBlank)
    }

    private suspend fun popularity(title: String, artist: String, account: ScrobblerAccount): JsonObject? {
        val (cleanTitle, cleanArtist) = cleanScrobbleMetadata(title, artist)
        val primaryArtist = ArtistHelper.primaryArtist(cleanArtist).ifBlank { cleanArtist }
        val baseTitle = TextMatch.baseTitle(cleanTitle).ifBlank { cleanTitle }
        val base = normalizeServer(account.server, ListenBrainzClient.DEFAULT_SERVER).toHttpUrl()

        // ListenBrainz metadata lookup & popularity are public; never skip them when disconnected.
        val mbid = lookupRecordingMbid(base, account, cleanTitle, cleanArtist)
            ?: (if (!primaryArtist.equals(cleanArtist, ignoreCase = true) || !baseTitle.equals(cleanTitle, ignoreCase = true)) {
                lookupRecordingMbid(base, account, baseTitle, primaryArtist)
            } else null)
            ?: run {
                val queryTitle = baseTitle.replace("\"", "")
                val queryArtist = primaryArtist.replace("\"", "")
                if (queryTitle.isBlank() || queryArtist.isBlank()) return@run null
                val url = "https://musicbrainz.org/ws/2/recording/".toHttpUrl().newBuilder()
                    .addQueryParameter("query", "recording:\"$queryTitle\" AND artist:\"$queryArtist\"")
                    .addQueryParameter("fmt", "json").addQueryParameter("limit", "5").build()
                val results = brainz.call(Request.Builder().url(url).build())?.body?.get("recordings") as? JsonArray
                val targetLooseKey = primaryKey(cleanTitle, cleanArtist)
                results?.filterIsInstance<JsonObject>()?.firstOrNull { result ->
                    val recTitle = result.text("title").orEmpty()
                    val credits = (result["artist-credit"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
                    credits.any { credit ->
                        val resultArtist = credit.text("name") ?: (credit["artist"] as? JsonObject)?.text("name")
                        trackMatches(recTitle, resultArtist.orEmpty(), listeningTrackKey(cleanTitle, cleanArtist), targetLooseKey)
                    }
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
