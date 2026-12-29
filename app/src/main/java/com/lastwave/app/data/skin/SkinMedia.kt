package com.lastwave.app.data.skin

import kotlinx.serialization.json.JsonObject

/** [CANVAS] is the song's animated cover, [VIDEO] its music video, [LOOP] a moving picture from the skin. */
enum class SkinMediaType { CANVAS, VIDEO, LOOP }

/** What moves in place of a still cover. [loop] is the skin's own file, set only for [SkinMediaType.LOOP]. */
data class SkinMedia(val type: SkinMediaType, val loop: String? = null)

private val LoopKinds = setOf("gif", "webp", "mp4")

/** `"media": "canvas"`, or `"media": "loop"` with the file under `"loop"`. */
internal fun JsonObject.media(): SkinMedia? {
    val type = SkinMediaType.entries.firstOrNull { it.name.equals(string("media"), ignoreCase = true) } ?: return null
    if (type != SkinMediaType.LOOP) return SkinMedia(type)
    return path("loop")?.takeIf { it.substringAfterLast('.', "").lowercase() in LoopKinds }?.let { SkinMedia(type, it) }
}
