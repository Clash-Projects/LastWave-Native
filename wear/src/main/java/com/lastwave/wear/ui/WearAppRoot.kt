package com.lastwave.wear.ui

import android.content.Context
import android.media.AudioManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.lastwave.core.sync.PlaybackCommand
import com.lastwave.core.sync.WearTrackItem
import com.lastwave.wear.WearApp
import com.lastwave.wear.data.OutputMode
import com.lastwave.wear.ui.screens.BrowseScreen
import com.lastwave.wear.ui.screens.LyricsScreen
import com.lastwave.wear.ui.screens.NowPlayingScreen
import com.lastwave.wear.ui.screens.PlaylistDetailScreen
import com.lastwave.wear.ui.screens.QueueScreen
import com.lastwave.wear.ui.screens.SearchScreen
import com.lastwave.wear.ui.screens.SettingsScreen
import kotlinx.coroutines.launch

private object WearRoutes {
    const val NOW_PLAYING = "now_playing"
    const val BROWSE = "browse"
    const val SEARCH = "search"
    const val QUEUE = "queue"
    const val PLAYLIST_DETAIL = "playlist/{playlistId}"
    const val LYRICS = "lyrics"
    const val SETTINGS = "settings"

    fun playlistDetail(playlistId: String) = "playlist/$playlistId"
}

