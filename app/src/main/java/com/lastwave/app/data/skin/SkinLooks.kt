package com.lastwave.app.data.skin

import com.lastwave.app.data.local.AppFont
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull

/**
 * The app's own look settings a skin may set while it is on (`looks` in skin.json). Only settings that
 * change how the app looks: nothing about accounts, network, downloads, playback, audio or privacy.
 *
 * A setting is written as one or more raw app-settings entries, each value tagged with its type:
 * `b:` boolean, `s:` string, `f:` float, the way [SkinLookSync] stores and compares them.
 */
object SkinLooks {

    /** [clean] turns what the skin wrote into the one value it stands for, or null; [writes] says what to store. */
    class Look(val id: String, val clean: (JsonPrimitive) -> String?, val writes: (String) -> Map<String, String>)

    private fun choice(vararg ids: String, alias: Map<String, String> = emptyMap()): (JsonPrimitive) -> String? = { raw ->
        raw.takeIf { it.isString }?.content?.lowercase()?.let { alias[it] ?: it }?.takeIf { it in ids }
    }

    private val bool: (JsonPrimitive) -> String? = { raw -> raw.booleanOrNull?.toString() }

    private fun range(min: Float, max: Float): (JsonPrimitive) -> String? = { raw ->
        raw.floatOrNull?.takeIf { it.isFinite() }?.coerceIn(min, max)?.toString()
    }

    private val hex: (JsonPrimitive) -> String? = { raw ->
        SkinParser.color(raw.takeIf { it.isString }?.contentOrNull)?.let { "#%06X".format(it.argb and 0xFFFFFF) }
    }

    private fun switch(id: String, key: String) = Look(id, bool) { mapOf(key to "b:$it") }

    /** In the order they are written: a later one wins a key two of them share (colorMode over accent). */
    val all: List<Look> = listOf(
        Look("themeMode", choice("system", "light", "dark")) { mapOf("lw_themeMode" to "s:$it") },
        Look("accent", hex) {
            mapOf("lw_accent" to "s:$it", "lw_accentLight" to "s:$it", "lw_accentMode" to "s:manual", "lw_lastwave_theme" to "b:false")
        },
        Look("colorMode", choice("manual", "dynamic", "monochrome")) { mode ->
            mapOf("lw_accentMode" to "s:$mode") + (if (mode == "manual") emptyMap() else mapOf("lw_lastwave_theme" to "b:false"))
        },
        switch("nowPlayingColors", "lw_dynamic_now_playing"),
        switch("pureBlack", "lw_amoled"),
        switch("glass", "lw_liquidGlass"),
        switch("floatingNavBar", "lw_md3NavBar"),
        switch("collapsingNavBar", "lw_collapsing_nav_bar"),
        // The font's own id is what the app reads; the older switch only stands in while there is none.
        Look("appFont", bool) {
            mapOf("lw_use_custom_font" to "b:$it", "lw_app_font" to "s:${(if (it == "true") AppFont.GOOGLE_SANS_FLEX else AppFont.SYSTEM).id}")
        },
        switch("boldFont", "lw_use_bold_font"),
        switch("menuBlur", "lw_use_menu_blur"),
        switch("classicTrackMenu", "lw_use_legacy_track_menu"),
        Look("playerStyle", choice("classic", "orbit", "mosaic", "focus", "gallery")) { mapOf("lw_now_playing_design" to "s:$it") },
        Look("playerBackground", choice("fluid", "static_blur", "monet_dynamic", "solid", "monet_colors")) {
            mapOf("lw_now_playing_bg_style" to "s:$it", "lw_rotating_background_enabled" to "b:${it == "fluid"}")
        },
        Look("playerColors", choice("artwork", "wallpaper", "custom")) { mapOf("lw_now_playing_monet_mode" to "s:$it") },
        Look("playerColor", hex) { mapOf("lw_now_playing_monet_color" to "s:$it", "lw_now_playing_monet_mode" to "s:custom") },
        switch("playerGlass", "lw_now_playing_media_glass_enabled"),
        switch("backgroundBeat", "lw_fluid_beat_sync_enabled"),
        Look("seekbar", choice("default", "wavy", "waveform")) {
            mapOf("lw_seekbar_style" to "s:$it", "lw_wavy_seekbar_enabled" to "b:${it == "wavy"}")
        },
        Look("lyricsStyle", choice("default", "old", "flow", "halo", alias = mapOf("wave" to "default"))) { mapOf("lw_lyrics_style" to "s:$it") },
        Look("lyricsSize", range(0.7f, 1.5f)) { mapOf("lw_lyrics_font_scale" to "f:$it") },
        switch("lyricsCentered", "lw_lyrics_centered"),
        switch("lyricsMovingBackground", "lw_lyrics_rotating_background_enabled"),
        switch("playerMiniLyrics", "lw_now_playing_mini_lyrics_enabled"),
        Look("miniPlayer", choice("bar", "button")) { mapOf("lw_button_now_playing_enabled" to "b:${it == "button"}") },
        switch("miniTimeline", "lw_mini_player_timeline_enabled"),
        switch("canvasBlur", "lw_canvas_gradient_blur_enabled"),
        switch("canvasFullBleed", "lw_canvas_full_bleed"),
        switch("videoFullBleed", "lw_music_video_full_bleed"),
    )

    /** What only LastWave's own player heeds. */
    val PlayerLooks = setOf(
        "playerStyle", "playerBackground", "playerColors", "playerColor", "playerGlass", "backgroundBeat", "seekbar",
        "playerMiniLyrics", "canvasBlur", "canvasFullBleed", "videoFullBleed",
    )

    /** The part of the app a look belongs to. */
    fun part(id: String): SkinPart = when {
        id in PlayerLooks -> SkinPart.PLAYER
        id.startsWith("lyrics") -> SkinPart.LYRICS
        else -> SkinPart.INTERFACE
    }

    private val byId = all.associateBy { it.id.lowercase() }

    /** What `looks` sets, by look id; unknown names and bad values are left out. */
    fun parse(o: JsonObject?): Map<String, String> {
        o ?: return emptyMap()
        return o.entries.take(64).mapNotNull { (key, value) ->
            val look = byId[key.lowercase()] ?: return@mapNotNull null
            (value as? JsonPrimitive)?.let(look.clean)?.let { look.id to it }
        }.toMap()
    }

    /** The raw app-settings entries [looks] stand for. */
    fun writes(looks: Map<String, String>): Map<String, String> =
        all.filter { it.id in looks }.fold(emptyMap()) { acc, look -> acc + look.writes(looks.getValue(look.id)) }
}
