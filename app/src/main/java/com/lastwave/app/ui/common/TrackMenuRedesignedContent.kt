package com.lastwave.app.ui.common

import com.lastwave.app.ui.common.roundedViewport
import com.lastwave.app.ui.theme.floatingSegment
import androidx.compose.runtime.ReadOnlyComposable
import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.material.icons.rounded.ContentCopy

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.ui.text.style.TextAlign

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.MusicPlayer

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.RedesignedTrackMenuContent(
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
    deleteLocalFile: Boolean,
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
                .roundedViewport(gutter = 24.dp)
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
                    else startMixViewModel.startMix(playable)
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
                        MenuActionRow(com.lastwave.app.ui.theme.addQueueIcon(Icons.AutoMirrored.Rounded.QueueMusic), stringResource(R.string.menu_add_queue), enabled = !dismissing) {
                            musicPlayer.addToQueue(playable)
                            dismissMenu()
                        }
                    }

                    // Row 2: Download | Copy song
                    val downloadKey = com.lastwave.app.data.download.TrackDownloadManager.makeDownloadKey(t.name, t.artist)
                    val isDownloading = activeDownloads[downloadKey]?.let { !it.isFinished } == true
                    if (!isLocalFile) {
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
                    if (capabilities.showRecommendationExclusion && !isLocalFile && isSong) add {
                        MenuActionRow(Icons.Rounded.ThumbDown, stringResource(R.string.menu_dont_recommend), quiet = true, enabled = !dismissing) {
                            exclusionViewModel.exclude(playable)
                            dismissMenu()
                        }
                    }
                    if (onRemoveFromPlaylist != null) add {
                        MenuActionRow(Icons.Rounded.Delete, stringResource(if (deleteLocalFile) R.string.common_delete else R.string.menu_remove_from_playlist), danger = true, enabled = !dismissing) {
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
        shape = SkinCornerShape(iconCorner),
        color = MaterialTheme.colorScheme.floatingSegment,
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

@Composable
@ReadOnlyComposable
private fun gridLeftShape(position: GroupPosition): RoundedCornerShape = when (position) {
    GroupPosition.SINGLE -> SkinCornerShape(
        topStart = GroupOuterRadius, topEnd = GroupInnerRadius,
        bottomStart = GroupOuterRadius, bottomEnd = GroupInnerRadius,
    )
    GroupPosition.TOP -> SkinCornerShape(
        topStart = GroupOuterRadius, topEnd = GroupInnerRadius,
        bottomStart = GroupInnerRadius, bottomEnd = GroupInnerRadius,
    )
    GroupPosition.MIDDLE -> SkinCornerShape(GroupInnerRadius)
    GroupPosition.BOTTOM -> SkinCornerShape(
        topStart = GroupInnerRadius, topEnd = GroupInnerRadius,
        bottomStart = GroupOuterRadius, bottomEnd = GroupInnerRadius,
    )
}

@Composable
@ReadOnlyComposable
private fun gridRightShape(position: GroupPosition): RoundedCornerShape = when (position) {
    GroupPosition.SINGLE -> SkinCornerShape(
        topStart = GroupInnerRadius, topEnd = GroupOuterRadius,
        bottomStart = GroupInnerRadius, bottomEnd = GroupOuterRadius,
    )
    GroupPosition.TOP -> SkinCornerShape(
        topStart = GroupInnerRadius, topEnd = GroupOuterRadius,
        bottomStart = GroupInnerRadius, bottomEnd = GroupInnerRadius,
    )
    GroupPosition.MIDDLE -> SkinCornerShape(GroupInnerRadius)
    GroupPosition.BOTTOM -> SkinCornerShape(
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
                    color = MaterialTheme.colorScheme.floatingSegment,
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
                        color = MaterialTheme.colorScheme.floatingSegment,
                        shape = gridLeftShape(position),
                        modifier = Modifier.weight(1f),
                    ) {
                        rowItems[0]()
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.floatingSegment,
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
internal fun MenuActionRow(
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
