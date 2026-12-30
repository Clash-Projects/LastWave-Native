@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.lastwave.app.ui.playlist

import com.lastwave.app.ui.common.roundedViewport
import com.lastwave.app.ui.skin.SkinCornerShape
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.FavoriteBorder
import com.lastwave.app.ui.theme.ThemedButton as Button
import com.lastwave.app.ui.theme.ThemedFilledTonalButton as FilledTonalButton
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.lastwave.app.ui.skin.SkinModalBottomSheet as ModalBottomSheet
import com.lastwave.app.ui.theme.ThemedOutlinedButton as OutlinedButton
import androidx.compose.material3.Surface
import com.lastwave.app.ui.theme.ThemedSwitch as Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lastwave.app.R
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.localmusic.LocalMusicLibrary
import com.lastwave.app.data.localmusic.LocalOfflineRepository
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.EdgeToEdgeDialogWindow
import com.lastwave.app.ui.common.ExpressiveGroupTrackRow
import com.lastwave.app.ui.common.ExpressiveModalSheet
import com.lastwave.app.ui.common.ExpressiveSegmentedOptionRow
import com.lastwave.app.ui.common.GroupGap
import com.lastwave.app.ui.common.GroupPosition
import com.lastwave.app.ui.common.OverflowMenuButton
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.common.groupPositionFor
import com.lastwave.app.ui.settings.formatBytes
import com.lastwave.app.ui.settings.formatDuration
import com.lastwave.app.ui.theme.ExpressivePillShape

