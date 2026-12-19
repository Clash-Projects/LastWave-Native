package com.lastwave.app.data.download

import com.lastwave.app.data.network.ITunesSearchClient
import com.lastwave.app.data.network.ITunesSong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate

private val ISO_DATE_PREFIX = Regex("""^(\d{4})-(\d{2})-(\d{2})(?:$|[T\s])""")
private val YEAR_ONLY = Regex("""^(\d{4})$""")
private const val GENERIC_MUSIC_GENRE = "music"

/** Upper bound on the iTunes lookup during a download; tagging never blocks saving for long. */
internal const val ITUNES_TAG_LOOKUP_TIMEOUT_MS = 6_000L

/**
 * Track Number, Date and Genre written into downloaded audio files. Values
 * come from iTunes lookup metadata, the same source the track details sheet
 * uses for track number and release date.
 */
internal data class DownloadTagMetadata(
    val trackNumber: Int? = null,
    val date: String? = null,
    val genre: String? = null,
) {
    companion object {
        fun from(song: ITunesSong?, year: String? = null): DownloadTagMetadata {
            val date = normalizeTagDate(song?.releaseDate) ?: normalizeTagDate(year)
            val trackNumber = song?.trackNumber?.takeIf { it > 0 }
            val genre = song?.primaryGenreName
                ?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals(GENERIC_MUSIC_GENRE, ignoreCase = true) }
            return DownloadTagMetadata(trackNumber = trackNumber, date = date, genre = genre)
        }
    }
}

/**
 * Resolves tags for a finished download. Prefers iTunes' matched song genre,
 * then its artist genre, and degrades to a year-only date when the lookup
 * fails or times out. Outer cancellation is rethrown. Track number and date
 * from a matched song are kept when the optional artist genre lookup then
 * fails or times out.
 */
internal suspend fun resolveDownloadTagMetadata(
    iTunesSearchClient: ITunesSearchClient,
    title: String,
    artist: String,
    durationSeconds: Int?,
    year: String?,
    album: String? = null,
    timeoutMs: Long = ITUNES_TAG_LOOKUP_TIMEOUT_MS,
): DownloadTagMetadata {
    var matched: DownloadTagMetadata? = null
    val resolved = try {
        withTimeoutOrNull(timeoutMs) {
            val song = iTunesSearchClient.searchBestMatch(
                title = title,
                artist = artist,
                durationSeconds = durationSeconds,
                album = album,
            )
            val base = DownloadTagMetadata.from(song, year)
            matched = base
            if (base.genre != null) {
                base
            } else {
                val artistGenre = iTunesSearchClient.artistGenre(artist)
                    ?.trim()
                    ?.takeIf(String::isNotEmpty)
                base.copy(genre = artistGenre)
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
    return resolved ?: matched ?: DownloadTagMetadata.from(null, year)
}

/**
 * Normalizes iTunes release dates ("2019-04-12T07:00:00Z") and user/album
 * years into "YYYY-MM-DD" or "YYYY". Impossible calendar dates keep only the
 * year, and unrecognized text is ignored rather than written into a tag.
 */
internal fun normalizeTagDate(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return null
    ISO_DATE_PREFIX.find(value)?.let { match ->
        val year = match.groupValues[1]
        val month = match.groupValues[2].toInt()
        val day = match.groupValues[3].toInt()
        val realDate = runCatching { LocalDate.of(year.toInt(), month, day) }.isSuccess
        return if (realDate) {
            "$year-${match.groupValues[2]}-${match.groupValues[3]}"
        } else {
            year
        }
    }
    YEAR_ONLY.find(value)?.let { return it.groupValues[1] }
    return null
}

/** Four-digit year of a normalized date, or null when none is present. */
internal fun tagYear(date: String?): String? =
    date?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }

/** ID3v2.3 TDAT value (DDMM) for a full "YYYY-MM-DD" date. */
internal fun tagDayMonth(date: String?): String? {
    val value = date?.trim().orEmpty()
    if (value.length < 10) return null
    val month = value.substring(5, 7)
    val day = value.substring(8, 10)
    if (!month.all(Char::isDigit) || !day.all(Char::isDigit)) return null
    if (value[4] != '-' || value[7] != '-') return null
    return "$day$month"
}
