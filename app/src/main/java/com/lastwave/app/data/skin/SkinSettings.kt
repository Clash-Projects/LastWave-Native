package com.lastwave.app.data.skin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.round

enum class SkinSettingType { SLIDER, COLOR, CHOICE, SWITCH, TEXT, PICTURE }

/** One answer of a choice; [patch] is merged over the manifest while it is picked. */
data class SkinChoice(val id: String, val name: String, val patch: JsonObject? = null)

/** Something the user can set in a skin. Values are kept as text; [clean] makes any text one this setting allows. */
data class SkinSetting(
    val id: String,
    val name: String,
    val type: SkinSettingType,
    val description: String? = null,
    val group: String? = null,
    /** Only offered while this holds; a hidden setting keeps its value. */
    val condition: SkinCondition? = null,
    val default: String = "",
    val min: Double = 0.0,
    val max: Double = 1.0,
    /** 0 moves smoothly. */
    val step: Double = 0.0,
    val unit: String = "",
    val choices: List<SkinChoice> = emptyList(),
) {
    fun clean(raw: String?): String = raw?.let(::valid) ?: default

    internal fun valid(raw: String): String? = when (type) {
        SkinSettingType.SLIDER -> raw.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { number ->
            val stepped = if (step > 0) min + round((number - min) / step) * step else number
            plain(stepped.coerceIn(min, max))
        }
        SkinSettingType.COLOR -> SkinParser.color(raw)?.let { "#%08X".format(it.argb) }
        SkinSettingType.CHOICE -> raw.takeIf { choices.any { choice -> choice.id == raw } }
        SkinSettingType.SWITCH -> raw.toBooleanStrictOrNull()?.toString()
        SkinSettingType.TEXT -> raw.take(MAX_TEXT)
        SkinSettingType.PICTURE -> SkinParser.sanitizePath(raw)
    }

    /** [value] as it stands in the manifest; null, a colour or picture nobody picked, leaves the key out. */
    internal fun json(value: String): JsonPrimitive? = when (type) {
        SkinSettingType.SLIDER -> JsonPrimitive(value.toDouble())
        SkinSettingType.SWITCH -> JsonPrimitive(value.toBoolean())
        SkinSettingType.COLOR, SkinSettingType.PICTURE -> if (value.isEmpty()) null else JsonPrimitive(value)
        SkinSettingType.CHOICE, SkinSettingType.TEXT -> JsonPrimitive(value)
    }

    companion object {
        const val MAX_TEXT = 200
    }
}

/** `40`, not `40.0`: the number is also shown, written into texts and compared by conditions. */
private fun plain(number: Double): String {
    val rounded = BigDecimal.valueOf(number).setScale(4, RoundingMode.HALF_UP)
    return if (rounded.signum() == 0) "0" else rounded.stripTrailingZeros().toPlainString()
}

/** The settings a manifest offers; ones that could never hold a value are left out. */
internal fun readSettings(manifest: JsonObject): List<SkinSetting> =
    (manifest["settings"] as? JsonArray)?.take(40)?.mapNotNull { (it as? JsonObject)?.let(::readSetting) }
        ?.distinctBy { it.id } ?: emptyList()

private fun readSetting(o: JsonObject): SkinSetting? {
    val id = o.string("id")?.lowercase()?.takeIf(SettingId::matches) ?: return null
    val type = SkinSettingType.entries.firstOrNull { it.name.equals(o.string("type"), ignoreCase = true) } ?: return null
    fun number(key: String, fallback: Double) = o.float(key)?.toDouble()?.coerceIn(-1e6, 1e6) ?: fallback
    val setting = SkinSetting(
        id = id,
        name = o.label("name") ?: id,
        type = type,
        description = o.string("description")?.take(200)?.takeIf { it.isNotBlank() },
        group = o.label("group"),
        condition = SkinCondition.parse(o.string("when")),
        min = number("min", 0.0),
        max = number("max", 1.0),
        step = number("step", 0.0).coerceAtLeast(0.0),
        unit = o.string("unit")?.take(8).orEmpty(),
        choices = (o["choices"] as? JsonArray)?.take(24)?.mapNotNull(::readChoice)?.distinctBy { it.id } ?: emptyList(),
    )
    val fallback = when (type) {
        SkinSettingType.SLIDER -> if (setting.max > setting.min) plain(setting.min) else return null
        SkinSettingType.CHOICE -> setting.choices.firstOrNull()?.id ?: return null
        SkinSettingType.SWITCH -> "false"
        else -> ""
    }
    return setting.copy(default = (o["default"] as? JsonPrimitive)?.contentOrNull?.let(setting::valid) ?: fallback)
}

/** `"night"` or `{ "id": "night", "name": "Night", "patch": { ... } }`. */
private fun readChoice(element: JsonElement): SkinChoice? {
    val o = element as? JsonObject
    val raw = if (o != null) o["id"] else element
    val id = (raw as? JsonPrimitive)?.contentOrNull?.trim()?.take(128)?.takeIf { it.isNotEmpty() } ?: return null
    return SkinChoice(id, o?.label("name") ?: id.take(48), o?.obj("patch"))
}

private fun JsonObject.label(key: String) = string(key)?.take(48)?.takeIf { it.isNotBlank() }

/**
 * The manifest with the user's [values] in it: patches of picked choices first, then every `"$id"`
 * becomes the value itself and every `{$id}` inside a text its wording. An unknown id stays as written.
 */
internal fun applySettings(manifest: JsonObject, settings: List<SkinSetting>, values: Map<String, String>): JsonObject {
    if (settings.isEmpty()) return manifest
    val patched = settings.fold(manifest) { merged, setting ->
        SkinParser.merge(merged, setting.choices.firstOrNull { it.id == values[setting.id] }?.patch)
    }
    val byId = settings.associateBy { it.id }

    fun fill(element: JsonElement, depth: Int): JsonElement? = when {
        // Nothing a skin can say sits this deep; going on would let a hostile file run the stack out.
        depth > MAX_DEPTH -> element
        element is JsonObject -> JsonObject(
            // A `when` names the setting itself; filled in, `"$crt"` would read as `true` and stop being a condition.
            buildMap { element.forEach { (key, value) -> (if (key == "when") value else fill(value, depth + 1))?.let { put(key, it) } } },
        )
        element is JsonArray -> JsonArray(element.mapNotNull { fill(it, depth + 1) })
        element is JsonPrimitive && element.isString && '$' in element.content -> {
            val text = element.content
            val whole = WholeValue.matchEntire(text)?.let { byId[it.groupValues[1].lowercase()] }
            when {
                whole != null -> whole.json(values.getValue(whole.id))
                // Every mention can grow to a whole setting's text, so only short texts are filled in.
                text.length > MAX_TEMPLATE -> element
                else -> JsonPrimitive(InText.replace(text) { values[it.groupValues[1].lowercase()] ?: it.value })
            }
        }
        else -> element
    }
    // The declarations themselves have been read already.
    return fill(JsonObject(patched - "settings" - "options"), 0) as JsonObject
}

private const val MAX_DEPTH = 48
private const val MAX_TEMPLATE = 1000
private val SettingId = Regex("""[a-z][a-z0-9_-]{0,31}""")
private val WholeValue = Regex("""\$([A-Za-z][A-Za-z0-9_-]*)""")
private val InText = Regex("""\{\$([A-Za-z][A-Za-z0-9_-]*)\}""")
