package com.lastwave.app.playback

import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import androidx.annotation.OptIn
import androidx.media3.common.HeartRating
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Rating
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.lastwave.app.playback.auto.AndroidAutoBrowseLibrary
import com.lastwave.app.playback.auto.AndroidAutoBrowser
import com.lastwave.app.playback.auto.playAndroidAutoMediaId
import com.lastwave.app.playback.auto.playAndroidAutoSearch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * [MediaLibrarySession.Callback] bridging Android Auto browse/search/resumption,
 * OriginOS music card custom actions, and Media3 session transport commands to
 * [MusicPlaybackService] and [MusicPlayer].
 */
@OptIn(UnstableApi::class)
internal class PlaybackLibraryCallback(
    private val service: MusicPlaybackService,
) : MediaLibrarySession.Callback {

    private val pendingBrowseJobs = ConcurrentHashMap<String, Job>()

    private companion object {
        const val BROWSE_TIMEOUT_MS = 5_000L
    }

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
        if (!service.isAllowedMediaClient(controller.packageName, controller.uid)) {
            return MediaSession.ConnectionResult.reject()
        }
        if (AndroidAutoBrowser.isCarRoot(controller.packageName, controller.connectionHints)) {
            service.autoBrowser.activate()
        }
        val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
            .buildUpon()
            .add(SessionCommand(ACTION_LIKE, Bundle.EMPTY))
            .add(SessionCommand(ACTION_REPEAT, Bundle.EMPTY))
            .add(SessionCommand(ACTION_TOGGLE_REPEAT, Bundle.EMPTY))
            .add(SessionCommand(ACTION_SHUFFLE, Bundle.EMPTY))
            .add(SessionCommand(ACTION_LYRICS, Bundle.EMPTY))
            .add(SessionCommand(OriginOsMusicCard.ACTION_PLAY_MODE, Bundle.EMPTY))
            .build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(sessionCommands)
            .build()
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        if (!service.isAllowedMediaClient(browser.packageName, browser.uid)) {
            return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
        }
        val hints = params?.extras ?: browser.connectionHints
        val isCar = AndroidAutoBrowser.isCarRoot(browser.packageName, hints)
        if (isCar) {
            service.autoBrowser.activate()
        }
        val rootId = when {
            isCar && AndroidAutoBrowser.recent(hints) -> AndroidAutoBrowseLibrary.RECENT_ID
            isCar -> AndroidAutoBrowseLibrary.ROOT_ID
            else -> AndroidAutoMediaLibrary.ROOT_ID
        }
        val extras = Bundle().apply {
            putInt(CONTENT_STYLE_BROWSABLE_HINT, if (isCar) 2 else CONTENT_STYLE_LIST)
            putInt(CONTENT_STYLE_PLAYABLE_HINT, CONTENT_STYLE_LIST)
            putBoolean("android.media.browse.SEARCH_SUPPORTED", true)
        }
        val rootItem = MediaItem.Builder()
            .setMediaId(rootId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                    .setExtras(extras)
                    .build(),
            )
            .build()
        val libraryParams = LibraryParams.Builder().setExtras(extras).build()
        return Futures.immediateFuture(LibraryResult.ofItem(rootItem, libraryParams))
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
        val key = "children|${browser.packageName}|$parentId|$page|$pageSize"
        pendingBrowseJobs.remove(key)?.cancel()
        val job = service.scope.launch {
            try {
                val items = withTimeoutOrNull(BROWSE_TIMEOUT_MS) {
                    val state = service.musicPlayer.state.value
                    val compatItems: List<MediaBrowserCompat.MediaItem> = when {
                        parentId.startsWith("auto:") -> withContext(Dispatchers.IO) {
                            service.carLibrary.get().loadChildren(parentId, state, page.coerceAtLeast(0), pageSize.coerceAtLeast(1))
                        }
                        OriginOsMusicCard.isList(parentId) -> {
                            if (page > 0) emptyList()
                            else when (parentId) {
                                OriginOsMusicCard.LIST_CURRENT -> state.queue.mapIndexed { index, track ->
                                    MediaBrowserCompat.MediaItem(
                                        android.support.v4.media.MediaDescriptionCompat.Builder()
                                            .setMediaId(OriginOsMusicCard.mediaIdOf(index, track))
                                            .setTitle(track.title)
                                            .setSubtitle(track.artist)
                                            .build(),
                                        MediaBrowserCompat.MediaItem.FLAG_PLAYABLE,
                                    )
                                }.let { OriginOsMusicCard.singlePage(it, "Nothing playing", "Play something in LastWave") }
                                OriginOsMusicCard.LIST_FAVORITE -> OriginOsMusicCard.singlePage(
                                    withContext(Dispatchers.IO) {
                                        service.androidAutoLibrary.loadChildren(AndroidAutoMediaLibrary.PLAYLISTS_ID, state)
                                    },
                                    "No playlists",
                                    "Your playlists show here",
                                )
                                else -> OriginOsMusicCard.singlePage(
                                    withContext(Dispatchers.IO) {
                                        service.androidAutoLibrary.loadChildren(AndroidAutoMediaLibrary.DOWNLOADS_ID, state)
                                    },
                                    "No downloads",
                                    "Music downloaded in LastWave shows here",
                                )
                            }
                        }
                        else -> withContext(Dispatchers.IO) {
                            service.androidAutoLibrary.loadChildren(parentId, state)
                        }
                    }
                    ImmutableList.copyOf(compatItems.map { it.toMedia3Item() })
                } ?: ImmutableList.of()
                future.set(LibraryResult.ofItemList(items, params))
            } catch (cancelled: CancellationException) {
                future.set(LibraryResult.ofItemList(ImmutableList.of(), params))
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("MusicPlaybackService", "Browse children failed for $parentId", error)
                future.set(LibraryResult.ofItemList(ImmutableList.of(), params))
            }
        }
        pendingBrowseJobs[key] = job
        job.invokeOnCompletion { pendingBrowseJobs.remove(key, job) }
        return future
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> {
        val future = SettableFuture.create<LibraryResult<Void>>()
        val key = "search|${browser.packageName}|$query"
        pendingBrowseJobs.remove(key)?.cancel()
        val job = service.scope.launch {
            try {
                val count = withTimeoutOrNull(BROWSE_TIMEOUT_MS) {
                    withContext(Dispatchers.IO) {
                        if (service.isAutoBrowsing || AndroidAutoBrowser.isCarRoot(browser.packageName, browser.connectionHints)) {
                            service.carLibrary.get().search(query, params?.extras).size
                        } else {
                            service.androidAutoLibrary.search(query).size
                        }
                    }
                } ?: 0
                session.notifySearchResultChanged(browser, query, count, params)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("MusicPlaybackService", "Search failed for $query", error)
            } finally {
                if (!future.isDone) future.set(LibraryResult.ofVoid(params))
            }
        }
        pendingBrowseJobs[key] = job
        job.invokeOnCompletion { pendingBrowseJobs.remove(key, job) }
        return future
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
        val key = "searchResult|${browser.packageName}|$query|$page|$pageSize"
        pendingBrowseJobs.remove(key)?.cancel()
        val job = service.scope.launch {
            try {
                val items = withTimeoutOrNull(BROWSE_TIMEOUT_MS) {
                    val compatItems = withContext(Dispatchers.IO) {
                        if (service.isAutoBrowsing || AndroidAutoBrowser.isCarRoot(browser.packageName, browser.connectionHints)) {
                            service.carLibrary.get().search(query, params?.extras)
                        } else {
                            service.androidAutoLibrary.search(query)
                        }
                    }
                    val from = (page.coerceAtLeast(0) * pageSize.coerceAtLeast(1)).coerceAtMost(compatItems.size)
                    val to = (from + pageSize.coerceAtLeast(1)).coerceAtMost(compatItems.size)
                    ImmutableList.copyOf(compatItems.subList(from, to).map { it.toMedia3Item() })
                } ?: ImmutableList.of()
                future.set(LibraryResult.ofItemList(items, params))
            } catch (cancelled: CancellationException) {
                future.set(LibraryResult.ofItemList(ImmutableList.of(), params))
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("MusicPlaybackService", "Search result failed for $query", error)
                future.set(LibraryResult.ofItemList(ImmutableList.of(), params))
            }
        }
        pendingBrowseJobs[key] = job
        job.invokeOnCompletion { pendingBrowseJobs.remove(key, job) }
        return future
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> {
        handleIncomingMediaItems(mediaItems)
        return Futures.immediateFuture(mediaItems)
    }

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        handleIncomingMediaItems(mediaItems)
        return Futures.immediateFuture(
            MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs),
        )
    }

    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        service.musicPlayer.restoreSessionIfNeeded()
        val state = service.musicPlayer.state.value
        val items = state.queue.mapIndexed { index, track ->
            MediaItem.Builder()
                .setMediaId(OriginOsMusicCard.mediaIdOf(index, track))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artist)
                        .setAlbumTitle(track.album)
                        .setIsPlayable(true)
                        .setIsBrowsable(false)
                        .build(),
                )
                .build()
        }
        val startIndex = if (items.isEmpty()) 0 else state.currentIndex.coerceIn(items.indices)
        return Futures.immediateFuture(
            MediaSession.MediaItemsWithStartPosition(items, startIndex, state.positionMs.coerceAtLeast(0L)),
        )
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        when (customCommand.customAction) {
            ACTION_LIKE -> service.toggleNotificationLike()
            ACTION_REPEAT, ACTION_TOGGLE_REPEAT -> service.musicPlayer.cycleRepeatMode()
            ACTION_SHUFFLE -> service.musicPlayer.toggleShuffle()
            ACTION_LYRICS -> {
                service.carLyricsToggled = true
                service.carLyricsOn = !service.carLyricsOn
                service.carPrefs.edit().putBoolean(KEY_CAR_LYRICS, service.carLyricsOn).apply()
                service.publishSystemState(service.musicPlayer.state.value)
            }
            OriginOsMusicCard.ACTION_PLAY_MODE -> {
                service.setOriginOsLoopMode(args.getInt(OriginOsMusicCard.KEY_LOOP_MODE, 0))
            }
        }
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    override fun onSetRating(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaId: String,
        rating: Rating,
    ): ListenableFuture<SessionResult> {
        if (rating is HeartRating) service.setCurrentTrackLiked(rating.isHeart)
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    override fun onSetRating(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        rating: Rating,
    ): ListenableFuture<SessionResult> {
        if (rating is HeartRating) service.setCurrentTrackLiked(rating.isHeart)
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    private fun handleIncomingMediaItems(mediaItems: List<MediaItem>) {
        val first = mediaItems.firstOrNull() ?: return
        val searchQuery = first.requestMetadata.searchQuery
        if (!searchQuery.isNullOrBlank()) {
            val extras = first.requestMetadata.extras
            if (service.isAutoBrowsing) service.playAndroidAutoSearch(searchQuery, extras)
            else {
                service.promoteForPlayback()
                service.playCarSearch(service.resolveCarSearchQuery(searchQuery, extras))
            }
            return
        }
        val mediaId = first.mediaId
        if (mediaId == OriginOsMusicCard.EMPTY_LIST_MEDIA_ID || mediaId.isBlank()) return
        if (mediaId.startsWith("auto:")) service.playAndroidAutoMediaId(mediaId)
        else service.playCarMediaId(OriginOsMusicCard.queueMediaIdOf(mediaId))
    }

    private fun MediaBrowserCompat.MediaItem.toMedia3Item(): MediaItem {
        val desc = description
        val metadata = MediaMetadata.Builder()
            .setTitle(desc.title)
            .setSubtitle(desc.subtitle)
            .setDescription(desc.description)
            .setArtworkUri(desc.iconUri)
            .setIsBrowsable(isBrowsable)
            .setIsPlayable(isPlayable)
            .setExtras(desc.extras)
            .build()
        return MediaItem.Builder()
            .setMediaId(mediaId ?: desc.mediaId.orEmpty())
            .setMediaMetadata(metadata)
            .build()
    }
}
