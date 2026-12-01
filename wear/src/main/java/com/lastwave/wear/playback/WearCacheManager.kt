package com.lastwave.wear.playback

import android.content.Context
import android.os.StatFs
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.lastwave.core.sync.WearCachePreferences
import com.lastwave.core.sync.WearStorageStats
import com.lastwave.wear.data.WearPreferences
import kotlinx.coroutines.runBlocking
import java.io.File

@OptIn(UnstableApi::class)
class WearCacheManager(
    private val context: Context,
    private val preferences: WearPreferences,
) {
    private val cacheDir = File(context.cacheDir, "lastwave_media_cache")
    private val databaseProvider = StandaloneDatabaseProvider(context)

    @Volatile
    private var currentCapBytes: Long = runCatching {
        runBlocking { preferences.getMaxCacheBytes() }
    }.getOrDefault(WearCachePreferences.DEFAULT_CACHE_CAP_BYTES)

    @Volatile
    private var simpleCacheInstance: SimpleCache? = null

    /** Hook registered by WearPlaybackService so ExoPlayer stops safely before SimpleCache is released. */
    @Volatile
    var onBeforeCacheReset: (() -> Unit)? = null

    @Volatile
    var onAfterCacheReset: (() -> Unit)? = null

    @Synchronized
    fun getCache(): SimpleCache {
        simpleCacheInstance?.let { return it }
        if (!cacheDir.exists()) cacheDir.mkdirs()
        val evictor = LeastRecentlyUsedCacheEvictor(currentCapBytes)
        return SimpleCache(cacheDir, evictor, databaseProvider).also {
            simpleCacheInstance = it
        }
    }

    @Synchronized
    fun isTrackCached(cacheKey: String): Boolean {
        val cache = runCatching { getCache() }.getOrNull() ?: return false
        return runCatching { cache.getCachedSpans(cacheKey).isNotEmpty() }.getOrDefault(false)
    }

    @Synchronized
    fun setMaxCacheLimit(bytes: Long) {
        if (bytes <= 0L || bytes == currentCapBytes) return
        currentCapBytes = bytes
        onBeforeCacheReset?.invoke()
        runCatching { simpleCacheInstance?.release() }
        simpleCacheInstance = null
        getCache()
        onAfterCacheReset?.invoke()
    }

    @Synchronized
    fun clearCache() {
        onBeforeCacheReset?.invoke()
        runCatching { simpleCacheInstance?.release() }
        simpleCacheInstance = null
        if (cacheDir.exists()) {
            cacheDir.deleteRecursively()
            cacheDir.mkdirs()
        }
        getCache()
        onAfterCacheReset?.invoke()
    }

    fun getStorageStats(): WearStorageStats {
        val usedBytes = simpleCacheInstance?.cacheSpace ?: computeDirSize(cacheDir)
        val statFs = StatFs(context.filesDir.absolutePath)
        val availableBytes = statFs.availableBlocksLong * statFs.blockSizeLong
        return WearStorageStats(
            usedCacheBytes = usedBytes,
            maxCacheBytes = currentCapBytes,
            availableDiskBytes = availableBytes,
            isCriticallyLowSpace = availableBytes < 300_000_000L,
        )
    }

    private fun computeDirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
