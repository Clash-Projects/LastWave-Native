package com.lastwave.app.playback.auto

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.RatingCompat
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.media.MediaBrowserServiceCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.lastwave.app.data.local.db.AppDatabase
import com.lastwave.app.data.local.db.DownloadedTrackEntity
import com.lastwave.app.di.DatabaseModule
import com.lastwave.app.playback.AndroidAutoMediaLibrary
import com.lastwave.app.playback.MusicPlaybackService
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Real installed service and singleton player; no network, accounts or checked-in media. */
@RunWith(AndroidJUnit4::class)
@LargeTest
class AndroidAutoServiceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val browsers = mutableListOf<MediaBrowserCompat>()
    private var database: AppDatabase? = null
    private val fixtureIds = mutableListOf<Long>()
    private val fixtureFiles = mutableListOf<File>()
    private var controller: MediaControllerCompat? = null
    private var originalVolume: Int? = null

    @After
    fun cleanUp() {
        controller?.transportControls?.pause()
        instrumentation.runOnMainSync { browsers.forEach { it.disconnect() } }
        runBlocking { fixtureIds.forEach { database?.downloadedTrackDao()?.deleteById(it) } }
        database?.close()
        fixtureFiles.forEach { it.delete() }
        originalVolume?.let { volume ->
            context.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0)
        }
    }

    @Test
    fun installedAppDeclaresTheExistingMediaServiceAndShallowAutoTabs() {
        val component = ComponentName(context, MusicPlaybackService::class.java)
        @Suppress("DEPRECATION")
        val services = context.packageManager.queryIntentServices(
            Intent(MediaBrowserServiceCompat.SERVICE_INTERFACE).setPackage(context.packageName), 0,
        )
        assertTrue("The one playback service must be discoverable", services.any {
            ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) == component
        })
        @Suppress("DEPRECATION")
        val service = context.packageManager.getServiceInfo(component, 0)
        assertTrue(service.exported)
        assertTrue(service.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK != 0)
        @Suppress("DEPRECATION")
        val application = context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
        val descriptor = application.metaData.getInt("com.google.android.gms.car.application")
        assertTrue("Android Auto must find its media descriptor", descriptor != 0)
        context.resources.getXml(descriptor).use { xml ->
            var mediaDeclared = false
            while (xml.eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (xml.eventType == org.xmlpull.v1.XmlPullParser.START_TAG && xml.name == "uses" &&
                    xml.getAttributeValue(null, "name") == "media") mediaDeclared = true
                xml.next()
            }
            assertTrue(mediaDeclared)
        }

        val browser = connect()
        assertEquals("auto:root", browser.root)
        assertTrue(browser.extras?.getBoolean("android.media.browse.SEARCH_SUPPORTED") == true)
        val tabs = children(browser, browser.root)
        assertEquals(listOf("auto:home", "auto:library", "auto:history"), tabs.map { it.mediaId }.take(3))
        assertTrue(tabs.size <= 4)
        assertTrue(tabs.all { it.isBrowsable && !it.description.title.isNullOrBlank() })
        // Google's media screen looks icons up by name and crashes on a numeric address.
        (tabs + children(browser, "auto:library")).mapNotNull { it.description.iconUri }
            .filter { it.scheme == "android.resource" }.also { assertTrue(it.isNotEmpty()) }
            .forEach { uri ->
                val (type, name) = uri.pathSegments
                @Suppress("DiscouragedApi")
                assertTrue("No icon at $uri", context.resources.getIdentifier(name, type, uri.authority) != 0)
            }
        assertTrue(children(browser, "auto:unknown").isEmpty())
        assertTrue(children(browser, browser.root, page = Int.MAX_VALUE).isEmpty())
    }

    @Test
    fun recentAndOrdinaryClientsKeepTheirOwnRoots() {
        val recent = connect(autoHints().apply { putBoolean(MediaBrowserServiceCompat.BrowserRoot.EXTRA_RECENT, true) })
        assertEquals("auto:recent", recent.root)
        children(recent, recent.root)
        val ordinary = connect(Bundle())
        assertEquals(AndroidAutoMediaLibrary.ROOT_ID, ordinary.root)
    }

    @Test
    fun offlinePlaybackQueueAndControllerStateSurviveReconnect() {
        seedOfflineAudio()
        val browser = connect()
        val rows = children(browser, "auto:downloads")
        assertEquals(listOf("auto:play:auto:downloads", "auto:shuffle:auto:downloads"), rows.take(2).map { it.mediaId })
        assertEquals(4, rows.size)
        val paged = (0..3).map { children(browser, "auto:downloads", page = it, size = 1).single() }
        assertEquals(rows.map { it.mediaId }, paged.map { it.mediaId })
        assertTrue(children(browser, "auto:downloads", page = 4, size = 1).isEmpty())
        val first = rows[2]
        assertNotEquals(first.mediaId, rows[3].mediaId)
        val controls = controllerFor(browser).transportControls
        controls.playFromMediaId(requireNotNull(first.mediaId), null)
        awaitState("Offline track did not start") {
            controller?.playbackState?.state == PlaybackStateCompat.STATE_PLAYING &&
                controller?.metadata?.getString(MediaMetadataCompat.METADATA_KEY_TITLE) == first.description.title.toString()
        }
        awaitState("The queue was not exposed") { controller?.queue?.size == 2 }
        val queue = requireNotNull(controller?.queue)
        assertTrue(queue.any { it.queueId == controller?.playbackState?.activeQueueItemId })
        assertTrue(requireNotNull(controller?.metadata).getLong(MediaMetadataCompat.METADATA_KEY_DURATION) > 0)
        assertTrue(requireNotNull(controller?.playbackState).actions and PlaybackStateCompat.ACTION_SKIP_TO_QUEUE_ITEM != 0L)

        val custom = requireNotNull(controller?.playbackState).customActions
        assertTrue("The car screen has one row of five for custom controls", custom.size <= 5)
        assertTrue(custom.all { it.icon != 0 && it.name.isNotBlank() })
        assertTrue(custom.any { it.action == "com.lastwave.app.playback.LIKE" })
        controls.setRating(RatingCompat.newHeartRating(true))
        awaitState("The shared favourite state did not update") {
            controller?.metadata?.getRating(MediaMetadataCompat.METADATA_KEY_RATING)?.hasHeart() == true
        }
        controls.sendCustomAction("com.lastwave.app.playback.LIKE", null)
        awaitState("The favourite custom action did not update the shared state") {
            controller?.metadata?.getRating(MediaMetadataCompat.METADATA_KEY_RATING)?.hasHeart() == false
        }

        controls.pause()
        awaitState("Pause did not reach the player") { controller?.playbackState?.state == PlaybackStateCompat.STATE_PAUSED }
        controls.seekTo(5_000)
        awaitState("Seek did not reach the player") { (controller?.playbackState?.position ?: -1) in 4_500L..5_500L }
        controls.setShuffleMode(PlaybackStateCompat.SHUFFLE_MODE_ALL)
        controls.setRepeatMode(PlaybackStateCompat.REPEAT_MODE_ALL)
        awaitState("Shuffle and repeat did not synchronize") {
            controller?.shuffleMode == PlaybackStateCompat.SHUFFLE_MODE_ALL &&
                controller?.repeatMode == PlaybackStateCompat.REPEAT_MODE_ALL
        }
        controls.setShuffleMode(PlaybackStateCompat.SHUFFLE_MODE_NONE)
        awaitState("Shuffle did not switch off") { controller?.shuffleMode == PlaybackStateCompat.SHUFFLE_MODE_NONE }
        controls.skipToQueueItem(queue[1].queueId)
        awaitState("Queue selection did not reach the player") {
            controller?.metadata?.getString(MediaMetadataCompat.METADATA_KEY_TITLE) == queue[1].description.title.toString()
        }
        // Still paused from before until the picked song starts.
        awaitState("The picked song did not start") { controller?.playbackState?.state == PlaybackStateCompat.STATE_PLAYING }
        controls.pause()
        awaitState("Second track did not pause") { controller?.playbackState?.state == PlaybackStateCompat.STATE_PAUSED }
        val token = browser.sessionToken
        val active = controller?.playbackState?.activeQueueItemId
        instrumentation.runOnMainSync { browser.disconnect() }
        val reconnected = connect()
        assertEquals("Reconnect must reuse the existing session", token, reconnected.sessionToken)
        val resumedController = controllerFor(reconnected)
        assertEquals(2, resumedController.queue?.size)
        assertEquals(active, resumedController.playbackState?.activeQueueItemId)
        assertEquals(PlaybackStateCompat.REPEAT_MODE_ALL, resumedController.repeatMode)
        assertEquals(PlaybackStateCompat.STATE_PAUSED, resumedController.playbackState?.state)
        resumedController.transportControls.playFromSearch("", null)
        awaitState("Playback did not resume after reconnect") { controller?.playbackState?.state == PlaybackStateCompat.STATE_PLAYING }
        resumedController.transportControls.pause()
        awaitState("Playback did not pause after reconnect") { controller?.playbackState?.state == PlaybackStateCompat.STATE_PAUSED }
    }

    private fun controllerFor(browser: MediaBrowserCompat): MediaControllerCompat {
        lateinit var result: MediaControllerCompat
        instrumentation.runOnMainSync { result = MediaControllerCompat(context, browser.sessionToken) }
        controller = result
        return result
    }

    private fun awaitState(message: String, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 20_000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (predicate()) return
            SystemClock.sleep(50)
        }
        assertTrue("$message; state=${controller?.playbackState}", predicate())
    }

    private fun seedOfflineAudio() {
        val audio = context.getSystemService(AudioManager::class.java)
        originalVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) / 2).coerceAtLeast(1), 0)
        val db = DatabaseModule.provideAppDatabase(context).also { database = it }
        runBlocking {
            repeat(2) { index ->
                val file = File.createTempFile("auto-ci-$index-", ".wav", context.filesDir)
                fixtureFiles += file
                writePcmWave(file)
                fixtureIds += db.downloadedTrackDao().insert(DownloadedTrackEntity(
                    trackKey = "auto-ci-${file.name}",
                    title = "Auto offline fixture $index",
                    artist = "LastWave emulator test",
                    album = "Android Auto checks",
                    filePath = file.absolutePath,
                    durationMs = 120_000,
                    fileSizeBytes = file.length(),
                    downloadedAtMillis = 1_000L + index,
                ))
            }
        }
    }

    private fun writePcmWave(file: File) {
        val sampleRate = 22_050
        val dataBytes = sampleRate * 2 * 120
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray(Charsets.US_ASCII)).putInt(36 + dataBytes)
            .put("WAVEfmt ".toByteArray(Charsets.US_ASCII)).putInt(16)
            .putShort(1.toShort()).putShort(1.toShort()).putInt(sampleRate).putInt(sampleRate * 2)
            .putShort(2.toShort()).putShort(16.toShort())
            .put("data".toByteArray(Charsets.US_ASCII)).putInt(dataBytes).array()
        file.outputStream().use { output ->
            output.write(header)
            val silence = ByteArray(4096)
            var remaining = dataBytes
            while (remaining > 0) {
                val count = minOf(remaining, silence.size)
                output.write(silence, 0, count)
                remaining -= count
            }
        }
    }

    private fun autoHints() = Bundle().apply {
        putBoolean("android.media.browse.CONTENT_STYLE_SUPPORTED", true)
    }

    private fun connect(hints: Bundle = autoHints()): MediaBrowserCompat {
        val ready = CountDownLatch(1)
        val failure = AtomicReference<String?>()
        lateinit var browser: MediaBrowserCompat
        instrumentation.runOnMainSync {
            browser = MediaBrowserCompat(context, ComponentName(context, MusicPlaybackService::class.java),
                object : MediaBrowserCompat.ConnectionCallback() {
                    override fun onConnected() { ready.countDown() }
                    override fun onConnectionFailed() { failure.set("Connection failed"); ready.countDown() }
                    override fun onConnectionSuspended() { failure.set("Connection suspended"); ready.countDown() }
                }, hints,
            )
            browsers += browser
            browser.connect()
        }
        assertTrue("MediaBrowser connection timed out", ready.await(20, TimeUnit.SECONDS))
        assertNull(failure.get())
        assertTrue(browser.isConnected)
        return browser
    }

    private fun children(browser: MediaBrowserCompat, parent: String, page: Int = 0, size: Int = 50): List<MediaBrowserCompat.MediaItem> {
        val ready = CountDownLatch(1)
        val result = AtomicReference<List<MediaBrowserCompat.MediaItem>>()
        val options = Bundle().apply {
            putInt(MediaBrowserCompat.EXTRA_PAGE, page)
            putInt(MediaBrowserCompat.EXTRA_PAGE_SIZE, size)
        }
        val callback = object : MediaBrowserCompat.SubscriptionCallback() {
            override fun onChildrenLoaded(parentId: String, children: MutableList<MediaBrowserCompat.MediaItem>, options: Bundle) {
                result.set(children.toList())
                ready.countDown()
            }
            override fun onError(parentId: String, options: Bundle) { ready.countDown() }
        }
        instrumentation.runOnMainSync { browser.subscribe(parent, options, callback) }
        assertTrue("Browse timed out for $parent", ready.await(20, TimeUnit.SECONDS))
        instrumentation.runOnMainSync { browser.unsubscribe(parent, callback) }
        return requireNotNull(result.get()) { "Browse failed for $parent" }
    }
}
