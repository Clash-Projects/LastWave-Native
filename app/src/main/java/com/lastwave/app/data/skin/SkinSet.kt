package com.lastwave.app.data.skin

/** The parts of the app that can each wear a skin of their own. */
enum class SkinPart {
    /** Colours, font and corners of the app, its bars, menus and pages, the mini player, the start of the app. */
    INTERFACE,

    /** The full player and the queue. */
    PLAYER,
    LYRICS,
}

/** What the skin itself brings for each part; for any other the part keeps LastWave's page in the skin's colours. */
val Skin.parts: Set<SkinPart>
    get() = buildSet {
        val look = theme.copy(lyrics = null, lyricsLook = null, queue = null, queueLook = null)
        if (look != SkinTheme() || mini != null || pages.isNotEmpty() || startup != null || chrome != SkinChrome()) add(SkinPart.INTERFACE)
        if (player != null || theme.queue != null || theme.queueLook != null) add(SkinPart.PLAYER)
        if (theme.lyrics != null || theme.lyricsLook != null) add(SkinPart.LYRICS)
    }

/** The skin each part of the app wears; null is LastWave's own look. */
data class SkinSet(val ui: Skin? = null, val player: Skin? = null, val lyrics: Skin? = null) {

    operator fun get(part: SkinPart): Skin? = when (part) {
        SkinPart.INTERFACE -> ui
        SkinPart.PLAYER -> player
        SkinPart.LYRICS -> lyrics
    }

    /** Each part wearing what [change] gives for the skin it wears now. */
    fun map(change: (SkinPart, Skin?) -> Skin?) =
        SkinSet(change(SkinPart.INTERFACE, ui), change(SkinPart.PLAYER, player), change(SkinPart.LYRICS, lyrics))

    fun partsOf(id: String): Set<SkinPart> = SkinPart.entries.filterTo(mutableSetOf()) { this[it]?.id == id }

    val isEmpty: Boolean get() = ui == null && player == null && lyrics == null

    /** The app settings the skins on set, each only through the part it belongs to. */
    val looks: Map<String, String>
        get() = SkinPart.entries.fold(emptyMap()) { acc, part -> acc + this[part]?.looks.orEmpty().filterKeys { SkinLooks.part(it) == part } }
}
