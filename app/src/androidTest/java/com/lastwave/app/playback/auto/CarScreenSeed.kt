package com.lastwave.app.playback.auto

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lastwave.app.data.feed.FeedData
import com.lastwave.app.data.local.db.DownloadedTrackEntity
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.SavedPlaylistEntity
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.local.db.listeningTrackKey
import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.music.YouTubePlaylistSummary
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.di.DatabaseModule
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Fills the app with a made-up library before CI photographs the car screens
 * (.github/scripts/car-screens.py). It replaces saved data, so it only runs when asked to.
 */
@RunWith(AndroidJUnit4::class)
class CarScreenSeed {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private class Song(val title: String, val artist: String, val album: String) {
        val videoId = "car" + "%08x".format((title + artist).hashCode())
    }

    private val songs = listOf(
        Song("Midnight Drive", "Neon Harbour", "Coastline"),
        Song("Glass Horizon", "Neon Harbour", "Coastline"),
        Song("Paper Lanterns", "Mira Vale", "Slow Rivers"),
        Song("Slow Rivers", "Mira Vale", "Slow Rivers"),
        Song("Northern Lines", "The Long Exit", "Mile Markers"),
        Song("Mile Markers", "The Long Exit", "Mile Markers"),
        Song("Static Bloom", "Ohm & Ivy", "Static Bloom"),
        Song("Violet Hour", "Ohm & Ivy", "Static Bloom"),
        Song("A Very Long Song Title That Does Not Fit On One Line In Any Car", "Someone With A Rather Long Name", "Extended Play"),
        Song("Saffron Sky", "Asha Rao", "Monsoon Letters"),
        Song("Monsoon Letters", "Asha Rao", "Monsoon Letters"),
        Song("Undertow", "Kelp Forest", "Undertow"),
    )

    /** A new line every three seconds, whatever moment the picture is taken. */
    private val lyrics = List(59) { "[%02d:%02d.00]Lights of the harbour, line %d".format(it * 3 / 60, it * 3 % 60, it + 1) }
        .joinToString("\n")

    @Test
    fun seed() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("seedCarScreens") == "true")
        val db = DatabaseModule.provideAppDatabase(context)
        val now = System.currentTimeMillis()
        runBlocking {
            songs.forEachIndexed { index, song ->
                if (index % 2 == 0) {
                    val file = File(context.filesDir, "car-song-$index.wav").also(::writeSilence)
                    db.downloadedTrackDao().insert(
                        DownloadedTrackEntity(
                            trackKey = "car_$index",
                            title = song.title,
                            artist = song.artist,
                            album = song.album,
                            artworkUrl = cover(song.album),
                            filePath = file.absolutePath,
                            durationMs = 180_000,
                            isLossless = true,
                            formatBadge = "FLAC",
                            hasLyrics = index == 0,
                            syncedLyrics = if (index == 0) lyrics else null,
                            fileSizeBytes = file.length(),
                            downloadedAtMillis = now - index,
                        ),
                    )
                }
                val key = listeningTrackKey(song.title, song.artist)
                db.songPlayStatsDao().upsert(
                    SongPlayStatsEntity(key, song.title, song.artist, song.videoId, cover(song.album),
                        totalPlayTimeMs = 600_000L * (12 - index), playCount = 12 - index, lastPlayedAtMillis = now - index * 60_000L),
                )
                db.listeningHistoryDao().insert(
                    listOf(ListeningHistoryEntity("car-$index", key, song.title, song.artist, song.album, now - index * 60_000L, 180_000)),
                )
            }
            savePlaylist(db, 1, "Liked Songs", LIKED_SONGS_MODE, songs, pinned = false, now)
            savePlaylist(db, 2, "Road Trip", "custom", songs.shuffled(kotlin.random.Random(1)), pinned = true, now - 1)
            savePlaylist(db, 3, "Night Shift", "custom", songs.take(6), pinned = true, now - 2)
            // Longer than any page the app or the car asks for, so a cut-off list shows.
            val many = List(260) { Song("Track ${it + 1}", songs[it % 12].artist, songs[it % 12].album) }
            savePlaylist(db, 4, "Two Hundred Sixty Songs", "custom", many, pinned = false, now - 3)
        }
        db.close()
        seedHome()
    }

    private suspend fun savePlaylist(
        db: com.lastwave.app.data.local.db.AppDatabase,
        id: Long, title: String, mode: String, tracks: List<Song>, pinned: Boolean, at: Long,
    ) = db.savedPlaylistDao().upsert(
        SavedPlaylistEntity(
            id = id, title = title, subtitle = "", mode = mode, createdAtMillis = at, isPinned = pinned,
            tracksJson = buildJsonArray {
                tracks.forEach { song ->
                    add(buildJsonObject {
                        put("name", song.title)
                        put("artist", song.artist)
                        put("album", song.album)
                        put("url", "https://music.youtube.com/watch?v=${song.videoId}")
                        put("image", cover(song.album))
                    })
                }
            }.toString(),
        ),
    )

    /** The same file the phone's Home leaves behind (FeedRepository.home_feed.json). */
    private fun seedHome() {
        fun Song.item() = HomeShelfItem.Track(YouTubeMusicTrack(videoId, title, artist, album, cover(album), 180))
        fun mix(name: String, id: String) = HomeShelfItem.Playlist(YouTubePlaylistSummary(id, name, "LastWave", "50 songs", cover(name)))
        val feed = FeedData(
            nativeShelves = listOf(
                HomeShelf("Quick picks", items = songs.take(8).map { it.item() }),
                HomeShelf("Mixed for you", items = listOf(
                    mix("My Mix 1", "RDTMAK1"), mix("My Mix 2", "RDTMAK2"), mix("Discover Mix", "RDTMAK3"), mix("Calm Commute", "VLPL1"),
                )),
                HomeShelf("Albums for you", items = listOf(
                    mix("Coastline", "MPREb_1"), mix("Slow Rivers", "MPREb_2"), mix("Undertow", "MPREb_3"),
                )),
            ),
            lastUpdatedMillis = System.currentTimeMillis(),
        )
        File(context.filesDir, "home_feed.json").writeText(
            buildJsonObject {
                put("account", "||")
                put("feed", Json.encodeToJsonElement(FeedData.serializer(), feed))
            }.toString(),
        )
    }

    private fun cover(name: String): String {
        val file = File(context.filesDir, "car-cover-${Integer.toHexString(name.hashCode())}.png")
        if (!file.exists()) {
            val size = 480
            val hue = (name.hashCode() and 0xffff) % 360f
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(),
                Color.HSVToColor(floatArrayOf(hue, .75f, .85f)),
                Color.HSVToColor(floatArrayOf((hue + 50) % 360, .8f, .35f)), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
            paint.shader = null
            paint.color = Color.argb(70, 255, 255, 255)
            canvas.drawCircle(size * .7f, size * .35f, size * .28f, paint)
            // A thin frame shows at once whether a screen crops the cover.
            paint.color = Color.WHITE
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 8f
            canvas.drawRect(8f, 8f, size - 8f, size - 8f, paint)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return Uri.fromFile(file).toString()
    }

    private fun writeSilence(file: File) {
        val rate = 8_000
        val bytes = rate * 2 * 180
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(bytes)
        file.outputStream().use { it.write(header.array()); it.write(ByteArray(bytes)) }
    }
}
