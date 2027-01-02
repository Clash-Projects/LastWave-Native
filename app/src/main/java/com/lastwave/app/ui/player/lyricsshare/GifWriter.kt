package com.lastwave.app.ui.player.lyricsshare

import java.io.Closeable
import java.io.OutputStream
import kotlin.math.abs

/**
 * Writes an endless GIF of [width] x [height] frames, each with its own 255 colours. Pixels that did not
 * change since the last frame are left out, which is most of what keeps a long clip small.
 */
internal class GifWriter(
    private val out: OutputStream,
    private val width: Int,
    private val height: Int,
    private val delayCs: Int,
) : Closeable {
    private val shown = IntArray(width * height)
    private val picked = ByteArray(width * height)
    private val bins = IntArray(width * height)
    private val histogram = IntArray(1 shl 15)
    private val indexOf = ByteArray(1 shl 15)
    private val palette = ByteArray(256 * 3)
    private val keys = IntArray(HASH)
    private val codes = IntArray(HASH)
    private val block = ByteArray(255)
    private var blockSize = 0
    private var pending = 0
    private var pendingBits = 0
    private var first = true

    init {
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        short(width)
        short(height)
        out.write(byteArrayOf(0x70, 0, 0))
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 11))
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(3, 1, 0, 0, 0))
    }

    /** [pixels] row by row as 0xAARRGGBB; alpha is ignored. */
    fun frame(pixels: IntArray) {
        pickColours(pixels)
        // Keep what is there under left-out pixels; one colour stands for "left out".
        out.write(byteArrayOf(0x21, 0xF9.toByte(), 4, 0x05))
        short(delayCs)
        out.write(byteArrayOf(CLEAR_PIXEL.toByte(), 0))
        out.write(0x2C)
        short(0)
        short(0)
        short(width)
        short(height)
        out.write(0x87)
        out.write(palette)
        compress()
        first = false
    }

    override fun close() {
        out.write(0x3B)
        out.close()
    }

    private fun short(value: Int) {
        out.write(value and 0xFF)
        out.write(value shr 8 and 0xFF)
    }

    private fun pickColours(pixels: IntArray) {
        histogram.fill(0)
        for (i in pixels.indices) {
            val new = pixels[i]
            val old = shown[i]
            if (!first && abs((new shr 16 and 255) - (old shr 16 and 255)) + abs((new shr 8 and 255) - (old shr 8 and 255)) + abs((new and 255) - (old and 255)) <= SAME) {
                bins[i] = -1
                continue
            }
            shown[i] = new
            // An ordered pattern hides the steps between the 32 shades a channel keeps.
            val nudge = PATTERN[(i / width and 3) * 4 + (i % width and 3)]
            val bin = five(new shr 16 and 255, nudge) shl 10 or (five(new shr 8 and 255, nudge) shl 5) or five(new and 255, nudge)
            bins[i] = bin
            histogram[bin]++
        }
        medianCut()
        for (i in bins.indices) picked[i] = if (bins[i] < 0) CLEAR_PIXEL.toByte() else indexOf[bins[i]]
    }

    private fun five(channel: Int, nudge: Int) = (channel + nudge).coerceAtMost(255) shr 3

    /** Splits the used colours into up to 255 groups, always the one with the most pixels times spread. */
    private fun medianCut() {
        class Group(val bins: List<Int>) {
            val count = bins.sumOf { histogram[it] }
            val spread = CHANNELS.map { shift -> bins.maxOf { it shr shift and 31 } - bins.minOf { it shr shift and 31 } }
            val weight = if (bins.size < 2) 0L else count.toLong() * spread.max()
        }
        val used = histogram.indices.filter { histogram[it] > 0 }
        palette.fill(0)
        if (used.isEmpty()) return
        val groups = java.util.PriorityQueue<Group>(compareByDescending { it.weight })
        groups += Group(used)
        while (groups.size < CLEAR_PIXEL && groups.peek()!!.weight > 0) {
            val group = groups.poll()!!
            val shift = CHANNELS[group.spread.indexOf(group.spread.max())]
            val sorted = group.bins.sortedBy { it shr shift and 31 }
            var seen = 0
            val half = sorted.indexOfFirst { seen += histogram[it]; seen * 2 >= group.count }.coerceIn(0, sorted.size - 2) + 1
            groups += Group(sorted.subList(0, half))
            groups += Group(sorted.subList(half, sorted.size))
        }
        groups.forEachIndexed { index, group ->
            CHANNELS.forEachIndexed { channel, shift ->
                val sum = group.bins.sumOf { (it shr shift and 31).toLong() * histogram[it] }
                palette[index * 3 + channel] = (sum * 255 / (31L * group.count)).toByte()
            }
            group.bins.forEach { indexOf[it] = index.toByte() }
        }
    }

    private fun compress() {
        out.write(8)
        var next = END + 1
        var bits = 9
        keys.fill(-1)
        put(CLEAR, bits)
        var prefix = picked[0].toInt() and 255
        for (i in 1 until picked.size) {
            val pixel = picked[i].toInt() and 255
            val key = prefix shl 8 or pixel
            var slot = (key * 31 ushr 4) % HASH
            while (keys[slot] != -1 && keys[slot] != key) slot = (slot + 1) % HASH
            if (keys[slot] == key) {
                prefix = codes[slot]
                continue
            }
            put(prefix, bits)
            if (next < 4096) {
                keys[slot] = key
                codes[slot] = next
                if (next == 1 shl bits) bits++
                next++
            } else {
                put(CLEAR, bits)
                keys.fill(-1)
                next = END + 1
                bits = 9
            }
            prefix = pixel
        }
        put(prefix, bits)
        put(END, bits)
        if (pendingBits > 0) byte(pending)
        pending = 0
        pendingBits = 0
        flushBlock()
        out.write(0)
    }

    private fun put(code: Int, bits: Int) {
        pending = pending or (code shl pendingBits)
        pendingBits += bits
        while (pendingBits >= 8) {
            byte(pending and 255)
            pending = pending ushr 8
            pendingBits -= 8
        }
    }

    private fun byte(value: Int) {
        block[blockSize++] = value.toByte()
        if (blockSize == block.size) flushBlock()
    }

    private fun flushBlock() {
        if (blockSize == 0) return
        out.write(blockSize)
        out.write(block, 0, blockSize)
        blockSize = 0
    }

    private companion object {
        const val CLEAR_PIXEL = 255
        const val CLEAR = 256
        const val END = 257
        const val HASH = 9973
        const val SAME = 6
        val CHANNELS = intArrayOf(10, 5, 0)
        val PATTERN = intArrayOf(0, 4, 1, 5, 6, 2, 7, 3, 1, 5, 0, 4, 7, 3, 6, 2)
    }
}
