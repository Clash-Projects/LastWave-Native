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
    var source by remember { mutableStateOf(RadioSource.get(context)) }
    var plays by remember { mutableStateOf(vm.taste.eventCount()) }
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
                    else "$plays plays. Shuffle, shelves and radio follow what you play, skip and when.",
                    onClick = { plays = vm.taste.eventCount() }, position = position,
                )
                1 -> SettingsActionCard(
                    icon = Icons.Filled.Radio, iconContainer = primary, iconTint = onPrimary,
                    title = "Endless radio plays from",
                    subtitle = "${source.label}. Tap to change. Downloads are used when you're offline.",
                    onClick = {
                        val next = RadioSource.entries[(source.ordinal + 1) % RadioSource.entries.size]
                        RadioSource.set(context, next); source = next
                    },
                    position = position,
                )
                else -> SettingsActionCard(
                    icon = Icons.Filled.DeleteSweep, iconContainer = primary, iconTint = onPrimary,
                    title = "Start learning again", subtitle = "Forget what suggestions learned. Your stats are kept",
                    danger = true, onClick = { vm.taste.reset(); plays = 0 }, position = position,
                )
            }
        }
    }
}
