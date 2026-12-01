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
        assertEquals(listOf("auto:recent", "auto:library", "auto:speed-dial", "auto:podcasts"), tabs.map { it.mediaId })
        assertTrue(tabs.all { it.isBrowsable && !it.description.title.isNullOrBlank() &&
            !it.description.subtitle.isNullOrBlank() && it.description.iconUri != null })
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
