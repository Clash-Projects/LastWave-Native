package com.lastwave.app.ui.skin

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.network.NetworkMonitor
import com.lastwave.app.data.skin.OnlineSkin
import com.lastwave.app.data.skin.OnlineSkinState
import com.lastwave.app.data.skin.OnlineSkinVersion
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinGallery
import com.lastwave.app.data.skin.SkinParser
import com.lastwave.app.data.skin.SkinSample
import com.lastwave.app.data.skin.SkinStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The bundled and online skins on the Skins page. Nothing is fetched before [browse], which runs by itself only when a skin from the lists is installed. */
@HiltViewModel
class SkinGalleryViewModel @Inject constructor(
    private val store: SkinStore,
    private val gallery: SkinGallery,
    private val network: NetworkMonitor,
) : ViewModel() {

    private val _samples = MutableStateFlow<List<SkinSample>>(emptyList())
    val samples: StateFlow<List<SkinSample>> = _samples.asStateFlow()

    private val _online = MutableStateFlow<OnlineList>(OnlineList.Closed)
    val online: StateFlow<OnlineList> = _online.asStateFlow()

    /** What can be done with each online skin, by id; read off the main thread as it looks at files. */
    val states: StateFlow<Map<String, OnlineSkinState>> = combine(_online, store.installed) { online, installed ->
        (online as? OnlineList.Ready)?.skins.orEmpty().associate { it.id to gallery.stateOf(it, installed) }
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** The id being installed; one at a time. */
    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice.asStateFlow()

    init {
        viewModelScope.launch { _samples.value = gallery.samples() }
        viewModelScope.launch {
            if (gallery.canUpdate(store.installed.first { it.isNotEmpty() }) && _online.value == OnlineList.Closed) browse()
        }
    }

    /** Loads the online list, which also shows which online skins have updates. */
    fun browse() {
        if (_online.value == OnlineList.Loading) return
        _online.value = OnlineList.Loading
        viewModelScope.launch {
            _online.value = try {
                OnlineList.Ready(gallery.onlineSkins())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (network.isCurrentlyConnected()) OnlineList.Failed else OnlineList.Offline
            }
        }
    }

    suspend fun preview(skin: OnlineSkin): ByteArray? = try {
        gallery.preview(skin)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    fun install(sample: SkinSample, update: Boolean) = install(sample.skin.id, update) { gallery.install(sample) }

    fun stateOf(sample: SkinSample, installed: List<Skin>): OnlineSkinState = gallery.stateOf(sample, installed)

    fun install(skin: OnlineSkin, update: Boolean) = install(skin.id, update) { gallery.install(skin) }

    /** Puts an earlier version on in place of the installed one. */
    fun goBack(skin: OnlineSkin, past: OnlineSkinVersion) = install(skin.id, update = true) { gallery.install(skin, past) }

    /** One after the other; one that fails does not stop the rest. */
    fun updateAll(skins: List<OnlineSkin>) {
        if (_busy.value != null || skins.isEmpty()) return
        _busy.value = skins.first().id
        viewModelScope.launch {
            var done = 0
            try {
                skins.forEach { skin ->
                    _busy.value = skin.id
                    try {
                        gallery.install(skin)
                        done++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("SkinGallery", "could not update ${skin.id}", e)
                    }
                }
                _notice.value = Notice.AllUpdated(done, skins.size - done)
            } finally {
                _busy.value = null
            }
        }
    }

    // An update leaves the choice of skin alone; a new one goes on at once, as an imported one does.
    private fun install(id: String, update: Boolean, work: suspend () -> Skin) {
        if (_busy.value != null) return
        _busy.value = id
        viewModelScope.launch {
            try {
                val skin = work()
                if (!update) store.wear(skin.id)
                _notice.value = Notice.Installed(skin.name, if (update) skin.version else null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _notice.value = Notice.Failed((e as? SkinParser.InvalidSkin)?.message)
            } finally {
                _busy.value = null
            }
        }
    }

    fun clearNotice() {
        _notice.value = null
    }

    sealed interface OnlineList {
        data object Closed : OnlineList
        data object Loading : OnlineList
        data object Offline : OnlineList
        data object Failed : OnlineList
        data class Ready(val skins: List<OnlineSkin>) : OnlineList
    }

    sealed interface Notice {
        /** [version] is the one an installed skin moved to, null for a new skin. */
        data class Installed(val name: String, val version: String?) : Notice
        data class AllUpdated(val done: Int, val failed: Int) : Notice
        data class Failed(val reason: String?) : Notice
    }
}
