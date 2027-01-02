package com.lastwave.app.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.json.JSONArray
import javax.inject.Inject
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.lastwave.app.playback.automix.api.autoMixDataStore

class SettingsTransfer @Inject constructor(
    private val store: DataStore<Preferences>,
    @ApplicationContext context: Context,
) {
    private val autoMix = context.autoMixDataStore
    private fun isAutoMix(key: String) = key.startsWith("automix_") || key == "harmonic_flow_enabled"
    suspend fun export(): String {
        val values = JSONObject()
        (store.data.first().asMap() + autoMix.data.first().asMap()).forEach { (key, value) ->
            if (key.name in types) values.put(key.name, if (value is Set<*>) JSONArray(value.toList()) else value)
        }
        return JSONObject().put("format", "cplw").put("version", 1).put("settings", values).toString(2)
    }

    fun validate(text: String): JSONObject {
        val root = JSONObject(text)
        require(root.get("format") == "cplw" && root.get("version") == 1) { "Unsupported settings file" }
        val values = root.getJSONObject("settings")
        require(values.length() == 0 || values.keys().asSequence().any { it in types }) { "No supported preferences" }
        values.keys().forEach { key ->
            if (key in types) decode(key, values.get(key))
        }
        return values
    }

    suspend fun apply(text: String) {
        val values = validate(text)
        listOf(store, autoMix).forEach { destination ->
        destination.edit { prefs ->
            // Missing entries represent defaults in the sender's setup.
            prefs.asMap().keys.filter { it.name in types && isAutoMix(it.name) == (destination === autoMix) }
                .forEach { prefs.remove(it) }
            values.keys().forEach { key ->
                if (key in types && isAutoMix(key) == (destination === autoMix)) {
                    val value = decode(key, values.get(key))
                    @Suppress("UNCHECKED_CAST")
                    prefs[stringPreferencesKey(key) as Preferences.Key<Any>] = value
                }
            }
            if (destination === store) prefs.migrateRetiredFont()
        }
        }
    }

    private fun decode(key: String, value: Any): Any = when (types.getValue(key)) {
        "boolean" -> { require(value is Boolean); value }
        "string" -> { require(value is String); value }
        "stringSet" -> {
            require(value is JSONArray)
            (0 until value.length()).map { index ->
                val item = value.get(index)
                require(item is String)
                item
            }.toSet()
        }
        else -> {
            require(value is Number)
            when (types.getValue(key)) {
                "int" -> value.toInt().also { require(value.toDouble() == it.toDouble()) }
                "long" -> value.toLong().also { require(value.toDouble() == it.toDouble()) }
                "float" -> value.toFloat().also { require(it.isFinite()) }
                else -> value.toDouble().also { require(it.isFinite()) }
            }
        }
    }

    // Leave device-local likes, watch playlist IDs, personal names and sessions
    // out of both export and the reset-to-default step during import.
    private val types = mapOf(
        "automix_duration_mode" to "string",
        "automix_enabled" to "boolean",
        "automix_spectral_sweeps" to "boolean",
        "automix_target_seconds" to "int",
        "automix_thermal_profile" to "string",
        "harmonic_flow_enabled" to "boolean",
        "lw_accent" to "string",
        "lw_accentLight" to "string",
        "lw_accentMode" to "string",
        "lw_addon_enabled" to "boolean",
        "lw_addon_name" to "string",
        "lw_addon_race" to "boolean",
        "lw_always_romanize_lyrics" to "boolean",
        "lw_amoled" to "boolean",
        "lw_app_font" to "string",
        "lw_app_icon" to "string",
        "lw_app_language" to "string",
        "lw_app_volume" to "float",
        "lw_app_volume_cast_fix_done" to "boolean",
        "lw_auto_save_liked_on_play" to "boolean",
        "lw_auto_save_liked_quality" to "int",
        "lw_auto_upgrade_hi_res" to "boolean",
        "lw_autoplay_similar_enabled" to "boolean",
        "lw_bit_perfect_enabled" to "boolean",
        "lw_button_now_playing_enabled" to "boolean",
        "lw_canvas_enabled" to "boolean",
        "lw_canvas_full_bleed" to "boolean",
        "lw_canvas_gradient_blur_enabled" to "boolean",
        "lw_canvas_over_cellular" to "boolean",
        "lw_cellular_streaming_quality" to "int",
        "lw_clarity_atmos_bypass" to "boolean",
        "lw_clarity_preset" to "int",
        "lw_collapsing_nav_bar" to "boolean",
        "lw_contribute_lyrics" to "boolean",
        "lw_crossfade_enabled" to "boolean",
        "lw_crossfade_seconds" to "int",
        "lw_download_album_sort" to "string",
        "lw_download_artist_sort" to "string",
        "lw_download_lyrics" to "boolean",
        "lw_download_quality" to "int",
        "lw_download_song_sort" to "string",
        "lw_download_structure" to "string",
        "lw_dsd_output_mode" to "string",
        "lw_dynamic_now_playing" to "boolean",
        "lw_eq_enabled" to "boolean",
        "lw_eq_gains" to "string",
        "lw_eq_preset" to "string",
        "lw_eq_user_presets" to "string",
        "lw_estimated_word_by_word_lyrics" to "boolean",
        "lw_fluid_beat_sync_enabled" to "boolean",
        "lw_has_dismissed_join_support_prompt" to "boolean",
        "lw_hi_res_start" to "string",
        "lw_hidden_home_sections" to "stringSet",
        "lw_hideNavTabs" to "boolean",
        "lw_home_sections_defaults_v2_applied" to "boolean",
        "lw_home_sections_order" to "string",
        "lw_performance_mode" to "boolean",
        "lw_ios_theme" to "boolean",
        "lw_jam_room_mode" to "string",
        "lw_jiosaavn_enabled" to "boolean",
        "lw_keep_lyrics_screen_awake" to "boolean",
        "lw_lastwave_theme" to "boolean",
        "lw_liquidGlass" to "boolean",
        "lw_liquidTabsNavBar" to "boolean",
        "lw_lossless_quality" to "int",
        "lw_lyrics_buttons_auto_hide_seconds" to "int",
        "lw_lyrics_centered" to "boolean",
        "lw_lyrics_font_scale" to "float",
        "lw_lyrics_offset_ms" to "long",
        "lw_lyrics_provider" to "string",
        "lw_lyrics_rotating_background_enabled" to "boolean",
        "lw_lyrics_style" to "string",
        "lw_md3NavBar" to "boolean",
        "lw_mini_player_timeline_enabled" to "boolean",
        "lw_music_enhancer" to "boolean",
        "lw_music_haptics_battery_saver" to "boolean",
        "lw_music_haptics_enabled" to "boolean",
        "lw_music_haptics_engine_mode" to "string",
        "lw_music_haptics_intensity" to "string",
        "lw_music_haptics_mode" to "string",
        "lw_music_video_enabled" to "boolean",
        "lw_music_video_full_bleed" to "boolean",
        "lw_now_playing_bg_style" to "string",
        "lw_now_playing_design" to "string",
        "lw_now_playing_media_glass_enabled" to "boolean",
        "lw_now_playing_mini_lyrics_enabled" to "boolean",
        "lw_now_playing_monet_color" to "string",
        "lw_now_playing_monet_mode" to "string",
        "lw_pause_on_zero_volume" to "boolean",
        "lw_pinned_home_sections" to "stringSet",
        "lw_playlist_sort_mode" to "string",
        "lw_podcasts_enabled" to "boolean",
        "lw_predictiveBackBlur" to "boolean",
        "lw_predictiveBackGestures" to "boolean",
        "lw_prefer_lossless_streaming" to "boolean",
        "lw_prefer_provider_modules" to "boolean",
        "lw_primary_artist_only" to "boolean",
        "lw_recommendation_source" to "string",
        "lw_reverb_amount" to "float",
        "lw_reverb_enabled" to "boolean",
        "lw_reverb_type" to "string",
        "lw_rotating_background_enabled" to "boolean",
        "lw_saved_accent_presets" to "string",
        "lw_seekbar_style" to "string",
        "lw_show_auto_eq_in_volume_panel" to "boolean",
        "lw_show_best_part_button" to "boolean",
        "lw_show_song_video_switch" to "boolean",
        "lw_spatialisation" to "boolean",
        "lw_spotify_playlists_sync_enabled" to "boolean",
        "lw_stats_provider" to "string",
        "lw_stop_playback_on_task_removed" to "boolean",
        "lw_storage_cache_last_clear_at" to "long",
        "lw_storage_cache_last_clear_freed_bytes" to "long",
        "lw_storage_cache_limit_mb" to "int",
        "lw_suppress_youtube_login_prompt" to "boolean",
        "lw_system_effects_mode" to "boolean",
        "lw_themeMode" to "string",
        "lw_translation_language" to "string",
        "lw_ui_haptics" to "boolean",
        "lw_useLegacyColors" to "boolean",
        "lw_use_bold_font" to "boolean",
        "lw_use_custom_font" to "boolean",
        "lw_use_legacy_track_menu" to "boolean",
        "lw_use_menu_blur" to "boolean",
        "lw_wavy_seekbar_enabled" to "boolean",
        "lw_wifi_streaming_quality" to "int",
        "lw_word_by_word_lyrics" to "boolean",
        "lw_yt_music_hidden_sections" to "stringSet",
        "lw_yt_music_sections_order" to "string",
        "persistent_shuffle" to "boolean",
    )
}
