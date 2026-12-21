package com.lastwave.app.ui.skin

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lastwave.app.R
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinLooks

/** Which of the app's own settings the skins on set, and the skins layered under the active one. */
internal fun LazyListScope.skinLayers(installed: List<Skin>, active: Skin?, layers: List<String>, onLayers: (List<String>) -> Unit) {
    active ?: return
    if (active.looks.isNotEmpty()) {
        item(key = "looks") {
            val names = SkinLooks.all.filter { it.id in active.looks }.mapNotNull { LookNames[it.id] }.map { stringResource(it) }
            Text(
                stringResource(R.string.skin_looks_controls, names.joinToString(", ")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
    val others = installed.filter { it.id != active.id }
    if (others.isEmpty()) return
    val on = layers.mapNotNull { id -> others.firstOrNull { it.id == id } }
    item(key = "header/layers") { SkinSectionHeader(stringResource(R.string.skin_layers_section)) }
    item(key = "layers/hint") {
        Text(
            stringResource(R.string.skin_layers_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
    itemsIndexed(on, key = { _, skin -> "layer/${skin.id}" }) { index, skin ->
        val ids = on.map { it.id }
        fun move(to: Int) = onLayers(ids.toMutableList().apply { add(to, removeAt(index)) })
        ListItem(
            modifier = Modifier.fillMaxWidth(),
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
            headlineContent = { Text("${index + 1}. ${skin.name}") },
            trailingContent = {
                Row {
                    if (index > 0) {
                        IconButton(onClick = { move(index - 1) }) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = stringResource(R.string.skin_layer_up, skin.name))
                        }
                    }
                    if (index < on.lastIndex) {
                        IconButton(onClick = { move(index + 1) }) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = stringResource(R.string.skin_layer_down, skin.name))
                        }
                    }
                    IconButton(onClick = { onLayers(ids - skin.id) }) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.skin_layer_remove, skin.name))
                    }
                }
            },
        )
    }
    itemsIndexed(others - on.toSet(), key = { _, skin -> "layer-add/${skin.id}" }) { _, skin ->
        ListItem(
            modifier = Modifier.fillMaxWidth(),
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
            headlineContent = { Text(skin.name, color = MaterialTheme.colorScheme.onSurfaceVariant) },
            trailingContent = {
                IconButton(onClick = { onLayers(on.map { it.id } + skin.id) }) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.skin_layer_add, skin.name))
                }
            },
        )
    }
}

private val LookNames = mapOf(
    "themeMode" to R.string.skin_look_themeMode,
    "accent" to R.string.skin_look_accent,
    "colorMode" to R.string.skin_look_colorMode,
    "nowPlayingColors" to R.string.skin_look_nowPlayingColors,
    "pureBlack" to R.string.skin_look_pureBlack,
    "glass" to R.string.skin_look_glass,
    "floatingNavBar" to R.string.skin_look_floatingNavBar,
    "collapsingNavBar" to R.string.skin_look_collapsingNavBar,
    "appFont" to R.string.skin_look_appFont,
    "boldFont" to R.string.skin_look_boldFont,
    "menuBlur" to R.string.skin_look_menuBlur,
    "classicTrackMenu" to R.string.skin_look_classicTrackMenu,
    "playerStyle" to R.string.skin_look_playerStyle,
    "playerBackground" to R.string.skin_look_playerBackground,
    "playerColors" to R.string.skin_look_playerColors,
    "playerColor" to R.string.skin_look_playerColor,
    "playerGlass" to R.string.skin_look_playerGlass,
    "backgroundBeat" to R.string.skin_look_backgroundBeat,
    "seekbar" to R.string.skin_look_seekbar,
    "lyricsStyle" to R.string.skin_look_lyricsStyle,
    "lyricsSize" to R.string.skin_look_lyricsSize,
    "lyricsCentered" to R.string.skin_look_lyricsCentered,
    "lyricsMovingBackground" to R.string.skin_look_lyricsMovingBackground,
    "playerMiniLyrics" to R.string.skin_look_playerMiniLyrics,
    "miniPlayer" to R.string.skin_look_miniPlayer,
    "miniTimeline" to R.string.skin_look_miniTimeline,
    "canvasBlur" to R.string.skin_look_canvasBlur,
    "canvasFullBleed" to R.string.skin_look_canvasFullBleed,
    "videoFullBleed" to R.string.skin_look_videoFullBleed,
)
