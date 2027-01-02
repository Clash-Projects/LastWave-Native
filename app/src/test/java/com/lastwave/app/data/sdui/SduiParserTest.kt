package com.lastwave.app.data.sdui

import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.lastwave.app.ui.sdui.SDUI_COLORS
import com.lastwave.app.ui.sdui.remaining
import com.lastwave.app.ui.sdui.resolve
import com.lastwave.app.ui.sdui.richText
import com.lastwave.app.ui.sdui.sdui
import com.lastwave.app.ui.sdui.sduiIcon
import com.lastwave.app.ui.sdui.sduiRoute
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

/** Holds the app to its campaign contract: everything a campaign may use must be something this app draws. */
class SduiParserTest {
    private fun fixture(name: String) = Json.parseToJsonElement(javaClass.getResource("/sdui/$name")!!.readText()).jsonObject
    private val contract = fixture("contract.json")
    private fun names(key: String) = contract.getValue(key).jsonArray.map { it.jsonPrimitive.content }

    private fun campaign(root: String, extra: String = "") =
        SduiParser.campaign(Json.parseToJsonElement("""{"id":"a","rev":1,"surface":"home"$extra,"root":$root}""").jsonObject)

    @Test
    fun `every theme token, text style, icon and route in the contract exists in the app`() {
        assertThat(contract.getValue("schema").jsonPrimitive.content).isEqualTo("$SDUI_SCHEMA")
        assertThat(SDUI_COLORS.keys).containsExactlyElementsIn(names("colors"))
        names("textStyles").forEach { assertWithMessage(it).that(Typography().sdui(it)).isNotNull() }
        names("icons").forEach { assertWithMessage(it).that(sduiIcon(it)).isNotNull() }
        val args = listOf("name", "title", "id").associateWith { SduiText(mapOf("default" to "x")) }
        names("routes").forEach {
            val action = SduiAction("open", args + ("route" to SduiText(mapOf("default" to it))), dismiss = false)
            assertWithMessage(it).that(sduiRoute(action, "en")).isNotNull()
        }
    }

    @Test
    fun `a campaign with every element keeps all of them`() {
        val source = fixture("everything.json")
        val parsed = SduiParser.campaign(JsonObject(source + mapOf("id" to JsonPrimitive("a"), "rev" to JsonPrimitive(1))))!!
        val used = types(source.getValue("root"))
        assertThat(count(parsed.root)).isEqualTo(used.size)
        assertThat(used).containsAtLeastElementsIn(names("components"))
    }

    @Test
    fun `hostile numbers are clamped to what Compose accepts`() {
        val look = campaign(
            """{"type":"box","padding":-5,"margin":[1,-2,"x",1e30],"weight":0,"aspect":0,"radius":-1,"opacity":7,
               "width":-3,"height":1e12,"maxWidth":0,"rotate":99999,"children":[]}""",
        )!!.root.look
        assertThat(look.padding).isEqualTo(SduiEdges(0f, 0f, 0f, 0f))
        assertThat(look.margin).isEqualTo(SduiEdges(1f, 0f, 0f, 400f))
        assertThat(look.weight).isEqualTo(0.01f)
        assertThat(look.aspect).isEqualTo(0.1f)
        assertThat(look.radius).isEqualTo(0f)
        assertThat(look.opacity).isEqualTo(1f)
        assertThat(look.width).isEqualTo(SduiSize.Fixed(0f))
        assertThat(look.height).isEqualTo(SduiSize.Fixed(2000f))
        assertThat(look.rotate).isEqualTo(360f)
    }

    @Test
    fun `unknown elements fall back or vanish, and one bad campaign spares the rest`() {
        val root = campaign(
            """{"type":"column","children":[
                {"type":"hologram","fallback":{"type":"text","text":"old"}},{"type":"hologram"},
                {"type":"text"},{"type":"image","src":"https://evil.example/x.png"},7,null,{"type":"spacer","glow":1}]}""",
        )!!.root.content as SduiContent.Stack
        assertThat(root.children.map { it.content::class }).containsExactly(SduiContent.Text::class, SduiContent.Spacer::class).inOrder()

        val document = SduiParser.document(
            """{"poll":1,"campaigns":[5,{"id":"x"},{"id":"new","surface":"home","minSchema":99,"root":{"type":"spacer"}},
                {"id":"ok","surface":"home","root":{"type":"spacer"}}]}""",
        )!!
        assertThat(document.campaigns.map { it.id }).containsExactly("ok")
        assertThat(document.pollSeconds).isEqualTo(300)
        for (junk in listOf("", "null", "[]", "{", "{\"campaigns\":1}")) assertThat(SduiParser.document(junk)).isNull()
    }

