@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.lastwave.app.ui.playlist

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.lastwave.app.R
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.LocalAudioFormats
import java.io.File

internal fun checkAudioPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, requiredAudioPermission()) == PackageManager.PERMISSION_GRANTED

internal fun requiredAudioPermission(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

internal fun sortLocalTracks(
    tracks: List<GeneratedTrack>,
    mode: LocalSortMode,
    ascending: Boolean,
    addedOrder: Map<String, Long>,
): List<GeneratedTrack> {
    val comparator: Comparator<LocalSortKey> = when (mode) {
        LocalSortMode.TITLE -> compareBy<LocalSortKey>({ it.name }, { it.artist })
        LocalSortMode.ARTIST -> compareBy<LocalSortKey>({ it.artist }, { it.name })
        LocalSortMode.ALBUM -> compareBy<LocalSortKey>(
            { it.album },
            { it.track.discNumber ?: Int.MAX_VALUE },
            { it.track.trackNumber ?: Int.MAX_VALUE },
            { it.name },
        )
        LocalSortMode.TRACK_NUMBER -> compareBy<LocalSortKey>(
            { it.track.discNumber ?: Int.MAX_VALUE },
            { it.track.trackNumber ?: Int.MAX_VALUE },
            { it.name },
        )
        LocalSortMode.DURATION -> compareBy<LocalSortKey>({ it.track.durationMs ?: 0L }, { it.name })
        LocalSortMode.ADDED -> compareBy<LocalSortKey> { addedOrder[it.track.url] ?: 0L }
        LocalSortMode.FORMAT -> compareBy<LocalSortKey>({ it.format }, { it.name })
    }
    val base = tracks.map(::LocalSortKey).sortedWith(comparator).map { it.track }
    return if (ascending) base else base.reversed()
}

/** Sort keys computed once per track. In the comparator, lowercase() ran on every
 *  comparison: n·log n string copies per keystroke on a large library. Same order. */
private class LocalSortKey(val track: GeneratedTrack) {
    val name = track.name.lowercase()
    val artist by lazy(LazyThreadSafetyMode.NONE) { track.artist.lowercase() }
    val album by lazy(LazyThreadSafetyMode.NONE) { track.album?.lowercase().orEmpty() }
    val format by lazy(LazyThreadSafetyMode.NONE) { formatBadgeForTrack(track).orEmpty() }
}

/** When each track was added, by url. Asks the disk about every file, so never on the main thread. */
internal fun localAddedOrder(tracks: List<GeneratedTrack>): Map<String, Long> = tracks.associate { track ->
    track.url to (track.url.substringAfterLast('/').toLongOrNull() ?: File(track.url).lastModified())
}

private fun albumKeyOf(track: GeneratedTrack): String {
    val album = track.album?.trim().takeIf { !it.isNullOrBlank() } ?: "unknown_album"
    return album.lowercase()
}

internal fun artistKeyOf(track: GeneratedTrack): String {
    val artist = track.albumArtist?.trim().takeIf { !it.isNullOrBlank() }
        ?: track.artist.trim().ifBlank { "unknown_artist" }
    return artist.lowercase()
}

internal fun buildAlbumGroups(textContext: Context, tracks: List<GeneratedTrack>): List<LocalAlbumGroup> {
    val grouped = linkedMapOf<String, MutableList<GeneratedTrack>>()
    for (track in tracks) {
        grouped.getOrPut(albumKeyOf(track)) { mutableListOf() }.add(track)
    }
    return grouped.map { (key, list) ->
        val sorted = list.sortedWith(
            compareBy(
                { it.discNumber ?: Int.MAX_VALUE },
                { it.trackNumber ?: Int.MAX_VALUE },
                { it.name.lowercase() },
            ),
        )
        val displayTitle = sorted.firstNotNullOfOrNull { it.album?.trim()?.takeIf(String::isNotBlank) } ?: textContext.getString(R.string.pl_unknown_album)
        val displayArtist = sorted.firstNotNullOfOrNull {
            it.albumArtist?.trim()?.takeIf(String::isNotBlank) ?: it.artist.trim().takeIf(String::isNotBlank)
        } ?: textContext.getString(R.string.pl_unknown_artist)
        val art = sorted.firstNotNullOfOrNull { it.artworkUrl?.takeIf(String::isNotBlank) }
        LocalAlbumGroup(
            key = key,
            title = displayTitle,
            artist = displayArtist,
            artworkUrl = art,
            tracks = sorted,
        )
    }.sortedBy { it.title.lowercase() }
}

internal fun buildArtistGroups(textContext: Context, tracks: List<GeneratedTrack>): List<LocalArtistGroup> {
    val grouped = linkedMapOf<String, MutableList<GeneratedTrack>>()
    for (track in tracks) {
        grouped.getOrPut(artistKeyOf(track)) { mutableListOf() }.add(track)
    }
    return grouped.map { (key, list) ->
        val sorted = list.sortedBy { it.name.lowercase() }
        val displayName = sorted.firstNotNullOfOrNull {
            it.albumArtist?.trim()?.takeIf(String::isNotBlank) ?: it.artist.trim().takeIf(String::isNotBlank)
        } ?: textContext.getString(R.string.pl_unknown_artist)
        val albumCount = sorted.map { albumKeyOf(it) }.distinct().size
        val art = sorted.firstNotNullOfOrNull { it.artworkUrl?.takeIf(String::isNotBlank) }
        LocalArtistGroup(
            key = key,
            name = displayName,
            artworkUrl = art,
            albumCount = albumCount,
            tracks = sorted,
        )
    }.sortedBy { it.name.lowercase() }
}

internal fun buildFolderGroups(
    textContext: Context,
    tracks: List<GeneratedTrack>,
    safFolders: List<Uri>,
    trackFolders: Map<String, String>,
    labelResolver: (Uri) -> String,
): List<LocalFolderGroup> {
    val safByStr = safFolders.associateBy { it.toString() }
    val grouped = linkedMapOf<String, MutableList<GeneratedTrack>>()
    for (track in tracks) {
        val safKey = trackFolders[track.url]?.takeIf { it in safByStr }
        val groupKey = when {
            safKey != null -> "saf:$safKey"
            track.url.startsWith("/") || track.url.startsWith("file://") -> {
                val parent = File(track.url.removePrefix("file://")).parentFile?.absolutePath ?: "device"
                "dir:$parent"
            }
            else -> "mediastore"
        }
        grouped.getOrPut(groupKey) { mutableListOf() }.add(track)
    }
    // Include registered empty SAF folders as well so user can manage/forget them
    for (saf in safFolders) {
        grouped.getOrPut("saf:$saf") { mutableListOf() }
    }
    return grouped.map { (key, list) ->
        val folderArt = list.firstNotNullOfOrNull { it.artworkUrl?.takeIf(String::isNotBlank) }
        when {
            key.startsWith("saf:") -> {
                val uriStr = key.removePrefix("saf:")
                val uri = safByStr[uriStr]
                val label = uri?.let(labelResolver) ?: uriStr
                val shortName = label.substringAfterLast('/').ifBlank { label }
                LocalFolderGroup(
                    key = key,
                    title = shortName,
                    subtitle = label,
                    safUri = uri,
                    tracks = list,
                    artworkUrl = folderArt,
                )
            }
            key.startsWith("dir:") -> {
                val dirPath = key.removePrefix("dir:")
                val shortName = File(dirPath).name.ifBlank { dirPath }
                LocalFolderGroup(
                    key = key,
                    title = shortName,
                    subtitle = dirPath,
                    safUri = null,
                    tracks = list,
                    artworkUrl = folderArt,
                )
            }
            else -> LocalFolderGroup(
                key = key,
                title = textContext.getString(R.string.pl_device_audio),
                subtitle = "MediaStore",
                safUri = null,
                tracks = list,
                artworkUrl = folderArt,
            )
        }
    }.sortedBy { it.title.lowercase() }
}

internal fun formatBadgeForTrack(track: GeneratedTrack): String? {
    return when (val ext = LocalAudioFormats.extensionOf(track.url)) {
        "" -> null
        "dsf", "dff" -> "DSD"
        "aif", "aiff", "aifc" -> "AIFF"
        "ec3", "eac3" -> "E-AC-3"
        else -> ext.uppercase()
    }
}

internal fun formatTotalDuration(textContext: Context, totalMs: Long): String {
    val totalMinutes = (totalMs / 60_000L).coerceAtLeast(1L)
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return if (hours > 0L) textContext.getString(R.string.local_duration_hours_min, hours, mins) else textContext.getString(R.string.local_duration_min, totalMinutes)
}

internal fun pluralStringCountSongs(textContext: Context, count: Int): String =
    if (count == 1) textContext.getString(R.string.common_1_song) else textContext.getString(R.string.common_value_songs, count)
