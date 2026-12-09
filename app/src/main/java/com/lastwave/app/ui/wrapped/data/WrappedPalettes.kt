package com.lastwave.app.ui.wrapped.data

import androidx.compose.ui.graphics.Color

object WrappedColors {
    // Shared palette tokens from stitch.css
    val ArcticMidnight = Color(0xFF07142B)
    val ArcticCyan = Color(0xFF67E8F9)

    val SilkTeal = Color(0xFF052E35)
    val SilkEmerald = Color(0xFF147E70)
    val SilkJade = Color(0xFF7ACDB1)
    val SilkCeladon = Color(0xFFB5DF8E)
    val SilkIvory = Color(0xFFF0FFDF)

    val AfterHoursBase = Color(0xFF090E19)
    val AfterHoursRose = Color(0xFFF29B58)
    val AfterHoursWarm = Color(0xFFFFF1DB)

    val UltramarineDeep = Color(0xFF0B1033)
    val UltramarinePeriwinkle = Color(0xFF818CF8)
    val UltramarineIce = Color(0xFFE0E7FF)

    val IridescentGraphite = Color(0xFF18181B)
    val IridescentSilver = Color(0xFF94A3B8)
    val IridescentPlatinum = Color(0xFFF1F5F9)
    val SupernovaChampagne = Color(0xFFFDE68A)

    val OceanicJadeBase = Color(0xFF041826)
    val OceanicJadeAccent = Color(0xFFA8DFCD)
    val PaperIvory = Color(0xFFF5F1E7)

    val LunarObsidian = Color(0xFF090C18)
    val LunarSilver = Color(0xFFCBD5E1)
    val GoldenChampagne = Color(0xFFFEF3C7)
    val GoldenAmber = Color(0xFF78350F)
    val GoldenGold = Color(0xFFD97706)

    val DarkSurfaceLowest = Color(0xFF0A0E18)
    val DarkSurfaceContainer = Color(0xFF1C1F2A)

    val VerdictCharcoal = Color(0xFF090D14)
    val VerdictSlate = Color(0xFF203442)
    val VerdictCrimson = Color(0xFF702B32)
    val VerdictChampagne = Color(0xFFD8B47A)
    val VerdictIvory = Color(0xFFF5EEE3)
}

