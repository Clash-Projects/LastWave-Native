package com.lastwave.app.skincode

import androidx.compose.ui.unit.IntSize
import com.lastwave.app.data.skin.SkinSurface
import java.nio.Buffer
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** Texts and the action a skin's code asked for, as read back from the sandbox. */
internal data class SkinCodeOutput(val texts: Map<String, String>, val tap: Int = 0, val action: String? = null)

/**
 * The memory a skin's code answers in: the number of the last finished draw request,
 * the length of the text block, the text block, the frame rate it asked for, then the ARGB pixels.
 */
internal object SkinCodeFrame {
    const val DONE_AT = 0
    private const val LENGTH_AT = 4
    private const val TEXT_AT = 8
    const val PIXELS_AT = 24 * 1024
    const val FPS_AT = PIXELS_AT - 4
    private const val TEXT_END = FPS_AT
    private const val MAX_SIDE = 720
    const val MAX_TEXTS = 32
    const val MAX_TEXT = 200
    val Name = Regex("[a-z0-9_]{1,24}")
    /** No text can have this name, so it marks the line with the action. */
    private const val ACTION = "!"

    fun bytes(size: IntSize): Int = PIXELS_AT + size.width * size.height * 4

    /** The picture for a surface this big on screen, scaled down to at most 720 pixels a side. */
    fun fit(width: Int, height: Int): IntSize? {
        if (width <= 0 || height <= 0) return null
        val scale = minOf(1f, MAX_SIDE / maxOf(width, height).toFloat())
        return IntSize((width * scale).roundToInt().coerceIn(1, MAX_SIDE), (height * scale).roundToInt().coerceIn(1, MAX_SIDE))
    }

    fun write(memory: ByteBuffer, output: SkinCodeOutput) {
        val lines = output.texts.map { (name, value) -> "$name=${value.replace('\n', ' ')}" } +
            listOfNotNull(output.action?.let { "$ACTION=${output.tap}:${it.take(32)}" })
        val bytes = lines.joinToString("\n").toByteArray()
        val length = minOf(bytes.size, TEXT_END - TEXT_AT)
        from(memory, TEXT_AT).put(bytes, 0, length)
        memory.putInt(LENGTH_AT, length)
    }

    /** Works on a copy: the sandbox could change the memory between a check and its use. */
    fun read(memory: ByteBuffer): SkinCodeOutput {
        val bytes = ByteArray(memory.getInt(LENGTH_AT).coerceIn(0, TEXT_END - TEXT_AT))
        from(memory, TEXT_AT).get(bytes)
        val texts = LinkedHashMap<String, String>()
        var tap = 0
        var action: String? = null
        String(bytes).split('\n').take(MAX_TEXTS + 1).forEach { line ->
            val name = line.substringBefore('=', "")
            val value = line.substringAfter('=')
            if (name == ACTION) {
                tap = value.substringBefore(':').toIntOrNull() ?: 0
                action = value.substringAfter(':').take(32)
            } else if (Name.matches(name) && texts.size < MAX_TEXTS) {
                texts[name] = value.filterNot(Char::isISOControl).take(MAX_TEXT)
            }
        }
        return SkinCodeOutput(texts, tap, action)
    }

    /** The frames a second to ask for: what the code wanted (0 until it asks), within 1 to 60 and [cap]. */
    fun fps(wanted: Int, cap: Int): Int = (if (wanted <= 0) DEFAULT_FPS else wanted).coerceIn(1, MAX_FPS).coerceAtMost(cap)

    const val DEFAULT_FPS = 30
    const val MAX_FPS = 60

    /** A key going down or up as one int for the sandbox: its number in [SkinSurface.Keys] and the state. */
    fun key(name: String, pressed: Boolean): Int? =
        SkinSurface.Keys.indexOf(name).takeIf { it >= 0 }?.let { (it shl 1) or if (pressed) 1 else 0 }

    /** The key number and state in [packed], or null for one that names no key. */
    fun unkey(packed: Int): Pair<Int, Boolean>? =
        (packed ushr 1).takeIf { it < SkinSurface.Keys.size }?.let { it to ((packed and 1) == 1) }

    fun from(memory: ByteBuffer, index: Int): ByteBuffer = memory.duplicate().also { seek(it, index) }

    // Through Buffer: ByteBuffer.position has another signature before Android 9.
    private fun seek(buffer: Buffer, index: Int) {
        buffer.position(index)
    }
}

/**
 * True for the uids Android gives isolated processes. Process.isIsolated() is public only from API 28.
 */
internal fun isIsolatedUid(uid: Int): Boolean = uid % 100_000 in 90_000..99_999
