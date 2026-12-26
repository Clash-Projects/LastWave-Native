package com.lastwave.app.ui.skin

import android.app.Activity
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.lastwave.app.R
import com.lastwave.app.data.generate.LocalAudioFormats
import com.lastwave.app.data.local.DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME
import com.lastwave.app.data.skin.SkinAction
import com.lastwave.app.data.skin.SkinCommand
import com.lastwave.app.data.skin.SkinIcon
import com.lastwave.app.playback.MediaType
import com.lastwave.app.ui.common.DownloadMenuViewModel
import com.lastwave.app.ui.common.ExpressiveModalSheet
import com.lastwave.app.ui.common.ExpressiveSegmentedGroup
import com.lastwave.app.ui.common.ExpressiveSegmentedOptionRow
import com.lastwave.app.ui.common.StartMixMenuViewModel
import com.lastwave.app.ui.common.TrackContextMenuSheet
import com.lastwave.app.ui.common.TrackDetailsSheet
import com.lastwave.app.ui.common.TrackDownloadStatus
import com.lastwave.app.ui.common.TrackLinkViewModel
import com.lastwave.app.ui.common.TrackMenuCapabilities
import com.lastwave.app.ui.common.TrackMenuTarget
import com.lastwave.app.ui.common.groupPositionFor
import com.lastwave.app.ui.jam.LastWaveJamSheet
import com.lastwave.app.ui.navigation.AppRouteNavBridge
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.player.AudioControlsSheet
import com.lastwave.app.ui.player.LocalAddToPlaylist
import com.lastwave.app.ui.player.LocalPlayerViewModel
import com.lastwave.app.ui.player.LyricsDisplayMode
import com.lastwave.app.ui.player.LyricsSizeDialog
import com.lastwave.app.ui.player.LyricsStyleDialog
import com.lastwave.app.ui.player.PlayerCastMenuRow
import com.lastwave.app.ui.player.SignalPathHost
import com.lastwave.app.ui.player.SyncedVideoPlayerDialog
import com.lastwave.app.ui.player.qualityGlyph
import com.lastwave.app.ui.settings.EqualizerDialog
import com.lastwave.app.ui.settings.autoeq.AutoEqDialog
import com.lastwave.app.ui.shell.MainTab

/** What a skinned page's buttons have set going beyond the player itself. */
@Stable
internal class SkinActions {
    /** The action whose sheet or screen [SkinActionHost] is to open. */
    var open by mutableStateOf<SkinAction?>(null)

    /** A tapped `set:`, `link:`, `search:` or `app:` action, done by [SkinCommandHost]. */
    var command by mutableStateOf<SkinCommand?>(null)

    /** The way up the page asked for, an [ActivityInfo] constant; null leaves the screen alone. */
    var orientation by mutableStateOf<Int?>(null)

    var volumeBeforeMute = 0.75f

    /** A `sheet:<id>` or `page:<id>` to open, or the player picker; see [SkinGoHost]. */
    var go by mutableStateOf<String?>(null)
}

