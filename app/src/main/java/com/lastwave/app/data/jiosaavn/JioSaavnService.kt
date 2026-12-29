package com.lastwave.app.data.jiosaavn

import android.util.Base64
import android.util.Log
import com.lastwave.app.data.lossless.LosslessMusicApi
import com.lastwave.app.data.music.SongLanguage
import com.lastwave.app.data.music.TextMatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/** Direct JioSaavn CDN stream. Bitrate is reported only when the URL exposes a known rendition. */
data class JioSaavnResolvedStream(
    val songId: String,
    val url: String,
    val mimeType: String,
    val bitrateKbps: Int?,
    val durationSeconds: Int?,
    val qualityTier: Int?,
    val requestHeaders: Map<String, String>,
)

/**
 * Native JioSaavn catalogue and stream resolver.
 *
 * It is deliberately a playback fallback, not a search-page replacement:
 * a YouTube Music result supplies the title/artist identity, then this class
 * verifies a JioSaavn catalogue match before resolving the direct CDN URL.
 */

/**
 * Confidence scorer adapted from the tested hosted resolver. Bracketed text
 * remains searchable context; alternate recordings and major duration
 * collisions are rejected instead of silently selecting a near-match.
 */
internal fun scoreJioSaavnMatch(
    wantedTitle: String,
    wantedArtist: String,
    candidateTitle: String,
    candidateArtist: String,
    candidateAlbum: String,
    expectedAlbum: String?,
    expectedDurationSeconds: Int?,
    candidateDurationSeconds: Int?,
    candidateLanguage: String = "",
): Double? {
    val wantedLanguages = SongLanguage.of("$wantedTitle ${expectedAlbum.orEmpty()}")
    val candidateLanguages = SongLanguage.named(candidateLanguage)
        .ifEmpty { SongLanguage.of("$candidateTitle $candidateAlbum") }
    if (wantedLanguages.isNotEmpty() && candidateLanguages.isNotEmpty() &&
        wantedLanguages.none(candidateLanguages::contains)
    ) return null
    fun norm(raw: String): String =
        Normalizer.normalize(raw, Normalizer.Form.NFKD)
            .replace(Regex("[\\u0300-\\u036f]"), "")
            .lowercase(Locale.ROOT)
            .replace("&", " and ")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")

    fun words(raw: String): List<String> = norm(raw).split(' ').filter { it.length > 1 }
    val query = norm("$wantedTitle $wantedArtist")
    val title = norm(candidateTitle)
    val artist = norm(candidateArtist)
    val album = norm(candidateAlbum)
    if (query.isBlank() || title.isBlank() || artist.isBlank()) return null

    val queryWords = words(query).distinct()
    if (queryWords.isEmpty()) return null
    val titleWords = words(title).toSet()
    val artistWords = words(artist).toSet()
    val searchable = listOf(title, artist, album).filter(String::isNotBlank).joinToString(" ")
    val coverage = queryWords.count { searchable.contains(it) }.toDouble() / queryWords.size
    val titleCoverage = queryWords.count(titleWords::contains).toDouble() / queryWords.size
    val artistCoverage = queryWords.count(artistWords::contains).toDouble() / queryWords.size

    var score = coverage * 45.0 + titleCoverage * 28.0 + artistCoverage * 22.0
    if (title == norm(wantedTitle)) score += 45.0
    if (searchable.contains(query)) score += 28.0
    if (query.contains(title) && title.length >= 4) score += 16.0
    if (artist.isNotBlank() && query.contains(artist)) score += 20.0

    val versionTerms = listOf(
        "live", "remix", "cover", "karaoke", "instrumental", "slowed", "reverb",
        "sped", "nightcore", "8d", "lofi", "lo fi", "tribute", "version",
        "female", "male", "gender swap", "female version", "male version",
        "mashup", "acoustic", "remastered", "radio edit", "extended",
    )
    fun hasVersionTerm(text: String, term: String): Boolean {
        val normalizedTerm = norm(term)
        return Regex("""(?:^|\s)${Regex.escape(normalizedTerm)}(?:\s|$)""").containsMatchIn(text)
    }
    val requestedIdentity = norm("$wantedTitle ${expectedAlbum.orEmpty()}")
    val requestedVariants = versionTerms.filter { hasVersionTerm(requestedIdentity, it) }.map(::norm).toSet()
    val candidateIdentity = norm("$candidateTitle $candidateAlbum")
    if (versionTerms.any { hasVersionTerm(candidateIdentity, it) && norm(it) !in requestedVariants }) return null
    // The reverse too: a requested "(Live)" must not fall back to the studio cut,
    // since core() below strips the brackets that carry the marker.
    val wantedTitleNorm = norm(wantedTitle)
    if (versionTerms.any { hasVersionTerm(wantedTitleNorm, it) && !hasVersionTerm(candidateIdentity, it) }) return null

    // Correct song or nothing: a miss only means YouTube plays instead, while the
    // old word-coverage gate let "Tum Ho" stand in for "Tum Hi Ho" by the same artist.
    // Same title (ignoring bracketed/" - From" context and feat. credits) ...
    fun core(raw: String): String = norm(
        raw.replace(Regex("""\([^)]*\)|\[[^\]]*]"""), " ")
            .substringBefore(" - ")
            .replace(Regex("""\s(?:feat|ft)\.?\s.*$""", RegexOption.IGNORE_CASE), ""),
    )
    val wantedCore = core(wantedTitle)
    // Fallback compares the whole normalized title in order: a word set loses
    // one-letter titles and order ("i" and "u" were both empty sets).
    val sameTitle = (wantedCore.isNotBlank() && wantedCore == core(candidateTitle)) ||
        (wantedTitleNorm.isNotBlank() && wantedTitleNorm == norm(candidateTitle))
    // ... and every word of at least one requested artist name is credited.
    val sameArtist = wantedArtist
        .split(Regex("""\s*(?:,|&|/|\bx\b|\band\b|\bfeat\.?|\bft\.?|\bwith\b)\s*""", RegexOption.IGNORE_CASE))
        .map(::words)
        .any { name -> name.isNotEmpty() && artistWords.containsAll(name) }
    if (!sameTitle || !sameArtist) return null

    if (!expectedAlbum.isNullOrBlank() && album.isNotBlank()) {
        val expected = norm(expectedAlbum)
        val albumTokens = words(album).toSet()
        val expectedTokens = words(expected).toSet()
        when {
            album == expected -> score += 12.0
            album.contains(expected) || expected.contains(album) -> score += 7.0
            expectedTokens.intersect(albumTokens).size >= 2 -> score += 3.0
            expectedTokens.size >= 2 -> score -= 8.0
        }
    }

    if (expectedDurationSeconds != null && candidateDurationSeconds != null &&
        expectedDurationSeconds > 0 && candidateDurationSeconds > 0
    ) {
        val delta = kotlin.math.abs(expectedDurationSeconds - candidateDurationSeconds)
        when {
            delta <= 5 -> score += 10.0
            delta <= 12 -> score += 4.0
            delta > 15 -> return null // a different edit or recording, not this song
            else -> score -= 5.0
        }
    }
    return score.takeIf { it >= 36.0 }
}

