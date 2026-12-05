package com.lastwave.app.ui.artist

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lastwave.app.data.canvas.CanvasSource
import com.lastwave.app.ui.common.EdgeToEdgeDialogWindow
import com.lastwave.app.ui.player.CanvasArtworkPlayer
import com.lastwave.app.ui.player.CanvasContentMode
import com.lastwave.app.ui.player.CanvasVideoPlayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.lastwave.app.R
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.lastwave.app.data.model.ArtistAlbumItem
import com.lastwave.app.data.model.ArtistPageData
import com.lastwave.app.data.model.ArtistSummaryItem
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.ExpressiveGroupTrackRow
import com.lastwave.app.ui.common.ExpressiveLoadingIndicator
import com.lastwave.app.ui.common.GroupGap
import com.lastwave.app.ui.common.groupPositionFor
import com.lastwave.app.ui.common.TrackContextMenuSheet
import com.lastwave.app.ui.common.TrackMenuCapabilities
import com.lastwave.app.ui.common.TrackMenuTarget
import com.lastwave.app.ui.common.safeDrawingBottomPadding
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.genres.GenreExplorer
import com.lastwave.app.ui.player.LocalMiniPlayerScrollClearance
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.player.PlayingWaveBars

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ArtistDetailScreen(
    artistName: String,
    browseId: String? = null,
    onBack: () -> Unit,
    onOpenAlbum: (title: String, artist: String, browseId: String?) -> Unit = { _, _, _ -> },
    onOpenArtist: (name: String, browseId: String?) -> Unit = { _, _ -> },
    viewModel: ArtistViewModel = hiltViewModel(),
    genreBridge: ArtistDetailGenreBridge = hiltViewModel(),
) {
    val localizationContext = androidx.compose.ui.platform.LocalContext.current

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val artistCanvas by viewModel.artistCanvas.collectAsStateWithLifecycle()
    val musicPlayer = LocalMusicPlayer.current
    val playbackState by musicPlayer.listPlaybackState.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current

    // System back / predictive-back gesture is owned by the wrapping
    // PredictiveBackScreen in NavGraph (single handler per screen) — the
    // toolbar button below still pops directly via onBack.

    LaunchedEffect(artistName, browseId) {
        viewModel.loadArtist(artistName, browseId)
    }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val knownSignals by viewModel.knownSignals.collectAsStateWithLifecycle()
    var selectedTrackMenu by remember { mutableStateOf<PlayableTrack?>(null) }
    var showAllSongs by rememberSaveable { mutableStateOf(false) }
    var songSortOption by rememberSaveable { mutableStateOf(ArtistSongSortOption.MOST_PLAYED) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showHeaderVideo by rememberSaveable(artistName, settings.canvasEnabled) { mutableStateOf(settings.canvasEnabled) }
    var showFullscreenMotion by rememberSaveable { mutableStateOf(false) }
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

    val artistData = (uiState as? ArtistUiState.Success)?.data
    val isAppleMotion = artistCanvas?.source == CanvasSource.APPLE
    val headerWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val motionVideoUrl = if (isAppleMotion) artistCanvas?.motionUrlFor(containerAspect = headerWidthDp / 440f) else null
    val hasVideoAnimation = isAppleMotion && showHeaderVideo && !motionVideoUrl.isNullOrBlank()
    val activeArtistCanvas = remember(artistCanvas, motionVideoUrl, isAppleMotion) {
        if (isAppleMotion) {
            artistCanvas?.let { canvas -> canvas.copy(url = motionVideoUrl ?: canvas.url) }
        } else null
    }
    val artworkCandidates = remember(artistData) {
        if (artistData != null) {
            listOfNotNull(artistData.artworkUrl, artistData.bannerUrl, artistData.fallbackArtworkUrl)
                .filter(com.lastwave.app.data.artwork.ArtworkNormalizer::isRealImage).distinct()
        } else emptyList()
    }
    var artworkIndex by remember(artistData) { mutableStateOf(0) }

    val topSongs = artistData?.topSongs.orEmpty()
    val sortedSongs = remember(topSongs, songSortOption, knownSignals) {
        when (songSortOption) {
            ArtistSongSortOption.MOST_PLAYED -> topSongs
            ArtistSongSortOption.RECENT -> topSongs.reversed()
            ArtistSongSortOption.KNOWN -> topSongs.sortedByDescending { track ->
                val title = track.title.trim().lowercase()
                val key = "${title}|${track.artist.trim().lowercase()}"
                val isLiked = viewModel.trackLikeController.isLiked(track, knownSignals.likedKeys)
                val isDownloaded = title in knownSignals.downloadedTitlesAndIds || key in knownSignals.downloadedTitlesAndIds
                val isPlayed = title in knownSignals.playedTitlesAndIds || key in knownSignals.playedTitlesAndIds || (track.videoId != null && track.videoId in knownSignals.playedTitlesAndIds)
                var score = 0
                if (isLiked) score += 100
                if (isDownloaded) score += 50
                if (isPlayed) score += 25
                score
            }
        }
    }
    val initialDisplayLimit = 10
    val visibleSongs = remember(sortedSongs, showAllSongs) {
        if (showAllSongs || sortedSongs.size <= initialDisplayLimit) {
            sortedSongs
        } else {
            sortedSongs.take(initialDisplayLimit)
        }
    }
    val artistArtwork = artworkCandidates.getOrNull(artworkIndex)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // 1. Full-Bleed Cover Art Background at Top with smooth parallax physics
        if (artistData != null) {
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
                    }
                    .then(
                        if (hasVideoAnimation) {
                            Modifier.clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                showFullscreenMotion = true
                            }
                        } else Modifier
                    ),
            ) {
                if (artistArtwork != null) {
                    AsyncImage(
                        model = artistArtwork,
                        contentDescription = artistData.name,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize(),
                        onError = { artworkIndex++ },
                    )
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(112.dp),
                            )
                        }
                    }
                }

                // Apple Music Artist Motion animated looping video
                if (hasVideoAnimation && activeArtistCanvas != null) {
                    CanvasArtworkPlayer(
                        canvas = activeArtistCanvas,
                        isPlaying = true,
                        contentMode = CanvasContentMode.CROP,
                        alignPortraitTop = true,
                        bottomFade = 0f,
                        modifier = Modifier
                            .fillMaxSize()
                            .clipToBounds(),
                    )
                }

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
            is ArtistUiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ExpressiveLoadingIndicator(message = localizationContext.getString(com.lastwave.app.R.string.ui_loading_1_s_e69943, (artistName).toString()))
                }
            }
            is ArtistUiState.Error -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = { viewModel.loadArtist(artistName, browseId) }) {
                            Text(stringResource(R.string.ly_retry))
                        }
                    }
                }
            }
            is ArtistUiState.Success -> {
                val data = state.data
                val isArtistPlaying = playbackState.isPlaying &&
                    (playbackState.sourceLabel == data.name || playbackState.current?.artist.equals(data.name, ignoreCase = true))

                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        start = 0.dp,
                        end = 0.dp,
                        top = 0.dp,
                        bottom = 24.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .align(Alignment.TopCenter),
                ) {
                    // 1. Artist Hero Section (Edge-to-Edge Full Bleed Overlaid Header)
                    item(key = "artist_hero") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .adaptiveContentWidth(maxWidth = 860.dp)
                                .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 150.dp)
                                .padding(horizontal = 20.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                Column(modifier = Modifier.weight(1f, fill = false)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = com.lastwave.app.util.ArtistHelper.primaryArtist(data.name),
                                            style = MaterialTheme.typography.headlineLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Icon(
                                            Icons.Rounded.Verified,
                                            contentDescription = stringResource(R.string.art_verified_cd),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(26.dp),
                                        )
                                    }

                                    if (!data.subscribers.isNullOrBlank() || !data.monthlyListeners.isNullOrBlank()) {
                                        Spacer(Modifier.height(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f),
                                        ) {
                                            Text(
                                                text = data.subscribers ?: data.monthlyListeners.orEmpty(),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onBackground,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                }

                                if (isArtistPlaying) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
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

                            // Hero Action Buttons (Shuffle • Radio • Primary Play FAB)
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
                                        enabled = data.topSongs.isNotEmpty(),
                                        shapes = IconButtonDefaults.shapes(),
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        ),
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Shuffle,
                                            contentDescription = stringResource(R.string.art_shuffle_cd),
                                            modifier = Modifier.size(22.dp),
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }

                                    FilledTonalIconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            viewModel.startArtistMix()
                                        },
                                        shapes = IconButtonDefaults.shapes(),
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        ),
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Radio,
                                            contentDescription = stringResource(R.string.art_radio_cd),
                                            modifier = Modifier.size(22.dp),
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }

                                // Large Floating Primary Play Button (56dp) with M3 Expressive morphing shapes
                                FilledIconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        viewModel.playAll()
                                    },
                                    enabled = data.topSongs.isNotEmpty(),
                                    shapes = IconButtonDefaults.shapes(),
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                    modifier = Modifier.size(56.dp),
                                ) {
                                    Icon(
                                        if (isArtistPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = stringResource(R.string.art_play_cd),
                                        modifier = Modifier.size(30.dp),
                                    )
                                }
                            }
                        }
                    }


                    // 2. Genre Tags & Bio
                    if (data.tags.isNotEmpty() || !data.bio.isNullOrBlank()) {
                        item(key = "artist_tags_bio") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .adaptiveContentWidth(maxWidth = 860.dp)
                                    .padding(horizontal = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (data.tags.isNotEmpty()) {
                                    val tags = data.tags.take(6)
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                    ) {
                                        tags.forEachIndexed { index, tag ->
                                            val shape = connectedShape(index, tags.size)
                                            Surface(
                                                onClick = { genreBridge.genreExplorer.explore(tag) },
                                                shape = shape,
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                modifier = Modifier.height(38.dp),
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier.padding(horizontal = 16.dp),
                                                ) {
                                                    Text(
                                                        text = tag,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = FontWeight.Medium,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (!data.bio.isNullOrBlank()) {
                                    var isBioExpanded by remember { mutableStateOf(false) }
                                    Card(
                                        shape = RoundedCornerShape(20.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(Modifier.padding(16.dp)) {
                                            Text(
                                                text = stringResource(R.string.art_about),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = data.bio,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                lineHeight = MaterialTheme.typography.bodyMedium.lineHeight,
                                                maxLines = if (isBioExpanded) Int.MAX_VALUE else 4,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (data.bio.length > 120) {
                                                Spacer(Modifier.height(6.dp))
                                                Text(
                                                    text = if (isBioExpanded) stringResource(R.string.details_show_less) else stringResource(R.string.art_read_more),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .clickable {
                                                            isBioExpanded = !isBioExpanded
                                                        }
                                                        .padding(vertical = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3. Top Songs Section Header
                    if (data.topSongs.isNotEmpty()) {
                        item(key = "top_songs_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .adaptiveContentWidth(maxWidth = 860.dp)
                                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = localizationContext.getString(com.lastwave.app.R.string.ui_songs_1_s_bf2106, (data.topSongs.size).toString()),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                Box {
                                    Surface(
                                        onClick = { sortMenuExpanded = true },
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        tonalElevation = 2.dp,
                                        modifier = Modifier.height(34.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.Sort,
                                                contentDescription = localizationContext.getString(com.lastwave.app.R.string.ui_sort_songs_c870be),
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                            Text(
                                                text = when (songSortOption) {
                                                    ArtistSongSortOption.MOST_PLAYED -> localizationContext.getString(com.lastwave.app.R.string.wave_widget_playlist_most_played)
                                                    ArtistSongSortOption.RECENT -> localizationContext.getString(com.lastwave.app.R.string.wave_widget_playlist_recent)
                                                    ArtistSongSortOption.KNOWN -> localizationContext.getString(com.lastwave.app.R.string.ui_known_28d714)
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Icon(
                                                Icons.Rounded.ExpandMore,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = sortMenuExpanded,
                                        onDismissRequest = { sortMenuExpanded = false },
                                        shape = RoundedCornerShape(18.dp),
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(localizationContext.getString(com.lastwave.app.R.string.wave_widget_playlist_most_played), fontWeight = if (songSortOption == ArtistSongSortOption.MOST_PLAYED) FontWeight.Bold else FontWeight.Normal) },
                                            onClick = {
                                                songSortOption = ArtistSongSortOption.MOST_PLAYED
                                                sortMenuExpanded = false
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(localizationContext.getString(com.lastwave.app.R.string.wave_widget_playlist_recent), fontWeight = if (songSortOption == ArtistSongSortOption.RECENT) FontWeight.Bold else FontWeight.Normal) },
                                            onClick = {
                                                songSortOption = ArtistSongSortOption.RECENT
                                                sortMenuExpanded = false
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(localizationContext.getString(com.lastwave.app.R.string.artist_sort_known), fontWeight = if (songSortOption == ArtistSongSortOption.KNOWN) FontWeight.Bold else FontWeight.Normal) },
                                            onClick = {
                                                songSortOption = ArtistSongSortOption.KNOWN
                                                sortMenuExpanded = false
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        // Top Songs List with small 2.dp gap
                        item(key = "top_songs_list") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .adaptiveContentWidth(maxWidth = 860.dp)
                                    .padding(horizontal = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                visibleSongs.forEachIndexed { index, track ->
                                    val isPlayingThis = playbackState.isPlaying &&
                                        playbackState.current?.title.equals(track.title, ignoreCase = true) &&
                                        playbackState.current?.artist.equals(track.artist, ignoreCase = true)

                                    val position = groupPositionFor(index, visibleSongs.size)
                                    ExpressiveGroupTrackRow(
                                        title = track.title,
                                        subtitle = track.album ?: com.lastwave.app.util.ArtistHelper.primaryArtist(track.artist).ifBlank { com.lastwave.app.util.ArtistHelper.primaryArtist(data.name) },
                                        position = position,
                                        isPlaying = isPlayingThis,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            val fullIndex = data.topSongs.indexOf(track).takeIf { it >= 0 } ?: index
                                            viewModel.playAll(startIndex = fullIndex)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        leading = {
                                            Box(
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(RoundedCornerShape(12.dp)),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                ArtworkImage(
                                                    name = track.title,
                                                    artist = com.lastwave.app.util.ArtistHelper.primaryArtist(track.artist),
                                                    embeddedUrl = track.artworkUrl,
                                                    fallbackIcon = Icons.Rounded.MusicNote,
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
                            }
                        }

                        if (data.topSongs.size > initialDisplayLimit) {
                            item(key = "top_songs_toggle_button") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .adaptiveContentWidth(maxWidth = 860.dp)
                                        .padding(horizontal = 20.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Surface(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            showAllSongs = !showAllSongs
                                        },
                                        shape = RoundedCornerShape(24.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = if (showAllSongs) stringResource(R.string.art_show_less_songs) else stringResource(R.string.art_show_all_songs),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            Icon(
                                                imageVector = if (showAllSongs) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 4. Albums Carousel
                    if (data.albums.isNotEmpty()) {
                        item(key = "albums_header") {
                            Text(
                                text = stringResource(R.string.art_albums),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .adaptiveContentWidth(maxWidth = 860.dp)
                                    .padding(start = 20.dp, end = 20.dp, top = 10.dp),
                            )
                        }

                        item(key = "albums_row") {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .adaptiveContentWidth(maxWidth = 860.dp),
                            ) {
                                items(
                                    data.albums,
                                    key = { it.browseId.ifBlank { it.title } },
                                    contentType = { "artist_album" },
                                ) { album ->
                                    ArtistAlbumCard(
                                        item = album,
                                        artist = data.name,
                                        onClick = {
                                            onOpenAlbum(album.title, com.lastwave.app.util.ArtistHelper.primaryArtist(data.name), album.browseId)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // 5. Singles & EPs Carousel
                    if (data.singles.isNotEmpty()) {
                        item(key = "singles_header") {
                            Text(
                                text = localizationContext.getString(com.lastwave.app.R.string.ui_singles_eps_6862eb),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .adaptiveContentWidth(maxWidth = 860.dp)
                                    .padding(start = 20.dp, end = 20.dp, top = 10.dp),
                            )
                        }

                        item(key = "singles_row") {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .adaptiveContentWidth(maxWidth = 860.dp),
                            ) {
                                items(
                                    data.singles,
                                    key = { it.browseId.ifBlank { it.title } },
                                    contentType = { "artist_single" },
                                ) { single ->
                                    ArtistAlbumCard(
                                        item = single,
                                        artist = data.name,
                                        onClick = {
                                            onOpenAlbum(single.title, com.lastwave.app.util.ArtistHelper.primaryArtist(data.name), single.browseId)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // 6. Similar Artists Carousel
                    if (data.similarArtists.isNotEmpty()) {
                        item(key = "similar_artists_header") {
                            Text(
                                text = stringResource(R.string.art_fans_like),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .adaptiveContentWidth(maxWidth = 860.dp)
                                    .padding(start = 20.dp, end = 20.dp, top = 10.dp),
                            )
                        }

                        item(key = "similar_artists_row") {
                            val individualArtists = remember(data.similarArtists) {
                                data.similarArtists.flatMap { item ->
                                    val split = com.lastwave.app.util.ArtistHelper.splitArtists(item.name)
                                    if (split.size <= 1) listOf(item)
                                    else split.map { singleName ->
                                        item.copy(name = singleName, browseId = "")
                                    }
                                }.distinctBy { it.name.lowercase().trim() }
                            }
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .adaptiveContentWidth(maxWidth = 860.dp),
                            ) {
                                items(
                                    individualArtists,
                                    key = { it.browseId.ifBlank { it.name } },
                                    contentType = { "similar_artist" },
                                ) { artist ->
                                    SimilarArtistCard(
                                        artist = artist,
                                        onClick = {
                                            onOpenArtist(com.lastwave.app.util.ArtistHelper.primaryArtist(artist.name), artist.browseId)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val topBarBg by animateColorAsState(
            targetValue = if (showScrolledHeader) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.98f) else Color.Transparent,
            animationSpec = tween(260),
            label = "topBarBg",
        )
        val topBarElevation by animateDpAsState(
            targetValue = if (showScrolledHeader) 6.dp else 0.dp,
            animationSpec = tween(260),
            label = "topBarElevation",
        )

        Surface(
            color = topBarBg,
            tonalElevation = topBarElevation,
            shadowElevation = topBarElevation,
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
                            if (showScrolledHeader || uiState !is ArtistUiState.Success) Color.Transparent else Color.Black.copy(alpha = 0.38f),
                            CircleShape,
                        ),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.pd_back_cd),
                        tint = if (showScrolledHeader || uiState !is ArtistUiState.Success) MaterialTheme.colorScheme.onSurface else Color.White,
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
                            Box(modifier = Modifier.size(32.dp).clip(CircleShape)) {
                                if (artistArtwork != null) {
                                    AsyncImage(
                                        model = artistArtwork,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        modifier = Modifier.fillMaxSize(),
                                    ) {
                                        Icon(Icons.Rounded.Person, contentDescription = null, modifier = Modifier.padding(4.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = com.lastwave.app.util.ArtistHelper.primaryArtist(artistData?.name ?: artistName),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Translucent Actions Pill for Canvas motion when available
                    if (isAppleMotion && !motionVideoUrl.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (showScrolledHeader) Color.Transparent else Color.Black.copy(alpha = 0.38f),
                        ) {
                            Row {
                                if (hasVideoAnimation) {
                                    IconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            showFullscreenMotion = true
                                        },
                                        modifier = Modifier.size(42.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Fullscreen,
                                            contentDescription = localizationContext.getString(com.lastwave.app.R.string.ui_expand_fullscreen_71ed3e),
                                            tint = if (showScrolledHeader) MaterialTheme.colorScheme.onSurface else Color.White,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        showHeaderVideo = !showHeaderVideo
                                    },
                                    modifier = Modifier.size(42.dp),
                                ) {
                                    Icon(
                                        imageVector = if (showHeaderVideo) Icons.Rounded.SmartDisplay else Icons.Rounded.Image,
                                        contentDescription = if (showHeaderVideo) localizationContext.getString(com.lastwave.app.R.string.ui_show_photo_c1eb8b) else localizationContext.getString(com.lastwave.app.R.string.ui_show_motion_video_dd2dfa),
                                        tint = if (showHeaderVideo) MaterialTheme.colorScheme.primary else if (showScrolledHeader) MaterialTheme.colorScheme.onSurface else Color.White,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Quick Play Button on Scroll
                    AnimatedVisibility(
                        visible = showScrolledHeader && artistData?.topSongs?.isNotEmpty() == true,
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
    }

    // Immersive Fullscreen Artist Motion View
    val screenConfig = androidx.compose.ui.platform.LocalConfiguration.current
    val fullscreenMotionUrl = if (isAppleMotion) {
        artistCanvas?.motionUrlFor(
            containerAspect = screenConfig.screenWidthDp.toFloat() / screenConfig.screenHeightDp.coerceAtLeast(1),
        )
    } else null
    if (showFullscreenMotion && !fullscreenMotionUrl.isNullOrBlank()) {
        val artistDisplayName = artistData?.name ?: artistName
        val isCurrentlyPlaying = playbackState.isPlaying &&
            (playbackState.sourceLabel == artistDisplayName || playbackState.current?.artist.equals(artistDisplayName, ignoreCase = true))

        Dialog(
            onDismissRequest = { showFullscreenMotion = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            EdgeToEdgeDialogWindow()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
            ) {
                CanvasVideoPlayer(
                    videoUrl = fullscreenMotionUrl,
                    isPlaying = true,
                    enableScrim = false,
                    modifier = Modifier.fillMaxSize(),
                )

                // Top Bar with Back icon and "Artist Motion" badge
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp,
                            start = 16.dp,
                            end = 16.dp,
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalIconButton(
                        onClick = { showFullscreenMotion = false },
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.5f),
                        ),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = localizationContext.getString(com.lastwave.app.R.string.storage_back),
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.45f),
                    ) {
                        Text(
                            localizationContext.getString(com.lastwave.app.R.string.ui_artist_motion_51cecd),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }

                // Bottom Vignette Scrim & Controls (Artist Info, Play/Shuffle)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.6f),
                                    Color.Black.copy(alpha = 0.92f),
                                ),
                            ),
                        )
                        .padding(bottom = safeDrawingBottomPadding()),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 24.dp, end = 24.dp, bottom = 28.dp, top = 40.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = com.lastwave.app.util.ArtistHelper.primaryArtist(artistDisplayName),
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Icon(
                                        Icons.Rounded.Verified,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                val stats = artistData?.subscribers ?: artistData?.monthlyListeners
                                if (!stats.isNullOrBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = stats,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.75f),
                                    )
                                }
                            }

                            val hasTopSongs = artistData?.topSongs?.isNotEmpty() == true
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FilledTonalIconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        viewModel.playShuffle()
                                    },
                                    enabled = hasTopSongs,
                                    shape = CircleShape,
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = Color.White.copy(alpha = 0.2f),
                                    ),
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Shuffle,
                                        contentDescription = stringResource(R.string.art_shuffle_cd),
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }

                                Surface(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        viewModel.playAll()
                                    },
                                    enabled = hasTopSongs,
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    shadowElevation = 8.dp,
                                    modifier = Modifier.size(56.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            if (isCurrentlyPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = stringResource(R.string.art_play_cd),
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(30.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Context Menu Sheet for Tracks
    selectedTrackMenu?.let { track ->
        TrackContextMenuSheet(
            target = TrackMenuTarget.Track(track.title, track.artist, ""),
            capabilities = TrackMenuCapabilities(showDeleteScrobble = false),
            playableTrack = track,
            playbackSourceLabel = artistName,
            onDismiss = { selectedTrackMenu = null },
        )
    }
}

private enum class ArtistSongSortOption {
    MOST_PLAYED,
    RECENT,
    KNOWN,
}

private fun connectedShape(index: Int, count: Int): RoundedCornerShape {
    val outer = 24.dp
    val inner = 6.dp
    return RoundedCornerShape(
        topStart = if (index == 0) outer else inner,
        bottomStart = if (index == 0) outer else inner,
        topEnd = if (index == count - 1) outer else inner,
        bottomEnd = if (index == count - 1) outer else inner,
    )
}

@Composable
private fun ArtistAlbumCard(
    item: ArtistAlbumItem,
    onClick: () -> Unit,
    artist: String = "",
) {
    val localizationContext = androidx.compose.ui.platform.LocalContext.current

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.width(150.dp),
    ) {
        Column(Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .size(130.dp)
                    .clip(RoundedCornerShape(16.dp)),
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
                        shape = RoundedCornerShape(8.dp),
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
                text = when (item.type) {
                    localizationContext.getString(com.lastwave.app.R.string.art_type_single) -> stringResource(R.string.art_type_single)
                    localizationContext.getString(com.lastwave.app.R.string.art_type_ep) -> stringResource(R.string.art_type_ep)
                    else -> stringResource(R.string.art_type_album)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SimilarArtistCard(
    artist: ArtistSummaryItem,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.width(130.dp),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(90.dp)
                    .clip(CircleShape),
            ) {
                if (!artist.artworkUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = artist.artworkUrl,
                        contentDescription = com.lastwave.app.util.ArtistHelper.primaryArtist(artist.name),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = com.lastwave.app.util.ArtistHelper.primaryArtist(artist.name),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@dagger.hilt.android.lifecycle.HiltViewModel
class ArtistDetailGenreBridge @javax.inject.Inject constructor(
    val genreExplorer: GenreExplorer,
) : androidx.lifecycle.ViewModel()

/**
 * Motion clip whose shape best fits a container of [containerAspect]
 * (width / height): the tall (portrait) asset for portrait boxes such as
 * the phone header or fullscreen portrait, the wide one for landscape boxes.
 * Using the wide clip in a tall header forced a heavy crop.
 */
private fun com.lastwave.app.data.canvas.CanvasArtwork.motionUrlFor(containerAspect: Float): String? {
    val candidates = if (containerAspect >= 1.2f) {
        listOf(wideUrl, tallUrl, url)
    } else {
        listOf(tallUrl, url, wideUrl)
    }
    return candidates.firstOrNull { !it.isNullOrBlank() }
}

