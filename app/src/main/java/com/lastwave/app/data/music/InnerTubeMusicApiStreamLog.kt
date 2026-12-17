package com.lastwave.app.data.music

import android.os.SystemClock
import kotlinx.coroutines.currentCoroutineContext

internal fun InnerTubeMusicApi.logStreamEvent(
        stage: String,
        stream: YouTubeAudioStream,
        httpStatus: Int? = null,
        retry: Int = 0,
        detail: String? = null,
    ) {
        android.util.Log.i(STREAM_LOG_TAG, "[YOUTUBE] stage=$stage videoId=${stream.videoId} client=${stream.clientProfile} status=$httpStatus retry=$retry detail=$detail")
        val now = System.currentTimeMillis()
        val expiryState = when {
            stream.expiresAtEpochMs == null -> "unknown"
            stream.expiresAtEpochMs <= now -> "expired"
            else -> "fresh"
        }
        android.util.Log.d(
            STREAM_LOG_TAG,
            "stage=$stage videoId=${stream.videoId} client=${stream.clientProfile} " +
                "itag=${stream.itag ?: -1} mime=${stream.mimeType.orEmpty()} " +
                "expiry=$expiryState retry=$retry http=${httpStatus ?: 0} ${detail?.take(80).orEmpty()}",
        )
    }

internal suspend fun InnerTubeMusicApi.noteAttempt(entry: String) {
        currentCoroutineContext()[ResolutionAttemptLog]?.record(entry)
    }

internal suspend fun InnerTubeMusicApi.logResolveAttempts(videoId: String, failed: Boolean) {
        val summary = currentCoroutineContext()[ResolutionAttemptLog]?.summary() ?: "none"
        android.util.Log.i(
            STREAM_LOG_TAG,
            "[YOUTUBE] id=$videoId resolve=${if (failed) "failed" else "ok"} $summary",
        )
    }

internal fun InnerTubeMusicApi.logStage(videoId: String, stage: String, startedAt: Long? = null) {
        val elapsed = startedAt?.let { SystemClock.elapsedRealtime() - it }
        android.util.Log.i(STREAM_LOG_TAG, "[YOUTUBE] id=$videoId stage=$stage" + (elapsed?.let { " +${it}ms" } ?: ""))
    }

internal fun InnerTubeMusicApi.logClientFailure(videoId: String, client: String, error: Throwable?) {
        val status = generateSequence(error) { it.cause }
            .filterIsInstance<InnerTubeHttpException>()
            .firstOrNull()
            ?.responseCode ?: 0
        android.util.Log.d(
            STREAM_LOG_TAG,
            "stage=client-resolve-failed videoId=$videoId client=$client itag=-1 " +
                "mime=unknown expiry=unknown retry=0 http=$status error=${error?.javaClass?.simpleName.orEmpty()}",
        )
    }
