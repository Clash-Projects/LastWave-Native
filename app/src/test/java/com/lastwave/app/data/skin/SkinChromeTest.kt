package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

class SkinChromeTest {
    private fun chrome(body: String) = SkinParser.parse("""{ "name": "x", $body }""", File("skin"), "x").chrome

    @Test fun absentKeepsLastWaves() {
        assertThat(SkinParser.parse("""{ "name": "x" }""", File("skin"), "x").chrome).isEqualTo(SkinChrome())
        assertThat(chrome(""""navBar": 4, "sheet": [], "appBackground": { "dim": 1 }, "topBar": {}""")).isEqualTo(SkinChrome())
        assertThat(chrome(""""menu": { "enabled": false, "surface": "#000" }""").menu).isNull()
    }

    @Test fun readsAndClampsNavBar() {
        val nav = chrome(
            """
            "navBar": {
              "tabs": ["playlists", "nope", "FEED", "feed"], "icons": { "feed": "i/home.png", "stats": "../x.png" },
              "activeIcons": { "feed": "i/home-on.png" }, "labels": "never", "height": 900, "margin": 0, "corner": -3,
              "background": "#101010", "colors": ["#000", "nope", "#fff"], "angle": 450, "glass": true, "borderWidth": 99,
              "ink": "#888", "active": "#0f0", "indicator": "glow", "iconSize": 2
            }
            """,
        ).navBar!!
        assertThat(nav.tabs).containsExactly(SkinTab.PLAYLISTS, SkinTab.FEED).inOrder()
        assertThat(nav.icons).containsExactly(SkinTab.FEED, "i/home.png")
        assertThat(nav.activeIcons).containsExactly(SkinTab.FEED, "i/home-on.png")
        assertThat(nav.labels).isEqualTo(SkinNavLabels.NEVER)
        assertThat(nav.background).isEqualTo(SkinColor(0xFF101010))
        assertThat(nav.colors).containsExactly(SkinColor(0xFF000000), SkinColor(0xFFFFFFFF)).inOrder()
        assertThat(nav.indicator).isEqualTo(SkinNavIndicator.GLOW)
        assertThat(listOf(nav.height, nav.corner, nav.angle, nav.borderWidth, nav.iconSize)).containsExactly(88f, 0f, 90f, 8f, 16f).inOrder()
        assertThat(nav.clearance).isEqualTo(96f)
    }

    @Test fun feedCannotBeHidden() {
        assertThat(chrome(""""navBar": { "tabs": ["stats"] }""").navBar!!.tabs).containsExactly(SkinTab.FEED, SkinTab.STATS).inOrder()
        assertThat(chrome(""""navBar": { "tabs": [] }""").navBar!!.tabs).isEqualTo(SkinTab.entries)
    }

    @Test fun readsPanelsAndTopBar() {
        val chrome = chrome(
            """
            "sheet": { "surface": "#111", "corner": 500, "dim": 7, "handle": false }, "dialog": { "accent": "#0f0", "borderWidth": 2 },
            "topBar": "Hidden"
            """,
        )
        assertThat(chrome.sheet).isEqualTo(SkinPanel(surface = SkinColor(0xFF111111), corner = 48f, dim = 1f, handle = false))
        assertThat(chrome.dialog).isEqualTo(SkinPanel(accent = SkinColor(0xFF00FF00), borderWidth = 2f))
        assertThat(chrome.menu).isNull()
        assertThat(chrome.topBar).isEqualTo(SkinTopBar.HIDDEN)
    }

    @Test fun appBackgroundCoversItsScreensOnly() {
        val everywhere = chrome(""""appBackground": { "type": "artwork" }""").background!!
        assertThat(everywhere.background.blur).isEqualTo(60f)
        assertThat(everywhere.covers("feed")).isTrue()
        assertThat(everywhere.covers("skins")).isFalse()
        assertThat(everywhere.covers("album_detail")).isFalse()

        val some = chrome(""""appBackground": { "type": "color", "color": "#123", "screens": ["Feed", "skins", 3] }""").background!!
        assertThat(some.covers("feed")).isTrue()
        assertThat(some.covers("stats")).isFalse()
        assertThat(some.covers("skins")).isFalse()
    }
}
