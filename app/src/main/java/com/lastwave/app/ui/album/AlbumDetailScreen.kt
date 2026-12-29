package com.lastwave.app.ui.album

import com.lastwave.app.ui.skin.SkinCard
import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import com.lastwave.app.ui.theme.ThemedButton as Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import com.lastwave.app.ui.theme.ThemedFilledIconButton as FilledIconButton
import androidx.compose.material3.FilledTonalButton
import com.lastwave.app.ui.theme.ThemedFilledTonalIconButton as FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.lastwave.app.R
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.model.ArtistAlbumItem
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.common.AnimatedTopBarSurface
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.skin.skinDetailFrame
import com.lastwave.app.ui.common.ExpressiveLoadingIndicator
import com.lastwave.app.ui.common.GroupGap
import com.lastwave.app.ui.common.groupPositionFor
import com.lastwave.app.ui.common.TrackContextMenuSheet
import com.lastwave.app.ui.common.TrackMenuCapabilities
import com.lastwave.app.ui.common.TrackMenuTarget
import com.lastwave.app.ui.common.safeDrawingBottomPadding
import com.lastwave.app.ui.common.safeHorizontalContentPadding
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.player.LocalMiniPlayerScrollClearance
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.player.PlayingWaveBars

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AlbumDetailScreen(
    albumTitle: String,
    artistName: String = "",
    browseId: String? = null,
    onBack: () -> Unit,
    onOpenArtist: (name: String, browseId: String?) -> Unit = { _, _ -> },
    onOpenAlbum: (title: String, artist: String, browseId: String?) -> Unit = { _, _, _ -> },
    viewModel: AlbumViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val musicPlayer = LocalMusicPlayer.current
    val playbackState by musicPlayer.listPlaybackState.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current

    // System back / predictive-back gesture is owned by the wrapping
    // PredictiveBackScreen in NavGraph (single handler per screen) — the
    // toolbar button below still pops directly via onBack.

    LaunchedEffect(albumTitle, artistName, browseId) {
        viewModel.loadAlbum(albumTitle, artistName, browseId)
    }

    // Songs can be deleted from Downloads while this page sits on the back stack.
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshDownloadStatus()
        onPauseOrDispose { }
    }

    var selectedTrackMenu by remember { mutableStateOf<PlayableTrack?>(null) }
    val listState = rememberLazyListState()

    val scrollOffset by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex == 0) {
                listState.firstVisibleItemScrollOffset.toFloat()
            } else 600f
        }
    }

    val showScrolledHeader by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 240
        }
    }

    val albumData = (uiState as? AlbumUiState.Success)?.data

    com.lastwave.app.ui.skin.SkinDetailBox(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // 1. Full-Bleed Cover Art Background at Top with smooth parallax physics
        if (albumData != null && com.lastwave.app.ui.skin.skinDetailLayout() == com.lastwave.app.data.skin.SkinDetailLayout.DEFAULT) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(440.dp)
                    .graphicsLayer {
                        translationY = -scrollOffset * 0.45f
                        alpha = (1f - (scrollOffset / 520f)).coerceIn(0.1f, 1f)
                        val zoom = 1f + (-scrollOffset.coerceAtMost(0f) / 600f)
                        scaleX = zoom
                        scaleY = zoom
                    },
            ) {
                ArtworkImage(
                    name = albumData.title,
                    artist = albumData.artist,
                    embeddedUrl = albumData.artworkUrl ?: albumData.tracks.firstNotNullOfOrNull { it.artworkUrl?.takeIf(String::isNotBlank) },
                    fallbackIcon = Icons.Rounded.Album,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )

                // Multi-stop cinematic dark gradient overlay
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Black.copy(alpha = 0.55f),
                                    0.30f to Color.Black.copy(alpha = 0.20f),
                                    0.60f to Color.Black.copy(alpha = 0.55f),
                                    0.85f to MaterialTheme.colorScheme.background.copy(alpha = 0.90f),
                                    1.0f to MaterialTheme.colorScheme.background,
                                ),
                            ),
                        ),
                )
            }
        }
        when (val state = uiState) {
            is AlbumUiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ExpressiveLoadingIndicator(message = "Loading $albumTitle...")
                }
            }
            is AlbumUiState.Error -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = { viewModel.loadAlbum(albumTitle, artistName, browseId) }) {
                            Text(stringResource(R.string.ly_retry))
                        }
                    }
                }
            }
            is AlbumUiState.Success -> {
                val data = state.data
                val saveState by viewModel.saveUiState.collectAsStateWithLifecycle()
                val downloadState by viewModel.downloadUiState.collectAsStateWithLifecycle()
                val isAlbumPlaying = playbackState.isPlaying &&
                    (playbackState.sourceLabel.contains(data.title, ignoreCase = true) || playbackState.current?.album.equals(data.title, ignoreCase = true))

                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 0.dp,
                        bottom = 32.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
                    ),
                    modifier = Modifier
                        .fillMaxSize()
                        .adaptiveContentWidth(maxWidth = 860.dp)
                        .align(Alignment.TopCenter)
                        .safeHorizontalContentPadding(),
                ) {
                    // 1. Album Hero Header (Edge-to-Edge Full Bleed Overlaid Header)
                    item(key = "album_hero") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + com.lastwave.app.ui.skin.skinDetailHeroGap())
                                .padding(horizontal = 4.dp)
                                .skinDetailFrame(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                Column(modifier = Modifier.weight(1f, fill = false)) {
                                    Text(
                                        text = data.title,
                                        style = MaterialTheme.typography.headlineLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )

                                    Spacer(Modifier.height(8.dp))

                                    // Clickable Artist Link(s)
                                    val splitArtists = remember(data.artist) {
                                        com.lastwave.app.util.ArtistHelper.splitArtists(data.artist)
                                    }
                                    androidx.compose.foundation.layout.FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        splitArtists.forEach { artName ->
                                            Surface(
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                    val artistId = data.artistBrowseId.takeIf { splitArtists.size == 1 }
                                                    if (artistId != null || !com.lastwave.app.util.ArtistHelper.isUnknownArtist(artName)) onOpenArtist(artName, artistId)
                                                },
                                                shape = SkinCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                            ) {
                                                Text(
                                                    text = artName,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                                )
                                            }
                                        }
                                    }

                                    // Metadata line (Year, Duration)
                                    val metaText = listOfNotNull(
                                        data.releaseYear,
                                        data.durationText,
                                    ).joinToString(" • ")

                                    if (metaText.isNotBlank()) {
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            text = metaText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                if (isAlbumPlaying) {
                                    Surface(
                                        shape = SkinCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                                        modifier = Modifier.padding(start = 12.dp, bottom = 4.dp),
                                    ) {
                                        PlayingWaveBars(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            containerColor = Color.Transparent,
                                            waveColor = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(18.dp))

                            // Hero Action Buttons (Shuffle • Save to Library • Large Play FAB)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    FilledTonalIconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            viewModel.playShuffle()
                                        },
                                        enabled = data.tracks.isNotEmpty(),
                                        shapes = IconButtonDefaults.shapes(),
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        ),
                                        modifier = Modifier.size(50.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Shuffle,
                                            contentDescription = stringResource(R.string.alb_shuffle_cd),
                                            modifier = Modifier.size(22.dp),
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }

                                    FilledTonalIconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            viewModel.saveToLibrary()
                                        },
                                        enabled = !saveState.isSaving && !saveState.savedToLibrary && data.tracks.isNotEmpty(),
                                        shapes = IconButtonDefaults.shapes(),
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = if (saveState.savedToLibrary) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                                        ),
                                        modifier = Modifier.size(50.dp),
                                    ) {
                                        Icon(
                                            if (saveState.savedToLibrary) Icons.Rounded.Check else Icons.Rounded.BookmarkAdd,
                                            contentDescription = if (saveState.savedToLibrary) "Saved to library" else "Save album to library",
                                            modifier = Modifier.size(22.dp),
                                            tint = if (saveState.savedToLibrary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                    }

                                    val downloadDone = downloadState.allDownloaded
                                    val downloadLabel = stringResource(
                                        when {
                                            downloadDone -> R.string.alb_downloaded
                                            downloadState.isDownloading -> R.string.alb_downloading_cd
                                            else -> R.string.alb_download
                                        }
                                    )
                                    FilledTonalIconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            viewModel.downloadAlbum()
                                        },
                                        enabled = downloadState.totalCount > 0 && !downloadDone && !downloadState.isDownloading,
                                        shapes = IconButtonDefaults.shapes(),
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            disabledContainerColor = if (downloadDone) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                                            disabledContentColor = if (downloadDone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer,
                                        ),
                                        modifier = Modifier
                                            .size(50.dp)
                                            .semantics { contentDescription = downloadLabel },
                                    ) {
                                        if (downloadState.isDownloading) {
                                            CircularProgressIndicator(
                                                progress = { downloadState.progressPercent / 100f },
                                                modifier = Modifier.size(24.dp),
                                                strokeWidth = 2.5.dp,
                                                color = MaterialTheme.colorScheme.primary,
                                                trackColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.2f),
                                            )
                                        } else {
                                            Icon(
                                                if (downloadDone) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                                contentDescription = null,
                                                modifier = Modifier.size(22.dp),
                                                tint = if (downloadDone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer,
                                            )
                                        }
                                    }
                                }

                                // Large Floating Primary Play Button (56dp) with M3 Expressive morphing shapes
                                FilledIconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        viewModel.playAll()
                                    },
                                    enabled = data.tracks.isNotEmpty(),
                                    shapes = IconButtonDefaults.shapes(),
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                    modifier = Modifier.size(56.dp),
                                ) {
                                    Icon(
                                        if (isAlbumPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = stringResource(R.string.alb_play_cd),
                                        modifier = Modifier.size(30.dp),
                                    )
                                }
                            }

                            if (downloadState.isDownloading) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.alb_downloading_progress,
                                            downloadState.downloadedCount,
                                            downloadState.totalCount,
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            viewModel.cancelAlbumDownloads()
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(stringResource(R.string.alb_cancel_downloads))
                                    }
                                }
                            } else {
                                val downloadStatus = downloadState.notice
                                    ?: if (downloadState.allDownloaded) stringResource(R.string.alb_downloaded) else null
                                if (downloadStatus != null) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = downloadStatus,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (downloadState.notice == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }

                            saveState.saveError?.let { message ->
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }

                    // 2. Tracklist Header
                    item(key = "tracklist_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.alb_tracks),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            data.trackCountText?.let { count ->
                                Text(
                                    text = count,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // 3. Track Items
                    if (data.tracks.isEmpty()) {
                        item(key = "tracklist_empty") {
                            Text(
                                text = stringResource(R.string.alb_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                    }
                    itemsIndexed(
                        data.tracks,
                        key = { index, track -> "${track.videoId ?: track.title}_$index" },
                        contentType = { _, _ -> "album_track" },
                    ) { index, track ->
                        val isPlayingThis = playbackState.isPlaying &&
                            playbackState.current?.title.equals(track.title, ignoreCase = true) &&
                            (playbackState.current?.artist.isNullOrBlank() || playbackState.current?.artist.equals(track.artist, ignoreCase = true))

                        val position = groupPositionFor(index, data.tracks.size)
                        com.lastwave.app.ui.skin.SkinDetailTrackRow(
                            title = track.title,
                            isExplicit = track.isExplicit,
                            subtitle = if (track.artist.isNotBlank() &&
                                !com.lastwave.app.util.ArtistHelper.isPlayCountOrStat(track.artist) &&
                                !track.artist.equals(data.artist, ignoreCase = true)
                            ) {
                                "${track.artist} \u2022 Track ${index + 1}"
                            } else {
                                "Track ${index + 1}"
                            },
                            position = position,
                            isPlaying = isPlayingThis,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                viewModel.playAll(startIndex = index)
                            },
                            modifier = Modifier.padding(bottom = GroupGap),
                            queueTrack = {
                                // Some album rows carry a play count where the artist should be.
                                if (track.artist.isBlank() || com.lastwave.app.util.ArtistHelper.isPlayCountOrStat(track.artist)) {
                                    track.copy(artist = data.artist)
                                } else {
                                    track
                                }
                            },
                            leading = {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(SkinCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    ArtworkImage(
                                        name = track.title,
                                        artist = track.artist.takeIf { !com.lastwave.app.util.ArtistHelper.isPlayCountOrStat(it) && it.isNotBlank() } ?: data.artist,
                                        embeddedUrl = track.artworkUrl ?: data.artworkUrl,
                                        fallbackIcon = Icons.Rounded.Album,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    if (isPlayingThis) {
                                        PlayingWaveBars(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(2.dp)
                                                .size(24.dp, 18.dp),
                                        )
                                    }
                                }
                            },
                            trailing = {
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        selectedTrackMenu = track
                                    },
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.MoreVert,
                                        contentDescription = stringResource(R.string.dl_options_cd),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            },
                        )
                    }


                    // 4. Description / Wiki Card
                    if (!data.description.isNullOrBlank()) {
                        item(key = "album_description") {
                            SkinCard(
                                shape = SkinCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                            ) {
                                Column(Modifier.padding(16.dp)) {
                                    Text(
                                        text = "About this Album",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = data.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        lineHeight = MaterialTheme.typography.bodyMedium.lineHeight,
                                    )
                                }
                            }
                        }
                    }

                    // 5. Other Albums by Artist
                    if (data.otherAlbums.isNotEmpty()) {
                        item(key = "other_albums_header") {
                            Text(
                                text = "More by ${data.artist}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                        }

                        item(key = "other_albums_row") {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp),
                            ) {
                                items(
                                    data.otherAlbums,
                                    key = { it.browseId.ifBlank { it.title } },
                                    contentType = { "other_album" },
                                ) { otherAlbum ->
                                    AlbumCard(
                                        item = otherAlbum,
                                        artist = data.artist,
                                        onClick = {
                                            onOpenAlbum(otherAlbum.title, data.artist, otherAlbum.browseId)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedTopBarSurface(
            color = if (showScrolledHeader) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.98f) else Color.Transparent,
            elevation = if (showScrolledHeader) 6.dp else 0.dp,
            durationMillis = 260,
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(10f)
                .align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .adaptiveContentWidth(maxWidth = 860.dp)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onBack()
                    },
                    modifier = Modifier
                        .size(42.dp)
                        .background(
                            if (showScrolledHeader || uiState !is AlbumUiState.Success) Color.Transparent else Color.Black.copy(alpha = 0.38f),
                            CircleShape,
                        ),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.pd_back_cd),
                        tint = if (showScrolledHeader || uiState !is AlbumUiState.Success) MaterialTheme.colorScheme.onSurface else Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedVisibility(
                        visible = showScrolledHeader,
                        enter = fadeIn() + scaleIn(initialScale = 0.9f),
                        exit = fadeOut() + scaleOut(targetScale = 0.9f),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(32.dp).clip(SkinCornerShape(8.dp))) {
                                ArtworkImage(
                                    name = albumData?.title ?: albumTitle,
                                    artist = albumData?.artist ?: artistName,
                                    embeddedUrl = albumData?.artworkUrl,
                                    fallbackIcon = Icons.Rounded.Album,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = albumData?.title ?: albumTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Quick Play Button on Scroll
                AnimatedVisibility(
                    visible = showScrolledHeader && albumData?.tracks?.isNotEmpty() == true,
                    enter = fadeIn() + scaleIn(),
                    exit = fadeOut() + scaleOut(),
                ) {
                    FilledTonalIconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                            viewModel.playAll()
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.dl_play_cd), modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }

    // Context Menu Sheet for Tracks
    selectedTrackMenu?.let { track ->
        val safeArtist = track.artist.takeIf { !com.lastwave.app.util.ArtistHelper.isPlayCountOrStat(it) && it.isNotBlank() } ?: (uiState as? AlbumUiState.Success)?.data?.artist ?: ""
        val safeTrack = if (track.artist != safeArtist && safeArtist.isNotBlank()) track.copy(artist = safeArtist) else track
        TrackContextMenuSheet(
            target = TrackMenuTarget.Track(safeTrack.title, safeTrack.artist, ""),
            capabilities = TrackMenuCapabilities(showDeleteScrobble = false),
            playableTrack = safeTrack,
            playbackSourceLabel = albumTitle,
            onDismiss = { selectedTrackMenu = null },
        )
    }
}

@Composable
private fun AlbumCard(
    item: ArtistAlbumItem,
    onClick: () -> Unit,
    artist: String = "",
) {
    SkinCard(
        onClick = onClick,
        shape = SkinCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.width(150.dp),
    ) {
        Column(Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .size(130.dp)
                    .clip(SkinCornerShape(16.dp)),
            ) {
                ArtworkImage(
                    name = item.title,
                    artist = com.lastwave.app.util.ArtistHelper.primaryArtist(artist),
                    embeddedUrl = item.artworkUrl,
                    fallbackIcon = Icons.Rounded.Album,
                    modifier = Modifier.fillMaxSize(),
                )
                if (!item.year.isNullOrBlank()) {
                    Surface(
                        shape = SkinCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.65f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp),
                    ) {
                        Text(
                            text = item.year,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.type ?: "Album",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
