package com.lastwave.app.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.PowerManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState as PlatformPlaybackState
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.view.KeyEvent
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.OptIn
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession as Media3Session
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.lastwave.app.MainShellActivity
import com.lastwave.app.playback.auto.AndroidAutoBrowseLibrary
import com.lastwave.app.playback.auto.AndroidAutoBrowser
import com.lastwave.app.playback.auto.playAndroidAutoSearch
import com.lastwave.app.playback.auto.publishAndroidAutoSystemState
import com.lastwave.app.R
import com.lastwave.app.data.local.ScrobblerPreferences
import com.lastwave.app.data.local.ScrobblerSettings
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.playlist.TrackLikeController
import com.lastwave.app.data.repository.ScrobbleRepository
import com.lastwave.app.data.repository.ThemeRepository
import com.lastwave.app.playback.resolve.MetadataLog

import com.lastwave.app.widget.ActiveMediaSessionHolder
import com.lastwave.app.widget.WidgetUpdater
import com.lastwave.app.widget.wave.WavePlaylistShortcut
import com.lastwave.app.widget.wave.WaveWidgetActions
import com.lastwave.app.widget.wave.WaveWidgetActionReceiver
import com.lastwave.app.widget.wave.WaveWidgetUpdater
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.abs


internal const val WAKELOCK_RELEASE_GRACE_MS = 10_000L
internal const val EXPANDED_HEIGHT_DP = 152
internal const val CONTENT_STYLE_BROWSABLE_HINT = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT"
internal const val CONTENT_STYLE_PLAYABLE_HINT = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT"
internal const val CONTENT_STYLE_LIST = 1
internal const val MAX_CAR_QUEUE_ITEMS = 100
internal const val MAX_CAR_QUEUE_BEFORE_CURRENT = 50
internal const val MAX_WAVE_USER_PLAYLISTS = 5
internal const val WAVE_SEEK_DISCONTINUITY_MS = 1_500L
internal const val CHANNEL_ID = "lastwave_playback_v3"
internal const val LEGACY_CHANNEL_ID = "lastwave_playback_v2"
internal const val LEGACY_CHANNEL_ID_V1 = "lastwave_playback"
internal const val NOTIFICATION_ID = 4102
internal const val ACTION_PREVIOUS = "com.lastwave.app.playback.PREVIOUS"
internal const val ACTION_TOGGLE = "com.lastwave.app.playback.TOGGLE"
internal const val ACTION_NEXT = "com.lastwave.app.playback.NEXT"
internal const val ACTION_LIKE = "com.lastwave.app.playback.LIKE"
internal const val ACTION_SHUFFLE = "com.lastwave.app.playback.SHUFFLE"
internal const val ACTION_REPEAT = "com.lastwave.app.playback.REPEAT"
internal const val ACTION_TOGGLE_REPEAT = "com.lastwave.app.playback.TOGGLE_REPEAT"
internal const val ACTION_STOP = "com.lastwave.app.playback.STOP"
internal const val ACTION_LYRICS = "com.lastwave.app.playback.LYRICS"
internal const val KEY_CAR_LYRICS = "car_lyrics"
internal const val CAR_TICK_MS = 500L

internal data class CleanTrackMetadata(val title: String, val artist: String)

internal fun sameServiceState(previous: MusicPlayerState, current: MusicPlayerState): Boolean =
    previous.current == current.current &&
        previous.queue == current.queue &&
        previous.currentIndex == current.currentIndex &&
        previous.isPlaying == current.isPlaying &&
        previous.isBuffering == current.isBuffering &&
        previous.durationMs == current.durationMs &&
        previous.speed == current.speed &&
        previous.pitch == current.pitch &&
        previous.error == current.error &&
        previous.shuffleEnabled == current.shuffleEnabled &&
        previous.repeatMode == current.repeatMode &&
        previous.isCasting == current.isCasting &&
        previous.appVolume == current.appVolume &&
        (previous.isPlaying || current.isPlaying || previous.positionMs == current.positionMs)

/**
 * Foreground playback host and standard Android MediaSession bridge. It
 * gives the singleton player lock-screen, notification, headset, Bluetooth
 * and external hardware controls without requiring notification-listener
 * access.
 */