@Composable
internal fun LocalHeroHeader(
    detailRoute: LocalDetailRoute?,
    title: String,
    tracks: List<GeneratedTrack>,
    safFolderCount: Int,
    storageBytes: Long,
    playbackIsActiveFromSource: Boolean,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onRenameOfflinePlaylist: (() -> Unit)?,
    onDeleteOfflinePlaylist: (() -> Unit)?,
) {
    val textContext = LocalContext.current

    val totalMs = remember(tracks) { tracks.sumOf { (it.durationMs ?: 0L).coerceAtLeast(0L) } }
    val representativeTrack = tracks.firstOrNull { !it.artworkUrl.isNullOrBlank() }
        ?: tracks.firstOrNull()

    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (detailRoute != null) {
                val artModifier = Modifier
                    .size(92.dp)
                    .clip(if (detailRoute is LocalDetailRoute.Artist) CircleShape else SkinCornerShape(20.dp))
                when (detailRoute) {
                    LocalDetailRoute.OfflineLikes -> Surface(
                        shape = SkinCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(92.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Favorite, contentDescription = null, modifier = Modifier.size(40.dp))
                        }
                    }
                    is LocalDetailRoute.Folder -> ArtworkImage(
                        name = representativeTrack?.name ?: title,
                        artist = representativeTrack?.artist ?: "",
                        embeddedUrl = representativeTrack?.artworkUrl,
                        fallbackIcon = Icons.Rounded.FolderOpen,
                        modifier = artModifier,
                    )
                    else -> ArtworkImage(
                        name = representativeTrack?.name ?: title,
                        artist = representativeTrack?.artist ?: "",
                        embeddedUrl = representativeTrack?.artworkUrl,
                        fallbackIcon = when (detailRoute) {
                            is LocalDetailRoute.Album -> Icons.Rounded.Album
                            is LocalDetailRoute.Artist -> Icons.Rounded.Person
                            else -> Icons.AutoMirrored.Rounded.QueueMusic
                        },
                        modifier = artModifier,
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                val subtitleParts = buildList {
                    add(pluralStringCountSongs(textContext, tracks.size))
                    if (totalMs > 0L) add(formatTotalDuration(textContext, totalMs))
                    if (detailRoute == null && safFolderCount > 0) add(textContext.getString(R.string.pl_value_folders, (safFolderCount).toString()))
                    if (detailRoute == null && storageBytes > 0L) add(formatBytes(storageBytes))
                }
                Text(
                    text = subtitleParts.joinToString(" • "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (onRenameOfflinePlaylist != null && onDeleteOfflinePlaylist != null) {
                Row {
                    IconButton(onClick = onRenameOfflinePlaylist) {
                        Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.local_rename_playlist))
                    }
                    IconButton(onClick = onDeleteOfflinePlaylist) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.local_delete_playlist))
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onPlayAll,
                enabled = tracks.isNotEmpty(),
                shape = ExpressivePillShape,
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Icon(
                    imageVector = if (playbackIsActiveFromSource) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(if (playbackIsActiveFromSource) R.string.pd_playing else R.string.pd_play),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            FilledTonalButton(
                onClick = onShuffleAll,
                enabled = tracks.isNotEmpty(),
                shape = ExpressivePillShape,
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    textContext.getString(R.string.wave_widget_shuffle),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
internal fun LocalTabPillsRow(
    activeTab: LocalHubTab,
    counts: Map<LocalHubTab, Int>,
    onSelect: (LocalHubTab) -> Unit,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 4.dp),
    ) {
        items(LocalHubTab.entries, key = { it.name }) { tab ->
            val selected = tab == activeTab
            val count = counts[tab] ?: 0
            Surface(
                onClick = { onSelect(tab) },
                shape = ExpressivePillShape,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(tab.labelRes),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    )
                    if (count > 0) {
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun LocalTrackListRow(
    track: GeneratedTrack,
    position: GroupPosition,
    showTrackNumber: Boolean,
    isPlaying: Boolean,
    isLiked: Boolean,
    isSelected: Boolean,
    selectionActive: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleLike: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val codec = remember(track.url) { formatBadgeForTrack(track) }
    val subtitleParts = buildList {
        if (showTrackNumber && track.trackNumber != null) {
            add("#${track.trackNumber}")
        }
        if (track.artist.isNotBlank()) add(track.artist)
        if (!showTrackNumber && !track.album.isNullOrBlank()) add(track.album)
        track.durationMs?.takeIf { it > 0L }?.let { add(formatDuration(it)) }
    }

    ExpressiveGroupTrackRow(
        title = track.name,
        subtitle = subtitleParts.joinToString(" • ").ifBlank { track.artist },
        position = position,
        isPlaying = isPlaying || isSelected,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
        queueTrack = if (selectionActive) null else ({ track.toPlayableTrack() }),
        leading = {
            Box(modifier = Modifier.size(52.dp)) {
                ArtworkImage(
                    name = track.name,
                    artist = track.artist,
                    embeddedUrl = track.artworkUrl,
                    fallbackIcon = if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote,
                    modifier = Modifier.fillMaxSize().clip(SkinCornerShape(12.dp)),
                )
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(SkinCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                } else if (isPlaying) {
                    com.lastwave.app.ui.player.PlayingWaveBars(
                        modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp).size(24.dp, 18.dp),
                    )
                }
            }
        },
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (codec != null) {
                    LocalCodecPill(codec)
                }
                if (!selectionActive) {
                    IconButton(onClick = onToggleLike, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = stringResource(R.string.local_like_offline),
                            tint = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    OverflowMenuButton(onClick = onMenu)
                }
            }
        },
    )
}

@Composable
internal fun LocalSongGridRow(
    tracks: List<GeneratedTrack>,
    rowOffset: Int,
    allTracks: List<GeneratedTrack>,
    playbackCurrent: com.lastwave.app.playback.PlayableTrack?,
    isPlaying: Boolean,
    offlineLikedUrls: Set<String>,
    selectedUrls: Set<String>,
    selectionActive: Boolean,
    onTrackClick: (Int, GeneratedTrack) -> Unit,
    onTrackLongClick: (GeneratedTrack) -> Unit,
    onToggleLike: (GeneratedTrack) -> Unit,
    onMenu: (GeneratedTrack) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        tracks.forEachIndexed { localIdx, track ->
            val index = rowOffset + localIdx
            val playingThis = isPlaying &&
                playbackCurrent?.title.equals(track.name, ignoreCase = true) &&
                playbackCurrent?.artist.equals(track.artist, ignoreCase = true)
            val liked = LocalOfflineRepository.normalizeUrl(track.url) in offlineLikedUrls
            val selected = track.url in selectedUrls
            LocalSquareGridCard(
                title = track.name,
                subtitle = track.artist,
                trackName = track.name,
                trackArtist = track.artist,
                artworkUrl = track.artworkUrl,
                badge = formatBadgeForTrack(track),
                fallbackIcon = if (playingThis) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote,
                selected = selected,
                liked = liked,
                onClick = { onTrackClick(index, track) },
                onLongClick = { onTrackLongClick(track) },
                onToggleLike = { onToggleLike(track) },
                onMenu = if (!selectionActive) { { onMenu(track) } } else null,
                modifier = Modifier.weight(1f),
            )
        }
        if (tracks.size == 1) Spacer(Modifier.weight(1f))
    }
}

@Composable
internal fun LocalSquareGridCard(
    title: String,
    subtitle: String,
    trackName: String,
    trackArtist: String,
    artworkUrl: String?,
    badge: String?,
    fallbackIcon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    circularArtwork: Boolean = false,
    selected: Boolean = false,
    liked: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onToggleLike: (() -> Unit)? = null,
    onMenu: (() -> Unit)? = null,
) {
    Surface(
        shape = SkinCornerShape(18.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .clip(SkinCornerShape(18.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(if (circularArtwork) CircleShape else SkinCornerShape(14.dp)),
            ) {
                ArtworkImage(
                    name = trackName,
                    artist = trackArtist,
                    embeddedUrl = artworkUrl,
                    fallbackIcon = fallbackIcon,
                    modifier = Modifier.fillMaxSize(),
                )
                if (badge != null) {
                    Surface(
                        shape = SkinCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.68f),
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                if (selected) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                } else if (onToggleLike != null) {
                    IconButton(
                        onClick = onToggleLike,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .size(32.dp)
                            .background(Color.Black.copy(alpha = 0.45f), CircleShape),
                    ) {
                        Icon(
                            imageVector = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = null,
                            tint = if (liked) MaterialTheme.colorScheme.primary else Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onMenu != null) {
                    IconButton(onClick = onMenu, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalCodecPill(label: String) {
    Surface(
        shape = SkinCornerShape(6.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
internal fun LocalSelectionActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = SkinCornerShape(14.dp),
        color = Color.Transparent,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun LocalPermissionCard(
    onGrantPermission: () -> Unit,
    onPickFolder: () -> Unit,
) {
    Surface(
        shape = SkinCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.local_permission_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(R.string.local_permission_sub),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = onGrantPermission, modifier = Modifier.weight(1f), shape = ExpressivePillShape) {
                    Text(stringResource(R.string.local_grant_permission), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(onClick = onPickFolder, modifier = Modifier.weight(1f), shape = ExpressivePillShape) {
                    Text(stringResource(R.string.local_choose_folder), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun LocalImportStatusCard(
    state: LocalMusicLibrary.ImportState,
    onAcknowledge: () -> Unit,
) {
    Surface(
        shape = SkinCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (state) {
                is LocalMusicLibrary.ImportState.Scanning -> {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        stringResource(R.string.local_scanning, state.filesFound),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                is LocalMusicLibrary.ImportState.Copying -> {
                    val fraction = if (state.total > 0) state.done.toFloat() / state.total else 0f
                    LinearWavyProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                    Text(
                        stringResource(R.string.local_copying, state.done, state.total, state.currentName),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                is LocalMusicLibrary.ImportState.Finished -> {
                    val r = state.report
                    Row(verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (r.outOfSpace) {
                                Text(
                                    stringResource(R.string.local_report_space),
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            } else {
                                Text(
                                    stringResource(R.string.local_report_summary, r.added, r.updated, r.unchanged),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            if (r.unsupported.isNotEmpty()) {
                                val total = r.unsupported.values.sum()
                                Text(
                                    pluralStringResource(
                                        R.plurals.local_report_unsupported,
                                        total,
                                        total,
                                        r.unsupported.keys.sorted().joinToString(", ") { ".$it" },
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (r.failed > 0) {
                                Text(
                                    stringResource(R.string.local_report_failed, r.failed),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            if (r.unreachableFolders > 0) {
                                Text(
                                    stringResource(R.string.local_report_unreachable, r.unreachableFolders),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        IconButton(onClick = onAcknowledge, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                LocalMusicLibrary.ImportState.Idle -> Unit
            }
        }
    }
}

@Composable
internal fun LocalEmptyState(
    message: String,
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.size(44.dp),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (primaryActionLabel != null && onPrimaryAction != null) {
            FilledTonalButton(onClick = onPrimaryAction, shape = ExpressivePillShape) {
                Text(primaryActionLabel)
            }
        }
    }
}

@Composable
internal fun LocalSourcesBottomSheet(
    autoScanEnabled: Boolean,
    filterNonMusic: Boolean,
    hasPermission: Boolean,
    runningImport: Boolean,
    safFolders: List<Uri>,
    storageBytes: Long,
    folderLabel: (Uri) -> String,
    onDismiss: () -> Unit,
    onToggleAutoScan: (Boolean) -> Unit,
    onToggleFilterNonMusic: (Boolean) -> Unit,
    onPickFolder: () -> Unit,
    onRescan: () -> Unit,
    onForgetFolder: (Uri) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SkinCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        EdgeToEdgeDialogWindow()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .adaptiveContentWidth(maxWidth = 640.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                stringResource(R.string.local_sources_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            Surface(
                shape = SkinCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                stringResource(R.string.local_autoscan_title),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                if (hasPermission) stringResource(R.string.local_autoscan_sub)
                                else stringResource(R.string.local_permission_title),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = autoScanEnabled, onCheckedChange = onToggleAutoScan)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                stringResource(R.string.local_filter_non_music_title),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                stringResource(R.string.local_filter_non_music_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = filterNonMusic, onCheckedChange = onToggleFilterNonMusic)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onPickFolder,
                    enabled = !runningImport,
                    shape = ExpressivePillShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.local_choose_folder), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onRescan,
                    enabled = !runningImport,
                    shape = ExpressivePillShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.local_rescan), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (safFolders.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).roundedViewport(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(safFolders, key = { it.toString() }) { folder ->
                        Surface(
                            shape = SkinCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    folderLabel(folder),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { onForgetFolder(folder) },
                                    enabled = !runningImport,
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.local_forget_folder),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (storageBytes > 0L) {
                Text(
                    stringResource(R.string.local_storage_used, formatBytes(storageBytes)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
internal fun BatchOfflinePlaylistSheet(
    tracks: List<GeneratedTrack>,
    playlists: List<LocalOfflineRepository.OfflinePlaylist>,
    onDismiss: () -> Unit,
    onPickPlaylist: (String) -> Unit,
    onRequestCreateNew: () -> Unit,
) {
    val textContext = LocalContext.current

    ExpressiveModalSheet(
        title = stringResource(R.string.local_add_to_offline_playlist),
        subtitle = pluralStringCountSongs(textContext, tracks.size),
        icon = Icons.AutoMirrored.Rounded.QueueMusic,
        onDismiss = onDismiss,
        headerTrailing = {
            FilledTonalButton(onClick = onRequestCreateNew, shape = ExpressivePillShape) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.local_new_playlist))
            }
        },
    ) {
        if (playlists.isEmpty()) {
            Text(
                stringResource(R.string.local_empty_offline_playlists),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).roundedViewport(),
                verticalArrangement = Arrangement.spacedBy(GroupGap),
            ) {
                itemsIndexed(playlists, key = { _, it -> it.id }) { index, pl ->
                    ExpressiveSegmentedOptionRow(
                        selected = false,
                        position = groupPositionFor(index, playlists.size),
                        title = pl.name,
                        subtitle = pluralStringCountSongs(textContext, pl.trackUrls.size),
                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                        showSelectionIndicator = false,
                        onClick = { onPickPlaylist(pl.id) },
                    )
                }
            }
        }
    }
}
