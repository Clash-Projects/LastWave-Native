package com.lastwave.app.ui.skin

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.network.NetworkMonitor
import com.lastwave.app.data.skin.GithubPackage
import com.lastwave.app.data.skin.OnlineSkin
import com.lastwave.app.data.skin.OnlineSkinState
import com.lastwave.app.data.skin.OnlineSkinVersion
import com.lastwave.app.data.skin.PluginCatalog
import com.lastwave.app.data.skin.PluginKind
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinGallery
import com.lastwave.app.data.skin.SkinParser
import com.lastwave.app.data.skin.SkinStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The online skins on the Skins page. */
@HiltViewModel
class SkinGalleryViewModel @Inject constructor(
    private val store: SkinStore,
    private val gallery: SkinGallery,
    catalog: PluginCatalog,
    network: NetworkMonitor,
) : ViewModel() {

    val market = PluginMarket(PluginKind.SKIN, catalog, network, viewModelScope)

    /** What can be done with each online skin, by id; read off the main thread as it looks at files. */
    val states: StateFlow<Map<String, OnlineSkinState>> = combine(market.online, store.installed) { online, installed ->
        (online as? OnlineList.Ready)?.skins.orEmpty().associate { it.id to gallery.stateOf(it, installed) }
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** The id being installed, empty for one from a link; one at a time. */
    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice.asStateFlow()

    fun refresh() = market.refresh { _notice.value = Notice.RefreshFailed }

    fun openLink(link: String) = work(id = "") {
        market.open(link) { _notice.value = Notice.RepoAdded(it) }?.let { installFrom(it) }
    }

    fun pick(found: GithubPackage) = work(id = "") { installFrom(found) }

    private suspend fun installFrom(found: GithubPackage) {
        val skin = gallery.installFrom(found.name) { market.fetch(found, it) }
        store.wear(skin.id)
        _notice.value = Notice.Installed(skin.name, null)
    }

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
    private fun install(id: String, update: Boolean, get: suspend () -> Skin) = work(id) {
        val skin = get()
        if (!update) store.wear(skin.id)
        _notice.value = Notice.Installed(skin.name, if (update) skin.version else null)
    }

    private fun work(id: String, block: suspend () -> Unit) {
        if (_busy.value != null) return
        _busy.value = id
        viewModelScope.launch {
            try {
                block()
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

    sealed interface Notice {
        /** [version] is the one an installed skin moved to, null for a new skin. */
        data class Installed(val name: String, val version: String?) : Notice
        data class AllUpdated(val done: Int, val failed: Int) : Notice
        data class Failed(val reason: String?) : Notice
        data class RepoAdded(val count: Int) : Notice
        data object RefreshFailed : Notice
    }
}