@OptIn(UnstableApi::class)
@AndroidEntryPoint
class MusicPlaybackService : MediaLibraryService() {
    @Inject lateinit var musicPlayer: MusicPlayer
    @Inject lateinit var scrobbleRepository: ScrobbleRepository
    @Inject lateinit var scrobblerPreferences: ScrobblerPreferences

    @Inject lateinit var themeRepository: ThemeRepository
    @Inject lateinit var artworkRepository: com.lastwave.app.data.artwork.ArtworkRepository
    @Inject lateinit var androidAutoLibrary: AndroidAutoMediaLibrary
    @Inject lateinit var carLibrary: dagger.Lazy<AndroidAutoBrowseLibrary>
    private val autoBrowserDelegate = lazy {
        AndroidAutoBrowser(scope) {
            systemStateSignature = ""
            sessionQueueSignature = ""
            if (isAutoBrowsing) publishAndroidAutoSystemState(musicPlayer.state.value)
            else publishSystemState(musicPlayer.state.value)
        }
    }
    internal val autoBrowser: AndroidAutoBrowser get() = autoBrowserDelegate.value
    internal val isAutoBrowsing: Boolean get() = autoBrowserDelegate.isInitialized() && autoBrowser.active
    internal var autoPlaybackJob: Job? = null
    @Inject lateinit var lyricsRepository: com.lastwave.app.data.lyrics.LyricsRepository
    @Inject lateinit var trackLikeController: TrackLikeController
    @Inject lateinit var playlistRepository: PlaylistRepository
    @Inject lateinit var jamPlaybackSync: com.lastwave.app.playback.jam.JamPlaybackSync
    @Inject lateinit var discordPresenceManager: com.lastwave.app.presence.DiscordPresenceManager

