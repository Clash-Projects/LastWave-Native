package com.lastwave.app.ui.common

import android.widget.Toast


import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.Download
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import com.lastwave.app.R
import com.lastwave.app.data.local.DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.ui.navigation.ArtistAlbumNavigator
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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

internal fun downloadTierForQuality(context: android.content.Context, quality: Int): String {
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