internal fun SkinPage.perform(action: SkinAction) {
    when (action) {
        SkinAction.PLAY -> player.togglePlayPause()
        SkinAction.NEXT -> player.next()
        SkinAction.PREVIOUS -> player.previous()
        SkinAction.SHUFFLE -> player.toggleShuffle()
        SkinAction.REPEAT -> player.cycleRepeatMode()
        SkinAction.LIKE -> onToggleLiked()
        SkinAction.LYRICS -> onOpenLyrics()
        SkinAction.QUEUE -> onOpenQueue()
        SkinAction.COLLAPSE -> onCollapse()
        SkinAction.BACK_10 -> seekBy(-10)
        SkinAction.FORWARD_10 -> seekBy(10)
        SkinAction.BACK_30 -> seekBy(-30)
        SkinAction.FORWARD_30 -> seekBy(30)
        SkinAction.RESTART -> player.seekTo(0)
        SkinAction.BEST_PART -> facts?.bestPart?.let(player::seekTo)
        SkinAction.VOLUME_UP -> changeVolume(0.1f)
        SkinAction.VOLUME_DOWN -> changeVolume(-0.1f)
        SkinAction.MUTE -> {
            val now = player.state.value.appVolume
            if (now > MUTED) actions.volumeBeforeMute = now
            player.setAppVolume(if (now > MUTED) 0f else actions.volumeBeforeMute)
        }
        SkinAction.ROTATE -> actions.orientation =
            if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        SkinAction.CLOSE -> player.stopAndClear()
        SkinAction.TRANSLATE -> lyricsTools?.toggle(LyricsDisplayMode.Translated)
        SkinAction.ROMANIZE -> lyricsTools?.toggle(LyricsDisplayMode.Romanized)
        SkinAction.LYRICS_SHARE -> if (lyrics?.shareable == true) lyricsTools?.open = SkinLyricsDialog.SHARE
        SkinAction.LYRICS_OPTIONS -> lyricsTools?.open = SkinLyricsDialog.OPTIONS
        SkinAction.FULLSCREEN -> code?.takeIf { it.live }?.fullscreen = true
        SkinAction.SLEEP_TIMER, SkinAction.SPEED, SkinAction.EQUALIZER, SkinAction.AUTO_EQ, SkinAction.OUTPUT,
        SkinAction.MENU, SkinAction.SHARE, SkinAction.ADD_TO_PLAYLIST, SkinAction.DOWNLOAD, SkinAction.RADIO,
        SkinAction.ARTIST, SkinAction.ALBUM, SkinAction.DETAILS, SkinAction.VIDEO, SkinAction.JAM,
        SkinAction.LYRICS_STYLE, SkinAction.LYRICS_SIZE, SkinAction.LYRICS_OFFSET, SkinAction.LYRICS_SOURCE,
        SkinAction.HOME, SkinAction.STATS, SkinAction.LIBRARY, SkinAction.SEARCH, SkinAction.SETTINGS,
        SkinAction.DOWNLOADS, SkinAction.DISCOVER, SkinAction.QUALITY,
        -> actions.open = action
    }
}

private fun SkinPage.seekBy(seconds: Int) {
    val duration = progressState.value.durationMs
    val target = (player.currentPositionMs() + seconds * 1000L).coerceAtLeast(0L)
    player.seekTo(if (duration > 0L) target.coerceAtMost(duration) else target)
}

// Reads the live volume: quick taps come faster than the page recomposes.
private fun SkinPage.changeVolume(by: Float) = player.setAppVolume(player.state.value.appVolume + by)

