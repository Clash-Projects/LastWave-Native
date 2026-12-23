package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class SkinBlocksTest {
    private fun element(json: String) = SkinParser.element(Json.parseToJsonElement(json).jsonObject)

    @Test fun readsARowWithFlowingChildren() {
        val row = element(
            """{ "type": "row", "gap": 8, "arrange": "between", "align": "end", "glass": true, "gradient": ["#000", "#fff"],
                 "children": [ { "type": "button", "action": "add_to_playlist", "weight": 2 }, { "type": "spacer" }, { "type": "nope" } ] }""",
        )!!
        assertThat(row.type).isEqualTo(SkinPlayerElement.ROW)
        assertThat(row.block.gap).isEqualTo(8f)
        assertThat(row.block.arrange).isEqualTo(SkinArrange.BETWEEN)
        assertThat(row.block.align).isEqualTo(SkinArrange.END)
        assertThat(row.block.glass).isTrue()
        assertThat(row.block.gradient).hasSize(2)
        val (button, spacer) = row.block.children
        assertThat(row.block.children).hasSize(2)
        assertThat(button.action).isEqualTo(SkinAction.ADD_TO_PLAYLIST)
        assertThat(button.weight).isEqualTo(2f)
        assertThat(spacer.type).isEqualTo(SkinPlayerElement.SPACER)
        assertThat(spacer.weight).isEqualTo(1f)
    }

    @Test fun aSpacerOnThePageItselfIsDropped() {
        assertThat(SkinNest().elements(Json.parseToJsonElement("""[{ "type": "spacer" }, { "type": "text" }]"""))).hasSize(1)
    }

    @Test fun capsDepthAndCount() {
        var json = """{ "type": "text" }"""
        repeat(10) { json = """{ "type": "column", "children": [$json] }""" }
        var depth = 0
        var at = SkinNest().elements(Json.parseToJsonElement("[$json]")).single()
        while (at.block.children.isNotEmpty()) {
            at = at.block.children.single()
            depth++
        }
        // Six levels: the page's column and five inside it.
        assertThat(depth).isEqualTo(5)
        val many = (1..100).joinToString(",") { """{ "type": "text" }""" }
        val stacks = (1..4).joinToString(",") { """{ "type": "stack", "children": [$many] }""" }
        val read = SkinNest().elements(Json.parseToJsonElement("[$stacks]"))
        assertThat(read.first().block.children).hasSize(64)
        assertThat(read.sumOf { 1 + it.block.children.size }).isEqualTo(200)
    }

    @Test fun progressWithoutAStyleStaysTheSeekBar() {
        assertThat(element("""{ "type": "progress" }""")!!.type).isEqualTo(SkinPlayerElement.SEEKBAR)
        val ring = element("""{ "type": "progress", "style": "RING", "seek": true, "steps": 999 }""")!!
        assertThat(ring.type).isEqualTo(SkinPlayerElement.PROGRESS)
        assertThat(ring.block.style).isEqualTo(SkinProgressStyle.RING)
        assertThat(ring.block.seek).isTrue()
        assertThat(ring.block.steps).isEqualTo(100)
    }

    @Test fun timeIsTextThatShowsTheTime() {
        val time = element("""{ "type": "time" }""")!!
        assertThat(time.type).isEqualTo(SkinPlayerElement.TEXT)
        assertThat(time.text).isEqualTo("{time}")
    }

    @Test fun vectorsKeepSafeData() {
        val vector = element("""{ "type": "vector", "path": "M0 0L1 1", "viewBox": "0 0 10 0" }""")!!
        assertThat(vector.block.path).isEqualTo("M0 0L1 1")
        assertThat(vector.block.viewBox).isEqualTo(SkinViewBox())
        assertThat(element("""{ "type": "vector", "viewBox": "-1 -1 2 2", "path": "${"L".repeat(9000)}" }""")!!.block)
            .isEqualTo(SkinBlock(viewBox = SkinViewBox(-1f, -1f, 2f, 2f)))
        assertThat(element("""{ "type": "shape", "shape": "star" }""")!!.block.path).startsWith("M12 0")
        assertThat(element("""{ "type": "shape", "shape": "blob" }""")!!.block.path).startsWith("M12 0A")
    }

    @Test fun readsConditionsAndActionSpellings() {
        val button = element("""{ "type": "button", "action": "sleep-timer", "when": ["playing", "!${'$'}mode=night", "bad name!"] }""")!!
        assertThat(button.action).isEqualTo(SkinAction.SLEEP_TIMER)
        assertThat(button.conditions).containsExactly(SkinCondition("playing"), SkinCondition("\$mode", "night", negate = true))
        assertThat(element("""{ "type": "button", "action": "lyricsSource", "when": "liked" }""")!!.conditions).hasSize(1)
        assertThat(element("""{ "type": "button", "action": "lyricsSource" }""")!!.action).isEqualTo(SkinAction.LYRICS_SOURCE)
        assertThat(element("""{ "type": "button", "action": "lyricsOptions" }""")!!.action).isEqualTo(SkinAction.LYRICS_OPTIONS)
    }

    @Test fun oldElementsKeepTheDefaultBlock() {
        val box = element("""{ "type": "box", "color": "#ff0000" }""")!!
        assertThat(box.block).isEqualTo(SkinBlock())
        assertThat(box.conditions).isEmpty()
        assertThat(box.weight).isNull()
    }
}
