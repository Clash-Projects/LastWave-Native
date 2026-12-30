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
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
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
    /** Total GitHub release asset downloads across versions of this item, when known. */
    val downloads: Long? = null,
    /** Earliest GitHub release asset creation time (epoch ms), used to highlight new items. */
    val firstPublishedAtMs: Long? = null,
) {
    /** This skin as it was at [past]. */
    fun at(past: OnlineSkinVersion) =
        copy(version = past.version, download = past.download, sha256 = past.sha256, size = past.size, format = past.format, older = emptyList())
}

data class ReleaseAssetStats(val downloads: Long, val createdAtMs: Long? = null)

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

    /** Asset filename -> GitHub `download_count` and `created_at` for release [tag]. Empty when unavailable or rate-limited. */
    suspend fun releaseAssetStats(repo: GithubRepo, tag: String, saved: Boolean = false): Map<String, ReleaseAssetStats> {
        val url = "https://api.github.com/repos".toHttpUrl().newBuilder()
            .addPathSegment(repo.owner)
            .addPathSegment(repo.name)
            .addPathSegment("releases")
            .addPathSegment("tags")
            .addPathSegment(tag)
            .build()
        val cache = if (saved) CacheControl.FORCE_CACHE else null
        val text = try {
            bytes(url, MAX_INDEX_BYTES, cache).decodeToString()
        } catch (_: HttpStatus) {
            return emptyMap()
        } catch (_: IOException) {
            return emptyMap()
        }
        val assets = (runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject)?.get("assets") as? JsonArray
            ?: return emptyMap()
        return buildMap {
            for (item in assets) {
                val asset = item as? JsonObject ?: continue
                val name = asset.string("name")?.takeIf { it.isNotBlank() } ?: continue
                val count = (asset["download_count"] as? JsonPrimitive)?.longOrNull?.takeIf { it >= 0L } ?: continue
                val createdAtMs = parseGithubTime(asset.string("created_at"))
                put(name, ReleaseAssetStats(count, createdAtMs))
            }
        }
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

        /** Release `(repo, tag)` of a GitHub `releases/download/<tag>/<file>` URL, or null otherwise. */
        fun releaseRef(download: HttpUrl): Pair<GithubRepo, String>? {
            if (download.host != "github.com") return null
            val seg = download.pathSegments
            if (seg.size < 6 || seg[2] != "releases" || seg[3] != "download") return null
            val repo = GithubRepo.of(seg[0], seg[1]) ?: return null
            val tag = seg[4].takeIf { it.isNotBlank() } ?: return null
            return repo to tag
        }

        /** Release tag of a GitHub `releases/download/<tag>/<file>` URL, or null otherwise. */
        fun releaseTag(download: HttpUrl): String? = releaseRef(download)?.second

        const val NEW_SKIN_WINDOW_MS = 7L * 24L * 60L * 60L * 1_000L
        const val MAX_NEW_SKINS = 3

        /** Parses GitHub ISO-8601 UTC timestamps (`2026-12-29T16:45:52Z`) safely on API 24+. */
        internal fun parseGithubTime(raw: String?): Long? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(raw)?.time
            }.getOrNull()
        }

        /**
         * Attaches summed GitHub release download counts and earliest publish
         * time to each skin, then ranks highest downloads first (stable sort
         * keeps catalog order on ties or missing counts).
         */
        fun applyReleaseStats(
            skins: List<OnlineSkin>,
            statsByRelease: Map<Pair<GithubRepo, String>, Map<String, ReleaseAssetStats>>,
        ): List<OnlineSkin> {
            if (statsByRelease.isEmpty() || skins.isEmpty()) return skins
            val exactByRelease = HashMap<Pair<GithubRepo, String>, HashMap<String, String>>()
            val skinsByRelease = HashMap<Pair<GithubRepo, String>, MutableSet<OnlineSkin>>()
            for (skin in skins) {
                releaseRef(skin.download)?.let { release ->
                    exactByRelease.getOrPut(release, ::HashMap)[skin.download.pathSegments.last()] = skin.id
                    skinsByRelease.getOrPut(release, ::LinkedHashSet) += skin
                }
                for (past in skin.older) {
                    releaseRef(past.download)?.let { release ->
                        exactByRelease.getOrPut(release, ::HashMap)[past.download.pathSegments.last()] = skin.id
                        skinsByRelease.getOrPut(release, ::LinkedHashSet) += skin
                    }
                }
            }
            val totals = HashMap<String, Long>(skins.size)
            val earliest = HashMap<String, Long>(skins.size)
            for ((release, group) in skinsByRelease) {
                val assets = statsByRelease[release]?.takeIf { it.isNotEmpty() } ?: continue
                val exactOwners = exactByRelease[release].orEmpty()
                val sortedIds = group.map { it.id }.sortedByDescending { it.length }
                for ((assetName, stat) in assets) {
                    val owner = exactOwners[assetName] ?: sortedIds.firstOrNull { id ->
                        assetName.startsWith("$id-") && assetName.getOrNull(id.length + 1)?.isDigit() == true
                    } ?: continue
                    totals[owner] = (totals[owner] ?: 0L) + stat.downloads
                    val created = stat.createdAtMs
                    if (created != null) {
                        val prev = earliest[owner]
                        if (prev == null || created < prev) earliest[owner] = created
                    }
                }
            }
            if (totals.isEmpty()) return skins
            return skins
                .map { skin ->
                    val dl = totals[skin.id]
                    val first = earliest[skin.id]
                    if (dl != null || first != null) skin.copy(downloads = dl, firstPublishedAtMs = first) else skin
                }
                .sortedByDescending { it.downloads ?: -1L }
        }

        /** Splits skins into up to [MAX_NEW_SKINS] newest (last [NEW_SKIN_WINDOW_MS]) and the rest ranked by downloads. */
        fun splitNewAndPopular(
            skins: List<OnlineSkin>,
            nowMs: Long = System.currentTimeMillis(),
        ): Pair<List<OnlineSkin>, List<OnlineSkin>> {
            val newSkins = skins
                .filter { skin ->
                    val created = skin.firstPublishedAtMs ?: return@filter false
                    nowMs - created in 0L..NEW_SKIN_WINDOW_MS
                }
                .sortedByDescending { it.firstPublishedAtMs ?: 0L }
                .take(MAX_NEW_SKINS)
            if (newSkins.isEmpty()) return emptyList<OnlineSkin>() to skins
            val newIds = newSkins.mapTo(HashSet()) { it.id }
            val popular = skins
                .filterNot { it.id in newIds }
                .sortedByDescending { it.downloads ?: -1L }
            return newSkins to popular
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
