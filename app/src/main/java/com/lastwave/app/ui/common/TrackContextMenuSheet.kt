package com.lastwave.app.ui.common

import com.lastwave.app.ui.skin.SkinCornerShape
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.MusicNote
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.ui.text.style.TextAlign

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.Timer
import com.lastwave.app.ui.skin.SkinAlertDialog as AlertDialog
import com.lastwave.app.ui.common.ExpressiveModalSheet
import com.lastwave.app.ui.common.ExpressiveSegmentedGroup
import com.lastwave.app.ui.common.ExpressiveSegmentedOptionRow
import com.lastwave.app.ui.common.groupPositionFor
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import com.lastwave.app.ui.skin.SkinDropdownMenu as DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import com.lastwave.app.ui.skin.SkinModalBottomSheet as ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import com.lastwave.app.R
import com.lastwave.app.data.local.DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.SleepTimer
import com.lastwave.app.ui.navigation.ArtistAlbumNavigator
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.player.LocalAddToPlaylist
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Which optional rows this instance of the sheet should show — matches the
 *  reference's per-screen menu variance (§1.7 / §6.5 / home.js's reduced
 *  menu): Home and Discover omit Delete Scrobble; Playlist/Search/
 *  Genre Detail include everything. */
data class TrackMenuCapabilities(
    val showDeleteScrobble: Boolean = true,
    val showRecommendationExclusion: Boolean = false,
    val showPlayAction: Boolean = true,
)

sealed interface TrackMenuTarget {
    data class Track(val name: String, val artist: String, val url: String) : TrackMenuTarget
    data class Artist(val name: String, val url: String) : TrackMenuTarget
    data class Album(val name: String, val artist: String, val url: String) : TrackMenuTarget
}

@Composable
internal fun DownloadMenuAction(
    position: GroupPosition? = null,
    label: String? = null,
    downloadQuality: Int,
    downloadTier: String,
    enabled: Boolean,
    onDownload: (Int?) -> Unit,
) {
    var qualityMenuExpanded by remember { mutableStateOf(false) }
    val qualityOptions = listOf(
        28 to stringResource(R.string.menu_quality_atmos),
        27 to "${stringResource(R.string.menu_quality_hires)} (24/192)",
        7 to "${stringResource(R.string.menu_quality_hires)} (24/96)",
        6 to stringResource(R.string.menu_quality_cd),
        5 to stringResource(R.string.menu_quality_standard),
        4 to stringResource(R.string.menu_quality_saver),
        -1 to "${stringResource(R.string.menu_quality_youtube)} Music",
    )
    Box {
        val onClick = {
            if (downloadQuality == DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME) {
                qualityMenuExpanded = true
            } else {
                onDownload(null)
            }
        }
        if (position != null) {
            ClassicMenuActionRow(
                Icons.Rounded.Download,
                label ?: stringResource(R.string.details_download),
                position = position,
                enabled = enabled,
                onClick = onClick,
            )
        } else {
            MenuActionRow(
                Icons.Rounded.Download,
                stringResource(R.string.details_download),
                supportingText = downloadTier,
                enabled = enabled,
                onClick = onClick,
            )
        }
        DropdownMenu(
            expanded = qualityMenuExpanded,
            onDismissRequest = { qualityMenuExpanded = false },
        ) {
            qualityOptions.forEach { (quality, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        qualityMenuExpanded = false
                        onDownload(quality)
                    },
                )
            }
        }
    }
}

/** music.youtube.com rather than youtube.com: if YouTube Music is installed
 *  it's registered as that domain's Android App Link target, so a plain
 *  ACTION_VIEW opens the app directly — no explicit package targeting (and
 *  the manifest <queries> visibility declaration that would need) required.
 *  Falls back to the YouTube Music website when the app isn't installed. */
