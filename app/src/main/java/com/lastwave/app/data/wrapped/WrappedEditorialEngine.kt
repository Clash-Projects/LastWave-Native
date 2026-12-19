package com.lastwave.app.data.wrapped

import java.security.MessageDigest
import java.util.Locale

/**
 * Pure local Editorial Intelligence Engine selecting a deterministic,
 * evidence-checked, witty Card 10 caption without runtime AI calls.
 */
object WrappedEditorialEngine {

    private data class SnapshotEvidence(
        val musicAge: Int?,
        val topGenre: String?,
        val normalizedGenre: String?,
        val nightShare: Double?,
        val topTrackRepeatShare: Double?,
        val artistPerTrackRatio: Double?,
        val uniqueArtists: Int,
        val totalMinutes: Int,
    )

    private data class EditorialCandidate(
        val id: String,
        val text: String,
        val layer: WrappedCaptionLayer,
        val tone: WrappedEditorialTone,
        val rankScore: Int,
        val tieHash: String,
    )

    fun selectCaption(
        snapshot: WrappedSnapshot,
        matchResult: WrappedCharacterMatchResult,
        catalog: WrappedEditorialCatalogDocument,
    ): WrappedEditorialResult {
        val character = matchResult.character
        val ev = extractEvidence(snapshot)
        val seedBase = "${snapshot.period.year}|${snapshot.totalQualifyingPlays}|${ev.topGenre.orEmpty()}|${character?.id.orEmpty()}"

        // If no character match is available, select a neutral condition-checked editorial line without inventing a character.
        if (character == null || matchResult.matchingMethod == CharacterMatchingMethod.UNAVAILABLE) {
            val neutralPool = catalog.captions.filter { cap ->
                (cap.layer == WrappedCaptionLayer.NEUTRAL || cap.layer == WrappedCaptionLayer.STATISTICAL || cap.layer == WrappedCaptionLayer.FALLBACK) &&
                    isConditionSatisfied(cap.requiredConditions, ev) &&
                    cap.text.length <= 155
            }
            val chosenNeutral = neutralPool.maxByOrNull {
                val layerScore = if (it.layer == WrappedCaptionLayer.NEUTRAL) 20 else 10
                layerScore + it.priority
            }
            return if (chosenNeutral != null) {
                WrappedEditorialResult(
                    captionId = chosenNeutral.id,
                    text = chosenNeutral.text,
                    layer = chosenNeutral.layer,
                    tone = chosenNeutral.tone,
                    editorialVersion = catalog.editorialVersion,
                    eligibleCount = neutralPool.size,
                )
            } else {
                WrappedEditorialResult(
                    captionId = "neutral_default",
                    text = "Your listening archive spoke clearly, even where catalogue details stayed off the record.",
                    layer = WrappedCaptionLayer.NEUTRAL,
                    tone = WrappedEditorialTone.CINEMATIC,
                    editorialVersion = catalog.editorialVersion,
                    eligibleCount = 0,
                )
            }
        }

        val charTagsLower = character.personalityTags.mapTo(HashSet()) { it.trim().lowercase(Locale.ROOT) }
        val candidates = ArrayList<EditorialCandidate>()

        for (cap in catalog.captions) {
            if (cap.text.isBlank() || cap.text.length > 155) continue
            if (cap.layer == WrappedCaptionLayer.NEUTRAL) continue
            if (cap.layer == WrappedCaptionLayer.CHARACTER && character.id !in cap.characterIds) continue
            if (cap.characterIds.isNotEmpty() && character.id !in cap.characterIds) continue
            if (!isConditionSatisfied(cap.requiredConditions, ev)) continue

            val tagOverlap = cap.personalityTags.count { it.trim().lowercase(Locale.ROOT) in charTagsLower }
            if (cap.layer == WrappedCaptionLayer.PERSONALITY && tagOverlap == 0) continue

            val layerWeight = when (cap.layer) {
                WrappedCaptionLayer.CHARACTER -> 100
                WrappedCaptionLayer.STATISTICAL -> 72
                WrappedCaptionLayer.GENRE -> 66
                WrappedCaptionLayer.PERSONALITY -> 52 + (tagOverlap * 8)
                WrappedCaptionLayer.TEMPLATE -> 48
                WrappedCaptionLayer.FALLBACK -> 15
                WrappedCaptionLayer.NEUTRAL -> 5
            }
            candidates += EditorialCandidate(
                id = cap.id,
                text = cap.text,
                layer = cap.layer,
                tone = cap.tone,
                rankScore = layerWeight + cap.priority + tagOverlap * 3,
                tieHash = sha256Hex("$seedBase|${cap.id}"),
            )
        }

        for (tpl in catalog.templates) {
            if (tpl.text.isBlank() || tpl.text.length > 155) continue
            if (!isConditionSatisfied(tpl.requiredConditions, ev)) continue
            val tagOverlap = tpl.personalityTags.count { it.trim().lowercase(Locale.ROOT) in charTagsLower }
            if (tpl.personalityTags.isNotEmpty() && tagOverlap == 0) continue
            candidates += EditorialCandidate(
                id = tpl.id,
                text = tpl.text,
                layer = WrappedCaptionLayer.TEMPLATE,
                tone = tpl.tone,
                rankScore = 58 + tpl.priority + tagOverlap * 4,
                tieHash = sha256Hex("$seedBase|${tpl.id}"),
            )
        }

        if (candidates.isEmpty()) {
            return WrappedEditorialResult(
                captionId = "builtin_fallback",
                text = "An unmistakable taste in music and a mild suspicion of anyone claiming shuffle is fair.",
                layer = WrappedCaptionLayer.FALLBACK,
                tone = WrappedEditorialTone.DRY_WIT,
                editorialVersion = catalog.editorialVersion,
                eligibleCount = 0,
            )
        }

        val best = candidates.maxWithOrNull(
            compareBy<EditorialCandidate> { it.rankScore }
                .thenBy { it.tieHash }
                .thenBy { it.id },
        )!!

        return WrappedEditorialResult(
            captionId = best.id,
            text = best.text,
            layer = best.layer,
            tone = best.tone,
            editorialVersion = catalog.editorialVersion,
            eligibleCount = candidates.size,
        )
    }

