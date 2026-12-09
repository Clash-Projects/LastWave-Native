package com.lastwave.wear

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.lastwave.wear.data.WearRepository
import com.lastwave.wear.sync.WearSyncClient
import com.lastwave.wear.playback.WearCacheManager
import com.lastwave.wear.playback.WatchPlaybackController
import com.lastwave.wear.playback.WatchStreamResolver
import okhttp3.OkHttpClient

class WearApp : Application(), ImageLoaderFactory {
    lateinit var repository: WearRepository
        private set
    lateinit var syncClient: WearSyncClient
        private set
    internal lateinit var cacheManager: WearCacheManager
        private set
    internal lateinit var streamResolver: WatchStreamResolver
        private set
    internal lateinit var playbackController: WatchPlaybackController
        private set

    override fun onCreate() {
        super.onCreate()
        startSentry()
        instance = this
        repository = WearRepository(this)
        syncClient = WearSyncClient(this, repository)
        cacheManager = WearCacheManager(this)
        streamResolver = WatchStreamResolver(OkHttpClient())
        playbackController = WatchPlaybackController(this, repository, syncClient)
    }

    private fun startSentry() {
        if (BuildConfig.SENTRY_DSN.isBlank()) return
        runCatching {
            io.sentry.android.core.SentryAndroid.init(this) { options ->
                options.dsn = BuildConfig.SENTRY_DSN
                options.environment = if (BuildConfig.DEBUG) "debug" else "production"
                options.tracesSampleRate = if (BuildConfig.DEBUG) 1.0 else 0.02
                options.logs.isEnabled = true
                options.isAnrEnabled = true
                // No replay on the watch: small screen, tight battery.
                options.isSendDefaultPii = false
            }
        }
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .memoryCache { MemoryCache.Builder(this).maxSizeBytes(4 * 1024 * 1024).build() }
        .crossfade(false)
        .build()

    companion object {
        lateinit var instance: WearApp
            private set
    }
}
