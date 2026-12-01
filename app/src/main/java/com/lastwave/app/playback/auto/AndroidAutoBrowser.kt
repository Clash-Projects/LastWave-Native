package com.lastwave.app.playback.auto

import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import androidx.media.MediaBrowserServiceCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Work exists only in response to a connected browser, never on a timer. */
internal class AndroidAutoBrowser(
    private val scope: CoroutineScope,
    private val changed: () -> Unit,
) {
    var active = false
        private set
    private val requests = linkedMapOf<String, Job>()

    fun activate() {
        if (active) return
        active = true
        changed()
    }

    fun load(
        key: String,
        result: MediaBrowserServiceCompat.Result<List<MediaBrowserCompat.MediaItem>>,
        block: suspend () -> List<MediaBrowserCompat.MediaItem>,
    ) {
        activate()
        result.detach()
        requests.remove(key)?.cancel()
        if (requests.size >= MAX_REQUESTS) requests.remove(requests.keys.first())?.cancel()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            var items = emptyList<MediaBrowserCompat.MediaItem>()
            try {
                items = withTimeoutOrNull(REQUEST_TIMEOUT_MS) { block() }.orEmpty()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                android.util.Log.w("AndroidAuto", "Browser request failed", error)
            } finally {
                val job = currentCoroutineContext()[Job]
                // A superseded request must not publish stale results.
                if (job?.isActive == true) runCatching { result.sendResult(items) }
                if (requests[key] === job) requests.remove(key)
            }
        }
        requests[key] = job
        job.start()
    }

    fun unsubscribe(prefix: String) {
        requests.keys.filter { it.startsWith(prefix) }.forEach { requests.remove(it)?.cancel() }
    }

    fun disconnect() {
        requests.values.toList().forEach { it.cancel() }
        requests.clear()
        if (!active) return
        active = false
        changed()
    }

    companion object {
        const val CONTENT_STYLE_SUPPORTED = "android.media.browse.CONTENT_STYLE_SUPPORTED"
        private const val MAX_REQUESTS = 16
        private const val REQUEST_TIMEOUT_MS = 5_000L

        fun isCarRoot(packageName: String, hints: Bundle?): Boolean =
            packageName in setOf(
                "com.google.android.projection.gearhead",
                "com.google.android.carprojection",
                "com.google.android.apps.auto.repl",
                "com.google.android.googlequicksearchbox",
            ) || hints?.getBoolean(CONTENT_STYLE_SUPPORTED, false) == true || recent(hints)

        fun recent(hints: Bundle?): Boolean =
            hints?.getBoolean(MediaBrowserServiceCompat.BrowserRoot.EXTRA_RECENT, false) == true ||
                hints?.getBoolean(MediaBrowserServiceCompat.BrowserRoot.EXTRA_SUGGESTED, false) == true
    }
}
