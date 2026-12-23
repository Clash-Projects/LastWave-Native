package com.lastwave.app.data.sound

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.lastwave.app.data.skin.OnlineSkin
import com.lastwave.app.data.skin.OnlineSkinState
import com.lastwave.app.data.skin.OnlineSkins
import com.lastwave.app.data.update.AppUpdateManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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

    fun with(changed: Map<String, Float>) = copy(saved = values + changed)
}

/** The installed sound modules, from the online list or files the listener added. One is on at a time. */
@Singleton
class SoundModules @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
    private val online: OnlineSkins,
    private val updates: AppUpdateManager,
    applicationScope: CoroutineScope,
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
        _installed.value = folder.listFiles { file -> file.extension == "json" }.orEmpty().sortedBy { it.name }
            .mapNotNull { file -> read(file.name) { file.readText() } }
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

    /** Heard at once, but not kept until [saveControls]. */
    fun setControl(control: String, value: Float) = _active.update { it?.with(mapOf(control to value)) }

    suspend fun use(preset: SoundPreset) {
        _active.update { it?.with(preset.values) }
        saveControls()
    }

    suspend fun saveControls() {
        val now = _active.value ?: return
        dataStore.edit { it[valuesKey(now.spec.id)] = encodeValues(now.values) }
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
        store(text, refuse)
    }

    suspend fun onlineSounds(): List<OnlineSkin> = online.sounds()

    /** Installs or updates; the listener's controls stay where they are. Fails like [import]. */
    suspend fun install(sound: OnlineSkin, refuse: (SoundSpec) -> String?): SoundSpec = withContext(Dispatchers.IO) {
        if (sound.size > MAX_BYTES) throw InvalidSound("the file is too big for a sound module")
        val file = File.createTempFile("sound", ".json", context.cacheDir)
        try {
            online.download(sound, file)
            store(file.readText(), refuse, sound)
        } finally {
            file.delete()
        }
    }

    private suspend fun store(text: String, refuse: (SoundSpec) -> String?, from: OnlineSkin? = null): SoundSpec {
        val spec = SoundParser.parse(text)
        if (from != null && spec.id != from.id) throw InvalidSound("the module inside is ${spec.id}, not ${from.id}")
        refuse(spec)?.let { throw InvalidSound(it) }
        return withContext(NonCancellable) {
            folder.mkdirs()
            val incoming = File(folder, "${spec.id}.incoming")
            incoming.writeText(text)
            if (!incoming.renameTo(File(folder, "${spec.id}.json"))) {
                incoming.delete()
                throw IOException("Cannot store the module")
            }
            // Only one that came from the list is offered its updates: the listener's own may share its id.
            if (from != null) onlineNote(spec.id).writeText(from.version) else onlineNote(spec.id).delete()
            load()
            if (_active.value?.spec?.id == spec.id) _active.value = activeOf(spec.id)
            spec
        }
    }

    private fun onlineNote(id: String) = File(folder, "$id.online")

    /** Reads files. */
    fun stateOf(sound: OnlineSkin, installed: List<SoundSpec>): OnlineSkinState {
        val readable = sound.format <= SoundParser.FORMAT
        if (installed.none { it.id == sound.id }) return if (readable) OnlineSkinState.AVAILABLE else OnlineSkinState.NEEDS_NEWER_APP
        val have = runCatching { onlineNote(sound.id).readText() }.getOrNull()
        return if (have != null && readable && updates.isNewerVersion(sound.version, have)) OnlineSkinState.UPDATE else OnlineSkinState.INSTALLED
    }

    /** Whether any installed module came from the list, so looking for updates is worth a request. */
    suspend fun canUpdate(installed: List<SoundSpec>): Boolean = withContext(Dispatchers.IO) { installed.any { onlineNote(it.id).isFile } }

    suspend fun delete(id: String) {
        if (_active.value?.spec?.id == id) turnOn(null)
        withContext(Dispatchers.IO) {
            File(folder, "$id.json").delete()
            onlineNote(id).delete()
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
