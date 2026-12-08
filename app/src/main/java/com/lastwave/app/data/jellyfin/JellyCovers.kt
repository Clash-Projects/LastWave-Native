package com.lastwave.app.data.jellyfin

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps a copy of every album, playlist and artist cover you look at, so they still show with no connection (not only the
 * ones you downloaded). Copies are saved on Wi-Fi only, replaced when the picture changes on the server, and trimmed to
 * about 150 MB, oldest first.
 */
@Singleton
class JellyCovers @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: JellyfinApi,
    private val connectivity: JellyConnectivity,
) {
    private val dir by lazy { File(context.filesDir, "jw-covers").also { it.mkdirs() } }
    private val prefs by lazy { context.getSharedPreferences("jw_covers", Context.MODE_PRIVATE) }
    private val known: ConcurrentHashMap<String, String> by lazy {
        ConcurrentHashMap<String, String>().also { m -> prefs.all.forEach { (k, v) -> (v as? String)?.let { m[k] = it } } }
    }
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var saves = 0

    private fun file(id: String) = File(dir, "$id.jpg")
    val online: Boolean get() = connectivity.online.value

    /** The saved copy as a file URI, or null. */
    fun saved(id: String): String? = if (known.containsKey(id)) file(id).takeIf { it.exists() }?.let { Uri.fromFile(it).toString() } else null

    private fun unmetered(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
    }.getOrDefault(false)

    /** A cover is being shown: save a copy in the background if there isn't a current one. Cheap when there is. */
    fun note(session: JellyfinSession, id: String, tag: String) {
        if (known[id] == tag) return
        if (!online || !unmetered() || !inFlight.add(id)) return
        scope.launch {
            try {
                val tmp = File(dir, "$id.tmp")
                api.downloadToFile(session, api.imageUrl(session, id, tag, 600), tmp) {}
                if (tmp.length() > 0 && tmp.renameTo(file(id))) { known[id] = tag; prefs.edit().putString(id, tag).apply() } else tmp.delete()
                if (++saves % 40 == 0) trim()
            } catch (_: Exception) {
            } finally { inFlight.remove(id) }
        }
    }

    private fun trim() {
        val files = dir.listFiles()?.filter { it.extension == "jpg" }?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= 150L * 1024 * 1024) break
            total -= f.length(); f.delete(); known.remove(f.nameWithoutExtension); prefs.edit().remove(f.nameWithoutExtension).apply()
        }
    }
}
