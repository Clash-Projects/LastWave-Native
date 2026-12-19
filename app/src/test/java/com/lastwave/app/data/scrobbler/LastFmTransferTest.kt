package com.lastwave.app.data.scrobbler

import com.google.common.truth.Truth.assertThat
import java.io.StringReader
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Test

class LastFmTransferTest {
    private val now = 1_800_000_000L
    private val mbid = "1c216af5-1ea9-4b7e-9046-a9ed1eb43476"

    private fun row(
        uts: String = "1796171983", artist: String = "Oberhofer", track: String = "Sea Of Dreams",
        album: String = "Chronovision", artistMbid: String = "", albumMbid: String = "", trackMbid: String = "",
    ) = mapOf("uts" to uts, "artist" to artist, "artist_mbid" to artistMbid, "album" to album,
        "album_mbid" to albumMbid, "track" to track, "track_mbid" to trackMbid)

    private fun parse(listen: String) = Json.parseToJsonElement(listen).jsonObject
    private fun JsonObject.metadata() = getValue("track_metadata").jsonObject
    private fun JsonObject.info() = metadata().getValue("additional_info").jsonObject

    @Test fun csvRoundTripsQuotesCommasAndLineBreaks() = runBlocking {
        val values = listOf("1796171983", "A, \"quoted\" artist", "", "line\nbreak")
        val text = csvLine(LASTFM_EXPORT_COLUMNS.take(4)) + csvLine(values) + "\r\n"
        val rows = mutableListOf<List<String>>()
        readCsv(StringReader(text)) { rows += it }
        assertThat(rows).containsExactly(LASTFM_EXPORT_COLUMNS.take(4), values).inOrder()
    }

    @Test fun buildsImportListenWithMetadataAndValidMbidsOnly() {
        val listen = parse(importListen(row(artistMbid = mbid, albumMbid = "not-a-uuid", trackMbid = mbid), now)!!)
        assertThat(listen.keys).containsExactly("listened_at", "track_metadata")
        assertThat(listen.getValue("listened_at").jsonPrimitive.long).isEqualTo(1796171983L)
        assertThat(listen.metadata().getValue("artist_name").jsonPrimitive.content).isEqualTo("Oberhofer")
        assertThat(listen.metadata().getValue("track_name").jsonPrimitive.content).isEqualTo("Sea Of Dreams")
        assertThat(listen.metadata().getValue("release_name").jsonPrimitive.content).isEqualTo("Chronovision")
        assertThat(listen.info().getValue("submission_client").jsonPrimitive.content).isEqualTo("LastWave")
        assertThat(listen.info().getValue("artist_mbids").jsonArray.map { it.jsonPrimitive.content }).containsExactly(mbid)
        assertThat(listen.info().getValue("track_mbid").jsonPrimitive.content).isEqualTo(mbid)
        assertThat(listen.info()).doesNotContainKey("release_mbid")
    }

    @Test fun omitsBlankAlbumAndStripsNulls() {
        val listen = parse(importListen(row(album = "  ", track = "So\u0000ng "), now)!!)
        assertThat(listen.metadata()).doesNotContainKey("release_name")
        assertThat(listen.metadata().getValue("track_name").jsonPrimitive.content).isEqualTo("Song")
    }

    @Test fun rejectsListensListenBrainzWouldRefuse() {
        assertThat(importListen(row(artist = " "), now)).isNull()
        assertThat(importListen(row(track = ""), now)).isNull()
        assertThat(importListen(row(uts = ""), now)).isNull()
        assertThat(importListen(row(uts = "abc"), now)).isNull()
        assertThat(importListen(row(uts = (LB_LISTEN_MINIMUM_TS - 1).toString()), now)).isNull()
        assertThat(importListen(row(uts = now.toString()), now)).isNull()
        assertThat(importListen(row(track = "x".repeat(LB_MAX_LISTEN_BYTES)), now)).isNull()
    }

    @Test fun payloadIsImportTypeAndFitsServerSizeRule() {
        val listens = List(LB_MAX_LISTENS_PER_REQUEST) { importListen(row(track = "x".repeat(9_500)), now)!! }
        val payload = importPayload(listens)
        val root = Json.parseToJsonElement(payload).jsonObject
        assertThat(root.getValue("listen_type").jsonPrimitive.content).isEqualTo("import")
        assertThat((root.getValue("payload") as JsonArray).size).isEqualTo(LB_MAX_LISTENS_PER_REQUEST)
        assertThat(payload.toByteArray().size).isAtMost(listens.size * 10_240)
        val single = importPayload(listOf(importListen(row(track = "x".repeat(9_700)), now)!!))
        assertThat(single.toByteArray().size).isAtMost(10_240)
    }

    private fun authorizationError(reason: String?, code: Int = 401): String =
        transferAuthorizationError(ApiResponse(code, reason?.let {
            kotlinx.serialization.json.buildJsonObject { put("error", kotlinx.serialization.json.JsonPrimitive(it)) }
        }))

    @Test fun validTokenRejectionExplainsRequiredEmailVerification() {
        val message = authorizationError("The listens were rejected because your MetaBrainz account does not have a verified email address.")
        assertThat(message).contains("https://metabrainz.org/profile")
        assertThat(message).doesNotContain("Reconnect")
    }

    @Test fun pausedAccountRejectionDoesNotAskForAnotherToken() {
        val message = authorizationError("User account is paused and is currently not accepting listens.")
        assertThat(message).contains("paused")
        assertThat(message).contains("https://metabrainz.org/contact")
        assertThat(message).doesNotContain("Reconnect")
    }

    @Test fun phoneCopyKeepsDateAndAlbumAndSkipsIncompleteRows() {
        val listen = phoneListen(row(), "Listener")!!
        assertThat(listen.title).isEqualTo("Sea Of Dreams")
        assertThat(listen.album).isEqualTo("Chronovision")
        assertThat(listen.listenedAtMillis).isEqualTo(1_796_171_983_000L)
        assertThat(listen.source).isEqualTo("lastfm")
        assertThat(listen.sourceAccount).isEqualTo("listener")
        assertThat(phoneListen(row(uts = ""), "listener")).isNull()
        assertThat(phoneListen(row(artist = " "), "listener")).isNull()
        assertThat(phoneListen(row(track = ""), "listener")).isNull()
    }

    @Test fun revokedTokenStillAsksToReconnect() {
        assertThat(authorizationError("Invalid authorization token.")).contains("Reconnect ListenBrainz")
    }

    @Test fun unknownAuthorizationRejectionDoesNotClaimTheTokenExpired() {
        for (code in listOf(401, 403)) {
            assertThat(authorizationError(null, code)).contains("HTTP $code")
            assertThat(authorizationError(null, code)).doesNotContain("Reconnect")
        }
    }
}
