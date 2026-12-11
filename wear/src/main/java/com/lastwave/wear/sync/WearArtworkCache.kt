package com.lastwave.wear.sync

import android.content.Context
import android.net.Uri
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.Wearable
import com.lastwave.core.sync.WearPlaybackState
import com.lastwave.core.sync.WearPlaylistTracksResponse
import com.lastwave.core.sync.WearPlaylistsPayload
import com.lastwave.core.sync.WearableProtocol
import com.lastwave.wear.data.WearRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

// Selected covers and the current track must survive unrelated artwork arriving.
internal const val MAX_CACHED_ARTWORK = 100 + 1 + 24

internal class WearArtworkCache(context: Context, private val repository: WearRepository) {
    private val directory = File(context.cacheDir, "phone_artwork")
    private val dataClient = Wearable.getDataClient(context)
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    suspend fun receive(path: String, map: DataMap, payload: String) = withContext(Dispatchers.IO) {
        val artwork = when (path) {
            WearableProtocol.PATH_PLAYBACK_STATE -> {
                val state = json.decodeFromString<WearPlaybackState>(payload)
                listOfNotNull(state.artworkUrl?.let { "artwork" to it })
            }
            WearableProtocol.PATH_SYNCED_PLAYLISTS -> json.decodeFromString<WearPlaylistsPayload>(payload)
                .playlists.mapIndexedNotNull { index, item -> item.artworkUrl?.let { "art_$index" to it } }
            WearableProtocol.PATH_PLAYLIST_TRACKS_RESPONSE -> json.decodeFromString<WearPlaylistTracksResponse>(payload)
                .tracks.mapIndexedNotNull { index, track -> track.artworkUrl?.let { "art_$index" to it } }
            else -> if (path.startsWith(WearableProtocol.PATH_PLAYLIST_SNAPSHOT_PREFIX)) {
                json.decodeFromString<WearPlaylistTracksResponse>(payload).tracks
                    .mapIndexedNotNull { index, track -> track.artworkUrl?.let { "art_$index" to it } }
            } else emptyList()
        }
        mutex.withLock {
            for ((key, uri) in artwork) {
                val asset = map.getAsset(key) ?: continue
                try {
                    directory.mkdirs()
                    val digest = MessageDigest.getInstance("SHA-256")
                        .digest((asset.digest ?: uri).toByteArray()).joinToString("") { "%02x".format(it) }
                    val file = File(directory, "$digest.jpg")
                    if (!file.exists()) {
                        val response = dataClient.getFdForAsset(asset).await()
                        try {
                            val bytes = response.inputStream?.use { readArtwork(it) } ?: continue
                            file.writeBytes(bytes)
                        } finally {
                            response.release()
                        }
                    }
                    file.setLastModified(System.currentTimeMillis())
                    repository.registerArtwork(uri, Uri.fromFile(file).toString())
                } catch (error: Exception) {
                    currentCoroutineContext().ensureActive()
                }
            }
            val files = directory.listFiles().orEmpty().filter { it.isFile }
                .associateBy { Uri.fromFile(it).toString() }
            val evicted = artworkFilesToEvict(files.mapValues { it.value.lastModified() }, repository.referencedArtworkUris())
            for (uri in evicted) {
                if (repository.releaseArtwork(uri)) files[uri]?.delete()
            }
        }
    }
}

internal fun artworkFilesToEvict(files: Map<String, Long>, referenced: Set<String>, limit: Int = MAX_CACHED_ARTWORK): List<String> {
    val remaining = (limit - files.keys.count { it in referenced }).coerceAtLeast(0)
    return files.entries.filterNot { it.key in referenced }.sortedByDescending { it.value }
        .drop(remaining).map { it.key }
}

internal fun readArtwork(stream: InputStream, limit: Int = 128 * 1024): ByteArray? {
    val buffer = ByteArray(4096)
    return ByteArrayOutputStream().use { output ->
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            if (output.size() + read > limit) return null
            output.write(buffer, 0, read)
        }
        output.toByteArray().takeIf { it.isNotEmpty() }
    }
}
