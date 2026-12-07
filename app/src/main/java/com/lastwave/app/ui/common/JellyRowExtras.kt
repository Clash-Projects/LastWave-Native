package com.lastwave.app.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Radio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.lastwave.app.data.dj.DjController
import com.lastwave.app.data.dj.DjRequest
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.jellyfin.JellyFavourites
import com.lastwave.app.data.jellyfin.jellyfinItemIdOrNull
import com.lastwave.app.playback.PlayableTrack
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
interface JellyFavEntry { fun favourites(): JellyFavourites }

@EntryPoint
@InstallIn(SingletonComponent::class)
interface JellyRepoEntry { fun repo(): com.lastwave.app.data.jellyfin.JellyfinRepository }

/** "Save artist" / "Unsave artist": the Jellyfin heart on the (first) artist of a credit. Null when they aren't on your server. */
@Composable
fun rememberArtistHeartRow(credit: String?): JellyMenuRow? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val name = remember(credit) { credit?.let { com.lastwave.app.ui.library.splitArtistNames(it).firstOrNull() } }
    var id by remember(name) { androidx.compose.runtime.mutableStateOf<String?>(null) }
    var fav by remember(name) { androidx.compose.runtime.mutableStateOf(false) }
    val repo = remember { runCatching { EntryPointAccessors.fromApplication(context.applicationContext, JellyRepoEntry::class.java).repo() }.getOrNull() }
    androidx.compose.runtime.LaunchedEffect(name) {
        if (name == null || repo == null) return@LaunchedEffect
        val item = runCatching { repo.findArtist(name) }.getOrNull() ?: return@LaunchedEffect
        id = item.id
        fav = runCatching { repo.favoriteArtists(500).any { it.id == item.id } }.getOrDefault(item.isFavorite)
    }
    val artistId = id ?: return null
    return JellyMenuRow(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (fav) "Unsave ${name}" else "Save ${name}") {
        val target = !fav
        fav = target
        scope.launch { runCatching { repo?.setFavorite(artistId, target) }.onFailure { fav = !target } }
    }
}

/** Rows a song's menu gets on top of the shared ones: heart (Jellyfin favourite) and starting the DJ from this song. */
@Composable
fun rememberJellySongRows(track: PlayableTrack, player: com.lastwave.app.playback.MusicPlayer): List<JellyMenuRow> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fav = remember { runCatching { EntryPointAccessors.fromApplication(context.applicationContext, JellyFavEntry::class.java).favourites() }.getOrNull() }
    val none = remember { kotlinx.coroutines.flow.MutableStateFlow(emptySet<String>()) }
    val keys by (fav?.keys ?: none).collectAsState()
    val onServer = track.jellyfinItemIdOrNull() != null
    val liked = GeneratedTrack(name = track.title, artist = track.artist).key in keys
    val artistHeart = if (onServer) rememberArtistHeartRow(track.artist) else null
    return buildList {
        if (onServer && fav != null) {
            add(JellyMenuRow(if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (liked) "Remove from Liked songs" else "Add to Liked songs") {
                scope.launch { runCatching { fav.toggle(track) } }
            })
        }
        com.lastwave.app.data.taste.TasteEngine.artistsOf(track.artist).firstOrNull()?.let { who ->
            val fol = com.lastwave.app.data.follow.followEntry(context).followed()
            val following = fol.isFollowing(who)
            add(JellyMenuRow(if (following) Icons.Filled.NotificationsOff else Icons.Filled.NotificationsActive, if (following) "Unfollow $who" else "Follow $who") { fol.toggle(who) })
        }
        artistHeart?.let { add(it) }
        add(JellyMenuRow(Icons.Filled.Radio, "Start DJ from this song") {
            DjController.get(context).start(player, DjRequest.Song(track.title, track.artist, track.jellyfinItemIdOrNull()))
        })
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface JellyConnEntry { fun connectivity(): com.lastwave.app.data.jellyfin.JellyConnectivity }

/** Live "is there a connection" for dimming songs that need the server. */
@Composable
fun rememberJellyOnline(): Boolean {
    val context = LocalContext.current
    val flow = remember { EntryPointAccessors.fromApplication(context.applicationContext, JellyConnEntry::class.java).connectivity().online }
    val on by flow.collectAsState()
    return on
}
