package com.lastwave.app.data.skin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** One of a skin's players as the picker lists it. */
data class SkinPlayerChoice(val id: String, val name: String, val variants: List<SkinVariantChoice> = emptyList())

data class SkinVariantChoice(val id: String, val name: String)

/** What the user picked: a player by id, and for each player the sub-style last picked in it. */
data class SkinPlayerPick(val player: String? = null, val variants: Map<String, String> = emptyMap())

/** A row a skin adds to the player's overflow menu; [go] is `sheet:<id>` or `page:<id>`. */
data class SkinMenuRow(
    val title: String?,
    val icon: String? = null,
    val action: SkinAction? = null,
    val go: String? = null,
    val conditions: List<SkinCondition> = emptyList(),
)

/** A panel the skin draws itself, opened with `sheet:<id>`. */
data class SkinSheet(
    val id: String,
    val title: String? = null,
    /** True draws only the skin's own surface; false takes the app's sheet look. */
    val own: Boolean = false,
    /** Share of the screen's height; null fits the content. */
    val height: Float? = null,
    val corner: Float? = null,
    val dim: Float? = null,
    val handle: Boolean = true,
    val background: SkinBackground? = null,
    val elements: List<SkinElement> = emptyList(),
)

/** Which of a skin's players is on, with its sub-style merged in. */
internal class SkinPlayersResolved(
    val choices: List<SkinPlayerChoice>,
    val player: String?,
    val variant: String?,
    /** The player's manifest as it is to be read; null for none. */
    val spec: JsonObject?,
    /** Setting values the picked sub-style holds. */
    val held: Map<String, String>,
)

internal object SkinPlayers {
    const val MAIN = "main"

    private class Variant(val id: String, val name: String, val patch: JsonObject?, val values: Map<String, String>)

    /** Without a `players` list the lone `player` is read exactly as it always was. */
    fun resolve(root: JsonObject, pick: SkinPlayerPick): SkinPlayersResolved {
        val all = all(root)
        if (all.isEmpty()) return SkinPlayersResolved(emptyList(), null, null, root["player"] as? JsonObject, emptyMap())
        val (id, o) = all.firstOrNull { it.first == pick.player } ?: all.first()
        val variants = variants(o)
        val variant = variants.firstOrNull { it.id == pick.variants[id] } ?: variants.firstOrNull()
        return SkinPlayersResolved(
            choices = all.map { (pid, po) -> SkinPlayerChoice(pid, label(po) ?: pid, variants(po).map { SkinVariantChoice(it.id, it.name) }) },
            player = id,
            variant = variant?.id,
            spec = SkinParser.merge(o, variant?.patch),
            held = variant?.values.orEmpty(),
        )
    }

    /** `player` first, as [MAIN], then each of `players` with an id of its own. */
    private fun all(root: JsonObject): List<Pair<String, JsonObject>> {
        val list = root["players"] as? JsonArray ?: return emptyList()
        val main = (root["player"] as? JsonObject)?.takeIf { it.bool("enabled") != false }?.let { MAIN to it }
        val more = list.take(MAX_PLAYERS).mapNotNull { element ->
            val o = (element as? JsonObject)?.takeIf { it.bool("enabled") != false } ?: return@mapNotNull null
            SkinParser.safeId(o.string("id"))?.let { it to o }
        }
        return (listOfNotNull(main) + more).distinctBy { it.first }
    }

    private fun variants(player: JsonObject): List<Variant> =
        (player["variants"] as? JsonArray)?.take(MAX_VARIANTS)?.mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val id = SkinParser.safeId(o.string("id")) ?: return@mapNotNull null
            val values = o.obj("values")?.entries?.take(40)?.mapNotNull { (key, value) ->
                (value as? JsonPrimitive)?.contentOrNull?.let { key.lowercase() to it.take(SkinSetting.MAX_TEXT) }
            }?.toMap().orEmpty()
            Variant(id, label(o) ?: id, o.obj("patch"), values)
        }?.distinctBy { it.id }.orEmpty()

    private fun label(o: JsonObject) = o.string("name")?.take(48)?.takeIf { it.isNotBlank() }

    /** `sheet:<id>` or `page:<id>`, with the id made safe; null for anything else. */
    fun go(name: String?): String? {
        if (name == null) return null
        val kind = name.substringBefore(':', "").lowercase().takeIf { it == "sheet" || it == "page" } ?: return null
        return SkinParser.safeId(name.substringAfter(':'))?.let { "$kind:$it" }
    }

    fun menu(element: JsonElement?): List<SkinMenuRow> =
        (element as? JsonArray)?.take(MAX_ROWS)?.mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            val name = o.string("action")
            val row = SkinMenuRow(
                title = o.string("title")?.take(40)?.takeIf { it.isNotBlank() },
                icon = o.path("icon"),
                action = SkinParser.action(name),
                go = go(name),
                conditions = conditions(o["when"]),
            )
            row.takeIf { (it.action != null || it.go != null) && (it.title != null || it.action != null) }
        }.orEmpty()

    fun sheets(element: JsonElement?): List<SkinSheet> =
        (element as? JsonArray)?.take(MAX_SHEETS)?.mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            val id = SkinParser.safeId(o.string("id")) ?: return@mapNotNull null
            val own = o.string("look")?.lowercase() == "own"
            SkinSheet(
                id = id,
                title = label(o),
                own = own,
                height = o.float("height")?.coerceIn(0.2f, 1f),
                corner = o.float("corner")?.coerceIn(0f, 48f),
                dim = o.float("dim")?.coerceIn(0f, 1f),
                handle = o.bool("handle") ?: !own,
                background = o.obj("background")?.let(SkinParser::background),
                elements = SkinNest().elements(o["elements"]),
            )
        }?.distinctBy { it.id }.orEmpty()

    private const val MAX_PLAYERS = 8
    private const val MAX_VARIANTS = 12
    private const val MAX_ROWS = 8
    private const val MAX_SHEETS = 12
}
