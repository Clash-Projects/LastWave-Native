package com.lastwave.app.ui.library

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.jellyfin.download.COLLECTION_ALBUM
import com.lastwave.app.data.jellyfin.download.COLLECTION_PLAYLIST
import com.lastwave.app.ui.common.MiniTrayCustomRow
import com.lastwave.app.ui.common.TrackMiniTrayData
import com.lastwave.app.ui.common.TrackMiniTraySheet
import com.lastwave.app.ui.player.LocalMusicPlayer
import kotlinx.coroutines.launch

/**
 * The long-press sheet for albums, playlists and artists. It reuses the same tray as long-pressing a
 * track, so it looks and behaves the same. Open it with [LibraryViewModel.showActions].
 */
@Composable
internal fun CollectionActionsHost(viewModel: LibraryViewModel, canAddToPlaylist: Boolean) {
    PlaylistOpDialogs(viewModel)
    val detail by viewModel.actions.collectAsStateWithLifecycle()
    val d = detail ?: return
    val session = (viewModel.sessionState.collectAsStateWithLifecycle().value as? LibrarySession.SignedIn)?.session
    val favourites by viewModel.favouriteOverrides.collectAsStateWithLifecycle()
    val downloaded by viewModel.downloadedCollections.collectAsStateWithLifecycle()
    val pins by viewModel.pins.collectAsStateWithLifecycle()
    val addToPlaylist = LocalJellyAddToPlaylist.current
    val player = LocalMusicPlayer.current
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val item = d.item

    val isFavourite = favourites[item.id] ?: item.isFavorite
    val isDownloaded = downloaded.any { it.id == item.id }
    val isPinned = item.id in pins
    val isArtist = d is LibraryDetail.Artist
    val isAlbum = d is LibraryDetail.Album
    val isPlaylist = d is LibraryDetail.Playlist
    val type = if (isAlbum) COLLECTION_ALBUM else COLLECTION_PLAYLIST

    fun withTracks(block: (List<com.lastwave.app.playback.PlayableTrack>) -> Unit) {
        scope.launch {
            val tracks = runCatching { viewModel.tracksFor(d) }.getOrNull().orEmpty()
            if (tracks.isNotEmpty()) block(tracks)
        }
    }

    val artistHeart = if (isAlbum) com.lastwave.app.ui.common.rememberArtistHeartRow(item.albumArtist) else null
    val rows = buildList {
        add(MiniTrayCustomRow(Icons.Filled.PlayArrow, "Play") {
            viewModel.recordPlay(d)
            withTracks { player.playQueue(it, 0, item.name.orEmpty(), startShuffled = false) }
        })
        add(MiniTrayCustomRow(Icons.Filled.Shuffle, "Shuffle") {
            viewModel.recordPlay(d)
            withTracks { player.playQueue(it, 0, item.name.orEmpty(), startShuffled = true) }
        })
        add(MiniTrayCustomRow(Icons.Filled.QueuePlayNext, "Play next") {
            // Added last-first so the first song ends up first.
            withTracks { tracks -> tracks.asReversed().forEach { player.playNext(it) } }
        })
        add(MiniTrayCustomRow(Icons.Filled.QueueMusic, "Add to queue") {
            withTracks { tracks -> tracks.forEach(player::addToQueue) }
        })
        if (!isArtist) {
            add(MiniTrayCustomRow(if (isFavourite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (isFavourite) "Unsave" else "Save") {
                viewModel.toggleFavourite(item)
            })
            if (isDownloaded) {
                add(MiniTrayCustomRow(Icons.Filled.Delete, "Remove download") { viewModel.removeDownload(item.id) })
            } else {
                add(MiniTrayCustomRow(Icons.Filled.Download, "Download") { viewModel.downloadCollection(item, type) })
            }
        } else {
            add(MiniTrayCustomRow(if (isFavourite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (isFavourite) "Unsave" else "Save") {
                viewModel.toggleFavourite(item)
            })
        }
        if (isAlbum || isArtist || isPlaylist) {
            add(MiniTrayCustomRow(Icons.Filled.PushPin, if (isPinned) "Unpin" else "Pin to top") { viewModel.togglePin(item.id) })
        }
        if (canAddToPlaylist) {
            add(MiniTrayCustomRow(Icons.Filled.PlaylistAdd, "Add to playlist") { withTracks { addToPlaylist(it) } })
        }
        artistHeart?.let { add(MiniTrayCustomRow(it.icon, it.label, it.onClick)) }
        if (isAlbum && !item.albumArtist.isNullOrBlank()) {
            add(MiniTrayCustomRow(Icons.Filled.Person, "Go to artist") { viewModel.openArtistOf(item) })
        }
        if (isArtist || (isAlbum && !item.albumArtist.isNullOrBlank())) {
            val who = if (isArtist) item.name.orEmpty() else item.albumArtist.orEmpty()
            add(MiniTrayCustomRow(Icons.Filled.Radio, "Start DJ from this ${if (isArtist) "artist" else "album's artist"}") {
                com.lastwave.app.data.dj.DjController.get(context).start(player, com.lastwave.app.data.dj.DjRequest.Artist(who))
            })
        }
        if (isArtist || isAlbum) {
            val who = if (isArtist) item.name.orEmpty() else item.albumArtist.orEmpty()
            if (who.isNotBlank()) {
                val fol = com.lastwave.app.data.follow.followEntry(context).followed()
                val following = fol.isFollowing(who)
                add(MiniTrayCustomRow(if (following) Icons.Filled.NotificationsOff else Icons.Filled.NotificationsActive, if (following) "Unfollow $who" else "Follow $who") { fol.toggle(who) })
            }
        }
        if (isAlbum) {
            add(MiniTrayCustomRow(Icons.Filled.IosShare, "Share album link") {
                com.lastwave.app.ui.common.ShareSongLink.shareAlbum(context, item.name.orEmpty(), item.albumArtist.orEmpty())
            })
        }
        if (isPlaylist) {
            add(MiniTrayCustomRow(Icons.Filled.Edit, "Rename playlist") { viewModel.askPlaylistOp(true, item) })
            add(MiniTrayCustomRow(Icons.Filled.Delete, "Delete playlist") { viewModel.askPlaylistOp(false, item) })
        }
    }

    TrackMiniTraySheet(
        data = TrackMiniTrayData(
            title = item.name.orEmpty(),
            artist = when (d) {
                is LibraryDetail.Artist -> "Artist"
                is LibraryDetail.Playlist -> "Playlist"
                else -> item.albumArtist.orEmpty()
            },
            artworkUrl = session?.let { viewModel.coverUrl(it, item) },
        ),
        onDismiss = viewModel::dismissActions,
        customRows = rows,
    )
}

/** Rename / delete confirmations started from a playlist's hold menu. Held in the view model so they survive the menu closing. */
@Composable
private fun PlaylistOpDialogs(viewModel: LibraryViewModel) {
    val op by viewModel.playlistOp.collectAsStateWithLifecycle()
    val (rename, item) = op ?: return
    if (rename) {
        NameDialog(
            title = "Rename playlist",
            initial = item.name.orEmpty(),
            confirmLabel = "Save",
            onConfirm = { viewModel.renamePlaylistItem(item, it); viewModel.clearPlaylistOp() },
            onDismiss = viewModel::clearPlaylistOp,
        )
    } else {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = viewModel::clearPlaylistOp,
            title = { androidx.compose.material3.Text("Delete playlist?") },
            text = { androidx.compose.material3.Text("“${item.name.orEmpty()}” will be deleted from your Jellyfin server. The songs themselves stay in your library.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { viewModel.deletePlaylistItem(item); viewModel.clearPlaylistOp() }) {
                    androidx.compose.material3.Text("Delete")
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = viewModel::clearPlaylistOp) { androidx.compose.material3.Text("Cancel") }
            },
        )
    }
}
