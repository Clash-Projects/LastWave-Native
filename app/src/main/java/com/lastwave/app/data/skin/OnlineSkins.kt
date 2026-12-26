package com.lastwave.app.data.skin

import com.lastwave.app.data.update.AppUpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.CacheControl
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject

/** One skin, or one sound module, of the online lists. All its addresses already passed [OnlineSkins.isAllowed]. */
data class OnlineSkin(
    val id: String,
    val name: String,
    val author: String?,
    val version: String,
    val description: String?,
    val preview: HttpUrl?,
    val download: HttpUrl,
    val sha256: String,
    val size: Long,
    /** The skin format it needs; above [SkinParser.FORMAT] this LastWave can't read it. */
    val format: Int,
    /** Earlier versions that can still be downloaded, newest first; all readable by this LastWave. */
    val older: List<OnlineSkinVersion> = emptyList(),
    val logo: HttpUrl? = null,
    /** Pictures to look at before getting it. */
    val images: List<HttpUrl> = emptyList(),
    /** The repo whose list it is in. */
    val repo: GithubRepo = OnlineSkins.OWN,
) {
    /** This skin as it was at [past]. */
    fun at(past: OnlineSkinVersion) =
        copy(version = past.version, download = past.download, sha256 = past.sha256, size = past.size, format = past.format, older = emptyList())
}

data class OnlineSkinVersion(val version: String, val download: HttpUrl, val sha256: String, val size: Long, val format: Int)

/** Reads lists of skins and sound modules and downloads from them, talking to GitHub only. */
class OnlineSkins @Inject constructor(http: OkHttpClient) {

    // Redirects are followed in [open], so every hop is checked before it is contacted.
    private val http = http.newBuilder().followRedirects(false).followSslRedirects(false).build()

    /** [saved] reads the copy of the last time and never asks the network. */
    suspend fun list(kind: PluginKind, repo: GithubRepo = OWN, saved: Boolean = false): List<OnlineSkin> {
        val cache = if (saved) CacheControl.FORCE_CACHE else CacheControl.FORCE_NETWORK
        return parse(bytes(repo.raw(GithubLink.HEAD, listOf(kind.list)), MAX_INDEX_BYTES, cache).decodeToString(), repo)
    }

    /** From the last time when there is no network. */
    suspend fun picture(url: HttpUrl): ByteArray = try {
        bytes(url, MAX_PICTURE_BYTES)
    } catch (e: IOException) {
        try {
            bytes(url, MAX_PICTURE_BYTES, CacheControl.FORCE_CACHE)
        } catch (_: IOException) {
            throw e
        }
    }

    /** The `.lwp` files of the release [tag], or of the newest one. Empty when there is none, or GitHub won't say now. */
    suspend fun releaseFiles(repo: GithubRepo, tag: String?): List<HttpUrl> {
        val url = "https://api.github.com/repos".toHttpUrl().newBuilder().addPathSegment(repo.owner).addPathSegment(repo.name).addPathSegment("releases")
            .apply { if (tag == null) addPathSegment("latest") else addPathSegment("tags").addPathSegment(tag) }.build()
        val text = try {
            bytes(url, MAX_INDEX_BYTES).decodeToString()
        } catch (_: HttpStatus) {
            return emptyList()
        }
        val assets = (runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject)?.get("assets") as? JsonArray
        return assets.orEmpty().mapNotNull { (it as? JsonObject)?.let { asset -> url(asset, "browser_download_url") } }
            .filter { it.pathSegments.last().endsWith(".lwp", ignoreCase = true) }.take(MAX_ENTRIES)
    }

    /** A file nobody listed, so there is no hash to hold it to; what is inside is checked on import. */
    suspend fun fetch(url: HttpUrl, target: File) = runInterruptible(Dispatchers.IO) {
        open(url, CacheControl.Builder().noStore().build()).use { response ->
            target.outputStream().use { copy(response.body!!.byteStream(), it, MAX_DOWNLOAD_BYTES) }
        }
        Unit
    }

