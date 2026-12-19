package com.lastwave.app.playback.auto

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import com.lastwave.app.R
import com.lastwave.app.data.local.db.DownloadedTrackDao
import com.lastwave.app.data.local.db.DownloadedTrackEntity
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.playlist.LOCAL_SONGS_MODE
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.podcast.PodcastRepository
import com.lastwave.app.data.podcast.toPlayableTrack as episodeTrack
import com.lastwave.app.data.search.SearchRepository
import com.lastwave.app.data.search.SearchTab
import com.lastwave.app.data.ytmusic.YtMusicLibraryManager
import com.lastwave.app.playback.MediaType
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toPlayableTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/** The projection-only tree. Constructing it starts no collectors, timers or network work. */
@Singleton
class AndroidAutoBrowseLibrary @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playlists: Lazy<PlaylistRepository>,
    private val youtubeLibrary: Lazy<YtMusicLibraryManager>,
    private val downloads: Lazy<DownloadedTrackDao>,
    private val podcasts: Lazy<PodcastRepository>,
    private val searchRepository: Lazy<SearchRepository>,
    private val innerTube: Lazy<InnerTubeMusicApi>,
) {
    private val pages = AutoBrowseCache<List<MediaBrowserCompat.MediaItem>>(20, 30_000L, SystemClock::elapsedRealtime)
    private val searches = AutoBrowseCache<List<PlayableTrack>>(6, 10 * 60_000L, SystemClock::elapsedRealtime)
    private val nextSearch = AtomicLong()

    fun invalidate() = pages.clear()

    suspend fun loadChildren(
        parentId: String,
        state: MusicPlayerState,
        page: Int = 0,
        pageSize: Int = AutoBrowseContract.PAGE_SIZE,
    ): List<MediaBrowserCompat.MediaItem> = withContext(Dispatchers.IO) {
        if (page < 0 || pageSize <= 0) return@withContext emptyList()
        if (parentId == ROOT_ID) return@withContext AutoBrowseContract.page(rootItems(), page, pageSize)
        if (parentId == RECENT_ID) {
            val queue = state.queue.ifEmpty { state.current?.let(::listOf).orEmpty() }
            return@withContext AutoBrowseContract.page(queue.withIndex().toList(), page, pageSize).map { (index, track) ->
                trackItem("auto:queue:$index:${AutoBrowseContract.identity(track)}", track)
            }
        }
        val cacheKey = "$parentId:$page:${pageSize.coerceAtMost(AutoBrowseContract.MAX_PAGE_SIZE)}"
        pages.get(cacheKey)?.let { return@withContext it }
        val items = when (parentId) {
            LIBRARY_ID -> AutoBrowseContract.page(libraryItems(), page, pageSize)
            AutoBrowseContract.PLAYLISTS -> AutoBrowseContract.page(playlistItems(), page, pageSize)
            AutoBrowseContract.ALBUMS -> AutoBrowseContract.page(albumItems(), page, pageSize)
            AutoBrowseContract.ARTISTS -> AutoBrowseContract.page(artistItems(), page, pageSize)
            SPEED_DIAL_ID -> AutoBrowseContract.page(speedDialItems(), page, pageSize)
            PODCASTS_ID -> AutoBrowseContract.page(podcastItems(), page, pageSize)
            else -> AutoBrowseContract.page(collectionTracks(parentId), page, pageSize).map { track ->
                trackItem(trackId(parentId, track), track)
            }
        }
        if (items.isNotEmpty()) pages.put(cacheKey, items)
        items
    }

    suspend fun search(query: String, extras: Bundle? = null): List<MediaBrowserCompat.MediaItem> = withContext(Dispatchers.IO) {
        val clean = AutoVoiceRequest.from(query, extras).query
        if (clean.isEmpty()) return@withContext emptyList()
        val local = tryOrNull { searchRepository.get().search(SearchTab.LOCAL, clean) }.orEmpty()
            .mapNotNull { item ->
                item.url.takeIf(String::isNotBlank)?.let { url ->
                    PlayableTrack(item.name, item.artist.orEmpty(), item.subtitle, item.artworkUrl,
                        playbackUrl = url, durationMs = item.durationMs, trackNumber = item.trackNumber)
                }
            }
        val playlists = tryOrNull { mergedPlaylists().filter { it.title.contains(clean, true) } }
            .orEmpty().map(::playlistItem)
        val remote = tryOrNull {
            searchRepository.get().search(SearchTab.TRACKS, clean).mapNotNull { item ->
                item.videoId?.takeIf(String::isNotBlank)?.let { videoId ->
                    PlayableTrack(item.name, item.artist.orEmpty().ifBlank { "Unknown artist" }, item.subtitle,
                        item.artworkUrl, videoId = videoId, durationMs = item.durationMs)
                }
            }
        }.orEmpty()
        val episodes = tryOrNull { podcasts.get().searchEpisodes(clean).map { it.episodeTrack() } }.orEmpty()
        val tracks = (local + remote + episodes).distinctBy(AutoBrowseContract::identity).take(40)
        if (tracks.isEmpty()) return@withContext playlists.take(40)
        val token = "${nextSearch.incrementAndGet().toString(36)}-${AutoBrowseContract.key(clean.lowercase())}"
        searches.put(token, tracks)
        (playlists + tracks.map { track -> trackItem(trackId("auto:search:$token", track), track) }).take(40)
    }

    suspend fun playSearch(query: String, extras: Bundle?, player: MusicPlayer): Boolean {
        val request = AutoVoiceRequest.from(query, extras)
        if (request.query.isBlank()) return playAnything(player)
        val matchedPlaylist = withContext(Dispatchers.IO) {
            val candidates = mergedPlaylists()
            candidates.firstOrNull { it.title.equals(request.playlist.ifBlank { request.query }, true) }
                ?: candidates.firstOrNull { it.title.equals(request.query, true) }
                ?: if (request.focus == AutoVoiceRequest.Focus.PLAYLIST) {
                    candidates.firstOrNull { it.title.contains(request.query, true) }
                } else null
        }
        if (matchedPlaylist != null) return playMediaId("auto:playlist:${matchedPlaylist.id}", player)
        val tracks = withContext(Dispatchers.IO) {
            when (request.focus) {
                AutoVoiceRequest.Focus.ARTIST -> {
                    val artist = tryOrNull { innerTube.get().searchArtists(request.artist.ifBlank { request.query }, 1).firstOrNull() }
                    artist?.let { innerTube.get().fetchArtistPage(it.browseId, it.name)?.topSongs }.orEmpty()
                }
                AutoVoiceRequest.Focus.ALBUM -> {
                    val album = tryOrNull { innerTube.get().searchAlbums(request.album.ifBlank { request.query }, 1).firstOrNull() }
                    album?.let { innerTube.get().fetchAlbumPage(it.browseId, it.name, it.artist.orEmpty())?.tracks }.orEmpty()
                }
                AutoVoiceRequest.Focus.PLAYLIST -> {
                    val playlist = tryOrNull { innerTube.get().searchPlaylists(request.query, 1).firstOrNull() }
                    playlist?.let { innerTube.get().fetchPlaylist(it.id, maxTracks = 100)?.tracks?.map { t -> t.toPlayableTrack() } }.orEmpty()
                }
                else -> {
                    val local = tryOrNull { searchRepository.get().search(SearchTab.LOCAL, request.query) }.orEmpty()
                        .mapNotNull { item -> item.url.takeIf(String::isNotBlank)?.let { url ->
                            PlayableTrack(item.name, item.artist.orEmpty(), item.subtitle, item.artworkUrl,
                                playbackUrl = url, durationMs = item.durationMs)
                        } }
                    val cloud = tryOrNull { searchRepository.get().search(SearchTab.TRACKS, request.query) }
                        .orEmpty().mapNotNull { item -> item.videoId?.takeIf(String::isNotBlank)?.let { id ->
                            PlayableTrack(item.name, item.artist.orEmpty().ifBlank { "Unknown artist" }, item.subtitle,
                                item.artworkUrl, videoId = id, durationMs = item.durationMs)
                        } }
                    (local + cloud).distinctBy(AutoBrowseContract::identity)
                }
            }
        }
        if (tracks.isEmpty()) return false
        return playQueue(tracks, 0, player)
    }

    private fun rootItems() = AutoBrowseContract.ROOT_TABS.map { (id, labels) ->
        folder(id, labels.first, labels.second)
    }

    private fun libraryItems(): List<MediaBrowserCompat.MediaItem> = listOf(
        folder(AutoBrowseContract.SONGS, "Songs", "Saved and offline music"),
        folder(AutoBrowseContract.DOWNLOADS, "Downloads", "Available offline"),
        folder(AutoBrowseContract.PLAYLISTS, "Playlists", "Your saved and YouTube Music playlists"),
        folder(AutoBrowseContract.ALBUMS, "Albums", "Albums from your library"),
        folder(AutoBrowseContract.ARTISTS, "Artists", "Artists from your library"),
    )

    private suspend fun playlistItems(): List<MediaBrowserCompat.MediaItem> =
        mergedPlaylists().filterNot { it.mode == LOCAL_SONGS_MODE }.map(::playlistItem)

    private suspend fun albumItems(): List<MediaBrowserCompat.MediaItem> =
        songs().filter { !it.album.isNullOrBlank() }.distinctBy(::albumKey).map { track ->
            folder("auto:album:${albumKey(track)}", track.album.orEmpty(), track.artist, track.artworkUrl)
        }

    private suspend fun artistItems(): List<MediaBrowserCompat.MediaItem> =
        songs().distinctBy { it.artist.lowercase() }.map { track ->
            folder("auto:artist:${AutoBrowseContract.key(track.artist.lowercase())}", track.artist, "Saved songs", track.artworkUrl)
        }

    private suspend fun speedDialItems(): List<MediaBrowserCompat.MediaItem> = buildList {
        val liked = playlists.get().getLikedSongs()
        if (liked != null) add(playlistItem(liked))
        mergedPlaylists().filter { it.isPinned && it.id != liked?.id }.forEach { add(playlistItem(it)) }
    }

    private suspend fun mergedPlaylists(): List<SavedPlaylist> {
        val local = playlists.get().getAll()
        val remote = youtubeLibrary.get().playlists.value
        val filteredRemote = remote.filterNot { r ->
            local.any { l ->
                (l.remotePlaylistId != null && l.remotePlaylistId.removePrefix("VL") == r.remotePlaylistId?.removePrefix("VL")) ||
                    l.title.equals(r.title, ignoreCase = true)
            }
        }
        return (local + filteredRemote).distinctBy { it.id }.sortedByDescending { it.createdAtMillis }
    }

    private suspend fun songs(): List<PlayableTrack> = songs(playlists.get().getAll())

    private suspend fun songs(all: List<SavedPlaylist>): List<PlayableTrack> =
        (downloads.get().getAllList().map(::downloadTrack) + all.flatMap { it.tracks }.map { it.toPlayableTrack() })
            .distinctBy(AutoBrowseContract::identity)

    private suspend fun collectionTracks(id: String): List<PlayableTrack> = when {
        id == AutoBrowseContract.SONGS -> songs()
        id == AutoBrowseContract.DOWNLOADS -> downloads.get().getAllList().map(::downloadTrack)
        id.startsWith("auto:playlist:") -> {
            val playlistId = id.removePrefix("auto:playlist:").toLongOrNull()
            val playlist = playlistId?.let { playlists.get().getById(it) }
                ?: youtubeLibrary.get().playlists.value.firstOrNull { it.id == playlistId }
            if (playlist == null) emptyList()
            else if (playlist.tracks.isNotEmpty()) playlist.tracks.map { it.toPlayableTrack() }
            else playlist.remotePlaylistId?.let { remote ->
                innerTube.get().fetchPlaylist(remote, maxTracks = 100)?.tracks?.map { it.toPlayableTrack() }
            }.orEmpty()
        }
        id.startsWith("auto:album:") -> songs().filter { albumKey(it) == id.removePrefix("auto:album:") }
            .sortedBy { it.trackNumber ?: Int.MAX_VALUE }
        id.startsWith("auto:artist:") -> songs().filter {
            AutoBrowseContract.key(it.artist.lowercase()) == id.removePrefix("auto:artist:")
        }
        id.startsWith("auto:show:") -> podcasts.get().show(Uri.decode(id.removePrefix("auto:show:")))
            ?.episodes?.map { it.episodeTrack() }.orEmpty()
        else -> emptyList()
    }

    suspend fun playMediaId(mediaId: String, player: MusicPlayer): Boolean {
        if (mediaId == RECENT_ID) return playAnything(player)
        if (mediaId.startsWith("auto:queue:")) return withContext(Dispatchers.Main.immediate) {
            val parts = mediaId.removePrefix("auto:queue:").split(':', limit = 2)
            val index = parts.firstOrNull()?.toIntOrNull() ?: return@withContext false
            val queue = player.state.value.queue.ifEmpty { player.state.value.current?.let(::listOf).orEmpty() }
            if (index !in queue.indices || AutoBrowseContract.identity(queue[index]) != parts.getOrNull(1)) false
            else { player.seekToQueueItem(index); true }
        }
        val (tracks, selected) = withContext(Dispatchers.IO) {
            if (mediaId.startsWith("auto:track:")) {
                val parts = mediaId.removePrefix("auto:track:").split(':', limit = 2)
                val source = parts.getOrNull(0)?.let(Uri::decode).orEmpty()
                val values = if (source.startsWith("auto:search:")) cachedSearch(source.removePrefix("auto:search:"))
                else collectionTracks(source)
                values to values.indexOfFirst { AutoBrowseContract.identity(it) == parts.getOrNull(1) }
            } else collectionTracks(mediaId) to 0
        }
        return playQueue(tracks, selected, player)
    }

    private suspend fun playQueue(tracks: List<PlayableTrack>, index: Int, player: MusicPlayer): Boolean {
        if (index !in tracks.indices) return false
        val track = tracks[index]
        val resumePosition = if (track.mediaType == MediaType.PODCAST_EPISODE) {
            withContext(Dispatchers.IO) {
                val episode = track.videoId?.let { id ->
                    podcasts.get().progressForShow(track.showId.orEmpty()).first()[id]
                }
                episode?.takeUnless { it.completed }?.positionMs ?: 0L
            }
        } else 0L
        return withContext(Dispatchers.Main.immediate) {
            if (track.mediaType == MediaType.PODCAST_EPISODE) {
                player.playPodcastQueue(tracks, index, resumePosition, "Android Auto Podcasts")
            } else player.playQueue(tracks, startIndex = index, sourceLabel = "Android Auto")
            true
        }
    }

    private suspend fun playAnything(player: MusicPlayer): Boolean {
        if (withContext(Dispatchers.Main.immediate) {
                if (player.state.value.current == null) false else { player.resume(); true }
            }) return true
        val tracks = withContext(Dispatchers.IO) { songs() }
        return playQueue(tracks, 0, player)
    }

    private fun playlistItem(playlist: SavedPlaylist) = folder(
        "auto:playlist:${playlist.id}", playlist.title,
        "${playlist.remoteTrackCount ?: playlist.tracks.size} songs",
        playlist.customCoverUri ?: playlist.remoteArtworkUrl ?: playlist.tracks.firstOrNull()?.artworkUrl,
        "Playlists",
    )

    private fun folder(id: String, title: String, subtitle: String, artwork: String? = null, group: String? = null) =
        MediaBrowserCompat.MediaItem(
            MediaDescriptionCompat.Builder().setMediaId(id).setTitle(title.take(120)).setSubtitle(subtitle.take(120))
                .setIconUri(artworkUri(artwork)).setExtras(Bundle().apply {
                    putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 2)
                    putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 1)
                    group?.let { putString("android.media.browse.CONTENT_STYLE_GROUP_TITLE_HINT", it) }
                }).build(),
            MediaBrowserCompat.MediaItem.FLAG_BROWSABLE,
        )

    private fun trackItem(id: String, track: PlayableTrack) = MediaBrowserCompat.MediaItem(
        MediaDescriptionCompat.Builder().setMediaId(id).setTitle(track.title.take(120))
            .setSubtitle(track.artist.take(120)).setDescription(track.album?.take(120))
            .setIconUri(artworkUri(track.artworkUrl ?: track.videoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }))
            .build(),
        MediaBrowserCompat.MediaItem.FLAG_PLAYABLE,
    )

    private fun artworkUri(artwork: String?): Uri =
        AndroidAutoArtworkProvider.uriFor(context, artwork)
            ?: Uri.parse("android.resource://${context.packageName}/${R.drawable.ic_car_attribution}")

    private fun downloadTrack(track: DownloadedTrackEntity) = PlayableTrack(
        title = track.title, artist = track.artist, album = track.album.takeIf(String::isNotBlank),
        artworkUrl = track.artworkUrl, durationMs = track.durationMs.takeIf { it > 0 },
        playbackUrl = track.mediaStoreUri?.takeIf(String::isNotBlank) ?: Uri.fromFile(File(track.filePath)).toString(),
    )

    private fun albumKey(track: PlayableTrack) = AutoBrowseContract.key("${track.album?.lowercase()}\u0000${track.artist.lowercase()}")
    private fun trackId(source: String, track: PlayableTrack) = "auto:track:${Uri.encode(source)}:${AutoBrowseContract.identity(track)}"
    private fun cachedSearch(token: String) = searches.get(token).orEmpty()

    private suspend fun podcastItems(): List<MediaBrowserCompat.MediaItem> {
        val tracks = tryOrNull { podcasts.get().home().flatMap { it.episodes }.map { it.episodeTrack() } }
            .orEmpty().distinctBy(AutoBrowseContract::identity).take(100)
        if (tracks.isEmpty()) return emptyList()
        val token = "podcasts-${nextSearch.incrementAndGet().toString(36)}"
        searches.put(token, tracks)
        return tracks.map { track -> trackItem(trackId("auto:search:$token", track), track) }
    }

    companion object {
        const val ROOT_ID = AutoBrowseContract.ROOT
        const val RECENT_ID = AutoBrowseContract.RECENT
        const val LIBRARY_ID = AutoBrowseContract.LIBRARY
        const val SONGS_ID = AutoBrowseContract.SONGS
        const val DOWNLOADS_ID = AutoBrowseContract.DOWNLOADS
        const val PLAYLISTS_ID = AutoBrowseContract.PLAYLISTS
        const val ALBUMS_ID = AutoBrowseContract.ALBUMS
        const val ARTISTS_ID = AutoBrowseContract.ARTISTS
        const val SPEED_DIAL_ID = AutoBrowseContract.SPEED_DIAL
        const val PODCASTS_ID = AutoBrowseContract.PODCASTS
    }

    private suspend fun <T> tryOrNull(block: suspend () -> T): T? = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }
}
