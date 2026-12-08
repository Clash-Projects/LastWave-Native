package com.lastwave.app.ui.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.library.FindKind
import com.lastwave.app.ui.library.FindQuery
import com.lastwave.app.ui.library.LocalFindOnServer
import com.lastwave.app.ui.requests.LocalRequestAlbum

/** Now Playing provides this so the track menu can show a Canvas on/off row. Null everywhere else. */
class CanvasToggle(val on: Boolean, val toggle: () -> Unit)

val LocalCanvasToggle = compositionLocalOf<CanvasToggle?> { null }

/** Extra rows a list screen wants in its songs' menu (set around the menu by JellyTrackRow). */
val LocalJellyExtraRows = compositionLocalOf<List<JellyMenuRow>> { emptyList() }

class JellyMenuRow(val icon: ImageVector, val label: String, val onClick: () -> Unit)

/**
 * JellyWave's extra track-menu rows, kept out of the upstream menu file: the Canvas toggle, and Find on server / Request
 * for songs that aren't on the Jellyfin server. The upstream menu only calls this once per layout.
 */
@Composable
fun jellyMenuRows(playable: PlayableTrack, name: String, artist: String, isSong: Boolean, isLocalFile: Boolean): List<JellyMenuRow> {
    val canvas = LocalCanvasToggle.current
    val find = LocalFindOnServer.current
    val request = LocalRequestAlbum.current
    val extra = LocalJellyExtraRows.current
    val onServer = playable.internalTrackId?.startsWith("jf:") == true
    val a = playable.artist.ifBlank { artist }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    com.lastwave.app.data.review.JwReview.ensure(ctx)
    val reviewed by com.lastwave.app.data.review.JwReview.items.collectAsState()
    return buildList {
        if (isSong) {
            val flagged = reviewed.any { it.key == com.lastwave.app.data.review.JwReview.keyOf(playable) }
            add(JellyMenuRow(Icons.Filled.Flag, if (flagged) "Edit review flag" else "Flag for review") { com.lastwave.app.ui.review.JwReviewUi.flag(playable) })
            if (reviewed.isNotEmpty()) add(JellyMenuRow(Icons.Filled.Checklist, "Review list (${reviewed.size})") { com.lastwave.app.ui.review.JwReviewUi.openList() })
        }
        if (isSong && canvas != null) add(JellyMenuRow(Icons.Filled.SmartDisplay, if (canvas.on) "Turn Canvas off" else "Turn Canvas on", canvas.toggle))
        if (isSong && !isLocalFile && !onServer) {
            add(JellyMenuRow(Icons.Filled.Search, "Find on server") { find(FindQuery(FindKind.SONG, name, a, playable.album)) })
            add(JellyMenuRow(Icons.Filled.CloudDownload, "Request on server") {
                request(listOf(a, playable.album?.takeIf { it.isNotBlank() } ?: name).joinToString(" "))
            })
        }
        addAll(extra)
    }
}
