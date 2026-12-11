package com.lastwave.app.ui.common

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
import androidx.compose.material3.IconButton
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
import androidx.compose.material.icons.rounded.Lightbulb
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
import androidx.compose.material3.AlertDialog
import com.lastwave.app.ui.common.ExpressiveModalSheet
import com.lastwave.app.ui.common.ExpressiveSegmentedGroup
import com.lastwave.app.ui.common.ExpressiveSegmentedOptionRow
import com.lastwave.app.ui.common.groupPositionFor
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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

@HiltViewModel
class ArtistAlbumMenuViewModel @Inject constructor(
    private val navigator: ArtistAlbumNavigator,
) : ViewModel() {
    fun openArtist(name: String, browseId: String? = null) {
        navigator.openArtist(name, browseId)
    }

    fun openAlbum(title: String, artist: String = "", browseId: String? = null) {
        navigator.openAlbum(title, artist, browseId)
    }
}

/** Builds similar songs using YouTube Music + Last.fm and switches the queue to
 *  them: the playing song keeps playing and the mix replaces what came after it. */
@HiltViewModel
class StartMixMenuViewModel @Inject constructor(
    private val generateRepository: com.lastwave.app.data.generate.GenerateRepository,
    private val musicPlayer: com.lastwave.app.playback.MusicPlayer,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
) : ViewModel() {
    fun startMix(trackName: String, artistName: String, videoId: String? = null) {
        if (trackName.isBlank() || artistName.isBlank()) return
        viewModelScope.launch {
            runCatching {
                android.widget.Toast.makeText(appContext, com.lastwave.app.util.AppLocaleManager.wrap(appContext).getString(com.lastwave.app.R.string.player_finding_related, (trackName).toString()), android.widget.Toast.LENGTH_SHORT).show()
                val similar = generateRepository.fetchSimilarTracks(
                    track = trackName,
                    artist = artistName,
                    limit = 30,
                    seedVideoId = videoId,
                )
                if (similar.isNotEmpty()) {
                    val playable = similar.map { it.toPlayableTrack() }
                    musicPlayer.replaceUpcoming(playable)
                    android.widget.Toast.makeText(appContext, com.lastwave.app.util.AppLocaleManager.wrap(appContext).getString(com.lastwave.app.R.string.player_queue_mix_count, (playable.size).toString()), android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    android.widget.Toast.makeText(appContext, com.lastwave.app.util.AppLocaleManager.wrap(appContext).getString(com.lastwave.app.R.string.player_no_related), android.widget.Toast.LENGTH_SHORT).show()
                }
            }.onFailure { error ->
                android.util.Log.e("StartMix", "Failed to append mix tracks", error)
            }
        }
    }
}

enum class TrackDownloadStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    DOWNLOADED,
}

@HiltViewModel
class DownloadMenuViewModel @Inject constructor(
    private val downloadManager: com.lastwave.app.data.download.TrackDownloadManager,
    settingsPreferences: com.lastwave.app.data.local.SettingsPreferences,
    private val routeNavigator: com.lastwave.app.ui.navigation.AppRouteNavigator,
) : ViewModel() {
    val activeDownloads = downloadManager.downloads

    /** Mirrors Settings -> Audio & Streaming -> Download Quality so the
     *  3-dot menu label always shows what will actually be downloaded. */
    val downloadQuality = settingsPreferences.settings
        .map { it.downloadQuality }
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), 27)

    val useLegacyTrackMenu = settingsPreferences.settings
        .map { it.useLegacyTrackMenu }
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), false)

    val useMenuBlur = settingsPreferences.settings
        .map { it.useMenuBlur }
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), true)

    suspend fun checkStatus(title: String, artist: String): TrackDownloadStatus {
        if (downloadManager.isDownloading(title, artist)) return TrackDownloadStatus.DOWNLOADING
        if (downloadManager.isTrackDownloaded(title, artist)) return TrackDownloadStatus.DOWNLOADED
        return TrackDownloadStatus.NOT_DOWNLOADED
    }

    fun download(
        title: String,
        artist: String,
        album: String? = null,
        artworkUrl: String? = null,
        videoId: String? = null,
        durationMs: Long? = null,
        qualityOverride: Int? = null,
    ) {
        downloadManager.downloadTrack(
            title = title,
            artist = artist,
            album = album,
            artworkUrl = artworkUrl,
            videoId = videoId,
            durationMs = durationMs,
            qualityOverride = qualityOverride,
        )
        routeNavigator.navigateTo(com.lastwave.app.ui.navigation.Screen.Downloads.route)
    }
}

/** Short label for the configured download tier — must stay in sync with the
 *  Download Quality tiers in SettingsScreen (28/27/7/6/5/4/-1). */
fun downloadLabelForQuality(context: android.content.Context, quality: Int): String =
    context.getString(R.string.menu_download_tier, downloadTierForQuality(context, quality))

private fun downloadTierForQuality(context: android.content.Context, quality: Int): String {
    val tier = when (quality) {
        DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME -> context.getString(R.string.settings_download_quality_select)
        28 -> context.getString(R.string.menu_quality_atmos)
        27, 7 -> context.getString(R.string.menu_quality_hires)
        6 -> context.getString(R.string.menu_quality_cd)
        5 -> context.getString(R.string.menu_quality_standard)
        4 -> context.getString(R.string.menu_quality_saver)
        -1 -> context.getString(R.string.menu_quality_youtube)
        else -> context.getString(R.string.menu_quality_hires)
    }
    return tier
}

