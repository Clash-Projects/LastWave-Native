package com.lastwave.app.data.sound

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** The module that is on, with its controls where the listener left them. */
data class ActiveSound(val spec: SoundSpec, private val saved: Map<String, Float> = emptyMap()) {
    /** By control id, always within the control's range. */
    val values: Map<String, Float> = spec.controls.associate { it.id to (saved[it.id] ?: it.default).coerceIn(it.min, it.max) }

    /** As the engine wants them: 0..1, in the order of the controls. */
    fun positions(): FloatArray = FloatArray(spec.controls.size) { spec.controls[it].run { position(values.getValue(id)) } }

    /** The program starting from the listener's controls instead of the maker's; they are its last numbers. */
    fun program(): FloatArray = spec.program.copyOf().also { program ->
        val positions = positions()
        positions.copyInto(program, program.size - positions.size)
    }

    fun with(control: String, value: Float) = copy(saved = values + (control to value))
}

/** The installed sound modules: some come with the app, the rest are files the listener added. One is on at a time. */
@Singleton
class SoundModules @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
    private val applicationScope: CoroutineScope,
) {
    private val folder = File(context.filesDir, "sounds")

    private val _installed = MutableStateFlow<List<SoundSpec>>(emptyList())
    val installed: StateFlow<List<SoundSpec>> = _installed.asStateFlow()

    private val _active = MutableStateFlow<ActiveSound?>(null)
    val active: StateFlow<ActiveSound?> = _active.asStateFlow()

    init {
        applicationScope.launch(Dispatchers.IO) {
            load()
            val id = runCatching { dataStore.data.first()[ACTIVE] }.getOrNull() ?: return@launch
            val restored = activeOf(id)
            // Only if nothing was chosen while this was loading.
            _active.compareAndSet(null, restored)
        }
    }

    private fun load() {
        val bundled = context.assets.list(ASSETS).orEmpty().mapNotNull { file ->
            read(file) { context.assets.open("$ASSETS/$file").bufferedReader().use { it.readText() } }?.apply { isBundled = true }
        }
        val added = folder.listFiles { file -> file.extension == "json" }.orEmpty().sortedBy { it.name }.mapNotNull { file -> read(file.name) { file.readText() } }
        val replaced = added.mapTo(HashSet()) { it.id }
        _installed.value = bundled.filter { it.id !in replaced } + added
    }

    private fun read(name: String, text: () -> String): SoundSpec? =
        runCatching { SoundParser.parse(text()) }.onFailure { Log.w(TAG, "Sound module $name is not usable", it) }.getOrNull()

    private suspend fun activeOf(id: String): ActiveSound? {
        val spec = _installed.value.firstOrNull { it.id == id } ?: return null
        val saved = runCatching { dataStore.data.first()[valuesKey(id)] }.getOrNull().orEmpty()
        return ActiveSound(spec, decodeValues(saved))
    }

    /** Null turns modules off. */
    suspend fun turnOn(id: String?) {
        _active.value = id?.let { activeOf(it) }
        dataStore.edit {
            if (id == null) {
                it.remove(ACTIVE)
            } else {
                it[ACTIVE] = id
            }
        }
    }

    /** Heard at once; [save] is false while a slider is still moving. */
    fun setControl(control: String, value: Float, save: Boolean) {
        _active.update { it?.with(control, value) }
        val now = _active.value ?: return
        if (save) applicationScope.launch { dataStore.edit { it[valuesKey(now.spec.id)] = encodeValues(now.values) } }
    }

    suspend fun resetControls() {
        val spec = _active.value?.spec ?: return
        _active.value = ActiveSound(spec)
        dataStore.edit { it.remove(valuesKey(spec.id)) }
    }

    /** [refuse] is the engine's own check. Throws [InvalidSound] with the reason, and then nothing has changed. */
    suspend fun import(uri: Uri, refuse: (SoundSpec) -> String?): SoundSpec = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { input ->
            val bytes = input.readNBytesCompat(MAX_BYTES + 1)
            if (bytes.size > MAX_BYTES) throw InvalidSound("the file is too big for a sound module")
            bytes.decodeToString()
        } ?: throw IOException("Cannot open the file")
        val spec = SoundParser.parse(text)
        refuse(spec)?.let { throw InvalidSound(it) }
        folder.mkdirs()
        val incoming = File(folder, "${spec.id}.incoming")
        incoming.writeText(text)
        if (!incoming.renameTo(File(folder, "${spec.id}.json"))) {
            incoming.delete()
            throw IOException("Cannot store the module")
        }
        load()
        spec
    }

    /** A module that came with the app returns if a file had replaced it. */
    suspend fun delete(id: String) {
        if (_active.value?.spec?.id == id) turnOn(null)
        withContext(Dispatchers.IO) {
            File(folder, "$id.json").delete()
            load()
        }
        dataStore.edit { it.remove(valuesKey(id)) }
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (out.size() < limit) {
            val count = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (count < 0) break
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }

    companion object {
        private const val TAG = "SoundModules"
        private const val ASSETS = "sounds"
        private const val MAX_BYTES = 256 * 1024
        private val ACTIVE = stringPreferencesKey("lw_sound_active")

        private fun valuesKey(id: String) = stringPreferencesKey("lw_sound_values_$id")

        internal fun encodeValues(values: Map<String, Float>) = values.entries.joinToString(";") { "${it.key}=${it.value}" }

        internal fun decodeValues(text: String): Map<String, Float> = text.split(';').mapNotNull { pair ->
            val value = pair.substringAfter('=', "").toFloatOrNull()?.takeIf { it.isFinite() } ?: return@mapNotNull null
            pair.substringBefore('=') to value
        }.toMap()
    }
}
