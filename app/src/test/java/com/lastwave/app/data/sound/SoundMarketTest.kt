package com.lastwave.app.data.sound

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Only in CI, which points SOUND_MODULES at the marketplace's folder: reads
 * every module and leaves what the engine gets for SoundGraphTest to play. A module that cannot be read is reported, not a failure of the app.
 */
class SoundMarketTest {
    @Test
    fun `the marketplace is read`() {
        val folder = System.getenv("SOUND_MODULES")?.let(::File)
        assumeTrue(folder != null && folder.isDirectory)
        val out = File(folder!!.parentFile, "programs").apply { mkdirs() }
        for (module in folder.listFiles().orEmpty().filter { it.isDirectory }) {
            try {
                val spec = SoundParser.parse(File(module, SoundParser.MANIFEST).readText())
                val bytes = ByteBuffer.allocate(spec.program.size * 4).order(ByteOrder.LITTLE_ENDIAN)
                spec.program.forEach(bytes::putFloat)
                File(out, "${spec.id}.program").writeBytes(bytes.array())
            } catch (e: InvalidSound) {
                File(out, "${module.name}.problem").writeText("FAIL  ${module.name}: ${e.message}\n")
            }
        }
    }
}