@Composable
private fun DownloadMenuAction(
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

/** Same idea, for the Genre row — every caller (Home, Discover, Playlist,
 *  Search) gets "tap the genre to open it in Genres" for free, without
 *  each of them needing to pass onExploreGenre + a NavController down
 *  through their own screen. */
@HiltViewModel
class ExploreGenreMenuViewModel @Inject constructor(private val genreExplorer: com.lastwave.app.ui.genres.GenreExplorer) : ViewModel() {
    fun explore(genre: String) {
        genreExplorer.explore(genre)
    }
}

internal fun extractYouTubeVideoId(urlOrId: String?): String? {
    val trimmed = urlOrId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    fun String.validVideoIdOrNull() = takeIf { matches(Regex("^[a-zA-Z0-9_-]{11}$")) }
    trimmed.validVideoIdOrNull()?.let { return it }
    return try {
        val uri = android.net.Uri.parse(trimmed)
        val host = uri.host?.lowercase().orEmpty()
        if (host == "youtu.be" || host.endsWith(".youtu.be")) {
            uri.pathSegments.firstOrNull()?.validVideoIdOrNull()
        } else if (host == "youtube.com" || host.endsWith(".youtube.com")) {
            uri.getQueryParameter("v")?.validVideoIdOrNull()
                ?: uri.pathSegments.let { segments ->
                    val idx = segments.indexOf("shorts").takeIf { it != -1 }
                        ?: segments.indexOf("embed").takeIf { it != -1 }
                        ?: segments.indexOf("v").takeIf { it != -1 }
                    if (idx != null && idx + 1 < segments.size) segments[idx + 1].validVideoIdOrNull() else null
                }
        } else null
    } catch (_: Exception) {
        null
    }
}

internal fun youTubeMusicWatchUrl(videoId: String): String =
    "https://music.youtube.com/watch?v=$videoId"

internal fun youTubeMusicSearchUrl(title: String, artist: String): String {
    val query = "$title $artist".trim()
    val encoded = java.net.URLEncoder.encode(query, "UTF-8")
    return "https://music.youtube.com/search?q=$encoded"
}

@HiltViewModel
class TrackLinkViewModel @Inject constructor(
    private val innerTube: com.lastwave.app.data.music.InnerTubeMusicApi,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
) : ViewModel() {
    fun copyYouTubeLink(
        title: String,
        artist: String,
        existingVideoId: String?,
        url: String?,
    ) {
        resolveYouTubeLink(title, artist, existingVideoId, url, ::copyToClipboard)
    }

    fun shareYouTubeLink(
        title: String,
        artist: String,
        existingVideoId: String?,
        url: String?,
    ) {
        resolveYouTubeLink(title, artist, existingVideoId, url) { link ->
            val shareText = listOf("$title\n$artist".trim(), link).joinToString("\n")
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            appContext.startActivity(
                Intent.createChooser(shareIntent, appContext.getString(R.string.common_share))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    private fun resolveYouTubeLink(
        title: String,
        artist: String,
        existingVideoId: String?,
        url: String?,
        onResolved: (String) -> Unit,
    ) {
        val directId = extractYouTubeVideoId(existingVideoId) ?: extractYouTubeVideoId(url)
        if (directId != null) {
            onResolved(youTubeMusicWatchUrl(directId))
            return
        }
        viewModelScope.launch {
            val link = runCatching {
                currentCoroutineContext().ensureActive()
                innerTube.findBestMatchOrNull(title, artist, prefetchStreams = false)
                    ?.videoId?.let(::extractYouTubeVideoId)
                    ?.let(::youTubeMusicWatchUrl)
                    ?: youTubeMusicSearchUrl(title, artist)
            }.getOrElse {
                currentCoroutineContext().ensureActive()
                youTubeMusicSearchUrl(title, artist)
            }
            onResolved(link)
        }
    }

    private fun copyToClipboard(link: String) {
        val clipboard = appContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        val clip = android.content.ClipData.newPlainText("YouTube Music Link", link)
        clipboard?.setPrimaryClip(clip)
        android.widget.Toast.makeText(appContext, appContext.getString(R.string.link_copied), android.widget.Toast.LENGTH_SHORT).show()
    }
}

/** music.youtube.com rather than youtube.com: if YouTube Music is installed
 *  it's registered as that domain's Android App Link target, so a plain
 *  ACTION_VIEW opens the app directly — no explicit package targeting (and
 *  the manifest <queries> visibility declaration that would need) required.
 *  Falls back to the YouTube Music website when the app isn't installed. */
private fun openUrl(context: Context, url: String) {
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

private fun buildLastFmUrl(target: TrackMenuTarget): String {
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
    onRemoveFromQueue: (() -> Unit)? = null,
    canWatchVideo: Boolean = true,
    onWatchVideo: (() -> Unit)? = null,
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
    var showBehindSheet by remember { mutableStateOf(false) }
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

    if (showBehindSheet && target is TrackMenuTarget.Track) {
        com.lastwave.app.ui.behind.BehindTheSongSheet(
            track = playableTrack ?: PlayableTrack(title = target.name, artist = target.artist),
            onDismiss = {
                showBehindSheet = false
                onDismiss()
            },
        )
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

        val timerOptions = listOf(0, 15, 30, 60)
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
                        title = if (minutes == 0) {
                            stringResource(R.string.menu_timer_off)
                        } else {
                            stringResource(R.string.menu_timer_minutes, minutes)
                        },
                        showSelectionIndicator = false,
                        onClick = {
                            musicPlayer.setSleepTimerMinutes(minutes)
                            showTimerDialog = false
                            onDismiss()
                        },
                    )
                }
            }
        }
    }

    val sheetShape = if (useLegacyTrackMenu) RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp) else RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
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
                    shape = RoundedCornerShape(50),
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
                openBehind = { showBehindSheet = true },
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
                openBehind = { showBehindSheet = true },
                openJam = { showJamSheet = true },
                openSyncedVideo = openSyncedVideo,
                openTimer = { showTimerDialog = true },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.RedesignedTrackMenuContent(
    target: TrackMenuTarget,
    playableTrack: PlayableTrack?,
    capabilities: TrackMenuCapabilities,
    musicPlayer: MusicPlayer,
    addToPlaylist: (PlayableTrack) -> Unit,
    dismissing: Boolean,
    dismissMenu: () -> Unit,
    onStartMix: ((String, String) -> Unit)?,
    onRefreshArtwork: (() -> Unit)?,
    onRemoveFromPlaylist: (() -> Unit)?,
    onRemoveFromQueue: (() -> Unit)?,
    canWatchVideo: Boolean,
    resolvedGenre: String?,
    resolvingGenre: Boolean,
    exploreGenre: (String) -> Unit,
    isDownloaded: Boolean,
    activeDownloads: Map<String, com.lastwave.app.data.download.DownloadProgress>,
    downloadTier: String,
    downloadQuality: Int,
    downloadViewModel: DownloadMenuViewModel,
    startMixViewModel: StartMixMenuViewModel,
    artistAlbumViewModel: ArtistAlbumMenuViewModel,
    trackLinkViewModel: TrackLinkViewModel,
    exclusionViewModel: RecommendationExclusionMenuViewModel,
    openDetails: () -> Unit,
    openBehind: () -> Unit = {},
    openJam: () -> Unit,
    openSyncedVideo: () -> Unit,
    openTimer: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Column(
            modifier = Modifier
                .fillMaxWidth()
                .adaptiveContentWidth(maxWidth = 600.dp)
                .align(Alignment.CenterHorizontally)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 16.dp + safeDrawingBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (target is TrackMenuTarget.Track) {
                val t = target
                val playable = playableTrack ?: PlayableTrack(title = t.name, artist = t.artist)
                val isSong = playable.mediaType == com.lastwave.app.playback.MediaType.SONG
                val isLocalFile = com.lastwave.app.data.generate.LocalAudioFormats
                    .importedPathOrNull(playable.playbackUrl) != null
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ArtworkImage(
                            name = t.name,
                            artist = t.artist,
                            embeddedUrl = playable.artworkUrl,
                            fallbackIcon = Icons.Rounded.MusicNote,
                            modifier = Modifier.size(56.dp).clip(MaterialTheme.shapes.medium),
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                            if (t.artist.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(t.artist, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    val albumText = playable.album?.takeIf { it.isNotBlank() }
                    val genre = resolvedGenre?.trim()
                    val hasGenre = !genre.isNullOrBlank() && !genre.equals("unknown", ignoreCase = true)
                    if ((isSong && albumText != null) || resolvingGenre || hasGenre) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (isSong && albumText != null) {
                                MenuMetadataAction(Icons.Rounded.Album, albumText, menuEnabled = !dismissing) {
                                    artistAlbumViewModel.openAlbum(albumText, playable.artist.ifBlank { t.artist })
                                    dismissMenu()
                                }
                            }
                            if (resolvingGenre || hasGenre) {
                                MenuMetadataAction(
                                    icon = Icons.Rounded.Sell,
                                    label = if (resolvingGenre) stringResource(R.string.menu_resolving_genre) else genre!!,
                                    loading = resolvingGenre,
                                    enabled = !resolvingGenre && hasGenre,
                                    menuEnabled = !dismissing,
                                ) {
                                    exploreGenre(genre!!)
                                    dismissMenu()
                                }
                            }
                        }
                    }
                }
                if (isSong) StartMixCard(enabled = !dismissing) {
                    if (onStartMix != null) onStartMix(t.name, t.artist)
                    else startMixViewModel.startMix(t.name, t.artist, playable.videoId)
                    dismissMenu()
                }
                QuickActionsRow(
                    enabled = !dismissing,
                    onJam = openJam,
                    onPlayNext = { musicPlayer.playNext(playable); dismissMenu() },
                    onAddToPlaylist = { addToPlaylist(playable); dismissMenu() },
                )
                val actions = buildList<@Composable () -> Unit> {
                    // Row 1: Sleep timer | Add to queue
                    add {
                        MenuActionRow(Icons.Rounded.Timer, stringResource(R.string.menu_sleep_timer), enabled = !dismissing) {
                            openTimer()
                        }
                    }
                    add {
                        MenuActionRow(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.menu_add_queue), enabled = !dismissing) {
                            musicPlayer.addToQueue(playable)
                            dismissMenu()
                        }
                    }

                    // Row 2: Download | Copy song
                    val downloadKey = com.lastwave.app.data.download.TrackDownloadManager.makeDownloadKey(t.name, t.artist)
                    val isDownloading = activeDownloads[downloadKey]?.let { !it.isFinished } == true
                    if (!isLocalFile && playable.internalTrackId?.startsWith("jf:") != true) {
                        add {
                            when {
                                isDownloaded -> MenuActionRow(
                                    Icons.Rounded.CheckCircle, stringResource(R.string.menu_downloaded),
                                    enabled = !dismissing,
                                ) {
                                    android.widget.Toast.makeText(context, context.getString(R.string.menu_already_downloaded),
                                        android.widget.Toast.LENGTH_SHORT).show()
                                    dismissMenu()
                                }
                                isDownloading -> MenuActionRow(
                                    Icons.Rounded.Download, stringResource(R.string.menu_downloading),
                                    enabled = !dismissing,
                                ) {
                                    android.widget.Toast.makeText(context, context.getString(R.string.menu_download_progress),
                                        android.widget.Toast.LENGTH_SHORT).show()
                                    dismissMenu()
                                }
                                else -> DownloadMenuAction(
                                    downloadQuality = downloadQuality,
                                    downloadTier = downloadTier,
                                    enabled = !dismissing,
                                ) { qualityOverride ->
                                    downloadViewModel.download(
                                        title = t.name, artist = t.artist, album = playable.album,
                                        artworkUrl = playable.artworkUrl, videoId = playable.videoId,
                                        durationMs = playable.durationMs,
                                        qualityOverride = qualityOverride,
                                    )
                                    dismissMenu()
                                }
                            }
                        }
                    } else {
                        add {
                            MenuActionRow(Icons.Rounded.PlaylistAdd, stringResource(R.string.local_add_to_playlist), enabled = !dismissing) {
                                addToPlaylist(playable)
                                dismissMenu()
                            }
                        }
                    }
                    add {
                        MenuActionRow(Icons.Rounded.ContentCopy, stringResource(R.string.menu_copy_song), enabled = !dismissing) {
                            clipboard.setText(AnnotatedString(t.name + " \u2014 " + t.artist))
                            android.widget.Toast.makeText(context, context.getString(R.string.song_copied), android.widget.Toast.LENGTH_SHORT).show()
                            dismissMenu()
                        }
                    }

                    // Go to Artist | Go to Album
                    add {
                        MenuActionRow(Icons.Rounded.Person, stringResource(R.string.menu_go_to_artist), enabled = !dismissing) {
                            val artist = t.artist.ifBlank { playable.artist }
                            if (artist.isNotBlank()) artistAlbumViewModel.openArtist(artist)
                            dismissMenu()
                        }
                    }
                    add {
                        MenuActionRow(Icons.Rounded.Album, stringResource(R.string.menu_go_to_album), enabled = !dismissing) {
                            val album = playable.album?.takeIf { it.isNotBlank() } ?: t.name
                            val artist = t.artist.ifBlank { playable.artist }
                            artistAlbumViewModel.openAlbum(album, artist)
                            dismissMenu()
                        }
                    }

                    if (isSong && canWatchVideo) {
                        add {
                            MenuActionRow(
                                icon = Icons.Rounded.SmartDisplay,
                                label = stringResource(R.string.menu_watch_video),
                                enabled = !dismissing,
                            ) {
                                openSyncedVideo()
                            }
                        }
                    }
                    jellyMenuRows(playable, t.name, t.artist, isSong, isLocalFile).forEach { r ->
                        add { MenuActionRow(r.icon, r.label, enabled = !dismissing) { r.onClick(); dismissMenu() } }
                    }
                    add {
                        MenuActionRow(
                            icon = Icons.Rounded.Share,
                            label = stringResource(R.string.common_share),
                            enabled = !dismissing,
                        ) {
                            trackLinkViewModel.shareYouTubeLink(
                                title = t.name,
                                artist = t.artist,
                                existingVideoId = playable.videoId,
                                url = t.url ?: playable.playbackUrl,
                            )
                            dismissMenu()
                        }
                    }
                }
                MenuActionGrid(actions)
                MenuActionGrid(maxColumns = 1, actions = buildList<@Composable () -> Unit> {
                    if (onRefreshArtwork != null) add {
                        MenuActionRow(Icons.Rounded.Refresh, stringResource(R.string.menu_refresh_artwork), quiet = true, enabled = !dismissing) {
                            onRefreshArtwork()
                            dismissMenu()
                        }
                    }
                    add {
                        MenuActionRow(Icons.Rounded.Info, stringResource(R.string.menu_audio_details), quiet = true, enabled = !dismissing) {
                            openDetails()
                        }
                    }
                    if (isSong) add {
                        MenuActionRow(Icons.Rounded.Lightbulb, "Behind the song", quiet = true, enabled = !dismissing) {
                            openBehind()
                        }
                    }
                    if (isSong) add {
                        MenuActionRow(Icons.Rounded.Lightbulb, "View lyrics", quiet = true, enabled = !dismissing) {
                            com.lastwave.app.ui.lyricsonly.JwLyricsOnly.open(playable); dismissMenu()
                        }
                    }
                    if (isSong) add {
                        MenuActionRow(Icons.Rounded.Share, "Share song link", quiet = true, enabled = !dismissing) {
                            ShareSongLink.share(context, playable.title, playable.artist); dismissMenu()
                        }
                    }
                    if (capabilities.showRecommendationExclusion && !isLocalFile && isSong) add {
                        MenuActionRow(Icons.Rounded.ThumbDown, stringResource(R.string.menu_dont_recommend), quiet = true, enabled = !dismissing) {
                            exclusionViewModel.exclude(playable)
                            dismissMenu()
                        }
                    }
                    if (onRemoveFromPlaylist != null) add {
                        MenuActionRow(Icons.Rounded.Delete, stringResource(R.string.menu_remove_from_playlist), danger = true, enabled = !dismissing) {
                            onRemoveFromPlaylist()
                            dismissMenu()
                        }
                    }
                    if (onRemoveFromQueue != null) add {
                        MenuActionRow(Icons.Rounded.Delete, stringResource(R.string.menu_remove_from_queue), danger = true, enabled = !dismissing) {
                            onRemoveFromQueue()
                            dismissMenu()
                        }
                    }
                })
            } else if (target is TrackMenuTarget.Artist) {
                MenuActionGrid(maxColumns = 1, actions = listOf<@Composable () -> Unit>(
                    {
                        MenuActionRow(Icons.Rounded.Person, stringResource(R.string.menu_view_artist), enabled = !dismissing) {
                            artistAlbumViewModel.openArtist(target.name)
                            dismissMenu()
                        }
                    },
                    {
                        MenuActionRow(Icons.Rounded.Language, stringResource(R.string.menu_open_lastfm), enabled = !dismissing) {
                            openUrl(context, buildLastFmUrl(target))
                            dismissMenu()
                        }
                    },
                ))
            } else if (target is TrackMenuTarget.Album) {
                MenuActionGrid(maxColumns = 1, actions = buildList<@Composable () -> Unit> {
                    add {
                        MenuActionRow(Icons.Rounded.Album, stringResource(R.string.menu_view_album), enabled = !dismissing) {
                            artistAlbumViewModel.openAlbum(target.name, target.artist)
                            dismissMenu()
                        }
                    }
                    if (target.artist.isNotBlank()) add {
                        MenuActionRow(Icons.Rounded.Person, stringResource(R.string.menu_view_artist_name, target.artist), enabled = !dismissing) {
                            artistAlbumViewModel.openArtist(target.artist)
                            dismissMenu()
                        }
                    }
                    add {
                        MenuActionRow(Icons.Rounded.Language, stringResource(R.string.menu_open_lastfm), enabled = !dismissing) {
                            openUrl(context, buildLastFmUrl(target))
                            dismissMenu()
                        }
                    }
                })
            }
        }
}

