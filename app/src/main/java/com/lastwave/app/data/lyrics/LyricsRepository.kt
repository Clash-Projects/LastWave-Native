package com.lastwave.app.data.lyrics

import android.content.Context
import android.net.Uri
import com.lastwave.app.data.local.db.DownloadedTrackEntity
import com.lastwave.app.data.localmusic.LocalContainerLyricsReader
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

fun isRtlText(text: CharSequence?): Boolean {
    if (text.isNullOrBlank()) return false
    var rtlCount = 0
    var ltrCount = 0
    var firstStrongRtl: Boolean? = null
    var i = 0
    while (i < text.length) {
        val codePoint = Character.codePointAt(text, i)
        when (Character.getDirectionality(codePoint)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> {
                if (firstStrongRtl == null) firstStrongRtl = true
                rtlCount++
            }
            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> {
                if (firstStrongRtl == null) firstStrongRtl = false
                ltrCount++
            }
        }
        i += Character.charCount(codePoint)
    }
    return (firstStrongRtl == true) || (rtlCount > 0 && rtlCount >= ltrCount)
}

@androidx.compose.runtime.Immutable
data class LyricSyllable(
    val timeMs: Long,
    val durationMs: Long,
    val text: String,
    val isBackground: Boolean = false,
    /** True when this fragment continues the previous token with no space
     *  (Apple Music `part` words like "with"+"drawals"). Views must not
     *  insert a visual separator before it. */
    val appendToPrevious: Boolean = false,
)

/**
 * Who sings a row, which decides where it is staged: lead on the start side,
 * the second voice of a duet on the end side, both / group in the centre.
 * [BACKGROUND_SUBLINE] marks harmony rows that nest under the lead row.
 */
enum class VocalRole {
    LEAD_LEFT,
    DUET_RIGHT,
    UNISON_CENTER,
    BACKGROUND_SUBLINE,
}

@androidx.compose.runtime.Immutable
data class LyricLine(
    val timeMs: Long,
    val durationMs: Long = 0L,
    val text: String,
    val syllables: List<LyricSyllable> = emptyList(),
    val transliteration: String? = null,
    val transliterationSyllables: List<LyricSyllable> = emptyList(),
    val role: VocalRole = VocalRole.LEAD_LEFT,
) {
    val hasSyllables: Boolean get() = syllables.isNotEmpty()
    val isRtl: Boolean get() = isRtlText(text) || syllables.any { isRtlText(it.text) }
}

@androidx.compose.runtime.Immutable
enum class LyricsSyncType(val label: String) {
    WORD_SYNC("Word-sync"),
    LINE_SYNC("Line-sync"),
    NO_SYNC("No sync"),
    NO_LYRICS("No lyrics"),
    CHECKING("Checking..."),
}

@androidx.compose.runtime.Immutable
sealed interface LyricsResult {
    data class Success(
        val lines: List<LyricLine>,
        val isSynced: Boolean,
        val isWordSynced: Boolean = false,
        val plainLyrics: String? = null,
        val isInstrumental: Boolean = false,
        val source: String? = null,
    ) : LyricsResult {
        val isRtl: Boolean get() = lines.any { it.isRtl } || isRtlText(plainLyrics)
    }

    data object Empty : LyricsResult
    data class Error(val message: String) : LyricsResult
}

fun providerForSource(source: String?): com.lastwave.app.data.local.LyricsProvider? {
    if (source.isNullOrBlank()) return null
    val s = source.lowercase()
    return when {
        s.startsWith("lastwave") -> com.lastwave.app.data.local.LyricsProvider.LASTWAVE
        s.startsWith("lrc.red") -> com.lastwave.app.data.local.LyricsProvider.LRC_RED
        s.startsWith("apple music") -> com.lastwave.app.data.local.LyricsProvider.APPLE_MUSIC
        s.startsWith("betterlyrics") -> com.lastwave.app.data.local.LyricsProvider.BETTER_LYRICS
        s.startsWith("qq karaoke") || s.startsWith("portato") -> com.lastwave.app.data.local.LyricsProvider.BETTER_LYRICS_PORTATO
        s.startsWith("kugou") -> com.lastwave.app.data.local.LyricsProvider.KUGOU
        s.startsWith("syllable-sync") || s.startsWith("bini") -> com.lastwave.app.data.local.LyricsProvider.BINI_LYRICS
        s.startsWith("lrclib") -> com.lastwave.app.data.local.LyricsProvider.LRCLIB
        s.startsWith("lyricsplus") -> com.lastwave.app.data.local.LyricsProvider.LYRICS_PLUS
        s.startsWith("unison") -> com.lastwave.app.data.local.LyricsProvider.UNISON
        s.startsWith("youtube captions") -> com.lastwave.app.data.local.LyricsProvider.YOUTUBE_CAPTIONS
        s.startsWith("youtube music") -> com.lastwave.app.data.local.LyricsProvider.YOUTUBE_MUSIC
        s.startsWith("megalobiz") -> com.lastwave.app.data.local.LyricsProvider.MEGALOBIZ
        s.startsWith("spotify") -> com.lastwave.app.data.local.LyricsProvider.SPOTIFY
        s.startsWith("genius") -> com.lastwave.app.data.local.LyricsProvider.GENIUS
        s.startsWith("youlyplus") -> com.lastwave.app.data.local.LyricsProvider.YOULYPLUS
        s.startsWith("netease") -> com.lastwave.app.data.local.LyricsProvider.NETEASE
        else -> null
    }
}

