package com.lastwave.app.util

/**
 * Utility for splitting and handling composite multi-artist strings cleanly.
 * Handles separators such as commas, ampersands, slashes, "feat.", "ft.", "with", and "x".
 */
object ArtistHelper {
    /** The placeholders local files and imports get when they carry no artist. */
    fun isUnknownArtist(name: String): Boolean =
        name.isBlank() || name.trim().lowercase(java.util.Locale.ROOT) in setOf("unknown artist", "<unknown>")

    private val SEPARATOR_REGEX = Regex(
        "(?:\\s*,\\s*|\\s*&\\s*|\\s*;\\s*|\\s*\\/\\s*|\\s*\\+\\s*|\\s+(?:ft\\.?|feat\\.?|featuring|with|and|x|X)\\s+)",
        RegexOption.IGNORE_CASE
    )

    // Bands whose own name contains a separator ("Earth, Wind & Fire"). Without this they
    // were split into several solo artists and opened as the first member only.
    // One alternation, not one regex per band: each regex call opens an ICU matcher over JNI.
    private val BAND_NAMES = Regex(listOf(
        "Earth, Wind & Fire", "Earth, Wind and Fire", "Tyler, The Creator", "Crosby, Stills, Nash & Young",
        "Crosby, Stills & Nash", "Simon & Garfunkel", "Hall & Oates", "Florence + the Machine",
        "Mumford & Sons", "Kool & the Gang", "Sly & the Family Stone", "AC/DC", "Guns N' Roses",
        "Of Monsters and Men", "Brooks & Dunn", "Bob Marley & The Wailers", "Echo & the Bunnymen",
        "Huey Lewis and the News", "Hootie & the Blowfish", "Years & Years", "Coheed and Cambria",
    ).joinToString("|") { Regex.escape(it) }, RegexOption.IGNORE_CASE)
    private val BAND_PLACEHOLDER = Regex("\u0000(\\d+)\u0000")

    // Matches "973 plays", "3.4K plays", "15M listens", "15 ml listens",
    // "15 mln listeners", "2.3M monthly listeners", "10K subscribers", etc.
    // Suffix covers K/M/B/T plus long "mln"/"mil"/"mn"/"ml" abbreviations
    // seen in localized YouTube Music / Last.fm counters.
    private val STAT_PATTERN = Regex(
        """^[\d.,\s]+(?:(?:mln|mil|mn|ml)|[kKmMbBtT])?\s*(?:monthly\s+)?(?:plays?|views?|streams?|listens?|listeners?|scrobbles?|tracks?|songs?|subscribers?|followers?|fans?)$""",
        RegexOption.IGNORE_CASE
    )

    private val NUMBER_PREFIX = Regex("""^[\d.,\s]+(?:(?:mln|mil|mn|ml)|[kKmMbBtT])?$""")
    private val WHITESPACE_RUN = Regex("\\s+")
    private val DURATION = Regex("""^\d{1,3}:\d{2}(?::\d{2})?$""")
    val YEAR = Regex("""^(19|20)\d{2}$""")

    // "Track 16" / "Song 5" / "Side A - Track 3" style labels that InnerTube
    // sometimes exposes in the artist flex column for album tracks.
    private val TRACK_LABEL_PATTERN = Regex(
        """^(?:side\s+[a-z\d]+\s*[\u2022\u00B7\-–]?\s*)?(?:track|song|part|no\.?|n\u00B0|#)\s*\d+\s*$""",
        RegexOption.IGNORE_CASE
    )

    // Counter words YouTube Music prints in place of an artist, per UI language.
    // English and French were covered first; the other languages leaked the whole
    // counter into the artist field, so an album row read "7,2 Mln riproduzioni •
    // Track 1" and a download searched for that string instead of the artist
    // (issue #991). CJK/Korean/Hindi counters have no spaces, so they are matched
    // as substrings of the lowered text like the rest.
    private val LOCALIZED_STAT_WORDS = listOf(
        // Italian
        "riproduzion", "visualizzazion", "ascoltator", "iscritt",
        // Spanish
        "reproduccion", "visualizacion", "oyentes", "suscriptor", "seguidor",
        // Portuguese
        "reproduç", "reproduc", "visualizaç", "visualizac", "ouvintes", "inscritos",
        // German
        "wiedergabe", "aufruf", "hörer", "abonnent",
        // Dutch
        "weergave", "keer bekeken", "abonnee", "luisteraar",
        // Polish
        "wyświetle", "wyswietle", "odsłon", "odslon", "słuchacz", "subskrybent",
        // Russian
        "просмотр", "прослушиван", "подписчик", "слушател",
        // Turkish
        "görüntüle", "goruntule", "dinlenme", "abone", "takipçi",
        // Indonesian / Malay
        "pemutaran", "tayangan", "pendengar", "pelanggan",
        // Japanese / Korean / Chinese
        "回再生", "回視聴", "再生回数", "회 재생", "조회수", "次播放", "次观看", "播放次数",
        // Hindi
        "बार सुना", "व्यूज़",
    )

