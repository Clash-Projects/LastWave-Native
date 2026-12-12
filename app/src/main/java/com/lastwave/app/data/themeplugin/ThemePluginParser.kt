package com.lastwave.app.data.themeplugin

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.roundToInt

/**
 * Pure Kotlin declarative parser for LastWave theme/palette plugins.
 * Extracts color and optical Liquid Glass tokens safely from JSON manifests,
 * palette JSONs, and CSS custom-property stylesheets without executing JS/scripts.
 */
object ThemePluginParser {

    const val APPLE_LIQUID_GLASS_ID = "apple-liquid-glass"
    private const val MAX_ARCHIVE_BYTES = 2 * 1024 * 1024
    private const val MAX_ENTRY_BYTES = 512 * 1024

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val hexColorRegex = Regex("""#(?:[0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})\b""")
    private val rgbaColorRegex = Regex("""rgba?\(\s*(\d{1,3})\s*,\s*(\d{1,3})\s*,\s*(\d{1,3})(?:\s*[,/]\s*([\d.]+%?))?\s*\)""")
    private val numberPxRegex = Regex("""(-?\d+(?:\.\d+)?)""")

    fun builtInAppleLiquidGlassPlugin(): InstalledThemePlugin = InstalledThemePlugin(
        id = APPLE_LIQUID_GLASS_ID,
        name = "Apple Liquid Glass",
        version = "1.2.1",
        type = "theme",
        author = "LastWave Community",
        description = "iOS 26 / macOS Tahoe translucent glass across chrome, headers, navigation bar, and player controls with directional specular rims.",
        tags = listOf("liquid-glass", "apple", "ios", "tahoe", "translucent", "glass"),
        swatch = listOf("#0C0C10", "#18181F", "#FA2D48", "#FFFFFF"),
        variants = listOf(
            ThemePluginVariantSpec(
                id = "regular",
                name = "Regular",
                swatch = listOf("#0C0C10", "#18181F", "#FA2D48"),
                style = "regular",
                accentHex = "#FA2D48",
                backgroundHex = "#0C0C10",
                surfaceHex = "#16161C",
                blurDp = 16f,
                saturation = 1.55f,
                tintAlpha = 0.22f,
            ),
            ThemePluginVariantSpec(
                id = "clear",
                name = "Clear",
                swatch = listOf("#08080C", "#14141B", "#64D2FF"),
                style = "clear",
                accentHex = "#64D2FF",
                backgroundHex = "#090A0F",
                surfaceHex = "#13151E",
                blurDp = 10f,
                saturation = 1.68f,
                tintAlpha = 0.11f,
            ),
            ThemePluginVariantSpec(
                id = "obsidian",
                name = "Obsidian",
                swatch = listOf("#050507", "#111218", "#FF453A"),
                style = "obsidian",
                accentHex = "#FF453A",
                backgroundHex = "#060608",
                surfaceHex = "#111216",
                blurDp = 18f,
                saturation = 1.45f,
                tintAlpha = 0.34f,
            ),
            ThemePluginVariantSpec(
                id = "frost",
                name = "Frost",
                swatch = listOf("#ECEEF4", "#FFFFFF", "#FA2D48"),
                style = "frost",
                accentHex = "#FA2D48",
                backgroundHex = "#ECEEF4",
                surfaceHex = "#F7F8FC",
                blurDp = 22f,
                saturation = 1.38f,
                tintAlpha = 0.28f,
            ),
        ),
        tokens = ThemePluginTokens(
            accentHex = "#FA2D48",
            lightAccentHex = "#E01E37",
            darkBackgroundHex = "#0C0C10",
            darkSurfaceHex = "#16161C",
            lightBackgroundHex = "#F2F4F8",
            lightSurfaceHex = "#FFFFFF",
            glassStyle = "regular",
            blurDp = 16f,
            saturation = 1.55f,
            tintAlpha = 0.22f,
            prefersLiquidGlass = true,
        ),
        sourceKind = InstalledThemePlugin.SOURCE_BUILTIN,
        updatedAt = "2026-12-11",
    )

