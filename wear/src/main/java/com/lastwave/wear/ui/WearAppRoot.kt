package com.lastwave.wear.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.lastwave.core.sync.PlaybackCommand
import com.lastwave.wear.WearApp
import com.lastwave.wear.ui.screens.*
import kotlinx.coroutines.launch

@Composable
fun WearAppRoot(app: WearApp) {
    val scope = rememberCoroutineScope()
    val nav = rememberSwipeDismissableNavController()
    val state by app.repository.activePlaybackState.collectAsStateWithLifecycle()
    val connected by app.repository.isPhoneConnected.collectAsStateWithLifecycle()
    val queue by app.repository.activeQueue.collectAsStateWithLifecycle()
    val playlists by app.repository.syncedPlaylists.collectAsStateWithLifecycle()
    val tracks by app.repository.playlistTracks.collectAsStateWithLifecycle()
    val totals by app.repository.playlistTotalCounts.collectAsStateWithLifecycle()
    val lyrics by app.repository.lyricsCache.collectAsStateWithLifecycle()
    fun command(value: PlaybackCommand) { scope.launch { app.syncClient.sendCommand(value) } }
    fun action(value: PlaybackCommand.Action) = command(PlaybackCommand(value, songId = state.songId))
    val retry: () -> Unit = { scope.launch { app.syncClient.setVisible(true) } }
    val nowPlaying: () -> Unit = { nav.navigate("playing") { launchSingleTop = true } }

    AppScaffold {
        SwipeDismissableNavHost(navController = nav, startDestination = "home") {
            composable("home") {
                HomeScreen(connected, onRetry = retry, onNowPlaying = nowPlaying,
                    onPlaylists = { nav.navigate("playlists") }, onQueue = { nav.navigate("queue") })
            }
            composable("playing") {
                NowPlayingScreen(state, connected, onRetry = retry,
                    onAction = ::action,
                    onAdjustVolume = { delta -> command(PlaybackCommand(PlaybackCommand.Action.ADJUST_VOLUME, volumeDelta = delta)) },
                    onLyrics = { nav.navigate("lyrics") }, onQueue = { nav.navigate("queue") })
            }
            composable("playlists") {
                BrowseScreen(playlists, connected, retry) { playlist ->
                    nav.navigate("playlist/${Uri.encode(playlist.id)}")
                }
            }
            composable("playlist/{id}") { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                val playlist = playlists.firstOrNull { it.id == id }
                val items = tracks[id]
                PlaylistDetailScreen(
                    playlistTitle = playlist?.title ?: "Playlist", tracks = items,
                    onLoadTracks = { scope.launch { app.syncClient.requestPlaylistTracks(id) } },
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
                    onLoadMore = { scope.launch { app.syncClient.requestPlaylistTracks(id, items?.size ?: 0) } },
                    connected = connected,
                    onRetry = retry,
                    contentVersion = playlist?.contentVersion ?: 0,
                )
            }
            composable("queue") {
                QueueScreen(queue, connected, retry) { index ->
                    command(PlaybackCommand(PlaybackCommand.Action.PLAY_QUEUE_INDEX,
                        trackIndex = queue.startIndex + index, songId = queue.tracks[index].id))
                    nowPlaying()
                }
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
                )
            }
        }
    }
}