@Composable
private fun ColumnScope.ClassicTrackMenuContent(
    target: TrackMenuTarget,
    playableTrack: PlayableTrack?,
    playbackSourceLabel: String,
    capabilities: TrackMenuCapabilities,
    musicPlayer: MusicPlayer,
    addToPlaylist: (PlayableTrack) -> Unit,
    dismissing: Boolean,
    dismissMenu: () -> Unit,
    onPlayInLastWave: (() -> Unit)?,
    onStartMix: ((String, String) -> Unit)?,
    onExploreGenre: ((String) -> Unit)?,
    onRefreshArtwork: (() -> Unit)?,
    onRemoveFromPlaylist: (() -> Unit)?,
    onRemoveFromQueue: (() -> Unit)?,
    canWatchVideo: Boolean,
    resolvedGenre: String?,
    resolvingGenre: Boolean,
    exploreGenre: (String) -> Unit,
    isDownloaded: Boolean,
    activeDownloads: Map<String, com.lastwave.app.data.download.DownloadProgress>,
    downloadLabel: String,
    downloadQuality: Int,
    downloadViewModel: DownloadMenuViewModel,
    startMixViewModel: StartMixMenuViewModel,
    artistAlbumViewModel: ArtistAlbumMenuViewModel,
    trackLinkViewModel: TrackLinkViewModel,
    exclusionViewModel: RecommendationExclusionMenuViewModel,
    openDetails: () -> Unit,
    openBehind: () -> Unit = {},
    openJam: () -> Unit,
    openSyncedVideo: () -> Unit,
    openTimer: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .adaptiveContentWidth(maxWidth = 600.dp)
            .align(Alignment.CenterHorizontally)
            .padding(horizontal = 14.dp)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp + safeDrawingBottomPadding()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (target is TrackMenuTarget.Track) {
            val t = target
            val playable = playableTrack ?: PlayableTrack(title = t.name, artist = t.artist)
            val isSong = playable.mediaType == com.lastwave.app.playback.MediaType.SONG
            if (isSong) ClassicStartMixCard(enabled = !dismissing) {
                if (onStartMix != null) onStartMix(t.name, t.artist)
                else startMixViewModel.startMix(t.name, t.artist, playable.videoId)
                dismissMenu()
            }
            ClassicQuickActionsRow(
                enabled = !dismissing,
                onJam = openJam,
                onPlayNext = { musicPlayer.playNext(playable); dismissMenu() },
                onAddToPlaylist = { addToPlaylist(playable); dismissMenu() },
            )
            val isLocalFile = com.lastwave.app.data.generate.LocalAudioFormats.importedPathOrNull(playable.playbackUrl) != null
            val rows = buildList<@Composable (GroupPosition) -> Unit> {
                val genre = resolvedGenre?.trim()
                val hasGenre = !genre.isNullOrBlank() && !genre.equals("unknown", ignoreCase = true)
                if (resolvingGenre || hasGenre) {
                    add { pos ->
                        ClassicMenuInfoRow(
                            icon = Icons.Rounded.Sell,
                            text = if (resolvingGenre) stringResource(R.string.menu_resolving_genre) else stringResource(
                                R.string.menu_genre_value,
                                genre ?: "",
                            ),
                            loading = resolvingGenre,
                            position = pos,
                            enabled = !dismissing,
                            onClick = if (!resolvingGenre && hasGenre) {
                                { exploreGenre(genre!!); dismissMenu() }
                            } else null,
                        )
                    }
                }
                if (isSong && canWatchVideo) {
                    add { pos ->
                        ClassicMenuActionRow(
                            icon = Icons.Rounded.SmartDisplay,
                            label = stringResource(R.string.menu_watch_video),
                            position = pos,
                            enabled = !dismissing,
                        ) {
                            openSyncedVideo()
                        }
                    }
                }
                jellyMenuRows(playable, t.name, t.artist, isSong, isLocalFile).forEach { r ->
                    add { pos -> ClassicMenuActionRow(r.icon, r.label, position = pos, enabled = !dismissing) { r.onClick(); dismissMenu() } }
                }
                add { pos ->
                    ClassicMenuActionRow(
                        icon = Icons.Rounded.Share,
                        label = stringResource(R.string.common_share),
                        position = pos,
                        enabled = !dismissing,
                    ) {
                        trackLinkViewModel.shareYouTubeLink(
                            title = t.name,
                            artist = t.artist,
                            existingVideoId = playable.videoId,
                            url = t.url ?: playable.playbackUrl,
                        )
                        dismissMenu()
                    }
                }
                if (isLocalFile) {
                    add { pos ->
                        ClassicMenuActionRow(
                            Icons.Rounded.PlaylistAdd,
                            stringResource(R.string.local_add_to_playlist),
                            position = pos,
                            enabled = !dismissing,
                        ) {
                            addToPlaylist(playable)
                            dismissMenu()
                        }
                    }
                }
                val downloadKey = com.lastwave.app.data.download.TrackDownloadManager.makeDownloadKey(t.name, t.artist)
                val isDownloading = activeDownloads[downloadKey]?.let { !it.isFinished } == true
                if (!isLocalFile && playable.internalTrackId?.startsWith("jf:") != true) add { pos ->
                    when {
                        isDownloaded -> {
                            ClassicMenuActionRow(Icons.Rounded.CheckCircle, stringResource(R.string.menu_downloaded), position = pos, enabled = !dismissing) {
                                android.widget.Toast.makeText(
                                    context,
                                    context.getString(R.string.menu_already_downloaded),
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                                dismissMenu()
                            }
                        }
                        isDownloading -> {
                            ClassicMenuActionRow(Icons.Rounded.Download, stringResource(R.string.menu_downloading), position = pos, enabled = !dismissing) {
                                android.widget.Toast.makeText(
                                    context,
                                    context.getString(R.string.menu_download_progress),
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                                dismissMenu()
                            }
                        }
                        else -> {
                            DownloadMenuAction(
                                position = pos,
                                label = downloadLabel,
                                downloadQuality = downloadQuality,
                                downloadTier = downloadTierForQuality(context, downloadQuality),
                                enabled = !dismissing,
                            ) { qualityOverride ->
                                downloadViewModel.download(
                                    title = t.name,
                                    artist = t.artist,
                                    album = playable.album,
                                    artworkUrl = playable.artworkUrl,
                                    videoId = playable.videoId,
                                    durationMs = playable.durationMs,
                                    qualityOverride = qualityOverride,
                                )
                                dismissMenu()
                            }
                        }
                    }
                }
                if (capabilities.showPlayAction) {
                    add { pos ->
                        ClassicMenuActionRow(
                            icon = Icons.Rounded.PlayCircle,
                            label = stringResource(R.string.menu_quick_play),
                            position = pos,
                            enabled = !dismissing,
                        ) {
                            onPlayInLastWave?.invoke() ?: musicPlayer.play(playable, sourceLabel = playbackSourceLabel)
                            dismissMenu()
                        }
                    }
                }
                add { pos ->
                    ClassicMenuActionRow(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.menu_add_queue), position = pos, enabled = !dismissing) {
                        musicPlayer.addToQueue(playable)
                        dismissMenu()
                    }
                }
                add { pos ->
                    ClassicMenuActionRow(Icons.Rounded.Timer, stringResource(R.string.menu_sleep_timer), position = pos, enabled = !dismissing) {
                        openTimer()
                    }
                }
                add { pos ->
                    ClassicMenuActionRow(Icons.Rounded.Person, stringResource(R.string.menu_go_to_artist), position = pos, enabled = !dismissing) {
                        val artist = t.artist.ifBlank { playable.artist }
                        if (artist.isNotBlank()) artistAlbumViewModel.openArtist(artist)
                        dismissMenu()
                    }
                }
                add { pos ->
                    ClassicMenuActionRow(Icons.Rounded.Album, stringResource(R.string.menu_go_to_album), position = pos, enabled = !dismissing) {
                        val album = playable.album?.takeIf { it.isNotBlank() } ?: t.name
                        val artist = t.artist.ifBlank { playable.artist }
                        artistAlbumViewModel.openAlbum(album, artist)
                        dismissMenu()
                    }
                }
                if (onRefreshArtwork != null) {
                    add { pos -> ClassicMenuActionRow(Icons.Rounded.Refresh, stringResource(R.string.menu_refresh_artwork), position = pos, enabled = !dismissing) { onRefreshArtwork(); dismissMenu() } }
                }
                add { pos ->
                    ClassicMenuActionRow(
                        icon = Icons.Rounded.ContentCopy,
                        label = stringResource(R.string.menu_copy_song),
                        position = pos,
                        enabled = !dismissing,
                    ) {
                        clipboard.setText(AnnotatedString(t.name + " \u2014 " + t.artist))
                        Toast.makeText(context, context.getString(R.string.song_copied), Toast.LENGTH_SHORT).show()
                        dismissMenu()
                    }
                }
                add { pos ->
                    ClassicMenuActionRow(Icons.Rounded.Info, stringResource(R.string.menu_details_specs), position = pos, enabled = !dismissing) {
                        openDetails()
                    }
                }
                if (isSong) {
                    add { pos ->
                        ClassicMenuActionRow(Icons.Rounded.Lightbulb, "Behind the song", position = pos, enabled = !dismissing) {
                            openBehind()
                        }
                    }
                }
                if (isSong) {
                    add { pos ->
                        ClassicMenuActionRow(Icons.Rounded.Lightbulb, "View lyrics", position = pos, enabled = !dismissing) {
                            com.lastwave.app.ui.lyricsonly.JwLyricsOnly.open(playable); dismissMenu()
                        }
                    }
                }
                if (isSong) {
                    add { pos ->
                        ClassicMenuActionRow(Icons.Rounded.Share, "Share song link", position = pos, enabled = !dismissing) {
                            ShareSongLink.share(context, playable.title, playable.artist); dismissMenu()
                        }
                    }
                }
                if (capabilities.showRecommendationExclusion && !isLocalFile && isSong) {
                    add { pos ->
                        ClassicMenuActionRow(Icons.Rounded.ThumbDown, stringResource(R.string.menu_dont_recommend), position = pos, enabled = !dismissing) {
                            exclusionViewModel.exclude(playable)
                            dismissMenu()
                        }
                    }
                }
                if (onRemoveFromPlaylist != null) {
                    add { pos ->
                        ClassicMenuActionRow(Icons.Rounded.Delete, stringResource(R.string.menu_remove_from_playlist), danger = true, position = pos, enabled = !dismissing) {
                            onRemoveFromPlaylist()
                            dismissMenu()
                        }
                    }
                }
                if (onRemoveFromQueue != null) {
                    add { pos ->
                        ClassicMenuActionRow(Icons.Rounded.Delete, stringResource(R.string.menu_remove_from_queue), danger = true, position = pos, enabled = !dismissing) {
                            onRemoveFromQueue()
                            dismissMenu()
                        }
                    }
                }
            }
            ExpressiveGroup(rowCount = rows.size) { index, position -> rows[index](position) }
        } else if (target is TrackMenuTarget.Artist) {
            val rows = buildList<@Composable (GroupPosition) -> Unit> {
                add { pos ->
                    ClassicMenuActionRow(Icons.Rounded.Person, stringResource(R.string.menu_view_artist), position = pos, enabled = !dismissing) {
                        artistAlbumViewModel.openArtist(target.name)
                        dismissMenu()
                    }
                }
                add { pos ->
                    ClassicMenuActionRow(Icons.Rounded.Language, stringResource(R.string.menu_open_lastfm), position = pos, enabled = !dismissing) {
                        openUrl(context, buildLastFmUrl(target))
                        dismissMenu()
                    }
                }
            }
            ExpressiveGroup(rowCount = rows.size) { index, position -> rows[index](position) }
        } else if (target is TrackMenuTarget.Album) {
            val rows = buildList<@Composable (GroupPosition) -> Unit> {
                add { pos ->
                    ClassicMenuActionRow(Icons.Rounded.Album, stringResource(R.string.menu_view_album), position = pos, enabled = !dismissing) {
                        artistAlbumViewModel.openAlbum(target.name, target.artist)
                        dismissMenu()
                    }
                }
                if (target.artist.isNotBlank()) {
                    add { pos ->
                        ClassicMenuActionRow(Icons.Rounded.Person, stringResource(R.string.menu_view_artist_name, target.artist), position = pos, enabled = !dismissing) {
                            artistAlbumViewModel.openArtist(target.artist)
                            dismissMenu()
                        }
                    }
                }
                add { pos ->
                    ClassicMenuActionRow(Icons.Rounded.Language, stringResource(R.string.menu_open_lastfm), position = pos, enabled = !dismissing) {
                        openUrl(context, buildLastFmUrl(target))
                        dismissMenu()
                    }
                }
            }
            ExpressiveGroup(rowCount = rows.size) { index, position -> rows[index](position) }
        }
    }
}