    // SupervisorJob stops sibling failure propagation; the handler below
    // additionally stops an unexpected exception in any fire-and-forget
    // launch (scrobble, artwork, notification publish) from reaching the
    // default handler and killing the whole process mid-playback. These are
    // swallowed on purpose — but they still reach the on-disk log, so a
    // repeatedly failing subsystem is visible instead of invisible.
    internal val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, error ->
                com.lastwave.app.diagnostics.AppLog.e(
                    "MusicPlaybackService",
                    "Suppressed playback service coroutine failure",
                    error,
                )
            },
    )
    // A handful of ROMs ship broken or deliberately crippled media-session
    // stacks where constructing a MediaSession or MediaController throws, or
    // the binder calls fail at runtime. Audio playback itself never depends
    // on either handle, so they stay nullable and every use degrades to
    // notification-only transport controls instead of crashing the service.
    internal var mediaLibrarySession: MediaLibrarySession? = null
    internal var sessionPlayer: PlaybackSessionPlayer? = null
    internal var platformSessionToken: MediaSession.Token? = null
    internal var ownController: MediaController? = null
    internal var settings = ScrobblerSettings()
    internal var detectorJob: Job? = null
    internal var detectedKey = ""
    internal var nowPlayingAnnouncedKey = ""
    @Volatile internal var nowPlayingInFlight = false
    internal var accumulatedMs = 0L
    internal var lastPositionMs = 0L
    internal var startedAtEpochSec = 0L
    internal var submissionAttempted = false
    internal var retryCount = 0
    internal var pendingPreviousTrack: PlayableTrack? = null
    internal var pendingPreviousStartedAt: Long = 0L

    /**
     * Duration the player resolved for the window being listened to. An online
     * [PlayableTrack] often carries no duration of its own, so without this the
     * deferred submit at a transition fell back to the fixed gate and a skipped
     * long track was scrobbled early.
     */
    internal var windowDurationMs: Long = 0L
    internal var cleanedSourceTitle = ""
    internal var cleanedSourceArtist = ""
    internal var cleanedMetadata = CleanTrackMetadata("", "")
    internal var artworkJob: Job? = null
    /** Feeds synced lyrics to the OriginOS music card / Origin Island (vivo only). */
    internal val colorLyrics = ColorOsLyrics()
    internal var colorLyricsJob: Job? = null
    internal var colorLyricsToken: ColorOsLyrics.Token? = null
    internal var originLyricsJob: Job? = null
    internal var originLyricsMediaId: String? = null
    internal var artworkUrl: String? = null
    internal var artworkBitmap: Bitmap? = null
    internal var sessionArtSource: Bitmap? = null
    internal var sessionArtScaled: Bitmap? = null
    /**
     * The platform's `config_mediaMetadataBitmapMaxSize` (320dp in AOSP),
     * resolved against this app's resources exactly as MediaSession does, so
     * session artwork is never larger than what the framework accepts as-is.
     */
    internal val sessionArtworkLimitPx: Int by lazy {
        runCatching {
            val id = resources.getIdentifier("config_mediaMetadataBitmapMaxSize", "dimen", "android")
            if (id != 0) resources.getDimensionPixelSize(id) else 0
        }.getOrDefault(0).takeIf { it > 0 }
            ?: (320 * resources.displayMetrics.density).toInt()
    }
    internal var notificationSignature = ""
    internal var cachedOpenAppPendingIntent: PendingIntent? = null
    internal val cachedServiceActions = java.util.concurrent.ConcurrentHashMap<String, PendingIntent>()
    internal val cachedGlassBackgrounds = HashMap<String, Bitmap>()
    internal var widgetSignature = ""
    internal var waveWidgetSignature = ""
    internal val carPrefs by lazy { getSharedPreferences("android_auto", MODE_PRIVATE) }
    @Volatile internal var carLyricsOn = false
    @Volatile internal var carLyricsToggled = false
    // Android Auto no longer switches the phone to car mode, so ask it directly.
    @Volatile internal var carConnected = false
    private val carConnection by lazy { androidx.car.app.connection.CarConnection(this) }
    private val carConnectionObserver = androidx.lifecycle.Observer<Int> { type ->
        carConnected = type != androidx.car.app.connection.CarConnection.CONNECTION_TYPE_NOT_CONNECTED
        publishSystemState(musicPlayer.state.value)
    }
    internal var carLyricsKey: String? = null
    internal var carLyricsLines: List<com.lastwave.app.data.lyrics.LyricLine> = emptyList()
    internal var carLyricsJob: Job? = null
    internal var systemStateSignature = ""
    internal var legacyBroadcastSignature = ""
    internal var sessionQueueSignature = ""
    internal var carBrowseQueueSignature = ""
    @Volatile internal var isPlaybackForeground = false
    @Volatile internal var isServiceDestroyed = false
    internal val notificationOwnerId = nextNotificationOwnerId()
    internal var artworkRequestKey = ""
    internal var notificationPalette = NotificationPalette.default()
    internal var wavePlaylistShortcuts: List<WavePlaylistShortcut> = emptyList()
    internal var lastWaveObservedState: MusicPlayerState? = null
    internal var lastWaveObservedAtMs = 0L
    internal var playbackWakeLock: PowerManager.WakeLock? = null
    internal var wakeLockReleaseJob: Job? = null
    private var serviceGeneration = 0L

    override fun onCreate() {
        super.onCreate()
        serviceGeneration = activeServiceGen.incrementAndGet()
        // Android Auto can start this service with no activity (process killed in the
        // background): restore the last queue here too, or Play has nothing to resume
        // and the car shows no track until the app is opened.
        // Restore off main so startup never hits MainThreadStallException on large queues;
        // onPlaybackResumption() still restores synchronously on demand for car/headset resume.
        runCatching { musicPlayer.restoreSessionAsyncIfNeeded() }
            .onFailure { android.util.Log.w("MusicPlaybackService", "Session restore failed", it) }
        WaveWidgetUpdater.setPlaybackServiceActive(true)
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        playbackWakeLock = powerManager?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "LastWave:PlaybackWakeLock",
        )?.apply { setReferenceCounted(false) }

        createNotificationChannel()
        setMediaNotificationProvider(object : MediaNotification.Provider {
            override fun createNotification(
                mediaSession: Media3Session,
                customLayout: ImmutableList<androidx.media3.session.CommandButton>,
                actionFactory: MediaNotification.ActionFactory,
                onNotificationChangedCallback: MediaNotification.Provider.Callback,
            ): MediaNotification = MediaNotification(
                NOTIFICATION_ID,
                buildNotification(musicPlayer.state.value, artworkBitmap),
            )

            override fun handleCustomCommand(
                session: Media3Session,
                action: String,
                extras: Bundle,
            ): Boolean = false
        })
        runCatching {
            val player = PlaybackSessionPlayer(this)
            val session = MediaLibrarySession.Builder(this, player, PlaybackLibraryCallback(this))
                .setBitmapLoader(SafeSessionBitmapLoader(this))
                .setSessionActivity(openAppPendingIntent())
                .build()
            sessionPlayer = player
            mediaLibrarySession = session
            platformSessionToken = session.platformToken
            ownController = MediaController(this, session.platformToken)
            ActiveMediaSessionHolder.ownToken = session.platformToken
        }.onFailure { error ->
            android.util.Log.e("MusicPlaybackService", "System media integration unavailable; continuing audio-only", error)
            runCatching { mediaLibrarySession?.release() }
            mediaLibrarySession = null
            sessionPlayer = null
            platformSessionToken = null
            ownController = null
            ActiveMediaSessionHolder.ownToken = null
        }
        notificationPalette = NotificationPalette.from(themeRepository.uiState.value.colorScheme)
        scope.launch {
            wavePlaylistShortcuts = loadWavePlaylistShortcuts()
            publishWaveWidget(musicPlayer.state.value, force = true)
        }
        scope.launch { scrobblerPreferences.settings.collect { settings = it } }
        scope.launch {
            themeRepository.uiState.collectLatest { theme ->
                val newPalette = NotificationPalette.from(theme.colorScheme)
                // Only force a notification rebuild when the palette actually
                // changed — unrelated DataStore settings also flow through this
                // state and used to trigger pointless RemoteViews rebuilds.
                if (newPalette != notificationPalette) {
                    notificationPalette = newPalette
                    notificationSignature = ""
                    publishNotification(musicPlayer.state.value, force = true)
                }
            }
        }
        scope.launch {
            musicPlayer.state
                .onEach(::detectWaveSeek)
                // Position/buffer ticks arrive about 16 times per second for
                // the seek bar. Notification, widget and MediaSession chrome
                // do not need that cadence; Android extrapolates a playing
                // position from the published speed. Filter those ticks before
                // doing string work, artwork lookup and binder-state checks.
                .distinctUntilChanged { previous, current ->
                    sameServiceState(previous, current) &&
                        (!isAutoBrowsing || (previous.error == current.error &&
                            previous.isCrossfading == current.isCrossfading &&
                            previous.deckBlendTelemetry.phase == current.deckBlendTelemetry.phase))
                }
                .collect { state ->
                    com.lastwave.app.diagnostics.SessionMarker.noteActivity(
                        this@MusicPlaybackService,
                        playing = state.isPlaying,
                        trackLoaded = state.current != null,
                    )
                    updateWakeLocks(state)
                    requestArtwork(state.current)
                    publishSystemState(state)
                    publishNotification(state)
                    publishWidget(state)
                    publishOriginOsLyrics(state)
                    publishWaveWidget(state)
                    publishCarBrowseState(state)
                    detectTransition(state)
                    themeRepository.updateNowPlayingArtwork(state.current?.title, state.current?.artist, state.current?.artworkUrl)
                }
        }
        scope.launch {
            artworkRepository.resolved.collect { map ->
                val current = musicPlayer.state.value.current ?: return@collect
                val key = com.lastwave.app.data.artwork.ArtworkNormalizer.cacheKey(current.title, current.artist)
                val resolvedUrl = map[key]
                if (!resolvedUrl.isNullOrBlank() && resolvedUrl != artworkUrl) {
                    fetchArtwork(resolvedUrl)
                    if (musicPlayer.state.value.isPlaying) {
                    }
                }
            }
        }
        scope.launch {
            androidAutoLibrary.playlistChanges.collect {
                notifyCarLibraryChanged(AndroidAutoMediaLibrary.PLAYLISTS_ID)
                if (isAutoBrowsing) {
                    carLibrary.get().invalidate()
                    listOf(
                        AndroidAutoBrowseLibrary.ROOT_ID,
                        AndroidAutoBrowseLibrary.LIBRARY_ID,
                        AndroidAutoBrowseLibrary.SPEED_DIAL_ID,
                    ).forEach(::notifyChildrenChangedSafely)
                }
                notifyChildrenChangedSafely(OriginOsMusicCard.LIST_FAVORITE)
                wavePlaylistShortcuts = loadWavePlaylistShortcuts()
                publishWaveWidget(musicPlayer.state.value, force = true)
            }
        }
        scope.launch {
            androidAutoLibrary.downloadChanges.distinctUntilChanged().collect {
                notifyCarLibraryChanged(AndroidAutoMediaLibrary.DOWNLOADS_ID)
                if (isAutoBrowsing) {
                    carLibrary.get().invalidate()
                    listOf(
                        AndroidAutoBrowseLibrary.ROOT_ID,
                        AndroidAutoBrowseLibrary.LIBRARY_ID,
                        AndroidAutoBrowseLibrary.RECENT_ID,
                    ).forEach(::notifyChildrenChangedSafely)
                }
                notifyChildrenChangedSafely(OriginOsMusicCard.LIST_LOCAL)
            }
        }
        scope.launch {
            // The heart of the metadata follows a like made anywhere in the app.
            trackLikeController.likedTrackKeys.drop(1).collect {
                publishSystemState(musicPlayer.state.value)
                if (isAutoBrowsing) {
                    carLibrary.get().invalidate()
                    notifyChildrenChangedSafely(AndroidAutoBrowseLibrary.SPEED_DIAL_ID)
                }
                publishNotification(musicPlayer.state.value, force = true)
                publishWaveWidget(musicPlayer.state.value, force = true)
            }
        }
        scope.launch {
            val savedCarLyrics = withContext(Dispatchers.IO) {
                carPrefs.getBoolean(KEY_CAR_LYRICS, false)
            }
            if (!carLyricsToggled && carLyricsOn != savedCarLyrics) {
                carLyricsOn = savedCarLyrics
                if (isCarMode()) publishSystemState(musicPlayer.state.value)
            }
        }
        scope.launch {
            // The state filter above drops position and quality ticks; the car's lyric line and badge need them.
            while (true) {
                delay(CAR_TICK_MS)
                val state = musicPlayer.state.value
                if (state.isPlaying && isCarMode()) publishSystemState(state)
            }
        }
        carConnection.type.observeForever(carConnectionObserver)
        startDetector()
    }

    override fun onGetSession(controllerInfo: Media3Session.ControllerInfo): MediaLibrarySession? =
        mediaLibrarySession



    /**
     * Stock Android music broadcasts (`com.android.music.metachanged` /
     * `playstatechanged` / `playbackcomplete`, plus the HTC doubles). KWGT,
     * Tasker, Zooper-style widgets and a long tail of headset/Bluetooth
     * helpers still listen for these alongside the modern MediaSession, and
     * several only list an app as a "media player" once they have seen one.
     * One ordered broadcast per track / play-state change; position ticks
     * are intentionally NOT rebroadcast.
     */
    internal fun broadcastLegacyState(state: MusicPlayerState) {
        val track = state.current
        val playing = state.isPlaying
        val signature = "${track?.title}|${track?.artist}|${track?.album}|$playing"
        if (signature == legacyBroadcastSignature) return
        legacyBroadcastSignature = signature
        val title = track?.title.orEmpty()
        val artist = track?.artist.orEmpty()
        val album = track?.album.orEmpty()
        val durationMs = state.durationMs
        val positionMs = state.positionMs
        val currentIndex = state.currentIndex
        if (isServiceDestroyed) return
        val pkg = packageName
        val appCtx = applicationContext
        val expectedGen = serviceGeneration
        runCatching {
            legacyBroadcastExecutor.execute {
                if (isServiceDestroyed || activeServiceGen.get() != expectedGen) return@execute
                val extras = { intent: Intent ->
                    intent
                        .putExtra("track", title)
                        .putExtra("artist", artist)
                        .putExtra("album", album)
                        .putExtra("playing", playing)
                        .putExtra("isPlaying", playing)
                        .putExtra("duration", durationMs)
                        .putExtra("position", positionMs)
                        .putExtra("package", pkg)
                }
                runCatching {
                    if (track != null) {
                        appCtx.sendBroadcast(
                            extras(Intent("com.android.music.metachanged"))
                                .putExtra("id", currentIndex.toLong()),
                        )
                        appCtx.sendBroadcast(extras(Intent("com.htc.music.metachanged")))
                    } else {
                        appCtx.sendBroadcast(Intent("com.android.music.playbackcomplete"))
                    }
                    appCtx.sendBroadcast(extras(Intent("com.android.music.playstatechanged")))
                    appCtx.sendBroadcast(extras(Intent("com.htc.music.playstatechanged")))
                }.onFailure { error ->
                    android.util.Log.w("MusicPlaybackService", "Legacy player broadcast failed", error)
                }
            }
        }
    }

    // No Wi-Fi lock here: ExoPlayer's WAKE_MODE_NETWORK already holds one while
    // it plays or buffers, and a second HIGH_PERF lock only kept the radio hot.
    // The CPU wake lock stays because DirectTrackStream/USB output render on
    // their own AudioTrack threads outside ExoPlayer's wake mode.
    internal fun updateWakeLocks(state: MusicPlayerState) {
        val shouldHold = state.isPlaying || state.isBuffering
        if (shouldHold) {
            wakeLockReleaseJob?.cancel()
            wakeLockReleaseJob = null
            runCatching {
                if (playbackWakeLock?.isHeld == false) {
                    playbackWakeLock?.acquire()
                }
            }
        } else {
            if (wakeLockReleaseJob == null && playbackWakeLock?.isHeld == true) {
                wakeLockReleaseJob = scope.launch {
                    delay(WAKELOCK_RELEASE_GRACE_MS)
                    runCatching {
                        if (playbackWakeLock?.isHeld == true) playbackWakeLock?.release()
                    }
                    wakeLockReleaseJob = null
                }
            }
        }
    }

    internal fun promoteForPlayback(forceForeground: Boolean = false): Boolean {
        if (isPlaybackForeground && !forceForeground) return true
        // Channel creation is one-time and fast; ensuring it here prevents BadNotification
        // if startForeground runs before or after a channel reset.
        createNotificationChannel()
        // Browse-only Android Auto connections stay notification-free. A
        // started playback request promotes the already-bound service here.
        val notification = buildNotification(musicPlayer.state.value, artworkBitmap)
        val promoted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure { firstError ->
            android.util.Log.w("MusicPlaybackService", "Rich startup notification rejected; retrying minimal", firstError)
        }.recoverCatching {
            val minimal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(this, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION") Notification.Builder(this)
            }.setSmallIcon(R.drawable.ic_launcher_logo)
             .setContentTitle(musicPlayer.state.value.current?.title ?: "LastWave")
             .setContentText(musicPlayer.state.value.current?.artist ?: "Music player")
             .setOnlyAlertOnce(true)
             .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    minimal,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                startForeground(NOTIFICATION_ID, minimal)
            }
        }.isSuccess
        isPlaybackForeground = promoted
        if (promoted) {
            markNotificationOwnerActive(notificationOwnerId)
        } else {
            android.util.Log.w("MusicPlaybackService", "Foreground promotion refused by system")
        }
        return promoted
    }


    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Any startForegroundService() call (including Media3 MediaSessionService self-starts,
        // widget/notification actions, voice search, or media buttons — even when Media3
        // internally called stopForeground behind isPlaybackForeground) requires startForeground()
        // within Android's 5s window. Force promotion on start commands; ACTION_STOP demotes below.
        val fromWaveWidget = intent?.getBooleanExtra(
            WaveWidgetActionReceiver.EXTRA_WAVE_WIDGET,
            false,
        ) == true
        val promoted = promoteForPlayback(forceForeground = true)
        if (!promoted && intent?.action == null) return START_NOT_STICKY
        when (intent?.action) {
            Intent.ACTION_MEDIA_BUTTON -> {
                if (fromWaveWidget) handleWaveWidgetMediaButton(intent)
                else super.onStartCommand(intent, flags, startId)
            }
            MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH -> playAndroidAutoSearch(
                intent.getStringExtra(android.app.SearchManager.QUERY).orEmpty(), intent.extras,
            )
            ACTION_PREVIOUS -> {
                musicPlayer.previous()
                demoteIfIdle()
            }
            ACTION_TOGGLE -> {
                musicPlayer.togglePlayPause()
                demoteIfIdle()
            }
            ACTION_NEXT -> {
                musicPlayer.next()
                demoteIfIdle()
            }
            ACTION_LIKE -> {
                toggleNotificationLike()
                demoteIfIdle()
            }
            ACTION_SHUFFLE -> {
                musicPlayer.toggleShuffle()
                demoteIfIdle()
            }
            ACTION_REPEAT, ACTION_TOGGLE_REPEAT -> {
                musicPlayer.cycleRepeatMode()
                demoteIfIdle()
            }
            ACTION_STOP -> {
                musicPlayer.stopAndClear()
                demoteIfIdle()
            }
            else -> super.onStartCommand(intent, flags, startId)
        }
        return START_NOT_STICKY
    }



    override fun onUnbind(intent: Intent?): Boolean {
        autoPlaybackJob?.cancel()
        if (autoBrowserDelegate.isInitialized()) autoBrowser.disconnect()
        return super.onUnbind(intent)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // stopWithTask is false in the Manifest because it cannot express the
        // user's choice: this service deliberately stays a media-playback
        // foreground service whenever a track is loaded (even paused), and a
        // foreground service survives task removal. So the swipe behavior is
        // handled explicitly here.
        val playerState = musicPlayer.state.value
        val activelyPlaying = playerState.isPlaying || playerState.isBuffering
        val shouldStop = musicPlayer.stopPlaybackOnTaskRemoved ||
            playerState.current == null ||
            !activelyPlaying
        if (shouldStop) {
            // clearSession = false keeps the last queue/track restorable on the
            // next launch while still stopping audio, notification, cast and
            // wake/wifi locks immediately.
            musicPlayer.stopAndClear(clearSession = false)
            if (::discordPresenceManager.isInitialized) {
                discordPresenceManager.clearOnRemoval()
            }
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        isServiceDestroyed = true
        carConnection.type.removeObserver(carConnectionObserver)
        // Safety net: if the service is torn down while the singleton player is
        // still producing audio (an OEM stop, a system-initiated service stop
        // or a missed task-removal path), never leave orphaned playback behind.
        if (::discordPresenceManager.isInitialized) {
            discordPresenceManager.clearOnRemoval()
        }
        val playerState = musicPlayer.state.value
        if (playerState.isPlaying || playerState.isBuffering) {
            musicPlayer.stopAndClear(clearSession = false)
        } else {
            musicPlayer.releaseExclusiveUsbOnServiceDestroy()
        }
        wakeLockReleaseJob?.cancel()
        wakeLockReleaseJob = null
        runCatching { if (playbackWakeLock?.isHeld == true) playbackWakeLock?.release() }
        // The service is the last thing standing in a playback-only session, so
        // wake the log writer before teardown without blocking the main thread.
        com.lastwave.app.diagnostics.AppLog.flushAsync()
        autoPlaybackJob?.cancel()
        if (autoBrowserDelegate.isInitialized()) autoBrowser.disconnect()
        detectorJob?.cancel()
        artworkJob?.cancel()
        WaveWidgetUpdater.setPlaybackServiceActive(false)
        if (isPlaybackForeground) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE)
            else @Suppress("DEPRECATION") stopForeground(true)
            isPlaybackForeground = false
        }
        cancelNotificationOrdered()
        val releasedToken = platformSessionToken
        runCatching { mediaLibrarySession?.release() }
        mediaLibrarySession = null
        sessionPlayer = null
        // Let KWGT-style listeners clear their cached track if no newer service replaced us.
        val appCtx = applicationContext
        val expectedGen = serviceGeneration
        runCatching {
            legacyBroadcastExecutor.execute {
                if (activeServiceGen.get() != expectedGen) return@execute
                runCatching { appCtx.sendBroadcast(Intent("com.android.music.playbackcomplete")) }
            }
        }
        platformSessionToken = null
        ownController?.let { controller -> ActiveMediaSessionHolder.clear(controller) }
        ActiveMediaSessionHolder.clearToken(releasedToken)
        scope.cancel()
        super.onDestroy()
    }



    internal companion object {
        private val activeServiceGen = java.util.concurrent.atomic.AtomicLong(0L)
        private val legacyBroadcastExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "LastWave-LegacyBroadcast").apply { isDaemon = true }
        }
        const val WAKELOCK_RELEASE_GRACE_MS = 10_000L
        // Expanded RemoteViews content needs ~117dp (brand + title + artist +
        // album + 44dp controls + margins); 128dp clipped the transport row
        // whenever the album line was visible. 152dp leaves breathing room.
        const val EXPANDED_HEIGHT_DP = 152
        const val CONTENT_STYLE_BROWSABLE_HINT = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT"
        const val CONTENT_STYLE_PLAYABLE_HINT = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT"
        const val CONTENT_STYLE_LIST = 1
        const val MAX_CAR_QUEUE_ITEMS = 100
        const val MAX_CAR_QUEUE_BEFORE_CURRENT = 50
        const val MAX_WAVE_USER_PLAYLISTS = 5
        const val WAVE_SEEK_DISCONTINUITY_MS = 1_500L
        const val CHANNEL_ID = "lastwave_playback_v3"
        const val LEGACY_CHANNEL_ID = "lastwave_playback_v2"
        const val LEGACY_CHANNEL_ID_V1 = "lastwave_playback"
        const val NOTIFICATION_ID = 4102
        const val ACTION_PREVIOUS = "com.lastwave.app.playback.PREVIOUS"
        const val ACTION_TOGGLE = "com.lastwave.app.playback.TOGGLE"
        const val ACTION_NEXT = "com.lastwave.app.playback.NEXT"
        const val ACTION_LIKE = "com.lastwave.app.playback.LIKE"
        const val ACTION_SHUFFLE = "com.lastwave.app.playback.SHUFFLE"
        const val ACTION_REPEAT = "com.lastwave.app.playback.REPEAT"
        const val ACTION_TOGGLE_REPEAT = "com.lastwave.app.playback.TOGGLE_REPEAT"
        const val ACTION_STOP = "com.lastwave.app.playback.STOP"
    }
}

