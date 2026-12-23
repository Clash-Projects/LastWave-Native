package com.lastwave.app.ui.sound

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.network.NetworkMonitor
import com.lastwave.app.data.skin.OnlineSkin
import com.lastwave.app.data.skin.OnlineSkinState
import com.lastwave.app.data.skin.SkinParser
import com.lastwave.app.data.sound.InvalidSound
import com.lastwave.app.data.sound.SoundModules
import com.lastwave.app.data.sound.SoundPreset
import com.lastwave.app.data.sound.SoundSpec
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.NativeAudioEngine
import com.lastwave.app.ui.skin.SkinGalleryViewModel.OnlineList
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class SoundModulesViewModel @Inject constructor(
    private val modules: SoundModules,
    private val engine: dagger.Lazy<NativeAudioEngine>,
    private val player: MusicPlayer,
    private val network: NetworkMonitor,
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
        /** [version] is the one an installed module moved to, null for a new one. */
        data class Installed(val name: String, val version: String?) : Notice
        data class Failed(val reason: String?) : Notice
    }

    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice.asStateFlow()

    fun clearNotice() {
        _notice.value = null
    }

    fun turnOn(id: String?) = change { modules.turnOn(id) }

    fun setControl(control: String, value: Float) = modules.setControl(control, value)

    fun use(preset: SoundPreset) = change { modules.use(preset) }

    fun saveControls() = change { modules.saveControls() }

    fun resetControls() = change { modules.resetControls() }

    fun delete(id: String) = change { modules.delete(id) }

    /** The id being fetched; one at a time. */
    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

    private val _online = MutableStateFlow<OnlineList>(OnlineList.Closed)
    val online: StateFlow<OnlineList> = _online.asStateFlow()

    /** What can be done with each online module, by id; read off the main thread as it looks at files. */
    val states: StateFlow<Map<String, OnlineSkinState>> = combine(_online, modules.installed) { online, installed ->
        (online as? OnlineList.Ready)?.skins.orEmpty().associate { it.id to modules.stateOf(it, installed) }
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    init {
        viewModelScope.launch {
            if (modules.canUpdate(modules.installed.first { it.isNotEmpty() }) && _online.value == OnlineList.Closed) browse()
        }
    }

    fun browse() {
        if (_online.value == OnlineList.Loading) return
        _online.value = OnlineList.Loading
        viewModelScope.launch {
            _online.value = try {
                OnlineList.Ready(modules.onlineSounds())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (network.isCurrentlyConnected()) OnlineList.Failed else OnlineList.Offline
            }
        }
    }

    fun logoOf(id: String): File = modules.logoOf(id)

    suspend fun logo(sound: OnlineSkin): ByteArray? = try {
        modules.logo(sound)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    fun import(uri: Uri) = add(id = "", update = false) { modules.import(uri, ::refusal) }

    fun install(sound: OnlineSkin, update: Boolean) = add(sound.id, update) { modules.install(sound, ::refusal) }

    private fun refusal(sound: SoundSpec): String? = engine.get().soundProblem(sound.program)

    // An update leaves the choice of module alone; a new one goes on at once.
    private fun add(id: String, update: Boolean, work: suspend () -> SoundSpec) {
        if (_busy.value != null) return
        _busy.value = id
        viewModelScope.launch {
            try {
                val sound = work()
                if (!update) modules.turnOn(sound.id)
                _notice.value = Notice.Installed(sound.name, if (update) sound.version else null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _notice.value = Notice.Failed(if (e is InvalidSound || e is SkinParser.InvalidSkin) e.message else null)
            } finally {
                _busy.value = null
            }
        }
    }

    // Closing the page must not leave a change half written.
    private fun change(block: suspend () -> Unit) = viewModelScope.launch { withContext(NonCancellable) { block() } }
}