@Singleton
class LyricsRepository @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: Context,
    private val betterLyricsApi: BetterLyricsApi,
    private val kugouApi: KugouLyricsApi,
    private val lrclibApi: LrclibLyricsApi,
    private val appleMusicApi: AppleMusicLyricsApi,
    private val lastWaveLyricsApi: LastWaveLyricsApi,
    private val biniApi: BiniLyricsApi,
    private val lrcRedLyricsApi: LrcRedLyricsApi,
    private val lyricsPlusApi: LyricsPlusLyricsApi,
    private val unisonApi: UnisonLyricsApi,
    private val youtubeLyricsApi: YouTubeLyricsApi,
    private val geniusLyricsApi: GeniusLyricsApi,
    private val megalobizLyricsApi: MegalobizLyricsApi,
    private val spotifyLyricsApi: SpotifyLyricsApi,
    private val youLyPlusLyricsApi: YouLyPlusLyricsApi,
    private val netEaseLyricsApi: NetEaseLyricsApi,
    private val settingsPreferences: com.lastwave.app.data.local.SettingsPreferences,
    private val downloadedTrackDao: dagger.Lazy<com.lastwave.app.data.local.db.DownloadedTrackDao>,
    private val networkMonitor: com.lastwave.app.data.network.NetworkMonitor,
    private val lyricsCollector: LyricsCollector,
) {
    private val cache = ConcurrentHashMap<String, LyricsResult>()
    private val probeCache = ConcurrentHashMap<String, ConcurrentHashMap<com.lastwave.app.data.local.LyricsProvider, LyricsSyncType>>()
    private val isrcCache = object : LinkedHashMap<String, String>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, String>): Boolean = size > 128
    }

    fun recordHitStatus(title: String, artist: String, videoId: String?, result: LyricsResult) {
        if (result is LyricsResult.Success) {
            val prov = providerForSource(result.source) ?: return
            val status = when {
                result.isWordSynced -> LyricsSyncType.WORD_SYNC
                result.isSynced && result.lines.isNotEmpty() -> LyricsSyncType.LINE_SYNC
                !result.plainLyrics.isNullOrBlank() || result.lines.isNotEmpty() -> LyricsSyncType.NO_SYNC
                else -> LyricsSyncType.NO_LYRICS
            }
            val key = "${videoId ?: ""}|${title.trim().lowercase()}|${artist.trim().lowercase()}"
            probeCache.getOrPut(key) { ConcurrentHashMap() }[prov] = status
        }
    }

    fun getKnownProviderStatuses(
        title: String,
        artist: String,
        videoId: String?,
    ): Map<com.lastwave.app.data.local.LyricsProvider, LyricsSyncType> {
        val key = "${videoId ?: ""}|${title.trim().lowercase()}|${artist.trim().lowercase()}"
        return probeCache[key]?.toMap() ?: emptyMap()
    }

    suspend fun probeProvider(
        provider: com.lastwave.app.data.local.LyricsProvider,
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?,
        videoId: String?,
    ): LyricsSyncType = withContext(Dispatchers.IO) {
        if (provider == com.lastwave.app.data.local.LyricsProvider.AUTO) {
            return@withContext LyricsSyncType.WORD_SYNC
        }
        val key = "${videoId ?: ""}|${title.trim().lowercase()}|${artist.trim().lowercase()}"
        val map = probeCache.getOrPut(key) { ConcurrentHashMap() }
        map[provider]?.let { return@withContext it }

        val hit = try {
            withTimeoutOrNull(3500L) {
                if (provider == com.lastwave.app.data.local.LyricsProvider.LRCLIB) {
                    fetchFromLrclib(title, artist, album, durationSeconds)
                } else {
                    fetchPreferredWord(
                        preferred = provider,
                        title = title,
                        artist = artist,
                        album = album,
                        durationSeconds = durationSeconds,
                        videoId = videoId,
                        isrc = null,
                        biniHit = null,
                    )
                }
            }
        } catch (_: Throwable) {
            null
        }

        val status = when {
            hit == null -> LyricsSyncType.NO_LYRICS
            hit.isWordSynced -> LyricsSyncType.WORD_SYNC
            hit.isSynced && hit.lines.isNotEmpty() -> LyricsSyncType.LINE_SYNC
            !hit.plainLyrics.isNullOrBlank() || hit.lines.isNotEmpty() -> LyricsSyncType.NO_SYNC
            else -> LyricsSyncType.NO_LYRICS
        }
        map[provider] = status
        status
    }

    suspend fun probeAllProviders(
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?,
        videoId: String?,
        onStatusUpdated: (com.lastwave.app.data.local.LyricsProvider, LyricsSyncType) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val key = "${videoId ?: ""}|${title.trim().lowercase()}|${artist.trim().lowercase()}"
        val map = probeCache.getOrPut(key) { ConcurrentHashMap() }
        val providers = com.lastwave.app.data.local.LyricsProvider.entries.filter { it != com.lastwave.app.data.local.LyricsProvider.AUTO }

        // Emit existing statuses immediately
        providers.forEach { p ->
            map[p]?.let { onStatusUpdated(p, it) }
        }

        coroutineScope {
            providers.forEach { provider ->
                if (!map.containsKey(provider)) {
                    onStatusUpdated(provider, LyricsSyncType.CHECKING)
                    launch {
                        val status = probeProvider(provider, title, artist, album, durationSeconds, videoId)
                        onStatusUpdated(provider, status)
                    }
                }
            }
        }
    }

    private fun rememberIsrc(videoId: String?, isrc: String?) {
        if (videoId.isNullOrBlank() || isrc.isNullOrBlank()) return
        synchronized(isrcCache) { isrcCache[videoId] = isrc }
    }

    private fun songCachePrefix(title: String, artist: String, videoId: String?) =
        "${videoId?.trim().orEmpty()}|${artist.trim().lowercase()}|${title.trim().lowercase()}|"

    private fun readStoredLrc(path: String?): String? {
        if (path.isNullOrBlank()) return null
        return runCatching {
            if (path.startsWith("content://")) {
                appContext.contentResolver.openInputStream(Uri.parse(path))?.bufferedReader()?.use { it.readText() }
            } else {
                java.io.File(path.removePrefix("file://")).takeIf { it.isFile && it.length() > 0L }?.readText()
            }
        }.getOrNull()
    }

    private suspend fun lyricDownload(title: String, artist: String): DownloadedTrackEntity? {
        val dao = downloadedTrackDao.get()
        return dao.findByTitleAndArtist(title, artist)
            ?: dao.findByTrackKey("${artist.lowercase()}_${title.lowercase()}")
            ?: run {
                val cleanTitle = LrclibLyricsApi.cleanTrackTitle(title)
                val cleanArtist = LrclibLyricsApi.cleanArtistName(artist)
                if (cleanTitle != title || cleanArtist != artist) dao.findByTitleAndArtist(cleanTitle, cleanArtist) else null
            }
    }

    /** Preview cueing can use available timings without starting provider requests or submitting lyrics. */
    internal suspend fun storedSyncedLines(
        title: String,
        artist: String,
        videoId: String?,
        localLrcPath: String?,
        localAudioUrl: String?,
    ): List<LyricLine> = withContext(Dispatchers.IO) {
        val sidecar = readStoredLrc(localLrcPath)?.let { parseLrc(it) }
        if (!sidecar.isNullOrEmpty()) return@withContext sidecar
        val prefix = songCachePrefix(title, artist, videoId)
        cache.entries.firstNotNullOfOrNull { (key, result) ->
            (result as? LyricsResult.Success)?.takeIf { key.startsWith(prefix) && it.isSynced && it.lines.isNotEmpty() }?.lines
        }?.let { return@withContext it }
        val download = lyricDownload(title, artist)
        val lrc = download?.syncedLyrics?.takeIf(String::isNotBlank) ?: readStoredLrc(download?.lrcFilePath)
            ?: LocalContainerLyricsReader.extract(appContext, localAudioUrl)?.takeIf { it.isLrcFormatted }?.text
        lrc?.let { parseLrc(it) }.orEmpty()
    }

    suspend fun getLyrics(
        title: String,
        artist: String,
        album: String? = null,
        durationSeconds: Int? = null,
        forceRefresh: Boolean = false,
        wordByWord: Boolean = true,
        videoId: String? = null,
        isrc: String? = null,
        /** Local songs: `.lrc` imported next to the audio file; wins over every provider. */
        localLrcPath: String? = null,
        /** Local audio path or `content://` URI to inspect container-embedded lyrics (USLT/SYLT/FLAC/M4A/MKA). */
        localAudioUrl: String? = null,
        overrideProvider: com.lastwave.app.data.local.LyricsProvider? = null,
        excludedProviders: Set<com.lastwave.app.data.local.LyricsProvider> = emptySet(),
        onPartialResult: suspend (LyricsResult.Success) -> Unit = {},
    ): LyricsResult {
        val result = getLyricsFromProviders(
            title, artist, album, durationSeconds, forceRefresh, wordByWord, videoId, isrc,
            localLrcPath, localAudioUrl, overrideProvider, excludedProviders, onPartialResult,
        )
        // Local songs' lyrics are the user's own files: never shared.
        if (localLrcPath.isNullOrBlank() && localAudioUrl.isNullOrBlank()) {
            val knownIsrc = isrc ?: videoId?.let { synchronized(isrcCache) { isrcCache[it] } }
            lyricsCollector.offer(title, artist, album, durationSeconds, knownIsrc, result)
        }
        return result
    }

    private suspend fun getLyricsFromProviders(
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?,
        forceRefresh: Boolean,
        wordByWord: Boolean,
        videoId: String?,
        isrc: String?,
        localLrcPath: String?,
        localAudioUrl: String?,
        overrideProvider: com.lastwave.app.data.local.LyricsProvider?,
        excludedProviders: Set<com.lastwave.app.data.local.LyricsProvider>,
        onPartialResult: suspend (LyricsResult.Success) -> Unit,
    ): LyricsResult = withContext(Dispatchers.Default) {
        val skipLocal = (overrideProvider != null && overrideProvider != com.lastwave.app.data.local.LyricsProvider.AUTO) ||
            excludedProviders.isNotEmpty()
        if (!skipLocal && !localLrcPath.isNullOrBlank()) {
            val lrc = readStoredLrc(localLrcPath)
            if (!lrc.isNullOrBlank()) {
                val lines = parseLrc(lrc)
                val result = if (lines.isNotEmpty()) {
                    LyricsResult.Success(
                        lines = lines,
                        isSynced = true,
                        isWordSynced = lines.any { it.hasSyllables },
                        source = "Local LRC",
                    )
                } else {
                    LyricsResult.Success(lines = emptyList(), isSynced = false, plainLyrics = lrc.trim(), source = "Local LRC")
                }
                return@withContext result
            }
        }
        var localLyrics: LyricsResult.Success? = null
        if (!skipLocal && !localAudioUrl.isNullOrBlank()) {
            val embedded = withContext(Dispatchers.IO) {
                LocalContainerLyricsReader.extract(appContext, localAudioUrl)
            }
            if (embedded != null && embedded.text.isNotBlank()) {
                val lines = if (embedded.isLrcFormatted) parseLrc(embedded.text) else emptyList()
                val embeddedResult = if (lines.isNotEmpty()) {
                    LyricsResult.Success(
                        lines = lines,
                        isSynced = true,
                        isWordSynced = lines.any { it.hasSyllables },
                        source = embedded.sourceLabel,
                    )
                } else {
                    LyricsResult.Success(
                        lines = emptyList(),
                        isSynced = false,
                        plainLyrics = embedded.text,
                        source = embedded.sourceLabel,
                    )
                }
                // If synced lines exist (or no word-by-word upgrade requested), return immediately.
                if (embeddedResult.isSynced || !wordByWord) {
                    return@withContext embeddedResult
                }
                // Plain embedded text is the floor while online looks for timing;
                // it was dropped before, so offline it never showed.
                localLyrics = embeddedResult
                onPartialResult(embeddedResult)
            }
        }

        // User-chosen provider order: tried first, automatic fallback to the
        // rest when it returns nothing. Part of the cache key so switching
        // providers never serves the previous provider's result.
        val defaultPref = runCatching {
            settingsPreferences.settings.first().lyricsProvider
        }.getOrDefault(com.lastwave.app.data.local.LyricsProvider.AUTO)
        val preferred = if (excludedProviders.contains(defaultPref)) com.lastwave.app.data.local.LyricsProvider.AUTO else defaultPref
        val effectiveVideoId = videoId?.trim()?.takeIf { it.isNotBlank() }
        val excludedKey = excludedProviders.map { it.id }.sorted().joinToString(",")
        val cacheKey = songCachePrefix(title, artist, effectiveVideoId) +
            "${album?.trim()?.lowercase()}|$durationSeconds|$wordByWord|${preferred.id}|${overrideProvider?.id ?: ""}|$excludedKey"
        // Bounded: a long session must not grow this map without limit.
        // Eviction is coarse (oldest-first is untracked); a miss re-fetches
        // in milliseconds, so dropping hot entries only costs one fetch.
        if (cache.size > 320) {
            runCatching { cache.keys.take(64).forEach { cache.remove(it) } }
        }
        if (!forceRefresh) {
            cache[cacheKey]?.takeIf {
                !wordByWord || (it is LyricsResult.Success && (it.isWordSynced || it.isInstrumental))
            }?.let { return@withContext it }
        }

        if (!skipLocal) {
            run {
                // 0. LOCAL OFFLINE: Check if this track is downloaded with embedded or saved lyrics.
                // "Artist - Title" and "Title (feat. X)" variants must still hit the
                // same row, otherwise a correct offline copy is skipped and a
                // wrong online hit is served instead.
                val localTrack = runCatching { lyricDownload(title, artist) }.getOrNull()
                if (localTrack != null && (localTrack.hasLyrics || !localTrack.plainLyrics.isNullOrBlank() || !localTrack.syncedLyrics.isNullOrBlank() || !localTrack.lrcFilePath.isNullOrBlank())) {
                    val synced = localTrack.syncedLyrics?.takeIf(String::isNotBlank) ?: readStoredLrc(localTrack.lrcFilePath)
                    if (!synced.isNullOrBlank()) {
                        val lines = parseLrc(synced)
                        if (lines.isNotEmpty()) {
                            val result = LyricsResult.Success(
                                lines = lines,
                                isSynced = true,
                                isWordSynced = lines.any { it.hasSyllables },
                                plainLyrics = localTrack.plainLyrics,
                                isInstrumental = false,
                                source = "Downloaded Lyrics (LRC)",
                            )
                            if (!wordByWord) {
                                cache[cacheKey] = result
                                return@withContext result
                            }
                            localLyrics = result
                            onPartialResult(result)
                            return@run
                        }
                    }
                    val plain = localTrack.plainLyrics
                    if (!plain.isNullOrBlank()) {
                        val result = LyricsResult.Success(
                            lines = emptyList(),
                            isSynced = false,
                            isWordSynced = false,
                            plainLyrics = plain.trim(),
                            isInstrumental = false,
                            source = "Downloaded Lyrics (Plain)",
                        )
                        if (!wordByWord) {
                            cache[cacheKey] = result
                            return@withContext result
                        }
                        localLyrics = result
                        onPartialResult(result)
                    }
                }
            }
        }

        // Offline every provider below only times out, holding the panel on a
        // spinner. Not cached, so the next play retries online.
        if (!networkMonitor.isCurrentlyConnected()) return@withContext localLyrics ?: cache[cacheKey] ?: LyricsResult.Empty

        // Resolve the recording once so every name-based provider can
        // match the same cut. Bounded: a slow lookup must not hold the
        // panel empty, and a miss only falls back to fuzzy matching.
        val knownIsrc = isrc?.takeIf { it.isNotBlank() }
            ?: effectiveVideoId?.let { synchronized(isrcCache) { isrcCache[it] } }
        var recordingIsrc: String? = knownIsrc
        var biniHit: BiniHit? = null
        if (recordingIsrc.isNullOrBlank() && wordByWord) {
            biniHit = withTimeoutOrNull(IDENTIFY_TIMEOUT_MS) {
                runCatching {
                    biniApi.identify(
                        forSearchTitle(title),
                        forSearchArtist(artist),
                        durationSeconds,
                        album,
                        null,
                    )
                }.getOrNull()
            }
            biniHit?.isrc?.takeIf { !it.isNullOrBlank() }?.let {
                recordingIsrc = it
                rememberIsrc(effectiveVideoId, it)
            }
        }

        // On-the-spot specific provider override: if the user explicitly picked
        // an individual provider, query only that provider directly.
        if (overrideProvider != null && overrideProvider != com.lastwave.app.data.local.LyricsProvider.AUTO) {
            val directHit = if (overrideProvider == com.lastwave.app.data.local.LyricsProvider.LRCLIB) {
                fetchFromLrclib(title, artist, album, durationSeconds)
            } else {
                fetchPreferredWord(
                    preferred = overrideProvider,
                    title = title,
                    artist = artist,
                    album = album,
                    durationSeconds = durationSeconds,
                    videoId = effectiveVideoId,
                    isrc = recordingIsrc,
                    biniHit = biniHit,
                )
            }
            if (directHit != null) {
                recordHitStatus(title, artist, effectiveVideoId, directHit)
                cache[cacheKey] = directHit
                return@withContext directHit
            } else {
                val key = "${effectiveVideoId ?: ""}|${title.trim().lowercase()}|${artist.trim().lowercase()}"
                probeCache.getOrPut(key) { java.util.concurrent.ConcurrentHashMap() }[overrideProvider] = LyricsSyncType.NO_LYRICS
                return@withContext LyricsResult.Empty
            }
        }

        // LRCLIB chosen explicitly: try it before the word providers so
        // the preference is honored. Word-sync found later still wins;
        // its line-sync result outranks every other fallback below.
        var lrclibAttempted = false
        var preferredFallback: LyricsResult.Success? = null
        if (preferred == com.lastwave.app.data.local.LyricsProvider.LRCLIB && !excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.LRCLIB)) {
            lrclibAttempted = true
            val first = fetchFromLrclib(title, artist, album, durationSeconds)
            if (first != null) {
                recordHitStatus(title, artist, effectiveVideoId, first)
                if (first.isWordSynced || first.isInstrumental) {
                    cache[cacheKey] = first
                    return@withContext first
                }
                preferredFallback = first
                onPartialResult(first)
            }
        }

        if (wordByWord) {
            // Preferred provider goes first with a bounded head start. In AUTO
            // mode, LastWave Originals takes first priority. Only word-sync
            // (or instrumental) short-circuits; a line-sync result is stashed
            // as the top fallback so a word-synced hit from anywhere else still
            // wins.
            val headStartProvider = if (preferred == com.lastwave.app.data.local.LyricsProvider.AUTO) {
                com.lastwave.app.data.local.LyricsProvider.LASTWAVE
            } else {
                preferred
            }
            if (headStartProvider.isWordProvider && !excludedProviders.contains(headStartProvider)) {
                val single = withTimeoutOrNull(PREFERRED_HEAD_START_MS) {
                    fetchPreferredWord(
                        preferred = headStartProvider,
                        title = title,
                        artist = artist,
                        album = album,
                        durationSeconds = durationSeconds,
                        videoId = effectiveVideoId,
                        isrc = recordingIsrc,
                        biniHit = biniHit,
                    )
                }
                if (single != null) {
                    recordHitStatus(title, artist, effectiveVideoId, single)
                    if (single.isWordSynced || single.isInstrumental) {
                        cache[cacheKey] = single
                        return@withContext single
                    }
                    preferredFallback = single
                    onPartialResult(single)
                }
            }
            // Bounded end-to-end: one slow-drip provider must never hold the
            // panel hostage. Whatever validated fallback exists at the
            // deadline still flows through the normal fallback chain below.
            var lineFallback: LyricsResult.Success? = null
            val wordResult = withTimeoutOrNull(RACE_TOTAL_MS) {
                coroutineScope {
                    val requests = mutableListOf<Deferred<LyricsResult.Success?>>()
                    if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.LASTWAVE)) {
                        requests.add(async<LyricsResult.Success?> { fetchWordFromLastWave(title, artist, album, durationSeconds, recordingIsrc, effectiveVideoId) })
                    }
                    if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.LRC_RED)) {
                        requests.add(async<LyricsResult.Success?> { fetchWordFromLrcRed(title, artist, album, durationSeconds, recordingIsrc, biniHit, effectiveVideoId) })
                    }
                    if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.APPLE_MUSIC)) {
                        requests.add(async<LyricsResult.Success?> { fetchWordFromAppleMusic(title, artist, album, durationSeconds) })
                    }
                    if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.BINI_LYRICS)) {
                        requests.add(async<LyricsResult.Success?> { fetchWordFromBini(title, artist, album, durationSeconds, recordingIsrc, biniHit, effectiveVideoId) })
                    }
                    if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.BETTER_LYRICS)) {
                        requests.add(async<LyricsResult.Success?> { fetchWordFromBetterLyrics(title, artist, album, durationSeconds) })
                    }
                    if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.KUGOU)) {
                        requests.add(async<LyricsResult.Success?> { fetchWordFromKugou(title, artist, durationSeconds) })
                    }
                    if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.BETTER_LYRICS_PORTATO)) {
                        requests.add(async<LyricsResult.Success?> { fetchWordFromPortato(title, artist, album, durationSeconds) })
                    }
                    if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.LYRICS_PLUS)) {
                        requests.add(async<LyricsResult.Success?> { fetchWordFromLyricsPlus(title, artist, album, durationSeconds, recordingIsrc) })
                    }
                    if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.UNISON)) {
                        requests.add(async<LyricsResult.Success?> { fetchWordFromUnison(title, artist, album, durationSeconds) })
                    }
                    if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.YOUTUBE_CAPTIONS)) {
                        requests.add(async<LyricsResult.Success?> { fetchWordFromYouTubeCaptions(effectiveVideoId, durationSeconds) })
                    }
                    if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.YOUTUBE_MUSIC)) {
                        requests.add(async<LyricsResult.Success?> { fetchFromYouTubeMusic(effectiveVideoId, durationSeconds, allowPlain = false) })
                    }
                    if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.SPOTIFY)) {
                        requests.add(async<LyricsResult.Success?> { fetchWordFromSpotify(title, artist, durationSeconds) })
                    }
                    if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.YOULYPLUS)) {
                        requests.add(async<LyricsResult.Success?> { fetchWordFromYouLyPlus(title, artist, album, durationSeconds, recordingIsrc, effectiveVideoId) })
                    }
                    if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.NETEASE)) {
                        requests.add(async<LyricsResult.Success?> { fetchWordFromNetEase(title, artist, durationSeconds) })
                    }
                    if (requests.isEmpty()) {
                        return@coroutineScope null
                    }
                    try {
                        while (requests.isNotEmpty()) {
                            val (request, result) = select<Pair<Deferred<LyricsResult.Success?>, LyricsResult.Success?>> {
                                requests.forEach { req ->
                                    req.onAwait { res -> req to res }
                                }
                            }
                            requests.remove(request)
                            if (result != null) {
                                recordHitStatus(title, artist, effectiveVideoId, result)
                            }
                            if (result?.isWordSynced == true) {
                                // Fastest word-sync wins — but only if its
                                // timeline plausibly fits this recording. A
                                // wrong-cut hit keeps racing as a line fallback
                                // instead of locking in broken sync.
                                if (result.isInstrumental || plausibleDuration(result.lines, durationSeconds)) {
                                    return@coroutineScope result
                                }
                            }
                            // Line-sync fallback must also fit the recording: an
                            // unchecked wrong-cut timeline is exactly how plain
                            // line-by-line sync breaks.
                            if (result != null && lineFallback == null &&
                                (result.isInstrumental || plausibleDuration(result.lines, durationSeconds))
                            ) {
                                lineFallback = result
                                onPartialResult(result)
                            }
                        }
                        lineFallback
                    } finally {
                        requests.forEach { it.cancel() }
                    }
                }
            }
            if (wordResult?.isWordSynced == true) {
                cache[cacheKey] = wordResult
                return@withContext wordResult
            }
            // Explicit choice outranks any other line-sync source.
            preferredFallback?.let {
                cache[cacheKey] = it
                return@withContext it
            }
            // Full completion returns the fallback through wordResult; a
            // timed-out race leaves it in the outer var — either way the
            // validated partial still counts instead of dropping to Empty.
            (wordResult ?: lineFallback)?.let { settled ->
                cache[cacheKey] = settled
                return@withContext settled
            }
            if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.SPOTIFY)) {
                fetchWordFromSpotify(title, artist, durationSeconds)?.let { sp ->
                    recordHitStatus(title, artist, effectiveVideoId, sp)
                    cache[cacheKey] = sp
                    return@withContext sp
                }
            }
        }
        localLyrics?.let {
            if (it.isWordSynced || !wordByWord) return@withContext it
            // A local line-sync copy is kept as the floor: online line-sync
            // below may still beat it, otherwise it is returned at the end.
        }

        // Fall back to LRCLIB line-by-line sync (skipped when it was
        // already tried as the preferred provider above).
        if (!lrclibAttempted && !excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.LRCLIB)) {
            fetchFromLrclib(title, artist, album, durationSeconds)?.let { result ->
                recordHitStatus(title, artist, effectiveVideoId, result)
                // A local synced copy outranks a remote plain-only hit:
                // keep scrolling lines over static text.
                if (result.isSynced && localLyrics != null) {
                    cache[cacheKey] = result
                    return@withContext result
                }
                if (!result.isSynced && localLyrics?.isSynced == true) {
                    // fall through to localLyrics below
                } else {
                    cache[cacheKey] = result
                    return@withContext result
                }
            }
        }
        localLyrics?.let {
            cache[cacheKey] = it
            return@withContext it
        }
        preferredFallback?.let {
            cache[cacheKey] = it
            return@withContext it
        }

        // 4. LAST RESORTS: video's timed Lyrics tab, community-scraped
        // line-sync, then the video's plain text (exact cut, no timing), then
        // the web catalogue. Reached only when every source above missed.
        if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.YOUTUBE_MUSIC)) {
            fetchFromYouTubeMusic(effectiveVideoId, durationSeconds, allowPlain = false)?.let { timedVideoLyrics ->
                recordHitStatus(title, artist, effectiveVideoId, timedVideoLyrics)
                cache[cacheKey] = timedVideoLyrics
                return@withContext timedVideoLyrics
            }
        }
        if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.MEGALOBIZ)) {
            fetchWordFromMegalobiz(title, artist, durationSeconds)?.let { scraped ->
                recordHitStatus(title, artist, effectiveVideoId, scraped)
                cache[cacheKey] = scraped
                return@withContext scraped
            }
        }
        if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.YOUTUBE_MUSIC)) {
            fetchFromYouTubeMusic(effectiveVideoId, durationSeconds, allowPlain = true)?.let { videoLyrics ->
                recordHitStatus(title, artist, effectiveVideoId, videoLyrics)
                cache[cacheKey] = videoLyrics
                return@withContext videoLyrics
            }
        }
        if (!excludedProviders.contains(com.lastwave.app.data.local.LyricsProvider.GENIUS)) {
            fetchPlainFromGenius(title, artist)?.let { webLyrics ->
                recordHitStatus(title, artist, effectiveVideoId, webLyrics)
                cache[cacheKey] = webLyrics
                return@withContext webLyrics
            }
        }

        // 5. FALLBACK: If all fail, return Empty (no lyrics)
        LyricsResult.Empty
    }

    /** LRCLIB attempt shared by the preferred-first path and the fallback
     *  below. Returns null when LRCLIB has nothing usable. */
    private suspend fun fetchFromLrclib(
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?,
    ): LyricsResult.Success? {
        val lrclibRecord = try {
            lrclibApi.fetchLyrics(title, artist, album, durationSeconds)
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        } ?: return null

        if (lrclibRecord.instrumental == true) {
            return LyricsResult.Success(
                lines = emptyList(),
                isSynced = false,
                isWordSynced = false,
                plainLyrics = null,
                isInstrumental = true,
                source = "LRCLIB (Instrumental)",
            )
        }

        val synced = lrclibRecord.syncedLyrics
        if (!synced.isNullOrBlank()) {
            val lines = parseLrc(synced)
            if (lines.isNotEmpty()) {
                val wordSynced = lines.any { it.hasSyllables }
                return LyricsResult.Success(
                    lines = lines,
                    isSynced = true,
                    isWordSynced = wordSynced,
                    plainLyrics = lrclibRecord.plainLyrics,
                    isInstrumental = false,
                    source = if (wordSynced) "LRCLIB (Word-Sync)" else "LRCLIB (Line-Sync)",
                )
            }
        }

        val plain = lrclibRecord.plainLyrics
        if (!plain.isNullOrBlank()) {
            return LyricsResult.Success(
                lines = emptyList(),
                isSynced = false,
                isWordSynced = false,
                plainLyrics = plain.trim(),
                isInstrumental = false,
                source = "LRCLIB (Plain)",
            )
        }
        return null
    }

    /** Single preferred word-provider attempt (null = fall through to the
     *  automatic race). Same mapping as the race entries below. */
    private suspend fun fetchPreferredWord(
        preferred: com.lastwave.app.data.local.LyricsProvider,
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?,
        videoId: String?,
        isrc: String?,
        biniHit: BiniHit?,
    ): LyricsResult.Success? = when (preferred) {
        com.lastwave.app.data.local.LyricsProvider.LASTWAVE ->
            fetchWordFromLastWave(title, artist, album, durationSeconds, isrc, videoId)
        com.lastwave.app.data.local.LyricsProvider.LRC_RED ->
            fetchWordFromLrcRed(title, artist, album, durationSeconds, isrc, biniHit, videoId)
        com.lastwave.app.data.local.LyricsProvider.APPLE_MUSIC ->
            fetchWordFromAppleMusic(title, artist, album, durationSeconds)
        com.lastwave.app.data.local.LyricsProvider.BETTER_LYRICS ->
            fetchWordFromBetterLyrics(title, artist, album, durationSeconds)
        com.lastwave.app.data.local.LyricsProvider.KUGOU ->
            fetchWordFromKugou(title, artist, durationSeconds)
        com.lastwave.app.data.local.LyricsProvider.BINI_LYRICS ->
            fetchWordFromBini(title, artist, album, durationSeconds, isrc, biniHit, videoId)
        com.lastwave.app.data.local.LyricsProvider.BETTER_LYRICS_PORTATO ->
            fetchWordFromPortato(title, artist, album, durationSeconds)
        com.lastwave.app.data.local.LyricsProvider.LYRICS_PLUS ->
            fetchWordFromLyricsPlus(title, artist, album, durationSeconds, isrc)
        com.lastwave.app.data.local.LyricsProvider.UNISON ->
            fetchWordFromUnison(title, artist, album, durationSeconds)
        com.lastwave.app.data.local.LyricsProvider.YOUTUBE_CAPTIONS ->
            fetchWordFromYouTubeCaptions(videoId, durationSeconds)
        com.lastwave.app.data.local.LyricsProvider.YOUTUBE_MUSIC ->
            fetchFromYouTubeMusic(videoId, durationSeconds, allowPlain = true)
        com.lastwave.app.data.local.LyricsProvider.MEGALOBIZ ->
            fetchWordFromMegalobiz(title, artist, durationSeconds)
        com.lastwave.app.data.local.LyricsProvider.SPOTIFY ->
            fetchWordFromSpotify(title, artist, durationSeconds)
        com.lastwave.app.data.local.LyricsProvider.GENIUS ->
            fetchPlainFromGenius(title, artist)
        com.lastwave.app.data.local.LyricsProvider.YOULYPLUS ->
            fetchWordFromYouLyPlus(title, artist, album, durationSeconds, isrc, videoId)
        com.lastwave.app.data.local.LyricsProvider.NETEASE ->
            fetchWordFromNetEase(title, artist, durationSeconds)
        else -> null
    }

    private suspend fun fetchWordFromSpotify(
        title: String,
        artist: String,
        durationSeconds: Int?,
    ): LyricsResult.Success? = runCatching {
        spotifyLyricsApi.fetchLyrics(title, artist, durationSeconds)
    }.getOrNull()

    private suspend fun fetchWordFromYouLyPlus(
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?,
        isrc: String?,
        videoId: String?,
    ): LyricsResult.Success? = try {
        youLyPlusLyricsApi.fetchLyrics(title, artist, durationSeconds, album, videoId, isrc)
            ?.takeIf { it.lines.isEmpty() || plausibleDuration(it.lines, durationSeconds) }
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private suspend fun fetchWordFromNetEase(
        title: String,
        artist: String,
        durationSeconds: Int?,
    ): LyricsResult.Success? = try {
        netEaseLyricsApi.fetchLyrics(title, artist, durationSeconds)
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private suspend fun fetchWordFromLastWave(
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?,
        isrc: String?,
        videoId: String? = null,
    ): LyricsResult.Success? {
        return try {
            val result = lastWaveLyricsApi.fetchLyrics(
                forSearchTitle(title),
                forSearchArtist(artist),
                album,
                durationSeconds,
                isrc,
                videoId,
            ) ?: lastWaveLyricsApi.fetchLyrics(
                title,
                artist,
                album,
                durationSeconds,
                isrc,
                videoId,
            ) ?: return null

            result.takeIf { it.isInstrumental || plausibleDuration(it.lines, durationSeconds) }
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun fetchWordFromLrcRed(
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?,
        isrc: String?,
        hit: BiniHit?,
        videoId: String? = null,
    ): LyricsResult.Success? {
        return try {
            val (foundIsrc, res) = lrcRedLyricsApi.fetchLyricsWithIsrc(
                forSearchTitle(title),
                forSearchArtist(artist),
                album,
                durationSeconds,
                isrc,
                hit,
            ) ?: lrcRedLyricsApi.fetchLyricsWithIsrc(
                title,
                artist,
                album,
                durationSeconds,
                isrc,
                hit,
            ) ?: return null

            foundIsrc?.takeIf { it.isNotBlank() }?.let { rememberIsrc(videoId, it) }
            res.takeIf { it.isInstrumental || plausibleDuration(it.lines, durationSeconds) }
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun fetchWordFromAppleMusic(
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?,
    ): LyricsResult.Success? {
        return try {
            appleMusicApi.fetchLyrics(title, artist, album, durationSeconds)
                // Like every other fuzzy provider: a same-title wrong-cut
                // timeline must not win the race on speed alone.
                ?.takeIf { it.isInstrumental || plausibleDuration(it.lines, durationSeconds) }
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun fetchWordFromBini(
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?,
        isrc: String?,
        hit: BiniHit?,
        videoId: String?,
    ): LyricsResult.Success? {
        try {
            val resolvedHit = hit ?: runCatching {
                biniApi.identify(forSearchTitle(title), forSearchArtist(artist), durationSeconds, album, isrc)
            }.getOrNull() ?: return null
            val (foundIsrc, lines) = biniApi.fetchLinesFor(resolvedHit) ?: return null
            rememberIsrc(videoId, foundIsrc ?: resolvedHit.isrc)
            if (lines.isEmpty()) return null
            if (!plausibleDuration(lines, durationSeconds)) return null
            val hasWordTiming = lines.any { it.hasSyllables }
            return LyricsResult.Success(
                lines = lines,
                isSynced = true,
                isWordSynced = hasWordTiming,
                plainLyrics = lines.joinToString("\n") { it.text },
                isInstrumental = false,
                source = if (hasWordTiming) "Syllable-Sync (Word-Sync)" else "Syllable-Sync (Line-Sync)",
            )
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Exception) {
        }
        return null
    }

    /** QQ Music karaoke timings through BetterLyrics' Portato endpoint. */
    private suspend fun fetchWordFromPortato(
        title: String,
        artist: String,
        album: String? = null,
        durationSeconds: Int? = null,
    ): LyricsResult.Success? {
        try {
            val portatoLines = betterLyricsApi.fetchPortatoLyrics(
                forSearchTitle(title),
                forSearchArtist(artist),
                durationSeconds,
                album,
            ) ?: betterLyricsApi.fetchPortatoLyrics(title, artist, durationSeconds, album)
            if (!portatoLines.isNullOrEmpty()) {
                // TTML carries no candidate identity: duration plausibility only.
                if (!plausibleDuration(portatoLines, durationSeconds)) return null
                val hasWordTiming = portatoLines.any { it.hasSyllables }
                return LyricsResult.Success(
                    lines = portatoLines,
                    isSynced = true,
                    isWordSynced = hasWordTiming,
                    plainLyrics = portatoLines.joinToString("\n") { it.text },
                    isInstrumental = false,
                    source = if (hasWordTiming) "QQ Karaoke (Word-Sync)" else "QQ Karaoke (Line-Sync)",
                )
            }
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Exception) {
        }
        return null
    }

    /** The YouLy+ backend's syllable timings, raced across its mirrors. */
    private suspend fun fetchWordFromLyricsPlus(
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?,
        isrc: String?,
    ): LyricsResult.Success? {
        try {
            val lines = lyricsPlusApi.fetchLyrics(
                forSearchTitle(title),
                forSearchArtist(artist),
                durationSeconds,
                album,
                isrc,
            ) ?: lyricsPlusApi.fetchLyrics(title, artist, durationSeconds, album, isrc)
            if (!lines.isNullOrEmpty()) {
                if (!plausibleDuration(lines, durationSeconds)) return null
                val hasWordTiming = lines.any { it.hasSyllables }
                return LyricsResult.Success(
                    lines = lines,
                    isSynced = true,
                    isWordSynced = hasWordTiming,
                    plainLyrics = lines.joinToString("\n") { it.text },
                    isInstrumental = false,
                    source = if (hasWordTiming) "LyricsPlus (Word-Sync)" else "LyricsPlus (Line-Sync)",
                )
            }
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Exception) {
        }
        return null
    }

    /** The community-submitted database; thin, but sometimes the only hit. */
    private suspend fun fetchWordFromUnison(
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?,
    ): LyricsResult.Success? {
        try {
            val lines = unisonApi.fetchLyrics(
                forSearchTitle(title),
                forSearchArtist(artist),
                durationSeconds,
                album,
            ) ?: unisonApi.fetchLyrics(title, artist, durationSeconds, album)
            if (!lines.isNullOrEmpty()) {
                if (!plausibleDuration(lines, durationSeconds)) return null
                val hasWordTiming = lines.any { it.hasSyllables }
                return LyricsResult.Success(
                    lines = lines,
                    isSynced = true,
                    isWordSynced = hasWordTiming,
                    plainLyrics = lines.joinToString("\n") { it.text },
                    isInstrumental = false,
                    source = if (hasWordTiming) "Unison (Word-Sync)" else "Unison (Line-Sync)",
                )
            }
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Exception) {
        }
        return null
    }

    /** Timed captions of the playing video: line-synced, never the wrong cut. */
    private suspend fun fetchWordFromYouTubeCaptions(
        videoId: String?,
        durationSeconds: Int?,
    ): LyricsResult.Success? {
        try {
            val lines = youtubeLyricsApi.fetchCaptionLines(videoId) ?: return null
            if (lines.isEmpty()) return null
            if (!plausibleDuration(lines, durationSeconds)) return null
            return LyricsResult.Success(
                lines = lines,
                isSynced = true,
                isWordSynced = false,
                plainLyrics = lines.joinToString("\n") { it.text },
                isInstrumental = false,
                source = "YouTube Captions (Line-Sync)",
            )
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Exception) {
        }
        return null
    }

    /** Community-made line-synced LRC, scraped from Megalobiz. */
    private suspend fun fetchWordFromMegalobiz(
        title: String,
        artist: String,
        durationSeconds: Int?,
    ): LyricsResult.Success? {
        try {
            val lines = megalobizLyricsApi.fetchLyrics(forSearchTitle(title), forSearchArtist(artist))
                ?: megalobizLyricsApi.fetchLyrics(title, artist)
            if (!lines.isNullOrEmpty()) {
                if (!plausibleDuration(lines, durationSeconds)) return null
                return LyricsResult.Success(
                    lines = lines,
                    isSynced = true,
                    isWordSynced = lines.any { it.hasSyllables },
                    plainLyrics = lines.joinToString("\n") { it.text },
                    isInstrumental = false,
                    source = "Megalobiz (Line-Sync)",
                )
            }
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Exception) {
        }
        return null
    }

    /** Synced or plain lyrics from the playing video's YouTube Music Lyrics tab. */
    private suspend fun fetchFromYouTubeMusic(
        videoId: String?,
        durationSeconds: Int?,
        allowPlain: Boolean = true,
    ): LyricsResult.Success? {
        try {
            val tab = youtubeLyricsApi.fetchMusicTabLyrics(videoId) ?: return null
            if (tab.syncedLines.isNotEmpty()) {
                val normalized = normalizeLyricTiming(tab.syncedLines)
                if (normalized.isNotEmpty() && plausibleDuration(normalized, durationSeconds)) {
                    return LyricsResult.Success(
                        lines = normalized,
                        isSynced = true,
                        isWordSynced = false,
                        plainLyrics = tab.plainText ?: normalized.joinToString("\n") { it.text },
                        isInstrumental = false,
                        source = "YouTube Music (Line-Sync)",
                    )
                }
            }
            if (!allowPlain) return null
            val text = tab.plainText ?: return null
            return LyricsResult.Success(
                lines = emptyList(),
                isSynced = false,
                isWordSynced = false,
                plainLyrics = text,
                isInstrumental = false,
                source = "YouTube Music (Plain)",
            )
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Exception) {
        }
        return null
    }

    /** Plain text from the Genius web catalogue; the scrape is slow, so it
     *  is only reached when everything timed has missed. */
    private suspend fun fetchPlainFromGenius(
        title: String,
        artist: String,
    ): LyricsResult.Success? {
        try {
            val text = geniusLyricsApi.fetchLyrics(forSearchTitle(title), forSearchArtist(artist))
                ?: geniusLyricsApi.fetchLyrics(title, artist)
                ?: return null
            return LyricsResult.Success(
                lines = emptyList(),
                isSynced = false,
                isWordSynced = false,
                plainLyrics = text,
                isInstrumental = false,
                source = "Genius (Plain)",
            )
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Exception) {
        }
        return null
    }

    private suspend fun fetchWordFromBetterLyrics(
        title: String,
        artist: String,
        album: String? = null,
        durationSeconds: Int? = null,
    ): LyricsResult.Success? {
        try {
            val betterLines = betterLyricsApi.fetchWordLyrics(
                forSearchTitle(title),
                forSearchArtist(artist),
                durationSeconds,
                album,
            ) ?: betterLyricsApi.fetchWordLyrics(title, artist, durationSeconds, album)
            if (!betterLines.isNullOrEmpty()) {
                // TTML carries no candidate identity: duration plausibility only.
                if (!plausibleDuration(betterLines, durationSeconds)) return null
                val hasWordTiming = betterLines.any { it.hasSyllables }
                return LyricsResult.Success(
                    lines = betterLines,
                    isSynced = true,
                    isWordSynced = hasWordTiming,
                    plainLyrics = betterLines.joinToString("\n") { it.text },
                    isInstrumental = false,
                    source = if (hasWordTiming) "BetterLyrics (Word-Sync)" else "BetterLyrics (Line-Sync)",
                )
            }
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Exception) {
        }
        return null
    }

    private suspend fun fetchWordFromKugou(
        title: String,
        artist: String,
        durationSeconds: Int?,
    ): LyricsResult.Success? {
        try {
            val kugouLines = kugouApi.fetchWordLyrics(title, artist, durationSeconds)
            if (!kugouLines.isNullOrEmpty()) {
                if (!plausibleDuration(kugouLines, durationSeconds)) return null
                val hasWordTiming = kugouLines.any { it.hasSyllables }
                return LyricsResult.Success(
                    lines = kugouLines,
                    isSynced = true,
                    isWordSynced = hasWordTiming,
                    plainLyrics = kugouLines.joinToString("\n") { it.text },
                    isInstrumental = false,
                    source = "Kugou KRC (Word-Sync)",
                )
            }
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Exception) {
        }
        return null
    }

    companion object {
        /**
         * Edge-to-edge timing normalization: overlapping rows are the reason
         * two lines light up at once around a boundary or a highlight jumps.
         * Only shrinks overlaps — exact data passes through untouched:
         * exact-duplicate stamps collapse, a line ending past the next
         * line's start is pulled back to it, and every syllable is capped
         * at the next syllable's start and its own line end. Idempotent.
         */
        fun normalizeLyricTiming(lines: List<LyricLine>): List<LyricLine> {
            if (lines.isEmpty()) return lines
            val sorted = lines.sortedBy { it.timeMs }
            // Exact duplicates (same stamp, same words) keep the first copy.
            val deduped = mutableListOf<LyricLine>()
            sorted.forEach { line ->
                val prev = deduped.lastOrNull()
                if (prev != null && prev.timeMs == line.timeMs &&
                    prev.text.trim() == line.text.trim() &&
                    prev.syllables.size == line.syllables.size
                ) {
                    return@forEach
                }
                deduped += line
            }
            return deduped.mapIndexed { index, line ->
                val nextStart = deduped.getOrNull(index + 1)?.timeMs
                var duration = line.durationMs
                if (duration > 0 && nextStart != null && nextStart > line.timeMs &&
                    line.timeMs + duration > nextStart
                ) {
                    duration = nextStart - line.timeMs
                }
                val lineEnd = if (duration > 0) line.timeMs + duration else {
                    line.syllables.maxOfOrNull { it.timeMs + it.durationMs }
                        ?: line.transliterationSyllables.maxOfOrNull { it.timeMs + it.durationMs }
                        ?: line.timeMs
                }
                fun clampSyllables(units: List<LyricSyllable>): List<LyricSyllable> {
                    if (units.size < 2 && (units.isEmpty() || units.first().timeMs + units.first().durationMs <= lineEnd)) {
                        return units
                    }
                    val ordered = units.sortedBy { it.timeMs }
                    return ordered.mapIndexed { si, syl ->
                        val nextSylStart = ordered.getOrNull(si + 1)?.timeMs
                        var end = syl.timeMs + syl.durationMs
                        if (nextSylStart != null && nextSylStart > syl.timeMs && end > nextSylStart) {
                            end = nextSylStart
                        }
                        if (lineEnd > syl.timeMs && end > lineEnd) end = lineEnd
                        if (end < syl.timeMs) end = syl.timeMs
                        if (end - syl.timeMs != syl.durationMs) syl.copy(durationMs = end - syl.timeMs) else syl
                    }
                }
                val syllables = clampSyllables(line.syllables)
                val translit = clampSyllables(line.transliterationSyllables)
                if (duration != line.durationMs || syllables !== line.syllables || translit !== line.transliterationSyllables) {
                    line.copy(durationMs = duration, syllables = syllables, transliterationSyllables = translit)
                } else line
            }
        }

        /**
         * False when 2+ lines all sit at 0 ms with no positive syllable start
         * time (untimed provider rows or `[00:00.00]` placeholders). Treating
         * them as synced pins auto-follow on the last line.
         */
        fun hasSyncTimestamps(lines: List<LyricLine>): Boolean = when (lines.size) {
            0 -> false
            1 -> true
            else -> lines.any { it.timeMs > 0L || it.syllables.any { s -> s.timeMs > 0L } }
        }

        /**
         * Duration plausibility for providers whose responses carry no
         * candidate identity (BetterLyrics): the server
         * fuzzy-matches, so a same-title wrong-artist hit is otherwise
         * undetectable client-side. The lyric timeline must roughly fit the
         * track: reject timelines running 45s+ past the end, or covering
         * under half of a track while missing 90s+ (wrong shorter song).
         * Lenient by design — outros/skits legitimately end early.
         */
        fun plausibleDuration(lines: List<LyricLine>, durationSeconds: Int?): Boolean {
            if (lines.size >= 2 && !hasSyncTimestamps(lines)) return false
            if (durationSeconds == null || durationSeconds <= 0) return true
            if (lines.size < 3) return true
            val expectedMs = durationSeconds * 1000L
            if (expectedMs < 60_000L) return true
            val endMs = lines.maxOfOrNull { line ->
                val sylEnd = line.syllables.maxOfOrNull { it.timeMs + it.durationMs } ?: 0L
                maxOf(line.timeMs + line.durationMs, sylEnd, line.timeMs)
            } ?: return true
            if (endMs <= 0L) return true
            if (endMs > expectedMs + 45_000L) return false
            if (endMs < expectedMs * 0.5 && expectedMs - endMs > 90_000L) return false
            return true
        }

        private val TIMESTAMP_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{2,3}))?\]""")
        private val WORD_STAMP_REGEX = Regex("""<(\d{1,3}):(\d{2})[.:](\d{2,3})>""")
        private val OFFSET_REGEX = Regex("""\[offset:\s*([+-]?\d+)\s*\]""", RegexOption.IGNORE_CASE)
        /**
         * Backing vocals in LRC have no role markup — convention is a fully
         * parenthesized row ("(ooh, yeah)"). Dots/brackets are timestamps,
         * never vocals, so only parens count.
         */
        fun isBackgroundVocalText(text: String): Boolean {
            val t = text.trim()
            if (t.length < 3 || !t.startsWith('(') || !t.endsWith(')')) return false
            var depth = 0
            for (i in t.indices) {
                when (t[i]) {
                    '(' -> depth++
                    ')' -> depth--
                }
                if (depth == 0) return i == t.lastIndex
            }
            return false
        }

        /** Display form of a backing row: one outer paren pair off, inners kept. */
        fun stripBackgroundParens(text: String): String =
            if (isBackgroundVocalText(text)) {
                val t = text.trim()
                t.substring(1, t.length - 1).trim()
            } else text

        /** A row whose every syllable is backing — renders dim, never as lead. */
        fun LyricLine.isBackgroundLine(): Boolean =
            syllables.isNotEmpty() && syllables.all { it.isBackground }

        /** Terminal punctuation: a row ending here never continues below it. */
        private val TERMINAL_PUNCT = setOf('.', '?', '!', '…', '。', '？', '！', '।', '॥', '؛', '؟', '。')
        private const val CONTINUATION_GAP_WORD_MS = 1000L
        private const val CONTINUATION_GAP_LINE_MS = 400L
        private const val CONTINUATION_MAX_SPAN_MS = 8000L
        private const val CONTINUATION_MAX_CHARS = 140

        /**
         * Groups continuation rows: a row that picks up within a breath of
         * the previous row's end (and the previous row doesn't end with
         * terminal punctuation) is one phrase split across timestamps, so
         * the two merge into a single visual group instead of two
         * constant-gapped rows. Word-sync pairs keep per-word timing, so
         * the karaoke fill stays truthful; line-sync pairs only merge on a
         * tiny gap where the early highlight is negligible. Backing rows,
         * blanks and ♪ markers never merge. Bounded: no chaining past a
         * span/text cap, overlaps/duets never merge (gap < 0).
         */
        fun mergeContinuationLines(lines: List<LyricLine>): List<LyricLine> {
            if (lines.size < 2) return lines
            val out = mutableListOf<LyricLine>()
            var cur: LyricLine? = null
            fun flush() {
                cur?.let(out::add)
                cur = null
            }
            for (line in lines) {
                val c = cur
                if (c == null) {
                    cur = line
                    continue
                }
                val cEnd = c.timeMs + c.durationMs
                val nEnd = line.timeMs + line.durationMs
                val gap = line.timeMs - cEnd
                val bothWordSync = c.hasSyllables && line.hasSyllables
                val gapCap = if (bothWordSync) CONTINUATION_GAP_WORD_MS else CONTINUATION_GAP_LINE_MS
                val canMerge = !c.isBackgroundLine() && !line.isBackgroundLine() &&
                    c.role == line.role &&
                    c.text.isNotBlank() && line.text.isNotBlank() &&
                    c.text.trim() != "♪" && line.text.trim() != "♪" &&
                    gap in 0..gapCap &&
                    c.text.trimEnd().lastOrNull() !in TERMINAL_PUNCT &&
                    (nEnd - c.timeMs) <= CONTINUATION_MAX_SPAN_MS &&
                    (c.text.length + 1 + line.text.length) <= CONTINUATION_MAX_CHARS
                if (!canMerge) {
                    flush()
                    cur = line
                    continue
                }
                cur = c.copy(
                    durationMs = (maxOf(cEnd, nEnd) - c.timeMs).coerceAtLeast(0L),
                    text = (c.text.trimEnd() + " " + line.text.trimStart()).trim(),
                    syllables = (c.syllables + line.syllables).sortedBy { it.timeMs },
                    transliteration = listOfNotNull(
                        c.transliteration?.takeIf { it.isNotBlank() },
                        line.transliteration?.takeIf { it.isNotBlank() },
                    ).joinToString(" ").takeIf { it.isNotBlank() },
                    transliterationSyllables = (c.transliterationSyllables + line.transliterationSyllables)
                        .sortedBy { it.timeMs },
                )
            }
            flush()
            return out
        }
        /** Head start for the preferred provider before the automatic race
         *  takes over: bounds hangs, typical hits resolve well inside it. */
        private const val PREFERRED_HEAD_START_MS = 4_000L
        /** Hard ceiling for the whole provider race: slower than any single
         *  healthy round-trip, faster than socket worst cases. A slow-drip
         *  provider can delay the final fallback, never deny it. */
        private const val RACE_TOTAL_MS = 12_000L
        private const val IDENTIFY_TIMEOUT_MS = 2_500L

        private val SEARCH_WHITESPACE = Regex("""\s+""")
        private val SEARCH_CREDITS = listOf(
            Regex("""\s*[(\[]\s*(feat|ft|featuring|with)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE),
            Regex("""\s+(feat|ft|featuring)\.?\s+.*$""", RegexOption.IGNORE_CASE),
            Regex(
                """\s*[(\[]\s*(official\s*)?(music\s*)?""" +
                    """(video|audio|visuali[sz]er|lyrics?\s*video|lyrics?|m/?v|hd|hq|4k|full\s*song)""" +
                    """\s*[)\]]""",
                RegexOption.IGNORE_CASE,
            ),
            Regex("""\s*[(\[]\s*official\s*[)\]]""", RegexOption.IGNORE_CASE),
        )

        fun forSearchTitle(raw: String): String {
            var name = raw
            SEARCH_CREDITS.forEach { pattern -> name = pattern.replace(name, " ") }
            return name.replace(SEARCH_WHITESPACE, " ").trim().trimEnd(',', '-', '–', '—').trim()
                .ifBlank { raw.trim() }
        }

        fun forSearchArtist(raw: String): String =
            raw.removeSuffix(" - Topic").trim().ifBlank { raw.trim() }

        fun decodeEntities(raw: String): String {
            if ('&' !in raw) return raw
            var out = raw
            out = out.replace(Regex("&#x([0-9a-fA-F]+);")) {
                runCatching { it.groupValues[1].toInt(16).toChar().toString() }.getOrDefault(it.value)
            }
            out = out.replace(Regex("&#(\\d+);")) {
                runCatching { it.groupValues[1].toInt().toChar().toString() }.getOrDefault(it.value)
            }
            out = out.replace("&nbsp;", " ")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&#39;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&amp;", "&")
            return out
        }

        private fun stampToMs(minutes: Long, seconds: Long, fractionStr: String): Long {
            val fractionMs = when (fractionStr.length) {
                2 -> (fractionStr.toLongOrNull() ?: 0L) * 10
                3 -> fractionStr.toLongOrNull() ?: 0L
                1 -> (fractionStr.toLongOrNull() ?: 0L) * 100
                else -> 0L
            }
            return (minutes * 60 * 1000) + (seconds * 1000) + fractionMs
        }

        private fun parseWordRuns(body: String, lineStartMs: Long, lineEndMs: Long?, offsetMs: Long): List<LyricSyllable> {
            val marks = WORD_STAMP_REGEX.findAll(body).toList()
            if (marks.isEmpty()) return emptyList()
            data class Run(val startMs: Long, val text: String)
            val allRuns = mutableListOf<Run>()

            val firstMark = marks.first()
            val leadingText = body.substring(0, firstMark.range.first)
            if (leadingText.trim().isNotEmpty()) {
                val firstMarkMs = stampToMs(
                    firstMark.groupValues[1].toLongOrNull() ?: 0L,
                    firstMark.groupValues[2].toLongOrNull() ?: 0L,
                    firstMark.groupValues[3],
                ) - offsetMs
                val startMs = minOf(lineStartMs, firstMarkMs.coerceAtLeast(0L))
                allRuns += Run(startMs, leadingText)
            }

            marks.forEachIndexed { index, mark ->
                val until = marks.getOrNull(index + 1)?.range?.first ?: body.length
                val startMs = stampToMs(
                    mark.groupValues[1].toLongOrNull() ?: 0L,
                    mark.groupValues[2].toLongOrNull() ?: 0L,
                    mark.groupValues[3],
                ) - offsetMs
                allRuns += Run(startMs.coerceAtLeast(0L), body.substring(mark.range.last + 1, until))
            }
            val words = mutableListOf<LyricSyllable>()
            allRuns.forEachIndexed { index, run ->
                val text = decodeEntities(run.text).trim()
                if (text.isBlank()) return@forEachIndexed
                val endMs = allRuns.getOrNull(index + 1)?.startMs
                    ?: lineEndMs
                    ?: (run.startMs + 800L)
                words += LyricSyllable(
                    timeMs = run.startMs.coerceAtLeast(0L),
                    durationMs = (endMs - run.startMs).coerceAtLeast(0L),
                    text = text,
                )
            }
            return words
        }

        private val parsedLrcCache = android.util.LruCache<String, List<LyricLine>>(64)

        fun parseLrc(lrcContent: String): List<LyricLine> {
            parsedLrcCache.get(lrcContent)?.let { return it }
            data class Raw(val timeMs: Long, val body: String)
            val raws = mutableListOf<Raw>()
            var offsetMs = 0L

            for (line in lrcContent.lines()) {
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue

                val offsetMatch = OFFSET_REGEX.find(trimmed)
                if (offsetMatch != null) {
                    offsetMs = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
                    continue
                }

                val matches = TIMESTAMP_REGEX.findAll(trimmed).toList()
                if (matches.isEmpty()) continue

                val body = trimmed.replace(TIMESTAMP_REGEX, "")
                for (match in matches) {
                    val totalMs = stampToMs(
                        match.groupValues[1].toLongOrNull() ?: 0L,
                        match.groupValues[2].toLongOrNull() ?: 0L,
                        match.groupValues.getOrNull(3).orEmpty(),
                    ) - offsetMs // A positive offset shows the lyrics sooner.
                    raws += Raw(totalMs.coerceAtLeast(0L), body)
                }
            }
            raws.sortBy { it.timeMs }

            // A word-timed backing row can start while the lead is still singing, so it must not end the lead row.
            val enhancedBackground = raws.map { raw ->
                WORD_STAMP_REGEX.containsMatchIn(raw.body) &&
                    isBackgroundVocalText(raw.body.replace(WORD_STAMP_REGEX, "").trim())
            }
            val result = mutableListOf<LyricLine>()
            raws.forEachIndexed { index, raw ->
                var nextIndex = index + 1
                if (!enhancedBackground[index]) {
                    while (nextIndex < raws.size && enhancedBackground[nextIndex]) nextIndex++
                }
                val nextStart = raws.getOrNull(nextIndex)?.timeMs
                val cleanText = decodeEntities(raw.body.replace(WORD_STAMP_REGEX, "").trim())
                val words = parseWordRuns(raw.body, raw.timeMs, nextStart, offsetMs)
                // Backing vocals ride as dim rows, never bright lead rows.
                val isBg = isBackgroundVocalText(cleanText)
                val displayText = if (isBg) stripBackgroundParens(cleanText) else cleanText
                if (words.isNotEmpty()) {
                    val lineStart = minOf(raw.timeMs, words.first().timeMs)
                    // Keep the authored punctuation, with whitespace runs
                    // between stamps collapsed to single spaces.
                    val text = LyricsSanitizer.safeLineText(displayText, words.map { it.text })
                    result += LyricLine(
                        timeMs = lineStart,
                        durationMs = ((nextStart ?: (words.maxOf { it.timeMs + it.durationMs })) - lineStart).coerceAtLeast(0L),
                        text = text,
                        syllables = if (isBg) words.map { it.copy(isBackground = true) } else words,
                    )
                } else {
                    val lineDuration = if (nextStart != null && nextStart > raw.timeMs) nextStart - raw.timeMs else 0L
                    // Line-sync backing rows get one covering bg syllable so
                    // downstream renders them as dim accompaniment rows with
                    // a real focus window instead of bright lead rows.
                    val syllables = if (isBg && displayText.isNotBlank()) {
                        listOf(
                            LyricSyllable(
                                timeMs = raw.timeMs,
                                durationMs = lineDuration.takeIf { it > 0 } ?: 4000L,
                                text = displayText,
                                isBackground = true,
                            ),
                        )
                    } else emptyList()
                    result += LyricLine(
                        timeMs = raw.timeMs,
                        durationMs = lineDuration,
                        text = displayText,
                        syllables = syllables,
                    )
                }
            }

            val sorted = result.sortedBy { it.timeMs }
            parsedLrcCache.put(lrcContent, sorted)
            return sorted
        }

        fun parseEnhancedLrc(lrcContent: String): List<LyricLine> {
            val parsed = parseLrc(lrcContent)
            return parsed.takeIf { lines -> lines.any { it.hasSyllables } } ?: emptyList()
        }
    }
}
