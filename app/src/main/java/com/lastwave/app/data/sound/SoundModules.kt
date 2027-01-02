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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipException
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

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

    private val _active = MutableStateFlow<SoundSpec?>(null)
    val active: StateFlow<SoundSpec?> = _active.asStateFlow()

    private val loadLock = Any()

    init {
        applicationScope.launch(Dispatchers.IO) {
            load()
            val id = runCatching { dataStore.data.first()[ACTIVE] }.getOrNull() ?: return@launch
            val restored = activeOf(id)
            // Only if nothing was chosen while this was loading.
            _active.compareAndSet(null, restored)
        }
    }

    // Serialize directory scans and publishes so init's background scan cannot
    // overwrite a module installed or deleted while it was reading the folder.
    private fun load() = synchronized(loadLock) {
        _installed.value = folder.listFiles { file -> file.extension == "json" }.orEmpty().sortedBy { it.name }
            .mapNotNull { file -> read(file.name) { file.readText() } }
    }

    private fun read(name: String, text: () -> String): SoundSpec? =
        runCatching { SoundParser.parse(text()) }.onFailure { Log.w(TAG, "Sound module $name is not usable", it) }.getOrNull()

    private fun activeOf(id: String): SoundSpec? = _installed.value.firstOrNull { it.id == id }

    /** Null turns modules off. */
    suspend fun turnOn(id: String?) {
        _trying.value = null
        _active.value = id?.let { activeOf(it) }
        dataStore.edit {
            if (id == null) {
                it.remove(ACTIVE)
            } else {
                it[ACTIVE] = id
            }
        }
    }

    /** A `.lwp`, or `sound.json` alone. [refuse] is the engine's own check. Throws [InvalidSound] with the reason, and then nothing has changed. */
    suspend fun import(uri: Uri, refuse: (SoundSpec) -> String?): SoundSpec = withTemporaryFile { file ->
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open the file")
        file.writeBytes(input.use { it.readAtMost(MAX_PACKAGE) })
        store(file, refuse)
    }

    /** One that is in no list, so nothing says when it changes. [fill] writes the package. */
    suspend fun installFrom(fill: suspend (File) -> Unit, refuse: (SoundSpec) -> String?): SoundSpec = withTemporaryFile { file ->
        fill(file)
        store(file, refuse)
    }

    /** The module that only plays while its page is looked at, by id. It is not installed, and gone after a restart. */
    private val _trying = MutableStateFlow<String?>(null)
    val trying: StateFlow<String?> = _trying.asStateFlow()
    private var before: String? = null

    /** What [startTrying] plays. */
    suspend fun fetchForTrying(sound: OnlineSkin, refuse: (SoundSpec) -> String?): SoundSpec = withTemporaryFile { file ->
        if (sound.size > MAX_PACKAGE) throw InvalidSound(TOO_BIG)
        online.download(sound, file)
        SoundParser.parse(unpack(file).first).also { spec -> refuse(spec)?.let { throw InvalidSound(it) } }
    }

    fun startTrying(id: String, spec: SoundSpec) {
        if (_trying.value == null) before = _active.value?.id
        _trying.value = id
        _active.value = spec
    }

    /** Back to the module that was on. */
    fun stopTrying() {
        if (_trying.value == null) return
        _trying.value = null
        _active.value = before?.let(::activeOf)
    }

    /** Installs or updates. Fails like [import]. */
    suspend fun install(sound: OnlineSkin, refuse: (SoundSpec) -> String?): SoundSpec = withTemporaryFile { file ->
        if (sound.size > MAX_PACKAGE) throw InvalidSound(TOO_BIG)
        online.download(sound, file)
        store(file, refuse, sound)
    }

    private suspend fun <T> withTemporaryFile(work: suspend (File) -> T): T = withContext(Dispatchers.IO) {
        val file = File.createTempFile("sound", ".lwp", context.cacheDir)
        try {
            work(file)
        } finally {
            file.delete()
        }
    }

    private suspend fun store(file: File, refuse: (SoundSpec) -> String?, from: OnlineSkin? = null): SoundSpec {
        val (text, logo) = unpack(file)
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
            if (logo != null) logoOf(spec.id).writeBytes(logo) else logoOf(spec.id).delete()
            // Only one that came from the list is offered its updates: the listener's own may share its id.
            if (from != null) onlineNote(spec.id).writeText(from.version) else onlineNote(spec.id).delete()
            load()
            if (_active.value?.id == spec.id) _active.value = activeOf(spec.id)
            spec
        }
    }

    /** The manifest and its logo. Nothing is unpacked to a place the package names. */
    private fun unpack(file: File): Pair<String, ByteArray?> {
        val start = file.inputStream().use { input -> ByteArray(2).also { input.read(it) } }
        if (!start.contentEquals("PK".toByteArray())) {
            if (file.length() > MAX_BYTES) throw InvalidSound(TOO_BIG)
            return file.readText() to null
        }
        val zip = try {
            ZipFile(file)
        } catch (e: ZipException) {
            throw InvalidSound("the package is damaged")
        }
        return zip.use {
            fun entry(name: String, limit: Int): ByteArray? = zip.getEntry(name)?.let { entry -> zip.getInputStream(entry).use { it.readAtMost(limit) } }
            val text = entry(SoundParser.MANIFEST, MAX_BYTES)?.decodeToString() ?: throw InvalidSound("there is no ${SoundParser.MANIFEST} in it")
            text to SoundParser.parse(text).logo?.let { entry(it, MAX_LOGO) }
        }
    }

    /** May not be there: not every module has one. */
    fun logoOf(id: String) = File(folder, "$id.logo")

    private fun onlineNote(id: String) = File(folder, "$id.online")

    /** Reads files. */
    fun stateOf(sound: OnlineSkin, installed: List<SoundSpec>): OnlineSkinState {
        val readable = sound.format <= SoundParser.FORMAT
        if (installed.none { it.id == sound.id }) return if (readable) OnlineSkinState.AVAILABLE else OnlineSkinState.NEEDS_NEWER_APP
        val have = runCatching { onlineNote(sound.id).readText() }.getOrNull()
        return if (have != null && readable && updates.isNewerVersion(sound.version, have)) OnlineSkinState.UPDATE else OnlineSkinState.INSTALLED
    }

    suspend fun delete(id: String) {
        if (_active.value?.id == id) turnOn(null)
        withContext(Dispatchers.IO) {
            File(folder, "$id.json").delete()
            onlineNote(id).delete()
            logoOf(id).delete()
            load()
        }
    }

    private fun InputStream.readAtMost(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = read(buffer)
            if (count < 0) return out.toByteArray()
            out.write(buffer, 0, count)
            if (out.size() > limit) throw InvalidSound(TOO_BIG)
        }
    }

    companion object {
        private const val TAG = "SoundModules"
        private const val MAX_BYTES = 256 * 1024
        private const val MAX_LOGO = 512 * 1024
        private const val MAX_PACKAGE = 2 * 1024 * 1024
        private const val TOO_BIG = "the file is too big for a sound module"
        private val ACTIVE = stringPreferencesKey("lw_sound_active")
    }
}
