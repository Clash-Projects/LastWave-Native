package com.lastwave.app.data.feed

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.music.YouTubeMusicTrack
import org.junit.Test

class QuickDialTest {
    private val now = 100 * 86_400_000L

    private fun play(title: String, count: Int, skips: Int = 0, daysAgo: Int = 0) = SongPlayStatsEntity(
        trackKey = "${title.lowercase()}|artist",
        title = title,
        artist = "Artist",
        videoId = title,
        playCount = count,
        skipCount = skips,
        lastPlayedAtMillis = now - daysAgo * 86_400_000L,
    )

    @Test
    fun newUserHasNoDialAndAccountHistoryCanFillItAlone() {
        val songs = (1..40).map { YouTubeMusicTrack("id$it", "Track $it", "Artist") }
        fun dial(history: List<YouTubeMusicTrack>) =
            quickDialTracks(emptyList(), QuickDialLibrary(), history, emptyList(), emptySet())

        assertThat(dial(emptyList())).isEmpty()
        assertThat(dial(songs.take(1)).single().title).isEqualTo("Track 1")
        assertThat(dial(songs).map { it.videoId }).containsExactlyElementsIn(songs.take(27).map { it.videoId }).inOrder()
    }

    @Test
    fun repeatPlaysAreWeightedByRecencyAndSkipsWithStableTies() {
        val plays = listOf(
            play("Skipped", 5, skips = 5), play("Older", 5, daysAgo = 60),
            play("B", 2), play("A", 2), play("Favorite", 6),
        )
        val tracks = quickDialTracks(plays, QuickDialLibrary(), emptyList(), emptyList(), emptySet(), now)

        assertThat(tracks.map { it.title }).containsExactly("Favorite", "A", "B", "Older", "Skipped").inOrder()
    }

    @Test
    fun songsHeardOnceComeAfterRealFavourites() {
        val liked = listOf(YouTubeMusicTrack("liked", "Liked", "Artist"))
        val history = listOf(YouTubeMusicTrack("Once", "Once", "Artist"), YouTubeMusicTrack("web", "Web", "Artist"))
        val tracks = quickDialTracks(
            listOf(play("Once", 1), play("Repeat", 3, daysAgo = 10)), QuickDialLibrary(), history, liked, emptySet(), now,
        )

        assertThat(tracks.map { it.title }).containsExactly("Repeat", "Liked", "Web", "Once").inOrder()
    }

    @Test
    fun anOldFavouriteDoesNotOutrankThisWeeksSongsForever() {
        val plays = listOf(play("Old", 80, daysAgo = 90), play("Now", 4))
        val tracks = quickDialTracks(plays, QuickDialLibrary(), emptyList(), emptyList(), emptySet(), now)

        assertThat(tracks.map { it.title }).containsExactly("Now", "Old").inOrder()
    }

    @Test
    fun keepsMetadataAndFiltersDuplicatesAndExclusionsAcrossSources() {
        val song = YouTubeMusicTrack("video", "Song", "Artist", album = "Album", isExplicit = true)
        val tracks = quickDialTracks(
            plays = listOf(play("Song", 3).copy(videoId = "video")),
            library = QuickDialLibrary(),
            recent = listOf(song.copy(title = "Other spelling"), song.copy(videoId = "other", artist = " ARTIST ")),
            liked = listOf(song, song.copy(videoId = "hidden", title = "Hidden"), song.copy(videoId = "next", title = "Next")),
            excluded = setOf("hidden|artist"),
        )

        assertThat(tracks.map { it.title }).containsExactly("Song", "Next").inOrder()
        assertThat(tracks.first().album).isEqualTo("Album")
        assertThat(tracks.first().isExplicit).isTrue()
    }

    @Test
    fun importedCopyWinsEvenWhenAnEarlierStreamLeftAVideoId() {
        val file = GeneratedTrack("Song", "Artist", url = "/music/song.flac")
        val tracks = quickDialTracks(
            plays = listOf(play("Song", 3).copy(videoId = "old")),
            library = QuickDialLibrary(localByKey = mapOf(file.key to file)),
            recent = listOf(YouTubeMusicTrack("old", "Song (Audio)", "Artist")),
            liked = emptyList(),
            excluded = emptySet(),
        )

        assertThat(tracks.single().playbackUrl).isEqualTo(file.url)
        assertThat(tracks.single().videoId).isNull()
    }

    @Test
    fun guestCanPlayImportedFilesAndOfflineLikesWithoutSearchingForRemovedFiles() {
        val local = GeneratedTrack("File", "Artist", url = "/music/song.flac")
        val heart = GeneratedTrack("Heart", "Artist", url = "/music/heart.mp3")
        val library = QuickDialLibrary(localByKey = mapOf(local.key to local), offlineLikes = listOf(heart))
        val plays = listOf(play("Removed", 4), play("File", 2)).map { it.copy(videoId = null) }

        val tracks = quickDialTracks(plays, library, emptyList(), emptyList(), emptySet())

        assertThat(tracks.map { it.playbackUrl }).containsExactly(local.url, heart.url).inOrder()
    }
}
