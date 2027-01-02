package com.lastwave.app.playback

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

class DesktopQueueItemsTest {
    private fun track(title: String, videoId: String? = null, url: String? = null) =
        PlayableTrack(title = title, artist = "Artist", videoId = videoId, playbackUrl = url)

    @Test
    fun `rows the desktop has are sent by position and new ones as metadata`() {
        val known = listOf(track("a"), track("b"), track("a"))
        val added = known[1].copy()

        val items = desktopQueueItems(known, listOf(known[2], added, known[0])).map { it.jsonObject }

        // Equal tracks are still different rows: a queue may hold the same song twice.
        assertThat(items[0].getValue("index").jsonPrimitive.content).isEqualTo("2")
        assertThat(items[1]).doesNotContainKey("index")
        assertThat(items[1].getValue("title").jsonPrimitive.content).isEqualTo("b")
        assertThat(items[2].getValue("index").jsonPrimitive.content).isEqualTo("0")
    }

    @Test
    fun `phone paths and unusable ids never leave the phone`() {
        val items = desktopQueueItems(
            emptyList(),
            listOf(track("local", videoId = "content://media/1", url = "content://media/1")),
        )

        assertThat(items.toString()).doesNotContain("content://")
        assertThat(items[0].jsonObject.getValue("videoId").jsonPrimitive.content).isEmpty()
    }
}
