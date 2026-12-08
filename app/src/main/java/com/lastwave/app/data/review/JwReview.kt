package com.lastwave.app.data.review

import android.content.Context
import com.lastwave.app.data.jellyfin.jellyfinItemIdOrNull
import com.lastwave.app.data.taste.PlayStats
import com.lastwave.app.playback.PlayableTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Songs flagged to look at later: wrong cover, audio problem, wrong tags, or anything else, with a note. Kept on the phone. */
object JwReview {
    const val COVER = "cover"; const val AUDIO = "audio"; const val TAGS = "tags"; const val OTHER = "other"
    val FLAGS = listOf(COVER to "Wrong cover", AUDIO to "Audio problem", TAGS to "Wrong tags", OTHER to "Other")

    class Item(
        val key: String, val title: String, val artist: String, val album: String?, val art: String?,
        val itemId: String?, val videoId: String?, val flags: Set<String>, val note: String, val ts: Long,
    )

    private val _items = MutableStateFlow<List<Item>>(emptyList())
    val items: StateFlow<List<Item>> get() = _items
    private var file: File? = null

    @Synchronized fun ensure(c: Context) {
        if (file != null) return
        val f = File(c.applicationContext.filesDir, "jw-review.json"); file = f
        _items.value = runCatching {
            val a = JSONArray(f.takeIf { it.exists() }?.readText() ?: "[]")
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                Item(
                    o.getString("k"), o.getString("t"), o.getString("a"), o.optString("al").ifBlank { null }, o.optString("art").ifBlank { null },
                    o.optString("id").ifBlank { null }, o.optString("v").ifBlank { null },
                    o.optJSONArray("f")?.let { fa -> (0 until fa.length()).map { fa.getString(it) }.toSet() } ?: emptySet(), o.optString("n"), o.optLong("ts"),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun keyOf(t: PlayableTrack) = t.internalTrackId ?: PlayStats.trackKeyOf(t.title, t.artist)
    fun find(t: PlayableTrack): Item? = _items.value.firstOrNull { it.key == keyOf(t) }

    private fun save() {
        val a = JSONArray()
        _items.value.forEach { i ->
            a.put(JSONObject().put("k", i.key).put("t", i.title).put("a", i.artist).put("al", i.album ?: "").put("art", i.art ?: "")
                .put("id", i.itemId ?: "").put("v", i.videoId ?: "").put("f", JSONArray(i.flags.toList())).put("n", i.note).put("ts", i.ts))
        }
        runCatching { file?.writeText(a.toString()) }
    }

    @Synchronized fun flag(t: PlayableTrack, flags: Set<String>, note: String) {
        val k = keyOf(t)
        val old = _items.value.firstOrNull { it.key == k }
        val item = Item(k, t.title, t.artist, t.album, t.artworkUrl, t.jellyfinItemIdOrNull(), t.videoId, flags, note.trim(), old?.ts ?: System.currentTimeMillis())
        _items.value = listOf(item) + _items.value.filter { it.key != k }
        save()
    }

    @Synchronized fun remove(key: String) { _items.value = _items.value.filter { it.key != key }; save() }

    fun asText(list: List<Item>): String = list.joinToString("\n") { i ->
        "${i.title} - ${i.artist}" + (i.album?.let { " ($it)" } ?: "") + " [" + i.flags.joinToString(", ") + "]" + (if (i.note.isNotBlank()) " " + i.note else "")
    }
}
