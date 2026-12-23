package com.lastwave.app.data.skin

import com.lastwave.app.data.sound.SoundLogo
import com.lastwave.app.data.update.AppUpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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
import javax.inject.Inject

/** One skin, or one sound module, of the online lists. Both addresses already passed [OnlineSkins.isAllowed]. */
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
    /** Only sound modules have one; a skin has its [preview]. */
    val logo: SoundLogo? = null,
) {
    /** This skin as it was at [past]. */
    fun at(past: OnlineSkinVersion) =
        copy(version = past.version, download = past.download, sha256 = past.sha256, size = past.size, format = past.format, older = emptyList())
}

data class OnlineSkinVersion(val version: String, val download: HttpUrl, val sha256: String, val size: Long, val format: Int)

/** Reads the project's list of skins and downloads from it, talking to GitHub only. */
class OnlineSkins @Inject constructor(http: OkHttpClient) {

    // Redirects are followed in [open], so every hop is checked before it is contacted.
    private val http = http.newBuilder().followRedirects(false).followSslRedirects(false).build()

    suspend fun list(): List<OnlineSkin> = list(INDEX_URL)

    /** The sound modules: same shape, their own list. */
    suspend fun sounds(): List<OnlineSkin> = list(SOUNDS_URL)

    private suspend fun list(url: String) = parse(bytes(url.toHttpUrl(), MAX_INDEX_BYTES, CacheControl.FORCE_NETWORK).decodeToString())

    suspend fun preview(skin: OnlineSkin): ByteArray? = skin.preview?.let { bytes(it, MAX_PREVIEW_BYTES) }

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
            next = location?.let(next::resolve) ?: throw IOException("HTTP ${response.code}")
        }
        throw IOException("too many redirects")
    }

    companion object {
        private const val INDEX_URL = "https://raw.githubusercontent.com/Clash-Projects/LastWaveNative-Plugins/main/index.json"
        private const val SOUNDS_URL = "https://raw.githubusercontent.com/Clash-Projects/LastWaveNative-Plugins/main/sounds.json"
        private const val MAX_INDEX_BYTES = 512L * 1024
        private const val MAX_PREVIEW_BYTES = 1024L * 1024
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
        )

        fun isAllowed(url: HttpUrl): Boolean =
            url.isHttps && url.port == 443 && url.username.isEmpty() && url.password.isEmpty() && url.host in Hosts

        /** The list, without entries this app could not show or fetch safely. */
        fun parse(text: String): List<OnlineSkin> {
            val list = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonArray
                ?: throw IOException("the skin list is not a JSON list")
            return list.take(MAX_ENTRIES).mapNotNull { (it as? JsonObject)?.let(::entry) }.distinctBy { it.id }
        }

        private const val MAX_OLDER = 10

        private fun version(o: JsonObject): OnlineSkinVersion? = OnlineSkinVersion(
            version = o.string("version")?.take(16)?.takeIf { it.isNotBlank() } ?: return null,
            download = url(o, "download") ?: return null,
            sha256 = o.string("sha256")?.lowercase()?.takeIf(Sha256::matches) ?: return null,
            size = (o["size"] as? JsonPrimitive)?.longOrNull?.takeIf { it in 1..MAX_DOWNLOAD_BYTES } ?: return null,
            format = o.float("format")?.toInt() ?: SkinParser.FORMAT,
        )

        private fun entry(o: JsonObject): OnlineSkin? {
            val now = version(o) ?: return null
            return OnlineSkin(
                id = o.string("id")?.takeIf { it == SkinParser.safeId(it) } ?: return null,
                name = o.string("name")?.take(48)?.takeIf { it.isNotBlank() } ?: return null,
                author = o.string("author")?.take(48),
                version = now.version,
                description = o.string("description")?.take(160),
                preview = url(o, "preview"),
                download = now.download,
                sha256 = now.sha256,
                size = now.size,
                format = now.format,
                older = (o["versions"] as? JsonArray).orEmpty().take(MAX_OLDER).mapNotNull { (it as? JsonObject)?.let(::version) }
                    .filter { it.version != now.version && it.format <= SkinParser.FORMAT }.distinctBy { it.version },
                logo = o.obj("logo")?.let { runCatching { SoundLogo.parse(it) }.getOrNull() },
            )
        }

        private fun url(o: JsonObject, key: String): HttpUrl? = o.string(key)?.toHttpUrlOrNull()?.takeIf(::isAllowed)
    }
}
