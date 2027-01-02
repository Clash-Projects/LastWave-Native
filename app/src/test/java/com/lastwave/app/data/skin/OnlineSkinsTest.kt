package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class OnlineSkinsTest {
    private val zip = "not really a zip, but bytes all the same".toByteArray()
    private val sha = MessageDigest.getInstance("SHA-256").digest(zip).joinToString("") { "%02x".format(it) }

    private fun entry(
        id: String = "night-drive",
        download: String = "https://github.com/someone/skins/releases/download/v1/night-drive.zip",
        sha256: String = sha,
        size: Long = zip.size.toLong(),
        extra: String = "",
    ) = """{ "id": "$id", "name": "Night Drive", "author": "someone", "version": "1.2", "description": "Dark",
        "preview": "https://raw.githubusercontent.com/someone/skins/main/night.png",
        "download": "$download", "sha256": "$sha256", "size": $size $extra }"""

    @Test fun readsAGoodEntry() {
        val skin = OnlineSkins.parse("[${entry(extra = ", \"format\": 2")}]").single()
        assertThat(skin.id).isEqualTo("night-drive")
        assertThat(skin.version).isEqualTo("1.2")
        assertThat(skin.size).isEqualTo(zip.size.toLong())
        assertThat(skin.format).isEqualTo(2)
        assertThat(skin.preview.toString()).isEqualTo("https://raw.githubusercontent.com/someone/skins/main/night.png")
    }

    @Test fun keepsOnlyOlderVersionsItCanInstall() {
        fun past(version: String, download: String = "https://github.com/someone/skins/releases/download/v1/$version.zip", format: Int = 1) =
            """{ "version": "$version", "download": "$download", "sha256": "$sha", "size": 7, "format": $format }"""
        val versions = listOf(past("1.2"), past("1.1"), past("1.1"), past("1.0", "https://example.com/x.zip"), past("0.9", format = 99), past("0.8"))
        val skin = OnlineSkins.parse("[${entry(extra = ", \"versions\": $versions")}]").single()
        assertThat(skin.older.map { it.version }).containsExactly("1.1", "0.8").inOrder()
        val old = skin.at(skin.older.last())
        assertThat(old.id).isEqualTo(skin.id)
        assertThat(old.version).isEqualTo("0.8")
        assertThat(old.size).isEqualTo(7)
        assertThat(old.download.encodedPath).endsWith("0.8.zip")
    }

    @Test fun dropsEntriesItCannotTrust() {
        val bad = listOf(
            entry(id = "Night Drive"),
            entry(id = "a", download = "http://github.com/x.zip"),
            entry(id = "b", download = "https://example.com/x.zip"),
            entry(id = "c", sha256 = "abc"),
            entry(id = "d", size = 0),
            entry(id = "e", size = 64L * 1024 * 1024),
            """{ "id": "f" }""",
            "\"text\"",
        )
        assertThat(OnlineSkins.parse(bad.joinToString(",", "[", "]"))).isEmpty()
        assertThat(OnlineSkins.parse("[${entry()}, ${entry()}]")).hasSize(1)
        assertThat(OnlineSkins.parse("[]")).isEmpty()
        assertThrows(IOException::class.java) { OnlineSkins.parse("""{ "skins": [] }""") }
        assertThrows(IOException::class.java) { OnlineSkins.parse("<html>") }
    }

    @Test fun onlyGitHubOverHttps() {
        fun allowed(url: String) = OnlineSkins.isAllowed(url.toHttpUrl())
        assertThat(allowed("https://raw.githubusercontent.com/a/b/main/x.zip")).isTrue()
        assertThat(allowed("https://release-assets.githubusercontent.com/x")).isTrue()
        assertThat(allowed("https://objects.githubusercontent.com/x")).isTrue()
        assertThat(allowed("http://github.com/x")).isFalse()
        assertThat(allowed("https://github.com:8443/x")).isFalse()
        assertThat(allowed("https://user:pw@github.com/x")).isFalse()
        assertThat(allowed("https://github.com.evil.example/x")).isFalse()
        assertThat(allowed("https://gist.github.com/x")).isFalse()
    }

    /** A fake network: [routes] answers by URL, everything asked is recorded. */
    private class Net(val routes: (Request) -> Response) {
        val asked = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            asked += chain.request().url.toString()
            routes(chain.request())
        }.build()
    }

    private fun respond(request: Request, code: Int, body: ByteArray = ByteArray(0), location: String? = null) = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(code).message("x")
        .apply { location?.let { header("Location", it) } }
        .body(body.toResponseBody())
        .build()

    private fun skin() = OnlineSkins.parse("[${entry()}]").single()

    @Test fun followsRedirectsWithinGitHub() = runBlocking {
        val net = Net { r ->
            if (r.url.host == "github.com") respond(r, 302, location = "https://release-assets.githubusercontent.com/blob")
            else respond(r, 200, zip)
        }
        val target = File.createTempFile("skin", ".zip")
        try {
            OnlineSkins(net.client).download(skin(), target)
            assertThat(target.readBytes()).isEqualTo(zip)
            assertThat(net.asked).hasSize(2)
        } finally {
            target.delete()
        }
    }

    @Test fun neverFollowsARedirectOffGitHub() = runBlocking {
        val net = Net { r ->
            if (r.url.host == "github.com") respond(r, 302, location = "https://evil.example/x.zip") else respond(r, 200, zip)
        }
        val target = File.createTempFile("skin", ".zip")
        try {
            val error = runCatching { OnlineSkins(net.client).download(skin(), target) }.exceptionOrNull()
            assertThat(error).isInstanceOf(IOException::class.java)
            assertThat(net.asked.none { "evil" in it }).isTrue()
        } finally {
            target.delete()
        }
    }

    @Test fun refusesAFileThatIsNotTheListedOne() = runBlocking {
        val tampered = zip.copyOf().also { it[0] = 'N'.code.toByte() }
        val longer = zip + 'x'.code.toByte()
        for (body in listOf(tampered, longer)) {
            val target = File.createTempFile("skin", ".zip")
            try {
                val error = runCatching { OnlineSkins(Net { respond(it, 200, body) }.client).download(skin(), target) }.exceptionOrNull()
                assertThat(error).isInstanceOf(SkinParser.InvalidSkin::class.java)
            } finally {
                target.delete()
            }
        }
    }

    @Test fun readsPicturesAndDropsThoseFromElsewhere() {
        val skin = OnlineSkins.parse("""[${entry(extra = """, "logo": "https://raw.githubusercontent.com/a/b/HEAD/logo.png",
            "images": ["https://raw.githubusercontent.com/a/b/HEAD/1.png", "https://example.com/2.png", 3]""")}]""").single()
        assertThat(skin.logo!!.encodedPath).endsWith("logo.png")
        assertThat(skin.images.map { it.pathSegments.last() }).containsExactly("1.png")
    }

    @Test fun packsOneFolderOfARepo() = runBlocking {
        val repo = ByteArrayOutputStream().also { bytes ->
            ZipOutputStream(bytes).use { zip ->
                for (name in listOf("skins-abc/README.md", "skins-abc/night/skin.json", "skins-abc/night/img/a.png", "skins-abc/night-2/skin.json")) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(name.toByteArray())
                }
            }
        }.toByteArray()
        val net = Net { respond(it, 200, repo) }
        val target = File.createTempFile("skin", ".zip")
        try {
            OnlineSkins(net.client).fetchFolder(GithubLink.parse("https://github.com/someone/skins/tree/main/night")!!, "skin.json", target)
            assertThat(net.asked.single()).isEqualTo("https://codeload.github.com/someone/skins/zip/main")
            ZipFile(target).use { zip -> assertThat(zip.entries().toList().map { it.name }).containsExactly("skin.json", "img/a.png") }
            val missing = runCatching { OnlineSkins(net.client).fetchFolder(GithubLink.parse("someone/skins")!!, "skin.json", target) }
            assertThat(missing.exceptionOrNull()).isInstanceOf(SkinParser.InvalidSkin::class.java)
        } finally {
            target.delete()
        }
    }

    // An entry exactly as the plugins repository's CI writes it, extra keys included.
    @Test fun readsThePluginRepositorysEntries() {
        val text = """[{"id": "sample-lissajous", "name": "Lissajous", "author": "LastWave", "version": "1.0", "description": "A looping curve whose shape is picked by each song and swells with the beat, drawn by the skin's own code", "download": "https://github.com/Clash-Projects/LastWaveNative-Plugins/releases/download/lwp/sample-lissajous-1.0-d66529c4142e.lwp", "sha256": "d66529c4142ee4c9c3e4516be7ed20bd9988b417599c58765d2a574a37a56c6f", "size": 2422, "format": 1, "code": true}]"""
        val skin = OnlineSkins.parse(text).single()
        assertThat(skin.id).isEqualTo("sample-lissajous")
        assertThat(skin.download.encodedPath).endsWith(".lwp")
    }

    @Test fun sumsAndRanksSkinsByReleaseDownloadsAndSplitsNewSection() {
        val base = "https://github.com/Clash-Projects/LastWaveNative-Plugins/releases/download/lwp"
        val skins = OnlineSkins.parse(
            """[${entry(id = "dusk", download = "$base/dusk-1.0-aaaa.lwp")},
                ${entry(id = "pixel", download = "$base/pixel-1.0-bbbb.lwp")},
                ${entry(id = "pixel-night", download = "$base/pixel-night-1.0-cccc.lwp")},
                ${entry(id = "brand-new", download = "$base/brand-new-1.0-eeee.lwp")},
                ${entry(id = "uncounted", download = "$base/uncounted-1.0-dddd.lwp")}]""",
        )
        val dayMs = 24L * 60L * 60L * 1_000L
        val nowMs = OnlineSkins.parseGithubTime("2026-12-30T12:00:00Z")!!
        val stats = mapOf(
            (OnlineSkins.OWN to "lwp") to mapOf(
                "dusk-1.0-aaaa.lwp" to ReleaseAssetStats(5L, nowMs - 10 * dayMs),
                // Old first publish, newer patch: must not be re-promoted as New.
                "pixel-0.9-0000.lwp" to ReleaseAssetStats(10L, nowMs - 20 * dayMs),
                "pixel-1.0-bbbb.lwp" to ReleaseAssetStats(2L, nowMs - 1 * dayMs),
                "pixel-night-1.0-cccc.lwp" to ReleaseAssetStats(40L, nowMs - 12 * dayMs),
                "brand-new-1.0-eeee.lwp" to ReleaseAssetStats(1L, nowMs - 1 * dayMs),
            ),
        )
        val ranked = OnlineSkins.applyReleaseStats(skins, stats)
        assertThat(ranked.map { it.id to it.downloads }).containsExactly(
            "pixel-night" to 40L,
            "pixel" to 12L,
            "dusk" to 5L,
            "brand-new" to 1L,
            "uncounted" to null,
        ).inOrder()
        val (newSkins, popular) = OnlineSkins.splitNewAndPopular(ranked, nowMs)
        assertThat(newSkins.map { it.id }).containsExactly("brand-new")
        assertThat(popular.map { it.id }).containsExactly("pixel-night", "pixel", "dusk", "uncounted").inOrder()
        val (noNew, allPopular) = OnlineSkins.splitNewAndPopular(ranked, nowMs + 30 * dayMs)
        assertThat(noNew).isEmpty()
        assertThat(allPopular).isEqualTo(ranked)
        assertThat(OnlineSkins.applyReleaseStats(skins, emptyMap())).isEqualTo(skins)
    }

    @Test fun releaseAssetStatsParsesAssetsAndIgnoresHttpErrors() = runBlocking {
        val okJson = """{"assets":[{"name":"a-1.0-1111.lwp","download_count":17,"created_at":"2026-12-29T16:45:52Z"},{"name":"b-1.0-2222.lwp","download_count":4}]}"""
        val ok = OnlineSkins(Net { respond(it, 200, okJson.toByteArray()) }.client)
            .releaseAssetStats(OnlineSkins.OWN, "lwp")
        assertThat(ok["a-1.0-1111.lwp"]).isEqualTo(ReleaseAssetStats(17L, OnlineSkins.parseGithubTime("2026-12-29T16:45:52Z")))
        assertThat(ok["b-1.0-2222.lwp"]).isEqualTo(ReleaseAssetStats(4L, null))

        val limited = OnlineSkins(Net { respond(it, 403) }.client)
            .releaseAssetStats(OnlineSkins.OWN, "lwp")
        assertThat(limited).isEmpty()
    }

    @Test fun combinesStatsAcrossTagsAndUsesDownloadRepository() {
        val catalogRepo = GithubRepo("alice", "catalog")
        val themeRepo = GithubRepo("bob", "themes")
        val archiveRepo = GithubRepo("carol", "archive")
        val dayMs = 24L * 60L * 60L * 1_000L
        val nowMs = OnlineSkins.parseGithubTime("2026-12-30T12:00:00Z")!!
        val v2Url = "https://github.com/bob/themes/releases/download/v2/aurora-2.0.lwp"
        val v1Url = "https://github.com/carol/archive/releases/download/v1/aurora-1.0.lwp"
        val oldJson = """[{"version":"1.0","download":"$v1Url","sha256":"$sha","size":${zip.size},"format":1}]"""
        val skin = OnlineSkins.parse(
            """[${entry(id = "aurora", download = v2Url, extra = """, "versions": $oldJson""")}]""",
            repo = catalogRepo,
        ).single()

        assertThat(OnlineSkins.releaseRef(skin.download)).isEqualTo(themeRepo to "v2")
        assertThat(OnlineSkins.releaseRef(skin.older.single().download)).isEqualTo(archiveRepo to "v1")
        assertThat(OnlineSkins.releaseTag(skin.download)).isEqualTo("v2")

        val stats = mapOf(
            // Wrong repo (catalogRepo) must be ignored.
            (catalogRepo to "v2") to mapOf("aurora-2.0.lwp" to ReleaseAssetStats(999L, nowMs)),
            (themeRepo to "v2") to mapOf("aurora-2.0.lwp" to ReleaseAssetStats(2L, nowMs - 1 * dayMs)),
            (archiveRepo to "v1") to mapOf(
                "aurora-1.0.lwp" to ReleaseAssetStats(10L, nowMs - 20 * dayMs),
                "aurora-0.9.lwp" to ReleaseAssetStats(3L, nowMs - 25 * dayMs),
            ),
        )
        val ranked = OnlineSkins.applyReleaseStats(listOf(skin), stats).single()
        assertThat(ranked.repo).isEqualTo(catalogRepo)
        assertThat(ranked.downloads).isEqualTo(15L)
        assertThat(ranked.firstPublishedAtMs).isEqualTo(nowMs - 25 * dayMs)
        val (newSkins, popular) = OnlineSkins.splitNewAndPopular(listOf(ranked), nowMs)
        assertThat(newSkins).isEmpty()
        assertThat(popular).containsExactly(ranked)
    }
}