    /**
     * Detects strings like "973 plays", "3.4K plays", "4.1K views", "15M listens",
     * "15 ml listens", "2.3M monthly listeners", "10K subscribers", "Track 16"
     * that InnerTube / YouTube Music sometimes exposes in place of an artist.
     */
    fun isPlayCountOrStat(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        // Normalize exotic spaces (NBSP, narrow NBSP, thin space) so localized
        // counters match the ASCII patterns below.
        val normalized = raw.trim()
            .replace('\u00A0', ' ')
            .replace('\u202F', ' ')
            .replace('\u2009', ' ')
            .replace(WHITESPACE_RUN, " ")
            .trim().trim('\u2022', '\u00B7', '-', '\u2013', '\u2014', ',').trim()
        if (normalized.isBlank()) return false
        val trimmed = normalized
        if (STAT_PATTERN.matches(trimmed)) return true
        if (TRACK_LABEL_PATTERN.matches(trimmed)) return true
        val lower = trimmed.lowercase()
        // Any counter phrase with a numeric prefix is a stat, even with extra
        // words ("monthly", locale suffixes) the strict regex above missed.
        // This is what previously leaked counters through as artist names.
        val hasStatWord = lower.contains("play") ||
            lower.contains("view") ||
            lower.contains("stream") ||
            lower.contains("listen") ||
            lower.contains("scrobbl") ||
            lower.contains("subscrib") ||
            lower.contains("follow") ||
            lower.contains("monthly") ||
            // YouTube answers in the app's language: "44 k lectures", "1,2 M de vues".
            lower.contains("lecture") || lower.contains(" vue") ||
            lower.contains("écoute") || lower.contains("abonné") ||
            lower.contains(" fan") || lower == "fans" || lower.endsWith(" fans") ||
            lower.endsWith(" songs") || lower.endsWith(" song") ||
            lower.endsWith(" tracks") || lower.endsWith(" track")
        if (hasStatWord) {
            // Starts with a number ("15 ...", "3.4K ...", "1,234 ...") -> stat.
            if (trimmed.first().isDigit()) return true
            // Ends with a stat word and the prefix before it is numeric
            // ("15 ml listens" -> prefix "15 ml" is numeric+suffix).
            val withoutLastWord = trimmed.substringBeforeLast(' ').trim()
                .removeSuffix("ly").trim()
            if (withoutLastWord.isNotBlank()) {
                val prefixCandidate = if (lower.endsWith("listeners") || lower.endsWith("listener") ||
                    lower.endsWith("listens") || lower.endsWith("listen")
                ) {
                    // Strip optional "monthly" so "15M monthly" -> "15M".
                    withoutLastWord.removeSuffix("monthly").removeSuffix("Monthly")
                        .removeSuffix("MONTHLY").trim()
                } else {
                    withoutLastWord
                }
                if (prefixCandidate.matches(NUMBER_PREFIX)) return true
                if (prefixCandidate.firstOrNull()?.isDigit() == true &&
                    prefixCandidate.split(' ', '\u00A0').any { it.firstOrNull() in '0'..'9' }
                ) {
                    return true
                }
            } else if (lower.contains("monthly") || lower.contains("listen") ||
                lower.contains("subscrib") || lower.contains("follow")
            ) {
                return true
            }
        }
        // Localized counters ("7,2 Mln riproduzioni", "1,2万回再生", "조회수 1.2억회").
        // A counter always carries a number; real artists that start or end with
        // digits ("21 Savage", "Blink-182", "6ix9ine") carry none of these words.
        if (trimmed.any(Char::isDigit) && LOCALIZED_STAT_WORDS.any { it in lower }) return true
        // Durations ("3:45") and years ("2024") are never artists here.
        if (trimmed.matches(DURATION)) return true
        if (trimmed.matches(YEAR)) return true
        return false
    }

