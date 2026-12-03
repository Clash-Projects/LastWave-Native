package com.lastwave.app.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.lastwave.app.data.taste.RadioSource
import com.lastwave.app.data.taste.TasteEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class TasteSettingsViewModel @Inject constructor(val taste: TasteEngine) : ViewModel()

/** Smart suggestions: where the endless radio gets songs, and starting the learning over. */
@Composable
fun TasteSettingsSection(vm: TasteSettingsViewModel = hiltViewModel()) {
    val context: Context = LocalContext.current
    val source = RadioSource.get(context)
    var plays by remember { mutableStateOf(vm.taste.eventCount()) }
    androidx.compose.runtime.LaunchedEffect(Unit) { plays = vm.taste.eventCount() }
    var confirm by remember { mutableStateOf(false) }
    val openPage = LocalJwOpen.current
    val primary = MaterialTheme.colorScheme.primaryContainer
    val onPrimary = MaterialTheme.colorScheme.onPrimaryContainer
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Smart suggestions")
        SettingsGroup(rowCount = 3) { index, position ->
            when (index) {
                0 -> SettingsActionCard(
                    icon = Icons.Filled.AutoAwesome, iconContainer = primary, iconTint = onPrimary,
                    title = "What I've learned",
                    subtitle = if (plays < 20) "$plays plays so far. Suggestions and shuffle get smarter after about 20."
                    else "$plays plays. Tap to see what it learned and why.",
                    onClick = { openPage(JwPage.LEARNED) }, position = position,
                )
                1 -> SettingsActionCard(
                    icon = Icons.Filled.Radio, iconContainer = primary, iconTint = onPrimary,
                    title = "Endless radio plays from",
                    subtitle = "${source.label}. Tap for options",
                    onClick = { openPage(JwPage.RADIO) },
                    position = position,
                )
                else -> SettingsActionCard(
                    icon = Icons.Filled.DeleteSweep, iconContainer = primary, iconTint = onPrimary,
                    title = "Start learning again", subtitle = "Forget what suggestions learned. Your stats are kept",
                    danger = true, onClick = { confirm = true }, position = position,
                )
            }
        }
    }
    if (confirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = false },
            title = { androidx.compose.material3.Text("Start learning again?") },
            text = { androidx.compose.material3.Text("Suggestions and shuffle forget what they learned about you. Your stats are kept.") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { vm.taste.reset(); plays = 0; confirm = false }) { androidx.compose.material3.Text("Forget it") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirm = false }) { androidx.compose.material3.Text("Cancel") } },
        )
    }
}
