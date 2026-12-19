package com.lastwave.app.data.companion

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToStream
import okio.Buffer
import okio.ByteString
import java.io.IOException
import java.io.OutputStream

internal fun CompanionLibrarySnapshot.uploadBatches(json: Json): Sequence<ByteString> = sequence {
    writeBatches(json, this@uploadBatches)
}

private suspend fun SequenceScope<ByteString>.writeBatches(json: Json, snapshot: CompanionLibrarySnapshot) {
    val content = snapshot.encodeBatch(json)
    if (content != null) {
        yield(content)
        return
    }

    val (first, second) = snapshot.splitBatch()
    writeBatches(json, first)
    writeBatches(json, second)
}

private fun CompanionLibrarySnapshot.splitBatch(): Pair<CompanionLibrarySnapshot, CompanionLibrarySnapshot> {
    val entries = playlists.size + likes.size + history.size
    if (entries > 1) {
        val midpoint = entries / 2
        val playlistCut = minOf(midpoint, playlists.size)
        val likeCut = minOf(midpoint - playlistCut, likes.size)
        val historyCut = midpoint - playlistCut - likeCut
        return CompanionLibrarySnapshot(
            playlists.subList(0, playlistCut), likes.subList(0, likeCut), history.subList(0, historyCut),
        ) to CompanionLibrarySnapshot(
            playlists.subList(playlistCut, playlists.size), likes.subList(likeCut, likes.size),
            history.subList(historyCut, history.size),
        )
    }

    // Desktop appends tracks to an existing playlist ID across separate requests.
    val playlist = playlists.singleOrNull()?.takeIf { it.tracks.size > 1 }
        ?: throw CompanionRequestException(413)
    val midpoint = playlist.tracks.size / 2
    return copy(playlists = listOf(playlist.copy(tracks = playlist.tracks.subList(0, midpoint)))) to
        copy(playlists = listOf(playlist.copy(tracks = playlist.tracks.subList(midpoint, playlist.tracks.size))))
}

private class BatchTooLarge : IOException()

@OptIn(ExperimentalSerializationApi::class)
private fun CompanionLibrarySnapshot.encodeBatch(json: Json): ByteString? {
    val buffer = Buffer()
    val output = object : OutputStream() {
        override fun write(value: Int) {
            if (buffer.size == LIBRARY_BODY_LIMIT.toLong()) throw BatchTooLarge()
            buffer.writeByte(value)
        }

        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            if (buffer.size + length > LIBRARY_BODY_LIMIT) throw BatchTooLarge()
            buffer.write(bytes, offset, length)
        }
    }
    return try {
        json.encodeToStream(CompanionLibrarySnapshot.serializer(), this, output)
        buffer.readByteString()
    } catch (_: BatchTooLarge) {
        buffer.clear()
        null
    }
}
