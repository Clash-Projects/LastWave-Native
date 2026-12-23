package com.lastwave.app.ui.sound

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.sound.InvalidSound
import com.lastwave.app.data.sound.SoundModules
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.NativeAudioEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class SoundModulesViewModel @Inject constructor(
    private val modules: SoundModules,
    private val engine: dagger.Lazy<NativeAudioEngine>,
    private val player: MusicPlayer,
) : ViewModel() {

    val installed = modules.installed
    val active = modules.active

    enum class Trouble { BYPASSED, OVERLOADED }

    /** Why the module that is on cannot be heard. Looked at only while the page is open. */
    val trouble: StateFlow<Trouble?> = flow {
        while (true) {
            emit(
                when {
                    player.isReverbBypassed -> Trouble.BYPASSED
                    engine.get().isSoundModuleOverloaded -> Trouble.OVERLOADED
                    else -> null
                },
            )
            delay(1_000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    sealed interface Notice {
        data class Installed(val name: String) : Notice
        data class Failed(val reason: String?) : Notice
    }

    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice.asStateFlow()

    fun clearNotice() {
        _notice.value = null
    }

    fun turnOn(id: String?) = change { modules.turnOn(id) }

    fun setControl(control: String, value: Float) = modules.setControl(control, value)

    fun saveControls() = change { modules.saveControls() }

    fun resetControls() = change { modules.resetControls() }

    fun delete(id: String) = change { modules.delete(id) }

    fun import(uri: Uri) = viewModelScope.launch {
        _notice.value = runCatching {
            modules.import(uri) { engine.get().soundProblem(it.program) }.also { modules.turnOn(it.id) }
        }.fold(
            onSuccess = { Notice.Installed(it.name) },
            onFailure = { Notice.Failed((it as? InvalidSound)?.message) },
        )
    }

    // Closing the page must not leave a change half written.
    private fun change(block: suspend () -> Unit) = viewModelScope.launch { withContext(NonCancellable) { block() } }
}
