package com.lastwave.app.ui.player

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.local.SettingsPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import javax.inject.Inject

/** How much extra blur sits behind lyrics (0 = default, 1 = maximum). Kept here so the player and the options menu share it. */
object LyricsLook {
    val blur = MutableStateFlow(0.35f)
    @Volatile private var loaded = false
    fun load(c: Context) {
        if (loaded) return
        loaded = true
        blur.value = c.getSharedPreferences("jw_lyrics_look", Context.MODE_PRIVATE).getFloat("blur", 0.35f)
    }
    fun save(c: Context, v: Float) {
        blur.value = v
        c.getSharedPreferences("jw_lyrics_look", Context.MODE_PRIVATE).edit().putFloat("blur", v).apply()
    }
}

@HiltViewModel
class LyricsLookViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsPreferences,
) : ViewModel() {
    init { LyricsLook.load(context) }
    val fluid: StateFlow<Boolean> = settings.settings.map { it.lyricsRotatingBackgroundEnabled }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun setFluid(on: Boolean) { viewModelScope.launch { settings.setLyricsRotatingBackgroundEnabled(on) } }
    fun setBlur(v: Float) = LyricsLook.save(context, v)
}

/** "Background" block in the lyrics options menu: the fluid (Apple Music style) toggle and a blur slider. */
@Composable
internal fun LyricsLookSection() {
    val vm: LyricsLookViewModel = hiltViewModel()
    val fluid by vm.fluid.collectAsStateWithLifecycle()
    val blur by LyricsLook.blur.collectAsStateWithLifecycle()
    var local by remember(blur) { mutableFloatStateOf(blur) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Fluid background", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text("Moving colours from the album art", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = fluid, onCheckedChange = vm::setFluid)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Background blur", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            Text("${(local * 100).toInt()}%", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        }
        Slider(value = local, onValueChange = { local = it; LyricsLook.blur.value = it }, onValueChangeFinished = { vm.setBlur(local) })
    }
}