    /** Packs one folder of a repo into [target], as if its author had: [manifest] ends up at the root. */
    suspend fun fetchFolder(link: GithubLink, manifest: String, target: File) = runInterruptible(Dispatchers.IO) {
        val url = "https://codeload.github.com".toHttpUrl().newBuilder().addPathSegment(link.repo.owner).addPathSegment(link.repo.name)
            .addPathSegment("zip").addPathSegment(link.ref).build()
        val folder = link.path.joinToString("") { "$it/" }
        var found = false
        var left = MAX_FOLDER_BYTES
        open(url, CacheControl.Builder().noStore().build()).use { response ->
            ZipInputStream(response.body!!.byteStream().buffered()).use { zip ->
                ZipOutputStream(target.outputStream().buffered()).use { out ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        // GitHub puts everything in one folder named after the repo.
                        val path = entry.name.substringAfter('/', "")
                        if (entry.isDirectory || !path.startsWith(folder)) continue
                        val name = path.removePrefix(folder)
                        if (name.startsWith(".")) continue
                        found = found || name == manifest
                        out.putNextEntry(ZipEntry(name))
                        left -= copy(zip, out, left)
                        out.closeEntry()
                    }
                }
            }
        }
        if (!found) throw SkinParser.InvalidSkin("there is no $manifest at this link")
    }

    private fun copy(from: InputStream, to: OutputStream, limit: Long): Long {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = from.read(buffer)
            if (read < 0) return total
            total += read
            if (total > limit) throw SkinParser.InvalidSkin("it is too big")
            to.write(buffer, 0, read)
        }
    }

    /** Fills [target], which is the listed file down to its SHA-256 unless this throws. */
    suspend fun download(skin: OnlineSkin, target: File) = runInterruptible(Dispatchers.IO) {
        // Kept out of the HTTP cache, where one skin would push out most of the rest.
        open(skin.download, CacheControl.Builder().noStore().build()).use { response ->
            val input = response.body!!.byteStream()
            var total = 0L
            target.outputStream().use { out ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > skin.size) throw SkinParser.InvalidSkin(MISMATCH)
                    out.write(buffer, 0, read)
                }
            }
        }
        if (target.length() != skin.size || !AppUpdateManager.digestMatches(target, "sha256:${skin.sha256}")) {
            throw SkinParser.InvalidSkin(MISMATCH)
        }
    }

    private suspend fun bytes(url: HttpUrl, limit: Long, cache: CacheControl? = null): ByteArray = runInterruptible(Dispatchers.IO) {
        open(url, cache).use { response ->
            val source = response.body!!.source()
            if (source.request(limit + 1)) throw IOException("more than $limit bytes")
            source.readByteArray()
        }
    }

    private fun open(url: HttpUrl, cache: CacheControl?): Response {
        var next = url
        repeat(MAX_HOPS) {
            if (!isAllowed(next)) throw IOException("host not allowed: ${next.host}")
            val request = Request.Builder().url(next).header("User-Agent", "LastWave-Android")
            cache?.let(request::cacheControl)
            val response = http.newCall(request.build()).execute()
            if (response.isSuccessful) return response
            val location = response.use { if (it.isRedirect) it.header("Location") else null }
            next = location?.let(next::resolve) ?: throw HttpStatus(response.code)
        }
        throw IOException("too many redirects")
    }

    class HttpStatus(val code: Int) : IOException("HTTP $code")

    class NotAList : IOException("the list is not a JSON list")

    companion object {
        val OWN = GithubRepo("Clash-Projects", "LastWaveNative-Plugins")
        private const val MAX_INDEX_BYTES = 512L * 1024
        private const val MAX_PICTURE_BYTES = 2L * 1024 * 1024
        private const val MAX_FOLDER_BYTES = 64L * 1024 * 1024
        private const val MAX_IMAGES = 8
        const val MAX_DOWNLOAD_BYTES = 32L * 1024 * 1024
        private const val MAX_ENTRIES = 300
        private const val MAX_HOPS = 5
        private const val MISMATCH = "the download is not the file in the list"
        private val Sha256 = Regex("[0-9a-f]{64}")
        private val Hosts = setOf(
            "github.com",
            "raw.githubusercontent.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
            "api.github.com",
            "codeload.github.com",
        )

        fun isAllowed(url: HttpUrl): Boolean =
            url.isHttps && url.port == 443 && url.username.isEmpty() && url.password.isEmpty() && url.host in Hosts

        /** The list, without entries this app could not show or fetch safely. */
        fun parse(text: String, repo: GithubRepo = OWN): List<OnlineSkin> {
            val list = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonArray
                ?: throw NotAList()
            return list.take(MAX_ENTRIES).mapNotNull { (it as? JsonObject)?.let { o -> entry(o, repo) } }.distinctBy { it.id }
        }

        private const val MAX_OLDER = 10

        private fun version(o: JsonObject): OnlineSkinVersion? = OnlineSkinVersion(
            version = o.string("version")?.take(16)?.takeIf { it.isNotBlank() } ?: return null,
            download = url(o, "download") ?: return null,
            sha256 = o.string("sha256")?.lowercase()?.takeIf(Sha256::matches) ?: return null,
            size = (o["size"] as? JsonPrimitive)?.longOrNull?.takeIf { it in 1..MAX_DOWNLOAD_BYTES } ?: return null,
            format = o.float("format")?.toInt() ?: SkinParser.FORMAT,
        )

        private fun entry(o: JsonObject, repo: GithubRepo): OnlineSkin? {
            val now = version(o) ?: return null
            return OnlineSkin(
                id = o.string("id")?.takeIf { it == SkinParser.safeId(it) } ?: return null,
                name = o.string("name")?.take(48)?.takeIf { it.isNotBlank() } ?: return null,
                author = o.string("author")?.take(48),
                version = now.version,
                description = o.string("description")?.take(600),
                preview = url(o, "preview"),
                download = now.download,
                sha256 = now.sha256,
                size = now.size,
                format = now.format,
                older = (o["versions"] as? JsonArray).orEmpty().take(MAX_OLDER).mapNotNull { (it as? JsonObject)?.let(::version) }
                    .filter { it.version != now.version && it.format <= SkinParser.FORMAT }.distinctBy { it.version },
                logo = url(o, "logo"),
                images = (o["images"] as? JsonArray).orEmpty().take(MAX_IMAGES).mapNotNull { url((it as? JsonPrimitive)?.contentOrNull) },
                repo = repo,
            )
        }

        private fun url(o: JsonObject, key: String): HttpUrl? = url(o.string(key))

        private fun url(text: String?): HttpUrl? = text?.toHttpUrlOrNull()?.takeIf(::isAllowed)
    }
}
