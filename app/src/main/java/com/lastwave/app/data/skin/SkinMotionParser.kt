package com.lastwave.app.data.skin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Reads the motion parts of `skin.json` under the same rules as [SkinParser]: clamp, cap, skip what is bad. */
internal object SkinMotionParser {

    fun animations(o: JsonObject?): Map<String, SkinAnimation> =
        o?.entries?.take(32)?.mapNotNull { (name, value) ->
            (value as? JsonObject)?.let(::animation)?.let { name.take(32) to it }
        }?.toMap() ?: emptyMap()

    internal fun animation(o: JsonObject): SkinAnimation? {
        val frames = (o["keyframes"] as? JsonArray)?.take(32)?.filterIsInstance<JsonObject>() ?: return null
        val easing = SkinEasing.parse(o.string("easing")) ?: SkinEasing.Ease
        // Without `at` the keyframes are spread evenly.
        val placed = frames.mapIndexed { i, frame ->
            (frame.float("at")?.coerceIn(0f, 1f) ?: (i.toFloat() / frames.lastIndex.coerceAtLeast(1))) to frame
        }.sortedBy { it.first }
        val tracks = SkinMotionProperty.entries.mapNotNull { property ->
            placed.mapNotNull { (at, frame) ->
                value(frame, property)?.let { SkinKey(at, it, SkinEasing.parse(frame.string("easing")) ?: easing) }
            }.takeIf { it.isNotEmpty() }?.let { SkinTrack(property, it) }
        }
        if (tracks.isEmpty()) return null
        return SkinAnimation(
            tracks = tracks,
            clock = named<SkinClock>(o.string("clock")) ?: SkinClock.TIME,
            durationMs = millis(o.float("seconds")?.coerceIn(0.05f, 120f) ?: 1f),
            delayMs = millis(o.float("delay")?.coerceIn(0f, 60f) ?: 0f),
            repeat = named<SkinRepeat>(o.string("repeat")) ?: SkinRepeat.ONCE,
        )
    }

    /** Null when [o] uses none of it, so an element without motion costs nothing. */
    fun element(o: JsonObject): SkinElementMotion? {
        val animate = o["animate"]
        val enter = o["enter"]
        return SkinElementMotion(
            animate = (if (animate is JsonArray) animate.take(4) else listOfNotNull(animate)).mapNotNull { text(it) },
            enter = text((enter as? JsonObject)?.get("animation") ?: enter)
                ?.let { SkinEnter(it, (enter as? JsonObject)?.bool("eachSong") ?: false) },
            on = o.obj("on")?.let { on ->
                SkinEvent.entries.mapNotNull { event -> text(on[event.name.lowercase()])?.let { event to it } }.toMap()
            } ?: emptyMap(),
            states = (o["states"] as? JsonArray)?.take(8)?.mapNotNull { (it as? JsonObject)?.let(::state) } ?: emptyList(),
        ).takeIf { it != SkinElementMotion() }
    }

    private fun state(o: JsonObject): SkinPoseState? {
        val condition = SkinCondition.parse(o.string("when")) ?: return null
        val pose = SkinMotionProperty.entries.mapNotNull { property -> value(o, property)?.let { property to it } }.toMap()
        return if (pose.isEmpty()) null else SkinPoseState(condition, pose, transition(o["transition"]))
    }

    /** `"spring"`, `{ "stiffness", "damping" }` or `{ "seconds", "easing" }`. */
    private fun transition(element: JsonElement?): SkinPoseTransition {
        if (text(element) == "spring") return SkinPoseTransition(spring = SkinSpring())
        val o = element as? JsonObject ?: return SkinPoseTransition()
        val stiffness = o.float("stiffness")?.coerceIn(20f, 5000f)
        val damping = o.float("damping")?.coerceIn(0.1f, 1f)
        return SkinPoseTransition(
            durationMs = millis(o.float("seconds")?.coerceIn(0f, 10f) ?: 0.3f).toInt(),
            easing = SkinEasing.parse(o.string("easing")) ?: SkinEasing.Ease,
            spring = if (stiffness == null && damping == null) null else SkinSpring(stiffness ?: 400f, damping ?: 0.7f),
        )
    }

    /** `"drift"` or `{ "type": "drift", "seconds": 20, "amount": 0.5 }`. */
    fun backgroundLoop(element: JsonElement?): SkinBackgroundLoop? {
        val o = element as? JsonObject
        return SkinBackgroundLoop(
            type = named<SkinBackgroundLoopType>(o?.string("type") ?: text(element)) ?: return null,
            seconds = o?.float("seconds")?.coerceIn(2f, 120f) ?: 20f,
            amount = o?.float("amount")?.coerceIn(0f, 1f) ?: 0.5f,
        )
    }

    /** A background's layers, each read by [background]; a layer has no layers of its own. */
    fun layers(o: JsonObject, background: (JsonObject) -> SkinBackground): List<SkinBackground> =
        (o["layers"] as? JsonArray)?.take(4)?.filterIsInstance<JsonObject>()?.map { background(JsonObject(it - "layers")) }
            ?.filter { it.type != SkinBackgroundType.DEFAULT } ?: emptyList()

    private fun value(o: JsonObject, property: SkinMotionProperty): Float? = o.float(property.key)?.coerceIn(property.min, property.max)

    private fun text(element: JsonElement?): String? = (element as? JsonPrimitive)?.contentOrNull?.take(32)

    private fun millis(seconds: Float): Long = Math.round(seconds * 1000.0)

    private inline fun <reified E : Enum<E>> named(name: String?): E? =
        enumValues<E>().firstOrNull { it.name.equals(name, ignoreCase = true) }
}
