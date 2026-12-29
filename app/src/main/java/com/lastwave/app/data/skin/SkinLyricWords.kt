package com.lastwave.app.data.skin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** A still pose for the words of the sung line already sung or still to come. */
data class SkinWordPose(val pose: Map<SkinMotionProperty, Float> = emptyMap(), val color: SkinColor? = null)

/** `lyrics.word`: each word of the sung line plays [animation] over its own singing time, from 0 to 1. */
data class SkinLyricWord(
    val animation: SkinAnimation? = null,
    /** Colour keyframes on the same 0 to 1 scale, in order. */
    val colors: List<Pair<Float, SkinColor>> = emptyList(),
    /** Without one, sung words hold the last keyframe and words to come the first. */
    val past: SkinWordPose? = null,
    val upcoming: SkinWordPose? = null,
) {
    /** Puts a word's pose into [pose]: [stage] -1 sung, 0 being sung at [progress], 1 still to come. */
    fun poseOf(stage: Int, progress: Float, pose: SkinPose) {
        pose.reset()
        val still = still(stage)
        if (still != null) still.pose.forEach { (property, value) -> pose.add(property, value) }
        else animation?.addTo(pose, position(stage, progress))
    }

    /** Null leaves the word in the lyrics' own colours. */
    fun colorOf(stage: Int, progress: Float): SkinColor? {
        still(stage)?.let { return it.color }
        if (colors.isEmpty()) return null
        val at = position(stage, progress)
        val i = colors.indexOfLast { it.first <= at }
        if (i < 0) return colors.first().second
        val (from, color) = colors[i]
        val (to, next) = colors.getOrNull(i + 1) ?: return color
        return SkinColor(lerpArgb(color.argb, next.argb, (at - from) / (to - from)))
    }

    private fun still(stage: Int) = if (stage < 0) past else if (stage > 0) upcoming else null

    private fun position(stage: Int, progress: Float) = if (stage < 0) 1f else if (stage > 0) 0f else progress.coerceIn(0f, 1f)
}

/** Each channel of two `0xAARRGGBB` colours, [t] of the way from [a] to [b]. */
internal fun lerpArgb(a: Long, b: Long, t: Float): Long {
    var out = 0L
    for (shift in 0..24 step 8) {
        val from = (a shr shift) and 0xFF
        val to = (b shr shift) and 0xFF
        out = out or ((from + Math.round((to - from) * t.coerceIn(0f, 1f))).coerceIn(0, 255) shl shift)
    }
    return out
}

/** Null when [o] sets nothing a word can show. */
internal fun lyricWord(o: JsonObject?): SkinLyricWord? {
    if (o == null) return null
    val animation = o.obj("animation")
    val frames = (animation?.get("keyframes") as? JsonArray)?.take(32)?.filterIsInstance<JsonObject>().orEmpty()
    // Placed the way the motion keyframes are: by `at`, else spread evenly.
    val colors = frames.mapIndexedNotNull { i, frame ->
        SkinParser.color(frame.string("color"))?.let {
            (frame.float("at")?.coerceIn(0f, 1f) ?: (i.toFloat() / frames.lastIndex.coerceAtLeast(1))) to it
        }
    }.sortedBy { it.first }
    return SkinLyricWord(
        animation = animation?.let(SkinMotionParser::animation),
        colors = colors,
        past = wordPose(o.obj("past")),
        upcoming = wordPose(o.obj("upcoming")),
    ).takeIf { it != SkinLyricWord() }
}

private fun wordPose(o: JsonObject?): SkinWordPose? {
    if (o == null) return null
    val pose = SkinMotionProperty.entries.mapNotNull { p -> o.float(p.key)?.coerceIn(p.min, p.max)?.let { p to it } }.toMap()
    return SkinWordPose(pose, SkinParser.color(o.string("color"))).takeIf { it != SkinWordPose() }
}
