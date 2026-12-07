package com.lastwave.app.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.SwitchAccount
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.SpeakerPhone
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Categorization of different setting entry interaction types.
 */
enum class EntryType {
    ACTION,
    TOGGLE,
    SLIDER,
    THEME_SELECTOR,
    ACCENT_PICKER,
    CUSTOM,
}

/**
 * A searchable settings entry indexed for fuzzy search.
 *
 * @property id Unique stable identifier for this setting (e.g. "audio.streaming_quality")
 * @property title Primary human-readable title of the setting
 * @property subtitle Descriptive explanation or default state of the setting
 * @property keywords List of curated keywords, synonyms, and technical terms to match against
 * @property icon The icon vector representing this setting
 * @property iconContainer Composable color provider for the icon background
 * @property iconTint Composable color provider for the icon foreground
 * @property parentTab The [SettingsTab] where this setting is located
 * @property section The section header within the parent tab (e.g. "Output & Loudness")
 * @property type The interaction type of the setting
 */
data class SettingsEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val keywords: List<String>,
    val icon: ImageVector,
    val iconContainer: @Composable () -> Color,
    val iconTint: @Composable () -> Color,
    val parentTab: SettingsTab,
    val section: String,
    val sectionLabel: String = section,
    val type: EntryType = EntryType.ACTION,
)

/**
 * Static registry of all searchable settings entries across all tabs.
 */
object SettingsSearchIndex {

