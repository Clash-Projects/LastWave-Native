package com.lastwave.app

import android.app.Application
import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import coil.EventListener
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.annotation.ExperimentalCoilApi
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.lastwave.app.data.local.CacheStoragePolicy
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.repository.ThemeRepository
import com.lastwave.app.skincode.isIsolatedUid
import com.lastwave.app.widget.WidgetUpdater
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

@HiltAndroidApp
class LastWaveApplication : Application(), ImageLoaderFactory {

    @Inject lateinit var themeRepository: dagger.Lazy<ThemeRepository>
    @Inject lateinit var applicationScope: CoroutineScope
    @Inject lateinit var okHttpClient: dagger.Lazy<okhttp3.OkHttpClient>
    @Inject lateinit var innerTubeMusicApi: dagger.Lazy<com.lastwave.app.data.music.InnerTubeMusicApi>
    @Inject lateinit var ytMusicSyncManager: dagger.Lazy<com.lastwave.app.data.ytmusic.YtMusicSyncManager>
    @Inject lateinit var ytMusicHistorySyncManager: dagger.Lazy<com.lastwave.app.data.ytmusic.YtMusicHistorySyncManager>
    @Inject lateinit var likedSongsManager: dagger.Lazy<com.lastwave.app.data.playlist.LikedSongsManager>
    @Inject lateinit var trackDownloadManager: dagger.Lazy<com.lastwave.app.data.download.TrackDownloadManager>
    @Inject lateinit var autoSaveLikedManager: dagger.Lazy<com.lastwave.app.data.download.AutoSaveLikedManager>
    @Inject lateinit var discordPresenceManager: dagger.Lazy<com.lastwave.app.presence.DiscordPresenceManager>
    @Inject lateinit var appLocaleManager: dagger.Lazy<com.lastwave.app.util.AppLocaleManager>
    @Inject lateinit var settingsPreferences: SettingsPreferences
    @Inject lateinit var skinLookSync: dagger.Lazy<com.lastwave.app.data.skin.SkinLookSync>

    @Volatile private var cacheTrackingImageLoader: ImageLoader? = null
    private val artworkCacheRefreshAt = AtomicLong(0L)

    // The sandbox for skin code starts this class too, but owns no files, keys or network:
    // nothing below may run there, dependency injection included.
    private val inSandbox = isIsolatedUid(android.os.Process.myUid())

