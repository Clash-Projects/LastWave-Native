package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Test
import java.io.File

/** The skins bundled in assets: each must read cleanly and ship every file it names. */
class SampleSkinsTest {
    private val samples = File("src/main/assets/skins").listFiles { f -> f.isDirectory }.orEmpty().sortedBy { it.name }
    private val FileName = Regex("""[^\s"{}$#]+\.(png|jpe?g|webp|gif|ttf|otf|agsl|ogg|wav|mp3|mp4)""", RegexOption.IGNORE_CASE)

    private fun strings(e: JsonElement): List<String> = when (e) {
        is JsonObject -> e.values.flatMap(::strings)
        is JsonArray -> e.flatMap(::strings)
        is JsonPrimitive -> if (e.isString) listOf(e.content) else emptyList()
    }

    @Test fun thereAreSamples() {
        assertThat(samples.size).isAtLeast(4)
    }

    @Test fun everySampleParsesAsItsFolder() {
        for (dir in samples) {
            val text = File(dir, SkinParser.MANIFEST).readText()
            val skin = SkinParser.parse(text, dir, "fallback")
            assertThat(skin.id).isEqualTo(dir.name)
            assertThat(skin.player).isNotNull()
            // Every element the sample writes is one the parser keeps.
            val raw = SkinParser.readManifest(text)!!.obj("player")!!["elements"] as JsonArray
            assertThat(skin.player!!.pages.single()).hasSize(raw.size)
            // Every option both ways still reads.
            for (option in skin.options) {
                SkinParser.parse(text, dir, "fallback", choice = { if (it == option.id) !option.on else null })
            }
        }
    }

    @Test fun everyFileASampleNamesIsInIt() {
        for (dir in samples) {
            val skin = SkinParser.parse(File(dir, SkinParser.MANIFEST).readText(), dir, "fallback")
            val named = strings(SkinParser.readManifest(File(dir, SkinParser.MANIFEST).readText())!!).filter(FileName::matches)
            assertThat(named).isNotEmpty()
            for (path in named) assertWithMessage("${dir.name}: $path").that(skin.file(path)).isNotNull()
        }
    }

    @Test fun samplesStaySmall() {
        for (dir in samples) assertThat(dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }).isLessThan(100_000L)
    }
}
