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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.lastwave.app.ui.feed.cards.CardTitle
import com.lastwave.app.ui.feed.cards.cardPressable
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.player.PlayingWaveBars

private const val COLUMNS = 3
private const val PAGE_SIZE = COLUMNS * 3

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
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (row in 0 until count step COLUMNS) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
                        leading = { DialArtwork(track, Modifier.size(48.dp)) },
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
    Column(
        modifier = modifier.semantics { contentDescription = "${track.title}, ${track.artist}" },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box {
            DialArtwork(track, Modifier.fillMaxWidth().aspectRatio(1f))
            if (playing) {
                PlayingWaveBars(Modifier.align(Alignment.BottomEnd).padding(4.dp).size(28.dp, 20.dp))
            }
        }
        ExplicitTitle(track.isExplicit) { CardTitle(track.title) }
    }
}

@Composable
private fun DialArtwork(track: PlayableTrack, modifier: Modifier) {
    CardArtwork(
        title = track.title,
        subtitle = track.artist,
        artworkUrl = track.artworkUrl,
        fallbackIcon = Icons.Rounded.MusicNote,
        cornerRadius = 12.dp,
        modifier = modifier,
    )
}