    override fun attachBaseContext(base: Context) {
        if (inSandbox) return super.attachBaseContext(base)
        // Pin the selected locale before any component (providers, services,
        // widgets) can load resources with the wrong configuration.
        super.attachBaseContext(com.lastwave.app.util.AppLocaleManager.wrap(base))
        // Content providers (including AndroidX startup/profile components)
        // are created before Application.onCreate(). Install diagnostics here
        // so failures in that earlier device-dependent phase are not lost.
        // This replaces CrashGuard: it records the same uncaught exceptions plus
        // ANRs, native crashes and low-memory kills, keeping the last 10 as
        // separate readable files instead of one truncating log.
        // The trail starts first: Diagnostics records the previous session end on
        // its own thread, and that thread writes a trail marker. Started before
        // begin(), the marker found no file and vanished silently.
        StartupTrail.begin(this)
        com.lastwave.app.diagnostics.Diagnostics.install(this)
        StartupTrail.mark("app.attach")
    }

    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    override fun onCreate() {
        // Before super: that is where Hilt builds and injects the app's objects.
        if (inSandbox) return
        super.onCreate()
        StartupTrail.mark("app.onCreate.start")
        // Material crashed the app when a sheet or swipe row was drawn a frame before it knew its
        // position (LASTWAVE-ANDROID-5DV). This draws it a frame later instead.
        androidx.compose.material3.ComposeMaterial3Flags.isAnchoredDraggableComponentsStrictOffsetCheckEnabled = false
        com.lastwave.app.data.local.FirstRun(this).initialize(this)
        // After Diagnostics (attachBaseContext): Sentry's crash handler chains to its recorder.
        runCatching { com.lastwave.app.diagnostics.SentryReporting.start(this) }
        runCatching { com.lastwave.app.util.AppVisibility.install(this) }
        // Sync per-app locale (Settings -> Language) before any UI is drawn.
        // AppCompat restores the last requested locale itself; the collector
        // inside keeps it in sync with DataStore afterwards.
        runCatching { appLocaleManager.get().start() }
        runCatching { com.lastwave.app.playback.PlaybackDiagnostics.install(this) }
        runCatching { com.lastwave.app.data.music.potoken.BotGuardTokenGenerator.initialize(this) }
        // Both touch disk or build heavy statics (SimpleCache scans its directory and opens
        // SQLite; LyricsTranslation's initialiser compiles ICU regexes), so they stay off the
        // main thread. CanvasCache.init is idempotent and synchronized, and translation only
        // reads cacheDir later from a suspend call, so late assignment is safe.
        applicationScope.launch(Dispatchers.IO) {
            if (!BuildConfig.ANDROID_TV) runCatching { com.lastwave.app.data.canvas.CanvasCache.init(this@LastWaveApplication) }
            // On-demand lyric translation/romanization keeps its bounded result
            // cache under the app cache directory so Android may reclaim it.
            runCatching { com.lastwave.app.data.lyrics.LyricsTranslation.cacheDir = cacheDir }
            // Warm regex-heavy static initialisers here so the first lyrics or scrobble call on the
            // main thread finds them already built (LASTWAVE-ANDROID-1H, 1G2).
            runCatching { com.lastwave.app.data.lyrics.LyricsSanitizer.sanitizePlain("") }
            runCatching { com.lastwave.app.util.cleanScrobbleMetadata("", "") }
        }
        // First-song OPUS warmup: visitorData + BotGuard must be
        // ready before the first tap, not 2.5s after. Immediate and never
        // throws; the delayed block below keeps the rest lazy.
        // Duplicate launcher icons after an update or icon change: make sure only
        // the saved icon's alias is enabled. No-op when already correct.
        applicationScope.launch(Dispatchers.IO) {
            runCatching { themeRepository.get().reconcileAppIcon() }
            runCatching { settingsPreferences.applyHomeSectionDefaultsIfNeeded() }
        }
        // Its own coroutine: it collects for as long as the app lives.
        applicationScope.launch(Dispatchers.IO) { runCatching { skinLookSync.get() }.getOrNull()?.run() }
        applicationScope.launch(Dispatchers.IO) {
            // Hydrate saved heart keys immediately so Liked Songs show pink on first open.
            runCatching { likedSongsManager.get().hydrate() }
                .onFailure { com.lastwave.app.diagnostics.AppLog.e("LastWaveStartup", "Liked Songs hydration failed", it) }
        }
        applicationScope.launch(Dispatchers.IO) {
            // Warm the InnerTube web config (visitor data) so the first
            // playback's direct-URL fast path can attach it immediately.
            runCatching { innerTubeMusicApi.get().preWarmPlayback() }
        }
        applicationScope.launch(Dispatchers.IO) {
            delay(OPTIONAL_STARTUP_DELAY_MS)
            // A process kill can bypass TrackDownloadManager's finally block
            // and strand a full lossless track in cache. Remove only old temp
            // files so cleanup cannot race a newly started download.
            runCatching {
                val orphanCutoff = System.currentTimeMillis() - ORPHAN_TEMP_MAX_AGE_MS
                // Every temp prefix the download/tag/transcode pipeline can
                // leave behind: raw payloads, remuxes, tagged copies,
                // rename backups and transcoder intermediates. Stranded
                // multi-MB files otherwise accumulate with every download.
                val orphanPrefixes = setOf(
                    "dl_raw_", "dl_remux_", "tagged_",
                    "untagged_", "trans_pcm_", "trans_flac_",
                )
                cacheDir.listFiles { file ->
                    file.isFile &&
                        orphanPrefixes.any { prefix -> file.name.startsWith(prefix) } &&
                        file.lastModified() < orphanCutoff
                }?.forEach { file -> runCatching { file.delete() } }
            }
            runCatching { likedSongsManager.get().start() }
                .onFailure { com.lastwave.app.diagnostics.AppLog.e("LastWaveStartup", "Liked Songs startup disabled", it) }
        }
        // YouTube Music playlist sync heartbeat (no-ops until an account is
        // connected AND sync is enabled in Settings).
        applicationScope.launch {
            delay(OPTIONAL_STARTUP_DELAY_MS)
            runCatching { ytMusicSyncManager.get().start() }
                .onFailure { com.lastwave.app.diagnostics.AppLog.e("LastWaveStartup", "YT sync startup disabled", it) }
        }
        // YouTube Music playback-history sync (no-ops until an account is
        // connected AND history sync is enabled in Settings — on by default).
        // Observes playback state only; it can never affect audio delivery.
        applicationScope.launch {
            delay(OPTIONAL_STARTUP_DELAY_MS)
            runCatching { ytMusicHistorySyncManager.get().start() }
                .onFailure { com.lastwave.app.diagnostics.AppLog.e("LastWaveStartup", "YT history sync startup disabled", it) }
        }
        if (!BuildConfig.ANDROID_TV) applicationScope.launch(Dispatchers.IO) {
            delay(OPTIONAL_STARTUP_DELAY_MS)
            runCatching { com.lastwave.app.data.newreleases.NewReleaseNotifications.schedule(this@LastWaveApplication) }
                .onFailure { com.lastwave.app.diagnostics.AppLog.e("LastWaveStartup", "New release notifications unavailable", it) }
        }
        // Reconcile public download directory & MediaStore with local database
        // asynchronously on startup so offline playback works immediately.
        applicationScope.launch(Dispatchers.IO) {
            delay(OPTIONAL_STARTUP_DELAY_MS)
            runCatching { trackDownloadManager.get().restoreDownloadsAfterReinstall() }
            runCatching { trackDownloadManager.get().syncDownloadsFromStorage() }
                .onFailure { com.lastwave.app.diagnostics.AppLog.e("LastWaveStartup", "Download sync startup failed", it) }
        }
        // Auto-save liked songs on play (no-ops unless the switch is on).
        applicationScope.launch {
            delay(OPTIONAL_STARTUP_DELAY_MS)
            runCatching { autoSaveLikedManager.get().start() }
                .onFailure { com.lastwave.app.diagnostics.AppLog.e("LastWaveStartup", "Auto-save liked startup disabled", it) }
        }
        // Discord Rich Presence (no-ops unless the switch is on AND the Discord
        // app is installed and signed in). Observes playback state only; it can
        // never affect audio delivery, and every failure stays contained here so
        // a missing Discord install cannot reach startup.
        if (!BuildConfig.ANDROID_TV) applicationScope.launch {
            delay(OPTIONAL_STARTUP_DELAY_MS)
            runCatching { discordPresenceManager.get().start() }
                .onFailure { com.lastwave.app.diagnostics.AppLog.e("LastWaveStartup", "Discord presence startup disabled", it) }
        }
        // A widget is a separate RemoteViews surface, so it needs an explicit
        // refresh whenever LastWave's live theme changes. The widget's palette
        // only consumes primary/onPrimary (every other role is fixed), so
        // dedupe on those — otherwise ANY DataStore settings change (pins,
        // toggles, font) rebuilt every placed widget.
        if (!BuildConfig.ANDROID_TV) applicationScope.launch(Dispatchers.IO) {
            delay(OPTIONAL_STARTUP_DELAY_MS)
            try {
                themeRepository.get().uiState
                    .map { it.colorScheme.primary to it.colorScheme.onPrimary }
                    .distinctUntilChanged()
                    .collect {
                        WidgetUpdater.refreshTheme(this@LastWaveApplication)
                    }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                com.lastwave.app.diagnostics.AppLog.e("LastWaveStartup", "Widget theme observer disabled", error)
            }
        }
        StartupTrail.mark("app.onCreate.end")
    }

