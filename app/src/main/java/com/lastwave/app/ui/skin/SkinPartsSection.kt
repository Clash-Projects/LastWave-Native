package com.lastwave.app.ui.skin

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lastwave.app.R
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinLooks
import com.lastwave.app.data.skin.SkinPageMode
import com.lastwave.app.data.skin.SkinPart
import com.lastwave.app.data.skin.SkinSet
import com.lastwave.app.data.skin.parts
import com.lastwave.app.ui.common.ExpressiveModalSheet
import com.lastwave.app.ui.common.ExpressiveSegmentedGroup
import com.lastwave.app.ui.common.ExpressiveSegmentedOptionRow
import com.lastwave.app.ui.common.groupPositionFor

@get:StringRes
internal val SkinPart.label: Int
    get() = when (this) {
        SkinPart.INTERFACE -> R.string.skin_part_interface
        SkinPart.PLAYER -> R.string.skin_part_player
        SkinPart.LYRICS -> R.string.skin_part_lyrics
    }

/** What each part of the app wears, and which of the app's own settings the skins on set. */
internal fun LazyListScope.skinParts(skins: SkinSet, onPart: (SkinPart) -> Unit) {
    item(key = "header/parts") { SkinSectionHeader(stringResource(R.string.skin_parts_section)) }
    items(SkinPart.entries, key = { "part/${it.name}" }) { part ->
        ListItem(
            modifier = Modifier.fillMaxWidth().clickable { onPart(part) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
            headlineContent = { Text(stringResource(part.label)) },
            supportingContent = { Text(skins[part]?.name ?: stringResource(R.string.skin_default)) },
            trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
        )
    }
    val looks = skins.looks
    if (looks.isNotEmpty()) {
        item(key = "looks") {
            val names = SkinLooks.all.filter { it.id in looks }.mapNotNull { LookNames[it.id] }.map { stringResource(it) }
            Text(
                stringResource(R.string.skin_looks_controls, names.joinToString(", ")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

/** Asks how much of the app [skin] is to dress; a part it brings nothing for can't be picked alone. */
@Composable
internal fun SkinWearSheet(skin: Skin, skins: SkinSet, onWear: (Set<SkinPart>) -> Unit, onDismiss: () -> Unit) {
    val all = SkinPart.entries.toSet()
    val worn = skins.partsOf(skin.id)
    ExpressiveModalSheet(title = skin.name, icon = Icons.Rounded.Palette, onDismiss = onDismiss, scrollable = true) {
        ExpressiveSegmentedGroup {
            ExpressiveSegmentedOptionRow(
                selected = worn == all,
                position = groupPositionFor(0, all.size + 1),
                title = stringResource(R.string.skin_wear_full),
                subtitle = stringResource(R.string.skin_wear_full_sub),
                onClick = {
                    onWear(all)
                    onDismiss()
                },
            )
            SkinPart.entries.forEachIndexed { index, part ->
                val has = part in skin.parts
                ExpressiveSegmentedOptionRow(
                    selected = worn == setOf(part),
                    position = groupPositionFor(index + 1, all.size + 1),
                    title = stringResource(R.string.skin_wear_only, stringResource(part.label)),
                    subtitle = if (has) null else stringResource(R.string.skin_part_missing),
                    enabled = has,
                    onClick = {
                        onWear(setOf(part))
                        onDismiss()
                    },
                )
            }
        }
    }
}

/** Picks what [part] wears: LastWave's own look, or an installed skin that has that part. */
@Composable
internal fun SkinPartSheet(part: SkinPart, skins: SkinSet, installed: List<Skin>, onWear: (String?) -> Unit, onDismiss: () -> Unit) {
    // A full skin can dress a part it has no page of its own for, so what is worn now is always listed.
    val choices = listOf(null) + installed.filter { part in it.parts || it.id == skins[part]?.id }
    ExpressiveModalSheet(title = stringResource(part.label), icon = Icons.Rounded.Palette, onDismiss = onDismiss, scrollable = true) {
        ExpressiveSegmentedGroup {
            choices.forEachIndexed { index, skin ->
                ExpressiveSegmentedOptionRow(
                    selected = skins[part]?.id == skin?.id,
                    position = groupPositionFor(index, choices.size),
                    title = skin?.name ?: stringResource(R.string.skin_default),
                    onClick = {
                        onWear(skin?.id)
                        onDismiss()
                    },
                )
            }
        }
    }
}

@get:StringRes
internal val SkinPageMode.label: Int
    get() = when (this) {
        SkinPageMode.BOTH -> R.string.skin_page_mode_both
        SkinPageMode.THEME -> R.string.skin_page_mode_theme
        SkinPageMode.LASTWAVE -> R.string.skin_page_mode_lastwave
    }

/** Picks between the pages [skin] brings and LastWave's own. */
@Composable
internal fun SkinPagesSheet(skin: Skin, onPick: (SkinPageMode) -> Unit, onDismiss: () -> Unit) {
    ExpressiveModalSheet(title = stringResource(R.string.skin_page_mode), icon = Icons.Rounded.Palette, onDismiss = onDismiss, scrollable = true) {
        ExpressiveSegmentedGroup {
            SkinPageMode.entries.forEachIndexed { index, mode ->
                ExpressiveSegmentedOptionRow(
                    selected = skin.pageMode == mode,
                    position = groupPositionFor(index, SkinPageMode.entries.size),
                    title = stringResource(mode.label),
                    onClick = {
                        onPick(mode)
                        onDismiss()
                    },
                )
            }
        }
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
