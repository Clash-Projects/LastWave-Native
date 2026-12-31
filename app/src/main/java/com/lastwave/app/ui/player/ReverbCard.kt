package com.lastwave.app.ui.player

import com.lastwave.app.ui.theme.LocalIosTheme
import androidx.compose.ui.text.style.TextOverflow
import com.lastwave.app.ui.theme.LiquidSlider
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.lastwave.app.ui.theme.ThemedSwitch as Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.local.ReverbSettings
import com.lastwave.app.data.local.ReverbType
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.ui.common.ConnectedButtonGroup
import com.lastwave.app.ui.common.ConnectedButtonItem
import com.lastwave.app.ui.skin.SkinCornerShape
import kotlin.math.roundToInt

/** Reverb in the player's Audio sheet: a switch, and while it is on the kind of space and how much of it. */
@Composable
internal fun ReverbCard(player: MusicPlayer) {
    val saved by remember(player) { player.reverb }.collectAsStateWithLifecycle(initialValue = null)
    // Follows the slider between saves.
    var reverb by remember(saved) { mutableStateOf(saved ?: ReverbSettings()) }
    fun change(next: ReverbSettings, save: Boolean = true) {
        reverb = next
        player.setReverb(next, save)
    }

    Surface(
        shape = SkinCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp).animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(reverb.enabled, enabled = saved != null, role = Role.Switch) { change(reverb.copy(enabled = it)) },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.player_reverb),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(
                            if (reverb.enabled && player.isReverbBypassed) R.string.player_reverb_bypassed else R.string.player_reverb_sub,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = if (LocalIosTheme.current) 1 else Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = reverb.enabled, onCheckedChange = null, onDragCommit = { if (saved != null) change(reverb.copy(enabled = it)) })
            }
            if (reverb.enabled) {
                ConnectedButtonGroup(
                    items = ReverbType.entries.map { ConnectedButtonItem(stringResource(it.label)) },
                    selectedIndex = reverb.type.ordinal,
                    onSelect = { change(reverb.copy(type = ReverbType.entries[it])) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                val amount = stringResource(R.string.player_reverb_amount)
                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(amount, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text("${(reverb.amount * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                    LiquidSlider(
                        value = reverb.amount,
                        onValueChange = { change(reverb.copy(amount = it), save = false) },
                        onValueChangeFinished = { change(reverb) },
                        valueRange = 0.05f..1f,
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = amount },
                    )
                }
            }
        }
    }
}

private val ReverbType.label: Int
    get() = when (this) {
        ReverbType.ROOM -> R.string.player_reverb_room
        ReverbType.HALL -> R.string.player_reverb_hall
        ReverbType.PLATE -> R.string.player_reverb_plate
    }
