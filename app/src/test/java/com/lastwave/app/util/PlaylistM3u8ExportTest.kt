package com.lastwave.app.util

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.generate.GeneratedTrack
import org.junit.Test

class PlaylistM3u8ExportTest {

    private fun track(name: String, artist: String, url: String) =
        GeneratedTrack(name = name, artist = artist, url = url)

    @Test
    fun keepsPlaylistOrderTitlesAndOnlyLocalReferences() {
        val tracks = listOf(
            track("First", "Artist A", "/storage/emulated/0/Music/First.mp3"),
            track("Streamed", "Artist B", "https://stream.example.com/audio?id=1&token=SECRET"),
            track("Third", "Artist C", "content://com.android.externalstorage.documents/document/primary%3AMusic%2FThird.flac"),
            track("Fourth", "Artist D", "file:///storage/emulated/0/Music/Fourth.ogg"),
            track("Blank", "Artist E", ""),
        )

        val export = PlaylistExportFormat.toM3u8("Road Trip", tracks)

        assertThat(export.exportedCount).isEqualTo(3)
        assertThat(export.skippedStreamingCount).isEqualTo(2)
        assertThat(export.content).isEqualTo(
            "#EXTM3U\n" +
                "#PLAYLIST:Road Trip\n" +
                "#EXTINF:-1,Artist A - First\n" +
                "/storage/emulated/0/Music/First.mp3\n" +
                "#EXTINF:-1,Artist C - Third\n" +
                "content://com.android.externalstorage.documents/document/primary%3AMusic%2FThird.flac\n" +
                "#EXTINF:-1,Artist D - Fourth\n" +
                "file:///storage/emulated/0/Music/Fourth.ogg\n",
        )
    }

    @Test
    fun neverWritesStreamingUrlsOrTokens() {
        val tracks = listOf(
            track("Streamed", "Artist", "https://stream.example.com/audio?token=SECRET&sig=abc"),
            track("YouTube", "Artist", "https://www.youtube.com/watch?v=dQw4w9WgXcQ"),
        )

        val export = PlaylistExportFormat.toM3u8("Streams", tracks)

        assertThat(export.exportedCount).isEqualTo(0)
        assertThat(export.skippedStreamingCount).isEqualTo(2)
        assertThat(export.content).doesNotContain("https://")
        assertThat(export.content).doesNotContain("SECRET")
        assertThat(export.content).isEqualTo("#EXTM3U\n#PLAYLIST:Streams\n")
    }

    @Test
    fun metadataLineBreaksCannotInjectPlaylistLines() {
        val tracks = listOf(
            track(
                "Title\n#EXTINF:-1,Fake\n/evil/path",
                "Artist\r\nInjected",
                "/music/real.mp3\n#EXTINF:-1,Fake\n/evil/path",
            ),
        )

        val export = PlaylistExportFormat.toM3u8("Mix\n#EXTINF:-1,Fake", tracks)
        val lines = export.content.split('\n')

        assertThat(lines[0]).isEqualTo("#EXTM3U")
        assertThat(lines[1]).isEqualTo("#PLAYLIST:Mix #EXTINF:-1,Fake")
        assertThat(lines[2]).isEqualTo("#EXTINF:-1,Artist  Injected - Title #EXTINF:-1,Fake /evil/path")
        assertThat(lines[3]).isEqualTo("/music/real.mp3 #EXTINF:-1,Fake /evil/path")
        assertThat(lines.filter { it.startsWith("#EXTINF") }).hasSize(1)
        assertThat(export.exportedCount).isEqualTo(1)
    }

    @Test
    fun blankArtistOrTitleStillProducesReadableLabel() {
        val tracks = listOf(
            track("Only Title", "", "/music/a.mp3"),
            track("", "Only Artist", "/music/b.mp3"),
            track("  ", "   ", "/music/c.mp3"),
        )

        val export = PlaylistExportFormat.toM3u8("Labels", tracks)

        assertThat(export.content).isEqualTo(
            "#EXTM3U\n" +
                "#PLAYLIST:Labels\n" +
                "#EXTINF:-1,Only Title\n" +
                "/music/a.mp3\n" +
                "#EXTINF:-1,Only Artist\n" +
                "/music/b.mp3\n" +
                "#EXTINF:-1,Unknown\n" +
                "/music/c.mp3\n",
        )
        assertThat(export.exportedCount).isEqualTo(3)
        assertThat(export.skippedStreamingCount).isEqualTo(0)
    }

    @Test
    fun emptyPlaylistProducesHeaderAndZeroCounts() {
        val export = PlaylistExportFormat.toM3u8("Empty", emptyList())

        assertThat(export.content).isEqualTo("#EXTM3U\n#PLAYLIST:Empty\n")
        assertThat(export.exportedCount).isEqualTo(0)
        assertThat(export.skippedStreamingCount).isEqualTo(0)
    }

    @Test
    fun unicodeTitleAndMetadataSurviveUnchanged() {
        val tracks = listOf(
            track("Tum Hi Ho", "Arijit Singh", "/music/तुम ही हो.mp3"),
            track("夜曲", "周杰伦", "/music/夜曲.flac"),
        )

        val export = PlaylistExportFormat.toM3u8("सफ़र 🎵", tracks)

        assertThat(export.content).isEqualTo(
            "#EXTM3U\n" +
                "#PLAYLIST:सफ़र 🎵\n" +
                "#EXTINF:-1,Arijit Singh - Tum Hi Ho\n" +
                "/music/तुम ही हो.mp3\n" +
                "#EXTINF:-1,周杰伦 - 夜曲\n" +
                "/music/夜曲.flac\n",
        )
        assertThat(export.exportedCount).isEqualTo(2)
    }

    @Test
    fun existingM3uAndCsvBuildersAreUnchanged() {
        val tracks = listOf(track("Song", "Artist", "https://example.com/a.mp3"))

        assertThat(PlaylistExportFormat.toM3u("Mix", tracks))
            .isEqualTo("#EXTM3U\n#PLAYLIST:Mix\n#EXTINF:-1,Artist - Song\nhttps://example.com/a.mp3\n")
        assertThat(PlaylistExportFormat.toCsv(tracks)).isEqualTo("Track,Artist\nSong,Artist")
    }
}
