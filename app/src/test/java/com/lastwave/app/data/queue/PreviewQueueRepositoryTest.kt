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

    @Test fun editsAndAdvancementUpdateOneEntryUntilAnotherQueueStarts() = runBlocking<Unit> {
        val repository = PreviewQueueRepository(context, scope)
        repository.recordQueue(tracks.take(3), "Library", 0, "a")
        val id = withTimeout(5000) { repository.previewQueues.first { it.isNotEmpty() }.single().id }
        repository.recordQueue(tracks.take(4), "Library", 0, "a")
        val inserted = listOf(tracks[0], tracks[4]) + tracks.subList(1, 4)
        repository.recordQueue(inserted, "Library", 0, "a")
        repository.recordQueue(inserted, "Library", 1, "a")
        val live = withTimeout(5000) { repository.previewQueues.first { it.first().currentIndex == 1 } }.single()
        assertThat(live.id).isEqualTo(id)
        assertThat(live.tracks).containsExactlyElementsIn(inserted).inOrder()
        repository.recordQueue(emptyList(), sessionId = "a")
        repository.recordQueue(tracks.takeLast(4), "Library", 0, "b")
        val history = withTimeout(5000) { repository.previewQueues.first { it.size == 2 } }
        assertThat(history.last()).isEqualTo(live)
        assertThat(history.first().id).isNotEqualTo(id)
    }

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
    fun resolvedStreamUrlsAreNotSavedInResumableQueues() = runBlocking<Unit> {
        val repository = PreviewQueueRepository(context, scope)
        val remote = tracks.take(2).map { it.copy(playbackUrl = "https://stream.example/expired", playbackMimeType = "audio/mp4") }
        repository.recordQueue(remote, "Remote", 1)
        val saved = withTimeout(5_000) { repository.previewQueues.first { it.isNotEmpty() } }
        assertThat(saved[0].tracks.all { it.playbackUrl == null && it.playbackMimeType == null }).isTrue()
        assertThat(saved[0].currentIndex).isEqualTo(1)
    }
}
