package com.lastwave.wear.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.lastwave.core.sync.PlaybackCommand
import com.lastwave.wear.WearApp
import com.lastwave.wear.playback.asTrack
import com.lastwave.wear.ui.screens.*
import kotlinx.coroutines.launch

@Composable
fun WearAppRoot(app: WearApp) {
    val scope = rememberCoroutineScope()
    val nav = rememberSwipeDismissableNavController()
    val playback by app.repository.activePlaybackState.collectAsStateWithLifecycle()
    val like by app.repository.likeState.collectAsStateWithLifecycle()
    val connected by app.repository.isPhoneConnected.collectAsStateWithLifecycle()
    val outputOnWatch by app.repository.isOutputOnWatch.collectAsStateWithLifecycle()
    val queue by app.repository.activeQueue.collectAsStateWithLifecycle()
    val playlists by app.repository.syncedPlaylists.collectAsStateWithLifecycle()
    val tracks by app.repository.playlistTracks.collectAsStateWithLifecycle()
    val totals by app.repository.playlistTotalCounts.collectAsStateWithLifecycle()
    val lyrics by app.repository.lyricsCache.collectAsStateWithLifecycle()
    val syncError by app.repository.syncError.collectAsStateWithLifecycle()
    val isSyncingPlaylists by app.repository.isSyncingPlaylists.collectAsStateWithLifecycle()
    val loadingPlaylistIds by app.repository.loadingPlaylistIds.collectAsStateWithLifecycle()
    val playbackError by app.repository.playbackError.collectAsStateWithLifecycle()

    // The watch does not know what is liked, so it asks the phone about the songs it plays itself.
    val state = if (outputOnWatch) playback.copy(isLiked = like?.takeIf { it.songId == playback.songId }?.isLiked == true) else playback
    LaunchedEffect(outputOnWatch, connected, state.songId) {
        val songId = state.songId
        if (outputOnWatch && connected && !songId.isNullOrBlank()) app.syncClient.requestLike(songId, state.title, state.artist)
    }

    val update by app.updater.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { app.updater.lookForUpdate() }

    LaunchedEffect(playlists, connected) {
        if (connected && playlists.isNotEmpty()) {
            app.syncClient.prefetchPlaylistTracksIfNeeded()
        }
    }

    fun command(value: PlaybackCommand) {
        if (!outputOnWatch) {
            scope.launch { app.syncClient.sendCommand(value) }
            return
        }
        val controller = app.playbackController
        when (value.action) {
            PlaybackCommand.Action.PLAY -> controller.play()
            PlaybackCommand.Action.PAUSE -> controller.pause()
            PlaybackCommand.Action.TOGGLE_PLAY_PAUSE -> controller.togglePlayPause()
            PlaybackCommand.Action.SKIP_NEXT -> controller.skipNext()
            PlaybackCommand.Action.SKIP_PREVIOUS -> controller.skipPrevious()
            PlaybackCommand.Action.SEEK -> value.positionMs?.let(controller::seekTo)
            PlaybackCommand.Action.ADJUST_VOLUME -> value.volumeDelta?.let(controller::adjustVolume)
            PlaybackCommand.Action.CONTINUE_ON_PHONE -> Unit
            PlaybackCommand.Action.TOGGLE_SHUFFLE -> controller.toggleShuffle()
            PlaybackCommand.Action.CYCLE_REPEAT -> controller.cycleRepeat()
            PlaybackCommand.Action.PLAY_QUEUE_INDEX -> value.trackIndex?.let(controller::skipToQueueIndex)
            PlaybackCommand.Action.PLAY_PLAYLIST, PlaybackCommand.Action.PLAY_TRACK -> {
                val playlistId = value.playlistId ?: return
                val playlistTracks = tracks[playlistId].orEmpty()
                val index = value.trackIndex ?: 0
                val target = playlistTracks.getOrNull(index) ?: return
                if (value.songId != null && value.songId != target.id) return
                controller.playTracks(playlistTracks, index, playlistId = playlistId, total = totals[playlistId] ?: playlistTracks.size)
            }
            PlaybackCommand.Action.TOGGLE_LIKE -> if (connected) scope.launch {
                state.songId?.let { app.syncClient.requestLike(it, state.title, state.artist, toggle = true) }
            }
        }
    }

    fun adjustVolume(delta: Float) = command(
        PlaybackCommand(PlaybackCommand.Action.ADJUST_VOLUME, volumeDelta = delta, songId = state.songId),
    )

    fun toggleOutput() {
        if (outputOnWatch) {
            val goOn = PlaybackCommand(
                PlaybackCommand.Action.CONTINUE_ON_PHONE, positionMs = state.extrapolatedPositionMs(), songId = state.songId,
                title = state.title, artist = state.artist, playlistId = app.playbackController.playlistId,
            ).takeIf { connected && state.isPlaying }
            app.playbackController.pause()
            app.repository.setOutputOnWatch(false)
            scope.launch {
                goOn?.let { app.syncClient.sendCommand(it) }
                app.syncClient.requestFullState()
            }
            return
        }
        val localTracks = queue.tracks
        val currentSongId = state.songId
        if (localTracks.isNotEmpty()) {
            app.playbackController.playTracks(localTracks, queue.currentIndex.coerceAtLeast(0), state.extrapolatedPositionMs())
        } else if (currentSongId != null) {
            app.playbackController.playTracks(
                listOf(state.asTrack(currentSongId)),
                positionMs = state.extrapolatedPositionMs(),
            )
        } else {
            app.repository.setOutputOnWatch(true)
        }
    }

    val retry: () -> Unit = { scope.launch { app.syncClient.setVisible(true) } }
    val nowPlaying: () -> Unit = { nav.navigate("playing") { launchSingleTop = true } }

    AppScaffold {
        SwipeDismissableNavHost(navController = nav, startDestination = "home") {
            composable("home") {
                HomeScreen(connected, outputOnWatch, onRetry = retry, onNowPlaying = nowPlaying,
                    onPlaylists = { nav.navigate("playlists") },
                    onQueue = { nav.navigate("queue") }, onSettings = { nav.navigate("settings") },
                    newVersion = update.version.takeIf { update.asset != null }, onUpdate = { nav.navigate("update") })
            }
            composable("settings") { SettingsScreen(newVersion = update.version, onUpdate = { nav.navigate("update") }) }
            composable("update") {
                UpdateScreen(update, onCheck = { app.updater.lookForUpdate(asked = true) },
                    onInstall = app.updater::install, onCancel = app.updater::cancel)
            }
            composable("more") {
                MoreScreen(state, connected, outputOnWatch, onToggleOutput = ::toggleOutput, onQueue = { nav.navigate("queue") },
                    onAction = { action -> command(PlaybackCommand(action, songId = state.songId)) },
                    onSeekTo = { position -> command(PlaybackCommand(PlaybackCommand.Action.SEEK, positionMs = position, songId = state.songId)) },
                    onAdjustVolume = ::adjustVolume)
            }
            composable("playing") {
                NowPlayingScreen(state, connected, outputOnWatch, onToggleOutput = ::toggleOutput, onRetry = retry,
                    onAction = { action -> command(PlaybackCommand(action, songId = state.songId)) },
                    onAdjustVolume = ::adjustVolume,
                    onLyrics = { nav.navigate("lyrics") }, onMore = { nav.navigate("more") },
                    playbackError = if (outputOnWatch) playbackError else null)
            }
            composable("playlists") {
                BrowseScreen(playlists, connected, retry, onOpenPlaylist = { playlist ->
                    nav.navigate("playlist/${Uri.encode(playlist.id)}")
                }, standalone = outputOnWatch, isSyncing = isSyncingPlaylists, syncError = syncError,
                    onRefresh = { scope.launch { app.syncClient.requestPlaylists() } })
            }
            composable("playlist/{id}") { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                val playlist = playlists.firstOrNull { it.id == id }
                val items = tracks[id]
                PlaylistDetailScreen(
                    playlistTitle = playlist?.title ?: "Playlist", tracks = items,
                    onLoadTracks = { if (connected) scope.launch { app.syncClient.requestPlaylistTracks(id) } },
                    onPlayAll = {
                        command(PlaybackCommand(PlaybackCommand.Action.PLAY_PLAYLIST, playlistId = id, trackIndex = 0))
                        nowPlaying()
                    },
                    onPlayTrackAt = { index, track ->
                        command(PlaybackCommand(PlaybackCommand.Action.PLAY_TRACK, playlistId = id,
                            trackIndex = index, songId = track.id))
                        nowPlaying()
                    },
                    hasMore = (items?.size ?: 0) < (totals[id] ?: 0),
                    onLoadMore = { if (connected) scope.launch { app.syncClient.requestPlaylistTracks(id, items?.size ?: 0) } },
                    connected = connected,
                    onRetry = retry,
                    contentVersion = playlist?.contentVersion ?: 0,
                    standalone = outputOnWatch,
                    isLoading = id in loadingPlaylistIds,
                    syncError = syncError,
                )
            }
            composable("queue") {
                QueueScreen(queue, connected, retry, onSelectIndex = { index ->
                    command(PlaybackCommand(PlaybackCommand.Action.PLAY_QUEUE_INDEX,
                        trackIndex = queue.startIndex + index, songId = queue.tracks[index].id))
                    nowPlaying()
                }, standalone = outputOnWatch)
            }
            composable("lyrics") {
                val songId = state.songId.orEmpty()
                LyricsScreen(state, lyrics[songId], connected, onRetry = retry,
                    onRequestLyrics = { position -> scope.launch {
                        app.syncClient.requestLyrics(songId, state.title, state.artist,
                            state.album.ifBlank { null }, (state.durationMs / 1000).toInt().takeIf { it > 0 }, position)
                    } },
                    onSeekTo = { position -> command(PlaybackCommand(PlaybackCommand.Action.SEEK,
                        positionMs = position, songId = state.songId)) },
                    outputOnWatch = outputOnWatch,
                )
            }
        }
    }
}