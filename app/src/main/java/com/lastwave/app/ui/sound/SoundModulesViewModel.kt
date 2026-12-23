package com.lastwave.app.ui.sound

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.network.NetworkMonitor
import com.lastwave.app.data.skin.GithubPackage
import com.lastwave.app.data.skin.OnlineSkin
import com.lastwave.app.data.skin.OnlineSkinState
import com.lastwave.app.data.skin.PluginCatalog
import com.lastwave.app.data.skin.PluginKind
import com.lastwave.app.data.skin.SkinParser
import com.lastwave.app.data.sound.InvalidSound
import com.lastwave.app.data.sound.SoundModules
import com.lastwave.app.data.sound.SoundSpec
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.NativeAudioEngine
import com.lastwave.app.ui.skin.OnlineList
import com.lastwave.app.ui.skin.PluginMarket
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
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
    catalog: PluginCatalog,
    network: NetworkMonitor,
) : ViewModel() {

    val installed = modules.installed
    val active = modules.active
    val trying = modules.trying
    val market = PluginMarket(PluginKind.SOUND, catalog, network, viewModelScope)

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
        data class RepoAdded(val count: Int) : Notice
        data object RefreshFailed : Notice
    }

    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice.asStateFlow()

    fun clearNotice() {
        _notice.value = null
    }

    fun turnOn(id: String?) = change { modules.turnOn(id) }

    fun delete(id: String) = change { modules.delete(id) }

    /** The id being fetched, empty for one from a file or link; one at a time. */
    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

    /** What can be done with each online module, by id; read off the main thread as it looks at files. */
    val states: StateFlow<Map<String, OnlineSkinState>> = combine(market.online, modules.installed) { online, installed ->
        (online as? OnlineList.Ready)?.skins.orEmpty().associate { it.id to modules.stateOf(it, installed) }
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun refresh() = market.refresh { _notice.value = Notice.RefreshFailed }

    fun openLink(link: String) = work(id = "") {
        market.open(link) { _notice.value = Notice.RepoAdded(it) }?.let { add(update = false) { installFrom(it) } }
    }

    fun pick(found: GithubPackage) = work(id = "") { add(update = false) { installFrom(found) } }

    private suspend fun installFrom(found: GithubPackage) = modules.installFrom({ market.fetch(found, it) }, ::refusal)

    private var trial: Job? = null

    fun tryOut(sound: OnlineSkin) {
        trial = work(sound.id) { modules.startTrying(sound.id, modules.fetchForTrying(sound, ::refusal)) }
    }

    fun stopTrying() {
        trial?.cancel()
        modules.stopTrying()
    }

    override fun onCleared() = modules.stopTrying()

    fun logoOf(id: String): File = modules.logoOf(id)

    fun import(uri: Uri) = work(id = "") { add(update = false) { modules.import(uri, ::refusal) } }

    fun install(sound: OnlineSkin, update: Boolean) = work(sound.id) { add(update) { modules.install(sound, ::refusal) } }

    private fun refusal(sound: SoundSpec): String? = engine.get().soundProblem(sound.program)

    // An update leaves the choice of module alone; a new one goes on at once.
    private suspend fun add(update: Boolean, get: suspend () -> SoundSpec) {
        val sound = get()
        if (!update) modules.turnOn(sound.id)
        _notice.value = Notice.Installed(sound.name, if (update) sound.version else null)
    }

    private fun work(id: String, block: suspend () -> Unit): Job? {
        if (_busy.value != null) return null
        _busy.value = id
        return viewModelScope.launch {
            try {
                block()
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