@Composable
private fun ClassicStartMixCard(enabled: Boolean = true, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    Card(
        onClick = onClick,
        enabled = enabled,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(22.dp),
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .expressivePressScale(interactionSource, targetScale = 0.98f),
    ) {
        Row(
            Modifier.padding(horizontal = 18.dp, vertical = 10.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onPrimary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Shuffle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(16.dp))
            Text(
                stringResource(R.string.menu_start_mix),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ClassicQuickActionsRow(
    enabled: Boolean = true,
    onJam: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToPlaylist: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ClassicQuickActionCard(Icons.Rounded.Group, stringResource(R.string.menu_quick_jam), Modifier.weight(1f), enabled, onJam)
        ClassicQuickActionCard(Icons.Rounded.QueuePlayNext, stringResource(R.string.menu_quick_play_next), Modifier.weight(1f), enabled, onPlayNext)
        ClassicQuickActionCard(Icons.Rounded.PlaylistAdd, stringResource(R.string.menu_quick_add_playlist), Modifier.weight(1f), enabled, onAddToPlaylist)
    }
}

@Composable
private fun ClassicQuickActionCard(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Card(
        onClick = onClick,
        enabled = enabled,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(22.dp),
        interactionSource = interactionSource,
        modifier = modifier.expressivePressScale(interactionSource, targetScale = 0.98f),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ClassicMenuActionRow(
    icon: ImageVector,
    label: String,
    danger: Boolean = false,
    position: GroupPosition = GroupPosition.SINGLE,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val contentColor = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val badgeColor = if (danger) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
    val badgeContentColor = if (danger) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer

    Card(
        onClick = onClick,
        enabled = enabled,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = groupShape(position),
        interactionSource = interactionSource,
        modifier = Modifier.fillMaxWidth().expressivePressScale(interactionSource, targetScale = 0.98f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(badgeColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = badgeContentColor, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(16.dp))
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ClassicMenuInfoRow(
    icon: ImageVector,
    text: String,
    loading: Boolean,
    position: GroupPosition = GroupPosition.SINGLE,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    Card(
        onClick = onClick ?: {},
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = groupShape(position),
        enabled = enabled && onClick != null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            if (loading) {
                ExpressiveInlineLoadingIndicator(
                    modifier = Modifier.padding(start = 8.dp),
                    size = 14.dp,
                    strokeWidth = 2.dp,
                )
            } else if (onClick != null) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
            }
        }
    }
}




@Composable
private fun StartMixCard(enabled: Boolean, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shape = CircleShape,
        interactionSource = interactionSource,
        modifier = Modifier.fillMaxWidth().expressivePressScale(interactionSource, targetScale = 0.98f),
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Rounded.Shuffle, null, Modifier.size(24.dp))
            Text(stringResource(R.string.menu_start_mix_short), style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(16.dp))
        }
    }
}

@Composable
private fun QuickActionsRow(
    enabled: Boolean,
    onJam: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToPlaylist: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuickActionCard(Icons.Rounded.Group, stringResource(R.string.menu_quick_jam), Modifier.weight(1f), enabled, onJam)
        QuickActionCard(Icons.Rounded.QueuePlayNext, stringResource(R.string.menu_quick_play_next), Modifier.weight(1f), enabled, onPlayNext)
        QuickActionCard(Icons.Rounded.PlaylistAdd, stringResource(R.string.menu_quick_add_playlist), Modifier.weight(1f), enabled, onAddToPlaylist)
    }
}

@Composable
private fun QuickActionCard(icon: ImageVector, label: String, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val iconCorner by animateDpAsState(
        targetValue = if (pressed) 14.dp else 20.dp,
        animationSpec = ExpressiveMotion.spatialFast(),
        label = "menuShortcutShape",
    )
    // Whole tile is the target (old menu's look); its corners morph on press instead of an icon chip's.
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(iconCorner),
        color = MaterialTheme.colorScheme.surfaceContainer,
        interactionSource = interactionSource,
        modifier = modifier.fillMaxHeight().expressivePressScale(interactionSource, targetScale = 0.98f),
    ) {
        Column(
            Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, null, Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun gridLeftShape(position: GroupPosition): RoundedCornerShape = when (position) {
    GroupPosition.SINGLE -> RoundedCornerShape(
        topStart = GroupOuterRadius, topEnd = GroupInnerRadius,
        bottomStart = GroupOuterRadius, bottomEnd = GroupInnerRadius,
    )
    GroupPosition.TOP -> RoundedCornerShape(
        topStart = GroupOuterRadius, topEnd = GroupInnerRadius,
        bottomStart = GroupInnerRadius, bottomEnd = GroupInnerRadius,
    )
    GroupPosition.MIDDLE -> RoundedCornerShape(GroupInnerRadius)
    GroupPosition.BOTTOM -> RoundedCornerShape(
        topStart = GroupInnerRadius, topEnd = GroupInnerRadius,
        bottomStart = GroupOuterRadius, bottomEnd = GroupInnerRadius,
    )
}

private fun gridRightShape(position: GroupPosition): RoundedCornerShape = when (position) {
    GroupPosition.SINGLE -> RoundedCornerShape(
        topStart = GroupInnerRadius, topEnd = GroupOuterRadius,
        bottomStart = GroupInnerRadius, bottomEnd = GroupOuterRadius,
    )
    GroupPosition.TOP -> RoundedCornerShape(
        topStart = GroupInnerRadius, topEnd = GroupOuterRadius,
        bottomStart = GroupInnerRadius, bottomEnd = GroupInnerRadius,
    )
    GroupPosition.MIDDLE -> RoundedCornerShape(GroupInnerRadius)
    GroupPosition.BOTTOM -> RoundedCornerShape(
        topStart = GroupInnerRadius, topEnd = GroupInnerRadius,
        bottomStart = GroupInnerRadius, bottomEnd = GroupOuterRadius,
    )
}

@Composable
private fun MenuActionGrid(actions: List<@Composable () -> Unit>, maxColumns: Int = 2) {
    if (actions.isEmpty()) return
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxColumns == 1 || actions.size == 1 || maxWidth < 280.dp || LocalDensity.current.fontScale >= 1.3f) 1 else 2
        val rows = actions.chunked(columns)
        ExpressiveGroup(rows.size) { i, position ->
            val rowItems = rows[i]
            if (columns == 1 || rowItems.size == 1) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = groupShape(position),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    rowItems[0]()
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(GroupGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = gridLeftShape(position),
                        modifier = Modifier.weight(1f),
                    ) {
                        rowItems[0]()
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = gridRightShape(position),
                        modifier = Modifier.weight(1f),
                    ) {
                        rowItems[1]()
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuActionRow(
    icon: ImageVector,
    label: String,
    danger: Boolean = false,
    supportingText: String? = null,
    quiet: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val contentColor = when {
        danger -> MaterialTheme.colorScheme.error
        quiet -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent,
        contentColor = contentColor,
        interactionSource = interactionSource,
        modifier = Modifier.fillMaxWidth().expressivePressScale(interactionSource, targetScale = 0.98f),
    ) {
        Row(
            Modifier.heightIn(min = if (quiet) 48.dp else 56.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GroupIconBadge(icon, MaterialTheme.colorScheme.surfaceContainerHighest, contentColor, size = 40.dp, iconSize = 20.dp)
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                if (supportingText != null) {
                    Text(supportingText, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun MenuMetadataAction(
    icon: ImageVector,
    label: String,
    loading: Boolean = false,
    enabled: Boolean = true,
    menuEnabled: Boolean = true,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled && menuEnabled,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        modifier = Modifier.heightIn(min = 48.dp),
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text(label, modifier = Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (loading) {
            Spacer(Modifier.width(8.dp))
            ExpressiveInlineLoadingIndicator(size = 14.dp)
        }
    }
}