object WrappedPalettes {
    val slides: List<SlidePalette> = listOf(
        SlidePalette(
            id = "oceanic-midnight",
            name = "01 Oceanic Midnight",
            base = Color(0xFF080F1C),
            stops = Triple(Color(0xFF101C2C), Color(0xFF142C40), Color(0xFF467D91)),
            accent = WrappedColors.ArcticCyan,
            accentMuted = Color(0x47467D91),
            fg = WrappedColors.IridescentPlatinum,
            fgMuted = Color(0xB8F1F5F9),
            rule = Color(0x33F1F5F9),
            origins = listOf(0.18f to 0.20f, 0.78f to 0.44f, 0.32f to 0.82f),
            grainAlpha = 0.045f,
            cycleSeconds = 21f,
        ),
        SlidePalette(
            id = "emerald-silk",
            name = "02 Emerald Silk",
            base = WrappedColors.SilkTeal,
            stops = Triple(WrappedColors.SilkEmerald, Color(0xFF047857), WrappedColors.SilkJade),
            accent = WrappedColors.SilkCeladon,
            accentMuted = Color(0x3DB5DF8E),
            fg = WrappedColors.SilkIvory,
            fgMuted = Color(0xEB7ACDB1),
            rule = Color(0x597ACDB1),
            origins = listOf(0.18f to 0.48f, 0.82f to 0.16f, 0.78f to 0.86f),
            grainAlpha = 0.042f,
            cycleSeconds = 22f,
        ),
        SlidePalette(
            id = "supernova-crimson",
            name = "03 After Hours Crimson",
            base = WrappedColors.AfterHoursBase,
            stops = Triple(Color(0xFF8C252B), Color(0xFF251323), Color(0xFFDC6540)),
            accent = WrappedColors.AfterHoursRose,
            accentMuted = Color(0x38F29B58),
            fg = WrappedColors.AfterHoursWarm,
            fgMuted = WrappedColors.IridescentSilver,
            rule = Color(0x33FFF1DB),
            origins = listOf(0.50f to 0.16f, 0.20f to 0.42f, 0.75f to 0.80f),
            grainAlpha = 0.040f,
            cycleSeconds = 22f,
        ),
        SlidePalette(
            id = "ultramarine-cascade",
            name = "04 Ultramarine Cascade",
            base = WrappedColors.UltramarineDeep,
            stops = Triple(Color(0xFF1D4ED8), Color(0xFF312E81), WrappedColors.UltramarinePeriwinkle),
            accent = WrappedColors.UltramarinePeriwinkle,
            accentMuted = Color(0x38818CF8),
            fg = WrappedColors.UltramarineIce,
            fgMuted = Color(0xB8E0E7FF),
            rule = Color(0x4D818CF8),
            origins = listOf(0.82f to 0.14f, 0.14f to 0.52f, 0.65f to 0.86f),
            grainAlpha = 0.040f,
            cycleSeconds = 22f,
        ),
        SlidePalette(
            id = "editorial-cover",
            name = "05 Cover Story",
            base = WrappedColors.IridescentGraphite,
            stops = Triple(Color(0xFF3F1D24), Color(0xFF1E293B), WrappedColors.SupernovaChampagne),
            accent = WrappedColors.SupernovaChampagne,
            accentMuted = Color(0x38FDE68A),
            fg = WrappedColors.IridescentPlatinum,
            fgMuted = WrappedColors.IridescentSilver,
            rule = Color(0x40F1F5F9),
            origins = listOf(0.20f to 0.42f, 0.82f to 0.34f, 0.50f to 0.88f),
            grainAlpha = 0.035f,
            cycleSeconds = 22f,
        ),
        SlidePalette(
            id = "oceanic-jade",
            name = "06 Oceanic Jade",
            base = WrappedColors.OceanicJadeBase,
            stops = Triple(Color(0xFF09323E), Color(0xFF174E50), Color(0xFF467B79)),
            accent = WrappedColors.OceanicJadeAccent,
            accentMuted = Color(0x339BC9BB),
            fg = WrappedColors.PaperIvory,
            fgMuted = WrappedColors.OceanicJadeAccent,
            rule = Color(0x47A8DFCD),
            origins = listOf(0.18f to 0.22f, 0.86f to 0.68f, 0.32f to 0.88f),
            grainAlpha = 0.042f,
            cycleSeconds = 22f,
        ),
        SlidePalette(
            id = "temporal-orbit",
            name = "07 Temporal Orbit",
            base = WrappedColors.LunarObsidian,
            stops = Triple(WrappedColors.GoldenAmber, WrappedColors.GoldenGold, WrappedColors.GoldenChampagne),
            accent = WrappedColors.GoldenChampagne,
            accentMuted = Color(0x38FEF3C7),
            fg = WrappedColors.IridescentPlatinum,
            fgMuted = Color(0xC7FEF3C7),
            rule = Color(0x40FEF3C7),
            origins = listOf(0.50f to 0.34f, 0.24f to 0.58f, 0.76f to 0.72f),
            grainAlpha = 0.042f,
            cycleSeconds = 22f,
        ),
        SlidePalette(
            id = "lunar-obsidian",
            name = "08 Night Rider Galaxy",
            base = WrappedColors.LunarObsidian,
            stops = Triple(Color(0xFF1E1B4B), Color(0xFF475569), WrappedColors.LunarSilver),
            accent = WrappedColors.LunarSilver,
            accentMuted = Color(0x33CBD5E1),
            fg = WrappedColors.IridescentPlatinum,
            fgMuted = Color(0xD9CBD5E1),
            rule = Color(0x40CBD5E1),
            origins = listOf(0.48f to 0.34f, 0.20f to 0.72f, 0.80f to 0.68f),
            grainAlpha = 0.038f,
            cycleSeconds = 22f,
        ),
        SlidePalette(
            id = "glass-archive",
            name = "09 Glass Archive",
            base = WrappedColors.DarkSurfaceLowest,
            stops = Triple(Color(0xFF5E0B15), Color(0xFFF97316), WrappedColors.SupernovaChampagne),
            accent = WrappedColors.SupernovaChampagne,
            accentMuted = Color(0x33FDE68A),
            fg = WrappedColors.IridescentPlatinum,
            fgMuted = Color(0xCCF1F5F9),
            rule = Color(0x33F1F5F9),
            origins = listOf(0.20f to 0.70f, 0.82f to 0.24f, 0.50f to 0.50f),
            grainAlpha = 0.040f,
            cycleSeconds = 22f,
        ),
        SlidePalette(
            id = "verdict-poster",
            name = "10 Theatrical Poster",
            base = WrappedColors.VerdictCharcoal,
            stops = Triple(WrappedColors.VerdictCrimson, WrappedColors.VerdictSlate, WrappedColors.VerdictChampagne),
            accent = WrappedColors.VerdictChampagne,
            accentMuted = Color(0x38D8B47A),
            fg = WrappedColors.VerdictIvory,
            fgMuted = Color(0xD9F5EEE3),
            rule = Color(0x40D8B47A),
            origins = listOf(0.25f to 0.28f, 0.85f to 0.45f, 0.50f to 0.62f),
            grainAlpha = 0.040f,
            cycleSeconds = 22f,
        ),
    )

