package com.lastwave.app.data.wrapped

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Test

class WrappedCharacterCatalogTest {

    @Test
    fun validatesSchemaFiltersDuplicatesBadAgesBadArtworkAndAnimatedCharacters() {
        val raw = """
        {
          "catalogVersion": 3,
          "schemaVersion": 1,
          "tmdbImageBaseUrl": "https://image.tmdb.org/t/p/",
          "characters": [
            {
              "id": "tony_stark",
              "name": "Tony Stark",
              "category": "HOLLYWOOD_CINEMA",
              "appearance": { "title": "Iron Man", "releaseYear": 2008, "mediaType": "MOVIE", "tmdbId": 1726 },
              "actor": { "name": "Robert Downey Jr.", "tmdbPersonId": 3223 },
              "age": { "min": 38, "max": 41, "confidence": "ESTIMATED" },
              "personalityTags": ["witty", "analytical"],
              "genreAffinities": { "classic rock": 1.0 },
              "artwork": { "provider": "TMDB", "profilePaths": ["/5qHNjhtjMD4YWH3UP0rm4tKwxCL.jpg", "bad path"], "backdropPaths": ["not-a-path"], "stillPaths": [] },
              "validationStatus": "VALIDATED"
            },
            {
              "id": "tony_stark",
              "name": "Tony Stark Duplicate ID",
              "category": "HOLLYWOOD_CINEMA",
              "appearance": { "title": "Avengers", "releaseYear": 2012, "mediaType": "MOVIE" },
              "actor": { "name": "Robert Downey Jr." },
              "age": { "min": 40, "max": 42, "confidence": "ESTIMATED" },
              "validationStatus": "VALIDATED"
            },
            {
              "id": "goku_anime",
              "name": "Son Goku",
              "category": "INTERNATIONAL_CINEMA_TV",
              "appearance": { "title": "Dragon Ball Anime", "releaseYear": 1986, "mediaType": "TV" },
              "actor": { "name": "Voice Actor" },
              "age": { "min": 25, "max": 35, "confidence": "ESTIMATED" },
              "validationStatus": "VALIDATED"
            },
            {
              "id": "bad_age_char",
              "name": "Minor Hero",
              "category": "WESTERN_TV",
              "appearance": { "title": "Some Show", "releaseYear": 2020, "mediaType": "TV" },
              "actor": { "name": "Actor A" },
              "age": { "min": 14, "max": 16, "confidence": "CANONICAL" },
              "validationStatus": "VALIDATED"
            },
            {
              "id": "unknown_age_char",
              "name": "Mystery Role",
              "category": "INDIAN_CINEMA",
              "appearance": { "title": "Classic Film", "releaseYear": 1995, "mediaType": "MOVIE" },
              "actor": { "name": "Actor B" },
              "age": { "confidence": "UNKNOWN" },
              "validationStatus": "NEEDS_ARTWORK"
            }
          ]
        }
        """.trimIndent()

        val loaded = WrappedCharacterCatalogRepository.parseAndValidateCharacterCatalog(raw)
        assertThat(loaded.catalogVersion).isEqualTo(3)
        assertThat(loaded.totalEntries).isEqualTo(5)
        assertThat(loaded.rejectedEntryCount).isEqualTo(2) // duplicate ID + anime entry
        assertThat(loaded.validatedCharacters.map { it.id })
            .containsExactly("tony_stark", "bad_age_char", "unknown_age_char")
        // Out-of-bounds age sanitized to UNKNOWN cleanly and counted in excludedMissingAgeCount
        assertThat(loaded.excludedMissingAgeCount).isEqualTo(2)
        val stark = loaded.validatedCharacters.first()
        assertThat(stark.artwork.profilePaths).containsExactly("/5qHNjhtjMD4YWH3UP0rm4tKwxCL.jpg")
        assertThat(stark.artwork.backdropPaths).isEmpty()
    }

    @Test
    fun packagedCharacterAndEditorialAssetsLoadCleanlyWhenPresent() {
        val charFile = listOf(
            File("src/main/assets/wrapped_character_catalog.json"),
            File("app/src/main/assets/wrapped_character_catalog.json"),
        ).firstOrNull { it.exists() }
        val edFile = listOf(
            File("src/main/assets/wrapped_editorial_captions.json"),
            File("app/src/main/assets/wrapped_editorial_captions.json"),
        ).firstOrNull { it.exists() }

        if (charFile != null) {
            val loaded = WrappedCharacterCatalogRepository.parseAndValidateCharacterCatalog(charFile.readText())
            assertThat(loaded.catalogVersion).isAtLeast(1)
            assertThat(loaded.validatedCharacters).isNotEmpty()
            assertThat(loaded.rejectedEntryCount).isEqualTo(0)
        }
        if (edFile != null) {
            val loadedEd = WrappedCharacterCatalogRepository.parseAndValidateEditorialCatalog(edFile.readText())
            assertThat(loadedEd.personalityProfiles.size).isAtLeast(30)
            assertThat(loadedEd.captions).isNotEmpty()
            assertThat(loadedEd.captions.all { it.text.length <= 155 }).isTrue()
        }
    }
}
