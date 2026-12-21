package com.lastwave.app.data.skin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/**
 * Several skins on at once, resolved into one. For every section the first skin in the order that sets
 * it wins: each top-level part (player, miniPlayer, chrome parts, pages, startup, ...), and inside
 * `theme` and `looks` each field on its own. Name, settings, options and `code` come from the first skin only.
 *
 * Files must still come from the skin that supplied the section, so a path in a later skin's section is
 * rewritten as [MARK], its place in the order, `/`, then the path; [Skin.file] resolves that inside
 * that skin's folder alone.
 */
object SkinLayers {

    const val MARK = '\u0001'

    /** Only ever from the first skin. */
    private val Identity = setOf("format", "id", "name", "author", "version", "preview", "code", "settings", "options")

    /** Merged field by field rather than whole. */
    private val ByField = setOf("theme", "looks")

    private const val MAX_DEPTH = 64

    /** [roots] are each skin's manifest with its options and settings applied, with its folder, first wins. */
    fun merge(roots: List<Pair<JsonObject, File>>): JsonObject {
        val clean = roots.mapIndexed { i, (root, dir) -> JsonObject(root.mapValues { (_, v) -> rewrite(v, i, dir, 0) }) }
        val merged = LinkedHashMap<String, JsonElement>()
        clean.first().forEach { (key, value) -> if (key !in ByField) merged[key] = value }
        clean.drop(1).forEach { root ->
            root.forEach { (key, value) -> if (key !in Identity && key !in ByField && key !in merged) merged[key] = value }
        }
        ByField.forEach { section ->
            val fields = LinkedHashMap<String, JsonElement>()
            clean.forEach { root -> (root[section] as? JsonObject)?.forEach { (k, v) -> fields.putIfAbsent(k, v) } }
            if (fields.isNotEmpty()) merged[section] = JsonObject(fields)
        }
        // Already applied to each skin's own sections; applying the first skin's again would reach into the others'.
        merged.remove("settings")
        merged.remove("options")
        return JsonObject(merged)
    }

    /** The skins on, first wins, as one; [resolved] gives a skin's applied manifest, null when it can't be read. */
    fun combine(skins: List<Skin>, resolved: (Skin) -> JsonObject?): Skin {
        val first = skins.first()
        if (skins.size == 1) return first
        val roots = skins.map { skin -> (resolved(skin) ?: return first) to skin.dir }
        // The first skin's player pick still holds; a later skin's players can't be picked.
        val pick = SkinPlayerPick(first.playerId, listOfNotNull(first.playerId?.let { p -> first.variantId?.let { p to it } }).toMap())
        val parsed = SkinParser.parse(merge(roots).toString(), first.dir, first.id, pick = pick)
        return parsed.copy(
            id = first.id,
            stamp = skins.fold(17L) { acc, skin -> acc * 31 + skin.stamp },
            options = first.options,
            settings = first.settings,
            // `$id` conditions in any section read here; the first skin's value wins a shared id.
            values = skins.asReversed().fold(emptyMap()) { acc, skin -> acc + skin.values },
            sources = skins.map { it.dir },
        )
    }

    // A skin can't name another skin's files: a mark it wrote itself is dropped.
    private fun rewrite(element: JsonElement, index: Int, dir: File, depth: Int): JsonElement = when {
        depth > MAX_DEPTH -> JsonNull
        element is JsonObject -> JsonObject(element.mapValues { (_, v) -> rewrite(v, index, dir, depth + 1) })
        element is JsonArray -> JsonArray(element.map { rewrite(it, index, dir, depth + 1) })
        element is JsonPrimitive && element.isString -> {
            val text = element.content
            val path = if (index > 0) fileIn(dir, text) else null
            when {
                text.startsWith(MARK) -> JsonPrimitive("")
                path != null -> JsonPrimitive("$MARK$index/$path")
                else -> element
            }
        }
        else -> element
    }

    private fun fileIn(dir: File, text: String): String? {
        val path = SkinParser.sanitizePath(text) ?: return null
        val file = File(dir, path)
        return path.takeIf { file.isFile && file.canonicalPath.startsWith(dir.canonicalPath + File.separator) }
    }
}