internal fun openUrl(context: Context, url: String) {
    if (url.isBlank()) return
    try {
        val targetUri = if (url.startsWith("http://") || url.startsWith("https://")) {
            android.net.Uri.parse(url)
        } else {
            android.net.Uri.parse("https://$url")
        }
        context.startActivity(Intent(Intent.ACTION_VIEW, targetUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        // Fallback or handle gracefully
    }
}

internal fun buildLastFmUrl(target: TrackMenuTarget): String {
    return when (target) {
        is TrackMenuTarget.Track -> if (target.url.isNotBlank() && !target.url.startsWith("/")) target.url else try {
            "https://www.last.fm/music/${java.net.URLEncoder.encode(target.artist, "UTF-8")}/_/${java.net.URLEncoder.encode(target.name, "UTF-8")}"
        } catch (e: Exception) { "" }
        is TrackMenuTarget.Artist -> if (target.url.isNotBlank()) target.url else try {
            "https://www.last.fm/music/${java.net.URLEncoder.encode(target.name, "UTF-8")}"
        } catch (e: Exception) { "" }
        is TrackMenuTarget.Album -> if (target.url.isNotBlank()) target.url else try {
            "https://www.last.fm/music/${java.net.URLEncoder.encode(target.artist, "UTF-8")}/${java.net.URLEncoder.encode(target.name, "UTF-8")}"
        } catch (e: Exception) { "" }
    }
}

/** Shared overflow sheet; callbacks keep playback and navigation owned by the caller. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TrackContextMenuSheet(
    target: TrackMenuTarget,
    capabilities: TrackMenuCapabilities,
    playableTrack: PlayableTrack? = null,
    onDismiss: () -> Unit,
    playbackSourceLabel: String = "LastWave",
    onPlayInLastWave: (() -> Unit)? = null,
    onStartMix: ((trackName: String, artistName: String) -> Unit)? = null,
    onExploreGenre: ((genre: String) -> Unit)? = null,
    onDeleteScrobble: ((trackName: String, artistName: String) -> Unit)? = null,
    onRefreshArtwork: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    deleteLocalFile: Boolean = false,
    onRemoveFromQueue: (() -> Unit)? = null,
    canWatchVideo: Boolean = true,
    onWatchVideo: (() -> Unit)? = null,
    /** A skin's own rows, put over the app's; given the sheet's dismiss. */
    skinRows: (@Composable (dismiss: () -> Unit) -> Unit)? = null,
    genreResolverViewModel: GenreRowViewModel = hiltViewModel(),
    startMixViewModel: StartMixMenuViewModel = hiltViewModel(),
    exploreGenreViewModel: ExploreGenreMenuViewModel = hiltViewModel(),
    downloadViewModel: DownloadMenuViewModel = hiltViewModel(),
    artistAlbumViewModel: ArtistAlbumMenuViewModel = hiltViewModel(),
    trackLinkViewModel: TrackLinkViewModel = hiltViewModel(),
    exclusionViewModel: RecommendationExclusionMenuViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val useLegacyTrackMenu by downloadViewModel.useLegacyTrackMenu.collectAsStateWithLifecycle()
    val useMenuBlur by downloadViewModel.useMenuBlur.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = !useLegacyTrackMenu)
    val scope = rememberCoroutineScope()
    var dismissing by remember { mutableStateOf(false) }
    fun dismissMenu() {
        if (dismissing) return
        dismissing = true
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                sheetState.hide()
            } finally {
                onDismiss()
            }
        }
    }
    val musicPlayer = LocalMusicPlayer.current
    val addToPlaylist = LocalAddToPlaylist.current
    var showDetailsSheet by remember { mutableStateOf(false) }
    var showJamSheet by remember { mutableStateOf(false) }
    var showSyncedVideoDialog by remember { mutableStateOf(false) }
    val openSyncedVideo = {
        if (onWatchVideo != null) {
            onWatchVideo()
            dismissMenu()
        } else {
            showSyncedVideoDialog = true
        }
    }
    var showTimerDialog by remember { mutableStateOf(false) }
    var resolvedGenre by remember(target) { mutableStateOf<String?>(null) }
    var resolvingGenre by remember(target) { mutableStateOf(false) }
    val activeDownloads by downloadViewModel.activeDownloads.collectAsStateWithLifecycle()
    val downloadQuality by downloadViewModel.downloadQuality.collectAsStateWithLifecycle()
    val downloadTier = if (downloadQuality == DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME) {
        stringResource(R.string.settings_download_quality_select)
    } else {
        downloadTierForQuality(context, downloadQuality)
    }
    val downloadLabel = remember(downloadQuality) { downloadLabelForQuality(context, downloadQuality) }
    var isDownloaded by remember(target) { mutableStateOf(false) }

    LaunchedEffect(target, activeDownloads) {
        if (target is TrackMenuTarget.Track) {
            isDownloaded = runCatching {
                downloadViewModel.checkStatus(target.name, target.artist)
            }.getOrDefault(TrackDownloadStatus.NOT_DOWNLOADED) == TrackDownloadStatus.DOWNLOADED
        }
    }

    LaunchedEffect(target, playableTrack?.mediaType) {
        if (target is TrackMenuTarget.Track && playableTrack?.mediaType != com.lastwave.app.playback.MediaType.PODCAST_EPISODE) {
            resolvingGenre = true
            resolvedGenre = runCatching { genreResolverViewModel.resolve(target.name, target.artist) }.getOrNull()
            resolvingGenre = false
        }
    }

    fun exploreGenre(genre: String) {
        if (onExploreGenre != null) onExploreGenre(genre)
        else exploreGenreViewModel.explore(genre)
    }

    if (showDetailsSheet && target is TrackMenuTarget.Track) {
        val playable = playableTrack ?: PlayableTrack(title = target.name, artist = target.artist)
        TrackDetailsSheet(
            title = target.name,
            artist = target.artist,
            album = playable.album,
            artworkUrl = playable.artworkUrl,
            videoId = playable.videoId,
            durationMs = playable.durationMs,
            onDismiss = {
                showDetailsSheet = false
                onDismiss()
            },
            onPlayTrack = {
                onPlayInLastWave?.invoke() ?: musicPlayer.play(playable, sourceLabel = playbackSourceLabel)
            },
        )
        return
    }

    if (showSyncedVideoDialog && target is TrackMenuTarget.Track) {
        val playable = playableTrack ?: PlayableTrack(title = target.name, artist = target.artist)
        com.lastwave.app.ui.player.SyncedVideoPlayerDialog(
            track = playable,
            musicPlayer = musicPlayer,
            onDismiss = {
                showSyncedVideoDialog = false
                onDismiss()
            },
        )
        return
    }

    if (showJamSheet) {
        com.lastwave.app.ui.jam.LastWaveJamSheet(
            onDismiss = {
                showJamSheet = false
                onDismiss()
            },
        )
        return
    }

    if (showTimerDialog) {
        var customMinutes by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
        val customDuration = customMinutes.toIntOrNull()?.takeIf { it > 0 }
        var showCustomDialog by remember { mutableStateOf(false) }

        if (showCustomDialog) {
            AlertDialog(
                onDismissRequest = { showCustomDialog = false },
                title = { Text(stringResource(R.string.menu_custom_sleep_timer)) },
                text = {
                    OutlinedTextField(
                        value = customMinutes,
                        onValueChange = { customMinutes = it },
                        label = { Text(stringResource(R.string.menu_minutes)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        isError = customMinutes.isNotEmpty() && customDuration == null,
                        supportingText = {
                            if (customMinutes.isNotEmpty() && customDuration == null) {
                                Text(stringResource(R.string.menu_positive_number))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = customDuration != null,
                        onClick = {
                            customDuration?.let { musicPlayer.setSleepTimerMinutes(it) }
                            onDismiss()
                        },
                    ) { Text(stringResource(R.string.menu_set_timer)) }
                },
                dismissButton = {
                    TextButton(onClick = { showCustomDialog = false }) { Text(stringResource(R.string.common_cancel)) }
                }
            )
        }

        val timerOptions = SleepTimer.MINUTES.toList() + SleepTimer.END_OF_TRACK
        ExpressiveModalSheet(
            title = stringResource(R.string.menu_sleep_timer),
            icon = Icons.Rounded.Timer,
            onDismiss = { showTimerDialog = false },
            headerTrailing = {
                IconButton(
                    onClick = { showCustomDialog = true },
                    modifier = Modifier
                        .size(40.dp)
                        .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.menu_custom_timer),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            },
        ) {
            ExpressiveSegmentedGroup {
                timerOptions.forEachIndexed { index, minutes ->
                    ExpressiveSegmentedOptionRow(
                        selected = false,
                        position = groupPositionFor(index, timerOptions.size),
                        title = when (minutes) {
                            SleepTimer.END_OF_TRACK ->
                                stringResource(R.string.menu_timer_end_of_track)
                            0 -> stringResource(R.string.menu_timer_off)
                            else -> stringResource(R.string.menu_timer_minutes, minutes)
                        },
                        showSelectionIndicator = false,
                        onClick = {
                            if (minutes == SleepTimer.END_OF_TRACK) {
                                musicPlayer.setSleepTimerEndOfTrack()
                            } else {
                                musicPlayer.setSleepTimerMinutes(minutes)
                            }
                            showTimerDialog = false
                            onDismiss()
                        },
                    )
                }
            }
        }
    }

    val sheetShape = if (useLegacyTrackMenu) SkinCornerShape(topStart = 28.dp, topEnd = 28.dp) else SkinCornerShape(topStart = 32.dp, topEnd = 32.dp)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = sheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f),
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        dragHandle = {
            if (useLegacyTrackMenu) {
                Surface(
                    shape = SkinCornerShape(50),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 8.dp)
                        .size(width = 36.dp, height = 4.dp),
                ) {}
            } else {
                BottomSheetDefaults.DragHandle()
            }
        },
    ) {
        EdgeToEdgeDialogWindow(blurBehind = true)
        skinRows?.invoke { dismissMenu() }
        if (useLegacyTrackMenu) {
            ClassicTrackMenuContent(
                target = target,
                playableTrack = playableTrack,
                playbackSourceLabel = playbackSourceLabel,
                capabilities = capabilities,
                musicPlayer = musicPlayer,
                addToPlaylist = addToPlaylist,
                dismissing = dismissing,
                dismissMenu = { dismissMenu() },
                onPlayInLastWave = onPlayInLastWave,
                onStartMix = onStartMix,
                onExploreGenre = onExploreGenre,
                onRefreshArtwork = onRefreshArtwork,
                onRemoveFromPlaylist = onRemoveFromPlaylist,
                deleteLocalFile = deleteLocalFile,
                onRemoveFromQueue = onRemoveFromQueue,
                canWatchVideo = canWatchVideo,
                resolvedGenre = resolvedGenre,
                resolvingGenre = resolvingGenre,
                exploreGenre = { exploreGenre(it) },
                isDownloaded = isDownloaded,
                activeDownloads = activeDownloads,
                downloadLabel = downloadLabel,
                downloadQuality = downloadQuality,
                downloadViewModel = downloadViewModel,
                startMixViewModel = startMixViewModel,
                artistAlbumViewModel = artistAlbumViewModel,
                trackLinkViewModel = trackLinkViewModel,
                exclusionViewModel = exclusionViewModel,
                openDetails = { showDetailsSheet = true },
                openJam = { showJamSheet = true },
                openSyncedVideo = openSyncedVideo,
                openTimer = { showTimerDialog = true },
            )
        } else {
            RedesignedTrackMenuContent(
                target = target,
                playableTrack = playableTrack,
                capabilities = capabilities,
                musicPlayer = musicPlayer,
                addToPlaylist = addToPlaylist,
                dismissing = dismissing,
                dismissMenu = { dismissMenu() },
                onStartMix = onStartMix,
                onRefreshArtwork = onRefreshArtwork,
                onRemoveFromPlaylist = onRemoveFromPlaylist,
                deleteLocalFile = deleteLocalFile,
                onRemoveFromQueue = onRemoveFromQueue,
                canWatchVideo = canWatchVideo,
                resolvedGenre = resolvedGenre,
                resolvingGenre = resolvingGenre,
                exploreGenre = { exploreGenre(it) },
                isDownloaded = isDownloaded,
                activeDownloads = activeDownloads,
                downloadTier = downloadTier,
                downloadQuality = downloadQuality,
                downloadViewModel = downloadViewModel,
                startMixViewModel = startMixViewModel,
                artistAlbumViewModel = artistAlbumViewModel,
                trackLinkViewModel = trackLinkViewModel,
                exclusionViewModel = exclusionViewModel,
                openDetails = { showDetailsSheet = true },
                openJam = { showJamSheet = true },
                openSyncedVideo = openSyncedVideo,
                openTimer = { showTimerDialog = true },
            )
        }
    }
}