/**
 * JioSaavn lists one film song in every dubbed language with the same title, singer and length
 * ("Srivalli" in Telugu, Tamil, Kannada and Malayalam). When the matches span languages only the
 * requested album can tell them apart; if it can't, none is returned and YouTube plays instead.
 */
internal fun <T> List<T>.inOneLanguage(
    wantedAlbum: String?,
    language: (T) -> String,
    album: (T) -> String,
): List<T> {
    fun languages(matches: List<T>) = matches.flatMapTo(HashSet()) { SongLanguage.named(language(it)) }
    if (languages(this).size <= 1) return this
    fun core(raw: String) = TextMatch.normalize(TextMatch.baseTitle(raw))
    val wanted = core(wantedAlbum.orEmpty())
    if (wanted.isBlank()) return emptyList()
    return filter { core(album(it)) == wanted }.takeIf { languages(it).size == 1 }.orEmpty()
}

@Singleton
class JioSaavnService @Inject constructor(
    http: OkHttpClient,
) {
    private val client = http.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .build()

    private val headers = mapOf(
        "User-Agent" to USER_AGENT,
        "Accept" to "application/json",
        "Accept-Language" to "en-IN,en;q=0.9",
        "X-Requested-With" to "XMLHttpRequest",
        "Referer" to "https://www.jiosaavn.com/",
        "Origin" to "https://www.jiosaavn.com",
        "Cookie" to "explicit_content=1",
    )

    suspend fun resolveStream(
        title: String,
        artist: String,
        expectedDurationSeconds: Int? = null,
        expectedAlbum: String? = null,
        maxBitrateKbps: Int? = null,
        excludedUrls: Set<String> = emptySet(),
    ): JioSaavnResolvedStream? {
        if (title.isBlank() || artist.isBlank()) return null

        return withTimeoutOrNull(10_500L) {
            withContext(Dispatchers.IO) {
                try {
                    val primaryCandidates = searchSongs("$title $artist")
                    fun best(candidates: List<JSONObject>) = candidates
                        .mapNotNull { candidate -> scoreCandidate(candidate, title, artist, expectedAlbum, expectedDurationSeconds) }
                        .inOneLanguage(expectedAlbum, { it.language }, { it.album })
                        .maxByOrNull { it.score }
                    val primaryMatch = best(primaryCandidates)
                    // Avoid a second catalogue round-trip for a confident match;
                    // only broaden to title-only when the artist query is weak.
                    val match = primaryMatch?.takeIf { it.score >= CONFIDENT_MATCH_SCORE }
                        ?: best((primaryCandidates + searchSongs(title)).distinctBy { it.optString("id") })
                            ?.takeIf { it.score >= MIN_MATCH_SCORE }
                        ?: return@withContext null

                    val details = getSongDetails(match.songId) ?: match.song
                    val moreInfo = details.optJSONObject("more_info") ?: JSONObject()
                    val encryptedUrl = moreInfo.optString("encrypted_media_url")
                        .ifBlank { details.optString("encrypted_media_url") }
                    val directUrl = moreInfo.optString("media_url")
                        .ifBlank { details.optString("media_url") }
                    val decryptedUrl = when {
                        encryptedUrl.startsWith("https://") || encryptedUrl.startsWith("http://") -> encryptedUrl
                        encryptedUrl.isNotBlank() -> decryptMediaUrl(encryptedUrl)
                        directUrl.startsWith("https://") || directUrl.startsWith("http://") -> directUrl
                        else -> ""
                    }
                    val best = selectRendition(
                        decryptedUrl = decryptedUrl,
                        supports320 = moreInfo.optString("320kbps", details.optString("320kbps")).equals("true", ignoreCase = true),
                        maxBitrateKbps = maxBitrateKbps,
                    ) ?: return@withContext null

                    if (best.url in excludedUrls) return@withContext null
                    val duration = moreInfo.optString("duration").toIntOrNull()
                        ?: details.optString("duration").toIntOrNull()
                        ?: match.durationSeconds
                    val extension = best.url.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase(Locale.ROOT)
                    val mime = when (extension) {
                        "mp3" -> "audio/mpeg"
                        "aac" -> "audio/aac"
                        "m4a", "mp4" -> "audio/mp4"
                        else -> "audio/mp4"
                    }
                    val tier = when {
                        best.bitrateKbps != null && best.bitrateKbps <= DATA_SAVER_MAX_KBPS ->
                            LosslessMusicApi.QUALITY_DATA_SAVER
                        best.bitrateKbps == 320 -> LosslessMusicApi.QUALITY_MP3_320
                        else -> null // Do not coerce 160 kbps into the 320 tier.
                    }
                    JioSaavnResolvedStream(
                        songId = match.songId,
                        url = best.url,
                        mimeType = mime,
                        bitrateKbps = best.bitrateKbps,
                        durationSeconds = duration,
                        qualityTier = tier,
                        requestHeaders = headers,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "JioSaavn fallback failed for '$title' by '$artist': ${error.message}")
                    null
                }
            }
        }
    }

    private suspend fun searchSongs(query: String): List<JSONObject> {
        val url = "$BASE_URL?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=wap6dot0&q=${encode(query)}&p=1&n=40"
        val root = requestJson(url) ?: return emptyList()
        val results = root.optJSONArray("results")
            ?: root.optJSONObject("results")?.optJSONArray("results")
            ?: root.optJSONArray("songs")
            ?: JSONArray()
        return (0 until results.length()).mapNotNull { results.optJSONObject(it) }
    }

    private suspend fun getSongDetails(songId: String): JSONObject? {
        val url = "$BASE_URL?__call=song.getDetails&_format=json&_marker=0&api_version=4&ctx=android&pids=${encode(songId)}"
        val root = requestJson(url) ?: return null

        root.optJSONArray("songs")?.optJSONObject(0)?.let { return it }
        root.optJSONObject("songs")?.let { songs ->
            songs.optJSONObject(songId)?.let { return it }
            if (songs.length() == 1) {
                val key = songs.keys().asSequence().firstOrNull()
                if (key != null) return songs.optJSONObject(key)
            }
        }
        root.optJSONObject(songId)?.let { return it }
        val keys = root.keys()
        while (keys.hasNext()) {
            root.optJSONObject(keys.next())?.let { value ->
                if (value.has("more_info") || value.has("encrypted_media_url")) return value
            }
        }
        return if (root.has("more_info")) root else null
    }

    private suspend fun requestJson(url: String): JSONObject? {
        val request = Request.Builder()
            .url(url)
            .get()
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .build()
        repeat(2) { attempt ->
            try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.w(TAG, "JioSaavn API returned HTTP ${response.code} (attempt ${attempt + 1})")
                        if (attempt == 0 && (response.code == 408 || response.code == 429 || response.code >= 500)) {
                            kotlinx.coroutines.delay(250L)
                            return@repeat
                        }
                        return null
                    }
                    val body = response.body?.string().orEmpty()
                    return runCatching { JSONObject(body) }.getOrElse {
                        Log.w(TAG, "JioSaavn returned invalid JSON: ${it.message}")
                        null
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "JioSaavn request failed (attempt ${attempt + 1}): ${error.message}")
                if (attempt == 0) kotlinx.coroutines.delay(250L) else return null
            }
        }
        return null
    }

    private fun decryptMediaUrl(encryptedUrl: String): String {
        if (encryptedUrl.isBlank()) return ""
        if (encryptedUrl.startsWith("https://") || encryptedUrl.startsWith("http://")) {
            return encryptedUrl.replaceFirst("http://", "https://")
        }
        return runCatching {
            val key = SecretKeySpec(DES_KEY.toByteArray(Charsets.UTF_8), "DES")
            val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, key)
            String(cipher.doFinal(Base64.decode(encryptedUrl, Base64.DEFAULT)), Charsets.UTF_8)
                .trim()
                .replaceFirst("http://", "https://")
        }.onFailure { Log.w(TAG, "JioSaavn media URL decryption failed: ${it.message}") }
            .getOrDefault("")
    }

    private data class CandidateMatch(
        val songId: String,
        val song: JSONObject,
        val score: Double,
        val durationSeconds: Int?,
        val language: String,
        val album: String,
    )

    private fun scoreCandidate(
        song: JSONObject,
        wantedTitle: String,
        wantedArtist: String,
        wantedAlbum: String?,
        wantedDuration: Int?,
    ): CandidateMatch? {
        val songId = song.optString("id")
        if (songId.isBlank()) return null
        val moreInfo = song.optJSONObject("more_info") ?: JSONObject()
        val artistMap = moreInfo.optJSONObject("artistMap") ?: JSONObject()
        val artistNames = buildList {
            sequenceOf("primary_artists", "featured_artists").forEach { key ->
                val values = artistMap.optJSONArray(key)
                if (values != null) for (i in 0 until values.length()) {
                    values.optJSONObject(i)?.optString("name")?.takeIf(String::isNotBlank)?.let { add(decodeHtml(it)) }
                }
            }
            moreInfo.optString("singers").takeIf(String::isNotBlank)?.let { add(decodeHtml(it)) }
            moreInfo.optString("primary_artists").takeIf(String::isNotBlank)?.let { add(decodeHtml(it)) }
            song.optString("subtitle").takeIf(String::isNotBlank)?.let { add(decodeHtml(it)) }
            song.optString("artist").takeIf(String::isNotBlank)?.let { add(decodeHtml(it)) }
        }
        val artist = artistNames.distinct().joinToString(", ")
        val title = decodeHtml(song.optString("title"))
        val album = decodeHtml(moreInfo.optString("album").ifBlank { song.optString("album") })
        val duration = moreInfo.optString("duration").toIntOrNull()
            ?: song.optString("duration").toIntOrNull()
        val score = scoreJioSaavnMatch(
            wantedTitle, wantedArtist, title, artist, album,
            wantedAlbum, wantedDuration, duration, song.optString("language"),
        ) ?: return null
        return CandidateMatch(songId, song, score, duration, song.optString("language"), album)
    }

    private fun decodeHtml(value: String): String =
        value.replace("&amp;", "&", ignoreCase = true)
            .replace("&#0*39;".toRegex(RegexOption.IGNORE_CASE), "'")
            .replace("&apos;", "'", ignoreCase = true)
            .replace("&quot;", "\"", ignoreCase = true)
            .replace("&lt;", "<", ignoreCase = true)
            .replace("&gt;", ">", ignoreCase = true)

    private fun normalize(value: String): String =
        Normalizer.normalize(decodeHtml(value), Normalizer.Form.NFKD)
            .replace(Regex("[\\u0300-\\u036f]"), "")
            .lowercase(Locale.ROOT)
            .replace("&", " and ")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")


    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private data class Rendition(val url: String, val bitrateKbps: Int?)

    private fun selectRendition(
        decryptedUrl: String,
        supports320: Boolean,
        maxBitrateKbps: Int?,
    ): Rendition? {
        if (decryptedUrl.isBlank()) return null
        val parsed = runCatching { java.net.URL(decryptedUrl) }.getOrNull() ?: return null
        if (!parsed.protocol.equals("https", ignoreCase = true) ||
            !parsed.host.lowercase(Locale.ROOT).endsWith(".saavncdn.com")
        ) return null
        val match = RENDITION_REGEX.find(decryptedUrl)
        if (match == null) {
            // An unknown rendition cannot safely satisfy a strict Data Saver cap.
            return if (maxBitrateKbps == null) Rendition(decryptedUrl, null) else null
        }

        val originalKbps = match.groupValues[1].toInt()
        val extension = match.groupValues[2]
        val targetKbps = when {
            maxBitrateKbps != null && maxBitrateKbps <= DATA_SAVER_MAX_KBPS ->
                minOf(originalKbps, DATA_SAVER_MAX_KBPS)
            supports320 -> 320
            else -> originalKbps
        }
        val selectedUrl = if (targetKbps != originalKbps) {
            decryptedUrl.replaceRange(match.range, "_$targetKbps.$extension")
        } else {
            decryptedUrl
        }
        return Rendition(selectedUrl, targetKbps)
    }

    private companion object {
        const val TAG = "JioSaavn"
        const val BASE_URL = "https://www.jiosaavn.com/api.php"
        const val DES_KEY = "38346591"
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
        const val MIN_MATCH_SCORE = 36.0
        const val CONFIDENT_MATCH_SCORE = 78.0
        const val DATA_SAVER_MAX_KBPS = 96
        val RENDITION_REGEX = Regex("_(48|96|160|320)\\.(mp4|aac|mp3)(?=[?#]|$)", RegexOption.IGNORE_CASE)
    }
}