@Composable
fun WearAppRoot(app: WearApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberSwipeDismissableNavController()

    val activeState by app.repository.activePlaybackState.collectAsState()
    val outputMode by app.repository.outputMode.collectAsState()
    val isPhoneConnected by app.repository.isPhoneConnected.collectAsState()
    val albumArtBackground by app.repository.albumArtBackground.collectAsState()
    val activeQueue by app.repository.activeQueue.collectAsState()
    val playlists by app.repository.syncedPlaylists.collectAsState()
    val playlistTracksMap by app.repository.playlistTracks.collectAsState()
    val lyricsCache by app.repository.lyricsCache.collectAsState()
    val ytAuth by app.repository.ytAuth.collectAsState()
    val recentSearches by app.repository.recentSearches.collectAsState()

    val effectiveWatchMode = outputMode == OutputMode.WATCH || !isPhoneConnected

    AppScaffold {
        SwipeDismissableNavHost(
            navController = navController,
            startDestination = WearRoutes.NOW_PLAYING,
        ) {
            composable(WearRoutes.NOW_PLAYING) {
                NowPlayingScreen(
                    state = activeState,
                    outputMode = outputMode,
                    isPhoneConnected = isPhoneConnected,
                    showAlbumArtBackground = albumArtBackground,
                    onToggleOutputMode = { app.repository.toggleOutputMode() },
                    onTogglePlayPause = {
                        if (outputMode == OutputMode.WATCH) {
                            app.watchPlayback.togglePlayPause()
                        } else {
                            scope.launch {
                                app.syncClient.sendCommand(PlaybackCommand(action = PlaybackCommand.Action.TOGGLE_PLAY_PAUSE))
                            }
                        }
                    },
                    onSkipNext = {
                        if (outputMode == OutputMode.WATCH) {
                            app.watchPlayback.skipNext()
                        } else {
                            scope.launch {
                                app.syncClient.sendCommand(PlaybackCommand(action = PlaybackCommand.Action.SKIP_NEXT))
                            }
                        }
                    },
                    onSkipPrevious = {
                        if (outputMode == OutputMode.WATCH) {
                            app.watchPlayback.skipPrevious()
                        } else {
                            scope.launch {
                                app.syncClient.sendCommand(PlaybackCommand(action = PlaybackCommand.Action.SKIP_PREVIOUS))
                            }
                        }
                    },
                    onToggleLike = {
                        val songId = activeState.songId
                        if (effectiveWatchMode && !songId.isNullOrBlank()) {
                            val nextLiked = !activeState.isLiked
                            app.repository.setSongLiked(songId, nextLiked)
                            if (ytAuth?.isConnected == true && app.innerTubeClient.isYouTubeVideoId(songId)) {
                                scope.launch {
                                    app.innerTubeClient.setVideoLike(songId, nextLiked)
                                }
                            }
                        } else {
                            scope.launch {
                                app.syncClient.sendCommand(
                                    PlaybackCommand(
                                        action = PlaybackCommand.Action.TOGGLE_LIKE,
                                        songId = songId,
                                    )
                                )
                            }
                        }
                    },
                    onAdjustVolume = { delta ->
                        if (outputMode == OutputMode.WATCH) {
                            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                            val dir = if (delta >= 0f) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                            am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0)
                        } else {
                            scope.launch {
                                app.syncClient.sendCommand(
                                    PlaybackCommand(
                                        action = PlaybackCommand.Action.ADJUST_VOLUME,
                                        volumeDelta = delta,
                                    )
                                )
                            }
                        }
                    },
                    onOpenBrowse = { navController.navigate(WearRoutes.BROWSE) },
                    onOpenLyrics = { navController.navigate(WearRoutes.LYRICS) },
                )
            }

            composable(WearRoutes.BROWSE) {
                BrowseScreen(
                    outputMode = outputMode,
                    isPhoneConnected = isPhoneConnected,
                    queueSize = activeQueue.tracks.size,
                    playlists = playlists,
                    onToggleOutputMode = { app.repository.toggleOutputMode() },
                    onOpenSearch = { navController.navigate(WearRoutes.SEARCH) },
                    onOpenQueue = { navController.navigate(WearRoutes.QUEUE) },
                    onOpenPlaylist = { playlist ->
                        if (playlist.isRadio) {
                            if (effectiveWatchMode) {
                                scope.launch {
                                    app.syncClient.requestPlaylistTracks(playlist.id)
                                }
                                navController.navigate(WearRoutes.playlistDetail(playlist.id))
                            } else {
                                scope.launch {
                                    app.syncClient.sendCommand(
                                        PlaybackCommand(
                                            action = PlaybackCommand.Action.PLAY_RADIO,
                                            playlistId = playlist.id,
                                        )
                                    )
                                }
                                navController.popBackStack(WearRoutes.NOW_PLAYING, inclusive = false)
                            }
                        } else {
                            navController.navigate(WearRoutes.playlistDetail(playlist.id))
                        }
                    },
                    onOpenSettings = { navController.navigate(WearRoutes.SETTINGS) },
                    onRefresh = {
                        scope.launch {
                            app.syncClient.refreshPhoneConnection()
                            app.syncClient.requestPlaylists()
                        }
                    },
                )
            }

            composable(WearRoutes.SEARCH) {
                var results by remember { mutableStateOf<List<WearTrackItem>>(emptyList()) }
                var isSearching by remember { mutableStateOf(false) }
                var hasSearched by remember { mutableStateOf(false) }

                SearchScreen(
                    recentSearches = recentSearches,
                    results = results,
                    isSearching = isSearching,
                    hasSearched = hasSearched,
                    onSearch = { query ->
                        app.repository.addRecentSearch(query)
                        scope.launch {
                            isSearching = true
                            hasSearched = true
                            results = app.innerTubeClient.searchSongs(query)
                            isSearching = false
                        }
                    },
                    onSelectTrack = { track ->
                        app.watchPlayback.playTrack(track)
                        navController.popBackStack(WearRoutes.NOW_PLAYING, inclusive = false)
                        scope.launch {
                            val radio = app.innerTubeClient.fetchUpNextRadio(track.id)
                            if (radio.isNotEmpty()) {
                                app.watchPlayback.appendTracks(radio)
                            }
                        }
                    },
                    onClearRecent = { app.repository.clearRecentSearches() },
                )
            }

            composable(WearRoutes.PLAYLIST_DETAIL) { backStackEntry ->
                val playlistId = backStackEntry.arguments?.getString("playlistId").orEmpty()
                val playlist = playlists.firstOrNull { it.id == playlistId }
                val tracks = playlistTracksMap[playlistId]
                PlaylistDetailScreen(
                    playlistTitle = playlist?.title ?: "Playlist",
                    tracks = tracks,
                    onLoadTracks = {
                        scope.launch {
                            val sentToPhone = app.syncClient.requestPlaylistTracks(playlistId)
                            if (!sentToPhone) {
                                val remoteId = playlist?.remotePlaylistId
                                if (!remoteId.isNullOrBlank() && ytAuth?.isConnected == true) {
                                    val fetched = app.innerTubeClient.fetchPlaylistTracks(remoteId)
                                    if (fetched.isNotEmpty()) {
                                        app.repository.updatePlaylistTracks(playlistId, fetched)
                                    }
                                }
                            }
                        }
                    },
                    onPlayAll = {
                        val list = tracks.orEmpty()
                        if (effectiveWatchMode) {
                            if (list.isNotEmpty()) {
                                app.watchPlayback.playTracks(list, 0)
                                navController.popBackStack(WearRoutes.NOW_PLAYING, inclusive = false)
                            }
                        } else {
                            scope.launch {
                                app.syncClient.sendCommand(
                                    PlaybackCommand(
                                        action = PlaybackCommand.Action.PLAY_PLAYLIST,
                                        playlistId = playlistId,
                                        trackIndex = 0,
                                    )
                                )
                            }
                            navController.popBackStack(WearRoutes.NOW_PLAYING, inclusive = false)
                        }
                    },
                    onPlayTrackAt = { index, track ->
                        val list = tracks.orEmpty()
                        if (effectiveWatchMode) {
                            if (list.isNotEmpty()) {
                                app.watchPlayback.playTracks(list, index)
                            } else {
                                app.watchPlayback.playTrack(track)
                            }
                        } else {
                            scope.launch {
                                app.syncClient.sendCommand(
                                    PlaybackCommand(
                                        action = PlaybackCommand.Action.PLAY_TRACK,
                                        playlistId = playlistId,
                                        trackIndex = index,
                                        songId = track.id,
                                        title = track.title,
                                        artist = track.artist,
                                    )
                                )
                            }
                        }
                        navController.popBackStack(WearRoutes.NOW_PLAYING, inclusive = false)
                    },
                )
            }

            composable(WearRoutes.QUEUE) {
                QueueScreen(
                    queue = activeQueue,
                    onSelectIndex = { index ->
                        if (outputMode == OutputMode.WATCH) {
                            app.watchPlayback.skipToQueueIndex(index)
                        } else {
                            scope.launch {
                                app.syncClient.sendCommand(
                                    PlaybackCommand(
                                        action = PlaybackCommand.Action.PLAY_QUEUE_INDEX,
                                        trackIndex = index,
                                    )
                                )
                            }
                        }
                        navController.popBackStack(WearRoutes.NOW_PLAYING, inclusive = false)
                    },
                )
            }

            composable(WearRoutes.LYRICS) {
                val songKey = activeState.songId ?: activeState.title
                val lyricsPayload = lyricsCache[songKey]
                LyricsScreen(
                    state = activeState,
                    lyrics = lyricsPayload,
                    onRequestLyrics = {
                        if (activeState.title.isNotBlank()) {
                            scope.launch {
                                val durationSec = (activeState.durationMs / 1000L).toInt().takeIf { it > 0 }
                                val album = activeState.album.ifBlank { null }
                                if (effectiveWatchMode) {
                                    val payload = app.lyricsClient.fetchLyrics(
                                        songId = songKey,
                                        title = activeState.title,
                                        artist = activeState.artist,
                                        album = album,
                                        durationSec = durationSec,
                                    )
                                    app.repository.updateLyrics(payload)
                                } else {
                                    val sent = app.syncClient.requestLyrics(
                                        songId = songKey,
                                        title = activeState.title,
                                        artist = activeState.artist,
                                        album = album,
                                        durationSec = durationSec,
                                    )
                                    if (!sent) {
                                        val payload = app.lyricsClient.fetchLyrics(
                                            songId = songKey,
                                            title = activeState.title,
                                            artist = activeState.artist,
                                            album = album,
                                            durationSec = durationSec,
                                        )
                                        app.repository.updateLyrics(payload)
                                    }
                                }
                            }
                        }
                    },
                    onSeekTo = { positionMs ->
                        if (outputMode == OutputMode.WATCH) {
                            app.watchPlayback.seekTo(positionMs)
                        } else {
                            scope.launch {
                                app.syncClient.sendCommand(
                                    PlaybackCommand(
                                        action = PlaybackCommand.Action.SEEK,
                                        positionMs = positionMs,
                                    )
                                )
                            }
                        }
                    },
                )
            }

            composable(WearRoutes.SETTINGS) {
                SettingsScreen(
                    outputMode = outputMode,
                    isPhoneConnected = isPhoneConnected,
                    ytAccountName = ytAuth?.accountName,
                    albumArtBackground = albumArtBackground,
                    cacheManager = app.cacheManager,
                    preferences = app.preferences,
                    onSetOutputMode = { app.repository.setOutputMode(it) },
                    onToggleAlbumArtBackground = { app.repository.setAlbumArtBackground(it) },
                    onSyncNow = {
                        scope.launch {
                            app.syncClient.refreshPhoneConnection()
                            app.syncClient.requestFullState()
                        }
                    },
                )
            }
        }
    }
}