    @Test
    fun `size and nesting limits hold`() {
        val wide = campaign("""{"type":"column","children":[${List(5000) { """{"type":"spacer"}""" }.joinToString()}]}""")!!
        assertThat(count(wide.root)).isEqualTo(150)
        val deep = campaign("""{"type":"box","children":[""".repeat(40) + """{"type":"spacer"}""" + "]}".repeat(40))!!
        assertThat(count(deep.root)).isEqualTo(12)
        // A pager inside a pager has no height or width to work with.
        val nested = campaign("""{"type":"carousel","height":90,"children":[{"type":"carousel","height":90,"children":[{"type":"spacer"}]},{"type":"spacer"}]}""")!!
        assertThat((nested.root.content as SduiContent.Carousel).pages).hasSize(1)
    }

    @Test
    fun `colors, languages, rich text and countdown read as documented`() {
        fun color(json: String, dark: Boolean = false) = SduiParser.color(Json.parseToJsonElement(json))?.resolve(darkColorScheme(), dark)
        assertThat(color("\"#11223380\"")).isEqualTo(Color(0x80112233))
        assertThat(color("\"primary\"")).isEqualTo(darkColorScheme().primary)
        assertThat(color("\"primary/50\"")!!.alpha).isWithin(0.01f).of(0.5f)
        assertThat(color("""{"light":"#000000","dark":"#FFFFFF"}""", dark = true)).isEqualTo(Color.White)
        assertThat(color("\"octarine\"")).isNull()
        assertThat(color("\"#12\"")).isNull()

        val text = SduiText(mapOf("default" to "Hello", "pt" to "Olá", "pt-PT" to "Viva"))
        assertThat(listOf("pt-PT", "pt-BR", "fr").map(text::get)).containsExactly("Viva", "Olá", "Hello").inOrder()
        assertThat(richText("a **b** *c* 2 * 3").text).isEqualTo("a b c 2 * 3")
        assertThat(remaining(93_784_000L)).isEqualTo("1d 02h 03m 04s")
        assertThat(remaining(-5L)).isEqualTo("00h 00m 00s")
    }

    @Test
    fun `only documents signed by the right key open`() {
        fun pair() = java.security.KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
        val ours = pair()
        val payload = """{"campaigns":[]}"""
        val signature = java.security.Signature.getInstance("SHA256withECDSA").run {
            initSign(ours.private); update(payload.toByteArray()); Base64.getEncoder().encodeToString(sign())
        }
        fun envelope(body: String) = JsonObject(mapOf("payload" to JsonPrimitive(body), "sig" to JsonPrimitive(signature))).toString()
        val key = SduiSeal.key(Base64.getEncoder().encodeToString(ours.public.encoded))
        assertThat(SduiSeal.open(envelope(payload), key)).isEqualTo(payload)
        assertThat(SduiSeal.open(envelope("$payload "), key)).isNull()
        assertThat(SduiSeal.open(envelope(payload), pair().public)).isNull()
        assertThat(SduiSeal.open("<html>", key)).isNull()
    }

    private fun count(node: SduiNode): Int = 1 + when (val c = node.content) {
        is SduiContent.Stack -> c.children.sumOf(::count)
        is SduiContent.Layers -> c.children.sumOf(::count)
        is SduiContent.Canvas -> c.children.sumOf(::count)
        is SduiContent.Carousel -> c.pages.sumOf(::count)
        else -> 0
    }

    private fun types(node: JsonElement): List<String> = listOf(node.jsonObject.getValue("type").jsonPrimitive.content) +
        (node.jsonObject["children"] as? JsonArray).orEmpty().flatMap(::types)
}
