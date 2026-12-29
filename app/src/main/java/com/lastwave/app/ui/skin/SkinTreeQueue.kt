package com.lastwave.app.ui.skin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.R
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinQueue
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState

/** Queue positions by folder. With nothing playing, every song is still to come. */
internal class QueueFolders(size: Int, currentIndex: Int) {
    private val current = currentIndex.takeIf { it in 0 until size } ?: -1
    val played: IntRange = 0 until current.coerceAtLeast(0)
    val playing: IntRange = if (current >= 0) current..current else IntRange.EMPTY
    val next: IntRange = current + 1 until size
}

/** The queue page of a skin that asks for it as a folder tree. */
@Composable
internal fun SkinTreeQueue(
    skin: Skin,
    spec: SkinQueue,
    state: MusicPlayerState,
    player: MusicPlayer,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val colors = MaterialTheme.colorScheme
    SkinBarIcons(colors.onBackground)
    val family = rememberSkinFont(skin, skin.theme.font) ?: FontFamily.Monospace
    val text = TextStyle(fontFamily = family, fontSize = 15.sp, lineHeight = 22.sp, color = colors.onBackground)
    val queue = state.queue
    val folders = QueueFolders(queue.size, state.currentIndex)
    val keys = remember(queue) { queueKeys(queue) }
    val list = rememberLazyListState()
    // Songs stay in their folder: one dragged into a folded one would vanish under the finger.
    val ranges = remember(queue.size, state.currentIndex) { listOf(folders.played, folders.next) }
    val reorder = rememberQueueReorder(list, player, keys, ranges)
    // Played starts folded, so the page opens on the playing song.
    var playedOpen by rememberSaveable { mutableStateOf(false) }
    var nextOpen by rememberSaveable { mutableStateOf(true) }
    val playedName = stringResource(R.string.skin_tree_played, folders.played.count())
    val playingName = stringResource(R.string.skin_tree_playing)
    val nextName = stringResource(R.string.skin_tree_next, folders.next.count())
    val removeLabel = stringResource(R.string.menu_remove_from_queue)

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(spec.header, style = text.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(vertical = 12.dp))
            TerminalButton("[x]", stringResource(R.string.skin_cd_collapse), text, onClose)
        }
        HorizontalDivider(color = colors.outline)
        LazyColumn(Modifier.weight(1f), list, contentPadding = PaddingValues(vertical = 12.dp)) {
            fun folder(name: String, songs: IntRange, open: Boolean, last: Boolean, style: TextStyle, onToggle: (() -> Unit)?) {
                if (songs.isEmpty()) return
                item {
                    val sign = if (onToggle == null) "" else if (open) "[-] " else "[+] "
                    Text(
                        text = (if (last) "└── " else "├── ") + sign + name,
                        style = text.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (onToggle != null) Modifier.clickable(role = Role.Button, onClick = onToggle) else Modifier)
                            .padding(vertical = 10.dp),
                    )
                }
                if (!open) return
                items(songs.count(), key = { keys[songs.first + it] }) { row ->
                    val index = songs.first + row
                    val track = queue[index]
                    val branch = (if (last) "    " else "│   ") + if (index == songs.last) "└── " else "├── "
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .queueRow(this, reorder, keys[index])
                            .clickable(role = Role.Button) { player.seekToQueueItem(index) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "$branch${track.title} - ${track.artist}",
                            style = style,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (spec.reorder && onToggle != null && songs.first != songs.last) {
                            Text(
                                "[=]",
                                style = text.copy(color = colors.onSurfaceVariant, fontWeight = FontWeight.Bold),
                                modifier = Modifier
                                    .queueHandle(reorder, keys[index], track.title)
                                    .padding(horizontal = 12.dp, vertical = 14.dp),
                            )
                        }
                        TerminalButton("[rm]", "$removeLabel: ${track.title}", text.copy(color = colors.onSurfaceVariant)) {
                            player.removeQueueItem(index)
                        }
                    }
                }
            }
            val muted = text.copy(color = colors.onSurfaceVariant)
            val playing = text.copy(color = colors.primary, fontWeight = FontWeight.Bold)
            folder(playedName, folders.played, playedOpen, last = false, style = muted) { playedOpen = !playedOpen }
            folder(playingName, folders.playing, open = true, last = folders.next.isEmpty(), style = playing, onToggle = null)
            folder(nextName, folders.next, nextOpen, last = true, style = text) { nextOpen = !nextOpen }
        }
    }
}