/** The app's own sheets and screens behind the page's buttons, opened on the song that played at the tap. */
@Composable
internal fun SkinActionHost(page: SkinPage) {
    val actions = page.actions
    actions.orientation?.let { SkinOrientation(it) }
    actions.command?.let { SkinCommandHost(page, it) }
    val action = actions.open ?: return
    val viewModel = LocalPlayerViewModel.current ?: return
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val player = page.player
    val track = remember(action) { page.track }
    // A sheet that opens another one closes itself afterwards, which must not close the new one.
    val done: () -> Unit = { if (actions.open == action) actions.open = null }
    when (action) {
        SkinAction.SLEEP_TIMER -> ExpressiveModalSheet(
            title = stringResource(R.string.menu_sleep_timer),
            icon = Icons.Rounded.Timer,
            onDismiss = done,
        ) {
            ExpressiveSegmentedGroup {
                SleepMinutes.forEachIndexed { index, minutes ->
                    ExpressiveSegmentedOptionRow(
                        selected = false,
                        position = groupPositionFor(index, SleepMinutes.size),
                        title = if (minutes == 0) stringResource(R.string.menu_timer_off) else stringResource(R.string.menu_timer_minutes, minutes),
                        showSelectionIndicator = false,
                        onClick = {
                            player.setSleepTimerMinutes(minutes)
                            done()
                        },
                    )
                }
            }
        }
        SkinAction.SPEED -> AudioControlsSheet(
            player = player,
            state = page.state,
            onDismiss = done,
            onOpenEqualizer = { actions.open = SkinAction.EQUALIZER },
            onOpenAutoEq = { actions.open = SkinAction.AUTO_EQ },
        )
        SkinAction.EQUALIZER -> EqualizerDialog(onDismiss = done, onOpenAutoEq = { actions.open = SkinAction.AUTO_EQ })
        SkinAction.AUTO_EQ -> AutoEqDialog(onDismiss = done, onOpenGraphicEq = { actions.open = SkinAction.EQUALIZER })
        SkinAction.OUTPUT -> ExpressiveModalSheet(
            title = stringResource(R.string.skin_act_output),
            icon = Icons.Rounded.Cast,
            onDismiss = done,
        ) { PlayerCastMenuRow(player) }
        SkinAction.MENU -> TrackContextMenuSheet(
            target = TrackMenuTarget.Track(track.title, track.artist, ""),
            capabilities = TrackMenuCapabilities(
                showDeleteScrobble = false,
                showRecommendationExclusion = true,
                showPlayAction = false,
            ),
            playableTrack = track,
            onDismiss = done,
            onPlayInLastWave = { player.play(track, sourceLabel = page.state.sourceLabel) },
            skinRows = { dismiss -> SkinMenuRows(page, dismiss) },
        )
        SkinAction.DETAILS -> TrackDetailsSheet(
            title = track.title,
            artist = track.artist,
            album = track.album,
            artworkUrl = track.artworkUrl,
            videoId = track.videoId,
            durationMs = track.durationMs,
            onDismiss = done,
            onPlayTrack = { player.play(track, sourceLabel = page.state.sourceLabel) },
        )
        SkinAction.QUALITY -> SignalPathHost(player, done)
        SkinAction.VIDEO -> SyncedVideoPlayerDialog(track = track, musicPlayer = player, onDismiss = done)
        SkinAction.JAM -> LastWaveJamSheet(onDismiss = done)
        SkinAction.SHARE -> {
            val links: TrackLinkViewModel = hiltViewModel()
            LaunchedEffect(Unit) {
                links.shareYouTubeLink(track.title, track.artist, existingVideoId = track.videoId, url = track.playbackUrl)
                done()
            }
        }
        SkinAction.ADD_TO_PLAYLIST -> {
            val add = LocalAddToPlaylist.current
            LaunchedEffect(Unit) {
                add(track)
                done()
            }
        }
        SkinAction.DOWNLOAD -> {
            val downloads: DownloadMenuViewModel = hiltViewModel()
            val context = LocalContext.current
            LaunchedEffect(Unit) {
                val here = LocalAudioFormats.importedPathOrNull(track.playbackUrl) != null ||
                    downloads.checkStatus(track.title, track.artist) == TrackDownloadStatus.DOWNLOADED
                when {
                    here -> Toast.makeText(context, context.getString(R.string.menu_already_downloaded), Toast.LENGTH_SHORT).show()
                    // The song's menu is where the app asks which quality to take.
                    settings.downloadQuality == DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME -> actions.open = SkinAction.MENU
                    else -> {
                        page.onCollapse()
                        downloads.download(
                            title = track.title, artist = track.artist, album = track.album,
                            artworkUrl = track.artworkUrl, videoId = track.videoId, durationMs = track.durationMs,
                        )
                    }
                }
                done()
            }
        }
        SkinAction.RADIO -> {
            val mixes: StartMixMenuViewModel = hiltViewModel()
            LaunchedEffect(Unit) {
                if (track.mediaType == MediaType.SONG) mixes.startMix(track)
                done()
            }
        }
        SkinAction.ARTIST -> LaunchedEffect(Unit) {
            viewModel.openArtist(track.artist)
            done()
        }
        SkinAction.ALBUM -> LaunchedEffect(Unit) {
            viewModel.openAlbum(track.album?.takeIf { it.isNotBlank() } ?: track.title, track.artist)
            done()
        }
        SkinAction.LYRICS_STYLE -> LyricsStyleDialog(
            currentStyle = settings.lyricsStyle,
            onSelectStyle = {
                viewModel.setLyricsStyle(it)
                done()
            },
            onDismiss = done,
        )
        SkinAction.LYRICS_SIZE -> LyricsSizeDialog(settings.lyricsFontScale, viewModel::setLyricsFontScale, done)
        SkinAction.LYRICS_OFFSET -> SkinLyricsOffset(viewModel, done)
        SkinAction.LYRICS_SOURCE -> SkinLyricsSourcePicker(viewModel, done)
        SkinAction.HOME -> SkinGo(page, done, tab = MainTab.FEED)
        SkinAction.STATS -> SkinGo(page, done, tab = MainTab.STATS)
        SkinAction.LIBRARY -> SkinGo(page, done, tab = MainTab.PLAYLISTS)
        SkinAction.SEARCH -> SkinGo(page, done, route = Screen.Search.createRoute())
        SkinAction.SETTINGS -> SkinGo(page, done, route = Screen.Settings.route)
        SkinAction.DOWNLOADS -> SkinGo(page, done, route = Screen.Downloads.route)
        SkinAction.DISCOVER -> SkinGo(page, done, route = Screen.Discover.route)
        // Done on the spot by [perform].
        SkinAction.PLAY, SkinAction.NEXT, SkinAction.PREVIOUS, SkinAction.SHUFFLE, SkinAction.REPEAT, SkinAction.LIKE,
        SkinAction.LYRICS, SkinAction.QUEUE, SkinAction.COLLAPSE, SkinAction.BACK_10, SkinAction.FORWARD_10,
        SkinAction.BACK_30, SkinAction.FORWARD_30, SkinAction.RESTART, SkinAction.BEST_PART, SkinAction.VOLUME_UP, SkinAction.VOLUME_DOWN,
        SkinAction.MUTE, SkinAction.ROTATE, SkinAction.CLOSE, SkinAction.FULLSCREEN,
        SkinAction.TRANSLATE, SkinAction.ROMANIZE, SkinAction.LYRICS_SHARE, SkinAction.LYRICS_OPTIONS,
        -> Unit
    }
}

