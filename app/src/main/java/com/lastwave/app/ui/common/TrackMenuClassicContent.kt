package com.lastwave.app.ui.common

import com.lastwave.app.ui.common.roundedViewport
import com.lastwave.app.ui.theme.floatingSegment
import com.lastwave.app.ui.theme.LocalIosTheme
import com.lastwave.app.ui.skin.SkinCard
import com.lastwave.app.ui.skin.SkinCornerShape
import android.widget.Toast
import androidx.compose.material.icons.rounded.ContentCopy



import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import com.lastwave.app.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.MusicPlayer

@Composable
internal fun ColumnScope.ClassicTrackMenuContent(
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
    deleteLocalFile: Boolean,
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
            .roundedViewport()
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
                else startMixViewModel.startMix(playable)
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
                if (!isLocalFile) add { pos ->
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
                    ClassicMenuActionRow(com.lastwave.app.ui.theme.addQueueIcon(Icons.AutoMirrored.Rounded.QueueMusic), stringResource(R.string.menu_add_queue), position = pos, enabled = !dismissing) {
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
                        ClassicMenuActionRow(Icons.Rounded.Delete, stringResource(if (deleteLocalFile) R.string.common_delete else R.string.menu_remove_from_playlist), danger = true, position = pos, enabled = !dismissing) {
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
    SkinCard(
        onClick = onClick,
        enabled = enabled,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = SkinCornerShape(22.dp),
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
    SkinCard(
        onClick = onClick,
        enabled = enabled,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.floatingSegment),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = SkinCornerShape(22.dp),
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
internal fun ClassicMenuActionRow(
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

    SkinCard(
        onClick = onClick,
        enabled = enabled,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.floatingSegment),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = groupShape(position),
        interactionSource = interactionSource,
        modifier = Modifier.fillMaxWidth().expressivePressScale(interactionSource, targetScale = 0.98f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (LocalIosTheme.current) {
                Icon(icon, null, Modifier.size(24.dp), if (danger) contentColor else MaterialTheme.colorScheme.primary)
            } else Box(
                Modifier
                    .size(40.dp)
                    .clip(SkinCornerShape(13.dp))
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
    SkinCard(
        onClick = onClick ?: {},
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.floatingSegment),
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
