package com.lastwave.app

import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class MusicAppRecognitionManifestTest {

    private val androidNs = "http://schemas.android.com/apk/res/android"

    private fun parseManifest(relativePath: String): Element {
        val candidates = listOf(File(relativePath), File("..", relativePath))
        val manifestFile = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $relativePath from ${File(".").absolutePath}")
        return DocumentBuilderFactory.newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(manifestFile)
            .documentElement
    }

    private fun Element.androidAttr(name: String): String =
        getAttributeNS(androidNs, name)

    private fun Element.children(tagName: String): List<Element> =
        (0 until childNodes.length)
            .mapNotNull { childNodes.item(it) as? Element }
            .filter { it.tagName == tagName }

    private fun toIntentFilter(element: Element): IntentFilter = IntentFilter().apply {
        element.children("action").forEach { addAction(it.androidAttr("name")) }
        element.children("category").forEach { addCategory(it.androidAttr("name")) }
        element.children("data").forEach { data ->
            val scheme = data.androidAttr("scheme")
            val mimeType = data.androidAttr("mimeType")
            val host = data.androidAttr("host")
            if (scheme.isNotEmpty()) addDataScheme(scheme)
            if (host.isNotEmpty()) addDataAuthority(host, null)
            if (mimeType.isNotEmpty()) addDataType(mimeType)
        }
    }

    private fun matches(filter: IntentFilter, intent: Intent): Boolean {
        val categories = intent.categories
        val score = filter.match(
            intent.action,
            intent.type,
            intent.scheme,
            intent.data,
            categories,
            "MusicAppRecognitionManifestTest",
        )
        return score >= 0
    }

    @Test
    fun appManifest_declaresAudioCategoryAndMediaService() {
        val root = parseManifest("app/src/main/AndroidManifest.xml")
        val application = root.children("application").single()

        assertThat(application.androidAttr("appCategory")).isEqualTo("audio")

        val playbackService = application.children("service")
            .single { it.androidAttr("name") == ".playback.MusicPlaybackService" }
        assertThat(playbackService.androidAttr("exported")).isEqualTo("true")
        assertThat(playbackService.androidAttr("foregroundServiceType")).isEqualTo("mediaPlayback")

        val serviceActions = playbackService.children("intent-filter")
            .flatMap { it.children("action").map { a -> a.androidAttr("name") } }
        assertThat(serviceActions).containsAtLeast(
            "android.media.browse.MediaBrowserService",
            Intent.ACTION_MEDIA_BUTTON,
            "com.vivo.musicwidgetmix.support.service",
        )
    }

    @Test
    fun appManifest_combinesLauncherAndAppMusicOnAliasesOnly() {
        val root = parseManifest("app/src/main/AndroidManifest.xml")
        val application = root.children("application").single()

        val mainShell = application.children("activity")
            .single { it.androidAttr("name") == ".MainShellActivity" }
        val mainShellFilters = mainShell.children("intent-filter").map(::toIntentFilter)

        val appMusicQuery = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addCategory(Intent.CATEGORY_APP_MUSIC)
        }
        val combinedQuery = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            addCategory(Intent.CATEGORY_APP_MUSIC)
        }
        val legacyMusicPlayerQuery = Intent("android.intent.action.MUSIC_PLAYER").apply {
            addCategory(Intent.CATEGORY_DEFAULT)
        }

        // MainShellActivity handles legacy MUSIC_PLAYER and search, not duplicate APP_MUSIC.
        assertThat(mainShellFilters.any { matches(it, appMusicQuery) }).isFalse()
        assertThat(mainShellFilters.count { matches(it, legacyMusicPlayerQuery) }).isEqualTo(1)
        assertThat(
            mainShellFilters.count {
                matches(it, Intent("android.media.action.MEDIA_PLAY_FROM_SEARCH").addCategory(Intent.CATEGORY_DEFAULT))
            },
        ).isEqualTo(1)

        val aliases = application.children("activity-alias")
        val expectedAliases = listOf(
            ".MainActivity",
            ".MainActivityDefault",
            ".MainActivityDesktop",
            ".MainActivityWhite",
            ".MainActivityBlack",
        )
        assertThat(aliases.map { it.androidAttr("name") }).containsAtLeastElementsIn(expectedAliases)

        // Exactly one alias is enabled by default so discovery never duplicates LastWave.
        val enabledAliases = aliases.filter { it.androidAttr("enabled") != "false" }
        assertThat(enabledAliases.map { it.androidAttr("name") }).containsExactly(".MainActivity")

        // Every launcher alias carries MAIN + DEFAULT + LAUNCHER + APP_MUSIC in the same filter.
        aliases.forEach { alias ->
            assertThat(alias.androidAttr("exported")).isEqualTo("true")
            val filters = alias.children("intent-filter").map(::toIntentFilter)
            assertThat(filters.count { matches(it, appMusicQuery) }).isEqualTo(1)
            assertThat(filters.count { matches(it, combinedQuery) }).isEqualTo(1)
            assertThat(
                filters.count {
                    matches(it, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
                },
            ).isEqualTo(1)
        }
    }

    @Test
    fun appManifest_localAudioFilterMatchesSchemelessContentAndFileOnly() {
        val root = parseManifest("app/src/main/AndroidManifest.xml")
        val mainShell = root.children("application").single()
            .children("activity")
            .single { it.androidAttr("name") == ".MainShellActivity" }
        val filters = mainShell.children("intent-filter").map(::toIntentFilter)

        val schemelessAudio = Intent(Intent.ACTION_VIEW).setType("audio/*")
        val contentMp3 = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse("content://media/external/audio/media/42"), "audio/mpeg")
        val fileFlac = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse("file:///sdcard/Music/song.flac"), "audio/flac")
        val httpsMp3 = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse("https://example.com/song.mp3"), "audio/mpeg")

        assertThat(filters.count { matches(it, schemelessAudio) }).isEqualTo(1)
        assertThat(filters.count { matches(it, contentMp3) }).isEqualTo(1)
        assertThat(filters.count { matches(it, fileFlac) }).isEqualTo(1)
        assertThat(filters.any { matches(it, httpsMp3) }).isFalse()
    }

    @Test
    fun tvManifest_avoidsDuplicateAppMusicAndSupportsMusicPlayerAndSchemelessAudio() {
        val root = parseManifest("tv/main/AndroidManifest.xml")
        val tvActivity = root.children("application").single()
            .children("activity")
            .single { it.androidAttr("name") == "com.lastwave.app.tv.TvActivity" }
        val filters = tvActivity.children("intent-filter").map(::toIntentFilter)

        val appMusicQuery = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addCategory(Intent.CATEGORY_APP_MUSIC)
        }
        val legacyMusicPlayerQuery = Intent("android.intent.action.MUSIC_PLAYER").apply {
            addCategory(Intent.CATEGORY_DEFAULT)
        }

        // .MainActivity alias is inherited on TV and targets TvActivity, so avoid duplicating APP_MUSIC.
        assertThat(filters.any { matches(it, appMusicQuery) }).isFalse()
        assertThat(filters.count { matches(it, legacyMusicPlayerQuery) }).isEqualTo(1)
        assertThat(filters.any { matches(it, Intent(Intent.ACTION_VIEW).setType("audio/*")) }).isTrue()
        assertThat(
            filters.any {
                matches(
                    it,
                    Intent(Intent.ACTION_VIEW)
                        .setDataAndType(Uri.parse("https://example.com/song.mp3"), "audio/mpeg"),
                )
            },
        ).isFalse()
    }
}
