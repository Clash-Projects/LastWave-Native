package com.lastwave.app.data.queue

import android.content.Context
import org.robolectric.RuntimeEnvironment
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.playback.PlayableTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import java.io.File
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class PreviewQueueRepositoryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val file = File(context.filesDir, "preview_queues.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tracks = (1..40).map { PlayableTrack("Song $it", "Artist $it", videoId = "id$it") }

    @Before fun setUp() { file.delete() }
    @After fun tearDown() {
        scope.cancel()
        runBlocking { scope.coroutineContext[Job]?.join() }
        file.delete()
    }

    @Test
    fun preservesAllSongsAndTheLastPlayedIndexAcrossQueueSwitchesAndRestart() = runBlocking<Unit> {
        val repository = PreviewQueueRepository(context, scope)
        repository.recordQueue(tracks, "My playlist", 0)
        repository.recordQueue(tracks, "My playlist", 25)
        val other = tracks.reversed()
        repository.recordQueue(other, "Other playlist", 7)
        val saved = withTimeout(5_000) {
            repository.previewQueues.first { it.size == 2 && it[0].title == "Other playlist" }
        }
        val previous = saved[1]
        assertThat(previous.tracks).containsExactlyElementsIn(tracks).inOrder()
        assertThat(previous.currentIndex).isEqualTo(25)
        repository.recordQueue(tracks, "My playlist", previous.currentIndex)
        withTimeout(5_000) {
            while (runCatching {
                val disk = Json.decodeFromString<List<PreviewQueue>>(file.readText())
                disk.size == 2 && disk[0].currentIndex == 25 && disk[0].title == "My playlist"
            }.getOrDefault(false).not()) delay(10)
        }
        val restored = PreviewQueueRepository(context, scope)
        val queues = withTimeout(5_000) { restored.previewQueues.first { it.size == 2 } }
        assertThat(queues[0].id).isEqualTo(previous.id)
        assertThat(queues[0].currentIndex).isEqualTo(25)
        assertThat(queues[0].tracks).containsExactlyElementsIn(tracks).inOrder()
    }

    @Test
    fun aRadioThatGrowsStaysOneResumableQueue() = runBlocking<Unit> {
        val repository = PreviewQueueRepository(context, scope)
        repository.recordQueue(tracks.take(10), "Song 1", 0)
        repository.recordQueue(tracks.take(25), "Song 1", 8)
        repository.recordQueue(tracks, "Song 1", 20)
        val saved = withTimeout(5_000) {
            repository.previewQueues.first { queues -> queues.any { it.tracks.size == tracks.size } }
        }
        assertThat(saved).hasSize(1)
        assertThat(saved[0].currentIndex).isEqualTo(20)
    }

    @Test
    fun resolvedStreamUrlsAreNotSavedInResumableQueues() = runBlocking<Unit> {
        val repository = PreviewQueueRepository(context, scope)
        val remote = tracks.take(2).map { it.copy(playbackUrl = "https://stream.example/expired", playbackMimeType = "audio/mp4") }
        repository.recordQueue(remote, "Remote", 1)
        val saved = withTimeout(5_000) { repository.previewQueues.first { it.isNotEmpty() } }
        assertThat(saved[0].tracks.all { it.playbackUrl == null && it.playbackMimeType == null }).isTrue()
        assertThat(saved[0].currentIndex).isEqualTo(1)
    }
}