    private val sunBringer08Palette = SlidePalette(
        id = "solar-flare",
        name = "08 Sun Bringer Dawn",
        base = WrappedColors.LunarObsidian,
        stops = Triple(WrappedColors.GoldenAmber, WrappedColors.GoldenGold, WrappedColors.SupernovaChampagne),
        accent = WrappedColors.SupernovaChampagne,
        accentMuted = Color(0x3DFDE68A),
        fg = WrappedColors.GoldenChampagne,
        fgMuted = Color(0xDCFDE68A),
        rule = Color(0x47FDE68A),
        origins = listOf(0.50f to 0.38f, 0.22f to 0.70f, 0.78f to 0.66f),
        grainAlpha = 0.038f,
        cycleSeconds = 22f,
    )

    private val sunBringer09Palette = SlidePalette(
        id = "glass-archive-solar",
        name = "09 Glass Archive Dawn",
        base = WrappedColors.DarkSurfaceLowest,
        stops = Triple(WrappedColors.GoldenAmber, Color(0xFFF97316), WrappedColors.GoldenChampagne),
        accent = WrappedColors.GoldenChampagne,
        accentMuted = Color(0x3DFEF3C7),
        fg = WrappedColors.IridescentPlatinum,
        fgMuted = Color(0xDCFDE68A),
        rule = Color(0x3DFDE68A),
        origins = listOf(0.20f to 0.70f, 0.82f to 0.24f, 0.50f to 0.50f),
        grainAlpha = 0.040f,
        cycleSeconds = 22f,
    )

    /** One vivid hue per slide; brown-prone oranges are avoided on purpose. */
    private val slideHues = listOf(262f, 158f, 342f, 222f, 8f, 186f, 288f, 240f, 172f, 322f)
    private const val SUN_HUE = 48f

    fun forSlide(index: Int, archetype: ArchetypeId): SlidePalette {
        val i = index.coerceIn(0, slides.lastIndex)
        if (archetype == ArchetypeId.SUN_BRINGER) {
            if (index == 7) return sunBringer08Palette.tonal(SUN_HUE)
            if (index == 8) return sunBringer09Palette.tonal(SUN_HUE)
        }
        return slides[i].tonal(slideHues[i])
    }
}

private fun hsl(hue: Float, saturation: Float, lightness: Float): Color =
    Color(androidx.core.graphics.ColorUtils.HSLToColor(floatArrayOf(((hue % 360f) + 360f) % 360f, saturation, lightness)))

/**
 * Rebuilds a palette as one vivid tonal family around [hue]: a deep tinted base, three saturated
 * mesh tones on analogous hues, a light accent for containers and type. Orange hues, which turn
 * brown when darkened, are pulled towards coral red.
 */
fun SlidePalette.tonal(hue: Float): SlidePalette {
    val h = ((hue % 360f) + 360f) % 360f
    val safe = if (h in 16f..44f) 8f else h
    val accent = hsl(safe, 0.95f, 0.80f)
    val fg = hsl(safe, 0.40f, 0.97f)
    return copy(
        base = hsl(safe, 0.60f, 0.075f),
        stops = Triple(hsl(safe, 0.82f, 0.42f), hsl(safe + 38f, 0.78f, 0.34f), hsl(safe - 34f, 0.72f, 0.27f)),
        accent = accent,
        accentMuted = accent.copy(alpha = 0.28f),
        fg = fg,
        fgMuted = hsl(safe, 0.30f, 0.82f),
        rule = fg.copy(alpha = 0.2f),
    )
}
