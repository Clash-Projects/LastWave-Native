package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SkinLooksTest {

    @get:Rule val temp = TemporaryFolder()

    // ---- validation

    @Test fun `looks keep only known settings with valid values`() {
        val looks = SkinLooks.parse(
            SkinParser.readManifest(
                """{ "playerStyle": "Orbit", "pureBlack": true, "lyricsSize": 3, "accent": "#abc", "lyricsStyle": "wave",
                     "seekbar": "zigzag", "glass": "yes", "themeMode": 1, "nope": true, "lyricsCentered": null }""",
            ),
        )
        assertThat(looks).containsExactly(
            "playerStyle", "orbit",
            "pureBlack", "true",
            "lyricsSize", "1.5",
            "accent", "#AABBCC",
            "lyricsStyle", "default",
        )
    }

    @Test fun `a look writes every entry its setting stores, a later look winning a shared one`() {
        val writes = SkinLooks.writes(mapOf("colorMode" to "dynamic", "accent" to "#AABBCC", "seekbar" to "wavy"))
        assertThat(writes).containsExactly(
            "lw_accent", "s:#AABBCC",
            "lw_accentLight", "s:#AABBCC",
            "lw_accentMode", "s:dynamic",
            "lw_lastwave_theme", "b:false",
            "lw_seekbar_style", "s:wavy",
            "lw_wavy_seekbar_enabled", "b:true",
        )
    }

    @Test fun `a skin manifest carries its looks`() {
        val skin = SkinParser.parse("""{ "name": "L", "looks": { "lyricsSize": 0.7, "miniPlayer": "button" } }""", temp.root, "l")
        assertThat(skin.looks).containsExactly("lyricsSize", "0.7", "miniPlayer", "button")
    }

    // ---- restore

    private class FakeSettings(vararg start: Pair<String, String>) : LookSettings {
        val values = mutableMapOf(*start)
        var writes = 0
        var failNextWrite = false
        override suspend fun read(keys: Set<String>) = values.filterKeys { it in keys }
        override suspend fun write(changes: Map<String, String?>) {
            if (failNextWrite) { failNextWrite = false; throw IllegalStateException("died") }
            writes++
            changes.forEach { (k, v) -> if (v == null) values.remove(k) else values[k] = v }
        }
    }

    private class FakeBackups : LookBackups {
        val saved = mutableMapOf<String, LookBackup>()
        var failOn: ((LookBackup?) -> Boolean)? = null
        override fun all() = saved.toMap()
        override fun put(key: String, backup: LookBackup?) {
            if (failOn?.invoke(backup) == true) { failOn = null; throw IllegalStateException("died") }
            if (backup == null) saved.remove(key) else saved[key] = backup
        }
    }

    private val mode = "lw_themeMode"
    private fun dark() = mapOf(mode to "s:dark")

    @Test fun `the user's value comes back once no skin sets it, and an unset one is unset again`() = runBlocking {
        val settings = FakeSettings(mode to "s:system")
        val backups = FakeBackups()
        val restore = SkinLookRestore(settings, backups)
        restore.sync(dark() + ("lw_md3NavBar" to "b:true"))
        assertThat(settings.values).containsExactly(mode, "s:dark", "lw_md3NavBar", "b:true")
        restore.sync(emptyMap())
        assertThat(settings.values).containsExactly(mode, "s:system")
        assertThat(backups.saved).isEmpty()
    }

    @Test fun `syncing the same looks again writes nothing`() = runBlocking {
        val settings = FakeSettings(mode to "s:system")
        val restore = SkinLookRestore(settings, FakeBackups())
        restore.sync(dark())
        val writes = settings.writes
        restore.sync(dark())
        assertThat(settings.writes).isEqualTo(writes)
    }

    @Test fun `a setting changed by hand while the skin is on stays the user's`() = runBlocking {
        val settings = FakeSettings(mode to "s:system")
        val backups = FakeBackups()
        val restore = SkinLookRestore(settings, backups)
        restore.sync(dark())
        settings.values[mode] = "s:light"
        restore.sync(dark())
        assertThat(settings.values[mode]).isEqualTo("s:light")
        restore.sync(emptyMap())
        assertThat(settings.values[mode]).isEqualTo("s:light")
        assertThat(backups.saved).isEmpty()
    }

    @Test fun `a hand change seen only when the skin goes off is kept`() = runBlocking {
        val settings = FakeSettings(mode to "s:system")
        val restore = SkinLookRestore(settings, FakeBackups())
        restore.sync(dark())
        settings.values[mode] = "s:light"
        restore.sync(emptyMap())
        assertThat(settings.values[mode]).isEqualTo("s:light")
    }

    @Test fun `switching to a skin with another value still restores the user's own`() = runBlocking {
        val settings = FakeSettings(mode to "s:system")
        val restore = SkinLookRestore(settings, FakeBackups())
        restore.sync(dark())
        restore.sync(mapOf(mode to "s:light"))
        assertThat(settings.values[mode]).isEqualTo("s:light")
        restore.sync(emptyMap())
        assertThat(settings.values[mode]).isEqualTo("s:system")
    }

    @Test fun `death before the write lands is finished by the next start`() = runBlocking {
        val settings = FakeSettings(mode to "s:system")
        val backups = FakeBackups()
        settings.failNextWrite = true
        runCatching { SkinLookRestore(settings, backups).sync(dark()) }
        assertThat(settings.values[mode]).isEqualTo("s:system")
        assertThat(backups.saved.getValue(mode).confirmed).isFalse()

        val restarted = SkinLookRestore(settings, backups)
        restarted.sync(dark())
        assertThat(settings.values[mode]).isEqualTo("s:dark")
        assertThat(backups.saved.getValue(mode).confirmed).isTrue()
        restarted.sync(emptyMap())
        assertThat(settings.values[mode]).isEqualTo("s:system")
    }

    @Test fun `death after the write but before it is confirmed still restores`() = runBlocking {
        val settings = FakeSettings(mode to "s:system")
        val backups = FakeBackups()
        backups.failOn = { it?.confirmed == true }
        runCatching { SkinLookRestore(settings, backups).sync(dark()) }
        assertThat(settings.values[mode]).isEqualTo("s:dark")

        SkinLookRestore(settings, backups).sync(emptyMap())
        assertThat(settings.values[mode]).isEqualTo("s:system")
        assertThat(backups.saved).isEmpty()
    }

    @Test fun `death mid restore leaves the user's value and a clean slate`() = runBlocking {
        val settings = FakeSettings(mode to "s:system")
        val backups = FakeBackups()
        SkinLookRestore(settings, backups).sync(dark())
        backups.failOn = { it == null }
        runCatching { SkinLookRestore(settings, backups).sync(emptyMap()) }
        assertThat(settings.values[mode]).isEqualTo("s:system")

        SkinLookRestore(settings, backups).sync(emptyMap())
        assertThat(settings.values[mode]).isEqualTo("s:system")
        assertThat(backups.saved).isEmpty()
    }

    // ---- layered skins

    private fun skinDir(name: String, vararg files: String): File =
        temp.newFolder(name).also { dir -> files.forEach { File(dir, it).apply { parentFile?.mkdirs() }.writeText("x") } }

    private val first = """{ "name": "A", "theme": { "corners": "square" },
        "player": { "background": { "type": "image", "image": "bg.png" } }, "pages": [], "looks": { "pureBlack": false } }"""
    private val second = """{ "name": "B", "theme": { "corners": "round", "outline": 2, "font": "f.ttf" },
        "player": { "overlay": "bg.png" }, "miniPlayer": { "image": "bg.png" }, "looks": { "pureBlack": true, "glass": true },
        "code": { "file": "x.dex" }, "settings": [ { "id": "s", "type": "switch" } ] }"""

    @Test fun `each section comes from the first skin that sets it`() {
        val a = skinDir("a", "bg.png")
        val b = skinDir("b", "bg.png", "f.ttf")
        val merged = SkinLayers.merge(listOf(SkinParser.readManifest(first)!! to a, SkinParser.readManifest(second)!! to b))
        val m = SkinLayers.MARK
        assertThat(merged.keys).containsExactly("name", "player", "pages", "miniPlayer", "theme", "looks").inOrder()
        assertThat(merged["name"]).isEqualTo(JsonPrimitive("A"))
        assertThat(merged["player"].toString()).isEqualTo("""{"background":{"type":"image","image":"bg.png"}}""")
        assertThat((merged["miniPlayer"] as JsonObject)["image"]).isEqualTo(JsonPrimitive("${m}1/bg.png"))
        val theme = merged["theme"] as JsonObject
        assertThat(theme.keys).containsExactly("corners", "outline", "font").inOrder()
        assertThat(theme["corners"]).isEqualTo(JsonPrimitive("square"))
        assertThat(theme["font"]).isEqualTo(JsonPrimitive("${m}1/f.ttf"))
        assertThat(merged["looks"].toString()).isEqualTo("""{"pureBlack":false,"glass":true}""")
    }

    @Test fun `a merged skin finds each file in the folder of the skin that named it`() {
        val a = skinDir("a", "bg.png")
        val b = skinDir("b", "bg.png", "f.ttf")
        val skins = listOf(SkinParser.parse(first, a, "a"), SkinParser.parse(second, b, "b"))
        val texts = mapOf("a" to first, "b" to second)
        val skin = SkinLayers.combine(skins) { SkinParser.readManifest(texts.getValue(it.id)) }

        assertThat(skin.id).isEqualTo("a")
        assertThat(skin.code).isNull()
        assertThat(skin.settings).isEmpty()
        assertThat(skin.theme.corners).isEqualTo(SkinCorners.SQUARE)
        assertThat(skin.theme.outline).isEqualTo(2f)
        assertThat(skin.looks).containsExactly("pureBlack", "false", "glass", "true")
        assertThat(skin.file(skin.player?.background?.image)).isEqualTo(File(a, "bg.png"))
        assertThat(skin.file(skin.mini?.image)).isEqualTo(File(b, "bg.png"))
        assertThat(skin.file(skin.theme.font)).isEqualTo(File(b, "f.ttf"))
        // The player section is the first skin's, so the second's overlay is not taken.
        assertThat(skin.player?.overlay).isNull()
    }

    @Test fun `one skin on is that skin, and a mark a skin forged names nothing`() {
        val a = skinDir("a", "bg.png")
        val skin = SkinParser.parse(first, a, "a")
        assertThat(SkinLayers.combine(listOf(skin)) { error("not read") }).isSameInstanceAs(skin)
        assertThat(skin.file("${SkinLayers.MARK}0/bg.png")).isNull()

        val forged = SkinParser.readManifest("""{ "name": "A", "miniPlayer": { "image": "${SkinLayers.MARK}1/bg.png" } }""")!!
        val merged = SkinLayers.merge(listOf(forged to a, SkinParser.readManifest(second)!! to skinDir("b", "bg.png")))
        assertThat(merged.toString()).contains(""""miniPlayer":{"image":""}""")
    }
}
