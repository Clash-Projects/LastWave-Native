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
}
