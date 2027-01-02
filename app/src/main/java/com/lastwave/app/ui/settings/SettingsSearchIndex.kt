package com.lastwave.app.ui.settings

import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.BrandingWatermark
import androidx.compose.material.icons.rounded.Abc
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.MoveToInbox
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.ShortText
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.ViewQuilt
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BubbleChart
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.SpeakerPhone
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.SurroundSound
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
import androidx.compose.material.icons.rounded.LinearScale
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
    val type: EntryType = EntryType.ACTION,
)

/**
 * Static registry of all searchable settings entries across all tabs.
 */
object SettingsSearchIndex {

    val allEntries: List<SettingsEntry> by lazy {
        buildList {
            add(
                SettingsEntry(
                    id = "services.connectors",
                    title = "Connectors",
                    subtitle = "YouTube Music, Spotify & Scrobblers",
                    keywords = listOf("connectors", "accounts", "services", "youtube", "spotify", "scrobblers", "lastfm", "listenbrainz", "librefm"),
                    icon = Icons.Rounded.CloudSync,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.CONNECTORS,
                    section = "Services & Add-ons",
                )
            )
            // ==========================================
            // TAB: AUDIO & PLAYBACK
            // ==========================================
            add(
                SettingsEntry(
                    id = "audio.wifi_streaming_quality",
                    title = "Wi-Fi Streaming Quality",
                    subtitle = "Choose audio quality while connected to Wi-Fi",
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
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.cellular_streaming_quality",
                    title = "Cellular Streaming Quality",
                    subtitle = "Choose audio quality while using mobile data",
                    keywords = listOf("quality", "bitrate", "streaming", "cellular", "mobile data", "data usage", "audio", "auto", "adaptive"),
                    icon = Icons.Rounded.HighQuality,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.download_quality",
                    title = "Download Quality",
                    subtitle = "Offline download format & bitrate, Lossless FLAC or YouTube stream",
                    keywords = listOf(
                        "download", "offline", "storage", "bitrate", "flac", "lossless", "cache",
                        "download quality", "save songs", "music downloads"
                    ),
                    icon = Icons.Rounded.CloudDownload,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.auto_upgrade_hi_res",
                    title = "Playback start",
                    subtitle = "Fast start, best quality first, or never upgrade",
                    keywords = listOf(
                        "auto upgrade", "hi-res", "hires", "lossless", "flac", "opus",
                        "upgrade", "streaming", "quality", "background upgrade", "start", "direct", "best quality"
                    ),
                    icon = Icons.Rounded.HighQuality,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.bit_perfect",
                    title = "Bit-Perfect Mode",
                    subtitle = "Bypass Android mixer & DSP; stream bit-exact audio to USB DAC",
                    keywords = listOf(
                        "bit-perfect", "bitperfect", "direct output", "bypass mixer", "dac", "usb dac",
                        "audiophile", "lossless", "exclusive", "sample rate match", "native playback",
                        "dsp bypass", "hi-res direct"
                    ),
                    icon = Icons.Rounded.Verified,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Output & Loudness",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.automix",
                    title = "AutoMix",
                    subtitle = "Beat-matched, key-locked seamless dual-deck mixing",
                    keywords = listOf(
                        "autodj", "automix", "camelot", "beat match", "dj blend",
                        "transition", "crossfade", "phrase loop"
                    ),
                    icon = Icons.Rounded.Bolt,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.crossfade",
                    title = "Crossfade",
                    subtitle = "Blend the end of a track smoothly into the next one",
                    keywords = listOf(
                        "crossfade", "fade", "transition", "overlap", "gapless", "mix tracks",
                        "smooth playback", "dj fade"
                    ),
                    icon = Icons.Rounded.GraphicEq,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.crossfade_duration",
                    title = "Crossfade Duration",
                    subtitle = "Adjust crossfade duration slider in seconds between songs",
                    keywords = listOf(
                        "crossfade seconds", "crossfade duration", "fade length", "crossfade time",
                        "slider", "seconds", "transition time"
                    ),
                    icon = Icons.Rounded.Timer,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    type = EntryType.SLIDER,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.keep_lyrics_screen_awake",
                    title = "Keep Screen Awake on Lyrics",
                    subtitle = "Prevent screen from turning off while viewing lyrics",
                    keywords = listOf(
                        "keep screen awake", "keep screen on", "lyrics sleep", "screen timeout",
                        "display awake", "lyrics screen"
                    ),
                    icon = Icons.Rounded.LightMode,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Behavior & Display",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.stop_on_recents",
                    title = "Stop Playback When Swiped Away",
                    subtitle = "Stop music when LastWave is removed from Recents",
                    keywords = listOf(
                        "recents", "swipe", "swipe away", "stop playback", "background playback",
                        "continue playing", "task removed", "kill app", "close app"
                    ),
                    icon = Icons.Rounded.StopCircle,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.pause_on_zero_volume",
                    title = "Pause Playback at Volume 0",
                    subtitle = "Automatically pause playback when media volume reaches 0",
                    keywords = listOf(
                        "pause", "volume", "zero volume", "mute", "silent",
                        "auto pause", "media volume", "volume 0"
                    ),
                    icon = Icons.AutoMirrored.Rounded.VolumeOff,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.auto_save_liked",
                    title = "Auto-save Liked Songs on play",
                    subtitle = "Automatically download played songs in Liked Songs",
                    keywords = listOf(
                        "auto save", "auto download", "liked songs", "favorite", "offline",
                        "playing quality", "download", "save on play", "cache"
                    ),
                    icon = Icons.Filled.Favorite,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.auto_save_liked_quality",
                    title = "Auto-save Liked quality",
                    subtitle = "Match playing quality or choose an explicit override tier",
                    keywords = listOf(
                        "auto save", "liked quality", "match playing", "override",
                        "hi-res", "lossless", "offline quality"
                    ),
                    icon = Icons.Rounded.DownloadForOffline,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.persistent_shuffle",
                    title = "Persistent shuffle",
                    subtitle = "Keep shuffling continuously (songs may repeat); turn off to shuffle the queue once and stop after the last track",
                    keywords = listOf(
                        "shuffle", "persistent shuffle", "one-time shuffle", "queue shuffle",
                        "repeat songs", "random", "playback order"
                    ),
                    icon = Icons.Filled.Shuffle,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.release_notifications",
                    title = "New music releases",
                    subtitle = "New albums and singles from artists you follow or play most",
                    keywords = listOf(
                        "notification", "notifications", "new releases", "release alerts", "alerts"
                    ),
                    icon = Icons.Rounded.NotificationsActive,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.download_lyrics",
                    title = "Download Lyrics",
                    subtitle = "Save .lrc companion files & embed lyrics in downloaded tracks",
                    keywords = listOf(
                        "lyrics", "lrc", "download lyrics", "embed lyrics", "karaoke offline",
                        "save lyrics", "text", "song words"
                    ),
                    icon = Icons.Rounded.Lyrics,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Behavior & Display",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.battery_optimization",
                    title = "Background Playback (Battery Optimization)",
                    subtitle = "Exempt app from device battery restrictions, sleeping apps, and Samsung Device Care",
                    keywords = listOf(
                        "battery", "background", "sleep", "sleeping apps", "device care", "power saving",
                        "keep alive", "doze", "stop playing", "playback killed"
                    ),
                    icon = Icons.Rounded.BatteryChargingFull,
                    iconContainer = { MaterialTheme.colorScheme.errorContainer },
                    iconTint = { MaterialTheme.colorScheme.onErrorContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Audio & Playback",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.usb_exclusive",
                    title = "Bit-Perfect USB Driver",
                    subtitle = "Choose Direct USB (usbdevfs) or Android 14+ Bit-Perfect Mixer",
                    keywords = listOf(
                        "usb", "dac", "driver", "exclusive", "usb exclusive", "usbdevfs", "external dac",
                        "android mixer", "bit-perfect mixer", "hardware volume", "headphone amp", "dongle dac"
                    ),
                    icon = Icons.Rounded.Usb,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Output & Loudness",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.internal_direct",
                    title = "Internal direct output",
                    subtitle = "Bypass the Android mixer on the speaker / jack without a USB DAC",
                    keywords = listOf(
                        "direct", "mixer", "bypass", "hires direct", "uapp", "aaudio", "mmap",
                        "exclusive", "sortie directe", "interne", "contourner", "speaker", "jack",
                    ),
                    icon = Icons.Rounded.Speaker,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Output & Loudness",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.qualcomm_direct",
                    title = "Direct Qualcomm (experimental)",
                    subtitle = "Open direct_pcm_out via private Android AudioTrack C++ API (flag DIRECT, Android 10+)",
                    keywords = listOf(
                        "qualcomm", "direct", "direct_pcm_out", "experimental", "expérimental",
                        "audiotrack", "uapp", "hires", "24-bit", "bypass",
                    ),
                    icon = Icons.Rounded.Memory,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Output & Loudness",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.force_software_volume",
                    title = "Software volume (USB DAC)",
                    subtitle = "Scale volume in the app instead of the DAC's hardware volume",
                    keywords = listOf(
                        "volume", "software volume", "hardware volume", "dac", "logiciel", "matériel",
                    ),
                    icon = Icons.Rounded.VolumeUp,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Output & Loudness",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.loudness_normalization",
                    title = "Loudness Normalization",
                    subtitle = "ReplayGain volume leveling: Track (-14 LUFS), Album dynamics, or Off",
                    keywords = listOf(
                        "loudness", "normalization", "volume", "replaygain", "lufs", "track volume",
                        "leveling", "equal volume", "album loudness", "gain"
                    ),
                    icon = Icons.Rounded.VolumeUp,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Output & Loudness",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.system_audio_effects",
                    title = "System Audio Effects",
                    subtitle = "Allow external equalizers (Dolby Atmos, Wavelet) to process playback",
                    keywords = listOf(
                        "system audio effects", "wavelet", "dolby system", "external eq", "audio fx",
                        "dsp apps", "system equalizer", "sound enhancer"
                    ),
                    icon = Icons.Rounded.VolumeUp,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Output & Loudness",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.studio_clarity",
                    title = "Studio Master Clarity",
                    subtitle = "Crystal-clear open sound, airy detail, and deep clean stereo separation",
                    keywords = listOf(
                        "clarity", "studio master", "master clarity", "separation", "detail", "crisp",
                        "highs", "vocal clarity", "soundstage", "dsp clarity"
                    ),
                    icon = SettingsServiceGlyphs.StudioClarity,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Output & Loudness",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "audio.spatialisation",
                    title = "Spatialisation",
                    subtitle = "Music opens up around you while voices stay in front",
                    keywords = listOf("spatial", "surround", "3d audio", "8d audio", "wide", "stereo", "headphones", "immersive"),
                    icon = Icons.Rounded.SpatialAudio,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.AUDIO,
                    section = "Output & Loudness",
                    type = EntryType.TOGGLE,
                )
            )

            add(
                SettingsEntry(
                    id = "themes.skins",
                    title = "Themes",
                    subtitle = "Restyle the app, the player or the lyrics, and keep themes up to date",
                    keywords = listOf("marketplace", "skins", "custom theme", "skin", "update themes", "update all", "theme version", "restyle"),
                    icon = Icons.Rounded.Palette,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.ROOT,
                    section = "Marketplace",
                    type = EntryType.ACTION,
                )
            )

            add(
                SettingsEntry(
                    id = "sound.modules",
                    title = "Sound modules",
                    subtitle = "8D, 3D, lo-fi and more, or add your own",
                    keywords = listOf("marketplace", "8d audio", "3d audio", "spatial", "softcore", "lofi", "karaoke", "audio effects", "sound plugin", "dj"),
                    icon = Icons.Rounded.GraphicEq,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.ROOT,
                    section = "Marketplace",
                    type = EntryType.ACTION,
                )
            )

            // ==========================================
            // TAB: APPEARANCE & VISUALS
            // ==========================================
            add(
                SettingsEntry(
                    id = "appearance.theme_mode",
                    title = "Theme Mode",
                    subtitle = "Select System default, Light theme, or Dark theme",
                    keywords = listOf(
                        "theme", "dark mode", "light mode", "system theme", "night mode", "day mode",
                        "appearance", "color scheme", "style"
                    ),
                    icon = Icons.Rounded.Contrast,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    type = EntryType.THEME_SELECTOR,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.app_icon",
                    title = "App Icon",
                    subtitle = "Choose your home screen & in-app logo",
                    keywords = listOf(
                        "app icon", "logo", "desktop logo", "white logo", "black logo", "launcher", "icon", "theme"
                    ),
                    icon = Icons.Rounded.Apps,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.lastwave_theme",
                    title = "LastWave Signature Theme",
                    subtitle = "Bespoke logo palette with Electric Lime and Obsidian Teal",
                    keywords = listOf(
                        "lastwave theme", "brand theme", "special theme", "logo theme", "lime",
                        "teal", "obsidian", "electric lime", "iconic theme", "brand colors"
                    ),
                    icon = Icons.Rounded.BrandingWatermark,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.amoled",
                    title = "Pure Black AMOLED",
                    subtitle = "Pitch black surfaces for OLED and AMOLED screens to save battery",
                    keywords = listOf(
                        "amoled", "oled", "pure black", "pitch black", "true black", "battery saver",
                        "dark mode", "contrast"
                    ),
                    icon = Icons.Rounded.Contrast,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.legacy_track_menu",
                    title = "Use Classic Song Menu",
                    subtitle = "Use the classic card-based song options menu instead of the redesigned sheet",
                    keywords = listOf(
                        "classic song menu", "legacy track menu", "old song menu", "3 dots menu", "context menu", "track menu"
                    ),
                    icon = Icons.Rounded.MoreVert,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Navigation & menus",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.predictive_back_blur",
                    title = "Predictive back gesture blur",
                    subtitle = "Soften the previous screen as you swipe back on supported devices",
                    keywords = listOf("blur", "gesture", "back animation", "swipe", "predictive back"),
                    icon = Icons.Rounded.BlurOn,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Navigation & menus",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.dynamic_color",
                    title = "Dynamic Color (Material You)",
                    subtitle = "Match UI accent colors to wallpaper and system palette",
                    keywords = listOf(
                        "dynamic color", "material you", "monet", "wallpaper color", "system colors",
                        "adaptive color", "android 12 color"
                    ),
                    icon = Icons.Rounded.Wallpaper,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.ios_theme",
                    title = "iOS theme",
                    subtitle = "Glass switches and grouped controls",
                    keywords = listOf("ios", "iphone", "cupertino", "glass switch", "rapleify", "apple"),
                    icon = Icons.Rounded.StayCurrentPortrait,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.performance_mode",
                    title = "Performance Mode",
                    subtitle = "Reduce live blur, animated artwork and decorative effects",
                    keywords = listOf("performance", "battery", "jank", "reduce motion", "blur", "glass", "canvas"),
                    icon = Icons.Rounded.Bolt,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.liquid_glass",
                    title = "Liquid Glass",
                    subtitle = "Dynamic translucent frosted glass backgrounds and blur effects",
                    keywords = listOf(
                        "liquid glass", "glassmorphism", "blur", "frosted glass", "translucent",
                        "acrylic", "transparency", "visual effect"
                    ),
                    icon = Icons.Rounded.BubbleChart,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.md3_nav_bar",
                    title = "Material 3 Navigation Bar",
                    subtitle = "Use a compact dock, including when Liquid Tabs is active",
                    keywords = listOf(
                        "md3", "material 3", "navigation bar", "bottom bar", "nav bar",
                        "dock", "floating dock", "full width nav"
                    ),
                    icon = Icons.Rounded.Apps,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.liquid_tabs_nav_bar",
                    title = "Liquid Tabs Navigation Bar",
                    subtitle = "Floating refractive liquid glass tab bar with a draggable lens",
                    keywords = listOf(
                        "new nav bar", "new navigation bar", "liquid tabs", "liquid bottom tabs",
                        "liquid glass nav", "navigation bar", "bottom bar", "nav bar",
                        "floating tabs", "capsule", "lens", "refractive"
                    ),
                    icon = Icons.Rounded.ViewCarousel,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.dynamic_now_playing",
                    title = "Dynamic Now Playing Screen",
                    subtitle = "Adaptive color background on the now playing screen driven by album art",
                    keywords = listOf(
                        "dynamic now playing", "player screen", "adaptive background", "album art color",
                        "gradient player", "now playing theme", "cover art color"
                    ),
                    icon = Icons.Rounded.PhotoLibrary,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Now Playing",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.app_font",
                    title = "App Font",
                    subtitle = "Choose a font with live preview",
                    keywords = listOf(
                        "font", "typeface", "typography", "text style", "app font",
                        "lettering", "outfit", "inter", "nunito", "montserrat", "rubik", "dm sans",
                        "manrope", "jakarta", "raleway", "space grotesk", "work sans", "ibm plex",
                        "red hat", "quicksand", "fraunces", "playfair", "space mono", "bricolage",
                        "system font", "roboto", "Google Sans Flex", "variable font"
                    ),
                    icon = Icons.Rounded.TextFields,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.ui_haptics",
                    title = "Haptic Feedback",
                    subtitle = "Vibrate on taps, buttons, toggles and gestures",
                    keywords = listOf(
                        "haptic", "haptics", "vibration", "vibrate", "touch feedback",
                        "tap feedback", "buzz", "tactile"
                    ),
                    icon = Icons.Rounded.Vibration,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.home_sections",
                    title = "Home Screen Sections",
                    subtitle = "Reorder, show, or hide sections displayed on your Home screen",
                    keywords = listOf(
                        "home", "home sections", "feed", "customize home", "reorder home",
                        "layout", "hide sections", "shelves", "front page"
                    ),
                    icon = Icons.Rounded.Dashboard,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Appearance",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.accent_preset",
                    title = "Accent Color & Palette",
                    subtitle = "Pick presets, monochrome palette, or custom color wheel",
                    keywords = listOf(
                        "accent", "color", "palette", "monochrome", "color wheel", "hex",
                        "custom color", "theme color", "tint"
                    ),
                    icon = Icons.Rounded.Colorize,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.APPEARANCE,
                    section = "Accent Color",
                    type = EntryType.ACCENT_PICKER,
                )
            )
            add(
                SettingsEntry(
                    id = "now_playing.background_style",
                    title = "Now Playing Background",
                    subtitle = "Choose Fluid Artwork, Static Blur, Monet Dynamic Color, Solid Surface, or Monet Colors",
                    keywords = listOf(
                        "now playing background", "player background", "fluid artwork", "static blur",
                        "monet background", "monet colors", "solid background", "wallpaper background"
                    ),
                    icon = Icons.Rounded.Palette,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Now Playing",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "now_playing.media_glass",
                    title = "Liquid Glass for videos & Canvas",
                    subtitle = "Use Liquid Glass in Now Playing over videos and Canvas, even when app-wide glass is off",
                    keywords = listOf(
                        "liquid glass", "video glass", "canvas glass", "spotify canvas",
                        "music video", "automatic glass", "now playing glass"
                    ),
                    icon = Icons.Rounded.Opacity,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Background & Colors",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "now_playing.monet_color",
                    title = "Monet Dynamic Color",
                    subtitle = "Choose album artwork, system wallpaper, or custom accent color for Monet background",
                    keywords = listOf(
                        "monet", "monet dynamic color", "artwork palette", "system wallpaper",
                        "custom color", "now playing color"
                    ),
                    icon = Icons.Rounded.ColorLens,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Now Playing",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "lyrics.style",
                    title = "Lyrics Style",
                    subtitle = "Choose Card or Fullscreen (Immersive) lyrics layout",
                    keywords = listOf(
                        "lyrics style", "card lyrics", "immersive lyrics", "fullscreen lyrics", "lyrics mode"
                    ),
                    icon = Icons.Rounded.Lyrics,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Lyrics",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "lyrics.centered",
                    title = "Center-aligned Lyrics",
                    subtitle = "Center lyric lines instead of aligning left",
                    keywords = listOf(
                        "center lyrics", "centered lyrics", "alignment", "text align"
                    ),
                    icon = Icons.Rounded.Lyrics,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Behavior & Display",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.lyrics_animation",
                    title = "Lyrics Animation Style",
                    subtitle = "Karaoke glow, sliding, fade, bounce, or Modern full-screen UI",
                    keywords = listOf(
                        "lyrics animation", "karaoke", "lyrics style", "modern lyrics", "lyrics ui",
                        "smooth scroll", "glow lyrics", "lyrics presentation"
                    ),
                    icon = Icons.Rounded.Animation,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Lyrics",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.wavy_seekbar",
                    title = "Seekbar Style",
                    subtitle = "Choose between Default, Wavy, and Waveform slider styles",
                    keywords = listOf(
                        "wavy seekbar", "wave slider", "progress bar", "fluid seekbar", "waveform",
                        "scrubber", "timeline", "squiggly line", "slider style", "seekbar style"
                    ),
                    icon = Icons.Rounded.Waves,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Seekbar",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.now_playing_design",
                    title = "Playback Button Style",
                    subtitle = "iOS, Classic, Orbit, Mosaic, Focus and Gallery playback controls",
                    keywords = listOf("design", "player screen", "layout", "orbit", "mosaic", "focus", "gallery", "material you"),
                    icon = Icons.Rounded.ViewQuilt,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Controls & Layout",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.mini_player_timeline",
                    title = "Mini player timeline",
                    subtitle = "Show song progress around the mini player pill",
                    keywords = listOf("mini player", "timeline", "progress", "border", "pill", "material 3"),
                    icon = Icons.Rounded.LinearScale,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Controls & Layout",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "now_playing.song_video_switch",
                    title = "Song / Video switch",
                    subtitle = "Show the switch at the top of Now Playing",
                    keywords = listOf("song video", "music video", "audio", "hide switch"),
                    icon = Icons.Rounded.SwapHoriz,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Controls & Layout",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "now_playing.best_part_button",
                    title = "Show \"Best part\" button",
                    subtitle = "Offer a jump to the chorus in Now Playing",
                    keywords = listOf("best part", "chorus", "highlight", "jump", "button", "hide", "now playing"),
                    icon = Icons.Rounded.MusicNote,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Controls & Layout",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.music_video_full_bleed",
                    title = "Full Screen Music Video",
                    subtitle = "Crop synced videos to fill Now Playing with a soft lower blur",
                    keywords = listOf("video", "full screen", "crop", "canvas", "music video"),
                    icon = Icons.Rounded.AspectRatio,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Controls & Layout",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.now_playing_mini_lyrics",
                    title = "Mini lyrics",
                    subtitle = "Show the current synced lyric line above the song title",
                    keywords = listOf(
                        "mini lyrics", "now playing lyrics", "synced lyric", "current line",
                        "lyrics above title", "player lyrics"
                    ),
                    icon = Icons.Rounded.ShortText,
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
                    title = "Rotating Background",
                    subtitle = "Animate fluid rotating artwork in player and lyrics view (disable for static background)",
                    keywords = listOf(
                        "rotating background", "rotating artwork", "fluid background", "static background",
                        "disable rotation", "android 11", "spinning artwork", "player background",
                        "lyrics background", "album rotation", "static artwork"
                    ),
                    icon = Icons.Rounded.Album,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Now Playing",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.lyrics_rotating_background",
                    title = "Lyrics Background",
                    subtitle = "Uses the same background selected for Now Playing",
                    keywords = listOf(
                        "lyrics background motion", "lyrics rotating background", "lyrics fluid background",
                        "lyrics motion", "lyrics background"
                    ),
                    icon = Icons.Rounded.ScreenRotation,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Behavior & Display",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.fluid_beat_sync",
                    title = "Beat-Synced Fluid Motion",
                    subtitle = "Fluid artwork pulses and swirls in sync with musical beats",
                    keywords = listOf(
                        "beat synced fluid motion", "beat sync", "fluid motion", "beat pulse",
                        "fluid beat", "audio reactive", "fluid animation", "per beat",
                        "beat animation", "kick pulse", "music beat"
                    ),
                    icon = Icons.Rounded.MonitorHeart,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Now Playing",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.lyrics_provider",
                    title = "Lyrics Provider",
                    subtitle = "Choose preferred synced lyrics provider (LRCLIB, Apple Music, etc.)",
                    keywords = listOf(
                        "lyrics provider", "lrclib", "apple music", "synced lyrics source",
                        "lyrics engine", "lyrics fetcher"
                    ),
                    icon = Icons.Rounded.Article,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Lyrics",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.lyrics_offset",
                    title = "Lyrics Sync Offset",
                    subtitle = "Adjust timing offset in milliseconds to match lyrics with vocals",
                    keywords = listOf(
                        "lyrics offset", "lyrics sync", "delay lyrics", "early lyrics", "ms offset",
                        "timing", "sync adjustment", "vocals match"
                    ),
                    icon = Icons.Rounded.Timer,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Lyrics",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.lyrics_size",
                    title = "Lyrics Text Size",
                    subtitle = "Scale and resize lyrics font size across the player and full-screen views",
                    keywords = listOf(
                        "lyrics size", "lyrics font size", "font size", "text size", "resize lyrics",
                        "bigger lyrics", "smaller lyrics", "lyrics scale", "lyrics zoom"
                    ),
                    icon = Icons.Rounded.FormatSize,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Lyrics",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.lyrics_autohide",
                    title = "Hide Lyrics Buttons",
                    subtitle = "Idle time before the floating lyrics buttons fade out (2-10 s or Never)",
                    keywords = listOf(
                        "hide lyrics buttons", "auto hide", "idle", "fade out", "lyrics controls",
                        "font size button", "fullscreen button", "never", "seconds", "timeout"
                    ),
                    icon = Icons.Rounded.VisibilityOff,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Behavior & Display",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.translation_language",
                    title = "Translation Language",
                    subtitle = "Language the lyrics translate button turns songs into (blank follows the app language)",
                    keywords = listOf(
                        "translation language", "translate lyrics", "lyrics language", "romanization",
                        "romanize", "language of lyrics", "translate to", "lyrics translate"
                    ),
                    icon = Icons.Rounded.Translate,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Lyrics",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.always_romanize_lyrics",
                    title = "Always Romanize Lyrics",
                    subtitle = "Automatically show romanized lyrics when available",
                    keywords = listOf(
                        "always romanize", "permanent romanization", "romanize lyrics",
                        "romanization", "romaji", "pinyin", "transliteration", "lyrics"
                    ),
                    icon = Icons.Rounded.Abc,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.LYRICS,
                    section = "Lyrics",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.canvas_enabled",
                    title = "Canvas Video Backgrounds",
                    subtitle = "Looping visual canvas videos during playback like Spotify Canvas",
                    keywords = listOf(
                        "canvas", "video", "looping video", "spotify canvas", "video background",
                        "visualizer", "moving artwork"
                    ),
                    icon = Icons.Rounded.Videocam,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Canvas",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.canvas_full_bleed",
                    title = "Canvas Full Bleed",
                    subtitle = "Expand canvas video to fill entire screen behind controls",
                    keywords = listOf(
                        "canvas full bleed", "full screen canvas", "edge to edge", "immersion",
                        "canvas size", "fit screen"
                    ),
                    icon = Icons.Rounded.Fullscreen,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Canvas",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.canvas_gradient_blur",
                    title = "Gradient Blur on Canvas",
                    subtitle = "Blend canvas bottom into ambient background gradients",
                    keywords = listOf(
                        "canvas gradient blur", "canvas blur", "gradient blur", "hero canvas",
                        "ambient blur", "canvas edge to edge"
                    ),
                    icon = Icons.Rounded.Gradient,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Canvas",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "appearance.canvas_cellular",
                    title = "Canvas on Cellular Data",
                    subtitle = "Allow canvas video streaming over mobile and cellular networks",
                    keywords = listOf(
                        "canvas cellular", "mobile data", "canvas data saver", "lte", "5g",
                        "stream canvas mobile", "data usage"
                    ),
                    icon = Icons.Rounded.DataUsage,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.NOW_PLAYING,
                    section = "Canvas",
                    type = EntryType.TOGGLE,
                )
            )

            // ==========================================
            // TAB: YOUTUBE & SYNC
            // ==========================================
            add(
                SettingsEntry(
                    id = "youtube.account",
                    title = "YouTube Account Connection",
                    subtitle = "Connect or manage your Google / YouTube Music account",
                    keywords = listOf(
                        "youtube", "google account", "yt music", "login", "sign in", "oauth",
                        "connect youtube", "disconnect youtube", "account"
                    ),
                    icon = SettingsServiceGlyphs.YouTube,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.YOUTUBE,
                    section = "YouTube & Sync",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "youtube.sync",
                    title = "24/7 Library Sync",
                    subtitle = "Keep playlists and favorites continuously synced with YouTube Music",
                    keywords = listOf(
                        "youtube sync", "library sync", "cloud sync", "auto sync", "mirror playlists",
                        "24/7 sync", "background sync", "sync interval"
                    ),
                    icon = Icons.Rounded.CloudSync,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.YOUTUBE,
                    section = "YouTube & Sync",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "youtube.channel",
                    title = "YouTube Channel",
                    subtitle = "Switch between personal and brand channels linked to your account",
                    keywords = listOf(
                        "youtube channel", "brand account", "channel selector", "switch channel",
                        "yt profile", "sub channel"
                    ),
                    icon = Icons.Rounded.SwitchAccount,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.YOUTUBE,
                    section = "YouTube & Sync",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "youtube.select_playlists",
                    title = "Select Playlists to Sync",
                    subtitle = "Choose specific playlists to mirror with your YouTube Music account",
                    keywords = listOf(
                        "sync playlists", "playlist selection", "choose playlists", "mirror playlists",
                        "synced playlists", "filter sync"
                    ),
                    icon = Icons.Rounded.Checklist,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.YOUTUBE,
                    section = "YouTube & Sync",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "youtube.shown_playlists",
                    title = "Show / Hide Account Playlists",
                    subtitle = "Control which playlists from your YouTube account appear in LastWave",
                    keywords = listOf(
                        "show playlists", "hide playlists", "visibility", "account playlists",
                        "library visibility", "filter playlists"
                    ),
                    icon = Icons.Rounded.Visibility,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.YOUTUBE,
                    section = "YouTube & Sync",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "youtube.import",
                    title = "Import from YouTube Music",
                    subtitle = "Search, browse, or paste playlist links & IDs to import into library",
                    keywords = listOf(
                        "import youtube", "import playlist", "paste link", "yt import", "copy playlist",
                        "transfer youtube", "make local"
                    ),
                    icon = Icons.Rounded.MoveToInbox,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.YOUTUBE,
                    section = "YouTube & Sync",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "youtube.history",
                    title = "YouTube Music Listening History",
                    subtitle = "Record plays and scrobbles in your official YouTube Music history",
                    keywords = listOf(
                        "youtube history", "watch history", "yt history sync", "scrobble to youtube",
                        "listening history", "sync plays"
                    ),
                    icon = Icons.Rounded.History,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.YOUTUBE,
                    section = "YouTube & Sync",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "spotify.account",
                    title = "Connect Spotify Account",
                    subtitle = "Sign in to enable official Spotify Canvas video loops & library sync",
                    keywords = listOf(
                        "spotify", "spotify account", "connect spotify", "sp_dc", "spotify login",
                        "canvas login", "disconnect spotify", "logout spotify", "sign out"
                    ),
                    icon = Icons.Rounded.PlayCircle,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.primary },
                    parentTab = SettingsTab.SPOTIFY,
                    section = "Spotify",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "spotify.import",
                    title = "Your Spotify Playlists",
                    subtitle = "Import your Spotify playlists and Liked Songs into this app's library",
                    keywords = listOf(
                        "spotify playlist", "import playlist", "my playlists", "liked songs",
                        "spotify library", "import from spotify"
                    ),
                    icon = Icons.Rounded.PlaylistAdd,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.SPOTIFY,
                    section = "Spotify",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "spotify.canvas",
                    title = "Spotify Canvas (Looping background videos)",
                    subtitle = "Fetch and play Spotify's looping visual videos in background",
                    keywords = listOf(
                        "spotify canvas", "canvas", "video loop", "looping video", "moving background"
                    ),
                    icon = Icons.Rounded.SmartDisplay,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.SPOTIFY,
                    section = "Spotify",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "spotify.prefer_canvas",
                    title = "Prefer Spotify Canvas",
                    subtitle = "Ask Spotify first, before Apple Music and community artwork",
                    keywords = listOf(
                        "spotify canvas", "prefer", "priority", "first", "apple music"
                    ),
                    icon = Icons.Rounded.AutoAwesome,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.SPOTIFY,
                    section = "Spotify",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "spotify.recommendations",
                    title = "Recommendation provider",
                    subtitle = "Seed recommendations from YouTube Music or Spotify",
                    keywords = listOf(
                        "recommendation", "recommendations", "algorithm", "provider", "radio",
                        "discover", "mix", "mixes", "spotify recommendations", "youtube recommendations"
                    ),
                    icon = Icons.Rounded.AutoAwesome,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.SPOTIFY,
                    section = "Recommendations",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "spotify.token",
                    title = "Import sp_dc token",
                    subtitle = "Paste a session cookie from your browser instead of signing in here",
                    keywords = listOf(
                        "sp_dc", "cookie", "token", "paste", "import", "session", "spotify login"
                    ),
                    icon = Icons.Rounded.Key,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.SPOTIFY,
                    section = "Session Token",
                    type = EntryType.ACTION,
                )
            )

            // ==========================================
            // TAB: WEAR OS
            // ==========================================
            add(
                SettingsEntry(
                    id = "wear.devices",
                    title = "Connected watch",
                    subtitle = "View paired Wear OS watch status and sync",
                    keywords = listOf("wear", "wear os", "watch", "smartwatch", "galaxy watch", "pixel watch"),
                    icon = Icons.Rounded.Watch,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.INTEGRATIONS,
                    section = "Watch",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "wear.sync",
                    title = "Watch playlists",
                    subtitle = "Choose which phone playlists appear on the watch",
                    keywords = listOf("wear sync", "watch sync", "watch playlists"),
                    icon = Icons.Rounded.CloudSync,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.INTEGRATIONS,
                    section = "Sync",
                    type = EntryType.ACTION,
                )
            )

            // ==========================================
            // TAB: SCROBBLERS
            // ==========================================
            add(
                SettingsEntry(
                    id = "takeout.history_import",
                    title = "Import Google Takeout history",
                    subtitle = "Import YouTube Music listening history from a Takeout JSON or ZIP file",
                    keywords = listOf(
                        "google takeout", "takeout", "youtube music", "youtube history", "watch history",
                        "listening history", "import history", "json", "zip", "offline", "local statistics"
                    ),
                    icon = Icons.Rounded.History,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.SCROBBLERS,
                    section = "Transfer",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "scrobblers.stats_provider",
                    title = "Statistics provider",
                    subtitle = "Choose whether Statistics shows Local, Last.fm, ListenBrainz or Libre.fm",
                    keywords = listOf(
                        "statistics", "stats", "provider", "source", "local", "lastfm", "listenbrainz", "librefm"
                    ),
                    icon = Icons.Rounded.BarChart,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.SCROBBLERS,
                    section = "Statistics",
                    type = EntryType.ACTION,
                )
            )
            for ((id, name, description, terms) in listOf(
                listOf("listenbrainz.connect", "ListenBrainz", "Connect with your user token; optional compatible server", "listenbrainz token maloja koito self-hosted"),
                listOf("librefm.connect", "Libre.fm", "Connect with your username and password; optional GNU FM server", "librefm libre.fm gnu fm password self-hosted"),
            )) {
                add(
                    SettingsEntry(
                        id = id,
                        title = "$name Account Connection",
                        subtitle = description,
                        keywords = terms.split(" ") + listOf("scrobblers", "scrobble", "scrobbling", "connect", "login"),
                        icon = Icons.Rounded.Album,
                        iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                        iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                        parentTab = SettingsTab.SCROBBLERS,
                        section = "Scrobblers",
                        type = EntryType.ACTION,
                    )
                )
            }
            add(
                SettingsEntry(
                    id = "lastfm.connect",
                    title = "Last.fm Account Connection",
                    subtitle = "Connect Last.fm account for global scrobbling, loved tracks, and listening stats",
                    keywords = listOf(
                        "lastfm", "last.fm", "scrobble", "scrobbling", "login lastfm", "connect lastfm",
                        "auth", "stats", "loved tracks", "profile"
                    ),
                    icon = Icons.Rounded.Album,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.SCROBBLERS,
                    section = "Scrobblers",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "lastfm.api_credentials",
                    title = "Last.fm Custom API Credentials",
                    subtitle = "Configure custom Last.fm API key and secret to bypass shared rate limits",
                    keywords = listOf(
                        "lastfm api key", "custom api", "api secret", "developer key", "credentials",
                        "rate limit", "last.fm token"
                    ),
                    icon = Icons.Rounded.Code,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.SCROBBLERS,
                    section = "Scrobblers",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "discord.presence",
                    title = "Discord Rich Presence",
                    subtitle = "Show the playing track, quality and cover on your Discord profile",
                    keywords = listOf(
                        "discord", "rich presence", "discord rpc", "now playing discord",
                        "discord status", "listening to", "presence", "show what im playing"
                    ),
                    icon = SettingsServiceGlyphs.Discord,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.INTEGRATIONS,
                    section = "Services & Add-ons",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "discord.paused",
                    title = "Show When Paused",
                    subtitle = "Keep a Paused card on your Discord profile for up to 10 minutes",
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
                    title = "Home Layout & Sections",
                    subtitle = "Configure visible feeds, shelves, and quick access on the Home tab",
                    keywords = listOf(
                        "home layout", "home sections", "feed", "organize home", "shelves",
                        "customize library", "home screen layout"
                    ),
                    icon = Icons.Rounded.Dashboard,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.LIBRARY,
                    section = "Home & Organization",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "library.excluded_songs",
                    title = "Recommendation Exclusions",
                    subtitle = "Manage songs excluded from recommendations and smart mixes",
                    keywords = listOf(
                        "excluded songs", "recommendations", "blocked tracks", "hidden songs",
                        "don't recommend", "exclude from mixes", "reset exclusions"
                    ),
                    icon = Icons.Rounded.RestartAlt,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.LIBRARY,
                    section = "Home & Organization",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "library.podcasts",
                    title = "Podcasts",
                    subtitle = "Show or hide podcast shelves, show pages and episode search",
                    keywords = listOf(
                        "podcast", "podcasts", "shows", "episodes", "hide podcasts",
                        "youtube music podcasts", "episode search"
                    ),
                    icon = Icons.Rounded.Mic,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.LIBRARY,
                    section = "Content",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "library.import_yt",
                    title = "Import from YouTube Music",
                    subtitle = "Search, browse, or paste playlist links & IDs to import into library",
                    keywords = listOf(
                        "import youtube", "import playlist", "yt music import", "paste playlist url",
                        "transfer youtube playlists"
                    ),
                    icon = Icons.Rounded.MoveToInbox,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.LIBRARY,
                    section = "Imports & Addons",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "library.import_external",
                    title = "Import from Spotify / Apple Music",
                    subtitle = "Paste a public playlist URL from Spotify or Apple Music to transfer tracks",
                    keywords = listOf(
                        "import spotify", "import apple music", "transfer playlist", "spotify to lastwave",
                        "apple to lastwave", "playlist converter", "public link"
                    ),
                    icon = Icons.Rounded.Link,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.LIBRARY,
                    section = "Imports & Addons",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "library.import_file",
                    title = "Import Playlists from File (CSV / M3U)",
                    subtitle = "Import playlist files, CSV listening logs, or M3U/M3U8 playlists from storage",
                    keywords = listOf(
                        "import file", "csv", "m3u", "m3u8", "import local", "playlist file",
                        "local file import", "open playlist"
                    ),
                    icon = Icons.Rounded.FileDownload,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.LIBRARY,
                    section = "Imports & Addons",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "library.modules",
                    title = "Extensions & Modules",
                    subtitle = "Browse and configure modular plugins and extra features",
                    keywords = listOf(
                        "modules", "extensions", "plugins", "addons", "modularity", "extra features"
                    ),
                    icon = Icons.Rounded.Extension,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.LIBRARY,
                    section = "Imports & Addons",
                    type = EntryType.ACTION,
                )
            )

            // ==========================================
            // TAB: DATA & STORAGE
            // ==========================================
            for (share in listOf(true, false)) {
                add(
                    SettingsEntry(
                        id = if (share) "settings.share" else "settings.import",
                        title = if (share) "Share settings" else "Import settings",
                        subtitle = if (share) "Export preferences without accounts or playlists" else "Apply preferences from a .cplw file",
                        keywords = listOf("cplw", "preferences", "settings only", if (share) "export settings" else "load settings"),
                        icon = if (share) Icons.Rounded.Share else Icons.Rounded.FileDownload,
                        iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                        iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                        parentTab = SettingsTab.DATA_BACKUP,
                        section = "Settings only",
                        type = EntryType.ACTION,
                    )
                )
            }
            add(
                SettingsEntry(
                    id = "backup.create",
                    title = "Backup Settings & Playlists",
                    subtitle = "Export your local playlists, credentials, and app preferences to a JSON file",
                    keywords = listOf(
                        "backup", "export data", "save backup", "export json", "backup playlists",
                        "backup settings", "save configuration"
                    ),
                    icon = Icons.Rounded.Save,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.DATA_BACKUP,
                    section = "Backup & Restore",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "backup.restore",
                    title = "Restore from Backup",
                    subtitle = "Import a previously saved LastWave backup file to restore settings & playlists",
                    keywords = listOf(
                        "restore", "import backup", "recover data", "load backup", "restore playlists",
                        "restore settings", "json restore"
                    ),
                    icon = Icons.Rounded.Restore,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.DATA_BACKUP,
                    section = "Backup & Restore",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "backup.clear_all",
                    title = "Reset App & Clear All Data",
                    subtitle = "Remove credentials, playlists, cached audio, and reset all preferences",
                    keywords = listOf(
                        "clear all", "reset", "erase", "wipe data", "delete everything", "factory reset",
                        "danger", "remove data", "clear cache"
                    ),
                    icon = Icons.Rounded.Delete,
                    iconContainer = { MaterialTheme.colorScheme.errorContainer },
                    iconTint = { MaterialTheme.colorScheme.onErrorContainer },
                    parentTab = SettingsTab.DATA_BACKUP,
                    section = "Data Management",
                    type = EntryType.ACTION,
                )
            )

            // ==========================================
            // TAB: ABOUT & SYSTEM
            // ==========================================
            add(
                SettingsEntry(
                    id = "about.language",
                    title = "App Language",
                    subtitle = "Change app language (English, Spanish, Russian, and more)",
                    keywords = listOf(
                        "language", "locale", "translation", "english", "spanish", "russian",
                        "idioma", "sprache", "change language"
                    ),
                    icon = Icons.Rounded.Language,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.ABOUT,
                    section = "Language",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "about.telegram_support",
                    title = "Telegram Updates & Support",
                    subtitle = "Join @clashprojects on Telegram for app news, beta builds, and support",
                    keywords = listOf(
                        "telegram", "support", "community", "chat", "clashprojects", "help",
                        "updates channel", "news"
                    ),
                    icon = Icons.AutoMirrored.Rounded.Send,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.ABOUT,
                    section = "About & Community",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "about.discord_support",
                    title = "Discord Support",
                    subtitle = "Join our Discord community server for support and feedback",
                    keywords = listOf(
                        "discord", "community", "chat", "support", "feedback", "server", "discussion"
                    ),
                    icon = Icons.Rounded.Forum,
                    iconContainer = { MaterialTheme.colorScheme.tertiaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onTertiaryContainer },
                    parentTab = SettingsTab.ABOUT,
                    section = "About & Community",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "about.more_apps",
                    title = "More Apps from Clash Projects",
                    subtitle = "Join @MaterialYouApp on Telegram to discover other applications",
                    keywords = listOf(
                        "more apps", "material you app", "other apps", "clash projects", "developer"
                    ),
                    icon = Icons.Rounded.Widgets,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.ABOUT,
                    section = "About & Community",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "about.diagnostics",
                    title = "Export Diagnostics & Logs",
                    subtitle = "Export diagnostic report, crash logs, and hardware device info",
                    keywords = listOf(
                        "diagnostics", "logs", "crash logs", "debug info", "report issue", "bug report",
                        "troubleshooting", "system info"
                    ),
                    icon = Icons.Rounded.Troubleshoot,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.ABOUT,
                    section = "About & Community",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "about.crash_reporting",
                    title = "Crash reporting",
                    subtitle = "Crash reports and usage statistics",
                    keywords = listOf(
                        "crash reporting", "sentry", "error reports", "telemetry", "analytics", "usage statistics",
                        "privacy", "opt out", "bug report"
                    ),
                    icon = Icons.Rounded.BugReport,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.ABOUT,
                    section = "About & Community",
                    type = EntryType.TOGGLE,
                )
            )
            add(
                SettingsEntry(
                    id = "about.check_updates",
                    title = "Check for Updates",
                    subtitle = "Check GitHub releases for the latest version and changelog",
                    keywords = listOf(
                        "update", "check updates", "new version", "github releases", "changelog",
                        "download update", "latest release", "upgrade"
                    ),
                    icon = Icons.Rounded.SystemUpdate,
                    iconContainer = { MaterialTheme.colorScheme.primaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onPrimaryContainer },
                    parentTab = SettingsTab.ABOUT,
                    section = "About & Community",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "about.source_code",
                    title = "Open Source Code",
                    subtitle = "View repository at github.com/Clash-Projects/LastWave-native",
                    keywords = listOf(
                        "source code", "github", "open source", "repository", "gpl", "license",
                        "contribute", "git"
                    ),
                    icon = Icons.Rounded.Code,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.ABOUT,
                    section = "About & Community",
                    type = EntryType.ACTION,
                )
            )
            add(
                SettingsEntry(
                    id = "about.desktop_app",
                    title = "Download Desktop App",
                    subtitle = "View repository at github.com/Clash-Projects/LastWave-Desktop",
                    keywords = listOf(
                        "desktop", "pc", "windows", "mac", "linux", "electron", "github", "clash-projects",
                        "download"
                    ),
                    icon = Icons.Rounded.Download,
                    iconContainer = { MaterialTheme.colorScheme.secondaryContainer },
                    iconTint = { MaterialTheme.colorScheme.onSecondaryContainer },
                    parentTab = SettingsTab.ABOUT,
                    section = "About & Community",
                    type = EntryType.ACTION,
                )
            )
        }
    }
}
