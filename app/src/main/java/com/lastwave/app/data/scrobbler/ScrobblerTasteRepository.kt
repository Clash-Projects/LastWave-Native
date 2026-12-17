package com.lastwave.app.data.scrobbler

import android.content.Context
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.awaitLoadedSession
import com.lastwave.app.data.repository.HomeRepository
import com.lastwave.app.data.repository.HomeTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ScrobblerTaste(
    val topTracks: List<GeneratedTrack> = emptyList(),
    val recentTracks: List<GeneratedTrack> = emptyList(),
    val topArtists: List<String> = emptyList(),
)

/**
 * What the listener played, according to their Last.fm and ListenBrainz accounts. Only teaches the
 * app their taste; it never suggests songs. The last good answer is kept on the phone, so a service
 * that stops answering does not wipe the taste.
 */
@Singleton
class ScrobblerTasteRepository @Inject constructor(
    private val homeRepository: HomeRepository,
    private val sessionPreferences: SessionPreferences,
    private val extraScrobblerPreferences: ExtraScrobblerPreferences,
    private val extraStatsRepository: ExtraStatsRepository,
    @ApplicationContext context: Context,
) {
    private class Source(
        val account: String,
        val topTracks: suspend () -> List<GeneratedTrack>,
        val recentTracks: suspend () -> List<GeneratedTrack>,
        val topArtists: suspend () -> List<String>,
    )

    private val saved by lazy { context.getSharedPreferences(SCROBBLER_TASTE_PREFS, Context.MODE_PRIVATE) }
    private val json = Json { ignoreUnknownKeys = true }
    private val clearEpoch = java.util.concurrent.atomic.AtomicLong(0L)
    private val writeLock = Any()

    /** Changes when the listener connects, switches or disconnects an account. */
    suspend fun accountKey(): String = sources().joinToString("|") { it.account }

    /** One taste per connected account. */
    suspend fun get(): List<ScrobblerTaste> = coroutineScope {
        val epoch = clearEpoch.get()
        sources().map { async { load(it, epoch) } }.awaitAll()
    }

    /** Wipes saved taste and rejects writes from refreshes that started earlier. */
    fun clear() {
        synchronized(writeLock) {
            clearEpoch.incrementAndGet()
            saved.edit().clear().apply()
        }
    }

    private suspend fun sources(): List<Source> = buildList {
        val user = sessionPreferences.awaitLoadedSession().username
        if (user.isNotBlank() && !user.equals("Guest User", ignoreCase = true)) {
            add(
                Source(
                    account = "lastfm:${user.lowercase()}",
                    topTracks = { homeRepository.fetchTopTracksOverall(LIMIT, user).getOrThrow().toGenerated() },
                    recentTracks = {
                        homeRepository.fetchRecentTracks(limit = LIMIT, username = user).getOrThrow().tracks
                            .map { GeneratedTrack(it.name, it.artist.displayName, it.artworkUrl, album = it.album.displayName.ifBlank { null }) }
                    },
                    topArtists = { homeRepository.fetchTopArtistsForPeriod(username = user).getOrThrow().map { it.name } },
                ),
            )
        }
        val brainz = extraScrobblerPreferences.current(ExtraService.LISTENBRAINZ)
        if (brainz.connected) {
            add(
                Source(
                    account = "listenbrainz:${brainz.server}:${brainz.user.ifBlank { brainz.credential.hashCode().toString() }}",
                    topTracks = { extraStatsRepository.fetchBrainzTopTracks(brainz, count = LIMIT).toGenerated() },
                    recentTracks = { extraStatsRepository.fetchRecent(ExtraService.LISTENBRAINZ, brainz).getOrThrow().tracks.toGenerated() },
                    topArtists = { extraStatsRepository.fetchBrainzTopArtists(brainz).map { it.name } },
                ),
            )
        }
    }

    private suspend fun load(source: Source, epoch: Long): ScrobblerTaste = coroutineScope {
        val old = saved.getString(source.account, null)
            ?.let { runCatching { json.decodeFromString(ScrobblerTaste.serializer(), it) }.getOrNull() }
            ?: ScrobblerTaste()
        val topTracks = async { fetch(source.topTracks).filter { it.name.isNotBlank() && it.artist.isNotBlank() } }
        val recentTracks = async { fetch(source.recentTracks).filter { it.name.isNotBlank() && it.artist.isNotBlank() } }
        val topArtists = async { fetch(source.topArtists).filter(String::isNotBlank) }
        val taste = ScrobblerTaste(
            topTracks = topTracks.await().ifEmpty { old.topTracks },
            recentTracks = recentTracks.await().ifEmpty { old.recentTracks },
            topArtists = topArtists.await().ifEmpty { old.topArtists },
        )
        if (taste != old) {
            synchronized(writeLock) {
                if (epoch == clearEpoch.get()) {
                    saved.edit().putString(source.account, json.encodeToString(ScrobblerTaste.serializer(), taste)).apply()
                }
            }
        }
        taste
    }

    private suspend fun <T> fetch(block: suspend () -> List<T>): List<T> = try {
        withTimeoutOrNull(TIMEOUT_MS) { block() }.orEmpty()
    } catch (_: Exception) {
        currentCoroutineContext().ensureActive()
        emptyList()
    }

    private fun List<HomeTrack>.toGenerated() = take(LIMIT).map {
        GeneratedTrack(it.name, it.artist, it.artworkUrl, playcount = it.playCount.toLong(), album = it.album.ifBlank { null })
    }

    companion object {
        const val SCROBBLER_TASTE_PREFS = "scrobbler_taste"
        private const val LIMIT = 50
        private const val TIMEOUT_MS = 5_000L
    }
}
