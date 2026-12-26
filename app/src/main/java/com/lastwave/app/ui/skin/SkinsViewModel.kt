package com.lastwave.app.ui.skin

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.skin.SkinParser
import com.lastwave.app.data.skin.SkinPart
import com.lastwave.app.data.skin.SkinStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class SkinsViewModel @Inject constructor(
    private val store: SkinStore,
) : ViewModel() {

    val installed = store.installed
    val active = store.active

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** The last import's outcome for a snackbar: an installed skin's name, or why the zip was refused. */
    private val _notice = MutableStateFlow<ImportNotice?>(null)
    val notice: StateFlow<ImportNotice?> = _notice.asStateFlow()

    init {
        viewModelScope.launch { store.refresh() }
        if (store.consumeTurnedOffAfterCrashes()) _notice.value = ImportNotice.TurnedOffAfterCrashes
    }

    fun import(uri: Uri) = viewModelScope.launch {
        _busy.value = true
        _notice.value = runCatching { store.import(uri) }.fold(
            onSuccess = { skin ->
                store.wear(skin.id)
                ImportNotice.Installed(skin.name)
            },
            onFailure = { ImportNotice.Failed((it as? SkinParser.InvalidSkin)?.message) },
        )
        _busy.value = false
    }

    fun create(name: String, onCreated: (String) -> Unit) = viewModelScope.launch {
        runCatching { store.create(name) }
            .onSuccess(onCreated)
            .onFailure { _notice.value = ImportNotice.Failed(it.message) }
    }

    /** Null [id] is LastWave's own look. */
    fun wear(id: String?, parts: Set<SkinPart> = SkinPart.entries.toSet()) = store.wear(id, parts)

    fun setOption(skinId: String, option: String, on: Boolean) = viewModelScope.launch { store.setOption(skinId, option, on) }

    /** [value] null goes back to the skin's default. */
    fun setSetting(skinId: String, setting: String, value: String?) = viewModelScope.launch {
        withContext(NonCancellable) { store.setSetting(skinId, setting, value) }
    }

    fun setPicture(skinId: String, setting: String, uri: Uri) = viewModelScope.launch {
        withContext(NonCancellable) { runCatching { store.setPicture(skinId, setting, uri) } }
            .onFailure { _notice.value = ImportNotice.PictureFailed }
    }

    fun resetSettings(skinId: String) = viewModelScope.launch {
        withContext(NonCancellable) { store.resetSettings(skinId) }
    }

    // A half-deleted folder would linger if the screen closed mid-delete.
    fun delete(id: String) = viewModelScope.launch {
        withContext(NonCancellable) { store.delete(id) }
    }

    fun clearNotice() {
        _notice.value = null
    }

    sealed interface ImportNotice {
        data class Installed(val name: String) : ImportNotice
        data class Failed(val reason: String?) : ImportNotice
        data object PictureFailed : ImportNotice
        data object TurnedOffAfterCrashes : ImportNotice
    }
}
