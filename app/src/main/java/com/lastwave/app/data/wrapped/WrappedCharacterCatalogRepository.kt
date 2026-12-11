package com.lastwave.app.data.wrapped

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

private const val TAG = "WrappedCharacterCatalog"
private const val CHARACTER_ASSET_NAME = "wrapped_character_catalog.json"
private const val EDITORIAL_ASSET_NAME = "wrapped_editorial_captions.json"
private val VALID_TMDB_PATH_REGEX = Regex("""^/[A-Za-z0-9_.\-]+$""")

data class ValidatedCatalogLoad(
    val catalogVersion: Int,
    val tmdbImageBaseUrl: String,
    val totalEntries: Int,
    val validatedCharacters: List<WrappedCharacterProfile>,
    val excludedMissingAgeCount: Int,
    val rejectedEntryCount: Int,
)

data class WrappedCatalogBundle(
    val characters: ValidatedCatalogLoad,
    val editorial: WrappedEditorialCatalogDocument,
)

/**
 * Loads and validates the offline-packaged live-action character catalog and
 * local editorial caption catalog once per session without network dependency.
 */
@Singleton
class WrappedCharacterCatalogRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val mutex = Mutex()
    @Volatile
    private var cachedBundle: WrappedCatalogBundle? = null

    suspend fun loadBundle(): WrappedCatalogBundle = mutex.withLock {
        cachedBundle?.let { return@withLock it }
        val loaded = withContext(Dispatchers.IO) {
            val charRaw = runCatching {
                context.assets.open(CHARACTER_ASSET_NAME).bufferedReader().use { it.readText() }
            }.onFailure {
                Log.w(TAG, "Failed reading $CHARACTER_ASSET_NAME (${it.javaClass.simpleName})")
            }.getOrNull()

            val edRaw = runCatching {
                context.assets.open(EDITORIAL_ASSET_NAME).bufferedReader().use { it.readText() }
            }.onFailure {
                Log.w(TAG, "Failed reading $EDITORIAL_ASSET_NAME (${it.javaClass.simpleName})")
            }.getOrNull()

            WrappedCatalogBundle(
                characters = parseAndValidateCharacterCatalog(charRaw),
                editorial = parseAndValidateEditorialCatalog(edRaw),
            )
        }
        cachedBundle = loaded
        loaded
    }

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
        private val forbiddenAnimatedTokens = listOf("anime", "animated", "cartoon", "voice actor")

        fun parseAndValidateCharacterCatalog(rawJson: String?): ValidatedCatalogLoad {
            if (rawJson.isNullOrBlank()) {
                return ValidatedCatalogLoad(
                    catalogVersion = 0,
                    tmdbImageBaseUrl = "https://image.tmdb.org/t/p/",
                    totalEntries = 0,
                    validatedCharacters = emptyList(),
                    excludedMissingAgeCount = 0,
                    rejectedEntryCount = 0,
                )
            }
            val doc = runCatching {
                json.decodeFromString<WrappedCharacterCatalogDocument>(rawJson)
            }.getOrNull() ?: return ValidatedCatalogLoad(
                catalogVersion = 0,
                tmdbImageBaseUrl = "https://image.tmdb.org/t/p/",
                totalEntries = 0,
                validatedCharacters = emptyList(),
                excludedMissingAgeCount = 0,
                rejectedEntryCount = 0,
            )

            val seenIds = HashSet<String>(doc.characters.size)
            val seenPairs = HashSet<String>(doc.characters.size)
            val valid = ArrayList<WrappedCharacterProfile>(doc.characters.size)
            var excludedMissingAge = 0
            var rejected = 0

            for (entry in doc.characters) {
                val id = entry.id.trim()
                val name = entry.name.trim()
                val title = entry.appearance.title.trim()
                val actor = entry.actor.name.trim()
                if (id.isBlank() || name.isBlank() || title.isBlank() || actor.isBlank()) {
                    rejected++
                    continue
                }
                if (entry.validationStatus == CharacterValidationStatus.EXCLUDED) {
                    rejected++
                    continue
                }
                if (!seenIds.add(id)) {
                    rejected++
                    continue
                }
                val pairKey = "${name.lowercase(Locale.ROOT)}|${title.lowercase(Locale.ROOT)}"
                if (!seenPairs.add(pairKey)) {
                    rejected++
                    continue
                }
                val textBlob = "$name $title $actor".lowercase(Locale.ROOT)
                if (forbiddenAnimatedTokens.any { it in textBlob }) {
                    rejected++
                    continue
                }

                // Sanitize invalid age bounds cleanly instead of trusting out-of-range ages.
                val rawAge = entry.age
                val sanitizedAge = if (rawAge.confidence != CharacterAgeConfidence.UNKNOWN) {
                    val minAge = rawAge.min
                    val maxAge = rawAge.max
                    if (minAge != null && maxAge != null &&
                        minAge >= WrappedMusicAgeConfig.MIN_DISPLAYED_AGE &&
                        maxAge <= WrappedMusicAgeConfig.MAX_DISPLAYED_AGE &&
                        minAge <= maxAge
                    ) {
                        rawAge
                    } else {
                        CharacterAgeRange(min = null, max = null, confidence = CharacterAgeConfidence.UNKNOWN, source = null)
                    }
                } else {
                    rawAge
                }
                if (!sanitizedAge.isCredible) {
                    excludedMissingAge++
                }

                // Keep only validated TMDB relative image paths or safe HTTPS URLs.
                val cleanArtwork = entry.artwork.copy(
                    profilePaths = entry.artwork.profilePaths.filter(::isValidArtworkRef),
                    backdropPaths = entry.artwork.backdropPaths.filter(::isValidArtworkRef),
                    stillPaths = entry.artwork.stillPaths.filter(::isValidArtworkRef),
                )

                valid += entry.copy(
                    id = id,
                    name = name,
                    appearance = entry.appearance.copy(title = title),
                    actor = entry.actor.copy(name = actor),
                    age = sanitizedAge,
                    artwork = cleanArtwork,
                )
            }

            return ValidatedCatalogLoad(
                catalogVersion = doc.catalogVersion,
                tmdbImageBaseUrl = doc.tmdbImageBaseUrl.ifBlank { "https://image.tmdb.org/t/p/" },
                totalEntries = doc.characters.size,
                validatedCharacters = valid,
                excludedMissingAgeCount = excludedMissingAge,
                rejectedEntryCount = rejected,
            )
        }

        fun parseAndValidateEditorialCatalog(rawJson: String?): WrappedEditorialCatalogDocument {
            if (rawJson.isNullOrBlank()) return WrappedEditorialCatalogDocument()
            val doc = runCatching {
                json.decodeFromString<WrappedEditorialCatalogDocument>(rawJson)
            }.getOrNull() ?: return WrappedEditorialCatalogDocument()

            val seenCaptionIds = HashSet<String>(doc.captions.size)
            val cleanCaptions = doc.captions.filter { cap ->
                cap.id.isNotBlank() &&
                    cap.text.isNotBlank() &&
                    cap.text.length <= 155 &&
                    seenCaptionIds.add(cap.id)
            }
            val seenTplIds = HashSet<String>(doc.templates.size)
            val cleanTemplates = doc.templates.filter { tpl ->
                tpl.id.isNotBlank() &&
                    tpl.text.isNotBlank() &&
                    tpl.text.length <= 155 &&
                    seenTplIds.add(tpl.id)
            }
            return doc.copy(captions = cleanCaptions, templates = cleanTemplates)
        }

        fun isValidArtworkRef(path: String): Boolean {
            val trimmed = path.trim()
            if (trimmed.isBlank()) return false
            return VALID_TMDB_PATH_REGEX.matches(trimmed) || trimmed.startsWith("https://")
        }
    }
}