/** Closes the player and shows another part of the app. */
@Composable
private fun SkinGo(page: SkinPage, done: () -> Unit, tab: MainTab? = null, route: String? = null) {
    val bridge: AppRouteNavBridge = hiltViewModel()
    LaunchedEffect(Unit) {
        page.onCollapse()
        tab?.let { bridge.routeNavigator.tabRequests.tryEmit(it) }
        route?.let(bridge.routeNavigator::navigateTo)
        done()
    }
}

/** Holds the screen a way up until the page goes away. */
@Composable
private fun SkinOrientation(wanted: Int) {
    val context = LocalContext.current
    val activity = remember(context) {
        generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
    } ?: return
    DisposableEffect(activity) {
        val before = activity.requestedOrientation
        onDispose { activity.requestedOrientation = before }
    }
    LaunchedEffect(activity, wanted) { activity.requestedOrientation = wanted }
}

private val SleepMinutes = listOf(0, 15, 30, 60)

@Composable
internal fun actionLabel(action: SkinAction, page: SkinPage): String = stringResource(
    when (action) {
        SkinAction.PLAY -> if (page.state.isPlaying) R.string.skin_cd_pause else R.string.skin_cd_play
        SkinAction.NEXT -> R.string.desc_next
        SkinAction.PREVIOUS -> R.string.desc_previous
        SkinAction.SHUFFLE -> R.string.desc_shuffle
        SkinAction.REPEAT -> R.string.desc_repeat
        SkinAction.LIKE -> R.string.skin_cd_like
        SkinAction.LYRICS -> R.string.skin_cd_lyrics
        SkinAction.QUEUE -> R.string.skin_cd_queue
        SkinAction.COLLAPSE -> R.string.skin_cd_collapse
        SkinAction.BACK_10 -> R.string.skin_act_back_10
        SkinAction.FORWARD_10 -> R.string.skin_act_forward_10
        SkinAction.BACK_30 -> R.string.skin_act_back_30
        SkinAction.FORWARD_30 -> R.string.skin_act_forward_30
        SkinAction.RESTART -> R.string.skin_act_restart
        SkinAction.BEST_PART -> R.string.player_best_part
        SkinAction.QUALITY -> R.string.signal_title
        SkinAction.VOLUME_UP -> R.string.skin_act_volume_up
        SkinAction.VOLUME_DOWN -> R.string.skin_act_volume_down
        SkinAction.MUTE -> if (page.isOn(action)) R.string.skin_act_unmute else R.string.skin_act_mute
        SkinAction.SLEEP_TIMER -> R.string.menu_sleep_timer
        SkinAction.SPEED -> R.string.skin_act_speed
        SkinAction.EQUALIZER -> R.string.settings_equalizer
        SkinAction.AUTO_EQ -> R.string.autoeq_title
        SkinAction.OUTPUT -> R.string.skin_act_output
        SkinAction.MENU -> R.string.skin_act_menu
        SkinAction.SHARE -> R.string.common_share
        SkinAction.ADD_TO_PLAYLIST -> R.string.menu_quick_add_playlist
        SkinAction.DOWNLOAD -> R.string.details_download
        SkinAction.RADIO -> R.string.menu_start_mix_short
        SkinAction.ARTIST -> R.string.menu_go_to_artist
        SkinAction.ALBUM -> R.string.menu_go_to_album
        SkinAction.DETAILS -> R.string.menu_audio_details
        SkinAction.VIDEO -> R.string.menu_watch_video
        SkinAction.JAM -> R.string.menu_quick_jam
        SkinAction.LYRICS_STYLE -> R.string.skin_act_lyrics_style
        SkinAction.LYRICS_SIZE -> R.string.skin_act_lyrics_size
        SkinAction.LYRICS_OFFSET -> R.string.skin_act_lyrics_offset
        SkinAction.LYRICS_SOURCE -> R.string.ly_source_title
        SkinAction.LYRICS_SHARE -> R.string.lyshare_title
        SkinAction.LYRICS_OPTIONS -> R.string.player_lyrics_options
        SkinAction.TRANSLATE -> R.string.ly_translate_cd
        SkinAction.ROMANIZE -> R.string.ly_romanize_cd
        SkinAction.ROTATE -> R.string.skin_act_rotate
        SkinAction.CLOSE -> R.string.skin_act_close
        SkinAction.FULLSCREEN -> R.string.skin_code_fullscreen
        SkinAction.HOME -> R.string.nav_feed
        SkinAction.STATS -> R.string.nav_stats
        SkinAction.LIBRARY -> R.string.nav_playlists
        SkinAction.SEARCH -> R.string.search_cd
        SkinAction.SETTINGS -> R.string.settings
        SkinAction.DOWNLOADS -> R.string.skin_act_downloads
        SkinAction.DISCOVER -> R.string.skin_act_discover
    },
)