/**
 * Wraps [DataSourceBitmapLoader] so every bitmap handed to Media3's session/legacy
 * broadcast callbacks is unshared and verified non-recycled, preventing
 * `cannot use a recycled source in createBitmap` crashes on repeated metadata updates.
 */
@OptIn(UnstableApi::class)
private class SafeSessionBitmapLoader(context: Context) : BitmapLoader {
    private val delegate = DataSourceBitmapLoader(context.applicationContext)
    private val lock = Any()
    private var lastData: ByteArray? = null
    private var lastUri: android.net.Uri? = null
    private var lastMaster: Bitmap? = null

    override fun supportsMimeType(mimeType: String): Boolean = delegate.supportsMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        synchronized(lock) {
            if (lastData != null && java.util.Arrays.equals(lastData, data)) {
                lastMaster?.let(::copyUnrecycled)?.let { return Futures.immediateFuture(it) }
            }
        }
        return Futures.transform(
            delegate.decodeBitmap(data),
            com.google.common.base.Function<Bitmap?, Bitmap> { decoded ->
                cacheAndDetach(decoded) { master ->
                    lastData = data
                    lastUri = null
                    lastMaster = master
                }
            },
            DIRECT_EXECUTOR,
        )
    }

    override fun loadBitmap(uri: android.net.Uri): ListenableFuture<Bitmap> {
        synchronized(lock) {
            if (lastUri == uri) {
                lastMaster?.let(::copyUnrecycled)?.let { return Futures.immediateFuture(it) }
            }
        }
        return Futures.transform(
            delegate.loadBitmap(uri),
            com.google.common.base.Function<Bitmap?, Bitmap> { decoded ->
                cacheAndDetach(decoded) { master ->
                    lastData = null
                    lastUri = uri
                    lastMaster = master
                }
            },
            DIRECT_EXECUTOR,
        )
    }

    private fun cacheAndDetach(decoded: Bitmap?, storeMaster: (Bitmap) -> Unit): Bitmap {
        if (decoded == null || decoded.isRecycled || decoded.width <= 0 || decoded.height <= 0) {
            throw IllegalStateException("Decoded session bitmap was recycled")
        }
        val isolatedCopy = copyUnrecycled(decoded) ?: return decoded
        synchronized(lock) { storeMaster(decoded) }
        return isolatedCopy
    }

    private fun copyUnrecycled(source: Bitmap): Bitmap? {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
        val config = source.config?.takeUnless {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && it == Bitmap.Config.HARDWARE
        } ?: Bitmap.Config.ARGB_8888
        return runCatching {
            if (!source.isRecycled) source.copy(config, false) else null
        }.getOrNull()
    }

    private companion object {
        val DIRECT_EXECUTOR = java.util.concurrent.Executor { runnable -> runnable.run() }
    }
}
