package com.lastwave.app.playback.auto

import android.os.SystemClock
import com.lastwave.app.data.feed.FeedData
import com.lastwave.app.data.feed.FeedRepository
import com.lastwave.app.data.generate.GenerateRepository
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import dagger.Lazy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** The phone's Home shelves, cut down to what a driver can use. */
class AndroidAutoHome @Inject constructor(
    private val feed: Lazy<FeedRepository>,
    private val innerTube: Lazy<InnerTubeMusicApi>,
    private val auth: Lazy<YtMusicAuthManager>,
    private val session: Lazy<SessionPreferences>,
    private val generate: Lazy<GenerateRepository>,
) {
    private val cache = AutoBrowseCache<List<HomeShelf>>(1, CACHE_MS, SystemClock::elapsedRealtime)

    /**
     * What the phone saved is shown at once while it is recent. Older than that it is fetched
     * again, and without internet the old copy still beats an empty tab.
     */
    suspend fun shelves(): List<HomeShelf> {
        cache.get(KEY)?.let { return it }
        val saved = quietly {
            val connection = auth.get().awaitLoadedConnection()
            val username = session.get().session.first { it.isLoaded }.username.takeIf(String::isNotBlank)
            feed.get().getCachedFeed(username, connection)
        }
        val recent = saved != null && System.currentTimeMillis() - saved.lastUpdatedMillis < FRESH_MS
        val fetched = if (recent) null else quietly {
            withTimeoutOrNull(FETCH_MS) { innerTube.get().fetchHomePage().shelves }
        }
        val blocked = quietly { generate.get().recommendationExclusionKeys() }.orEmpty()
        val shelves = forCar(fetched.orEmpty().ifEmpty { saved?.let(::savedShelves).orEmpty() }, blocked)
        // A failed fetch is not kept, so the tab fills as soon as the connection is back.
        if (shelves.isNotEmpty() && (recent || !fetched.isNullOrEmpty())) cache.put(KEY, shelves)
        return shelves
    }

    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        android.util.Log.w("AndroidAuto", "Home part unavailable", error)
        null
    }

    companion object {
        private const val KEY = "home"
        private const val CACHE_MS = 30 * 60_000L
        private const val FRESH_MS = 6 * 60 * 60_000L
        private const val FETCH_MS = 6_000L
        private const val MAX_SHELVES = 8
        private const val MAX_ITEMS = 12

        internal fun savedShelves(feed: FeedData): List<HomeShelf> = feed.nativeShelves.ifEmpty {
            listOf(
                HomeShelf("Quick picks", items = feed.quickPicks.map { HomeShelfItem.Track(it) }),
                HomeShelf("Fresh finds", items = feed.freshFinds.map { HomeShelfItem.Track(it) }),
                HomeShelf("Charts", items = feed.charts.map { HomeShelfItem.Track(it) }),
                HomeShelf("New releases", items = feed.newReleases.map { HomeShelfItem.Playlist(it) }),
            )
        }

        /** Songs and lists only (podcasts have their own tab), without songs the user blocked. */
        internal fun forCar(shelves: List<HomeShelf>, blocked: Set<String>): List<HomeShelf> = shelves
            .map { shelf ->
                shelf.copy(items = shelf.items.filter { item ->
                    when (item) {
                        is HomeShelfItem.Track -> item.track.videoId.isNotBlank() &&
                            com.lastwave.app.data.generate.GeneratedTrack(item.track.title, item.track.artist).key !in blocked
                        is HomeShelfItem.Playlist -> item.playlist.id.isNotBlank()
                        else -> false
                    }
                }.take(MAX_ITEMS))
            }
            .filter { it.items.isNotEmpty() && it.title.isNotBlank() }
            .distinctBy { it.title }
            .take(MAX_SHELVES)
    }
}
