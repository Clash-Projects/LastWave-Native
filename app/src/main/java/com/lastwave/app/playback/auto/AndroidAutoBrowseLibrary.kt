package com.lastwave.app.playback.auto

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.support.v4.media.MediaBrowserCompat.MediaItem
import com.lastwave.app.R
import com.lastwave.app.data.local.db.DownloadedTrackDao
import com.lastwave.app.data.local.db.DownloadedTrackEntity
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.data.playlist.LOCAL_SONGS_MODE
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.playlist.isYouTubeOnly
import com.lastwave.app.data.podcast.PodcastProgress
import com.lastwave.app.data.podcast.PodcastRepository
import com.lastwave.app.data.podcast.toPlayableTrack as episodeTrack
import com.lastwave.app.data.search.SearchRepository
import com.lastwave.app.data.search.SearchResultItem
import com.lastwave.app.data.search.SearchTab
import com.lastwave.app.data.ytmusic.YtMusicLibraryManager
import com.lastwave.app.playback.MediaType
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.auto.AndroidAutoItems.RowAction
import com.lastwave.app.playback.auto.AndroidAutoItems.Style
import com.lastwave.app.playback.auto.AutoBrowseContract.PlayRequest
import com.lastwave.app.playback.toPlayableTrack
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/** The projection-only tree. Constructing it starts no collectors, timers or network work. */
@Singleton
class AndroidAutoBrowseLibrary @Inject constructor(
    @ApplicationContext private val context: Context,
    private val home: AndroidAutoHome,
    private val playlists: Lazy<PlaylistRepository>,
    private val youtubeLibrary: Lazy<YtMusicLibraryManager>,
    private val downloads: Lazy<DownloadedTrackDao>,
    private val playStats: Lazy<SongPlayStatsDao>,
    private val podcasts: Lazy<PodcastRepository>,
    private val searchRepository: Lazy<SearchRepository>,
    private val innerTube: Lazy<InnerTubeMusicApi>,
) {
    /** A list of songs that can be opened, played or shuffled. */
    private class Collection(
        val title: String,
        val tracks: List<PlayableTrack>,
        /** Similar songs follow when the list ends, as on the phone. */
        val radio: Boolean = false,
    )

    /** Rows made only when the car asks for them: a library can hold thousands. */
    private class Rows(val size: Int, val buttons: Int = 0, val at: (Int) -> MediaItem)

    private val items = AndroidAutoItems(context)
    private val pages = AutoBrowseCache<List<MediaItem>>(20, 30_000L, SystemClock::elapsedRealtime)
    private val remote = AutoBrowseCache<Collection>(12, 30 * 60_000L, SystemClock::elapsedRealtime)
    private val nextSearch = AtomicLong()

    /** The list the current song was started from, so the car can mark its row. */
    @Volatile private var playingSource: String? = null

    fun invalidate() = pages.clear()

    fun playingItemId(track: PlayableTrack?): String? {
        val source = playingSource ?: return null
        return track?.let { AutoBrowseContract.trackId(source, it) }
    }

    fun rowActions(limit: Int) = items.rowActions(limit)

    /** [page] is null for a car that takes a whole list; it then gets the rest through "More". */
    suspend fun loadChildren(
        parentId: String,
        state: MusicPlayerState,
        page: Int? = null,
        pageSize: Int = AutoBrowseContract.CHUNK_SIZE,
        rootLimit: Int = AutoBrowseContract.ROOT_LIMIT,
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        if (parentId == ROOT_ID) {
            val tabs = tabs(rootLimit)
            return@withContext AutoBrowseContract.pageRange(tabs.size, page ?: 0, pageSize).map(tabs::get)
        }
        if (parentId == RECENT_ID) return@withContext if ((page ?: 0) == 0) resumeItem(state) else emptyList()
        val cacheKey = "$parentId|$page|$pageSize"
        pages.get(cacheKey)?.let { return@withContext it }
        val (listId, offset) = AutoBrowseContract.openedList(parentId)
        val rows = rows(listId)
        val range = if (page != null) AutoBrowseContract.pageRange(rows.size, page, pageSize)
        else AutoBrowseContract.chunkRange(rows.size, offset)
        val loaded = buildList {
            range.forEach { add(rows.at(it)) }
            val next = range.last + 1
            if (page == null && !range.isEmpty() && next < rows.size) {
                add(items.folder(
                    AutoBrowseContract.moreId(listId, next), "More", "From ${next - rows.buttons + 1} of ${rows.size - rows.buttons}",
                    icon = R.drawable.ic_auto_more, style = Style.ICON_LIST,
                ))
            }
        }
        if (loaded.isNotEmpty()) pages.put(cacheKey, loaded)
        loaded
    }

    private suspend fun rows(id: String): Rows = when (id) {
        HOME_ID -> fixed(homeItems())
        LIBRARY_ID -> fixed(libraryItems())
        PLAYLISTS_ID -> mergedPlaylists().filterNot { it.mode == LOCAL_SONGS_MODE }.let { all ->
            Rows(all.size) { playlistItem(all[it]) }
        }
        ALBUMS_ID -> songs().filter { !it.album.isNullOrBlank() }.distinctBy(::albumKey)
            .sortedBy { it.album.orEmpty().lowercase() }.let { all ->
                Rows(all.size) {
                    val track = all[it]
                    items.folder("$ALBUM${albumKey(track)}", track.album.orEmpty(), track.artist, track.artworkUrl, R.drawable.ic_auto_album)
                }
            }
        ARTISTS_ID -> songs().groupBy { it.artist.trim().lowercase() }.filterKeys(String::isNotEmpty).toSortedMap().values.toList().let { all ->
            Rows(all.size) {
                val songs = all[it]
                val artist = songs.first().artist.trim()
                items.folder(
                    "$ARTIST${AutoBrowseContract.key(artist.lowercase())}", artist, AutoBrowseContract.songCount(songs.size),
                    songs.firstNotNullOfOrNull { song -> song.artworkUrl }, R.drawable.ic_auto_artist,
                )
            }
        }
        PODCASTS_ID -> fixed(podcastItems())
        else -> collectionRows(id)
    }

    private fun fixed(items: List<MediaItem>) = Rows(items.size) { items[it] }

    private suspend fun collectionRows(id: String): Rows {
        val collection = collection(id) ?: return fixed(emptyList())
        val tracks = collection.tracks
        val downloaded = downloadedSongs()
        val heard = if (id.startsWith(SHOW)) progress(id) else emptyMap()
        // Episodes are picked one by one; shuffling them makes no sense.
        val actions = if (tracks.size < 2 || id.startsWith(SHOW)) emptyList() else listOf(
            items.action(AutoBrowseContract.playAllId(id), "Play all", R.drawable.ic_widget_play),
            items.action(AutoBrowseContract.shuffleId(id), "Shuffle", R.drawable.ic_widget_shuffle),
        )
        return Rows(actions.size + tracks.size, actions.size) { index ->
            actions.getOrNull(index) ?: tracks[index - actions.size].let { track ->
                items.track(
                    AutoBrowseContract.trackId(id, track), track,
                    downloaded = AutoBrowseContract.songKey(track.title, track.artist) in downloaded,
                    heard = heard[track.videoId]?.fraction?.toDouble(),
                )
            }
        }
    }

    private suspend fun tabs(limit: Int): List<MediaItem> =
        AutoBrowseContract.rootTabs(podcasts.get().isEnabledNow(), limit).map { id ->
            when (id) {
                HOME_ID -> items.folder(id, "Home", icon = R.drawable.ic_auto_home, songs = Style.GRID)
                LIBRARY_ID -> items.folder(id, "Library", icon = R.drawable.ic_auto_library, folders = Style.ICON_GRID)
                HISTORY_ID -> items.folder(id, "Recent", icon = R.drawable.ic_auto_history)
                PODCASTS_ID -> items.folder(id, "Podcasts", icon = R.drawable.ic_auto_podcast)
                else -> items.folder(id, "Downloads", icon = R.drawable.ic_auto_download)
            }
        }

    /** The one song the car offers to resume when it connects. */
    private suspend fun resumeItem(state: MusicPlayerState): List<MediaItem> {
        val current = state.current
        if (current != null) {
            return listOf(items.track("$QUEUE${state.currentIndex}:${AutoBrowseContract.identity(current)}", current))
        }
        val last = collection(HISTORY_ID)?.tracks?.firstOrNull() ?: return emptyList()
        return listOf(items.track(AutoBrowseContract.trackId(HISTORY_ID, last), last))
    }

    private suspend fun homeItems(): List<MediaItem> = coroutineScope {
        val shelves = async { home.shelves() }
        buildList {
            val lists = mergedPlaylists().filterNot { it.mode == LOCAL_SONGS_MODE }
            val liked = lists.firstOrNull { it.mode == LIKED_SONGS_MODE && it.tracks.isNotEmpty() }
            val pinned = lists.filter { it.isPinned && it.id != liked?.id }
            (listOfNotNull(liked) + pinned.ifEmpty { lists.filter { it.id != liked?.id } }).take(SPEED_DIAL_SIZE).forEach {
                add(playlistItem(it, group = "Speed dial", style = Style.GRID))
            }
            shelves.await().forEach { shelf -> addAll(shelfItems(shelf)) }
            val offline = downloadTracks().take(HOME_DOWNLOADS)
            offline.forEach { track ->
                add(items.track(AutoBrowseContract.trackId(DOWNLOADS_ID, track), track, "Downloaded", Style.GRID, downloaded = true))
            }
        }
    }

    private fun shelfItems(shelf: HomeShelf): List<MediaItem> = shelf.items.mapNotNull { item ->
        when (item) {
            is HomeShelfItem.Track -> item.track.toPlayableTrack().let { track ->
                items.track(AutoBrowseContract.trackId(shelfId(shelf), track), track, shelf.title, Style.GRID)
            }
            is HomeShelfItem.Playlist -> items.folder(
                "$YOUTUBE${Uri.encode(item.playlist.id)}", item.playlist.title,
                item.playlist.author ?: item.playlist.trackCountText.orEmpty(), item.playlist.artworkUrl,
                group = shelf.title, style = Style.GRID,
            )
            else -> null
        }
    }

    private suspend fun libraryItems(): List<MediaItem> {
        val saved = playlists.get().getAll()
        val liked = saved.firstOrNull { it.mode == LIKED_SONGS_MODE }
        val local = saved.firstOrNull { it.mode == LOCAL_SONGS_MODE }
        fun shelf(id: String, title: String, icon: Int, subtitle: String = "") =
            items.folder(id, title, subtitle, icon = icon, style = Style.ICON_GRID)
        return listOfNotNull(
            liked?.let {
                shelf("$PLAYLIST${it.id}", it.title, R.drawable.ic_wave_widget_favorite_filled, AutoBrowseContract.songCount(it.tracks.size))
            },
            shelf(PLAYLISTS_ID, "Playlists", R.drawable.ic_auto_playlist),
            shelf(DOWNLOADS_ID, "Downloads", R.drawable.ic_auto_download),
            shelf(ALBUMS_ID, "Albums", R.drawable.ic_auto_album),
            shelf(ARTISTS_ID, "Artists", R.drawable.ic_auto_artist),
            shelf(SONGS_ID, "Songs", R.drawable.ic_auto_song),
            local?.takeIf { it.tracks.isNotEmpty() }?.let {
                shelf("$PLAYLIST${it.id}", "On this phone", R.drawable.ic_auto_library, AutoBrowseContract.songCount(it.tracks.size))
            },
        )
    }

    private suspend fun podcastItems(): List<MediaItem> = podcasts.get().home().flatMap { shelf ->
        val shows = shelf.shows.distinctBy { it.showId }.map { show ->
            items.folder(
                "$SHOW${Uri.encode(show.showId)}", show.title, show.publisher.orEmpty(), show.artworkUrl,
                R.drawable.ic_auto_podcast, group = shelf.title, style = Style.GRID,
            )
        }
        val episodes = shelf.episodes.map { it.episodeTrack() }.distinctBy(AutoBrowseContract::identity)
        val source = "$EPISODES${AutoBrowseContract.key(shelf.title)}"
        shows + episodes.map { items.track(AutoBrowseContract.trackId(source, it), it, shelf.title) }
    }

    /** Null when [id] is no list of songs, or it cannot be loaded now. */
    private suspend fun collection(id: String): Collection? {
        remote.get(id)?.let { return it }
        return when {
            id == SONGS_ID -> Collection("Songs", songs().sortedBy { it.title.lowercase() })
            id == DOWNLOADS_ID -> Collection("Downloads", downloadTracks())
            id == HISTORY_ID -> Collection("Recently played", recentTracks(), radio = true)
            id.startsWith(PLAYLIST) -> playlistCollection(id.removePrefix(PLAYLIST).toLongOrNull())
            id.startsWith(ALBUM) -> songs().filter { !it.album.isNullOrBlank() && albumKey(it) == id.removePrefix(ALBUM) }
                .sortedBy { it.trackNumber ?: Int.MAX_VALUE }
                .let { Collection(it.firstOrNull()?.album.orEmpty(), it) }
            id.startsWith(ARTIST) -> songs()
                .filter { AutoBrowseContract.key(it.artist.trim().lowercase()) == id.removePrefix(ARTIST) }
                .let { Collection(it.firstOrNull()?.artist.orEmpty(), it, radio = true) }
            id.startsWith(SHELF) -> home.shelves().firstOrNull { shelfId(it) == id }?.let { shelf ->
                Collection(
                    shelf.title,
                    shelf.items.filterIsInstance<HomeShelfItem.Track>().map { it.track.toPlayableTrack() },
                    radio = true,
                )
            }
            id.startsWith(EPISODES) -> podcasts.get().home()
                .firstOrNull { AutoBrowseContract.key(it.title) == id.removePrefix(EPISODES) }
                ?.let { shelf -> Collection(shelf.title, shelf.episodes.map { it.episodeTrack() }) }
            id.startsWith(SHOW) -> podcasts.get().show(Uri.decode(id.removePrefix(SHOW)))?.let { page ->
                Collection(page.show.title, page.episodes.map { it.episodeTrack() })
            }?.also { remote.put(id, it) }
            id.startsWith(YOUTUBE_ARTIST) -> innerTube.get().fetchArtistPage(Uri.decode(id.removePrefix(YOUTUBE_ARTIST)), "")
                ?.let { Collection(it.name, it.topSongs, radio = true) }?.takeIf { it.tracks.isNotEmpty() }?.also { remote.put(id, it) }
            id.startsWith(YOUTUBE) -> youtubeList(Uri.decode(id.removePrefix(YOUTUBE)))?.also { remote.put(id, it) }
            else -> null
        }
    }

    private suspend fun playlistCollection(id: Long?): Collection? {
        if (id == null) return null
        val local = playlists.get().getById(id)
        // A connected account's list keeps its songs in the library manager, on disk once opened.
        val playlist = local?.takeIf { it.tracks.isNotEmpty() || !it.isYouTubeOnly }
            ?: youtubeLibrary.get().loadDetail(id) ?: local ?: return null
        return Collection(playlist.title, playlist.tracks.map { it.toPlayableTrack() })
    }

    private suspend fun youtubeList(id: String): Collection? {
        if (id.startsWith("MPRE")) {
            innerTube.get().fetchAlbumPage(id)?.takeIf { it.tracks.isNotEmpty() }?.let { return Collection(it.title, it.tracks) }
        }
        val list = innerTube.get().fetchPlaylist(id, maxTracks = MAX_REMOTE_TRACKS) ?: return null
        return Collection(list.title, list.tracks.map { it.toPlayableTrack() }).takeIf { it.tracks.isNotEmpty() }
    }

    suspend fun search(query: String, extras: Bundle? = null): List<MediaItem> = withContext(Dispatchers.IO) {
        val clean = AutoVoiceRequest.from(query, extras).query
        if (clean.isEmpty()) return@withContext emptyList()
        coroutineScope {
            val local = async { searchTracks(SearchTab.LOCAL, clean) }
            val songs = async { searchTracks(SearchTab.TRACKS, clean) }
            val albums = async { searchItems(SearchTab.ALBUMS, clean) }
            val artists = async { searchItems(SearchTab.ARTISTS, clean) }
            val episodes = async { tryOrNull { podcasts.get().searchEpisodes(clean).map { it.episodeTrack() } }.orEmpty() }
            val saved = async { tryOrNull { mergedPlaylists().filter { it.title.contains(clean, true) } }.orEmpty() }

            val source = "$SEARCH${nextSearch.incrementAndGet().toString(36)}-${AutoBrowseContract.key(clean.lowercase())}"
            val found = (local.await().take(MAX_LOCAL_RESULTS) + songs.await()).distinctBy(AutoBrowseContract::identity).take(MAX_SONG_RESULTS)
            val spoken = episodes.await().distinctBy(AutoBrowseContract::identity).take(MAX_SIDE_RESULTS)
            if (found.isNotEmpty() || spoken.isNotEmpty()) remote.put(source, Collection("Search: $clean", found + spoken, radio = true))
            val downloaded = downloadedSongs()
            buildList {
                saved.await().take(MAX_SIDE_RESULTS).forEach { add(playlistItem(it, group = "Your playlists", style = Style.LIST)) }
                found.forEach { track ->
                    add(items.track(
                        AutoBrowseContract.trackId(source, track), track, "Songs",
                        downloaded = AutoBrowseContract.songKey(track.title, track.artist) in downloaded,
                    ))
                }
                artists.await().take(MAX_SIDE_RESULTS).forEach { artist ->
                    val id = artist.entityId?.takeIf(String::isNotBlank) ?: return@forEach
                    add(items.folder("$YOUTUBE_ARTIST${Uri.encode(id)}", artist.name, "Artist", artist.artworkUrl, R.drawable.ic_auto_artist, "Artists", Style.LIST))
                }
                albums.await().take(MAX_SIDE_RESULTS).forEach { album ->
                    val id = album.entityId?.takeIf(String::isNotBlank) ?: return@forEach
                    add(items.folder("$YOUTUBE${Uri.encode(id)}", album.name, album.artist.orEmpty(), album.artworkUrl, R.drawable.ic_auto_album, "Albums", Style.LIST))
                }
                spoken.forEach { add(items.track(AutoBrowseContract.trackId(source, it), it, "Episodes")) }
            }
        }
    }

    private suspend fun searchItems(tab: SearchTab, query: String): List<SearchResultItem> =
        tryOrNull { searchRepository.get().search(tab, query) }.orEmpty()

    private suspend fun searchTracks(tab: SearchTab, query: String): List<PlayableTrack> =
        searchItems(tab, query).mapNotNull { item ->
            val videoId = item.videoId?.takeIf(String::isNotBlank)
            val file = item.url.takeIf { tab == SearchTab.LOCAL && it.isNotBlank() }
            if (videoId == null && file == null) null else PlayableTrack(
                item.name, item.artist.orEmpty().ifBlank { "Unknown artist" }, item.subtitle, item.artworkUrl,
                videoId = videoId.takeIf { file == null }, playbackUrl = file,
                durationMs = item.durationMs, trackNumber = item.trackNumber,
            )
        }

    /** "Play ... on LastWave". */
    suspend fun playSearch(query: String, extras: Bundle?, player: MusicPlayer): Boolean {
        val request = AutoVoiceRequest.from(query, extras)
        if (request.query.isBlank()) return playAnything(player)
        if (request.wantsDownloads) return play(DOWNLOADS_ID, collection(DOWNLOADS_ID), 0, player)
        val saved = withContext(Dispatchers.IO) { tryOrNull { mergedPlaylists() }.orEmpty() }
        val named = saved.firstOrNull { it.title.equals(request.playlist.ifBlank { request.query }, true) }
            ?: saved.firstOrNull { it.title.equals(request.query, true) }
            ?: if (request.focus == AutoVoiceRequest.Focus.PLAYLIST) saved.firstOrNull { it.title.contains(request.query, true) } else null
        if (named != null) return playMediaId("$PLAYLIST${named.id}", player)
        val listId = withContext(Dispatchers.IO) {
            tryOrNull {
                when (request.focus) {
                    AutoVoiceRequest.Focus.ARTIST -> innerTube.get().searchArtists(request.artist.ifBlank { request.query }, 1)
                        .firstOrNull()?.let { "$YOUTUBE_ARTIST${Uri.encode(it.browseId)}" }
                    AutoVoiceRequest.Focus.ALBUM -> innerTube.get()
                        .searchAlbums("${request.album.ifBlank { request.query }} ${request.artist}".trim(), 1)
                        .firstOrNull()?.let { "$YOUTUBE${Uri.encode(it.browseId)}" }
                    AutoVoiceRequest.Focus.PLAYLIST, AutoVoiceRequest.Focus.GENRE -> innerTube.get().searchPlaylists(request.query, 1)
                        .firstOrNull()?.let { "$YOUTUBE${Uri.encode(it.id)}" }
                    else -> null
                }
            }
        }
        if (listId != null && playMediaId(listId, player)) return true
        val track = withContext(Dispatchers.IO) {
            coroutineScope {
                val local = async { searchTracks(SearchTab.LOCAL, request.query) }
                val online = async { searchTracks(SearchTab.TRACKS, request.query) }
                AutoVoiceRequest.bestSong(request, local.await(), online.await())
            }
        } ?: return false
        return playSong(track, "Voice search", player)
    }

    suspend fun playMediaId(mediaId: String, player: MusicPlayer): Boolean {
        if (mediaId == RECENT_ID) return playAnything(player)
        if (mediaId.startsWith(QUEUE)) return withContext(Dispatchers.Main.immediate) {
            val index = mediaId.removePrefix(QUEUE).substringBefore(':').toIntOrNull()
            val queue = player.state.value.queue.ifEmpty { listOfNotNull(player.state.value.current) }
            if (index == null || index !in queue.indices ||
                AutoBrowseContract.identity(queue[index]) != mediaId.substringAfterLast(':')
            ) return@withContext false
            // Tapping "resume" must not restart the song that is already loaded.
            if (index == player.state.value.currentIndex) player.resume() else player.seekToQueueItem(index)
            true
        }
        val request = AutoBrowseContract.playRequest(mediaId)
        val collection = withContext(Dispatchers.IO) { collection(request.source) }
        return when (request) {
            is PlayRequest.All -> play(request.source, collection, 0, player)
            is PlayRequest.Shuffled -> play(request.source, collection, collection?.tracks?.indices?.randomOrNull() ?: 0, player, shuffled = true)
            is PlayRequest.Track -> {
                val index = collection?.tracks?.indexOfFirst { AutoBrowseContract.identity(it) == request.identity } ?: -1
                val track = collection?.tracks?.getOrNull(index)
                // As on the phone, a song from search, history or a Home shelf starts its own mix
                // instead of queueing the row it was in. Playlists, albums and downloads stay whole.
                val ownMix = request.source == HISTORY_ID || request.source.startsWith(SEARCH) || request.source.startsWith(SHELF)
                if (track != null && ownMix && track.mediaType != MediaType.PODCAST_EPISODE) {
                    playSong(track, collection?.title.orEmpty(), player).also { playingSource = request.source }
                } else play(request.source, collection, index, player)
            }
        }
    }

    /** One of the buttons on a song's row. Returns what to tell the driver, null when it failed. */
    suspend fun runRowAction(actionId: String, mediaId: String, player: MusicPlayer): String? {
        val action = RowAction.entries.firstOrNull { it.id == actionId } ?: return null
        val request = AutoBrowseContract.playRequest(mediaId) as? PlayRequest.Track ?: return null
        val track = withContext(Dispatchers.IO) { collection(request.source) }?.tracks
            ?.firstOrNull { AutoBrowseContract.identity(it) == request.identity } ?: return null
        return withContext(Dispatchers.Main.immediate) {
            when (action) {
                RowAction.PLAY_NEXT -> { player.playNext(track); "Playing next" }
                RowAction.QUEUE -> { player.addToQueue(track); "Added to queue" }
                RowAction.MIX -> { playingSource = null; player.startMix(track); "Starting mix" }
            }
        }
    }

    private suspend fun playSong(track: PlayableTrack, label: String, player: MusicPlayer): Boolean =
        withContext(Dispatchers.Main.immediate) {
            playingSource = null
            player.play(track, sourceLabel = label, startRadio = true)
            true
        }

    private suspend fun play(
        source: String, collection: Collection?, index: Int, player: MusicPlayer, shuffled: Boolean = false,
    ): Boolean {
        val tracks = collection?.tracks.orEmpty()
        val track = tracks.getOrNull(index) ?: return false
        val episode = track.mediaType == MediaType.PODCAST_EPISODE
        val resumeAt = if (episode) withContext(Dispatchers.IO) {
            tryOrNull { podcasts.get().progressForShow(track.showId.orEmpty()).first()[track.videoId] }
                ?.takeUnless { it.completed }?.positionMs
        } ?: 0L else 0L
        return withContext(Dispatchers.Main.immediate) {
            playingSource = source
            val label = collection?.title?.ifBlank { null } ?: "Android Auto"
            // Songs found by the same search must not join a queue of episodes.
            if (episode) {
                val episodes = tracks.filter { it.mediaType == MediaType.PODCAST_EPISODE }
                player.playPodcastQueue(episodes, episodes.indexOf(track), resumeAt, label)
            } else player.playQueue(
                tracks, startIndex = index, sourceLabel = label,
                startShuffled = shuffled, enableRadioContinuation = collection?.radio == true,
            )
            true
        }
    }

    private suspend fun playAnything(player: MusicPlayer): Boolean {
        val resumed = withContext(Dispatchers.Main.immediate) {
            (player.state.value.current != null).also { if (it) player.resume() }
        }
        if (resumed) return true
        val source = withContext(Dispatchers.IO) {
            listOf(HISTORY_ID, DOWNLOADS_ID, SONGS_ID).firstOrNull { !collection(it)?.tracks.isNullOrEmpty() }
        } ?: return false
        return playMediaId(source, player)
    }

    private fun playlistItem(playlist: SavedPlaylist, group: String? = null, style: Style? = null): MediaItem {
        val liked = playlist.mode == LIKED_SONGS_MODE
        val count = AutoBrowseContract.songCount(playlist.remoteTrackCount ?: playlist.tracks.size)
        return items.folder(
            "$PLAYLIST${playlist.id}", playlist.title,
            if (playlist.isYouTubeOnly) listOf("YouTube Music", count).filter(String::isNotEmpty).joinToString(" • ") else count,
            playlist.customCoverUri ?: playlist.remoteArtworkUrl ?: playlist.tracks.firstOrNull()?.artworkUrl,
            if (liked) R.drawable.ic_wave_widget_favorite_filled else R.drawable.ic_auto_playlist, group, style,
        )
    }

    private suspend fun mergedPlaylists(): List<SavedPlaylist> {
        val local = playlists.get().getAll()
        val library = youtubeLibrary.get()
        // The car can start the app: give the account's saved list a moment to load.
        withTimeoutOrNull(LIBRARY_WAIT_MS) { library.libraryReady.first { it } }
        val filteredRemote = library.playlists.value.filterNot { r ->
            local.any { l ->
                (l.remotePlaylistId != null && l.remotePlaylistId.removePrefix("VL") == r.remotePlaylistId?.removePrefix("VL")) ||
                    l.title.equals(r.title, ignoreCase = true)
            }
        }
        return (local + filteredRemote).distinctBy { it.id }.sortedByDescending { it.createdAtMillis }
    }

    private suspend fun songs(): List<PlayableTrack> =
        (downloadTracks() + playlists.get().getAll().flatMap { it.tracks }.map { it.toPlayableTrack() })
            .distinctBy { AutoBrowseContract.songKey(it.title, it.artist) }

    // getAll() leaves lyrics out; reading them for a big library overflows Android's 2 MB row window.
    private suspend fun downloadTracks(): List<PlayableTrack> = downloads.get().getAll().first().map(::downloadTrack)

    private suspend fun downloadedSongs(): Set<String> =
        downloads.get().getAll().first().mapTo(HashSet()) { AutoBrowseContract.songKey(it.title, it.artist) }

    private suspend fun recentTracks(): List<PlayableTrack> = playStats.get().recentlyPlayed(MAX_RECENT)
        .filter { it.title.isNotBlank() && it.lastPlayedAtMillis > 0 }
        .map { PlayableTrack(it.title, it.artist, artworkUrl = it.artworkUrl, videoId = it.videoId?.takeIf(String::isNotBlank)) }

    private suspend fun progress(showNode: String): Map<String, PodcastProgress> =
        tryOrNull { podcasts.get().progressForShow(Uri.decode(showNode.removePrefix(SHOW))).first() }.orEmpty()

    private fun downloadTrack(track: DownloadedTrackEntity) = PlayableTrack(
        title = track.title, artist = track.artist, album = track.album.takeIf(String::isNotBlank),
        artworkUrl = track.artworkUrl, durationMs = track.durationMs.takeIf { it > 0 },
        playbackUrl = track.mediaStoreUri?.takeIf(String::isNotBlank) ?: Uri.fromFile(File(track.filePath)).toString(),
    )

    private fun albumKey(track: PlayableTrack) = AutoBrowseContract.key("${track.album?.lowercase()}\u0000${track.artist.lowercase()}")
    private fun shelfId(shelf: HomeShelf) = "$SHELF${AutoBrowseContract.key(shelf.title)}"

    companion object {
        const val ROOT_ID = AutoBrowseContract.ROOT
        const val RECENT_ID = AutoBrowseContract.RECENT
        const val HOME_ID = AutoBrowseContract.HOME
        const val LIBRARY_ID = AutoBrowseContract.LIBRARY
        const val HISTORY_ID = AutoBrowseContract.HISTORY
        const val SONGS_ID = AutoBrowseContract.SONGS
        const val DOWNLOADS_ID = AutoBrowseContract.DOWNLOADS
        const val PLAYLISTS_ID = AutoBrowseContract.PLAYLISTS
        const val ALBUMS_ID = AutoBrowseContract.ALBUMS
        const val ARTISTS_ID = AutoBrowseContract.ARTISTS
        const val PODCASTS_ID = AutoBrowseContract.PODCASTS

        private const val PLAYLIST = "auto:playlist:"
        private const val ALBUM = "auto:album:"
        private const val ARTIST = "auto:artist:"
        private const val SHELF = "auto:shelf:"
        private const val SHOW = "auto:show:"
        private const val EPISODES = "auto:episodes:"
        private const val SEARCH = "auto:search:"
        private const val QUEUE = "auto:queue:"
        private const val YOUTUBE = "auto:yt:"
        private const val YOUTUBE_ARTIST = "auto:ytartist:"

        private const val SPEED_DIAL_SIZE = 6
        private const val HOME_DOWNLOADS = 8
        private const val MAX_RECENT = 100
        private const val MAX_REMOTE_TRACKS = 500
        private const val MAX_LOCAL_RESULTS = 8
        private const val MAX_SONG_RESULTS = 20
        private const val MAX_SIDE_RESULTS = 5
        private const val LIBRARY_WAIT_MS = 2_000L
    }

    private suspend fun <T> tryOrNull(block: suspend () -> T): T? = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }
}
