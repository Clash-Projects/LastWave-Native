package com.lastwave.app.ui.skin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Palette
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lastwave.app.R
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinStore
import com.lastwave.app.ui.common.ExpressiveModalSheet
import com.lastwave.app.ui.common.ExpressiveSegmentedGroup
import com.lastwave.app.ui.common.ExpressiveSegmentedOptionRow
import com.lastwave.app.ui.common.groupPositionFor
import com.lastwave.app.ui.settings.SectionLabel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** More than one player, or a player with sub-styles: something to pick. */
internal val Skin.hasPlayerChoice: Boolean
    get() = players.size > 1 || players.any { it.variants.size > 1 }

@HiltViewModel
class SkinPlayersViewModel @Inject constructor(private val store: SkinStore) : ViewModel() {
    val active = store.active

    fun pick(skinId: String, player: String, variant: String?) = viewModelScope.launch {
        withContext(NonCancellable) { store.setPlayer(skinId, player, variant) }
    }
}

/** The row under the skin on the Skins page that opens the picker. */
@Composable
internal fun SkinPlayersRow(skin: Skin) {
    if (!skin.hasPlayerChoice) return
    var open by rememberSaveable(skin.id) { mutableStateOf(false) }
    if (open) SkinPlayerPicker { open = false }
    val player = skin.players.firstOrNull { it.id == skin.playerId }
    ListItem(
        modifier = Modifier.fillMaxWidth().clickable { open = true }.padding(start = 40.dp),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
        headlineContent = { Text(stringResource(R.string.skin_players_title)) },
        supportingContent = if (player == null) null else {
            { Text(listOfNotNull(player.name, player.variants.firstOrNull { it.id == skin.variantId }?.name).joinToString(" · ")) }
        },
        trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
    )
}

/** The on skin's players and the sub-styles of the one picked; the app follows each tap at once. */
@Composable
internal fun SkinPlayerPicker(onDismiss: () -> Unit) {
    val viewModel: SkinPlayersViewModel = hiltViewModel()
    val skins by viewModel.active.collectAsStateWithLifecycle()
    val current = skins.player
    if (current == null || !current.hasPlayerChoice) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    ExpressiveModalSheet(
        title = stringResource(R.string.skin_players_title),
        icon = Icons.Rounded.Palette,
        onDismiss = onDismiss,
        scrollable = true,
    ) {
        if (current.players.size > 1) {
            SectionLabel(stringResource(R.string.skin_players_player))
            ExpressiveSegmentedGroup {
                current.players.forEachIndexed { index, player ->
                    ExpressiveSegmentedOptionRow(
                        selected = player.id == current.playerId,
                        position = groupPositionFor(index, current.players.size),
                        title = player.name,
                        onClick = { viewModel.pick(current.id, player.id, null) },
                    )
                }
            }
        }
        val variants = current.players.firstOrNull { it.id == current.playerId }?.variants.orEmpty()
        if (variants.size > 1) {
            Spacer(Modifier.height(16.dp))
            SectionLabel(stringResource(R.string.skin_players_style))
            ExpressiveSegmentedGroup {
                variants.forEachIndexed { index, variant ->
                    ExpressiveSegmentedOptionRow(
                        selected = variant.id == current.variantId,
                        position = groupPositionFor(index, variants.size),
                        title = variant.name,
                        onClick = { current.playerId?.let { viewModel.pick(current.id, it, variant.id) } },
                    )
                }
            }
        }
    }
}
