package com.lastwave.wear.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

@OptIn(UnstableApi::class)
internal class WearCacheManager(context: Context) {
    private val cacheDirectory = File(context.cacheDir, "lastwave_watch_audio")
    private val databaseProvider = StandaloneDatabaseProvider(context)
    @Volatile private var cache: SimpleCache? = null

    @Synchronized
    fun getCache(): Cache = cache ?: SimpleCache(
        cacheDirectory,
        LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES),
        databaseProvider,
    ).also { cache = it }

    @Synchronized
    fun release() {
        cache?.release()
        cache = null
    }

    private companion object {
        const val MAX_CACHE_BYTES = 192L * 1024 * 1024
    }
}