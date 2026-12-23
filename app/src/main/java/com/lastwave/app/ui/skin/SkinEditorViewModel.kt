package com.lastwave.app.ui.skin

import android.net.Uri
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinHistory
import com.lastwave.app.data.skin.SkinParser
import com.lastwave.app.data.skin.SkinStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import javax.inject.Inject

/** Edits one skin's `skin.json` in place; the skin is turned on, so the app itself is the preview. */
@HiltViewModel
class SkinEditorViewModel @Inject constructor(
    private val store: SkinStore,
    handle: SavedStateHandle,
) : ViewModel() {

    private val id = handle.get<String>("id").orEmpty()

    val skin: StateFlow<Skin?> = store.installed.map { list -> list.firstOrNull { it.id == id } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Free-form pages as written, so keys the editor does not know survive it. */
    private val _pages = MutableStateFlow<List<List<JsonObject>>>(emptyList())
    val pages: StateFlow<List<List<JsonObject>>> = _pages.asStateFlow()

    /** True: exported. False: something could not be saved. */
    private val _notice = MutableStateFlow<Boolean?>(null)
    val notice: StateFlow<Boolean?> = _notice.asStateFlow()

    private val history = SkinHistory()
    private val turn = Mutex()

    /** Whether there is something to undo, and to redo. */
    private val _steps = MutableStateFlow(false to false)
    val steps: StateFlow<Pair<Boolean, Boolean>> = _steps.asStateFlow()

    init {
        saving {
            store.refresh()
            // Already on somewhere: it is edited where it is worn.
            if (store.active.value.partsOf(id).isEmpty()) store.wear(id)
            store.dropUnusedFiles(id)
            readPages()
        }
    }

    private suspend fun readPages() {
        val player = store.manifest(id)?.get("player") as? JsonObject
        _pages.value = player?.let(SkinParser::rawPages).orEmpty()
            .map { page -> (page as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty() }
    }

    /** Undoes the last change, or redoes the last undone one. */
    fun step(back: Boolean) {
        saving {
            turn.withLock {
                history.step(back) { store.edit(id, it) }
                readPages()
                _steps.value = history.canUndo to history.canRedo
            }
        }
    }

    private suspend fun edit(patch: JsonObject) = turn.withLock {
        history.record(patch, store.edit(id, patch))
        _steps.value = history.canUndo to history.canRedo
    }

    fun set(path: String, value: JsonElement) {
        saving { edit(SkinParser.patchOf(path, value)) }
    }

    fun set(path: String, value: String?) {
        val json: JsonElement = if (value == null) JsonNull else JsonPrimitive(value)
        set(path, json)
    }

    fun set(path: String, value: Boolean) {
        val json: JsonElement = JsonPrimitive(value)
        set(path, json)
    }

    fun set(path: String, value: Float) {
        val json: JsonElement = JsonPrimitive(value)
        set(path, json)
    }

    /** Copies a picked file into the skin and points [path] at it. */
    fun setFile(path: String, slot: String, uri: Uri, also: JsonObject? = null) {
        saving {
            val file = JsonPrimitive(store.addFile(id, slot, uri))
            edit(SkinParser.merge(SkinParser.patchOf(path, file), also))
        }
    }

    /** Shown at once; the file follows. */
    fun setPage(index: Int, elements: List<JsonObject>) {
        val patch = pagePatch(index, elements)
        saving { edit(patch) }
    }

    private fun pagePatch(index: Int, elements: List<JsonObject>): JsonObject {
        val next = _pages.value.toMutableList().also { if (index < it.size) it[index] = elements else it.add(elements) }
        _pages.value = next
        return SkinParser.patchOf("player.pages", JsonArray(next.map { JsonArray(it) }))
    }

    fun setFree(on: Boolean) {
        val free = SkinParser.patchOf("player.free", JsonPrimitive(on))
        // One patch, so one undo takes back both.
        val patch = if (on && _pages.value.all { it.isEmpty() }) SkinParser.merge(pagePatch(0, StarterPage), free) else free
        saving { edit(patch) }
    }

    fun export(uri: Uri) {
        saving {
            store.export(id, uri)
            _notice.value = true
        }
    }

    fun clearNotice() {
        _notice.value = null
    }

    // Leaving the page right after a change must not drop it.
    private fun saving(work: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                withContext(NonCancellable) { work() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("SkinEditor", "could not save skin $id", e)
                _notice.value = false
            }
        }
    }

    private companion object {
        fun part(type: String, y: Float) = JsonObject(mapOf("type" to JsonPrimitive(type), "y" to JsonPrimitive(y)))

        val StarterPage = listOf(
            part("topbar", 0.04f),
            part("artwork", 0.36f),
            part("info", 0.66f),
            part("seekbar", 0.75f),
            part("controls", 0.85f),
            part("actions", 0.95f),
        )
    }
}
