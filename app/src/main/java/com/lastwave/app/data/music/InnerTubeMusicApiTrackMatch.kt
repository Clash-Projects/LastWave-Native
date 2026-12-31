package com.lastwave.app.data.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

internal suspend fun InnerTubeMusicApi.findBestMatchImpl(
        title: String,
        artist: String,
        prefetchStreams: Boolean = false,
        excludedVideoId: String? = null,
        excludedVideoIds: Set<String> = emptySet(),
        /** Catalog length of the wanted recording; favours the same cut. */
        expectedDurationMs: Long? = null,
    ): YouTubeMusicTrack {
        val cleanArtist = artist.takeUnless {
            it.equals("Unknown artist", ignoreCase = true) ||
                it.equals("Various artists", ignoreCase = true) ||
                it.equals("Unknown", ignoreCase = true)
        }.orEmpty()
        val primaryArtist = primaryArtistForMatch(cleanArtist)
        // Same title and artist can be different recordings (album vs single
        // edit); keep the runtime in the key so one never answers for the other.
        val cacheKey = "${normalize(cleanArtist)}|${normalize(title)}|${expectedDurationMs?.div(1000L) ?: ""}"
        matchCache[cacheKey]?.takeIf { it.videoId != excludedVideoId && it.videoId !in excludedVideoIds }?.let { return it }
        val searchTitle = baseTitle(title).trim().ifBlank { title.trim() }
        val coreTitle = coreSongTitle(title, cleanArtist).ifBlank { searchTitle }
        val query = listOf(searchTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
        val results = searchSongs(
            query = query,
            limit = 30,
            prefetchStreams = prefetchStreams,
        )
        val seenCandidates = LinkedHashMap<String, YouTubeMusicTrack>()
        fun remember(found: List<YouTubeMusicTrack>) {
            for (c in found) {
                if (c.videoId.isNotBlank() && c.videoId != excludedVideoId && c.videoId !in excludedVideoIds) {
                    seenCandidates.putIfAbsent(c.videoId, c)
                }
            }
        }
        remember(results)
        val isSameRecording: (YouTubeMusicTrack) -> Boolean = { candidate ->
            // Hard vetoes: a different take (live/remix/cover/sped up…), wrong
            // language, or wildly different runtime is never the same recording.
            TextMatch.isSameTake(candidate.title, title, cleanArtist, candidate.artist) &&
                !TextMatch.isSevereDurationMismatch(expectedDurationMs, candidate.durationSeconds) &&
                !SongLanguage.conflict(title, "${candidate.title} ${candidate.album.orEmpty()}")
        }
        val isCandidateMatch: (YouTubeMusicTrack) -> Boolean = { candidate ->
            isSameRecording(candidate) &&
            (maxOf(
                similarity(candidate.title, title),
                similarity(baseTitle(candidate.title), baseTitle(title)),
            ) >= 60 || TextMatch.isSafeTitleMatch(candidate.title, title, cleanArtist)) &&
                (cleanArtist.isBlank() ||
                    meaningfulArtistMatch(candidate.artist, cleanArtist) ||
                    (primaryArtist.isNotBlank() && meaningfulArtistMatch(candidate.artist, primaryArtist)) ||
                    normalize(candidate.artist).replace(" ", "").contains(normalize(cleanArtist).replace(" ", "")) ||
                    normalize(candidate.title).contains(normalize(cleanArtist)) ||
                    candidateSharesArtist(candidate, cleanArtist) ||
                    // Sources often credit the composer while YTM credits the singers.
                    TextMatch.isRuntimeConfirmedTitleMatch(candidate.title, title, expectedDurationMs, candidate.durationSeconds))
        }
        fun pick(found: Collection<YouTubeMusicTrack>): YouTubeMusicTrack? = found.asSequence()
            .filter { it.videoId.isNotBlank() && it.videoId != excludedVideoId && it.videoId !in excludedVideoIds }
            .filter(isCandidateMatch)
            .maxByOrNull { candidate -> TextMatch.matchScore(candidate, title, cleanArtist, expectedDurationMs) }
        // Only the title check is relaxed: one whole title must be a separated part of the other.
        // Shared words alone are another song (#790).
        fun pickForgiving(found: Collection<YouTubeMusicTrack>): YouTubeMusicTrack? {
            if (cleanArtist.isBlank()) return null
            val safe = found.filter {
                it.videoId.isNotBlank() && it.videoId != excludedVideoId && it.videoId !in excludedVideoIds &&
                    isSameRecording(it) && candidateSharesArtist(it, cleanArtist)
            }
            if (safe.isEmpty()) return null
            val artistWords = tokens(cleanArtist)
            fun rawParts(value: String) = value.split(TITLE_PART_REGEX)
                .map { tokens(baseTitle(it)) }
                .filter { it.isNotEmpty() }
            fun parts(value: String): List<List<String>> {
                val all = rawParts(value)
                return all.filterNot(artistWords::containsAll).ifEmpty { all }
            }
            val wanted = parts(title)
            val wantedRaw = rawParts(title)
            return safe.filter { candidate ->
                val offered = parts(candidate.title)
                val offeredRaw = rawParts(candidate.title)
                (offered.singleOrNull()?.let { it in wanted || (offeredRaw.singleOrNull() == it && it in wantedRaw) } == true) ||
                    (wanted.singleOrNull()?.let { it in offered || (wantedRaw.singleOrNull() == it && it in offeredRaw) } == true)
            }.maxByOrNull { TextMatch.matchScore(it, title, cleanArtist, expectedDurationMs) }
        }
        val baseBest = pick(results)
        // Return the strict base hit immediately unless a named version/remix is missing.
        val needsFallback = baseBest == null ||
            TextMatch.versionNames(title).any { it !in tokens(baseBest.title) }
        val fallbackLimit = if (baseBest == null) 3 else 1
        // Keep fallback searches bounded so unmatched titles fail fast instead of chaining 6+ POSTs.
        val fallbackQueries = if (!needsFallback) emptyList() else buildList {
            add(listOf(title.trim(), cleanArtist).filter { it.isNotBlank() }.joinToString(" "))
            if (coreTitle.isNotBlank() && normalize(coreTitle) != normalize(searchTitle)) {
                add(listOf(coreTitle, primaryArtist.ifBlank { cleanArtist }).filter { it.isNotBlank() }.joinToString(" "))
            }
            if (primaryArtist.isNotBlank() && normalize(primaryArtist) != normalize(cleanArtist)) {
                add(listOf(searchTitle, primaryArtist).filter { it.isNotBlank() }.joinToString(" "))
            }
            add(searchTitle)
        }.distinct().filter { it.isNotBlank() && it != query }.take(fallbackLimit)
        val fallbackBest = fallbackQueries.firstNotNullOfOrNull { fallback ->
            val found = searchSongs(query = fallback, limit = 30, prefetchStreams = prefetchStreams)
            remember(found)
            pick(found)
        } ?: if (baseBest == null) {
            // One unfiltered searchMixed pass when Songs-only search missed the track.
            val mixedQuery = listOf(searchTitle, primaryArtist.ifBlank { cleanArtist })
                .filter { it.isNotBlank() }
                .joinToString(" ")
            val found = if (mixedQuery.isNotBlank()) searchMixed(query = mixedQuery, limit = 20) else emptyList()
            remember(found)
            pick(found)
        } else null
        // Forgiving fallback: take the best playable candidate we already fetched
        // instead of failing on pipe-separated or stylized titles.
        val best = pick(listOfNotNull(fallbackBest, baseBest))
            ?: pickForgiving(seenCandidates.values)
            ?: throw IOException("No reliable YouTube Music match found for $title by $artist")
        return best.also {
            if (matchCache.size > MAX_MATCH_CACHE_ENTRIES) matchCache.clear()
            matchCache[cacheKey] = it
        }
    }

private val PRIMARY_ARTIST_FEAT_REGEX = Regex("(?i)\\s+[(\\[]?(?:feat\\.?|ft\\.?|featuring)\\b")

private val PRIMARY_ARTIST_COMMA_KEEP_REGEX = Regex("(?i),\\s*(the|and)\\b")

private val PRIMARY_ARTIST_SPLIT_REGEX = Regex("\\s*[,&]\\s*")

private val CORE_TITLE_HANDLE_REGEX = Regex("@\\w+")

private val CORE_TITLE_NOISE_REGEX = Regex("(?i)[(\\[][^)\\]]*(?:video|official|lyric|audio|visuali[sz]er|amv|\\bmv\\b|remaster|hd|4k)[^)\\]]*[)\\]]")

private val CORE_TITLE_DASH_REGEX = Regex("\\s[-–—]\\s")

private val TITLE_PART_REGEX = Regex("[|•]|//|\\s[-–—]\\s")

private val ARTIST_STOP_WORDS = setOf("the", "and", "feat", "ft", "featuring", "with")

internal fun primaryArtistForMatch(artist: String): String {
    val head = artist.substringBefore(';').trim()
    if (head.isBlank()) return ""
    val beforeFeat = PRIMARY_ARTIST_FEAT_REGEX.split(head, limit = 2).firstOrNull()?.trim().orEmpty()
    if (beforeFeat.isBlank()) return ""
    if (PRIMARY_ARTIST_COMMA_KEEP_REGEX.containsMatchIn(beforeFeat) && !beforeFeat.contains(" & ")) {
        return beforeFeat
    }
    val lower = beforeFeat.lowercase()
    if (lower == "unknown artist" || lower == "various artists" || lower == "unknown") return ""
    return PRIMARY_ARTIST_SPLIT_REGEX.split(beforeFeat, limit = 2).firstOrNull()?.trim().orEmpty()
}

private val CREDIT_SEPARATOR_REGEX = Regex("(?i)\\s*[,&;/•]\\s*|\\s+(?:x|feat\\.?|ft\\.?|featuring|with)\\s+")

/**
 * One credited name agrees: fully contained in the other side, equal once spaces go ("AR Rahman" /
 * "A. R. Rahman"), or same first name with a differently spelled surname. A shared surname alone
 * is somebody else: Arijit Singh is not Sukhwinder Singh.
 */
private fun creditsOverlap(a: String, b: String): Boolean {
    fun names(credit: String) = credit.split(CREDIT_SEPARATOR_REGEX)
        .map { name -> TextMatch.tokens(name) - ARTIST_STOP_WORDS }
        .filter { it.isNotEmpty() }
    val left = names(a)
    val right = names(b)
    val leftWords = left.flatten().toSet()
    val rightWords = right.flatten().toSet()
    return left.any(rightWords::containsAll) || right.any(leftWords::containsAll) ||
        left.any { l ->
            right.any { r ->
                l.joinToString("") == r.joinToString("") || (l.first().length >= 3 && l.first() == r.first())
            }
        }
}

internal fun meaningfulArtistMatch(candidateArtist: String, wantedArtist: String): Boolean {
    val normC = TextMatch.normalize(candidateArtist)
    val normW = TextMatch.normalize(wantedArtist)
    if (normW.isBlank() || normC.isBlank()) return false
    if (normC.contains(normW) || normW.contains(normC)) return true
    return creditsOverlap(candidateArtist, wantedArtist)
}

internal fun candidateSharesArtist(candidate: YouTubeMusicTrack, artist: String): Boolean {
    if (artist.isBlank()) return true
    val primary = primaryArtistForMatch(artist)
    val normCArtist = TextMatch.normalize(candidate.artist)
    val normCTitle = TextMatch.normalize(candidate.title)
    for (candidateArtist in listOfNotNull(artist, primary.takeIf { it.isNotBlank() })) {
        val normW = TextMatch.normalize(candidateArtist)
        if (normW.isBlank()) continue
        if (meaningfulArtistMatch(candidate.artist, candidateArtist) ||
            normCArtist.contains(normW) ||
            (normCArtist.isNotBlank() && normW.contains(normCArtist)) ||
            normCTitle.contains(normW)
        ) {
            return true
        }
    }
    // Uploads often credit the channel and name the artist in the title.
    val hay = TextMatch.tokens("${candidate.artist} ${candidate.title}")
    return artist.split(CREDIT_SEPARATOR_REGEX)
        .map { TextMatch.tokens(it) - ARTIST_STOP_WORDS }
        .any { it.isNotEmpty() && hay.containsAll(it) }
}

internal fun coreSongTitle(title: String, artist: String): String {
    val noHandle = title.replace(CORE_TITLE_HANDLE_REGEX, " ")
    val noNoise = noHandle.replace(CORE_TITLE_NOISE_REGEX, " ")
    var core = PRIMARY_ARTIST_FEAT_REGEX.split(noNoise, limit = 2).firstOrNull().orEmpty()
    val dash = CORE_TITLE_DASH_REGEX.find(core)
    if (dash != null && artist.isNotBlank()) {
        val head = core.substring(0, dash.range.first)
        val normArtist = TextMatch.normalize(artist)
        val normHead = TextMatch.normalize(head)
        if (normHead.isNotBlank() && normArtist.isNotBlank() &&
            (normArtist.contains(normHead) || normHead.contains(normArtist))
        ) {
            core = core.substring(dash.range.last + 1)
        }
    }
    return core.trim().replace(Regex("\\s+"), " ")
}

internal suspend fun InnerTubeMusicApi.findBestMatchOrNullImpl(
        title: String,
        artist: String,
        prefetchStreams: Boolean = false,
        expectedDurationMs: Long? = null,
    ): YouTubeMusicTrack? = try {
        findBestMatchImpl(title, artist, prefetchStreams, expectedDurationMs = expectedDurationMs)
    } catch (cancellation: kotlinx.coroutines.CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        null
    }

    /**
     * SimpMusic / Metrolist / ArchiveTune style broad search for downloads.
     * Same scoring as playback but across multiple query variants
     * (title+artist, title-only, base/cleaned title) so a track that plays
     * still resolves for download even when the first strict query misses.
     * Never throws (except cancellation) — returns ranked candidates,
     * best first, possibly empty.
     */

internal suspend fun InnerTubeMusicApi.findDownloadCandidatesImpl(
        title: String,
        artist: String,
        excludedVideoIds: Set<String> = emptySet(),
        limit: Int = 6,
    ): List<YouTubeMusicTrack> = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext emptyList()
        val cleanArtist = artist.takeUnless {
            it.isBlank() || it.equals("Unknown artist", ignoreCase = true)
        }.orEmpty()
        val cleanTitle = baseTitle(title).trim().ifBlank { title.trim() }
        val queries = linkedSetOf(
            listOf(title.trim(), cleanArtist).filter { it.isNotBlank() }.joinToString(" "),
            title.trim(),
            listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" "),
            cleanTitle,
        ).filter { it.isNotBlank() }.take(4)
        val merged = linkedMapOf<String, YouTubeMusicTrack>()
        for (query in queries) {
            try {
                val results = searchSongs(query = query, limit = 15, prefetchStreams = false)
                for (track in results) {
                    if (track.videoId.isBlank() || track.videoId in excludedVideoIds) continue
                    merged.putIfAbsent(track.videoId, track)
                }
            } catch (cancellation: kotlinx.coroutines.CancellationException) {
                throw cancellation
            } catch (_: Exception) {
            }
            // Enough to try: downloads resolve candidates serially, so a
            // huge list only burns the per-track budget. Ten ranked
            // candidates across the query variants is plenty.
            if (merged.size >= 10) break
        }
        if (merged.isEmpty()) return@withContext emptyList()
        val ranked = merged.values.sortedByDescending { matchScore(it, title, cleanArtist) }
        val plausible = ranked.filter { candidate ->
            // Same vetoes as playback: a failed download beats the wrong song saved offline.
            TextMatch.isSafeTitleMatch(candidate.title, title, cleanArtist) &&
                TextMatch.isSameTake(candidate.title, title, cleanArtist, candidate.artist) &&
                !SongLanguage.conflict(title, "${candidate.title} ${candidate.album.orEmpty()}") &&
                candidateSharesArtist(candidate, cleanArtist)
        }
        plausible.take(limit.coerceIn(1, 10))
    }

internal suspend fun InnerTubeMusicApi.isPlayableImpl(title: String, artist: String): Boolean =
        findBestMatchOrNullImpl(title, artist) != null

    /** Warms the cached web config (api key/version/visitor data) so the
     *  first playback's fast path can attach visitor data without an extra
     *  blocking fetch. Safe to call from a startup coroutine; never throws. */
