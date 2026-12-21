package com.lastwave.app.data.skin

import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricSyllable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.URLEncoder

/** Where a `blur` band is strongest; [NONE] blurs it evenly. */
enum class SkinBlurEdge { NONE, TOP, BOTTOM, RADIAL }

/** What a `bottombar` holds: the sung line and the next song, lyrics and queue pills, or the volume bar. */
enum class SkinBarStyle { CARDS, PILLS, VOLUME }

/** The app settings a skin may switch: only ones that change looks, never data or playback. */
enum class SkinAppSetting { BLUR, GLASS, PUREBLACK, DYNAMICCOLOR }

/** An `action` that carries a value, beyond the fixed [SkinAction]s. */
sealed interface SkinCommand {
    /** A skin setting; a null [value] flips a switch. */
    data class Set(val id: String, val value: String?) : SkinCommand
    /** An https address with `{title}`-style tokens, opened in the browser. */
    data class Link(val template: String) : SkinCommand
    /** The app's search, with text made from tokens. */
    data class Search(val template: String) : SkinCommand
    data class App(val setting: SkinAppSetting, val on: Boolean) : SkinCommand
}

/** What the round-two blocks and touches need on top of a [SkinElement]. */
data class SkinElementExtra(
    /** A blur band's strength, dp. */
    val blur: Float = 24f,
    val edge: SkinBlurEdge = SkinBlurEdge.NONE,
    /** Laid over a blur band, from its weak side to its strong one. */
    val tints: List<SkinColor> = emptyList(),
    val bar: SkinBarStyle = SkinBarStyle.CARDS,
    /** A title over an embedded lyrics or queue view. */
    val header: Boolean = false,
    /** A picture from the queue: `cover`, `next1` to `next10` or `previous`. */
    val source: String? = null,
    /** Letter spacing in em. */
    val spacing: Float = 0f,
    /** The point turns and scales pivot on, shares of the element. */
    val originX: Float = 0.5f,
    val originY: Float = 0.5f,
    val command: SkinCommand? = null,
    /** A fill for bar cards and pills. */
    val fill: SkinColor? = null,
)

internal fun elementExtra(o: JsonObject): SkinElementExtra {
    val defaults = SkinElementExtra()
    val origin = (o["origin"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.toFloatOrNull() }
    return SkinElementExtra(
        blur = o.float("blur")?.coerceIn(0f, 100f) ?: defaults.blur,
        edge = named<SkinBlurEdge>(o.string("progressive")) ?: defaults.edge,
        tints = (o["tint"] as? JsonArray ?: listOfNotNull(o["tint"])).take(4)
            .mapNotNull { SkinParser.color((it as? JsonPrimitive)?.contentOrNull) },
        bar = named<SkinBarStyle>(o.string("style")) ?: defaults.bar,
        header = o.bool("header") ?: defaults.header,
        source = o.string("source")?.lowercase()?.takeIf { it in Sources },
        spacing = o.float("spacing")?.coerceIn(-0.5f, 2f) ?: defaults.spacing,
        originX = origin?.getOrNull(0)?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: defaults.originX,
        originY = origin?.getOrNull(1)?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: defaults.originY,
        command = command(o.string("action")),
        fill = SkinParser.color(o.string("fill")),
    )
}

/** `set:id`, `set:id=value`, `link:https://...`, `search:...` and `app:key=value`; null for anything else. */
internal fun command(raw: String?): SkinCommand? {
    val kind = raw?.substringBefore(':', "")?.lowercase() ?: return null
    val rest = raw.substringAfter(':').trim().take(300)
    return when (kind) {
        "set" -> {
            val id = rest.substringBefore('=').trim().lowercase().takeIf { SettingName.matches(it) } ?: return null
            SkinCommand.Set(id, if ('=' in rest) rest.substringAfter('=').trim().take(SkinSetting.MAX_TEXT) else null)
        }
        "link" -> SkinCommand.Link(rest).takeIf { rest.startsWith("https://", ignoreCase = true) }
        "search" -> SkinCommand.Search(rest).takeIf { rest.isNotEmpty() }
        "app" -> {
            val setting = named<SkinAppSetting>(rest.substringBefore('=').trim().replace("_", "").replace("-", "")) ?: return null
            val on = rest.substringAfter('=', "").trim().toBooleanStrictOrNull() ?: return null
            SkinCommand.App(setting, on)
        }
        else -> null
    }
}

/** [template] with its tokens filled in and made safe for an address; null unless the result is https. */
fun skinLink(template: String, value: (String) -> String?): String? {
    val url = Regex("\\{([a-z][a-z0-9]*)\\}").replace(template) { match ->
        URLEncoder.encode(value(match.groupValues[1]).orEmpty(), "UTF-8").replace("+", "%20")
    }.replace(" ", "%20")
    return url.takeIf { it.startsWith("https://", ignoreCase = true) && it.none { c -> c.isWhitespace() } }
}

/** Ready `enter` animations, used when the skin has none by that name. */
val SkinEnterPresets: Map<String, SkinAnimation> = run {
    val out = SkinEasing.parse("ease-out")!!
    fun preset(vararg tracks: Pair<SkinMotionProperty, Pair<Float, Float>>) = SkinAnimation(
        tracks = tracks.map { (property, range) -> SkinTrack(property, listOf(SkinKey(0f, range.first, out), SkinKey(1f, range.second, out))) },
        durationMs = 450L,
    )
    val fade = SkinMotionProperty.OPACITY to (0f to 1f)
    mapOf(
        "fade" to preset(fade),
        "rise" to preset(fade, SkinMotionProperty.Y to (40f to 0f)),
        "drop" to preset(fade, SkinMotionProperty.Y to (-40f to 0f)),
        "zoom" to preset(fade, SkinMotionProperty.SCALE to (0.8f to 1f)),
        "slidestart" to preset(fade, SkinMotionProperty.X to (-60f to 0f)),
        "slideend" to preset(fade, SkinMotionProperty.X to (60f to 0f)),
    )
}

/** How far the syllable being sung is, 0 to 1; 0 between syllables and without word timing. */
fun wordProgress(positionMs: Long, syllables: List<LyricSyllable>): Float {
    val i = syllables.indexOfLast { it.timeMs <= positionMs }
    if (i < 0) return 0f
    val syllable = syllables[i]
    return lineProgress(positionMs, syllable.timeMs, syllable.durationMs, syllables.getOrNull(i + 1)?.timeMs)
        .takeIf { it < 1f } ?: 0f
}

/** True while a line with words is being sung, false before the first, in gaps and after the last. */
fun isSinging(positionMs: Long, lines: List<LyricLine>): Boolean {
    val i = lines.indexOfLast { it.timeMs <= positionMs }
    val line = lines.getOrNull(i)?.takeIf { it.text.isNotBlank() } ?: return false
    val next = lines.getOrNull(i + 1)?.timeMs
    val end = listOfNotNull(next, (line.timeMs + line.durationMs).takeIf { line.durationMs > 0 }).minOrNull() ?: (line.timeMs + 5000L)
    return positionMs < end
}

private val Sources = setOf("cover", "previous") + (1..10).map { "next$it" }

private val SettingName = Regex("[a-z][a-z0-9_-]{0,31}")

private inline fun <reified T : Enum<T>> named(name: String?): T? =
    enumValues<T>().firstOrNull { it.name.equals(name, ignoreCase = true) }