    internal fun isConditionSatisfied(cond: CaptionConditions, snapshot: WrappedSnapshot): Boolean =
        isConditionSatisfied(cond, extractEvidence(snapshot))

    private fun isConditionSatisfied(cond: CaptionConditions, ev: SnapshotEvidence): Boolean {
        if (cond.requireAvailableAge && ev.musicAge == null) return false
        cond.minMusicAge?.let { minAge ->
            if (ev.musicAge == null || ev.musicAge < minAge) return false
        }
        cond.maxMusicAge?.let { maxAge ->
            if (ev.musicAge == null || ev.musicAge > maxAge) return false
        }
        if (cond.requireAvailableGenre && ev.normalizedGenre == null) return false
        if (cond.genreFamilies.isNotEmpty()) {
            val userNorm = ev.normalizedGenre ?: return false
            val matches = cond.genreFamilies.any { fam ->
                val famNorm = WrappedCharacterMatcher.normalizeGenreToken(fam)
                famNorm == userNorm || WrappedCharacterMatcher.genreSimilarity(ev.topGenre.orEmpty(), mapOf(famNorm to 1.0)) >= 0.70
            }
            if (!matches) return false
        }
        cond.minNightShare?.let { minNight ->
            if (ev.nightShare == null || ev.nightShare < minNight) return false
        }
        cond.minTopTrackRepeatShare?.let { minRep ->
            if (ev.topTrackRepeatShare == null || ev.topTrackRepeatShare < minRep) return false
        }
        cond.maxTopTrackRepeatShare?.let { maxRep ->
            if (ev.topTrackRepeatShare == null || ev.topTrackRepeatShare > maxRep) return false
        }
        cond.minUniqueArtists?.let { minArtists ->
            if (ev.uniqueArtists < minArtists) return false
        }
        cond.minArtistPerTrackRatio?.let { minRatio ->
            if (ev.artistPerTrackRatio == null || ev.artistPerTrackRatio < minRatio) return false
        }
        cond.minTotalMinutes?.let { minMins ->
            if (ev.totalMinutes < minMins) return false
        }
        return true
    }

    private fun extractEvidence(snapshot: WrappedSnapshot): SnapshotEvidence {
        val age = (snapshot.musicAgeResult as? WrappedMusicAgeResult.Available)?.displayedMusicAge
        val topGenre = snapshot.genre.topGenre?.takeIf(String::isNotBlank)
        val normGenre = topGenre?.let(WrappedCharacterMatcher::normalizeGenreToken)
        val hourly = snapshot.habits?.hourlyCounts.orEmpty()
        val totalHourly = hourly.sum()
        val nightShare = if (totalHourly > 0) {
            listOf(21, 22, 23, 0, 1, 2, 3).sumOf { hourly.getOrElse(it) { 0 } }.toDouble() / totalHourly.toDouble()
        } else null
        val repeatShare = if (snapshot.totalQualifyingPlays > 0 && snapshot.topTracks.isNotEmpty()) {
            snapshot.topTracks.first().playCount.toDouble() / snapshot.totalQualifyingPlays.toDouble()
        } else null
        val ratio = if (snapshot.uniqueTracks > 0 && snapshot.uniqueArtists > 0) {
            snapshot.uniqueArtists.toDouble() / snapshot.uniqueTracks.toDouble()
        } else null

        return SnapshotEvidence(
            musicAge = age,
            topGenre = topGenre,
            normalizedGenre = normGenre,
            nightShare = nightShare,
            topTrackRepeatShare = repeatShare,
            artistPerTrackRatio = ratio,
            uniqueArtists = snapshot.uniqueArtists,
            totalMinutes = snapshot.totalMinutes,
        )
    }

    private fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.take(6).joinToString("") { "%02x".format(it) }
    }
}
