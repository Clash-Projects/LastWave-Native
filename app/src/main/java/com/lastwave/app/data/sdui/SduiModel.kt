package com.lastwave.app.data.sdui

import androidx.compose.runtime.Immutable

/** The newest payload this app understands. */
const val SDUI_SCHEMA = 1

@Immutable
data class SduiDocument(val pollSeconds: Long, val campaigns: List<SduiCampaign>)

@Immutable
data class SduiCampaign(
    val id: String,
    val rev: Long,
    val surface: String,
    val priority: Int,
    val startsAt: Long?,
    val endsAt: Long?,
    val dismissible: Boolean,
    val hideAfterClick: Boolean,
    val target: SduiTarget,
    val root: SduiNode,
    val tablet: SduiNode?,
    /** Opened by its author: always shown and never counted. */
    val preview: Boolean = false,
    /** Closing it only lasts until the next day. */
    val returnsDaily: Boolean = false,
) {
    val key: String get() = "$id:$rev"
}

@Immutable
data class SduiTarget(
    val minVersion: Int = 0,
    val maxVersion: Int = Int.MAX_VALUE,
    val minSdk: Int = 0,
    val form: String? = null,
    val languages: List<String> = emptyList(),
    val percent: Int = 100,
)

/** What this phone is, as far as targeting needs to know. It never leaves the phone. */
@Immutable
data class SduiDevice(val version: Int, val sdk: Int, val tablet: Boolean, val language: String)

/** A theme token or a fixed ARGB color, with a second one for dark theme. */
@Immutable
data class SduiColor(val light: Paint, val dark: Paint = light) {
    @Immutable
    data class Paint(val token: String? = null, val argb: Int = 0, val alpha: Float = 1f)
}

/** One color is a flat fill, several are a gradient with a CSS angle. */
@Immutable
data class SduiFill(val colors: List<SduiColor>, val angle: Float = 180f)

/** The text itself, or one text per language with a "default". */
@Immutable
data class SduiText(val values: Map<String, String>) {
    fun get(language: String): String =
        values[language] ?: values[language.substringBefore('-')] ?: values["default"].orEmpty()
}

@Immutable
data class SduiEdges(val start: Float, val top: Float, val end: Float, val bottom: Float)

@Immutable
data class SduiMotion(val type: String, val delay: Int, val duration: Int)

@Immutable
data class SduiBorder(val width: Float, val color: SduiColor)

sealed interface SduiSize {
    data object Fill : SduiSize
    data object Wrap : SduiSize
    data class Fixed(val dp: Float) : SduiSize
}

@Immutable
data class SduiAction(val type: String, val args: Map<String, SduiText>, val dismiss: Boolean)

/** What every element can have. */
@Immutable
data class SduiLook(
    val width: SduiSize? = null,
    val height: SduiSize? = null,
    val maxWidth: Float? = null,
    val weight: Float? = null,
    val aspect: Float? = null,
    val margin: SduiEdges? = null,
    val padding: SduiEdges? = null,
    val background: SduiFill? = null,
    val radius: Float? = null,
    val border: SduiBorder? = null,
    val opacity: Float = 1f,
    val rotate: Float = 0f,
    val align: String? = null,
    val position: String? = null,
    val x: Float = 0f,
    val y: Float = 0f,
    val w: Float = 50f,
    val h: Float? = null,
    val action: SduiAction? = null,
    val enter: SduiMotion? = null,
    val accent: SduiMotion? = null,
    val form: String? = null,
    val theme: String? = null,
    val label: SduiText? = null,
)

@Immutable
data class SduiNode(val look: SduiLook, val content: SduiContent)

@Immutable
data class SduiTextStyle(
    val style: String,
    val size: Float?,
    val weight: Int?,
    val color: SduiColor?,
    val align: String,
    val lineHeight: Float? = null,
    val letterSpacing: Float? = null,
)

@Immutable
sealed interface SduiContent {
    data class Stack(
        val row: Boolean,
        val children: List<SduiNode>,
        val gap: Float,
        val justify: String,
        val items: String,
        val scroll: Boolean,
    ) : SduiContent
    data class Layers(val children: List<SduiNode>) : SduiContent
    data class Canvas(val children: List<SduiNode>) : SduiContent
    data class Text(
        val text: SduiText,
        val rich: Boolean,
        val style: SduiTextStyle,
        val maxLines: Int,
        val italic: Boolean,
        val underline: Boolean,
    ) : SduiContent
    data class Countdown(val to: Long, val done: SduiText?, val style: SduiTextStyle) : SduiContent
    data class Image(val src: String, val darkSrc: String?, val fit: String, val tint: SduiColor?) : SduiContent
    data class Icon(val name: String, val size: Float, val color: SduiColor?) : SduiContent
    data class Button(
        val text: SduiText,
        val variant: String,
        val icon: String?,
        val color: SduiColor?,
        val textColor: SduiColor?,
    ) : SduiContent
    data class Spacer(val size: Float?) : SduiContent
    data class Divider(val color: SduiColor?, val thickness: Float) : SduiContent
    data class Progress(val value: Float, val color: SduiColor?, val track: SduiColor?) : SduiContent
    data class Carousel(val pages: List<SduiNode>, val autoplay: Long, val dots: Boolean) : SduiContent
    data class Html(val html: String, val fallback: SduiNode?) : SduiContent
}
