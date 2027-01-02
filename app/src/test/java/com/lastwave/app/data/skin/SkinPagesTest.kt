package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

class SkinPagesTest {
    /** `@` stands for the `$` a Kotlin string can't hold plainly. */
    private fun parse(text: String, saved: (String) -> String? = { null }) =
        SkinParser.parse(text.trimIndent().replace('@', '$'), File("skin"), "fallback", saved)

    private val text = """
        {
          "name": "Pages",
          "settings": [
            { "id": "mode", "type": "choice", "choices": ["grid", "list"] },
            { "id": "extra", "type": "switch", "default": false }
          ],
          "pages": [
            { "id": "home", "replace": "feed", "title": "Hi", "blocks": [
              { "type": "heading", "text": "Hello" },
              { "type": "tabs", "setting": "mode" },
              { "type": "songs", "source": "liked", "layout": "grid", "columns": 40, "limit": 9000 },
              { "type": "albums", "source": "results" },
              { "type": "text", "text": "only with extra", "when": "@extra" },
              { "type": "text", "text": "bad when", "when": "&&" },
              { "type": "button", "text": "More", "go": "page:more" },
              { "type": "button", "text": "Nowhere", "go": "page:missing" },
              { "type": "button", "text": "Away", "go": "https://example.com" },
              { "type": "cover" },
              { "type": "row", "blocks": [ { "type": "row", "blocks": [ { "type": "row", "blocks": [
                { "type": "row", "blocks": [ { "type": "text", "text": "too deep" } ] } ] } ] } ] }
            ] },
            { "id": "more", "blocks": [ { "type": "links", "links": ["liked", "page:home", "nope"] } ] },
            { "id": "album", "replace": "album", "blocks": [
              { "type": "header" }, { "type": "songs" }, { "type": "button", "text": "Go", "go": "shuffle" }
            ] },
            { "id": "set", "replace": "settings", "blocks": [ { "type": "heading", "text": "x" } ] },
            { "id": "empty", "replace": "search", "blocks": [ { "type": "space" }, { "type": "divider" } ] }
          ],
          "startup": { "lines": ["boot"], "seconds": 30 }
        }
    """

    @Test
    fun `pages keep only what the app allows`() {
        val skin = parse(text)
        assertThat(skin.pages.map { it.id }).containsExactly("home", "more", "album", "empty").inOrder()
        assertThat(skin.pages.first().replace).isEqualTo(SkinReplace.HOME)
        assertThat(skin.pages.none { it.id == "set" }).isTrue()

        val home = skin.pages.first().blocks
        // No open album on Home: cover goes, so does a button to a route that is not on the list.
        assertThat(home.map { it.type }).doesNotContain(SkinPageBlockType.COVER)
        assertThat(home.none { it.text == "Away" || it.text == "bad when" }).isTrue()
        val songs = home.first { it.type == SkinPageBlockType.SONGS }
        assertThat(songs.columns).isEqualTo(6)
        assertThat(songs.limit).isEqualTo(500)
        assertThat(songs.source).isEqualTo(SkinSource.LIKED)
        // Results only exist on the Search page, and rows past the depth limit come out empty.
        assertThat(home.map { it.type }).containsNoneOf(SkinPageBlockType.ALBUMS, SkinPageBlockType.ROW)
        assertThat(home.first { it.type == SkinPageBlockType.TABS }.setting).isEqualTo("mode")
    }

    @Test
    fun `links and actions stay on the allowlist`() {
        val skin = parse(text)
        assertThat(skin.pages[1].blocks.single().links).containsExactly(SkinPageGo(SkinRoute.LIKED))
        val album = skin.pages[2].blocks
        assertThat(album.map { it.type }).containsExactly(SkinPageBlockType.HEADER, SkinPageBlockType.SONGS, SkinPageBlockType.BUTTON).inOrder()
        assertThat(album[1].source).isEqualTo(SkinSource.THIS)
        assertThat(album[2].go).isEqualTo(SkinPageGo(SkinRoute.SHUFFLE))
        assertThat(SkinPagesParser.go("shuffle", page = SkinReplace.HOME)).isNull()
        assertThat(SkinPagesParser.go("page:../x", page = null)?.page).isNotEqualTo("../x")
    }

    @Test
    fun `visible blocks follow settings and drop dead links`() {
        val off = parse(text)
        val home = off.pages.first()
        assertThat(home.visibleBlocks(off).map { it.text }).containsNoneOf("only with extra", "Nowhere")
        assertThat(home.visibleBlocks(off).map { it.text }).contains("More")

        val on = parse(text) { if (it == "extra") "true" else null }
        assertThat(on.pages.first().visibleBlocks(on).map { it.text }).contains("only with extra")
        // Only spacing left: nothing to show, so the app's own page stays.
        assertThat(on.pages.first { it.id == "empty" }.visibleBlocks(on)).isEmpty()
    }

    @Test
    fun `startup is capped and a skin without pages is unchanged`() {
        assertThat(parse(text).startup?.seconds).isEqualTo(3f)
        assertThat(parse("""{ "name": "x", "startup": { "seconds": 2 } }""").startup).isNull()
        val plain = parse("""{ "name": "Plain" }""")
        assertThat(plain.pages).isEmpty()
        assertThat(plain.startup).isNull()
    }

    @Test fun theUserCanKeepLastWavesPages() {
        val skin = parse("""{ "name": "x", "pages": [ { "id": "home", "replace": "home", "blocks": [ { "type": "text", "text": "Hi" } ] } ] }""")
        assertThat(skin.pageFor(SkinReplace.HOME)).isNotNull()
        assertThat(skin.pageFor(SkinReplace.LIBRARY)).isNull()
        assertThat(skin.copy(pagesOn = false).pageFor(SkinReplace.HOME)).isNull()
    }

    @Test
    fun `announcements sit under the search bar, or above the first music`() {
        fun at(types: String) = announcementIndex(types.split(' ').map { SkinPageBlock(SkinPageBlockType.valueOf(it)) })
        assertThat(at("SHADER SEARCH ROW SPEEDDIAL SONGS")).isEqualTo(2)
        assertThat(at("SHADER HEADING ROW SPEEDDIAL SONGS")).isEqualTo(3)
        assertThat(at("PICTURE FEED SEARCH")).isEqualTo(1)
        assertThat(at("ALBUMS")).isEqualTo(0)
        assertThat(at("PICTURE TEXT")).isEqualTo(2)
        val nested = listOf(
            SkinPageBlock(SkinPageBlockType.ROW, children = listOf(SkinPageBlock(SkinPageBlockType.SEARCH))),
            SkinPageBlock(SkinPageBlockType.CARD, children = listOf(SkinPageBlock(SkinPageBlockType.SONGS))),
        )
        assertThat(announcementIndex(nested)).isEqualTo(1)
    }
}
