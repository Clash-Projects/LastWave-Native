package com.lastwave.app.data.network

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.genre.GenreResolver
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test

class ITunesArtistGenreTest {
    private val searches = mutableListOf<String>()

    /** [results] maps "entity:term" to the iTunes result objects. */
    private fun client(vararg results: Pair<String, String>, code: Int = 200) = ITunesSearchClient(
        OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url
            val search = "${url.queryParameter("entity")}:${url.queryParameter("term")}"
            searches += search
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("test")
                .body("""{"results":[${results.toMap()[search].orEmpty()}]}""".toResponseBody()).build()
        }.build(),
    )

    private fun artist(name: String, genre: String?) =
        """{"wrapperType":"artist","artistName":"$name"${genre?.let { ""","primaryGenreName":"$it"""" }.orEmpty()}}"""

    @Test
    fun onlyTheExactArtistSuppliesTheGenre() = runBlocking {
        val iTunes = client(
            "musicArtist:Radiohead" to listOf(artist("Radio Head", "Hip-Hop/Rap"), artist("Radiohead", "Alternative")).joinToString(","),
            "musicArtist:Nobody" to artist("Somebody Else", "Pop"),
        )
        assertThat(iTunes.artistGenre("Radiohead")).isEqualTo("Alternative")
        assertThat(iTunes.artistGenre("Nobody")).isNull()
    }

    @Test
    fun firstMatchingArtistWithARealGenreWins() = runBlocking {
        val iTunes = client(
            "musicArtist:Air" to listOf(artist("Air", null), artist("Air", "Music"), artist("Air", "Electronic"), artist("Air", "Jazz"))
                .joinToString(","),
        )
        assertThat(iTunes.artistGenre("Air")).isEqualTo("Electronic")
    }

    @Test
    fun creditedGuestsFallBackToTheMainArtist() = runBlocking {
        val iTunes = client("musicArtist:Mitraz" to artist("Mitraz", "Pop"))
        assertThat(iTunes.artistGenre("Mitraz, Anubhav")).isEqualTo("Pop")
        assertThat(searches).containsExactly("musicArtist:Mitraz, Anubhav", "musicArtist:Mitraz").inOrder()
    }

    @Test
    fun refusedSearchGivesNoGenre() = runBlocking {
        assertThat(client("musicArtist:Air" to artist("Air", "Electronic"), code = 403).artistGenre("Air")).isNull()
    }

    @Test
    fun songGenreComesFirstThenTheArtistsGenre() = runBlocking {
        val resolver = GenreResolver(
            client(
                "song:Creep Radiohead" to
                    """{"trackId":1,"trackName":"Creep","artistName":"Radiohead","primaryGenreName":"Rock"}""",
                "musicArtist:Radiohead" to artist("Radiohead", "Alternative"),
            ),
        )
        assertThat(resolver.resolve("Creep", "Radiohead")).isEqualTo("Rock")
        assertThat(resolver.resolve("Unreleased Demo", "Radiohead")).isEqualTo("Alternative")
    }

    @Test
    fun bestMatchPrefersTheRequestedAlbumRelease() = runBlocking {
        val iTunes = client(
            "song:Dreams Fleetwood Mac" to listOf(
                """{"trackId":1,"trackName":"Dreams","artistName":"Fleetwood Mac","collectionName":"Greatest Hits","trackTimeMillis":257000,"trackNumber":1,"releaseDate":"1988-01-01T00:00:00Z"}""",
                """{"trackId":2,"trackName":"Dreams","artistName":"Fleetwood Mac","collectionName":"Rumours","trackTimeMillis":256000,"trackNumber":7,"releaseDate":"1977-02-04T00:00:00Z"}""",
            ).joinToString(","),
        )

        val match = iTunes.searchBestMatch(
            title = "Dreams",
            artist = "Fleetwood Mac",
            durationSeconds = 257,
            album = "Rumours",
        )

        assertThat(match?.trackId).isEqualTo(2L)
        assertThat(match?.collectionName).isEqualTo("Rumours")
    }

    @Test
    fun bestMatchWithoutAlbumKeepsTheClosestDuration() = runBlocking {
        val iTunes = client(
            "song:Dreams Fleetwood Mac" to listOf(
                """{"trackId":1,"trackName":"Dreams","artistName":"Fleetwood Mac","collectionName":"Greatest Hits","trackTimeMillis":257000,"trackNumber":1,"releaseDate":"1988-01-01T00:00:00Z"}""",
                """{"trackId":2,"trackName":"Dreams","artistName":"Fleetwood Mac","collectionName":"Rumours","trackTimeMillis":256000,"trackNumber":7,"releaseDate":"1977-02-04T00:00:00Z"}""",
            ).joinToString(","),
        )

        val match = iTunes.searchBestMatch(
            title = "Dreams",
            artist = "Fleetwood Mac",
            durationSeconds = 257,
        )

        assertThat(match?.trackId).isEqualTo(1L)
    }
}
