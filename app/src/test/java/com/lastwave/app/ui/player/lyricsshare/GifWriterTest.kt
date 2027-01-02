package com.lastwave.app.ui.player.lyricsshare

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.math.abs

class GifWriterTest {
    @Test fun framesReadBackAsTheyWereDrawn() {
        val w = 160
        val h = 120
        // Enough different neighbours to fill the code table and start it over.
        val first = IntArray(w * h) { (it % w * 255 / w shl 16) or (it / w * 255 / h shl 8) or (it * 7919 % 97) }
        val second = first.copyOf().also { for (i in 0 until w * 10) it[i] = 0xFFFFFF }
        val bytes = ByteArrayOutputStream().also { out -> GifWriter(out, w, h, 8).use { gif -> gif.frame(first); gif.frame(second) } }.toByteArray()
        val screen = IntArray(w * h)
        val frames = read(bytes, screen)
        assertThat(frames).isEqualTo(2)
        assertThat(screen.indices.all { near(screen[it], second[it]) }).isTrue()
    }

    private fun near(a: Int, b: Int) = listOf(16, 8, 0).all { abs((a shr it and 255) - (b shr it and 255)) <= 48 }

    /** Reads what [GifWriter] writes, by the GIF89a format. */
    private fun read(gif: ByteArray, screen: IntArray): Int {
        fun u(i: Int) = gif[i].toInt() and 255
        var at = 13
        var frames = 0
        while (u(at) != 0x3B) {
            if (u(at) == 0x21) {
                at += 2
                while (u(at) != 0) at += u(at) + 1
                at++
                continue
            }
            assertThat(u(at)).isEqualTo(0x2C)
            val palette = at + 10
            at = palette + 768 + 1
            val data = ByteArrayOutputStream()
            while (u(at) != 0) {
                data.write(gif, at + 1, u(at))
                at += u(at) + 1
            }
            at++
            val pixels = unpack(data.toByteArray())
            assertThat(pixels).hasSize(screen.size)
            pixels.forEachIndexed { i, p -> if (p != 255) screen[i] = (u(palette + p * 3) shl 16) or (u(palette + p * 3 + 1) shl 8) or u(palette + p * 3 + 2) }
            frames++
        }
        return frames
    }

    private fun unpack(data: ByteArray): List<Int> {
        val out = ArrayList<Int>()
        var table = ArrayList<List<Int>>()
        var bits = 9
        var at = 0
        var last: List<Int>? = null
        fun clear() {
            table = ArrayList((0..257).map { listOf(it) })
            bits = 9
            last = null
        }
        while (true) {
            var code = 0
            for (b in 0 until bits) code = code or ((data[(at + b) / 8].toInt() shr ((at + b) % 8) and 1) shl b)
            at += bits
            if (code == 256) { clear(); continue }
            if (code == 257) return out
            val before = last
            val entry = if (code < table.size) table[code] else before!! + before[0]
            out += entry
            if (before != null && table.size < 4096) table += before + entry[0]
            if (table.size == 1 shl bits && bits < 12) bits++
            last = entry
        }
    }
}
