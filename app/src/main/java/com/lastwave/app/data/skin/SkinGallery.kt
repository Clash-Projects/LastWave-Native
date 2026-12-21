package com.lastwave.app.data.skin

import android.content.Context
import android.net.Uri
import com.lastwave.app.data.update.AppUpdateManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject

/** A skin that ships with the app, as plain files under `assets/skins/<id>/`. */
data class SkinSample(val skin: Skin, val description: String?) {
    val preview: String? get() = skin.preview?.let { "file:///android_asset/${skin.dir.invariantSeparatorsPath}/$it" }
}

enum class OnlineSkinState {
    AVAILABLE,
    NEEDS_NEWER_APP,
    INSTALLED,
    UPDATE,

    /** An update exists, but the user changed the skin in the editor and it would undo that. */
    UPDATE_OVER_EDITS,
}

/** The skins LastWave offers, bundled and online. Both kinds install through [SkinStore.import] and all its checks. */
class SkinGallery @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: SkinStore,
    private val online: OnlineSkins,
    private val updates: AppUpdateManager,
) {
    suspend fun samples(): List<SkinSample> = withContext(Dispatchers.IO) {
        context.assets.list(SAMPLES).orEmpty().mapNotNull { id ->
            runCatching {
                val text = context.assets.open("$SAMPLES/$id/${SkinParser.MANIFEST}").bufferedReader().use { it.readText() }
                SkinSample(SkinParser.parse(text, File(SAMPLES, id), id), SkinParser.readManifest(text)?.string("description"))
            }.getOrNull()
        }
    }

    suspend fun onlineSkins(): List<OnlineSkin> = online.list()

    suspend fun preview(skin: OnlineSkin): ByteArray? = online.preview(skin)

    suspend fun install(sample: SkinSample): Skin = install(sample.skin.id) { zip ->
        withContext(Dispatchers.IO) { pack("$SAMPLES/${sample.skin.id}", zip) }
    }

    /** Installs or updates; the user's options and settings are kept by [SkinStore]. */
    suspend fun install(skin: OnlineSkin): Skin = install(skin.id, skin.version) { online.download(skin, it) }

    private suspend fun install(id: String, onlineVersion: String? = null, fill: suspend (File) -> Unit): Skin {
        val zip = withContext(Dispatchers.IO) { File.createTempFile("skin", ".zip", context.cacheDir) }
        try {
            fill(zip)
            // Leaving the page now must not leave an online skin without its note of where it came from.
            return withContext(NonCancellable + Dispatchers.IO) {
                store.import(Uri.fromFile(zip), expectedId = id).also { skin ->
                    onlineVersion?.let { File(skin.dir, ONLINE_VERSION).writeText(it) }
                }
            }
        } finally {
            zip.delete()
        }
    }

    /** Only a skin that came from the list is offered updates: one the user made may share its id. */
    fun stateOf(skin: OnlineSkin, installed: List<Skin>): OnlineSkinState {
        val readable = skin.format <= SkinParser.FORMAT
        val have = installed.firstOrNull { it.id == skin.id }
            ?: return if (readable) OnlineSkinState.AVAILABLE else OnlineSkinState.NEEDS_NEWER_APP
        val note = File(have.dir, ONLINE_VERSION)
        val version = runCatching { note.readText() }.getOrNull()
        return when {
            version == null || !readable || !updates.isNewerVersion(skin.version, version) -> OnlineSkinState.INSTALLED
            have.stamp > note.lastModified() -> OnlineSkinState.UPDATE_OVER_EDITS
            else -> OnlineSkinState.UPDATE
        }
    }

    private fun pack(folder: String, target: File) = ZipOutputStream(target.outputStream().buffered()).use { zip ->
        fun add(path: String) {
            val children = context.assets.list(path).orEmpty()
            if (children.isNotEmpty()) return children.forEach { add("$path/$it") }
            zip.putNextEntry(ZipEntry(path.removePrefix("$folder/")))
            context.assets.open(path).use { it.copyTo(zip) }
            zip.closeEntry()
        }
        add(folder)
    }

    private companion object {
        const val SAMPLES = "skins"

        // Import skips hidden files and export leaves them out, so only this class writes it,
        // and it goes with the folder when the skin is deleted or replaced.
        const val ONLINE_VERSION = ".online-version"
    }
}
