package com.lastwave.app.data.skin

import android.content.Context
import android.net.Uri
import com.lastwave.app.data.update.AppUpdateManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

enum class OnlineSkinState {
    AVAILABLE,
    NEEDS_NEWER_APP,
    INSTALLED,
    UPDATE,

    /** An update exists, but the skin was changed in the editor earlier builds had, and it would undo that. */
    UPDATE_OVER_EDITS,
}

/** The skins of the online list. They install through [SkinStore.import] and all its checks. */
class SkinGallery @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: SkinStore,
    private val online: OnlineSkins,
    private val updates: AppUpdateManager,
) {
    /** Installs or updates; the user's options and settings are kept by [SkinStore]. */
    suspend fun install(skin: OnlineSkin): Skin = install(skin.id, skin.id, skin.version) { online.download(skin, it) }

    /** Goes back to an earlier version, which then stays until a version newer than today's comes out. */
    suspend fun install(skin: OnlineSkin, past: OnlineSkinVersion): Skin =
        install(skin.id, skin.id, past.version, heldFrom = skin.version) { online.download(skin.at(past), it) }

    /** One that is in no list, so nothing says when it changes. [fill] writes the package; [name] stands in for an id it lacks. */
    suspend fun installFrom(name: String, fill: suspend (File) -> Unit): Skin = install(name.substringBeforeLast('.'), null, null, fill = fill)

    private suspend fun install(name: String, id: String?, onlineVersion: String?, heldFrom: String? = null, fill: suspend (File) -> Unit): Skin {
        val zip = withContext(Dispatchers.IO) { File(File(context.cacheDir, "skin-${System.nanoTime()}").apply { mkdirs() }, "${SkinParser.safeId(name) ?: "skin"}.zip") }
        try {
            fill(zip)
            // Leaving the page now must not leave an online skin without its note of where it came from.
            return withContext(NonCancellable + Dispatchers.IO) {
                store.import(Uri.fromFile(zip), expectedId = id).also { skin ->
                    onlineVersion?.let { File(skin.dir, ONLINE_VERSION).writeText(it) }
                    heldFrom?.let { File(skin.dir, HELD_VERSION).writeText(it) }
                }
            }
        } finally {
            zip.parentFile?.deleteRecursively()
        }
    }

    /** Only a skin that came from the list is offered updates: one the user made may share its id. */
    fun stateOf(skin: OnlineSkin, installed: List<Skin>): OnlineSkinState {
        val readable = skin.format <= SkinParser.FORMAT
        val have = installed.firstOrNull { it.id == skin.id }
            ?: return if (readable) OnlineSkinState.AVAILABLE else OnlineSkinState.NEEDS_NEWER_APP
        val note = File(have.dir, ONLINE_VERSION)
        val version = runCatching { note.readText() }.getOrNull()
        val held = runCatching { File(have.dir, HELD_VERSION).readText() }.getOrNull()
        return when {
            version == null || !readable || !updates.isNewerVersion(skin.version, held ?: version) -> OnlineSkinState.INSTALLED
            have.stamp > note.lastModified() -> OnlineSkinState.UPDATE_OVER_EDITS
            else -> OnlineSkinState.UPDATE
        }
    }

    private companion object {
        // Import skips hidden files and export leaves them out, so only this class writes it,
        // and it goes with the folder when the skin is deleted or replaced.
        const val ONLINE_VERSION = ".online-version"

        /** The newest version when the user went back to an earlier one: it is not offered again. */
        const val HELD_VERSION = ".held-version"
    }
}
