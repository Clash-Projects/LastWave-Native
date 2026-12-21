package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

class SkinPageOptionsTest {
    /** `@` stands for the `$` a Kotlin string can't hold plainly. */
    private fun parse(text: String, saved: (String) -> String? = { null }) =
        SkinParser.parse(text.trimIndent().replace('@', '$'), File("skin"), "fallback", saved)

    private val text = """
        {
          "name": "Options",
          "settings": [ { "id": "mode", "type": "choice", "choices": ["grid", "list"] } ],
          "pages": [
            { "id": "night", "replace": "home", "when": "@mode=list", "edge": true, "blocks": [ { "type": "heading", "text": "Night" } ] },
            { "id": "broken", "replace": "home", "when": "&&", "blocks": [ { "type": "heading", "text": "x" } ] },
            { "id": "day", "replace": "home", "inSettings": true, "blocks": [ { "type": "heading", "text": "Day" } ] },
            { "id": "extras", "inSettings": true, "when": "@mode=list", "blocks": [
              { "type": "feed" }, { "type": "explore" }, { "type": "livesearch" }, { "type": "artist" }, { "type": "speeddial" },
              { "type": "settings.search" }, { "type": "settings.categories" }, { "type": "lyrics" }, { "type": "player" },
              { "type": "settings.item", "setting": "pureBlack", "text": "Pure black" },
              { "type": "settings.item", "setting": "accent" },
              { "type": "shader", "shader": "fx/wave.agsl", "height": 160 },
              { "type": "shader", "shader": "fx/wave.png" },
              { "type": "shader" },
              { "type": "blur", "blur": 500 },
              { "type": "blur" },
              { "type": "styles" }
            ] }
          ]
        }
    """

    @Test
    fun `a replacing page stands in only while its condition holds`() {
        val grid = parse(text)
        assertThat(grid.pages.map { it.id }).containsExactly("night", "day", "extras").inOrder()
        assertThat(grid.pages.first { it.replace == SkinReplace.HOME && it.applies(grid) }.id).isEqualTo("day")

        val list = parse(text) { if (it == "mode") "list" else null }
        assertThat(list.pages.first { it.replace == SkinReplace.HOME && it.applies(list) }.id).isEqualTo("night")
        assertThat(list.pages.first().edge).isTrue()
        assertThat(list.pages.first { it.id == "day" }.edge).isFalse()
    }

    @Test
    fun `only pages of their own go in Settings, and their when is ignored`() {
        val skin = parse(text)
        assertThat(skin.pages.first { it.id == "day" }.inSettings).isFalse()
        val extras = skin.pages.first { it.id == "extras" }
        assertThat(extras.inSettings).isTrue()
        assertThat(extras.condition).isNull()
    }

    @Test
    fun `new blocks parse and drop what they cannot use`() {
        val blocks = parse(text).pages.first { it.id == "extras" }.blocks
        assertThat(blocks.map { it.type }).containsExactly(
            SkinPageBlockType.FEED, SkinPageBlockType.EXPLORE, SkinPageBlockType.LIVESEARCH, SkinPageBlockType.ARTIST,
            SkinPageBlockType.SPEEDDIAL, SkinPageBlockType.SETTINGS_SEARCH, SkinPageBlockType.SETTINGS_CATEGORIES,
            SkinPageBlockType.LYRICS, SkinPageBlockType.PLAYER, SkinPageBlockType.SETTINGS_ITEM, SkinPageBlockType.SHADER,
            SkinPageBlockType.BLUR, SkinPageBlockType.BLUR, SkinPageBlockType.STYLES,
        ).inOrder()
        assertThat(blocks.single { it.type == SkinPageBlockType.SETTINGS_ITEM }.setting).isEqualTo("pureblack")
        assertThat(blocks.single { it.type == SkinPageBlockType.SHADER }.shader?.file).isEqualTo("fx/wave.agsl")
        assertThat(blocks.filter { it.type == SkinPageBlockType.BLUR }.map { it.blur }).containsExactly(100f, 24f).inOrder()
    }

    @Test
    fun `settings items are the app's plain look switches only`() {
        assertThat(SkinPagesParser.settingItem("pureblack")).isEqualTo(SkinSettingItem("pureBlack", "lw_amoled", false))
        assertThat(SkinPagesParser.settingItem("menuBlur")).isEqualTo(SkinSettingItem("menuBlur", "lw_use_menu_blur", true))
        assertThat(SkinPagesParser.settingItem("accent")).isNull()
        assertThat(SkinPagesParser.settingItem("themeMode")).isNull()
        assertThat(SkinPagesParser.settingItem("lyricsSize")).isNull()
        assertThat(SkinPagesParser.settingItem("miniPlayer")).isNull()
        assertThat(SkinPagesParser.settingItem(null)).isNull()
    }

    @Test
    fun `styles show only when there is a player to pick`() {
        val plain = parse(text) { if (it == "mode") "list" else null }
        assertThat(plain.pages.first { it.id == "extras" }.visibleBlocks(plain).map { it.type }).doesNotContain(SkinPageBlockType.STYLES)

        val withPlayers = parse(text.replace("\"pages\"", "\"player\": { \"name\": \"A\" }, \"players\": [ { \"id\": \"disc\" } ], \"pages\""))
        assertThat(withPlayers.players.map { it.id }).containsExactly(SkinPlayers.MAIN, "disc").inOrder()
        assertThat(withPlayers.pages.first { it.id == "extras" }.visibleBlocks(withPlayers).map { it.type }).contains(SkinPageBlockType.STYLES)
    }
}
