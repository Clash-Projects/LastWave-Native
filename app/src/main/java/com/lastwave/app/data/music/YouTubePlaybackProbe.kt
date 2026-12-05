package com.lastwave.app.data.music

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal const val YOUTUBE_ORIGIN = "https://www.youtube.com"
internal const val YOUTUBE_WEB_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

/** Where googlevideo stops authorising some clients' URLs: the first MiB plays, the rest is 403. */
internal const val PROBE_AUTH_BOUNDARY_BYTES = 1L * 1024 * 1024
internal const val PROBE_WINDOW_BYTES = 1L * 1024 * 1024
/** How much of the probe's answer must arrive, so a body that stalls after its headers fails. */
internal const val PROBE_READ_BYTES = 16L * 1024

/**
 * A full 1 MiB window (two-byte probes hide media HTTP 403s), taken just past
 * [PROBE_AUTH_BOUNDARY_BYTES] when the URL's `clen` says the file reaches it.
 * A probe of the opening passed for URLs that serve only the first MiB, and
 * the song then stopped about a minute in; reading where that cut-off bites
 * rejects them before playback instead.
 */
internal fun playbackProbeRequest(url: String, headers: Map<String, String>): okhttp3.Request {
    val length = url.toHttpUrlOrNull()?.queryParameter("clen")?.toLongOrNull()?.takeIf { it > 0L }
    val start = if (length != null && length > PROBE_AUTH_BOUNDARY_BYTES + PROBE_READ_BYTES) {
        PROBE_AUTH_BOUNDARY_BYTES
    } else {
        0L
    }
    val end = (start + PROBE_WINDOW_BYTES - 1).let { if (length != null) minOf(it, length - 1) else it }
    return okhttp3.Request.Builder()
        .url(url)
        .header("Accept", "audio/*,*/*;q=0.8")
        .header("Accept-Encoding", "identity")
        .header("Range", "bytes=$start-$end")
        .apply {
            headers.forEach { (name, value) -> header(name, value) }
        }
        .build()
}

/** HTTP 403 and 410 are not playable. A tiny 206 is only accepted when the open itself succeeded. */
internal fun acceptsPlaybackProbe(code: Int, contentType: String): Boolean {
    if (code == 403 || code == 410) return false
    val type = contentType.lowercase()
    val playableType = !type.contains("text/html") &&
        !type.contains("application/json") &&
        !type.contains("text/plain")
    return (code == 200 || code == 206) && playableType
}

/**
 * Probes at most [limit] distinct URLs. A failed candidate is not retried.
 * [probe] may throw [kotlinx.coroutines.CancellationException].
 */
internal fun <T> selectProbedCandidate(
    candidates: List<T>,
    urlOf: (T) -> String,
    probe: (T) -> Boolean,
    limit: Int,
): T? {
    val seen = HashSet<String>()
    var probed = 0
    for (candidate in candidates) {
        if (probed >= limit) break
        val url = urlOf(candidate)
        if (url.isBlank() || !seen.add(url)) continue
        probed++
        if (probe(candidate)) return candidate
    }
    return null
}