    // Release-type labels YouTube Music writes into the album byline and the
    // list subtitles, per UI language, mapped to the canonical value the rest of
    // the app compares against. They are not artists: #733 showed the album
    // artist replaced by "Álbum" (pt-BR), which also broke "Go to artist", and
    // the release type stayed null on every non-English page.
    private val RELEASE_TYPE_BY_LABEL = mapOf(
        // English
        "album" to "Album", "albums" to "Album", "compilation" to "Compilation",
        "compilations" to "Compilation", "sampler" to "Compilation",
        "single" to "Single", "singles" to "Single", "ep" to "EP", "e.p." to "EP",
        "eps" to "EP", "extended play" to "EP",
        "playlist" to "Playlist", "playlists" to "Playlist",
        // Romance
        "álbum" to "Album", "álbumes" to "Album", "álbuns" to "Album",
        "sencillo" to "Single", "sencillos" to "Single", "recopilatorio" to "Compilation",
        "lista de reproducción" to "Playlist", "lista de reprodução" to "Playlist",
        "playlista" to "Playlist",
        // Turkish
        "albüm" to "Album", "albümler" to "Album", "albumler" to "Album",
        "tekli" to "Single", "tekliler" to "Single", "single'lar" to "Single",
        "çalma listesi" to "Playlist",
        // Slavic
        "альбом" to "Album", "альбомы" to "Album", "сингл" to "Single",
        "сборник" to "Compilation", "kompilacja" to "Compilation", "singiel" to "Single",
        // CJK
        "アルバム" to "Album", "シングル" to "Single", "プレイリスト" to "Playlist",
        "앨범" to "Album", "싱글" to "Single", "재생목록" to "Playlist",
        "专辑" to "Album", "專輯" to "Album", "单曲" to "Single", "單曲" to "Single",
        "歌单" to "Playlist", "歌單" to "Playlist",
        // Arabic / Hindi
        "ألبوم" to "Album", "قائمة التشغيل" to "Playlist", "एल्बम" to "Album",
    )

    /**
     * Canonical release type ("Album", "Single", "EP", "Playlist", "Compilation")
     * for a localized label, or null when the text is not a label. Exact match
     * only, so "Singles Only" or "Album Rock" stay names.
     */
    fun canonicalReleaseType(raw: String?): String? {
        val value = raw?.trim()?.lowercase() ?: return null
        val cleaned = value.trim('\u2022', '\u00B7', ',', ' ').trim()
        if (cleaned.isBlank()) return null
        return RELEASE_TYPE_BY_LABEL[cleaned] ?: RELEASE_TYPE_BY_LABEL[cleaned.removeSuffix(".")]
    }

    /**
     * True when the text is a release-type label ("Album", "Álbum", "Albüm",
     * "EP", "Single", "Playlist", …) rather than a name.
     */
    fun isReleaseTypeLabel(raw: String?): Boolean = canonicalReleaseType(raw) != null

    /**
     * Artist segment of an album header byline, e.g. "Sfera Ebbasta • Album • 2020"
     * or "Álbum • 2020". The byline lists the artist first and then the release
     * type, the year, the track count and the duration; the artist is the text
     * before the first separator, minus anything that is a label rather than a
     * name. Returns null when there is no artist text, so the caller can fall
     * back to the facepile or the page it was opened from (#733).
     */
    fun albumArtistFromByline(texts: List<String>): String? {
        val segment = texts.map { it.trim() }.takeWhile { text ->
            text.isNotEmpty() &&
                text != "\u2022" && text != "\u00B7" &&
                !text.matches(YEAR) &&
                !isReleaseTypeLabel(text) &&
                !text.contains("song", ignoreCase = true) &&
                !text.contains("min", ignoreCase = true)
        }
        val artist = segment
            .filter { it.isNotBlank() && it != "," && it != "&" }
            .joinToString(", ")
            .trim()
        return artist.takeIf { it.isNotBlank() }
    }

    /**
     * Splits multi-artist strings (e.g. "Arijit Singh, Badshah", "Alan Walker feat. Au/Ra", "Drake & 21 Savage")
     * into clean, individual artist names.
     */
    fun splitArtists(rawArtist: String?): List<String> {
        if (rawArtist.isNullOrBlank()) return emptyList()
        splitCache[rawArtist]?.let { return it }
        if (splitCache.size >= SPLIT_CACHE_MAX) splitCache.clear()
        return splitUncached(rawArtist).also { splitCache[rawArtist] = it }
    }

    // The feed build re-splits the same few hundred artist strings thousands of times per
    // load (scoring, diversify, mixes); that regex work was a third of all background CPU
    // while navigating and ran during screen transitions.
    // shortcut: cleared wholesale when full, upgrade to an LRU if real libraries overflow it.
    private const val SPLIT_CACHE_MAX = 4096
    private val splitCache = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    private fun splitUncached(rawArtist: String): List<String> {
        if (isPlayCountOrStat(rawArtist)) return emptyList()
        val trimmed = rawArtist.trim()
        val bands = ArrayList<String>()
        val masked = BAND_NAMES.replace(trimmed) { bands.add(it.value); "\u0000${bands.lastIndex}\u0000" }
        val parts = masked.split(SEPARATOR_REGEX)
            .map { it.trim().trim(',', '&', '/', ';').trim() }
            .map { part -> BAND_PLACEHOLDER.replace(part) { bands[it.groupValues[1].toInt()] } }
            .filter { it.isNotBlank() && !isPlayCountOrStat(it) }
            .distinct()
        return if (parts.isNotEmpty()) parts else listOf(trimmed)
    }

    /**
     * Returns the primary / first artist from a composite string.
     */
    fun primaryArtist(rawArtist: String?): String = splitArtists(rawArtist).firstOrNull().orEmpty()
}
