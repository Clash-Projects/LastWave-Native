package com.lastwave.app.data.wrapped

import com.lastwave.app.util.ArtistHelper
import com.lastwave.app.util.cleanScrobbleMetadata
import java.text.Normalizer
import java.util.Locale

data class ResolvedTrackIdentity(
    val canonicalTrackKey: String,
    val metadataTrackKey: String,
    val canonicalArtistKey: String,
    val displayTitle: String,
    val displayArtist: String,
    val primaryArtist: String,
    val recordingMbid: String?,
    val versionQualifier: String,
)

/**
 * Conservative track and artist identity normalizer.
 * Strips YouTube noise while preserving version markers (live, acoustic, remix,
 * instrumental, remaster, cover, radio edit, extended) so distinct recordings do not merge.
 */
object WrappedIdentityResolver {
    private val whitespaceRun = Regex("\\s+")
    private val versionMarkerRegex = Regex(
        """(?i)(?:[\(\[]\s*|\s+-\s+)(live|acoustic|remix|instrumental|remaster(?:ed)?(?:\s+\d{4})?|cover|radio\s+edit|extended(?:\s+version|\s+mix)?|unplugged|demo|mono|stereo)[^\)\]]*[\)\]]?""",
    )
    private val mbidUuidRegex = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

    fun normalizeUnicode(raw: String): String =
        Normalizer.normalize(raw, Normalizer.Form.NFKC)
            .replace('\u00A0', ' ')
            .replace('\u202F', ' ')
            .replace('\u2009', ' ')
            .replace('\u2018', '\'')
            .replace('\u2019', '\'')
            .replace('\u201C', '"')
            .replace('\u201D', '"')
            .replace('\u2013', '-')
            .replace('\u2014', '-')
            .replace(whitespaceRun, " ")
            .trim()

    fun normalizeMbid(raw: String?): String? =
        raw?.trim()?.lowercase(Locale.ROOT)?.takeIf { mbidUuidRegex.matches(it) }

    fun extractVersionQualifier(cleanTitle: String): String {
        val matches = versionMarkerRegex.findAll(cleanTitle).map {
            normalizeUnicode(it.groupValues[1]).lowercase(Locale.ROOT)
        }.toList()
        return if (matches.isEmpty()) "" else matches.distinct().sorted().joinToString("+")
    }

    fun resolve(title: String, artist: String, recordingMbid: String? = null): ResolvedTrackIdentity {
        val uniTitle = normalizeUnicode(title)
        val uniArtist = normalizeUnicode(artist)
        val (cleanTitle, cleanArtist) = cleanScrobbleMetadata(uniTitle, uniArtist)
        val finalTitle = cleanTitle.ifBlank { uniTitle }.trim()
        val finalArtist = cleanArtist.ifBlank { uniArtist }.trim()
        val primary = ArtistHelper.primaryArtist(finalArtist).ifBlank { finalArtist }.trim()

        val normTitle = normalizeUnicode(finalTitle).lowercase(Locale.ROOT)
        val normPrimary = normalizeUnicode(primary).lowercase(Locale.ROOT)
        val validMbid = normalizeMbid(recordingMbid)
        // Read version markers from the raw title: cleaning strips "(Remastered)" and similar.
        val versionQualifier = extractVersionQualifier(uniTitle)
        val metaKey = if (versionQualifier.isEmpty()) "$normTitle|$normPrimary" else "$normTitle|$normPrimary|v:$versionQualifier"

        return ResolvedTrackIdentity(
            canonicalTrackKey = metaKey,
            metadataTrackKey = metaKey,
            canonicalArtistKey = normPrimary,
            displayTitle = finalTitle,
            displayArtist = finalArtist,
            primaryArtist = primary,
            recordingMbid = validMbid,
            versionQualifier = versionQualifier,
        )
    }

    /**
     * Checks whether two events can represent the same playback or canonical track.
     * Never merges recordings whose explicit version markers differ.
     */
    fun isCompatibleTrack(a: ResolvedTrackIdentity, b: ResolvedTrackIdentity): Boolean {
        if (a.versionQualifier != b.versionQualifier) return false
        if (a.metadataTrackKey == b.metadataTrackKey) return true
        if (a.recordingMbid != null && a.recordingMbid == b.recordingMbid) return true
        return false
    }
}
