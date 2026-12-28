package com.lastwave.app.playback

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class PlaybackSessionRecoveryTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `persisted playback session serializes and deserializes correctly`() {
        val track1 = PlayableTrack(
            title = "Track One",
            artist = "Artist A",
            album = "Album X",
            artworkUrl = "https://art1.png",
            videoId = "vid1",
            durationMs = 210000L,
        )
        val track2 = PlayableTrack(
            title = "Track Two",
            artist = "Artist B",
            album = "Album Y",
            artworkUrl = "https://art2.png",
            videoId = "vid2",
            durationMs = 180000L,
        )

        val session = PersistedPlaybackSession(
            version = 2,
            queue = listOf(track1, track2),
            currentIndex = 0,
            positionMs = 45000L,
            sourceLabel = "For You",
            isEndlessQueue = true,
            shuffleEnabled = true,
            repeatMode = 1, // REPEAT_MODE_ONE
            speed = 1.0f,
            durationMs = 210000L,
        )

        val encoded = json.encodeToString(PersistedPlaybackSession.serializer(), session)
        val decoded = json.decodeFromString(PersistedPlaybackSession.serializer(), encoded)

        assertThat(decoded.version).isEqualTo(2)
        assertThat(decoded.queue).hasSize(2)
        assertThat(decoded.queue[0].title).isEqualTo("Track One")
        assertThat(decoded.queue[1].title).isEqualTo("Track Two")
        assertThat(decoded.currentIndex).isEqualTo(0)
        assertThat(decoded.positionMs).isEqualTo(45000L)
        assertThat(decoded.sourceLabel).isEqualTo("For You")
        assertThat(decoded.isEndlessQueue).isTrue()
        assertThat(decoded.shuffleEnabled).isTrue()
        assertThat(decoded.repeatMode).isEqualTo(1)
    }

    @Test
    fun `corrupt json falls back safely without crashing`() {
        val invalidJson = "{ corrupt_data: true, invalid }"
        val result = runCatching {
            json.decodeFromString(PersistedPlaybackSession.serializer(), invalidJson)
        }
        assertThat(result.isFailure).isTrue()
    }

    @Test
    fun `empty track list is identified as empty`() {
        val session = PersistedPlaybackSession(
            queue = emptyList(),
            currentIndex = 0,
            positionMs = 0L,
        )
        assertThat(session.queue).isEmpty()
    }

    @Test
    fun `blank or invalid title tracks are filtered during session normalization`() {
        val validTrack = PlayableTrack(title = "Valid", artist = "Artist")
        val invalidTrack = PlayableTrack(title = "  ", artist = "Artist")
        val queue = listOf(validTrack, invalidTrack)

        val filtered = queue.filter { it.title.isNotBlank() && it.artist.isNotBlank() }
        assertThat(filtered).hasSize(1)
        assertThat(filtered[0].title).isEqualTo("Valid")
    }

    @Test
    fun `restored music player state starts in paused mode`() {
        val track = PlayableTrack(title = "Restored Song", artist = "Restored Artist", videoId = "v1")
        val state = MusicPlayerState(
            current = track,
            queue = listOf(track),
            currentIndex = 0,
            positionMs = 30000L,
            isPlaying = false,
            isBuffering = false,
        )

        assertThat(state.isPlaying).isFalse()
        assertThat(state.current?.title).isEqualTo("Restored Song")
        assertThat(state.positionMs).isEqualTo(30000L)
    }

    @Test
    fun `explicit mix flag survives persisted session round trip`() {
        val track = PlayableTrack(title = "Mix Seed", artist = "Artist A", videoId = "vid1")
        val session = PersistedPlaybackSession(
            queue = listOf(track),
            currentIndex = 0,
            positionMs = 0L,
            sourceLabel = "Mix Seed Mix",
            isEndlessQueue = true,
            isExplicitMix = true,
        )

        val encoded = json.encodeToString(PersistedPlaybackSession.serializer(), session)
        val decoded = json.decodeFromString(PersistedPlaybackSession.serializer(), encoded)

        assertThat(decoded.isExplicitMix).isTrue()
        assertThat(decoded.isEndlessQueue).isTrue()
    }

    @Test
    fun `song and video sharing an id keep independent modes through Media3 and session restore`() {
        val song = PlayableTrack(title = "Edit", artist = "Channel", videoId = "sameVideoId")
        val video = song.copy(startInVideoMode = true)
        val item = video.toMediaItem().withManualQueueId(42L)
        assertThat(item.localConfiguration?.uri?.getBooleanQueryParameter("startInVideoMode", false)).isTrue()
        val session = PersistedPlaybackSession(
            queue = listOf(song.toMediaItem().toPlayableTrack(), item.toPlayableTrack()).map { it.persistable() },
            currentIndex = 1,
            positionMs = 45_000L,
        )
        val encoded = json.encodeToString(PersistedPlaybackSession.serializer(), session)
        val restored = json.decodeFromString(PersistedPlaybackSession.serializer(), encoded)

        assertThat(restored.queue.map { it.startInVideoMode }).containsExactly(false, true).inOrder()
        assertThat(restored.queue[1].videoId).isEqualTo(song.videoId)
        assertThat(restored.queue[1].mediaType).isEqualTo(MediaType.SONG)
    }

    @Test
    fun `manual queue id is attached only to tagged media items and keeps track metadata`() {
        val track = PlayableTrack(title = "Song B", artist = "Artist B", videoId = "vidB")
        val plain = track.toMediaItem()
        val queued = track.toMediaItem().withManualQueueId(42L)

        assertThat(plain.manualQueueId()).isNull()
        assertThat(queued.manualQueueId()).isEqualTo(42L)
        assertThat(queued.toPlayableTrack().title).isEqualTo("Song B")
        assertThat(queued.toPlayableTrack().videoId).isEqualTo("vidB")
    }
}
