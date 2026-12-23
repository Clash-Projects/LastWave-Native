package com.lastwave.app.data.sound

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Only in CI, which points SOUND_MODULES at the marketplace's folder: reads
 * every module and leaves what the engine gets, once per preset, for
 * SoundGraphTest to play. A module that cannot be read is reported, not a failure of the app.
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
                val settings = spec.presets.associate { it.name to it.values } + ("default" to emptyMap())
                settings.forEach { (name, values) ->
                    val program = ActiveSound(spec, values).program()
                    val bytes = ByteBuffer.allocate(program.size * 4).order(ByteOrder.LITTLE_ENDIAN)
                    program.forEach(bytes::putFloat)
                    File(out, "${spec.id}.${name.replace(' ', '_')}.program").writeBytes(bytes.array())
                }
            } catch (e: InvalidSound) {
                File(out, "${module.name}.problem").writeText("FAIL  ${module.name}: ${e.message}\n")
            }
        }
    }
}