    /**
     * App-wide Coil configuration (purely a performance concern — request
     * semantics are unchanged):
     *  - respectCacheHeaders(false): Last.fm / iTunes artwork URLs are
     *    immutable, but their CDNs send conservative cache headers; honoring
     *    them meant already-seen artwork could be re-fetched over the
     *    network on later scroll-bys. Ignoring the headers makes the disk
     *    cache authoritative, so each artwork downloads at most once.
     *  - Bounded, explicit memory/disk caches so scroll-bys of previously
     *    seen rows are pure in-memory hits.
     *  - Hardware acceleration enabled for fast GPU texture uploading.
     */
    /**
     * Gives memory back when One UI / Android asks, so LastWave is a less
     * attractive low-memory-kill target. Coil already trims its own cache.
     * Only once the process is an idle background app (TRIM_MEMORY_BACKGROUND
     * and above: no visible UI and no playback foreground service) is the
     * headless BotGuard WebView released; playback rebuilds it on demand.
     */
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (inSandbox) return
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            applicationScope.launch {
                runCatching { com.lastwave.app.data.music.potoken.BotGuardTokenGenerator.releaseForMemoryPressure() }
            }
        }
    }

    @OptIn(ExperimentalCoilApi::class)
    override fun newImageLoader(): ImageLoader {
        val lowRamDevice = runCatching {
            (getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
        }.getOrDefault(false)
        val imageClient = try {
            okHttpClient.get().newBuilder()
            .dispatcher(okhttp3.Dispatcher().apply {
                // Bound decode/network bursts: artwork hosts are shared by
                // many visible rows, and 128 simultaneous responses can turn
                // into a GC/decode storm on mobile CPUs.
                maxRequests = if (lowRamDevice) 16 else 48
                maxRequestsPerHost = if (lowRamDevice) 4 else 8
            })
            .connectionPool(okhttp3.ConnectionPool(if (lowRamDevice) 8 else 16, 5, java.util.concurrent.TimeUnit.MINUTES))
            .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        } catch (error: Exception) {
            com.lastwave.app.diagnostics.AppLog.e("LastWaveStartup", "Shared artwork client unavailable; using isolated client", error)
            okhttp3.OkHttpClient.Builder().build()
        } catch (error: LinkageError) {
            com.lastwave.app.diagnostics.AppLog.e("LastWaveStartup", "Shared artwork client unsupported; using isolated client", error)
            okhttp3.OkHttpClient.Builder().build()
        }

        val imageLoader = ImageLoader.Builder(this)
            .okHttpClient(imageClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(if (lowRamDevice) 0.08 else 0.18)
                    .build()
            }
            .diskCache {
                val cacheLimitMb = runCatching {
                    if (::settingsPreferences.isInitialized) {
                        runBlocking(Dispatchers.IO) { settingsPreferences.storageCacheLimitMb.first() }
                    } else {
                        CacheStoragePolicy.DEFAULT_LIMIT_MB
                    }
                }.getOrDefault(CacheStoragePolicy.DEFAULT_LIMIT_MB)
                CacheStoragePolicy.setLimitMb(cacheLimitMb)
                val imageCacheLimitBytes = CacheStoragePolicy.imageCacheBytes(lowRamDevice)
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(imageCacheLimitBytes)
                    .build()
            }
            .eventListenerFactory {
                object : EventListener {
                    private fun updateCacheSize() {
                        refreshArtworkCacheUsage()
                    }

                    override fun onSuccess(request: ImageRequest, result: SuccessResult) {
                        updateCacheSize()
                    }

                    override fun onError(request: ImageRequest, result: ErrorResult) {
                        updateCacheSize()
                    }

                    override fun onCancel(request: ImageRequest) {
                        updateCacheSize()
                    }
                }
            }
            .respectCacheHeaders(false)
            .allowHardware(true)
            .crossfade(150)
            .build()
        cacheTrackingImageLoader = imageLoader
        applicationScope.launch(Dispatchers.IO) { refreshArtworkCacheUsage() }
        return imageLoader
    }

    @OptIn(ExperimentalCoilApi::class)
    private fun refreshArtworkCacheUsage() {
        // DiskLruCache.size() takes its journal lock and has blocked main for
        // >150 ms during startup. Coil reports every image completion on main,
        // so scan off-main and coalesce bursts instead of stalling per image.
        val now = SystemClock.elapsedRealtime()
        val last = artworkCacheRefreshAt.get()
        if (now - last < 2_000L) return
        if (!artworkCacheRefreshAt.compareAndSet(last, now)) return
        applicationScope.launch(Dispatchers.IO) {
            CacheStoragePolicy.setArtworkCacheBytes(
                runCatching { cacheTrackingImageLoader?.diskCache?.size ?: 0L }.getOrDefault(0L),
            )
        }
    }

    private companion object {
        const val ORPHAN_TEMP_MAX_AGE_MS = 6L * 60 * 60 * 1000
        const val OPTIONAL_STARTUP_DELAY_MS = 2_500L
    }
}
