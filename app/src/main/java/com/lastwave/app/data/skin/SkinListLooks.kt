package com.lastwave.app.data.skin

import kotlinx.serialization.json.JsonObject

/** A second script under each line, fetched only when the skin asks for it. */
enum class SkinSubLine { NONE, TRANSLATED, ROMANIZED, BOTH }

enum class SkinLineAlign { START, CENTER, END }

/** How a lyric line looks before, while or after it is sung. */
data class SkinLyricStage(
    val color: SkinColor? = null,
    val scale: Float = 1f,
    val opacity: Float = 1f,
    /** In dp, Android 12 and newer. */
    val blur: Float = 0f,
)

/** The `custom` lyrics style: a page of its own, or an element on a player page. */
data class SkinLyricsLook(
    val textSize: Float = 26f,
    val weight: Int = 700,
    val font: String? = null,
    val align: SkinLineAlign = SkinLineAlign.START,
    /** Between lines, in dp. */
    val gap: Float = 16f,
    /** Where the sung line rests, 0 top to 1 bottom. */
    val anchor: Float = 0.35f,
    /** How many lines show at once; 0 shows all that fit. */
    val lines: Int = 0,
    val past: SkinLyricStage = SkinLyricStage(opacity = 0.45f),
    /** Its colour is the sung one. */
    val current: SkinLyricStage = SkinLyricStage(),
    val next: SkinLyricStage = SkinLyricStage(opacity = 0.45f),
    /** Words of the current line still to be sung. */
    val unsung: SkinColor? = null,
    val transitionMs: Int = 450,
    /** Above 0 the transition is a spring that overshoots this much. */
    val bounce: Float = 0f,
    /** Sweep word by word when the lyrics have word times. */
    val words: Boolean = true,
    val seek: Boolean = true,
    val subLine: SkinSubLine = SkinSubLine.NONE,
    val subLineSize: Float = 16f,
    val subLineColor: SkinColor? = null,
    /** Share of the height that fades out at the top and at the bottom. */
    val fade: Float = 0.15f,
    /** Moves each word of the sung line; only lyrics with word times. */
    val word: SkinLyricWord? = null,
    /** Paints the sung words, Android 13 and newer. */
    val textShader: SkinShaderRef? = null,
    /** Over the whole lyrics, or behind them with [shaderBehind]. */
    val shader: SkinShaderRef? = null,
    val shaderBehind: Boolean = false,
)

/** The `custom` queue style: a page of its own, or an element on a player page. */
data class SkinQueueLook(
    val title: String? = null,
    val covers: Boolean = true,
    val coverSize: Float = 48f,
    val coverCorner: Float = 8f,
    val numbers: Boolean = false,
    val times: Boolean = true,
    val textSize: Float = 16f,
    val weight: Int = 500,
    val font: String? = null,
    val uppercase: Boolean = false,
    val color: SkinColor? = null,
    /** Artists, numbers and times. */
    val muted: SkinColor? = null,
    val current: SkinColor? = null,
    val currentBackground: SkinColor? = null,
    val corner: Float = 12f,
    val gap: Float = 4f,
    /** How many songs show, counted from the playing one; 0 shows the whole queue. */
    val limit: Int = 0,
    val tap: Boolean = true,
    val reorder: Boolean = true,
    val remove: Boolean = true,
)

internal fun lyricsLook(o: JsonObject?): SkinLyricsLook {
    val d = SkinLyricsLook()
    if (o == null) return d
    return SkinLyricsLook(
        textSize = o.float("textSize")?.coerceIn(8f, 96f) ?: d.textSize,
        weight = o.weight() ?: d.weight,
        font = o.path("font"),
        align = SkinLineAlign.entries.firstOrNull { it.name.equals(o.string("align"), ignoreCase = true) } ?: d.align,
        gap = o.float("gap")?.coerceIn(0f, 96f) ?: d.gap,
        anchor = o.float("anchor")?.coerceIn(0f, 1f) ?: d.anchor,
        lines = o.float("lines")?.toInt()?.coerceIn(0, 40) ?: d.lines,
        past = stage(o.obj("past"), d.past),
        current = stage(o.obj("current"), d.current),
        next = stage(o.obj("next"), d.next),
        unsung = SkinParser.color(o.string("unsung")),
        transitionMs = o.float("transition")?.toInt()?.coerceIn(0, 3000) ?: d.transitionMs,
        bounce = o.float("bounce")?.coerceIn(0f, 1f) ?: d.bounce,
        words = o.bool("words") ?: d.words,
        seek = o.bool("seek") ?: d.seek,
        subLine = SkinSubLine.entries.firstOrNull { it.name.equals(o.string("subLine"), ignoreCase = true) } ?: d.subLine,
        subLineSize = o.float("subLineSize")?.coerceIn(8f, 64f) ?: d.subLineSize,
        subLineColor = SkinParser.color(o.string("subLineColor")),
        fade = o.float("fade")?.coerceIn(0f, 0.45f) ?: d.fade,
        word = lyricWord(o.obj("word")),
        textShader = SkinParser.shader(o["textShader"]),
        shader = SkinParser.shader(o["shader"]),
        shaderBehind = o.obj("shader")?.bool("behind") ?: d.shaderBehind,
    )
}

internal fun queueLook(o: JsonObject?): SkinQueueLook {
    val d = SkinQueueLook()
    if (o == null) return d
    return SkinQueueLook(
        title = o.string("title")?.take(40),
        covers = o.bool("covers") ?: d.covers,
        coverSize = o.float("coverSize")?.coerceIn(24f, 120f) ?: d.coverSize,
        coverCorner = o.float("coverCorner")?.coerceIn(0f, 60f) ?: d.coverCorner,
        numbers = o.bool("numbers") ?: d.numbers,
        times = o.bool("times") ?: d.times,
        textSize = o.float("textSize")?.coerceIn(8f, 40f) ?: d.textSize,
        weight = o.weight() ?: d.weight,
        font = o.path("font"),
        uppercase = o.bool("uppercase") ?: d.uppercase,
        color = SkinParser.color(o.string("color")),
        muted = SkinParser.color(o.string("muted")),
        current = SkinParser.color(o.string("current")),
        currentBackground = SkinParser.color(o.string("currentBackground")),
        corner = o.float("corner")?.coerceIn(0f, 48f) ?: d.corner,
        gap = o.float("gap")?.coerceIn(0f, 48f) ?: d.gap,
        limit = o.float("limit")?.toInt()?.coerceIn(0, 500) ?: d.limit,
        tap = o.bool("tap") ?: d.tap,
        reorder = o.bool("reorder") ?: d.reorder,
        remove = o.bool("remove") ?: d.remove,
    )
}

private fun JsonObject.weight() = float("weight")?.toInt()?.coerceIn(100, 900)

private fun stage(o: JsonObject?, d: SkinLyricStage): SkinLyricStage {
    if (o == null) return d
    return SkinLyricStage(
        color = SkinParser.color(o.string("color")),
        scale = o.float("scale")?.coerceIn(0.3f, 2f) ?: d.scale,
        opacity = o.float("opacity")?.coerceIn(0f, 1f) ?: d.opacity,
        blur = o.float("blur")?.coerceIn(0f, 40f) ?: d.blur,
    )
}
