package com.lastwave.app.data.skin

import android.content.Context
import android.net.Uri
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Installed skins under `files/skins/<id>/` and which one is on. */
@Singleton
class SkinStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val root = File(context.filesDir, "skins")
    private val prefs = context.getSharedPreferences("lastwave_skins", Context.MODE_PRIVATE)

    // Read on the calling thread: an async load would draw the first frames in
    // the default look and then snap to the skin. Only costs anything when a skin is on.
    private val _active = MutableStateFlow(loadActiveGuarded())
    val active: StateFlow<Skin?> = _active.asStateFlow()

    /** True once after the crash guard turned a skin off, so Settings can say why. */
    fun consumeTurnedOffAfterCrashes(): Boolean =
        prefs.getBoolean(KEY_TURNED_OFF, false).also { if (it) prefs.edit().remove(KEY_TURNED_OFF).apply() }

    /** The app ran long enough with the skin on; it is not what keeps crashing it. */
    fun markStable() {
        if (prefs.getInt(KEY_UNSTABLE_STARTS, 0) != 0) prefs.edit().putInt(KEY_UNSTABLE_STARTS, 0).apply()
    }

    // A skin that crashes the app at every start would lock the user out of the
    // Settings page that turns it off; after a few unstable starts it turns itself off.
    private fun loadActiveGuarded(): Skin? {
        val id = prefs.getString(KEY_ACTIVE, null) ?: return null
        val starts = prefs.getInt(KEY_UNSTABLE_STARTS, 0)
        if (starts >= MAX_UNSTABLE_STARTS) {
            Log.w(TAG, "skin $id turned off after $starts unstable starts")
            prefs.edit().remove(KEY_ACTIVE).putInt(KEY_UNSTABLE_STARTS, 0).putBoolean(KEY_TURNED_OFF, true).apply()
            return null
        }
        // commit, not apply: the count must be on disk before a crash can happen.
        prefs.edit().putInt(KEY_UNSTABLE_STARTS, starts + 1).commit()
        return load(id)
    }

    private val _installed = MutableStateFlow<List<Skin>>(emptyList())
    val installed: StateFlow<List<Skin>> = _installed.asStateFlow()

    suspend fun refresh() = withContext(Dispatchers.IO) {
        _installed.value = root.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
            .orEmpty().mapNotNull { load(it.name) }.sortedBy { it.name.lowercase() }
    }

    fun setActive(id: String?) {
        prefs.edit().putString(KEY_ACTIVE, id).putInt(KEY_UNSTABLE_STARTS, 0).apply()
        _active.value = id?.let { key -> _installed.value.firstOrNull { it.id == key } ?: load(key) }
    }

    suspend fun setOption(skinId: String, option: String, on: Boolean) = withContext(Dispatchers.IO) {
        prefs.edit().putBoolean(optionKey(skinId, option), on).apply()
        reload(skinId)
    }

    /** Re-reads one skin after its manifest or options changed, and restyles the app if it is on. */
    private fun reload(id: String) {
        val skin = load(id) ?: return
        _installed.update { list -> list.map { if (it.id == id) skin else it } }
        _active.update { if (it?.id == id) skin else it }
    }

    private fun optionKey(skinId: String, option: String) = "option/$skinId/$option"

    /** Unpacks a skin zip, replacing an installed skin with the same id. */
    suspend fun import(uri: Uri): Skin = withContext(Dispatchers.IO) {
        root.mkdirs()
        val incoming = File(root, ".incoming-${System.nanoTime()}")
        try {
            unpack(uri, incoming)
            val skinDir = manifestDir(incoming) ?: throw SkinParser.InvalidSkin("no skin.json in the zip")
            val fallbackId = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "skin"
            val parsed = SkinParser.parse(File(skinDir, SkinParser.MANIFEST).readText(), skinDir, fallbackId)
            val target = File(root, parsed.id)
            target.deleteRecursively()
            if (!skinDir.renameTo(target)) throw IOException("could not install skin ${parsed.id}")
            // Read again in place: it picks up the options chosen for an earlier version of this skin.
            val skin = load(parsed.id) ?: throw IOException("could not read skin ${parsed.id}")
            refresh()
            if (_active.value?.id == skin.id) _active.value = skin
            skin
        } finally {
            incoming.deleteRecursively()
        }
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        if (_active.value?.id == id) setActive(null)
        SkinParser.safeId(id)?.let { File(root, it).deleteRecursively() }
        prefs.edit().apply { prefs.all.keys.filter { it.startsWith(optionKey(id, "")) }.forEach(::remove) }.apply()
        refresh()
    }

    private fun load(id: String): Skin? {
        val dir = File(root, SkinParser.safeId(id) ?: return null)
        val manifest = File(dir, SkinParser.MANIFEST).takeIf { it.isFile } ?: return null
        return runCatching { parseInstalled(manifest, dir, id).copy(id = dir.name, stamp = manifest.lastModified()) }
            .onFailure { Log.w(TAG, "skin $id unreadable", it) }
            .getOrNull()
    }

    private fun parseInstalled(manifest: File, dir: File, id: String) =
        SkinParser.parse(manifest.readText(), dir, id) { option ->
            optionKey(dir.name, option).takeIf(prefs::contains)?.let { prefs.getBoolean(it, true) }
        }

    // skin.json at the zip's root, or inside its one top folder (how most zip tools pack a folder).
    private fun manifestDir(dir: File): File? {
        if (File(dir, SkinParser.MANIFEST).isFile) return dir
        val children = dir.listFiles().orEmpty()
        return children.singleOrNull()?.takeIf { it.isDirectory && File(it, SkinParser.MANIFEST).isFile }
    }

    private fun unpack(uri: Uri, target: File) {
        val targetPath = target.canonicalPath + File.separator
        var total = 0L
        var count = 0
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("could not open the file")
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val path = SkinParser.sanitizePath(entry.name) ?: continue
                if (path.split('/').any { it.startsWith(".") || it == "__MACOSX" }) continue
                if (path.substringAfterLast('.', "").lowercase() !in Kinds) continue
                if (++count > MAX_FILES) throw SkinParser.InvalidSkin("too many files in the skin")
                val file = File(target, path)
                if (!file.canonicalPath.startsWith(targetPath)) continue
                file.parentFile?.mkdirs()
                total += copyCapped(zip, file, minOf(MAX_FILE_BYTES, MAX_TOTAL_BYTES - total))
            }
        }
    }

    // Stops a lying or zip-bomb entry before it fills the phone.
    private fun copyCapped(zip: ZipInputStream, file: File, limit: Long): Long {
        var written = 0L
        val buffer = ByteArray(16 * 1024)
        file.outputStream().use { out ->
            while (true) {
                val read = zip.read(buffer)
                if (read < 0) break
                written += read
                if (written > limit) throw SkinParser.InvalidSkin("skin is too large")
                out.write(buffer, 0, read)
            }
        }
        return written
    }

    private companion object {
        const val TAG = "SkinStore"
        const val KEY_ACTIVE = "active"
        const val KEY_UNSTABLE_STARTS = "unstable_starts"
        const val KEY_TURNED_OFF = "turned_off_after_crashes"
        const val MAX_UNSTABLE_STARTS = 3
        const val MAX_FILES = 300
        const val MAX_FILE_BYTES = 24L * 1024 * 1024
        const val MAX_TOTAL_BYTES = 64L * 1024 * 1024
        val Kinds = setOf("json", "png", "jpg", "jpeg", "webp", "gif", "ttf", "otf", "agsl", "ogg", "wav", "mp3")
    }
}
