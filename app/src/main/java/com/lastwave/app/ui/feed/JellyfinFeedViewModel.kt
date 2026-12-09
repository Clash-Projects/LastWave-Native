package com.lastwave.app.ui.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.jellyfin.JellyfinRepository
import com.lastwave.app.data.jellyfin.JellyfinSession
import com.lastwave.app.data.jellyfin.JfItem
import com.lastwave.app.playback.PlayableTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class JellyfinFeedState(
    val sessionLoaded: Boolean = false,
    val session: JellyfinSession? = null,
    val recentlyAdded: List<JfItem> = emptyList(),
    val randomPicks: List<JfItem> = emptyList(),
    val shelves: List<FeedShelf> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val online: Boolean = true,
    /** Downloaded albums and playlists, offered when there's no connection. */
    val offlineItems: List<JfItem> = emptyList(),
    /** Shelves built only from downloads and your history, for when there's no connection. */
    val offlineShelves: List<FeedShelf> = emptyList(),
    /** Albums/playlists you play most (at least twice), and the ones you played last. */
    val mostPlayed: List<JfItem> = emptyList(),
    val recentlyPlayed: List<JfItem> = emptyList(),
)

/** Shelves for the Feed tab, all read from the Jellyfin server. */
@HiltViewModel
class JellyfinFeedViewModel @Inject constructor(
    private val repository: JellyfinRepository,
    private val shelfBuilder: JellyFeedShelves,
    private val connectivity: com.lastwave.app.data.jellyfin.JellyConnectivity,
    private val downloads: com.lastwave.app.data.jellyfin.download.JellyDownloads,
    private val recents: com.lastwave.app.data.jellyfin.JellyRecents,
    private val taste: TasteShelves,
    private val offlineShelfBuilder: OfflineShelves,
    private val librarySnapshot: com.lastwave.app.data.jellyfin.LibrarySnapshot,
) : ViewModel() {

    private val _state = MutableStateFlow(JellyfinFeedState())
    val state: StateFlow<JellyfinFeedState> = _state.asStateFlow()

    private var refreshJob: Job? = null
    private var shelvesJob: Job? = null

    private fun addShelves(new: List<FeedShelf>) {
        if (new.isEmpty()) return
        _state.update { s ->
            val keys = new.map { it.key }.toSet()
            s.copy(shelves = (s.shelves.filter { it.key !in keys } + new).sortedBy { it.order })
        }
    }

    /** Personalised shelves load after the basics, each appearing as soon as it's ready. */
    private fun loadShelves() {
        shelvesJob?.cancel()
        shelvesJob = viewModelScope.launch {
            _state.update { it.copy(shelves = emptyList()) }
            coroutineScope {
                if (!taste.ready) launch { runCatching { shelfBuilder.because() }.onSuccess(::addShelves) }
                if (taste.ready) {
                    launch { runCatching { taste.forNow() }.getOrNull()?.let { addShelves(listOf(it)) } }
                    launch { runCatching { taste.somethingNew() }.getOrNull()?.let { addShelves(listOf(it)) } }
                    launch { runCatching { taste.topArtists() }.getOrNull()?.let { addShelves(listOf(it)) } }
                    launch { runCatching { taste.rediscover() }.getOrNull()?.let { addShelves(listOf(it)) } }
                    launch { runCatching { taste.becauseYouPlayed() }.onSuccess(::addShelves) }
                }
                launch {
                    val genres = runCatching { shelfBuilder.genres() }.getOrNull().orEmpty()
                    if (genres.isEmpty()) return@launch
                    if (!taste.ready) launch { runCatching { shelfBuilder.timeOfDay(genres) }.getOrNull()?.let { addShelves(listOf(it)) } }
                    launch { addShelves(shelfBuilder.moods(genres)) }
                }
            }
        }
    }

    init {
        viewModelScope.launch {
            recents.entries.collect { list ->
                fun item(e: com.lastwave.app.data.jellyfin.RecentCollection) = JfItem(
                    id = e.id, name = e.name, albumArtist = e.subtitle,
                    type = if (e.type == com.lastwave.app.data.jellyfin.download.COLLECTION_PLAYLIST) "Playlist" else "MusicAlbum",
                    // Any tag makes the cover URL build; the server ignores its value.
                    imageTags = mapOf("Primary" to "recent"),
                )
                _state.update { s ->
                    s.copy(
                        mostPlayed = list.filter { it.count >= 2 }.sortedByDescending { it.count }.take(2).map(::item),
                        recentlyPlayed = list.sortedByDescending { it.last }.map(::item),
                    )
                }
            }
        }
        viewModelScope.launch {
            connectivity.online.collect { on ->
                _state.update { it.copy(online = on) }
                val s = _state.value
                if (on && s.session != null && s.recentlyAdded.isEmpty() && !s.loading) refresh()
                if (on && s.session != null) launch { runCatching { librarySnapshot.syncIfDue() } }
            }
        }
        viewModelScope.launch {
            downloads.collections.collect { list ->
                // Downloaded playlists with no picture of their own get a collage of their album covers.
                list.filter { it.type == com.lastwave.app.data.jellyfin.download.COLLECTION_PLAYLIST }
                    .forEach { runCatching { downloads.ensureCollectionCover(it.id) } }
                _state.update { s ->
                    s.copy(offlineItems = list.map { JfItem(
                        id = it.id, name = it.name, albumArtist = it.subtitle,
                        type = if (it.type == com.lastwave.app.data.jellyfin.download.COLLECTION_PLAYLIST) "Playlist" else "MusicAlbum",
                    ) })
                }
                runCatching { offlineShelfBuilder.build() }.onSuccess { shelves -> _state.update { it.copy(offlineShelves = shelves) } }
            }
        }
        viewModelScope.launch {
            repository.session.distinctUntilChanged().collect { session ->
                _state.update { it.copy(sessionLoaded = true, session = session) }
                if (session != null) refresh()
                if (session != null) launch { runCatching { librarySnapshot.syncIfDue() } }
            }
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        _state.update { it.copy(loading = true, error = null) }
        refreshJob = viewModelScope.launch {
            try {
                coroutineScope {
                    val recent = async { repository.recentlyAddedAlbums(20).items }
                    val random = async { repository.randomAlbums(20).items }
                    val r = recent.await()
                    val q = random.await()
                    _state.update { it.copy(recentlyAdded = r, randomPicks = q, loading = false) }
                    loadShelves()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "Couldn't load your feed") }
            }
        }
    }

    suspend fun likedTracks(): List<PlayableTrack> = repository.favoriteTracks()

    suspend fun randomTracks(): List<PlayableTrack> = repository.randomTracks(100)

    fun coverUrl(session: JellyfinSession, item: JfItem, size: Int = 400): String? =
        repository.coverUrl(session, item, size)
}
