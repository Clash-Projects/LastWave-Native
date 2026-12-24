package com.lastwave.app.playback.auto

import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import androidx.media.MediaBrowserServiceCompat
import androidx.media.utils.MediaConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Work exists only in response to a connected browser, never on a timer. */
internal class AndroidAutoBrowser(
    private val scope: CoroutineScope,
    private val changed: () -> Unit,
) {
    var active = false
        private set
    private val requests = linkedMapOf<String, Request>()

    /** Everyone waiting for one list, and the work that fills it. */
    private class Request(
        val waiting: List<MediaBrowserServiceCompat.Result<List<MediaBrowserCompat.MediaItem>>>,
        val job: Job,
    )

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
        // Asked again while still loading: the newer request answers both. An empty answer to the
        // older one would show the driver an empty folder.
        val older = requests.remove(key)
        older?.job?.cancel()
        val waiting = older?.waiting.orEmpty() + result
        if (requests.size >= MAX_REQUESTS) {
            requests.remove(requests.keys.first())?.let { oldest ->
                oldest.job.cancel()
                oldest.waiting.forEach { runCatching { it.sendResult(emptyList()) } }
            }
        }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val items: List<MediaBrowserCompat.MediaItem> = try {
                withTimeoutOrNull(REQUEST_TIMEOUT_MS) { block() }.orEmpty()
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                android.util.Log.w("AndroidAuto", "Browse request failed", error)
                emptyList()
            }
            // Cancelled meanwhile: whoever cancelled it has taken over the answer.
            currentCoroutineContext().ensureActive()
            requests.remove(key)
            waiting.forEach { runCatching { it.sendResult(items) } }
        }
        requests[key] = Request(waiting, job)
        job.start()
    }

    /** The car closed the list. It gets no answer: opened again at once, it would show that answer. */
    fun unsubscribe(prefix: String) {
        requests.keys.filter { it.startsWith(prefix) }.forEach { requests.remove(it)?.job?.cancel() }
    }

    fun disconnect() {
        requests.values.toList().forEach { it.job.cancel() }
        requests.clear()
        if (!active) return
        active = false
        changed()
    }

    companion object {
        const val CONTENT_STYLE_SUPPORTED = "android.media.browse.CONTENT_STYLE_SUPPORTED"
        private const val MAX_REQUESTS = 16
        /** A long online list on a weak car connection needs more than a few seconds. */
        private const val REQUEST_TIMEOUT_MS = 15_000L

        fun isCarRoot(packageName: String, hints: Bundle?): Boolean =
            packageName in setOf(
                "com.google.android.projection.gearhead",
                "com.google.android.carprojection",
                "com.google.android.apps.auto.repl",
                "com.google.android.googlequicksearchbox",
                "com.android.car.media",
                "com.android.car.carlauncher",
            ) || hints?.containsKey(MediaConstants.BROWSER_ROOT_HINTS_KEY_ROOT_CHILDREN_LIMIT) == true ||
                hints?.getBoolean(CONTENT_STYLE_SUPPORTED, false) == true || recent(hints)

        fun rootLimit(hints: Bundle?): Int =
            hints?.getInt(MediaConstants.BROWSER_ROOT_HINTS_KEY_ROOT_CHILDREN_LIMIT, AutoBrowseContract.ROOT_LIMIT)
                ?.takeIf { it > 0 } ?: AutoBrowseContract.ROOT_LIMIT

        fun rowActionLimit(hints: Bundle?): Int =
            hints?.getInt(MediaConstants.BROWSER_ROOT_HINTS_KEY_CUSTOM_BROWSER_ACTION_LIMIT, 0)?.coerceAtLeast(0) ?: 0

        fun recent(hints: Bundle?): Boolean =
            hints?.getBoolean(MediaBrowserServiceCompat.BrowserRoot.EXTRA_RECENT, false) == true ||
                hints?.getBoolean(MediaBrowserServiceCompat.BrowserRoot.EXTRA_SUGGESTED, false) == true
    }
}