/** LastWave's icon for [action] as things are now. */
internal fun SkinPage.icon(action: SkinAction): ImageVector = when (action) {
    SkinAction.PLAY -> if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
    SkinAction.NEXT -> Icons.Rounded.SkipNext
    SkinAction.PREVIOUS -> Icons.Rounded.SkipPrevious
    SkinAction.SHUFFLE -> Icons.Rounded.Shuffle
    SkinAction.REPEAT -> if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat
    SkinAction.LIKE -> if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder
    SkinAction.LYRICS -> Icons.Rounded.Lyrics
    SkinAction.QUEUE -> Icons.AutoMirrored.Rounded.QueueMusic
    SkinAction.COLLAPSE -> Icons.Rounded.ExpandMore
    SkinAction.BACK_10 -> Icons.Rounded.Replay10
    SkinAction.FORWARD_10 -> Icons.Rounded.Forward10
    SkinAction.BACK_30 -> Icons.Rounded.Replay30
    SkinAction.FORWARD_30 -> Icons.Rounded.Forward30
    SkinAction.RESTART -> Icons.Rounded.RestartAlt
    SkinAction.BEST_PART -> Icons.Rounded.MusicNote
    SkinAction.QUALITY -> qualityGlyph(state)
    SkinAction.VOLUME_UP -> Icons.AutoMirrored.Rounded.VolumeUp
    SkinAction.VOLUME_DOWN -> Icons.AutoMirrored.Rounded.VolumeDown
    SkinAction.MUTE -> if (isOn(action)) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp
    SkinAction.SLEEP_TIMER -> Icons.Rounded.Bedtime
    SkinAction.SPEED -> Icons.Rounded.Speed
    SkinAction.EQUALIZER -> Icons.Rounded.Equalizer
    SkinAction.AUTO_EQ -> Icons.Rounded.Headphones
    SkinAction.OUTPUT -> Icons.Rounded.Cast
    SkinAction.MENU -> Icons.Rounded.MoreVert
    SkinAction.SHARE -> Icons.Rounded.Share
    SkinAction.ADD_TO_PLAYLIST -> Icons.AutoMirrored.Rounded.PlaylistAdd
    SkinAction.DOWNLOAD -> Icons.Rounded.Download
    SkinAction.RADIO -> Icons.Rounded.Radio
    SkinAction.ARTIST -> Icons.Rounded.Person
    SkinAction.ALBUM -> Icons.Rounded.Album
    SkinAction.DETAILS -> Icons.Rounded.Info
    SkinAction.VIDEO -> Icons.Rounded.SmartDisplay
    SkinAction.JAM -> Icons.Rounded.Group
    SkinAction.LYRICS_STYLE -> Icons.Rounded.Palette
    SkinAction.LYRICS_SIZE -> Icons.Rounded.FormatSize
    SkinAction.LYRICS_OFFSET -> Icons.Rounded.Timer
    SkinAction.LYRICS_SOURCE -> Icons.Rounded.Language
    SkinAction.LYRICS_SHARE -> Icons.Rounded.Share
    SkinAction.LYRICS_OPTIONS -> Icons.Rounded.MoreVert
    SkinAction.TRANSLATE -> Icons.Rounded.Translate
    SkinAction.ROMANIZE -> Icons.Rounded.Language
    SkinAction.ROTATE -> Icons.Rounded.ScreenRotation
    SkinAction.CLOSE -> Icons.Rounded.Close
    SkinAction.FULLSCREEN -> Icons.Rounded.Fullscreen
    SkinAction.HOME -> Icons.Rounded.Home
    SkinAction.STATS -> Icons.Rounded.Leaderboard
    SkinAction.LIBRARY -> Icons.Rounded.LibraryMusic
    SkinAction.SEARCH -> Icons.Rounded.Search
    SkinAction.SETTINGS -> Icons.Rounded.Settings
    SkinAction.DOWNLOADS -> Icons.Rounded.DownloadDone
    SkinAction.DISCOVER -> Icons.Rounded.Explore
}

/** The skin's own picture for [action] among its control icons, if it ships one. */
internal fun SkinPage.ownIcon(action: SkinAction): String? = spec.controls.icons[
    when (action) {
        SkinAction.PLAY -> if (state.isPlaying) SkinIcon.PAUSE else SkinIcon.PLAY
        SkinAction.NEXT -> SkinIcon.NEXT
        SkinAction.PREVIOUS -> SkinIcon.PREVIOUS
        SkinAction.SHUFFLE -> SkinIcon.SHUFFLE
        SkinAction.REPEAT -> SkinIcon.REPEAT
        SkinAction.LIKE -> if (isLiked) SkinIcon.LIKED else SkinIcon.LIKE
        SkinAction.LYRICS -> SkinIcon.LYRICS
        SkinAction.QUEUE -> SkinIcon.QUEUE
        SkinAction.COLLAPSE -> SkinIcon.COLLAPSE
        else -> return null
    },
]
