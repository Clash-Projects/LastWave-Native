package com.lastwave.app.data.skin

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Installed skins under `files/skins/<id>/` and which one is on. */
@Singleton
class SkinStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val root = File(context.filesDir, "skins")
    private val prefs = context.getSharedPreferences("lastwave_skins", Context.MODE_PRIVATE)

    // Before [_active]: resolving layered skins at start looks here.
    private val _installed = MutableStateFlow<List<Skin>>(emptyList())
    val installed: StateFlow<List<Skin>> = _installed.asStateFlow()

    // Read on the calling thread: an async load would draw the first frames in
    // the default look and then snap to the skin. Only costs anything when a skin is on.
    private val _active = MutableStateFlow(loadActiveGuarded())
    /** The skin on, with any [layers] resolved into it. */
    val active: StateFlow<Skin?> = _active.asStateFlow()

    private val _layers = MutableStateFlow(readLayers())
    /** More skins on under the active one, in order: for each part the first that sets it wins. */
    val layers: StateFlow<List<String>> = _layers.asStateFlow()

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
            prefs.edit().remove(KEY_ACTIVE).remove(KEY_LAYERS).putInt(KEY_UNSTABLE_STARTS, 0).putBoolean(KEY_TURNED_OFF, true).apply()
            return null
        }
        // commit, not apply: the count must be on disk before a crash can happen.
        prefs.edit().putInt(KEY_UNSTABLE_STARTS, starts + 1).commit()
        return effective(id, readLayers())
    }

    private fun readLayers(): List<String> =
        prefs.getString(KEY_LAYERS, null)?.split(',')?.mapNotNull(SkinParser::safeId)?.distinct()?.take(MAX_LAYERS) ?: emptyList()

    /** The skins on, first wins; [layers] other than [id] that can't be read are skipped. */
    private fun effective(id: String?, layers: List<String>): Skin? {
        fun skin(key: String) = _installed.value.firstOrNull { it.id == key } ?: load(key)
        val first = skin(id ?: return null) ?: return null
        val rest = layers.filter { it != id }.mapNotNull(::skin)
        if (rest.isEmpty()) return first
        // A bad combination must not take the skin the user picked down with it.
        return runCatching { SkinLayers.combine(listOf(first) + rest, ::resolved) }
            .onFailure { Log.w(TAG, "skins layered on $id unreadable", it) }
            .getOrDefault(first)
    }

    private fun resolved(skin: Skin): JsonObject? =
        read(skin.id)?.let { SkinParser.resolve(it, saved(skin.dir), choice(skin.dir), pick(skin.dir)).root }

    /** Puts [ids] on under the active skin, in this order. */
    fun setLayers(ids: List<String>) {
        val clean = ids.mapNotNull(SkinParser::safeId).distinct().filter { it != prefs.getString(KEY_ACTIVE, null) }.take(MAX_LAYERS)
        prefs.edit().putString(KEY_LAYERS, clean.joinToString(",")).putInt(KEY_UNSTABLE_STARTS, 0).apply()
        _layers.value = clean
        _active.value = effective(_active.value?.id, clean)
    }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        _installed.value = root.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
            .orEmpty().mapNotNull { load(it.name) }.sortedBy { it.name.lowercase() }
    }

    fun setActive(id: String?) {
        // Turning every skin off drops the layers too; the newly picked one is not also a layer.
        val layers = if (id == null) emptyList() else _layers.value - id
        prefs.edit().putString(KEY_ACTIVE, id).putString(KEY_LAYERS, layers.joinToString(",")).putInt(KEY_UNSTABLE_STARTS, 0).apply()
        _layers.value = layers
        _active.value = effective(id, layers)
    }

    suspend fun setOption(skinId: String, option: String, on: Boolean) = withContext(Dispatchers.IO) {
        prefs.edit().putBoolean(optionKey(skinId, option), on).apply()
        reload(skinId)
    }

    /** Puts [player] on, and in it the sub-style [variant]; a null [variant] keeps the one last picked there. */
    suspend fun setPlayer(skinId: String, player: String, variant: String?) = withContext(Dispatchers.IO) {
        prefs.edit().putString(playerKey(skinId), player).apply { variant?.let { putString(variantKey(skinId, player), it) } }.apply()
        reload(skinId)
    }

    /** Keeps the user's [value] for a setting, null for the skin's own default. */
    suspend fun setSetting(skinId: String, setting: String, value: String?) = edits.withLock {
        withContext(Dispatchers.IO) {
            val key = settingKey(skinId, setting)
            val old = prefs.getString(key, null)
            if (old != value) {
                prefs.edit().putString(key, value).apply()
                reload(skinId)
                // Last, so the app never points at a picture that is gone.
                SkinParser.sanitizePath(old)?.takeIf { it.startsWith("$USER_DIR/") }?.let { File(File(root, skinId), it).delete() }
            }
        }
    }

    /** The second lines the user picked under a skin's lyrics, a display mode's name; null until they pick. */
    fun lyricsMode(skinId: String): String? = prefs.getString(lyricsKey(skinId), null)

    fun setLyricsMode(skinId: String, mode: String) = prefs.edit().putString(lyricsKey(skinId), mode).apply()

    /** True the first time only: how to reach the lyrics options is said once. */
    fun takeLyricsHint(): Boolean =
        !prefs.getBoolean(KEY_LYRICS_HINT, false).also { if (!it) prefs.edit().putBoolean(KEY_LYRICS_HINT, true).apply() }

    suspend fun setPicture(skinId: String, setting: String, uri: Uri) =
        setSetting(skinId, setting, addFile(skinId, setting, uri, USER_DIR, Pictures))

    suspend fun resetSettings(skinId: String) = edits.withLock {
        withContext(Dispatchers.IO) {
            forget(settingKey(skinId, ""))
            reload(skinId)
            File(File(root, skinId), USER_DIR).deleteRecursively()
        }
    }

    private fun forget(prefix: String) =
        prefs.edit().apply { prefs.all.keys.filter { it.startsWith(prefix) }.forEach(::remove) }.apply()

    /** A new skin that changes nothing yet, for the editor to fill in. */
    suspend fun create(name: String): String = withContext(Dispatchers.IO) {
        val base = SkinParser.safeId(name) ?: "skin"
        val id = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base-$it" }.first { !File(root, it).exists() }
        val dir = File(root, id).apply { mkdirs() }
        write(dir, SkinParser.patchOf("name", JsonPrimitive(name)))
        refresh()
        id
    }

    suspend fun manifest(id: String): JsonObject? = withContext(Dispatchers.IO) { read(id) }

    /** Merges [patch] into the skin's `skin.json`, the app following at once when the skin is on; returns the patch that undoes it. */
    suspend fun edit(id: String, patch: JsonObject): JsonObject = edits.withLock {
        withContext(Dispatchers.IO) {
            val manifest = read(id) ?: throw IOException("skin $id is gone")
            write(File(root, id), SkinParser.merge(manifest, patch))
            reload(id)
            inversePatch(manifest, patch)
        }
    }

    /**
     * Copies a picked picture or font into the skin's [folder]; returns its path. Every file gets a new name:
     * undo can return to the last one, and nothing shows a cached picture.
     */
    suspend fun addFile(
        id: String,
        slot: String,
        uri: Uri,
        folder: String = EDITOR_DIR,
        kinds: Set<String> = Kinds,
    ): String = withContext(Dispatchers.IO) {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
        val kind = name?.substringAfterLast('.', "")?.lowercase()?.takeIf { it in kinds }
            ?: MimeTypeMap.getSingleton().getExtensionFromMimeType(context.contentResolver.getType(uri))?.takeIf { it in kinds }
            ?: throw SkinParser.InvalidSkin("this kind of file can't be used")
        val dir = File(File(root, SkinParser.safeId(id) ?: throw IOException("bad id")), folder).apply { mkdirs() }
        val file = "$slot-${System.currentTimeMillis()}"
        val incoming = File(dir, "$file.tmp")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("could not open the file")
            input.use { copyCapped(it, incoming, MAX_FILE_BYTES) }
            if (!incoming.renameTo(File(dir, "$file.$kind"))) throw IOException("could not save the file")
        } finally {
            incoming.delete()
        }
        "$folder/$file.$kind"
    }

    /** Deletes files the editor added that the skin no longer uses; only safe while nothing can be undone. */
    suspend fun dropUnusedFiles(id: String) = edits.withLock {
        withContext(Dispatchers.IO) { unusedFiles(File(root, id)).forEach { it.delete() } }
    }

    private fun unusedFiles(dir: File): List<File> {
        val manifest = read(dir.name)?.toString() ?: return emptyList()
        return File(dir, EDITOR_DIR).listFiles { f -> EditorFile.matches(f.name) && "$EDITOR_DIR/${f.name}" !in manifest }
            .orEmpty().toList()
    }

    /** Writes the skin as a zip that [import] reads back. */
    suspend fun export(id: String, uri: Uri) = withContext(Dispatchers.IO) {
        val dir = File(root, SkinParser.safeId(id) ?: throw IOException("bad id"))
        val output = context.contentResolver.openOutputStream(uri) ?: throw IOException("could not open the file")
        val unused = unusedFiles(dir)
        ZipOutputStream(output.buffered()).use { zip ->
            // The user's own pictures stay on the phone: the skin is exported, not what they set in it.
            val files = dir.walkTopDown().onEnter { it.name != USER_DIR }
            files.filter { it.isFile && it !in unused && it.extension.lowercase() in ZipKinds }.forEach { file ->
                zip.putNextEntry(ZipEntry(file.relativeTo(dir).invariantSeparatorsPath))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    private val edits = Mutex()

    private fun read(id: String): JsonObject? =
        File(File(root, SkinParser.safeId(id) ?: return null), SkinParser.MANIFEST).takeIf { it.isFile }
            ?.let { SkinParser.readManifest(it.readText()) }

    // Through a second file: a crash mid-write must not leave half a manifest.
    private fun write(dir: File, manifest: JsonObject) {
        val next = File(dir, "${SkinParser.MANIFEST}.tmp")
        next.writeText(manifest.toString())
        if (!next.renameTo(File(dir, SkinParser.MANIFEST))) throw IOException("could not save ${dir.name}")
    }

    /** Re-reads one skin after its manifest or options changed, and restyles the app if it is on. */
    private fun reload(id: String) {
        val skin = load(id) ?: return
        _installed.update { list -> list.map { if (it.id == id) skin else it } }
        refreshActive(id)
    }

    private fun refreshActive(id: String) {
        val on = _active.value?.id ?: return
        if (id == on || id in _layers.value) _active.value = effective(on, _layers.value)
    }

    private fun optionKey(skinId: String, option: String) = "option/$skinId/$option"

    private fun settingKey(skinId: String, setting: String) = "setting/$skinId/$setting"

    private fun lyricsKey(skinId: String) = "lyrics/$skinId"

    private fun playerKey(skinId: String) = "player/$skinId"

    private fun variantKey(skinId: String, player: String) = "variant/$skinId/$player"

    /** Unpacks a skin zip, replacing an installed skin with the same id. Any id but [expectedId] is refused when there is one. */
    suspend fun import(uri: Uri, expectedId: String? = null): Skin = withContext(Dispatchers.IO) {
        root.mkdirs()
        val incoming = File(root, ".incoming-${System.nanoTime()}")
        try {
            unpack(uri, incoming)
            val skinDir = manifestDir(incoming) ?: throw SkinParser.InvalidSkin("no skin.json in the zip")
            val fallbackId = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "skin"
            val parsed = SkinParser.parse(File(skinDir, SkinParser.MANIFEST).readText(), skinDir, fallbackId)
            if (expectedId != null && parsed.id != expectedId) throw SkinParser.InvalidSkin("the skin inside is ${parsed.id}, not $expectedId")
            val target = File(root, parsed.id)
            // A zip never brings hidden folders, so this one holds only what the user picked.
            File(target, USER_DIR).renameTo(File(skinDir, USER_DIR))
            target.deleteRecursively()
            if (!skinDir.renameTo(target)) throw IOException("could not install skin ${parsed.id}")
            // Read again in place: it picks up the options chosen for an earlier version of this skin.
            val skin = load(parsed.id) ?: throw IOException("could not read skin ${parsed.id}")
            SkinCodeConsent(context).recheck(skin)
            refresh()
            refreshActive(skin.id)
            skin
        } finally {
            incoming.deleteRecursively()
        }
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        if (_active.value?.id == id) setActive(null)
        if (id in _layers.value) setLayers(_layers.value - id)
        SkinParser.safeId(id)?.let { File(root, it).deleteRecursively() }
        forget(optionKey(id, ""))
        forget(settingKey(id, ""))
        prefs.edit().remove(playerKey(id)).remove(lyricsKey(id)).apply()
        forget(variantKey(id, ""))
        SkinCodeConsent(context).forget(id)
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
        SkinParser.parse(manifest.readText(), dir, id, saved = saved(dir), pick = pick(dir), choice = choice(dir))

    private fun saved(dir: File): (String) -> String? = { setting ->
        prefs.getString(settingKey(dir.name, setting), null)
            ?.takeIf { !it.startsWith("$USER_DIR/") || File(dir, it).isFile }
    }

    private fun pick(dir: File) = SkinPlayerPick(
        player = prefs.getString(playerKey(dir.name), null),
        variants = variantKey(dir.name, "").let { prefix ->
            prefs.all.mapNotNull { (key, value) -> (value as? String)?.let { key.removePrefix(prefix).takeIf { key.startsWith(prefix) }?.to(it) } }.toMap()
        },
    )

    private fun choice(dir: File): (String) -> Boolean? = { option ->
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
                if (path.substringAfterLast('.', "").lowercase() !in ZipKinds) continue
                if (++count > MAX_FILES) throw SkinParser.InvalidSkin("too many files in the skin")
                val file = File(target, path)
                if (!file.canonicalPath.startsWith(targetPath)) continue
                file.parentFile?.mkdirs()
                val limit = if (file.extension.lowercase() == "dex") SkinCodeRef.MAX_BYTES.toLong() else MAX_FILE_BYTES
                total += copyCapped(zip, file, minOf(limit, MAX_TOTAL_BYTES - total))
            }
        }
    }

    // Stops a lying or zip-bomb entry before it fills the phone.
    private fun copyCapped(zip: InputStream, file: File, limit: Long): Long {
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
        const val EDITOR_DIR = "editor"
        const val USER_DIR = ".user"
        const val KEY_ACTIVE = "active"
        const val KEY_UNSTABLE_STARTS = "unstable_starts"
        const val KEY_TURNED_OFF = "turned_off_after_crashes"
        const val KEY_LAYERS = "layers"
        const val KEY_LYRICS_HINT = "lyrics_hint_shown"
        const val MAX_LAYERS = 8
        const val MAX_UNSTABLE_STARTS = 3
        const val MAX_FILES = 300
        const val MAX_FILE_BYTES = 24L * 1024 * 1024
        const val MAX_TOTAL_BYTES = 64L * 1024 * 1024
        val EditorFile = Regex("""[a-z]+-\d{13}\.[a-z0-9]+""")
        val Pictures = setOf("png", "jpg", "jpeg", "webp", "gif")
        val Kinds = Pictures + setOf("json", "ttf", "otf", "agsl", "ogg", "wav", "mp3", "mp4")
        /** Kept from a zip but never offered to the editor's file picker. */
        val ZipKinds = Kinds + "dex"
    }
}