    fun parseRegistry(jsonText: String): List<StoreRegistryPluginItem> =
        runCatching { parseRegistryOrThrow(jsonText) }.getOrElse { emptyList() }

    fun parseRegistryOrThrow(jsonText: String): List<StoreRegistryPluginItem> {
        val decoded = json.decodeFromString<StoreRegistryResponse>(jsonText)
        return decoded.plugins.filter { it.type in setOf("theme", "palette") }
    }

    internal fun extractManifestEntryPath(manifestJson: String): String? =
        runCatching { json.decodeFromString<RawPluginManifest>(manifestJson).entry?.trimStart('/')?.takeIf { it.isNotEmpty() } }
            .getOrNull()

    fun parseManifestAndEntry(
        manifestJson: String,
        entryContent: String?,
        sourceKind: String = InstalledThemePlugin.SOURCE_LOCAL,
        fallbackItem: StoreRegistryPluginItem? = null,
    ): InstalledThemePlugin? {
        val raw = runCatching { json.decodeFromString<RawPluginManifest>(manifestJson) }.getOrNull()
            ?: return fallbackItem?.let { fromRegistryOnly(it, sourceKind) }

        val id = raw.id.ifBlank { fallbackItem?.id.orEmpty() }.trim()
        val name = raw.name.ifBlank { fallbackItem?.name.orEmpty() }.trim()
        if (id.isBlank() || name.isBlank()) return null

        val type = raw.type.ifBlank { fallbackItem?.type ?: "theme" }
        val swatch = raw.swatch.ifEmpty { fallbackItem?.swatch.orEmpty() }.mapNotNull(::normalizeHex)
        val variants = raw.variants.ifEmpty { fallbackItem?.variants.orEmpty() }
        val tags = raw.tags.ifEmpty { fallbackItem?.tags.orEmpty() }

        val entryTokens = when {
            entryContent.isNullOrBlank() -> null
            entryContent.trimStart().startsWith("{") -> parseJsonTokens(entryContent)
            else -> parseCssTokens(entryContent)
        }

        val manifestColors = raw.colors.orEmpty()
        val accentHex = normalizeHex(raw.tokens?.accentHex)
            ?: normalizeHex(raw.accent)
            ?: normalizeHex(raw.primary)
            ?: normalizeHex(manifestColors["accent"])
            ?: normalizeHex(manifestColors["primary"])
            ?: entryTokens?.accentHex
            ?: pickAccentFromSwatch(swatch)
            ?: variants.firstOrNull()?.swatch?.firstNotNullOfOrNull(::normalizeHex)

        val darkBg = normalizeHex(raw.tokens?.darkBackgroundHex)
            ?: normalizeHex(raw.background)
            ?: normalizeHex(manifestColors["background"])
            ?: entryTokens?.darkBackgroundHex
            ?: pickDarkSurfaceFromSwatch(swatch)

        val darkSurface = normalizeHex(raw.tokens?.darkSurfaceHex)
            ?: normalizeHex(raw.surface)
            ?: normalizeHex(manifestColors["surface"])
            ?: entryTokens?.darkSurfaceHex

        val prefersGlass = (raw.tokens?.prefersLiquidGlass == true) ||
            (entryTokens?.prefersLiquidGlass == true) ||
            id.contains("glass", ignoreCase = true) ||
            name.contains("glass", ignoreCase = true) ||
            tags.any { it.contains("glass", ignoreCase = true) }

        val style = raw.tokens?.glassStyle
            ?: raw.glassStyle
            ?: entryTokens?.glassStyle
            ?: if (prefersGlass) "regular" else null

        val mergedTokens = ThemePluginTokens(
            accentHex = accentHex,
            lightAccentHex = normalizeHex(raw.tokens?.lightAccentHex) ?: entryTokens?.lightAccentHex ?: accentHex,
            darkBackgroundHex = darkBg,
            darkSurfaceHex = darkSurface,
            lightBackgroundHex = normalizeHex(raw.tokens?.lightBackgroundHex) ?: entryTokens?.lightBackgroundHex,
            lightSurfaceHex = normalizeHex(raw.tokens?.lightSurfaceHex) ?: entryTokens?.lightSurfaceHex,
            glassStyle = style,
            blurDp = raw.tokens?.blurDp ?: entryTokens?.blurDp,
            saturation = raw.tokens?.saturation ?: entryTokens?.saturation,
            tintAlpha = raw.tokens?.tintAlpha ?: entryTokens?.tintAlpha,
            tintHex = normalizeHex(raw.tokens?.tintHex) ?: entryTokens?.tintHex,
            prefersLiquidGlass = prefersGlass,
        )

        val normalizedVariants = variants.map { v ->
            val vAccent = normalizeHex(v.accentHex) ?: pickAccentFromSwatch(v.swatch)
            val vBg = normalizeHex(v.backgroundHex) ?: pickDarkSurfaceFromSwatch(v.swatch)
            v.copy(
                swatch = v.swatch.mapNotNull(::normalizeHex).ifEmpty { v.swatch },
                accentHex = vAccent,
                backgroundHex = vBg,
            )
        }

        return InstalledThemePlugin(
            id = id,
            name = name,
            version = raw.version.ifBlank { fallbackItem?.version ?: "1.0.0" },
            type = type,
            author = raw.author.name.ifBlank { fallbackItem?.author?.name.orEmpty() },
            description = raw.description.ifBlank { fallbackItem?.description.orEmpty() },
            tags = tags,
            swatch = swatch,
            variants = normalizedVariants,
            tokens = mergedTokens,
            sourceKind = sourceKind,
            updatedAt = raw.updatedAt.ifBlank { fallbackItem?.updatedAt.orEmpty() },
        )
    }

