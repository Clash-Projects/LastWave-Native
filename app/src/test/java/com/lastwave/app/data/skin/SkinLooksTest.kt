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

    // ---- parts

    @Test fun `a skin offers the parts it brings`() {
        fun parts(json: String) = SkinParser.parse(json, temp.root, "a").parts
        assertThat(parts("""{ "name": "A" }""")).isEmpty()
        assertThat(parts("""{ "name": "A", "theme": { "corners": "square" } }""")).containsExactly(SkinPart.INTERFACE)
        assertThat(parts("""{ "name": "A", "player": {} }""")).containsExactly(SkinPart.PLAYER)
        assertThat(parts("""{ "name": "A", "theme": { "lyrics": "custom" } }""")).containsExactly(SkinPart.LYRICS)
    }

    @Test fun `a part sets only the app settings that are its own`() {
        val a = SkinParser.parse("""{ "name": "A", "looks": { "pureBlack": true, "seekbar": "wavy", "lyricsCentered": true } }""", temp.root, "a")
        val b = SkinParser.parse("""{ "name": "B", "looks": { "pureBlack": false, "seekbar": "default" } }""", temp.root, "b")
        assertThat(SkinSet(a, a, a).looks).isEqualTo(a.looks)
        assertThat(SkinSet(ui = a, player = b).looks).containsExactly("pureBlack", "true", "seekbar", "default")
        assertThat(SkinSet(lyrics = a).looks).containsExactly("lyricsCentered", "true")
        assertThat(SkinSet(ui = a, player = b, lyrics = a).partsOf("a")).containsExactly(SkinPart.INTERFACE, SkinPart.LYRICS)
    }

    @Test fun `each part locks only what it takes over`() {
        val full = SkinParser.parse(
            """{ "name": "Ink", "theme": { "colors": { "background": "#fff" }, "glass": false, "lyrics": "custom" },
                 "player": {}, "miniPlayer": {}, "looks": { "lyricsSize": 1.2, "menuBlur": false } }""",
            temp.root, "ink",
        )
        assertThat(SkinSet().locks).isEmpty()
        val ui = SkinSet(ui = full).locks
        assertThat(ui.keys).containsExactly(
            "menuBlur", "accent", "colorMode", "lastWaveTheme", "pureBlack", "nowPlayingColors", "themeMode", "glass", "miniPlayer", "miniTimeline",
        )
        assertThat(ui.values.toSet()).containsExactly("Ink")
        assertThat(SkinSet(player = full).locks.keys).isEqualTo(SkinLooks.PlayerLooks)
        assertThat(SkinSet(lyrics = full).locks.keys).containsExactly("lyricsStyle", "lyricsCentered", "lyricsMovingBackground")
    }
}