    fun allEntries(context: android.content.Context): List<SettingsEntry> {
        return buildList {
            add(
                SettingsEntry(
                    id = "services.connectors",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_connectors),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_connectors_sub),
                    keywords = listOf("connectors", "accounts", "services", "youtube", "spotify", "scrobblers", "lastfm", "listenbrainz", "librefm"),
                    icon = Icons.Rounded.CloudSync,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.CONNECTORS,
                    section = "Services & Add-ons",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_services_and_add_ons),
                )
            )
            // ==========================================
            // TAB: AUDIO & PLAYBACK
            // ==========================================
            add(
                SettingsEntry(
                    id = "audio.wifi_streaming_quality",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_wifi_streaming_quality_title),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_choose_audio_quality_while_connected_to_wi_fi),
                    keywords = listOf(
                        "quality", "bitrate", "flac", "lossless", "hires", "hi-res", "dolby", "atmos",
                        "mp3", "aac", "opus", "streaming", "audio quality", "sound quality", "192khz",
                        "24-bit", "stream", "format", "wifi", "wireless"
                    ),
                    icon = Icons.Rounded.HighQuality,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_audio),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.cellular_streaming_quality",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_cellular_streaming_quality_title),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_choose_audio_quality_while_using_mobile_data),
                    keywords = listOf("quality", "bitrate", "streaming", "cellular", "mobile data", "data usage", "audio", "auto", "adaptive"),
                    icon = Icons.Rounded.HighQuality,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_audio),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.download_quality",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_download_quality),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_offline_download_format_and_bitrate_lossless_flac_or_youtube_stream),
                    keywords = listOf(
                        "download", "offline", "storage", "bitrate", "flac", "lossless", "cache",
                        "download quality", "save songs", "music downloads"
                    ),
                    icon = Icons.Rounded.CloudDownload,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_audio),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.auto_upgrade_hi_res",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_playback_start),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_fast_start_best_quality_first_or_never_upgrade),
                    keywords = listOf(
                        "auto upgrade", "hi-res", "hires", "lossless", "flac", "opus",
                        "upgrade", "streaming", "quality", "background upgrade", "start", "direct", "best quality"
                    ),
                    icon = Icons.Rounded.HighQuality,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_audio),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.bit_perfect",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_bit_perfect_mode),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_bypass_android_mixer_and_dsp_stream_bit_exact_audio_to_usb_dac),
                    keywords = listOf(
                        "bit-perfect", "bitperfect", "direct output", "bypass mixer", "dac", "usb dac",
                        "audiophile", "lossless", "exclusive", "sample rate match", "native playback",
                        "dsp bypass", "hi-res direct"
                    ),
                    icon = Icons.Rounded.Tune,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Output & Loudness",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_output_and_loudness),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.automix",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_automix),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_beat_matched_key_locked_seamless_dual_deck_mixing),
                    keywords = listOf(
                        "autodj", "automix", "camelot", "beat match", "dj blend",
                        "transition", "crossfade", "phrase loop"
                    ),
                    icon = Icons.Rounded.Bolt,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_audio),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.crossfade",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_crossfade),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_blend_the_end_of_a_track_smoothly_into_the_next_one),
                    keywords = listOf(
                        "crossfade", "fade", "transition", "overlap", "gapless", "mix tracks",
                        "smooth playback", "dj fade"
                    ),
                    icon = Icons.Rounded.GraphicEq,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_audio),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.crossfade_duration",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_crossfade_duration),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_adjust_crossfade_duration_slider_in_seconds_between_songs),
                    keywords = listOf(
                        "crossfade seconds", "crossfade duration", "fade length", "crossfade time",
                        "slider", "seconds", "transition time"
                    ),
                    icon = Icons.Rounded.Timer,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_audio),
                    type = EntryType.SLIDER,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.keep_lyrics_screen_awake",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_keep_lyrics_screen_awake),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_keep_lyrics_screen_awake_desc),
                    keywords = listOf(
                        "keep screen awake", "keep screen on", "lyrics sleep", "screen timeout",
                        "display awake", "lyrics screen"
                    ),
                    icon = Icons.Rounded.Lyrics,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Behavior & Display",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_behavior_and_display),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.stop_on_recents",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_stop_on_recents),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_stop_music_when_lastwave_is_removed_from_recents),
                    keywords = listOf(
                        "recents", "swipe", "swipe away", "stop playback", "background playback",
                        "continue playing", "task removed", "kill app", "close app"
                    ),
                    icon = Icons.Rounded.StopCircle,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_audio),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.pause_on_zero_volume",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_pause_on_zero_volume),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_pause_on_zero_volume_desc),
                    keywords = listOf(
                        "pause", "volume", "zero volume", "mute", "silent",
                        "auto pause", "media volume", "volume 0"
                    ),
                    icon = Icons.AutoMirrored.Rounded.VolumeOff,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_audio),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.download_lyrics",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.dl_lyrics_row),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_save_lrc_companion_files_and_embed_lyrics_in_downloaded_tracks),
                    keywords = listOf(
                        "lyrics", "lrc", "download lyrics", "embed lyrics", "karaoke offline",
                        "save lyrics", "text", "song words"
                    ),
                    icon = Icons.Rounded.Lyrics,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Behavior & Display",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_behavior_and_display),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.battery_optimization",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_battery_title),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_battery_exemption_desc),
                    keywords = listOf(
                        "battery", "background", "sleep", "sleeping apps", "device care", "power saving",
                        "keep alive", "doze", "stop playing", "playback killed"
                    ),
                    icon = Icons.Rounded.Bolt,
                    iconContainer = { MaterialTheme.colorScheme.errorContainer },
                    iconTint = { MaterialTheme.colorScheme.onErrorContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_audio),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.usb_exclusive",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.set_usb_title),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_direct_usbdevfs_communication_with_external_usb_dacs_android_10),
                    keywords = listOf(
                        "usb", "dac", "exclusive", "usb exclusive", "usbdevfs", "external dac",
                        "hardware volume", "headphone amp", "dongle dac"
                    ),
                    icon = Icons.Rounded.Usb,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Output & Loudness",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_output_and_loudness),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.internal_direct",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.signal_label_internal),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_bypass_the_android_mixer_on_the_speaker_jack_without_a_usb_dac),
                    keywords = listOf(
                        "direct", "mixer", "bypass", "hires direct", "uapp", "aaudio", "mmap",
                        "exclusive", "sortie directe", "interne", "contourner", "speaker", "jack",
                    ),
                    icon = Icons.Rounded.SpeakerPhone,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Output & Loudness",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_output_and_loudness),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.qualcomm_direct",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_qualcomm_direct),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.ui_open_direct_pcm_out_via_private_android_audiotrack_c_api_fla),
                    keywords = listOf(
                        "qualcomm", "direct", "direct_pcm_out", "experimental", "expérimental",
                        "audiotrack", "uapp", "hires", "24-bit", "bypass",
                    ),
                    icon = Icons.Rounded.SpeakerPhone,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Output & Loudness",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_output_and_loudness),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.force_software_volume",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_force_sw_volume),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_scale_volume_in_the_app_instead_of_the_dac_s_hardware_volume),
                    keywords = listOf(
                        "volume", "software volume", "hardware volume", "dac", "logiciel", "matériel",
                    ),
                    icon = Icons.Rounded.VolumeUp,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Output & Loudness",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_output_and_loudness),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.loudness_normalization",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.set_loud_title),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_replaygain_volume_leveling_track_14_lufs_album_dynamics_or_off),
                    keywords = listOf(
                        "loudness", "normalization", "volume", "replaygain", "lufs", "track volume",
                        "leveling", "equal volume", "album loudness", "gain"
                    ),
                    icon = Icons.Rounded.VolumeUp,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Output & Loudness",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_output_and_loudness),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.system_audio_effects",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.set_sys_fx_title),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_allow_external_equalizers_dolby_atmos_wavelet_to_process_playback),
                    keywords = listOf(
                        "system audio effects", "wavelet", "dolby system", "external eq", "audio fx",
                        "dsp apps", "system equalizer", "sound enhancer"
                    ),
                    icon = Icons.Rounded.VolumeUp,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Output & Loudness",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_output_and_loudness),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.studio_clarity",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_studio_clarity),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_crystal_clear_open_sound_airy_detail_and_deep_clean_stereo_separation),
                    keywords = listOf(
                        "clarity", "studio master", "master clarity", "separation", "detail", "crisp",
                        "highs", "vocal clarity", "soundstage", "dsp clarity"
                    ),
                    icon = Icons.Rounded.Waves,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Output & Loudness",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_output_and_loudness),
                    type = EntryType.TOGGLE,
                )
            )

            // ==========================================
            // TAB: APPEARANCE & VISUALS
            // ==========================================
            add(
                SettingsEntry(
                    id = "appearance.theme_mode",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_theme_mode_title),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_select_system_default_light_theme_or_dark_theme),
                    keywords = listOf(
                        "theme", "dark mode", "light mode", "system theme", "night mode", "day mode",
                        "appearance", "color scheme", "style"
                    ),
                    icon = Icons.Rounded.Contrast,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_section_appearance),
                    type = EntryType.THEME_SELECTOR,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.app_icon",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_section_app_icon),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_app_icon_sub),
                    keywords = listOf(
                        "app icon", "logo", "desktop logo", "white logo", "black logo", "launcher", "icon", "theme"
                    ),
                    icon = Icons.Rounded.Apps,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_section_appearance),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.lastwave_theme",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_lastwave_theme),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_bespoke_logo_palette_with_electric_lime_and_obsidian_teal),
                    keywords = listOf(
                        "lastwave theme", "brand theme", "special theme", "logo theme", "lime",
                        "teal", "obsidian", "electric lime", "iconic theme", "brand colors"
                    ),
                    icon = Icons.Rounded.AutoAwesome,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_section_appearance),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.amoled",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_pure_black_amoled),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_pitch_black_surfaces_for_oled_and_amoled_screens_to_save_battery),
                    keywords = listOf(
                        "amoled", "oled", "pure black", "pitch black", "true black", "battery saver",
                        "dark mode", "contrast"
                    ),
                    icon = Icons.Rounded.Contrast,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_section_appearance),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.legacy_track_menu",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_use_classic_song_menu),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_legacy_track_menu_sub),
                    keywords = listOf(
                        "classic song menu", "legacy track menu", "old song menu", "3 dots menu", "context menu", "track menu"
                    ),
                    icon = Icons.Rounded.MoreVert,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Navigation & menus",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_section_navigation_menus),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.dynamic_color",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_dynamic_color_material_you),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_match_ui_accent_colors_to_wallpaper_and_system_palette),
                    keywords = listOf(
                        "dynamic color", "material you", "monet", "wallpaper color", "system colors",
                        "adaptive color", "android 12 color"
                    ),
                    icon = Icons.Rounded.Palette,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_section_appearance),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.liquid_glass",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_liquid_glass),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_dynamic_translucent_frosted_glass_backgrounds_and_blur_effects),
                    keywords = listOf(
                        "liquid glass", "glassmorphism", "blur", "frosted glass", "translucent",
                        "acrylic", "transparency", "visual effect"
                    ),
                    icon = Icons.Rounded.BubbleChart,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_section_appearance),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.md3_nav_bar",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_md3_nav_bar),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_compact_floating_dock_with_a_label_beside_the_selected_icon),
                    keywords = listOf(
                        "md3", "material 3", "navigation bar", "bottom bar", "nav bar",
                        "dock", "floating dock", "full width nav"
                    ),
                    icon = Icons.Rounded.Apps,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_section_appearance),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.dynamic_now_playing",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_dynamic_now_playing_screen),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_adaptive_color_background_on_the_now_playing_screen_driven_by_album_art),
                    keywords = listOf(
                        "dynamic now playing", "player screen", "adaptive background", "album art color",
                        "gradient player", "now playing theme", "cover art color"
                    ),
                    icon = Icons.Rounded.Album,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Now Playing",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_now_playing_title),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.app_font",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_app_font_title),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_toggle_between_system_font_and_custom_typography),
                    keywords = listOf(
                        "font", "typeface", "typography", "text style", "custom font", "app font",
                        "lettering", "outfit font"
                    ),
                    icon = Icons.Rounded.TextFields,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_section_appearance),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.ui_haptics",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_ui_haptics),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_ui_haptics_sub),
                    keywords = listOf(
                        "haptic", "haptics", "vibration", "vibrate", "touch feedback",
                        "tap feedback", "buzz", "tactile"
                    ),
                    icon = Icons.Rounded.Vibration,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_section_appearance),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.home_sections",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_home_screen_sections),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_reorder_show_or_hide_sections_displayed_on_your_home_screen),
                    keywords = listOf(
                        "home", "home sections", "feed", "customize home", "reorder home",
                        "layout", "hide sections", "shelves", "front page"
                    ),
                    icon = Icons.Rounded.Dashboard,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_section_appearance),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.accent_preset",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_accent_color_and_palette),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_pick_presets_monochrome_palette_or_custom_color_wheel),
                    keywords = listOf(
                        "accent", "color", "palette", "monochrome", "color wheel", "hex",
                        "custom color", "theme color", "tint"
                    ),
                    icon = Icons.Rounded.Palette,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Accent Color",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_accent_color_heading),
                    type = EntryType.ACCENT_PICKER,
                )
            )
            add(
                SettingsEntry(
                    id = "now_playing.background_style",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_now_playing_background),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_choose_fluid_artwork_static_blur_monet_dynamic_color_or_solid),
                    keywords = listOf(
                        "now playing background", "player background", "fluid artwork", "static blur",
                        "monet background", "solid background", "wallpaper background"
                    ),
                    icon = Icons.Rounded.Palette,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Now Playing",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_now_playing_title),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "now_playing.monet_color",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.player_background_monet_dynamic_title),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_player_monet_source_desc),
                    keywords = listOf(
                        "monet", "monet dynamic color", "artwork palette", "system wallpaper",
                        "custom color", "now playing color"
                    ),
                    icon = Icons.Rounded.Palette,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Now Playing",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_now_playing_title),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "lyrics.style",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_lyrics_style),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_choose_card_or_fullscreen_immersive_lyrics_layout),
                    keywords = listOf(
                        "lyrics style", "card lyrics", "immersive lyrics", "fullscreen lyrics", "lyrics mode"
                    ),
                    icon = Icons.Rounded.Lyrics,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Lyrics",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_lyrics_settings),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "lyrics.centered",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_lyrics_center_alignment_title),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_center_lyric_lines_instead_of_aligning_left),
                    keywords = listOf(
                        "center lyrics", "centered lyrics", "alignment", "text align"
                    ),
                    icon = Icons.Rounded.Lyrics,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Behavior & Display",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_behavior_and_display),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.lyrics_animation",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_lyrics_animation_style),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_karaoke_glow_sliding_fade_bounce_or_modern_full_screen_ui),
                    keywords = listOf(
                        "lyrics animation", "karaoke", "lyrics style", "modern lyrics", "lyrics ui",
                        "smooth scroll", "glow lyrics", "lyrics presentation"
                    ),
                    icon = Icons.Rounded.Lyrics,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Lyrics",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_lyrics_settings),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.wavy_seekbar",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_seekbar_style),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_choose_between_default_wavy_and_waveform_slider_styles),
                    keywords = listOf(
                        "wavy seekbar", "wave slider", "progress bar", "fluid seekbar", "waveform",
                        "scrubber", "timeline", "squiggly line", "slider style", "seekbar style"
                    ),
                    icon = Icons.Rounded.Waves,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Seekbar",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_seekbar),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.now_playing_design",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.playback_button_style),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.ui_classic_orbit_mosaic_focus_and_gallery_experimental_players),
                    keywords = listOf("design", "player screen", "layout", "orbit", "mosaic", "focus", "gallery", "material you"),
                    icon = Icons.Rounded.AutoAwesome,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Controls & Layout",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_controls_and_layout),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.music_video_full_bleed",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.ui_full_screen_music_video),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.ui_crop_synced_videos_to_fill_now_playing_with_a_soft_lower_blu),
                    keywords = listOf("video", "full screen", "crop", "canvas", "music video"),
                    icon = Icons.Rounded.AutoAwesome,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Controls & Layout",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_controls_and_layout),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.now_playing_mini_lyrics",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_mini_lyrics),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_show_the_current_synced_lyric_line_above_the_song_title),
                    keywords = listOf(
                        "mini lyrics", "now playing lyrics", "synced lyric", "current line",
                        "lyrics above title", "player lyrics"
                    ),
                    icon = Icons.Rounded.Lyrics,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Lyrics & Sync",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.rotating_background",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_rotating_background),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_player_background_motion_desc),
                    keywords = listOf(
                        "rotating background", "rotating artwork", "fluid background", "static background",
                        "disable rotation", "android 11", "spinning artwork", "player background",
                        "lyrics background", "album rotation", "static artwork"
                    ),
                    icon = Icons.Rounded.RestartAlt,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Now Playing",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_now_playing_title),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.lyrics_rotating_background",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.ui_lyrics_background),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.ui_uses_the_same_background_selected_for_now_playing),
                    keywords = listOf(
                        "lyrics background motion", "lyrics rotating background", "lyrics fluid background",
                        "lyrics motion", "lyrics background"
                    ),
                    icon = Icons.Rounded.RestartAlt,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Behavior & Display",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_behavior_and_display),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.fluid_beat_sync",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_fluid_beat_sync),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_fluid_beat_sync_on),
                    keywords = listOf(
                        "beat synced fluid motion", "beat sync", "fluid motion", "beat pulse",
                        "fluid beat", "audio reactive", "fluid animation", "per beat",
                        "beat animation", "kick pulse", "music beat"
                    ),
                    icon = Icons.Rounded.Waves,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Now Playing",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_now_playing_title),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.lyrics_provider",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.ly_source_title),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.ui_choose_preferred_synced_lyrics_provider_lrclib_apple_music_e),
                    keywords = listOf(
                        "lyrics provider", "lrclib", "apple music", "synced lyrics source",
                        "lyrics engine", "lyrics fetcher"
                    ),
                    icon = Icons.Rounded.Lyrics,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Lyrics",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_lyrics_settings),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.lyrics_offset",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_lyrics_sync_offset),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_adjust_timing_offset_in_milliseconds_to_match_lyrics_with_vocals),
                    keywords = listOf(
                        "lyrics offset", "lyrics sync", "delay lyrics", "early lyrics", "ms offset",
                        "timing", "sync adjustment", "vocals match"
                    ),
                    icon = Icons.Rounded.Timer,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Lyrics",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_lyrics_settings),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.lyrics_size",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_lyrics_text_size),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_scale_and_resize_lyrics_font_size_across_the_player_and_full_screen_views),
                    keywords = listOf(
                        "lyrics size", "lyrics font size", "font size", "text size", "resize lyrics",
                        "bigger lyrics", "smaller lyrics", "lyrics scale", "lyrics zoom"
                    ),
                    icon = Icons.Rounded.FormatSize,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Lyrics",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_lyrics_settings),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.lyrics_autohide",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_hide_lyrics_buttons),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_idle_time_before_the_floating_lyrics_buttons_fade_out_2_10_s_or_never),
                    keywords = listOf(
                        "hide lyrics buttons", "auto hide", "idle", "fade out", "lyrics controls",
                        "font size button", "fullscreen button", "never", "seconds", "timeout"
                    ),
                    icon = Icons.Rounded.VisibilityOff,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Behavior & Display",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_behavior_and_display),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.translation_language",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_translation_language),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_lyrics_translation_language_desc),
                    keywords = listOf(
                        "translation language", "translate lyrics", "lyrics language", "romanization",
                        "romanize", "language of lyrics", "translate to", "lyrics translate"
                    ),
                    icon = Icons.Rounded.Translate,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Lyrics",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_lyrics_settings),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.canvas_enabled",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_canvas_video_backgrounds),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_looping_visual_canvas_videos_during_playback_like_spotify_canvas),
                    keywords = listOf(
                        "canvas", "video", "looping video", "spotify canvas", "video background",
                        "visualizer", "moving artwork"
                    ),
                    icon = Icons.Rounded.SmartDisplay,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Canvas",
                    sectionLabel = context.getString(com.lastwave.app.R.string.details_canvas_source),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.canvas_full_bleed",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_canvas_full_bleed_title),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_expand_canvas_video_to_fill_entire_screen_behind_controls),
                    keywords = listOf(
                        "canvas full bleed", "full screen canvas", "edge to edge", "immersion",
                        "canvas size", "fit screen"
                    ),
                    icon = Icons.Rounded.Visibility,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Canvas",
                    sectionLabel = context.getString(com.lastwave.app.R.string.details_canvas_source),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.canvas_gradient_blur",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_gradient_blur_on_canvas),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_canvas_gradient_blur_sub),
                    keywords = listOf(
                        "canvas gradient blur", "canvas blur", "gradient blur", "hero canvas",
                        "ambient blur", "canvas edge to edge"
                    ),
                    icon = Icons.Rounded.AutoAwesome,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Canvas",
                    sectionLabel = context.getString(com.lastwave.app.R.string.details_canvas_source),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.canvas_cellular",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_canvas_on_cellular_data),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_allow_canvas_video_streaming_over_mobile_and_cellular_networks),
                    keywords = listOf(
                        "canvas cellular", "mobile data", "canvas data saver", "lte", "5g",
                        "stream canvas mobile", "data usage"
                    ),
                    icon = Icons.Rounded.CloudDownload,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Canvas",
                    sectionLabel = context.getString(com.lastwave.app.R.string.details_canvas_source),
                    type = EntryType.TOGGLE,
                )
            )

            // ==========================================
            // TAB: YOUTUBE & SYNC
            // ==========================================
            add(
                SettingsEntry(
                    id = "youtube.account",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_youtube_account_connection),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_connect_or_manage_your_google_youtube_music_account),
                    keywords = listOf(
                        "youtube", "google account", "yt music", "login", "sign in", "oauth",
                        "connect youtube", "disconnect youtube", "account"
                    ),
                    icon = Icons.Rounded.CloudSync,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.YOUTUBE,
                    section = "YouTube & Sync",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_yt),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "youtube.sync",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_24_7_library_sync),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_keep_playlists_and_favorites_continuously_synced_with_youtube_music),
                    keywords = listOf(
                        "youtube sync", "library sync", "cloud sync", "auto sync", "mirror playlists",
                        "24/7 sync", "background sync", "sync interval"
                    ),
                    icon = Icons.Rounded.CloudSync,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.YOUTUBE,
                    section = "YouTube & Sync",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_yt),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "youtube.channel",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.set_yt_channel),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_switch_between_personal_and_brand_channels_linked_to_your_account),
                    keywords = listOf(
                        "youtube channel", "brand account", "channel selector", "switch channel",
                        "yt profile", "sub channel"
                    ),
                    icon = Icons.Rounded.SwitchAccount,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.YOUTUBE,
                    section = "YouTube & Sync",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_yt),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "youtube.select_playlists",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_select_playlists),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_choose_specific_playlists_to_mirror_with_your_youtube_music_account),
                    keywords = listOf(
                        "sync playlists", "playlist selection", "choose playlists", "mirror playlists",
                        "synced playlists", "filter sync"
                    ),
                    icon = Icons.Rounded.FormatListBulleted,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.YOUTUBE,
                    section = "YouTube & Sync",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_yt),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "youtube.shown_playlists",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_show_hide_account_playlists),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_control_which_playlists_from_your_youtube_account_appear_in_lastwave),
                    keywords = listOf(
                        "show playlists", "hide playlists", "visibility", "account playlists",
                        "library visibility", "filter playlists"
                    ),
                    icon = Icons.Rounded.Visibility,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.YOUTUBE,
                    section = "YouTube & Sync",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_yt),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "youtube.import",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.set_import_yt),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_search_browse_or_paste_playlist_links_and_ids_to_import_into_library),
                    keywords = listOf(
                        "import youtube", "import playlist", "paste link", "yt import", "copy playlist",
                        "transfer youtube", "make local"
                    ),
                    icon = Icons.Rounded.QueueMusic,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.YOUTUBE,
                    section = "YouTube & Sync",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_yt),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "youtube.history",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_youtube_music_listening_history),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_record_plays_and_scrobbles_in_your_official_youtube_music_history),
                    keywords = listOf(
                        "youtube history", "watch history", "yt history sync", "scrobble to youtube",
                        "listening history", "sync plays"
                    ),
                    icon = Icons.Rounded.History,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.YOUTUBE,
                    section = "YouTube & Sync",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_yt),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "spotify.account",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_connect_spotify_account),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_sign_in_to_enable_official_spotify_canvas_video_loops_and_library_sync),
                    keywords = listOf(
                        "spotify", "spotify account", "connect spotify", "sp_dc", "spotify login",
                        "canvas login", "disconnect spotify", "logout spotify", "sign out"
                    ),
                    icon = Icons.Rounded.PlayCircle,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.primary },
                    parentTab = SettingsTab.SPOTIFY,
                    section = "Spotify",
                    sectionLabel = context.getString(com.lastwave.app.R.string.pl_filter_spotify),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "spotify.import",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_your_spotify_playlists),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_import_your_spotify_playlists_and_liked_songs_into_this_app_s_library),
                    keywords = listOf(
                        "spotify playlist", "import playlist", "my playlists", "liked songs",
                        "spotify library", "import from spotify"
                    ),
                    icon = Icons.Rounded.QueueMusic,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.SPOTIFY,
                    section = "Spotify",
                    sectionLabel = context.getString(com.lastwave.app.R.string.pl_filter_spotify),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "spotify.canvas",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_spotify_canvas_looping_background_videos),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_fetch_and_play_spotify_s_looping_visual_videos_in_background),
                    keywords = listOf(
                        "spotify canvas", "canvas", "video loop", "looping video", "moving background"
                    ),
                    icon = Icons.Rounded.SmartDisplay,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.SPOTIFY,
                    section = "Spotify",
                    sectionLabel = context.getString(com.lastwave.app.R.string.pl_filter_spotify),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "spotify.prefer_canvas",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_prefer_spotify_canvas),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_ask_spotify_first_before_apple_music_tidal_and_community_artwork),
                    keywords = listOf(
                        "spotify canvas", "prefer", "priority", "first", "apple music", "tidal"
                    ),
                    icon = Icons.Rounded.AutoAwesome,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.SPOTIFY,
                    section = "Spotify",
                    sectionLabel = context.getString(com.lastwave.app.R.string.pl_filter_spotify),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "spotify.recommendations",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_recommendations_title),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_seed_recommendations_from_youtube_music_or_spotify),
                    keywords = listOf(
                        "recommendation", "recommendations", "algorithm", "provider", "radio",
                        "discover", "mix", "mixes", "spotify recommendations", "youtube recommendations"
                    ),
                    icon = Icons.Rounded.AutoAwesome,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.SPOTIFY,
                    section = "Recommendations",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_section_recommendations),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "spotify.token",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_import_sp_dc_token),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_paste_a_session_cookie_from_your_browser_instead_of_signing_in_here),
                    keywords = listOf(
                        "sp_dc", "cookie", "token", "paste", "import", "session", "spotify login"
                    ),
                    icon = Icons.Rounded.Key,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.SPOTIFY,
                    section = "Session Token",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_session_token),
                    type = EntryType.ACTION,
                )
            )

            // ==========================================
            // TAB: WEAR OS
            // ==========================================
            add(
                SettingsEntry(
                    id = "wear.devices",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.ui_connected_watch),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.ui_view_paired_wear_os_watch_status_and_sync),
                    keywords = listOf("wear", "wear os", "watch", "smartwatch", "galaxy watch", "pixel watch"),
                    icon = Icons.Rounded.Watch,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.INTEGRATIONS,
                    section = "Watch",
                    sectionLabel = context.getString(com.lastwave.app.R.string.ui_watch),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "wear.sync",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.ui_watch_playlists),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.ui_choose_which_phone_playlists_appear_on_the_watch),
                    keywords = listOf("wear sync", "watch sync", "watch playlists"),
                    icon = Icons.Rounded.CloudSync,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.INTEGRATIONS,
                    section = "Sync",
                    sectionLabel = context.getString(com.lastwave.app.R.string.common_sync),
                    type = EntryType.ACTION,
                )
            )

            // ==========================================
            // TAB: SCROBBLERS
            // ==========================================
            add(
                SettingsEntry(
                    id = "scrobblers.stats_provider",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.ui_statistics_provider),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.ui_choose_whether_statistics_shows_local_last_fm_listenbrainz_o),
                    keywords = listOf(
                        "statistics", "stats", "provider", "source", "local", "lastfm", "listenbrainz", "librefm"
                    ),
                    icon = Icons.Rounded.BarChart,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.SCROBBLERS,
                    section = "Statistics",
                    sectionLabel = context.getString(com.lastwave.app.R.string.common_statistics),
                    type = EntryType.ACTION,
                )
            )
            for ((id, name, description, terms) in listOf(
                listOf("listenbrainz.connect", com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.stats_source_listenbrainz), "Connect with your user token; optional compatible server", "listenbrainz token maloja koito self-hosted"),
                listOf("librefm.connect", com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.stats_source_librefm), "Connect with your username and password; optional GNU FM server", "librefm libre.fm gnu fm password self-hosted"),
            )) {
                add(
                    SettingsEntry(
                        id = id,
                        title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_value_account_connection, (name).toString()),
                        subtitle = description,
                        keywords = terms.split(" ") + listOf("scrobblers", "scrobble", "scrobbling", "connect", "login"),
                        icon = Icons.Rounded.Album,
                        iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                        iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                        parentTab = SettingsTab.SCROBBLERS,
                        section = "Scrobblers",
                        sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_scrobblers),
                        type = EntryType.ACTION,
                    )
                )
            }
            add(
                SettingsEntry(
                    id = "lastfm.connect",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_last_fm_account_connection),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_lastfm_connection_desc),
                    keywords = listOf(
                        "lastfm", "last.fm", "scrobble", "scrobbling", "login lastfm", "connect lastfm",
                        "auth", "stats", "loved tracks", "profile"
                    ),
                    icon = Icons.Rounded.Album,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.SCROBBLERS,
                    section = "Scrobblers",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_scrobblers),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "lastfm.api_credentials",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_last_fm_custom_api_credentials),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_configure_custom_last_fm_api_key_and_secret_to_bypass_shared_rate_limits),
                    keywords = listOf(
                        "lastfm api key", "custom api", "api secret", "developer key", "credentials",
                        "rate limit", "last.fm token"
                    ),
                    icon = Icons.Rounded.Code,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.SCROBBLERS,
                    section = "Scrobblers",
                    sectionLabel = context.getString(com.lastwave.app.R.string.set_cat_scrobblers),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "discord.presence",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.set_discord_title),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_show_the_playing_track_quality_and_cover_on_your_discord_profile),
                    keywords = listOf(
                        "discord", "rich presence", "discord rpc", "now playing discord",
                        "discord status", "listening to", "presence", "show what im playing"
                    ),
                    icon = SettingsServiceGlyphs.Discord,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.INTEGRATIONS,
                    section = "Services & Add-ons",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_services_and_add_ons),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "discord.paused",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_show_when_paused),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_keep_a_paused_card_on_your_discord_profile_for_up_to_10_minutes),
                    keywords = listOf(
                        "discord paused", "paused status", "pause", "keep discord card",
                        "discord idle", "rich presence paused"
                    ),
                    icon = Icons.Rounded.Pause,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.INTEGRATIONS,
                    section = "Services & Add-ons",
                    type = EntryType.TOGGLE,
                )
            )

            // ==========================================
            // TAB: NOTIFICATION SCROBBLER
            // ==========================================


            // ==========================================
            // TAB: LIBRARY & CONTENT
            // ==========================================
            add(
                SettingsEntry(
                    id = "library.home_sections",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_home_layout_and_sections),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_configure_visible_feeds_shelves_and_quick_access_on_the_home_tab),
                    keywords = listOf(
                        "home layout", "home sections", "feed", "organize home", "shelves",
                        "customize library", "home screen layout"
                    ),
                    icon = Icons.Rounded.Dashboard,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.LIBRARY,
                    section = "Home & Organization",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_home_and_organization),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "library.excluded_songs",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_recommendation_exclusions),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_manage_songs_excluded_from_recommendations_and_smart_mixes),
                    keywords = listOf(
                        "excluded songs", "recommendations", "blocked tracks", "hidden songs",
                        "don't recommend", "exclude from mixes", "reset exclusions"
                    ),
                    icon = Icons.Rounded.RestartAlt,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.LIBRARY,
                    section = "Home & Organization",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_home_and_organization),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "library.podcasts",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.home_section_podcasts_title),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_show_or_hide_podcast_shelves_show_pages_and_episode_search),
                    keywords = listOf(
                        "podcast", "podcasts", "shows", "episodes", "hide podcasts",
                        "youtube music podcasts", "episode search"
                    ),
                    icon = Icons.Rounded.Mic,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.LIBRARY,
                    section = "Content",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_section_content),
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "library.import_yt",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.set_import_yt),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_search_browse_or_paste_playlist_links_and_ids_to_import_into_library),
                    keywords = listOf(
                        "import youtube", "import playlist", "yt music import", "paste playlist url",
                        "transfer youtube playlists"
                    ),
                    icon = Icons.Rounded.QueueMusic,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.LIBRARY,
                    section = "Imports & Addons",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_imports_and_addons),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "library.import_external",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.set_import_spotify),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_paste_a_public_playlist_url_from_spotify_or_apple_music_to_transfer_tracks),
                    keywords = listOf(
                        "import spotify", "import apple music", "transfer playlist", "spotify to lastwave",
                        "apple to lastwave", "playlist converter", "public link"
                    ),
                    icon = Icons.Rounded.QueueMusic,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.LIBRARY,
                    section = "Imports & Addons",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_imports_and_addons),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "library.import_file",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_import_playlists_from_file_csv_m3u),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_import_playlist_files_csv_listening_logs_or_m3u_m3u8_playlists_from_storage),
                    keywords = listOf(
                        "import file", "csv", "m3u", "m3u8", "import local", "playlist file",
                        "local file import", "open playlist"
                    ),
                    icon = Icons.Rounded.FileDownload,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.LIBRARY,
                    section = "Imports & Addons",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_imports_and_addons),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "library.modules",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_extensions_and_modules),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_browse_and_configure_modular_plugins_and_extra_features),
                    keywords = listOf(
                        "modules", "extensions", "plugins", "addons", "modularity", "extra features"
                    ),
                    icon = Icons.Rounded.Extension,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.LIBRARY,
                    section = "Imports & Addons",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_imports_and_addons),
                    type = EntryType.ACTION,
                )
            )

            // ==========================================
            // TAB: DATA & STORAGE
            // ==========================================
            add(
                SettingsEntry(
                    id = "backup.create",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_backup_settings_and_playlists),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_export_your_local_playlists_credentials_and_app_preferences_to_a_json_file),
                    keywords = listOf(
                        "backup", "export data", "save backup", "export json", "backup playlists",
                        "backup settings", "save configuration"
                    ),
                    icon = Icons.Rounded.Backup,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.DATA_BACKUP,
                    section = "Backup & Restore",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_section_backup),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "backup.restore",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_restore_from_backup),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_backup_restore_desc),
                    keywords = listOf(
                        "restore", "import backup", "recover data", "load backup", "restore playlists",
                        "restore settings", "json restore"
                    ),
                    icon = Icons.Rounded.CloudDownload,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.DATA_BACKUP,
                    section = "Backup & Restore",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_section_backup),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "backup.clear_all",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_reset_app_and_clear_all_data),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_remove_credentials_playlists_cached_audio_and_reset_all_preferences),
                    keywords = listOf(
                        "clear all", "reset", "erase", "wipe data", "delete everything", "factory reset",
                        "danger", "remove data", "clear cache"
                    ),
                    icon = Icons.Rounded.Delete,
                    iconContainer = { MaterialTheme.colorScheme.errorContainer },
                    iconTint = { MaterialTheme.colorScheme.onErrorContainer },
                    parentTab = SettingsTab.DATA_BACKUP,
                    section = "Data Management",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_section_data),
                    type = EntryType.ACTION,
                )
            )

            // ==========================================
            // TAB: ABOUT & SYSTEM
            // ==========================================
            add(
                SettingsEntry(
                    id = "about.language",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_language_title),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_change_app_language_english_spanish_russian_and_more),
                    keywords = listOf(
                        "language", "locale", "translation", "english", "spanish", "russian",
                        "idioma", "sprache", "change language"
                    ),
                    icon = Icons.Rounded.Language,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.ABOUT,
                    section = "Language",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_section_language),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "about.telegram_support",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_telegram_updates_and_support),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_join_clashprojects_on_telegram_for_app_news_beta_builds_and_support),
                    keywords = listOf(
                        "telegram", "support", "community", "chat", "clashprojects", "help",
                        "updates channel", "news"
                    ),
                    icon = Icons.AutoMirrored.Rounded.Send,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.ABOUT,
                    section = "About & Community",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_about_and_community),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "about.discord_support",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.set_discord_support),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_join_our_discord_community_server_for_support_and_feedback),
                    keywords = listOf(
                        "discord", "community", "chat", "support", "feedback", "server", "discussion"
                    ),
                    icon = Icons.Rounded.Group,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.ABOUT,
                    section = "About & Community",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_about_and_community),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "about.more_apps",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_more_apps_from_clash_projects),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_join_materialyouapp_on_telegram_to_discover_other_applications),
                    keywords = listOf(
                        "more apps", "material you app", "other apps", "clash projects", "developer"
                    ),
                    icon = Icons.Rounded.AutoAwesome,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.ABOUT,
                    section = "About & Community",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_about_and_community),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "about.diagnostics",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_export_diagnostics_and_logs),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_export_diagnostic_report_crash_logs_and_hardware_device_info),
                    keywords = listOf(
                        "diagnostics", "logs", "crash logs", "debug info", "report issue", "bug report",
                        "troubleshooting", "system info"
                    ),
                    icon = Icons.Rounded.Code,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.ABOUT,
                    section = "About & Community",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_about_and_community),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "about.check_updates",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_check_updates),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_check_github_releases_for_the_latest_version_and_changelog),
                    keywords = listOf(
                        "update", "check updates", "new version", "github releases", "changelog",
                        "download update", "latest release", "upgrade"
                    ),
                    icon = Icons.Rounded.CloudDownload,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.ABOUT,
                    section = "About & Community",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_about_and_community),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "about.source_code",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_open_source_code),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_view_repository_at_github_com_clash_projects_lastwave_native),
                    keywords = listOf(
                        "source code", "github", "open source", "repository", "gpl", "license",
                        "contribute", "git"
                    ),
                    icon = Icons.Rounded.Code,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.ABOUT,
                    section = "About & Community",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_about_and_community),
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "about.desktop_app",
                    title = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_desktop_app),
                    subtitle = com.lastwave.app.util.AppLocaleManager.wrap(context).getString(com.lastwave.app.R.string.settings_view_repository_at_github_com_clash_projects_lastwave_desktop),
                    keywords = listOf(
                        "desktop", "pc", "windows", "mac", "linux", "electron", "github", "clash-projects",
                        "download"
                    ),
                    icon = Icons.Rounded.Download,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.ABOUT,
                    section = "About & Community",
                    sectionLabel = context.getString(com.lastwave.app.R.string.settings_about_and_community),
                    type = EntryType.ACTION,
                )
            )
        }
    }
}