    fun parseSingleJsonFile(jsonText: String, sourceKind: String = InstalledThemePlugin.SOURCE_LOCAL): InstalledThemePlugin? {
        val root = runCatching { json.parseToJsonElement(jsonText).jsonObject }.getOrNull() ?: return null
        if (root.containsKey("name") || root.containsKey("id")) {
            return parseManifestAndEntry(jsonText, jsonText, sourceKind)
        }
        val tokens = parseJsonTokens(jsonText) ?: return null
        return InstalledThemePlugin(
            id = "custom-palette-${System.currentTimeMillis() % 100000}",
            name = "Imported Theme",
            description = "Imported JSON palette",
            swatch = listOfNotNull(tokens.darkBackgroundHex, tokens.darkSurfaceHex, tokens.accentHex),
            tokens = tokens,
            sourceKind = sourceKind,
        )
    }

    fun parseZipBundle(
        bytes: ByteArray,
        sourceKind: String = InstalledThemePlugin.SOURCE_LOCAL,
    ): InstalledThemePlugin? {
        if (bytes.isEmpty() || bytes.size > MAX_ARCHIVE_BYTES) return null
        val files = linkedMapOf<String, String>()
        var totalDecompressed = 0
        val aborted = runCatching {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                val scratchBuf = ByteArray(8192)
                while (true) {
                    val entry = zis.nextEntry ?: return@use false
                    val cleanName = entry.name.replace('\\', '/').trimStart('/')
                    val entryLimit = (MAX_ARCHIVE_BYTES - totalDecompressed).coerceAtMost(MAX_ENTRY_BYTES)
                    if (entry.isDirectory || cleanName.contains("..")) {
                        // Drain bounded bytes without triggering uncapped closeEntry decompression.
                        var skipped = 0
                        while (true) {
                            val r = zis.read(scratchBuf)
                            if (r <= 0) break
                            skipped += r
                            totalDecompressed += r
                            if (totalDecompressed > MAX_ARCHIVE_BYTES || skipped > MAX_ENTRY_BYTES) {
                                return@use true
                            }
                        }
                        continue
                    }
                    val lower = cleanName.lowercase(Locale.ROOT)
                    if (lower.endsWith("manifest.json") || lower.endsWith(".css") || lower.endsWith(".json")) {
                        val buf = readBoundedBytes(zis, entryLimit) ?: return@use true
                        totalDecompressed += buf.size
                        if (totalDecompressed > MAX_ARCHIVE_BYTES) return@use true
                        files[cleanName] = buf.toString(Charsets.UTF_8)
                    } else {
                        var skipped = 0
                        while (true) {
                            val r = zis.read(scratchBuf)
                            if (r <= 0) break
                            skipped += r
                            totalDecompressed += r
                            if (totalDecompressed > MAX_ARCHIVE_BYTES || skipped > MAX_ENTRY_BYTES) {
                                return@use true
                            }
                        }
                    }
                }
                false
            }
        }.getOrElse { return null }
        if (aborted) return null

