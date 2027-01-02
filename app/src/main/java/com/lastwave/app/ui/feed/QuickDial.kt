package com.lastwave.app.ui.feed

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PureRadioQueue
import com.lastwave.app.ui.common.ExplicitTitle
import com.lastwave.app.ui.common.ExpressiveGroupTrackRow
import com.lastwave.app.ui.common.ExpressiveModalSheet
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.common.TrackContextMenuSheet
import com.lastwave.app.ui.common.TrackMenuCapabilities
import com.lastwave.app.ui.common.TrackMenuTarget
import com.lastwave.app.ui.common.groupPositionFor
import com.lastwave.app.ui.feed.cards.CardArtwork
import com.lastwave.app.ui.feed.cards.cardPressable
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.player.PlayingWaveBars
import com.lastwave.app.ui.skin.SkinCornerShape

private const val COLUMNS = 3
private const val PAGE_SIZE = COLUMNS * 3
private val TILE_GAP = 4.dp
private val TILE_CORNER = 6.dp

@Composable
internal fun QuickDial(
    tracks: List<PlayableTrack>,
    title: String,
    onPlay: (Int) -> Unit,
    onHeaderLongClick: () -> Unit,
    shape: Shape,
) {
    if (tracks.isEmpty()) return
    val pager = rememberPagerState { (tracks.size + PAGE_SIZE - 1) / PAGE_SIZE }
    val playback by LocalMusicPlayer.current.listPlaybackState.collectAsStateWithLifecycle()
    val playing = playback.current?.takeIf { playback.isPlaying }?.let(PureRadioQueue::queueKey)
    var showAll by rememberSaveable { mutableStateOf(false) }
    var menuIndex by remember(tracks) { mutableIntStateOf(-1) }

    HomeContainerSection(shape = shape) {
        FeedSectionHeader(title, onActionClick = { showAll = true }, onLongClick = onHeaderLongClick)
        HorizontalPager(
            state = pager,
            userScrollEnabled = pager.pageCount > 1,
            verticalAlignment = Alignment.Top,
            modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 520.dp)
                .fillMaxWidth().padding(vertical = 8.dp).animateContentSize(ExpressiveMotion.spatialDefault()),
        ) { page ->
            val start = page * PAGE_SIZE
            val count = minOf(PAGE_SIZE, tracks.size - start)
            Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(TILE_GAP)) {
                for (row in 0 until count step COLUMNS) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TILE_GAP)) {
                        repeat(COLUMNS) { column ->
                            val index = start + row + column
                            val track = tracks.getOrNull(index)
                            if (track == null) {
                                Spacer(Modifier.weight(1f))
                            } else {
                                DialTile(
                                    track = track,
                                    playing = playing == PureRadioQueue.queueKey(track),
                                    modifier = Modifier.weight(1f).cardPressable(
                                        queueTrack = { track },
                                        onClick = { onPlay(index) },
                                        onLongClick = { menuIndex = index },
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
        if (pager.pageCount > 1) {
            Row(
                Modifier.align(Alignment.CenterHorizontally).padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                repeat(pager.pageCount) { page ->
                    val selected = pager.currentPage == page
                    val width by animateDpAsState(
                        if (selected) 18.dp else 6.dp, ExpressiveMotion.spatialFast(), label = "dialDot",
                    )
                    val colors = MaterialTheme.colorScheme
                    val color = if (selected) colors.primary else colors.outlineVariant
                    Spacer(Modifier.size(width, 6.dp).background(color, CircleShape))
                }
            }
        }
    }

    if (showAll) {
        ExpressiveModalSheet(title = title, onDismiss = { showAll = false }) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(
                    tracks,
                    key = { _, track -> PureRadioQueue.normalizedSongKey(track.title, track.artist) },
                ) { index, track ->
                    ExpressiveGroupTrackRow(
                        title = track.title,
                        subtitle = track.artist,
                        isExplicit = track.isExplicit,
                        isPlaying = playing == PureRadioQueue.queueKey(track),
                        position = groupPositionFor(index, tracks.size),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        onClick = {
                            showAll = false
                            onPlay(index)
                        },
                        onLongClick = { menuIndex = index },
                        queueTrack = { track },
                        leading = { DialArtwork(track, Modifier.size(48.dp), decodeDp = 48.dp) },
                    )
                }
            }
        }
    }

    val selectedIndex = menuIndex
    tracks.getOrNull(selectedIndex)?.let { track ->
        TrackContextMenuSheet(
            target = TrackMenuTarget.Track(track.title, track.artist, ""),
            capabilities = TrackMenuCapabilities(showDeleteScrobble = false, showRecommendationExclusion = true),
            playableTrack = track,
            playbackSourceLabel = title,
            onPlayInLastWave = {
                showAll = false
                onPlay(selectedIndex)
            },
            onDismiss = { menuIndex = -1 },
        )
    }
}

@Composable
private fun DialTile(track: PlayableTrack, playing: Boolean, modifier: Modifier) {
    Box(
        modifier
            .aspectRatio(1f)
            .clip(SkinCornerShape(TILE_CORNER))
            .semantics { contentDescription = "${track.title}, ${track.artist}" },
    ) {
        DialArtwork(track, Modifier.fillMaxSize(), TILE_CORNER, decodeDp = 148.dp)
        Box(
            Modifier.align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
                .padding(start = 8.dp, end = 8.dp, top = 20.dp, bottom = 6.dp),
        ) {
            ExplicitTitle(track.isExplicit, tagColor = Color.White) {
                Text(
                    track.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (playing) {
            PlayingWaveBars(Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp, 20.dp))
        }
    }
}

@Composable
private fun DialArtwork(track: PlayableTrack, modifier: Modifier, cornerRadius: Dp = 12.dp, decodeDp: Dp = 148.dp) {
    val decodePx = with(androidx.compose.ui.platform.LocalDensity.current) { decodeDp.roundToPx() }
    CardArtwork(
        title = track.title,
        subtitle = track.artist,
        artworkUrl = track.artworkUrl,
        fallbackIcon = Icons.Rounded.MusicNote,
        cornerRadius = cornerRadius,
        decodeSizePx = decodePx,
        modifier = modifier,
    )
}