        val manifestPair = files.entries.minByOrNull { (path, _) ->
            if (path.endsWith("manifest.json", ignoreCase = true)) path.count { it == '/' } else 999
        }?.takeIf { it.key.endsWith("manifest.json", ignoreCase = true) }

        if (manifestPair != null) {
            val raw = runCatching { json.decodeFromString<RawPluginManifest>(manifestPair.value) }.getOrNull()
            val manifestDir = manifestPair.key.substringBeforeLast('/', "")
            val entryTarget = raw?.entry?.trimStart('/')
            val entryText = when {
                !entryTarget.isNullOrBlank() -> {
                    val candidate = if (manifestDir.isNotEmpty()) "$manifestDir/$entryTarget" else entryTarget
                    files[candidate] ?: files[entryTarget]
                }
                else -> files.entries.firstOrNull { (k, _) ->
                    k.endsWith(".css", ignoreCase = true) && (manifestDir.isEmpty() || k.startsWith(manifestDir))
                }?.value
            }
            return parseManifestAndEntry(manifestPair.value, entryText, sourceKind)
        }

        val standaloneJson = files.entries.firstOrNull { it.key.endsWith(".json", ignoreCase = true) }
        if (standaloneJson != null) {
            return parseSingleJsonFile(standaloneJson.value, sourceKind)
        }
        return null
    }

    /** API 24-compatible bounded stream reader (avoids InputStream.readNBytes added in API 33). */
    internal fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    internal fun fromRegistryOnly(item: StoreRegistryPluginItem, sourceKind: String): InstalledThemePlugin {
        val swatch = item.swatch.mapNotNull(::normalizeHex)
        val prefersGlass = item.id.contains("glass", true) ||
            item.name.contains("glass", true) ||
            item.tags.any { it.contains("glass", true) }
        return InstalledThemePlugin(
            id = item.id,
            name = item.name,
            version = item.version,
            type = item.type,
            author = item.author.name.ifBlank { item.author.github },
            description = item.description,
            tags = item.tags,
            swatch = swatch,
            variants = item.variants,
            tokens = ThemePluginTokens(
                accentHex = pickAccentFromSwatch(swatch),
                darkBackgroundHex = pickDarkSurfaceFromSwatch(swatch),
                glassStyle = if (prefersGlass) "regular" else null,
                prefersLiquidGlass = prefersGlass,
            ),
            sourceKind = sourceKind,
            updatedAt = item.updatedAt,
        )
    }

    internal fun parseCssTokens(css: String): ThemePluginTokens {
        val vars = parseCssVariables(css)
        fun firstColorVar(vararg keys: String): String? {
            for (k in keys) {
                val direct = vars[k]?.let(::extractFirstColorHex)
                if (direct != null) return direct
            }
            // Fuzzy fallback on any variable containing keyword
            for (k in keys) {
                val hit = vars.entries.firstOrNull { it.key.contains(k.removePrefix("--")) }
                    ?.value?.let(::extractFirstColorHex)
                if (hit != null) return hit
            }
            return null
        }

        val accent = firstColorVar("--accent", "--lw-accent", "--primary", "--brand", "--color-accent", "--theme-accent")
        val bg = firstColorVar("--bg", "--background", "--lw-bg", "--surface-0", "--canvas")
        val surface = firstColorVar("--surface", "--surface-1", "--card-bg", "--lw-surface")
        val blur = vars.entries.firstOrNull { it.key.contains("blur") }
            ?.value?.let { numberPxRegex.find(it)?.groupValues?.get(1)?.toFloatOrNull() }
            ?.coerceIn(4f, 32f)
        val sat = vars.entries.firstOrNull { it.key.contains("sat") }
            ?.value?.let { numberPxRegex.find(it)?.groupValues?.get(1)?.toFloatOrNull() }
            ?.let { if (it > 10f) it / 100f else it }
            ?.coerceIn(1f, 2f)
        val prefersGlass = css.contains("backdrop-filter", ignoreCase = true) ||
            vars.keys.any { it.contains("glass") || it.contains("lg-") }

        return ThemePluginTokens(
            accentHex = accent,
            lightAccentHex = accent,
            darkBackgroundHex = bg,
            darkSurfaceHex = surface,
            blurDp = blur,
            saturation = sat,
            glassStyle = if (prefersGlass) "regular" else null,
            prefersLiquidGlass = prefersGlass,
        )
    }

    /**
     * Single-pass linear CSS custom property scanner so adversarial inputs like
     * long hyphen runs without ':' never trigger backtracking stalls.
     */
    internal fun parseCssVariables(css: String): Map<String, String> {
        val vars = linkedMapOf<String, String>()
        var i = 0
        val n = css.length
        while (i < n) {
            val dashStart = css.indexOf("--", i)
            if (dashStart < 0) break
            var cursor = dashStart + 2
            while (cursor < n && isCssVarNameChar(css[cursor])) {
                cursor++
            }
            val nameEnd = cursor
            if (nameEnd == dashStart + 2) {
                i = nameEnd
                continue
            }
            while (cursor < n && css[cursor].isWhitespace()) {
                cursor++
            }
            if (cursor >= n || css[cursor] != ':') {
                i = cursor
                continue
            }
            cursor++
            val valStart = cursor
            while (cursor < n && css[cursor] != ';' && css[cursor] != '{' && css[cursor] != '}') {
                cursor++
            }
            if (cursor < n && (css[cursor] == ';' || css[cursor] == '}')) {
                val rawVal = css.substring(valStart, cursor).trim()
                if (rawVal.isNotEmpty()) {
                    vars[css.substring(dashStart, nameEnd).lowercase(Locale.ROOT)] = rawVal
                }
                i = cursor + 1
            } else {
                i = cursor
            }
        }
        return vars
    }

    private fun isCssVarNameChar(c: Char): Boolean =
        c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_' || c == '-'

    internal fun parseJsonTokens(jsonText: String): ThemePluginTokens? {
        val obj = runCatching { json.parseToJsonElement(jsonText).jsonObject }.getOrNull() ?: return null
        val flat = linkedMapOf<String, JsonElement>()
        fun collect(prefix: String, node: JsonObject) {
            node.forEach { (k, v) ->
                val full = if (prefix.isEmpty()) k else "$prefix.$k"
                if (v is JsonObject) collect(full, v) else flat[full.lowercase(Locale.ROOT)] = v
            }
        }
        collect("", obj)

        fun pickHex(vararg names: String): String? {
            for (name in names) {
                val hit = flat.entries.firstOrNull { it.key == name || it.key.endsWith(".$name") }
                    ?.value?.let { (it as? JsonPrimitive)?.contentOrNull }
                    ?.let(::normalizeHex)
                if (hit != null) return hit
            }
            return null
        }

        fun pickFloat(vararg names: String): Float? {
            for (name in names) {
                val hit = flat.entries.firstOrNull { it.key == name || it.key.endsWith(".$name") }
                    ?.value?.let { (it as? JsonPrimitive)?.floatOrNull }
                if (hit != null) return hit
            }
            return null
        }

        val accent = pickHex("accent", "primary", "accentcolor", "seed")
        val bg = pickHex("background", "bg", "darkbackground")
        val surface = pickHex("surface", "surfacecontainer", "darksurface")
        val blur = pickFloat("blur", "blurdp")?.coerceIn(4f, 32f)
        val sat = pickFloat("saturation", "sat")?.coerceIn(1f, 2f)
        val tintAlpha = pickFloat("tintalpha")?.coerceIn(0.05f, 0.45f)
        val style = (flat["glassstyle"] as? JsonPrimitive)?.contentOrNull
            ?: (flat["style"] as? JsonPrimitive)?.contentOrNull

        return ThemePluginTokens(
            accentHex = accent,
            lightAccentHex = pickHex("lightaccent") ?: accent,
            darkBackgroundHex = bg,
            darkSurfaceHex = surface,
            lightBackgroundHex = pickHex("lightbackground"),
            lightSurfaceHex = pickHex("lightsurface"),
            glassStyle = style,
            blurDp = blur,
            saturation = sat,
            tintAlpha = tintAlpha,
            tintHex = pickHex("tint", "tinthex"),
            prefersLiquidGlass = blur != null || style != null || flat.keys.any { it.contains("glass") },
        )
    }

    internal fun extractFirstColorHex(raw: String): String? {
        hexColorRegex.find(raw)?.value?.let { hex ->
            return normalizeHex(hex)
        }
        rgbaColorRegex.find(raw)?.let { m ->
            val r = m.groupValues[1].toIntOrNull()?.coerceIn(0, 255) ?: return null
            val g = m.groupValues[2].toIntOrNull()?.coerceIn(0, 255) ?: return null
            val b = m.groupValues[3].toIntOrNull()?.coerceIn(0, 255) ?: return null
            return "#%02X%02X%02X".format(Locale.ROOT, r, g, b)
        }
        return null
    }

    internal fun normalizeHex(raw: String?): String? {
        val clean = raw?.trim()?.removePrefix("#") ?: return null
        val expanded = when (clean.length) {
            3 -> buildString { clean.forEach { append(it); append(it) } }
            6 -> clean
            8 -> clean.take(6) // RRGGBBAA -> RRGGBB for MD3 seed compatibility
            else -> return null
        }
        if (!expanded.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return "#${expanded.uppercase(Locale.ROOT)}"
    }

    private fun pickAccentFromSwatch(swatch: List<String>): String? {
        val normalized = swatch.mapNotNull(::normalizeHex)
        // Prefer the most saturated mid-bright swatch over dark backgrounds or pure white.
        return normalized.maxByOrNull { hex ->
            val rgb = hex.removePrefix("#").toInt(16)
            val r = ((rgb ushr 16) and 0xFF) / 255f
            val g = ((rgb ushr 8) and 0xFF) / 255f
            val b = (rgb and 0xFF) / 255f
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            val l = (max + min) / 2f
            val sat = if (max == min) 0f else (max - min) / (1f - kotlin.math.abs(2f * l - 1f))
            val nonExtreme = if (l in 0.18f..0.85f) 1f else 0.1f
            (sat * 100f * nonExtreme).roundToInt()
        }
    }

    private fun pickDarkSurfaceFromSwatch(swatch: List<String>): String? =
        swatch.mapNotNull(::normalizeHex).minByOrNull { hex ->
            val rgb = hex.removePrefix("#").toInt(16)
            val r = (rgb ushr 16) and 0xFF
            val g = (rgb ushr 8) and 0xFF
            val b = rgb and 0xFF
            r * 299 + g * 587 + b * 114
        }
}
