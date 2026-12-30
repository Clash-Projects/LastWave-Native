package com.lastwave.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.lastwave.app.playback.haptics.MusicHapticsConfig
import com.lastwave.app.playback.haptics.MusicHapticsEngineMode
import com.lastwave.app.playback.haptics.MusicHapticsIntensity
import com.lastwave.app.playback.haptics.MusicHapticsMode
import dagger.hilt.android.qualifiers.ApplicationContext
import com.lastwave.app.ui.player.LyricsStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString

@Serializable
data class HttpAddonConfig(
    val id: String = java.util.UUID.randomUUID().toString(),
    val url: String = "",
    val name: String = "",
    val enabled: Boolean = true,
)

data class CacheClearHistory(
    val clearedAtEpochMs: Long = 0L,
    val freedBytes: Long = 0L,
)


/** Preferred lyrics source. Apple Music (syllable-synced) is the default:
 *  it is tried first and the app falls through to the rest automatically
 *  when it returns nothing. AUTO keeps the legacy behavior (race the
 *  word-sync providers, LRCLIB line-sync fallback). Provider names are
 *  proper nouns — no localization needed. */
enum class LyricsProvider(val id: String, val title: String, val subtitle: String) {
    AUTO("auto", "Auto", "Fastest word-sync wins, LRCLIB fallback"),
    LASTWAVE("lastwave", "LastWave Originals", "Word & line-synced lyrics from the official LastWave API"),
    LRC_RED("lrc_red", "lrc.red", "ISRC-indexed syllable TTML & LRC first"),
    APPLE_MUSIC("apple_music", "Apple Music", "Syllable-synced Apple Music lyrics first"),
    BETTER_LYRICS("better_lyrics", "BetterLyrics", "Word-synced lyrics first"),
    BETTER_LYRICS_PORTATO("better_lyrics_portato", "QQ Karaoke", "QQ Music karaoke word timings first"),
    KUGOU("kugou", "Kugou", "KRC word-synced lyrics first"),
    BINI_LYRICS("bini_lyrics", "Syllable-Sync", "Recording-matched syllable lyrics first"),
    LRCLIB("lrclib", "LRCLIB", "Line-synced community lyrics first"),
    LYRICS_PLUS("lyrics_plus", "LyricsPlus", "Syllable-synced on community mirrors first"),
    UNISON("unison", "Unison", "Community-submitted synced lyrics first"),
    YOUTUBE_CAPTIONS("youtube_captions", "YouTube Captions", "Timed captions from the playing video first"),
    YOUTUBE_MUSIC("youtube_music", "YouTube Music", "Time-synced & plain lyrics from the video's Lyrics tab first"),
    MEGALOBIZ("megalobiz", "Megalobiz", "Community line-synced LRC first"),
    SPOTIFY("spotify", "Spotify", "Spotify Color Lyrics time-synced lyrics first"),
    GENIUS("genius", "Genius", "Plain-text web catalogue, tried last"),
    YOULYPLUS("youlyplus", "YouLyPlus", "Word-synced lyrics with line and plain fallbacks"),
    NETEASE("netease", "NetEase", "Word-synced lyrics with line-synced fallback");

    val isWordProvider: Boolean get() =
        this == LASTWAVE || this == LRC_RED || this == APPLE_MUSIC || this == BETTER_LYRICS || this == KUGOU ||
            this == BINI_LYRICS || this == SPOTIFY ||
            this == BETTER_LYRICS_PORTATO || this == LYRICS_PLUS || this == UNISON ||
            this == YOUTUBE_CAPTIONS || this == YOUTUBE_MUSIC || this == MEGALOBIZ || this == GENIUS ||
            this == YOULYPLUS || this == NETEASE

    companion object {
        fun fromId(id: String?): LyricsProvider =
            entries.firstOrNull { it.id == id } ?: AUTO
    }
}

enum class RecommendationSource(val id: String, val titleRes: Int, val subtitleRes: Int) {
    YOUTUBE_MUSIC(
        "youtube_music",
        com.lastwave.app.R.string.recommendation_source_yt_music,
        com.lastwave.app.R.string.recommendation_source_yt_music_sub,
    ),
    SPOTIFY(
        "spotify",
        com.lastwave.app.R.string.recommendation_source_spotify,
        com.lastwave.app.R.string.recommendation_source_spotify_sub,
    );

    companion object {
        fun fromId(id: String?): RecommendationSource =
            entries.firstOrNull { it.id == id } ?: YOUTUBE_MUSIC
    }
}

/** Visual style for the player seekbar progress slider. */
enum class SeekbarStyle(val id: String) {
    DEFAULT("default"),
    WAVY("wavy"),
    WAVEFORM("waveform"),
    MATERIAL_EXPRESSIVE("material_expressive"),
    MINIMAL("minimal");

    companion object {
        fun fromId(id: String?, legacyWavyEnabled: Boolean?): SeekbarStyle {
            if (id != null) {
                return entries.firstOrNull { it.id == id }
                    ?: if (legacyWavyEnabled == true) WAVY else DEFAULT
            }
            return if (legacyWavyEnabled == true) WAVY else DEFAULT
        }
    }
}

/** Background visual style behind the Now Playing screen. */
enum class NowPlayingBackgroundStyle(val id: String, val title: String, val subtitle: String) {
    FLUID("fluid", "Fluid Artwork", "Animated swirling artwork colors"),
    STATIC_BLUR("static_blur", "Blurred Artwork", "Static blurred cover art with ambient glow"),
    MONET_DYNAMIC("monet_dynamic", "Monet Dynamic Color", "Material You Monet gradient backdrop"),
    SOLID("solid", "Solid Surface", "Artwork-derived Monet surface"),
    MONET_COLORS("monet_colors", "Monet Colors", "Dark Material You tonal colors");

    companion object {
        fun fromId(id: String?, legacyRotatingEnabled: Boolean?): NowPlayingBackgroundStyle {
            if (id != null) {
                return entries.firstOrNull { it.id == id }
                    ?: if (legacyRotatingEnabled == false) STATIC_BLUR else FLUID
            }
            return if (legacyRotatingEnabled == false) STATIC_BLUR else FLUID
        }
    }
}

enum class NowPlayingDesign(val id: String, val title: String, val subtitle: String) {
    IOS("ios", "iOS", "Open controls with filled transport symbols"),
    CLASSIC("classic", "Classic", "Wide play button with round skip buttons"),
    ORBIT("orbit", "Orbit", "Circular playback buttons with a bold center"),
    MOSAIC("mosaic", "Mosaic", "Asymmetric rounded playback buttons"),
    FOCUS("focus", "Focus", "Compact tonal playback buttons"),
    GALLERY("gallery", "Gallery", "Soft square playback buttons");

    fun visibleIn(iosTheme: Boolean) = this != IOS || iosTheme
    fun resolved(iosTheme: Boolean) = if (visibleIn(iosTheme)) this else CLASSIC

    companion object {
        fun fromId(id: String?): NowPlayingDesign = entries.firstOrNull { it.id == id } ?: CLASSIC
    }
}

/** Color source when Now Playing background uses Monet Dynamic Color. */
enum class NowPlayingMonetMode(val id: String, val title: String, val subtitle: String) {
    ARTWORK("artwork", "Song Artwork Monet", "Adapts dynamically to each song's cover art"),
    WALLPAPER("wallpaper", "System Wallpaper Monet", "Matches your device's Material You wallpaper palette"),
    CUSTOM("custom", "Custom Monet Color", "Generate a Material You palette from your chosen color");

    companion object {
        fun fromId(id: String?): NowPlayingMonetMode =
            entries.firstOrNull { it.id == id } ?: ARTWORK
    }
}

/** How a track reaches the selected streaming quality. Downgrades are always seamless. */
enum class HiResStart(val id: String, val title: String, val subtitle: String) {
    FAST("fast", "Fast start", "Start on Opus, then switch to your quality when ready"),
    DIRECT("direct", "Best quality first", "Wait up to 8 s for your quality, then Opus"),
    NEVER("never", "Never upgrade", "Keep the stream a song starts with");

    companion object {
        fun fromId(id: String?, legacyAutoUpgrade: Boolean?): HiResStart =
            entries.firstOrNull { it.id == id } ?: if (legacyAutoUpgrade == false) NEVER else DIRECT
    }
}

/** Output mode for 1-bit Direct Stream Digital (DSF / DFF) audio. */
enum class DsdOutputMode(val id: String, val title: String, val subtitle: String) {
    NATIVE(
        id = "native",
        title = "Native (DoP)",
        subtitle = "Bit-perfect 1-bit DSD stream via universal DoP v1.0 standard to supported USB DACs (bypasses DSP & EQ)",
    ),
    PCM(
        id = "pcm",
        title = "Convert to PCM",
        subtitle = "Decimates DSD to high-res 32-bit float PCM; compatible with all outputs and enables EQ & DSP",
    );

    companion object {
        fun fromId(id: String?): DsdOutputMode = entries.firstOrNull { it.id == id } ?: NATIVE
    }
}

/** Cellular-only streaming choice: adapt to the link and buffer, never above the Wi-Fi choice. */
const val CELLULAR_QUALITY_AUTO = 0
const val DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME = -2

/** Sentinel stored in Auto-save Liked quality to match whatever quality tier is currently playing. */
const val DOWNLOAD_QUALITY_MATCH_PLAYING = -3

/** Concrete quality tiers valid for downloads and auto-save overrides. */
internal val AUTO_SAVE_QUALITY_OVERRIDES = setOf(-1, 4, 5, 6, 7, 27, 28)

/** All allowed values for Auto-save Liked quality, including matching active playback. */
internal val AUTO_SAVE_QUALITIES = AUTO_SAVE_QUALITY_OVERRIDES + DOWNLOAD_QUALITY_MATCH_PLAYING

data class MiscSettings(
    /** When on, the app's accent color follows the dominant color of the
     *  currently-scrobbling track's artwork (Home's "now playing" track),
     *  updating live as that track changes. Falls back to the user's
     *  regular selected accent whenever nothing is playing or artwork
     *  colors can't be extracted — see ThemeRepository.updateNowPlayingArtwork. */
    val dynamicNowPlayingEnabled: Boolean = false,
    /** "Use Application Font" — on: the bundled Google Sans Flex variable
     *  font (see ui/theme/Type.kt); off: the device's own system font.
     *  Defaults on so the app ships with its own identity out of the box. */
    val useCustomFont: Boolean = true,
    /** Selected typeface from [AppFont]; defaults to [AppFont.GOOGLE_SANS_FLEX]. */
    val appFont: AppFont = AppFont.GOOGLE_SANS_FLEX,
    /** "Use Bold Font": on draws every piece of text, lyrics included, in a heavier weight. */
    val useBoldFont: Boolean = false,
    /** Scrolling a tab shrinks the nav bar to an icon pill with the mini player docked beside it. Off keeps the classic bar. */
    val collapsingNavBar: Boolean = true,
    /** When true, the player attempts to resolve and stream lossless / Hi-Res audio
     *  directly from lossless CDN when a high-confidence match exists. Falls back to YouTube Music. */
    val preferLosslessStreaming: Boolean = true,
    val hiResStart: HiResStart = HiResStart.DIRECT,
    /** When true, the player also queries installed provider modules in
     *  parallel with the addon; a module hit plays instantly on miss. */
    val preferProviderModules: Boolean = true,
    /** Preferred streaming quality when connected over Wi-Fi or Ethernet. */
    val wifiStreamingQuality: Int = 27,
    /** Streaming quality over cellular data; [CELLULAR_QUALITY_AUTO] adapts to the link. */
    val cellularStreamingQuality: Int = 5,
    /** Preferred quality preset for downloads (27: 24/192, 7: 24/96, 6: 16/44.1, 5: 320k, -1: YouTube Music). */
    val downloadQuality: Int = 27,
    /** Optional studio-clarity curve. On by default; Bit-Perfect disables it. */
    val isStudioMasterClarityEnabled: Boolean = true,
    /** Music opens up around the listener. Never on together with Bit-Perfect. */
    val spatialisation: Boolean = false,
    /** Clarity output preset index (0 Reference, 1 Speaker, 2 Headphone, 3 DAC). */
    val clarityPreset: Int = 0,
    /** When true, the clarity chain bypasses on multichannel/spatial sources. */
    val clarityAtmosBypass: Boolean = false,
    /** When true, completely bypasses DSP, EQ, tone effects, and software volume ducking for bit-exact audio. */
    val isBitPerfectEnabled: Boolean = false,
    /** Output mode for 1-bit DSD files (DSF / DFF): Native (DoP) or Convert to PCM. */
    val dsdOutputMode: DsdOutputMode = DsdOutputMode.NATIVE,
    /** System audio-effects mode (Settings -> Experimental). Off by default:
     *  when on, the app flattens its own DSP on mixer routes and publishes
     *  the audio session so external equalizer apps / OEM Dolby can process
     *  playback. Bypass routes (USB exclusive, bit-perfect) suspend it. */
    val systemEffectsMode: Boolean = false,
    /** When true, shows floating button now playing instead of the bottom mini player card (Settings -> Experimental). */
    val buttonNowPlayingEnabled: Boolean = false,
    val miniPlayerTimelineEnabled: Boolean = false,
    /** Opt-in: show the active synced lyric line above the progress bar on Now Playing. */
    val nowPlayingMiniLyricsEnabled: Boolean = false,
    /** When true, shows synced music video option in the Now Playing menu (Settings -> Experimental). On by default. */
    val musicVideoEnabled: Boolean = true,
    val showSongVideoSwitch: Boolean = true,
    val musicVideoFullBleed: Boolean = false,
    val nowPlayingDesign: NowPlayingDesign = NowPlayingDesign.CLASSIC,
    /** When true (default), shows AutoEQ and Parametric EQ card in Now Playing audio controls sheet. */
    val showAutoEqInVolumePanel: Boolean = true,
    val wordByWordLyrics: Boolean = true,
    /** When on, line-synced lyrics get estimated per-word timing so they still
     *  render a karaoke wipe. Estimation happens only in the UI layer and is
     *  never uploaded or saved as real word-synced data. Default on restores
     *  the v5.4.0 behaviour for line-synced sources. */
    val estimatedWordByWordLyrics: Boolean = true,
    /** Share found ISRCs and synced lyrics with the LastWave lyrics catalogue. */
    val contributeLyrics: Boolean = true,
    /** Preferred lyrics source (Settings -> Experimental -> Lyrics Provider).
     *  AUTO races all providers (fastest valid word-sync wins); an explicit
     *  pick is tried first with the rest as fallback. */
    val lyricsProvider: LyricsProvider = LyricsProvider.AUTO,
    /** Which service seeds recommendations (Settings -> Spotify). */
    val recommendationSource: RecommendationSource = RecommendationSource.YOUTUBE_MUSIC,
    /** Explicit provider selected for the Statistics tab (null = automatic connected account). */
    val statsProvider: String? = null,
    /** Whether Spotify account playlists & Liked Songs are shown in the Playlists library. */
    val spotifyPlaylistsSyncEnabled: Boolean = false,
    val lyricsOffsetMs: Long = 0L,
    /** Scale factor applied to lyrics font size across both modern and classic views.
     *  Default 1.0f (100%), clamped between 0.7f (70%) and 1.5f (150%). */
    val lyricsFontScale: Float = 1.0f,
    /** Synced and plain lyrics centred instead of following each row's singer side. */
    val lyricsCentered: Boolean = false,
    /** Blend the end of one queued track into the beginning of the next. */
    val crossfadeEnabled: Boolean = false,
    /** When the queue runs out, keep playing similar songs (radio). Off = stop at the end. */
    val autoplaySimilarEnabled: Boolean = true,
    /** Crossfade length in seconds; kept within the native settings slider range. */
    val crossfadeSeconds: Int = 5,
    /** Player seekbar visual style (Default, Wavy, Waveform). */
    val lyricsStyle: LyricsStyle = LyricsStyle.WAVE,
    val seekbarStyle: SeekbarStyle = SeekbarStyle.DEFAULT,
    /** Animated wavy seekbar in the player (kept for backward compatibility). */
    val wavySeekbarEnabled: Boolean = (seekbarStyle == SeekbarStyle.WAVY),
    val rotatingBackgroundEnabled: Boolean = true,
    /** Background visual style behind Now Playing. */
    val nowPlayingBackgroundStyle: NowPlayingBackgroundStyle = NowPlayingBackgroundStyle.FLUID,
    /** Enable glass in Now Playing over videos or Canvas independently of the app theme. */
    val nowPlayingMediaGlassEnabled: Boolean = false,
    /** Monet color source when Now Playing background uses Monet Dynamic Color. */
    val nowPlayingMonetMode: NowPlayingMonetMode = NowPlayingMonetMode.ARTWORK,
    /** Custom hex seed for Now Playing Monet Dynamic Color when [nowPlayingMonetMode] is CUSTOM. */
    val nowPlayingMonetColorHex: String = "#7C4DFF",
    /** When true, animates fluid rotating artwork in the lyrics background.
     *  When false (default), uses static blurred artwork background in the lyrics view. */
    val lyricsRotatingBackgroundEnabled: Boolean = false,
    /** When true (default), fluid background motion dynamically surges and pulses to musical beats.
     *  When false, fluid background moves at a steady constant speed. */
    val fluidBeatSyncEnabled: Boolean = false,
    /** When true, keeps the screen from turning off when the user has the lyrics view open. */
    val keepLyricsScreenAwake: Boolean = true,
    /** Seconds of inactivity before the floating lyrics buttons (font size,
     *  fullscreen) fade out on the Lyrics screen; 0 = Never. Default 5. */
    val lyricsButtonsAutoHideSeconds: Int = 5,
    /** Language the lyric translate button turns songs into, spelled as the
     *  translation service expects ("fr", "ja", "zh-TW"…). Blank = follow the
     *  app language. */
    val translationLanguage: String = "",
    /** When true, synced lyrics automatically show romanization when available. */
    val alwaysRomanizeLyrics: Boolean = false,
    /** When true (default), downloads fetch and save synced lyrics (.lrc companion files and embedded tags). */
    val downloadLyrics: Boolean = true,
    /** When true, automatically downloads played songs that are in Liked Songs. */
    val autoSaveLikedOnPlay: Boolean = false,
    /** Quality preset for auto-saved Liked Songs (-3 matches playing quality, else concrete tier). */
    val autoSaveLikedQuality: Int = DOWNLOAD_QUALITY_MATCH_PLAYING,
    /** Stable id for the last sort selected in the Library playlists tab. */
    val playlistSortMode: String = "DATE_DESC",
    /** Stable ids for the last sort selected on each Downloads tab. */
    val downloadSongSort: String = "recent",
    val downloadArtistSort: String = "name_az",
    val downloadAlbumSort: String = "title_az",
    /** In-app language override tag: "system" (default), "en", "tr", "zh-Hans". */
    val appLanguageTag: String = AppLanguage.SYSTEM.tag,
    /** Subfolder name under public Music/ where downloads are saved.
     *  Default "LastWave" -> Music/LastWave. Scoped storage (API 29+)
     *  forbids arbitrary paths, so only the leaf folder name is configurable. */
    val downloadFolder: String = DEFAULT_DOWNLOAD_FOLDER,
    /** User-chosen SAF tree Uri (ACTION_OPEN_DOCUMENT_TREE) for downloads,
     *  e.g. a folder on the SD card. Blank = default Music/<downloadFolder>.
     *  Persisted via takePersistableUriPermission so it survives reboots. */
    val downloadTreeUri: String = "",
    /** Subfolder layout under Music/<downloadFolder>/ (flat by default). */
    val downloadStructure: DownloadFolderStructure = DownloadFolderStructure.FLAT,
    /** When true, folder names use the album-artist tag when available (falls back to track artist). */
    val useAlbumArtistForFolders: Boolean = true,
    /** When true, folder names use only the primary artist (strips feat./collaborators). */
    val primaryArtistOnly: Boolean = true,
    /** User configured HTTP Addon URL (e.g. http://localhost:8787/a/<token>/). */
    val addonUrl: String = "",
    /** Display name discovered from the addon's manifest. */
    val addonName: String = "",
    /** When true, the addon is active for search, streaming, and downloads. */
    val addonEnabled: Boolean = true,
    /** Configured HTTP addons supporting multiple concurrent servers. */
    val httpAddons: List<HttpAddonConfig> = emptyList(),
    /** Built-in JioSaavn playback fallback. */
    val jioSaavnEnabled: Boolean = true,
    /** Several addons: ask them all at once (race) or one after another in list order. */
    val addonRace: Boolean = true,
    /** Ids of Home tab sections the user hid ([HomeSection.id]).
     *  Empty = everything visible. Unknown ids are dropped on read. */
    val hiddenHomeSections: Set<String> = DEFAULT_HIDDEN_HOME_SECTIONS,
    /** Titles of YouTube Music shelves the user hid. */
    val ytMusicHiddenSections: Set<String> = emptySet(),
    /** Custom order of YouTube Music shelves. */
    val ytMusicSectionsOrder: List<String> = emptyList(),
    /** Universal custom order of Home screen sections (internal and YouTube Music). */
    val homeSectionsOrder: List<String> = emptyList(),
    /** Pinned Home screen section IDs. */
    val pinnedHomeSections: Set<String> = emptySet(),
    /** When true, YouTube Music shelves not listed in Home sections are shown on Home. */
    val showUnlistedHomeShelves: Boolean = false,
    /** When true, Quick access tiles use the compact layout. */
    val compactQuickAccess: Boolean = false,
    /** When true, Animated Album Canvas motion video loops are displayed. */
    val canvasEnabled: Boolean = true,
    /** When true, portrait motion artwork is displayed edge-to-edge behind player controls. */
    val canvasFullBleed: Boolean = true,
    /** When true, canvas video loops melt into ambient background gradients with a bottom fade. */
    val canvasGradientBlurEnabled: Boolean = false,
    /** When true, canvas video loops may be fetched over cellular data. */
    val canvasOverCellular: Boolean = true,
    /** When false, podcast shelves, screens and episode search stay hidden.
     *  Existing progress is preserved so re-enabling resumes where you left off. */
    val podcastsEnabled: Boolean = true,
    /** When true (default), removing LastWave from Recents stops playback and
     *  tears down the playback service. When false, playback keeps running in
     *  the background after the task is removed. */
    val stopPlaybackOnTaskRemoved: Boolean = false,
    val pauseOnZeroVolume: Boolean = false,
    val persistentShuffle: Boolean = false,
    val suppressYouTubeLoginPrompt: Boolean = false,
    val hasDismissedJoinSupportPrompt: Boolean = false,
    /** Display name used in LastWave Jam sessions. */
    val jamDisplayName: String = "",
    /** Custom Jam WebSocket server URL. */
    val jamServerUrl: String = "wss://jam.clashgram.org/ws",
    /** Jam Room Mode default: "collaborative" or "host_only". */
    val jamRoomMode: String = "collaborative",
    /** Apple Music-style tactile rhythm synchronization. */
    val musicHapticsEnabled: Boolean = false,
    val musicHapticsMode: MusicHapticsMode = MusicHapticsMode.WHOLE_SONG,
    val musicHapticsIntensity: MusicHapticsIntensity = MusicHapticsIntensity.MEDIUM,
    val musicHapticsEngineMode: MusicHapticsEngineMode = MusicHapticsEngineMode.AUTO,
    val musicHapticsPauseOnBatterySaver: Boolean = true,
    /** When true, uses the classic card-based 3-dots song menu instead of the redesigned layout. */
    val useLegacyTrackMenu: Boolean = false,
    /** When true, enables blur effect behind and around song options menus. */
    val useMenuBlur: Boolean = true,
) {
    val enabledHttpAddons: List<HttpAddonConfig>
        get() = httpAddons.filter { it.enabled && it.url.isNotBlank() }
}

val MiscSettings.musicHapticsConfig: MusicHapticsConfig
    get() = MusicHapticsConfig(
        enabled = musicHapticsEnabled,
        mode = musicHapticsMode,
        intensity = musicHapticsIntensity,
        engineMode = musicHapticsEngineMode,
        pauseOnBatterySaver = musicHapticsPauseOnBatterySaver,
    )

val DEFAULT_HIDDEN_HOME_SECTIONS: Set<String> = setOf("quick_tiles", "taste_strip")

val DEFAULT_SECTION_ORDER: List<String> = listOf(
    "quick_dial",
    "infinite_radio",
    "quick_tiles",
    "taste_strip",
    "discover_new_music",
    "quick_picks",
    "because_you_listen_to",
    "fresh_finds",
    "yt:Fresh finds, old favorites",
    "preview_queues",
    "yt:Listen again",
    "jump_back_in",
    "yt:Forgotten favorites",
    "yt:Listen together",
    "yt:Mixes to explore",
    "spotlight_hero",
    "top_artists",
    "yt:Favourite to revisit",
    "heavy_rotation",
    "albums_in_rotation",
    "yt:Album for you",
    "new_releases",
    "yt:Cover and remixes",
    "yt:Recaps",
    "yt:Albums for you",
    "trending_charts",
    "yt:From the community",
    "yt:Heard in shorts",
    "yt:From your library",
    "mixed_for_you",
    "yt:Your daily discover",
    "yt:Featured playlist for you",
    "yt:Live performances",
    "podcast_shelf",
    "yt:Similar to",
    "yt:Music video for you",
    "yt:Trending songs for you",
    "yt:Energy boosters",
    "yt:Feel good",
    "yt:Workout",
    "yt:Relax",
    "yt:Focus",
    "yt:Commute",
    "yt:Party",
    "yt:Romance",
    "yt:Sleep",
)

/** Toggleable sections of the Home tab (see FeedScreen). Hero greeting and
 *  footer are structural; everything listed here can be hidden by the user.
 *  Titles are string resources so HomeSectionsScreen follows the app language. */
enum class HomeSection(val id: String, val titleRes: Int, val subtitleRes: Int) {
    HERO("hero", com.lastwave.app.R.string.home_section_hero_title, com.lastwave.app.R.string.home_section_hero_sub),
    HERO_GREETING("hero_greeting", com.lastwave.app.R.string.home_section_greeting_title, com.lastwave.app.R.string.home_section_greeting_sub),
    INFINITE_RADIO("infinite_radio", com.lastwave.app.R.string.home_section_infinite_radio_title, com.lastwave.app.R.string.home_section_infinite_radio_sub),
    QUICK_DIAL("quick_dial", com.lastwave.app.R.string.feed_quick_dial, com.lastwave.app.R.string.home_section_quick_dial_sub),
    QUICK_TILES("quick_tiles", com.lastwave.app.R.string.home_section_quick_tiles_title, com.lastwave.app.R.string.home_section_quick_tiles_sub),
    TASTE_STRIP("taste_strip", com.lastwave.app.R.string.home_section_taste_strip_title, com.lastwave.app.R.string.home_section_taste_strip_sub),
    DISCOVER_NEW_MUSIC("discover_new_music", com.lastwave.app.R.string.home_section_discover_title, com.lastwave.app.R.string.home_section_discover_sub),
    QUICK_PICKS("quick_picks", com.lastwave.app.R.string.home_section_quick_picks_title, com.lastwave.app.R.string.home_section_quick_picks_sub),
    BECAUSE_YOU_LISTEN_TO("because_you_listen_to", com.lastwave.app.R.string.home_section_because_title, com.lastwave.app.R.string.home_section_because_sub),
    FRESH_FINDS("fresh_finds", com.lastwave.app.R.string.home_section_fresh_title, com.lastwave.app.R.string.home_section_fresh_sub),
    JUMP_BACK_IN("jump_back_in", com.lastwave.app.R.string.home_section_jump_title, com.lastwave.app.R.string.home_section_jump_sub),
    MIXES("mixed_for_you", com.lastwave.app.R.string.home_section_mixes_title, com.lastwave.app.R.string.home_section_mixes_sub),
    SPOTLIGHT("spotlight_hero", com.lastwave.app.R.string.home_section_spotlight_title, com.lastwave.app.R.string.home_section_spotlight_sub),
    TOP_ARTISTS("top_artists", com.lastwave.app.R.string.home_section_artists_title, com.lastwave.app.R.string.home_section_artists_sub),
    HEAVY_ROTATION("heavy_rotation", com.lastwave.app.R.string.home_section_heavy_title, com.lastwave.app.R.string.home_section_heavy_sub),
    ALBUMS("albums_in_rotation", com.lastwave.app.R.string.home_section_albums_title, com.lastwave.app.R.string.home_section_albums_sub),
    CHARTS("trending_charts", com.lastwave.app.R.string.home_section_charts_title, com.lastwave.app.R.string.home_section_charts_sub),
    NEW_RELEASES("new_releases", com.lastwave.app.R.string.home_section_releases_title, com.lastwave.app.R.string.home_section_releases_sub),
    PODCASTS("podcast_shelf", com.lastwave.app.R.string.home_section_podcasts_title, com.lastwave.app.R.string.home_section_podcasts_sub);

    companion object {
        fun fromId(id: String?): HomeSection? =
            entries.firstOrNull { it.id == id }
    }
}

/** Subfolder layout for downloaded tracks under Music/<downloadFolder>/.
 *  Titles are string resources; [example] stays raw (filesystem paths are universal). */
enum class DownloadFolderStructure(val id: String, val titleRes: Int, val example: String, val shortLabelRes: Int) {
    FLAT("flat", com.lastwave.app.R.string.dl_struct_flat_title, "Music/<dir>/song.flac", com.lastwave.app.R.string.dl_struct_flat_short),
    ARTIST_ALBUM("artist_album", com.lastwave.app.R.string.dl_struct_artist_album_title, "Artist/Album/", com.lastwave.app.R.string.dl_struct_artist_album_short),
    ARTIST_YEAR_ALBUM("artist_year_album", com.lastwave.app.R.string.dl_struct_artist_year_album_title, "Artist/[2025] Album/", com.lastwave.app.R.string.dl_struct_artist_year_album_short),
    ALBUM_ONLY("album_only", com.lastwave.app.R.string.dl_struct_album_only_title, "Album/", com.lastwave.app.R.string.dl_struct_album_only_short),
    YEAR_ALBUM("year_album", com.lastwave.app.R.string.dl_struct_year_album_title, "[2025] Album/", com.lastwave.app.R.string.dl_struct_year_album_short),
    ARTIST_ALBUM_SINGLES("artist_album_singles", com.lastwave.app.R.string.dl_struct_artist_album_singles_title, "Artist/Album/ and Artist/Singles/", com.lastwave.app.R.string.dl_struct_artist_album_singles_short),
    ARTIST_ALBUM_SINGLES_FLAT("artist_album_singles_flat", com.lastwave.app.R.string.dl_struct_artist_album_singles_flat_title, "Artist/Album/ and Artist/song.flac", com.lastwave.app.R.string.dl_struct_artist_album_singles_flat_short);

    companion object {
        fun fromId(id: String?): DownloadFolderStructure =
            entries.firstOrNull { it.id == id } ?: FLAT
    }
}

/** Default subfolder under Music/ for offline tracks (Music/LastWave). */
const val DEFAULT_DOWNLOAD_FOLDER = "LastWave"

/** Sanitize a user-entered download folder to a safe single path segment:
 *  no separators, no traversal, max 40 chars, fallback to default. */
fun sanitizeDownloadFolderName(raw: String?): String {
    var name = raw?.trim().orEmpty()
    // Prevent path traversal: keep only the last segment.
    name = name.split('/', '\\').lastOrNull()?.trim().orEmpty()
    name = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trim('.', '_').trim()
    if (name.length > 40) name = name.take(40).trim()
    if (name.isBlank() || name == "." || name == "..") return DEFAULT_DOWNLOAD_FOLDER
    return name
}

/** Clamps the lyrics-buttons auto-hide delay: 0 keeps "Never", everything
 *  else is forced into the offered 2..10 second range, null = 5 s default. */
fun sanitizeLyricsButtonsAutoHideSeconds(raw: Int?): Int = when {
    raw == null -> 5
    raw == 0 -> 0
    else -> raw.coerceIn(2, 10)
}

/** Small dedicated prefs object for settings that don't fit ThemePreferences
 *  or SessionPreferences semantically — shares the app's single DataStore. */
@Singleton
class SettingsPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @ApplicationContext private val appContext: Context,
) {
    internal suspend fun claimPlayNextTip(): Boolean {
        var claimed = false
        dataStore.edit { prefs ->
            val seen = prefs[Keys.PLAY_NEXT_TIPS] ?: 0
            if (seen < PLAY_NEXT_TIP_LIMIT) {
                prefs[Keys.PLAY_NEXT_TIPS] = seen + 1
                claimed = true
            }
        }
        return claimed
    }

    internal suspend fun dismissPlayNextTip() {
        dataStore.edit { it[Keys.PLAY_NEXT_TIPS] = PLAY_NEXT_TIP_LIMIT }
    }

    private object Keys {
        val PLAY_NEXT_TIPS = intPreferencesKey("lw_play_next_tip_impressions")
        val DYNAMIC_NOW_PLAYING = booleanPreferencesKey("lw_dynamic_now_playing")
        val USE_CUSTOM_FONT = booleanPreferencesKey("lw_use_custom_font")
        val APP_FONT = stringPreferencesKey("lw_app_font")
        val USE_BOLD_FONT = booleanPreferencesKey("lw_use_bold_font")
        val COLLAPSING_NAV_BAR = booleanPreferencesKey("lw_collapsing_nav_bar")
        val PREFER_LOSSLESS_STREAMING = booleanPreferencesKey("lw_prefer_lossless_streaming")
        /** Legacy on/off toggle; read once to seed [HI_RES_START]. */
        val AUTO_UPGRADE_HI_RES = booleanPreferencesKey("lw_auto_upgrade_hi_res")
        val HI_RES_START = stringPreferencesKey("lw_hi_res_start")
        val PREFER_PROVIDER_MODULES = booleanPreferencesKey("lw_prefer_provider_modules")
        val LOSSLESS_QUALITY = intPreferencesKey("lw_lossless_quality")
        val WIFI_STREAMING_QUALITY = intPreferencesKey("lw_wifi_streaming_quality")
        val CELLULAR_STREAMING_QUALITY = intPreferencesKey("lw_cellular_streaming_quality")
        val DOWNLOAD_QUALITY = intPreferencesKey("lw_download_quality")
        val MUSIC_ENHANCER = booleanPreferencesKey("lw_music_enhancer")
        val SPATIALISATION = booleanPreferencesKey("lw_spatialisation")
        val CLARITY_PRESET = intPreferencesKey("lw_clarity_preset")
        val CLARITY_ATMOS_BYPASS = booleanPreferencesKey("lw_clarity_atmos_bypass")
        val BIT_PERFECT_ENABLED = booleanPreferencesKey("lw_bit_perfect_enabled")
        val DSD_OUTPUT_MODE = stringPreferencesKey("lw_dsd_output_mode")
        val WORD_BY_WORD_LYRICS = booleanPreferencesKey("lw_word_by_word_lyrics")
        val ESTIMATED_WORD_BY_WORD_LYRICS = booleanPreferencesKey("lw_estimated_word_by_word_lyrics")
        val CONTRIBUTE_LYRICS = booleanPreferencesKey("lw_contribute_lyrics")
        val LYRICS_PROVIDER = stringPreferencesKey("lw_lyrics_provider")
        val RECOMMENDATION_SOURCE = stringPreferencesKey("lw_recommendation_source")
        val STATS_PROVIDER = stringPreferencesKey("lw_stats_provider")
        val SPOTIFY_PLAYLISTS_SYNC_ENABLED = booleanPreferencesKey("lw_spotify_playlists_sync_enabled")
        val LYRICS_OFFSET_MS = longPreferencesKey("lw_lyrics_offset_ms")
        val QUICK_PLAYLIST_ID = longPreferencesKey("lw_quick_playlist_id")
        val QUICK_PLAYLIST_COUNTS = stringPreferencesKey("lw_quick_playlist_counts")
        val LYRICS_FONT_SCALE = floatPreferencesKey("lw_lyrics_font_scale")
        val LYRICS_CENTERED = booleanPreferencesKey("lw_lyrics_centered")
        val APP_VOLUME = floatPreferencesKey("lw_app_volume")
        val APP_VOLUME_CAST_FIX_DONE = booleanPreferencesKey("lw_app_volume_cast_fix_done")
        val CROSSFADE_ENABLED = booleanPreferencesKey("lw_crossfade_enabled")
        val AUTOPLAY_SIMILAR_ENABLED = booleanPreferencesKey("lw_autoplay_similar_enabled")
        val CROSSFADE_SECONDS = intPreferencesKey("lw_crossfade_seconds")
        val LYRICS_STYLE = stringPreferencesKey("lw_lyrics_style")
        val SEEKBAR_STYLE = stringPreferencesKey("lw_seekbar_style")
        val WAVY_SEEKBAR_ENABLED = booleanPreferencesKey("lw_wavy_seekbar_enabled")
        val ROTATING_BACKGROUND_ENABLED = booleanPreferencesKey("lw_rotating_background_enabled")
        val LYRICS_ROTATING_BACKGROUND_ENABLED = booleanPreferencesKey("lw_lyrics_rotating_background_enabled")
        val FLUID_BEAT_SYNC_ENABLED = booleanPreferencesKey("lw_fluid_beat_sync_enabled")
        val KEEP_LYRICS_SCREEN_AWAKE = booleanPreferencesKey("lw_keep_lyrics_screen_awake")
        val LYRICS_BUTTONS_AUTO_HIDE_SECONDS = intPreferencesKey("lw_lyrics_buttons_auto_hide_seconds")
        val TRANSLATION_LANGUAGE = stringPreferencesKey("lw_translation_language")
        val ALWAYS_ROMANIZE_LYRICS = booleanPreferencesKey("lw_always_romanize_lyrics")
        val DOWNLOAD_LYRICS = booleanPreferencesKey("lw_download_lyrics")
        val AUTO_SAVE_LIKED_ON_PLAY = booleanPreferencesKey("lw_auto_save_liked_on_play")
        val AUTO_SAVE_LIKED_QUALITY = intPreferencesKey("lw_auto_save_liked_quality")
        val DOWNLOAD_SONG_SORT = stringPreferencesKey("lw_download_song_sort")
        val PLAYLIST_SORT_MODE = stringPreferencesKey("lw_playlist_sort_mode")
        val NOW_PLAYING_BG_STYLE = stringPreferencesKey("lw_now_playing_bg_style")
        val NOW_PLAYING_MEDIA_GLASS_ENABLED = booleanPreferencesKey("lw_now_playing_media_glass_enabled")
        val NOW_PLAYING_MONET_MODE = stringPreferencesKey("lw_now_playing_monet_mode")
        val NOW_PLAYING_MONET_COLOR = stringPreferencesKey("lw_now_playing_monet_color")
        val DOWNLOAD_ARTIST_SORT = stringPreferencesKey("lw_download_artist_sort")
        val DOWNLOAD_ALBUM_SORT = stringPreferencesKey("lw_download_album_sort")
        val APP_LANGUAGE = stringPreferencesKey("lw_app_language")
        val DOWNLOAD_FOLDER = stringPreferencesKey("lw_download_folder")
        val DOWNLOAD_TREE_URI = stringPreferencesKey("lw_download_tree_uri")
        val DOWNLOAD_STRUCTURE = stringPreferencesKey("lw_download_structure")
        val STORAGE_CACHE_LIMIT_MB = intPreferencesKey("lw_storage_cache_limit_mb")
        val STORAGE_CACHE_LAST_CLEAR_AT = longPreferencesKey("lw_storage_cache_last_clear_at")
        val STORAGE_CACHE_LAST_CLEAR_FREED_BYTES = longPreferencesKey("lw_storage_cache_last_clear_freed_bytes")
        val SYSTEM_EFFECTS_MODE = booleanPreferencesKey("lw_system_effects_mode")
        val BUTTON_NOW_PLAYING_ENABLED = booleanPreferencesKey("lw_button_now_playing_enabled")
        val MINI_PLAYER_TIMELINE_ENABLED = booleanPreferencesKey("lw_mini_player_timeline_enabled")
        val NOW_PLAYING_MINI_LYRICS_ENABLED = booleanPreferencesKey("lw_now_playing_mini_lyrics_enabled")
        val MUSIC_VIDEO_ENABLED = booleanPreferencesKey("lw_music_video_enabled")
        val SHOW_SONG_VIDEO_SWITCH = booleanPreferencesKey("lw_show_song_video_switch")
        val MUSIC_VIDEO_FULL_BLEED = booleanPreferencesKey("lw_music_video_full_bleed")
        val NOW_PLAYING_DESIGN = stringPreferencesKey("lw_now_playing_design")
        val SHOW_AUTO_EQ_IN_VOLUME_PANEL = booleanPreferencesKey("lw_show_auto_eq_in_volume_panel")
        val USE_ALBUM_ARTIST_FOLDERS = booleanPreferencesKey("lw_use_album_artist_folders")
        val PRIMARY_ARTIST_ONLY = booleanPreferencesKey("lw_primary_artist_only")
        val HIDDEN_HOME_SECTIONS = stringSetPreferencesKey("lw_hidden_home_sections")
        val YT_MUSIC_HIDDEN_SECTIONS = stringSetPreferencesKey("lw_yt_music_hidden_sections")
        val YT_MUSIC_SECTIONS_ORDER = stringPreferencesKey("lw_yt_music_sections_order")
        val HOME_SECTIONS_ORDER = stringPreferencesKey("lw_home_sections_order")
        val PINNED_HOME_SECTIONS = stringSetPreferencesKey("lw_pinned_home_sections")
        val SHOW_UNLISTED_HOME_SHELVES = booleanPreferencesKey("lw_show_unlisted_home_shelves")
        val COMPACT_QUICK_ACCESS = booleanPreferencesKey("lw_compact_quick_access")
        val HOME_SECTIONS_DEFAULTS_V2_APPLIED = booleanPreferencesKey("lw_home_sections_defaults_v2_applied")
        val ADDON_URL = stringPreferencesKey("lw_addon_url")
        val ADDON_NAME = stringPreferencesKey("lw_addon_name")
        val ADDON_ENABLED = booleanPreferencesKey("lw_addon_enabled")
        val HTTP_ADDONS_JSON = stringPreferencesKey("lw_http_addons_json")
        val JIOSAAVN_ENABLED = booleanPreferencesKey("lw_jiosaavn_enabled")
        val ADDON_RACE = booleanPreferencesKey("lw_addon_race")
        val CANVAS_ENABLED = booleanPreferencesKey("lw_canvas_enabled")
        val CANVAS_FULL_BLEED = booleanPreferencesKey("lw_canvas_full_bleed")
        val CANVAS_GRADIENT_BLUR_ENABLED = booleanPreferencesKey("lw_canvas_gradient_blur_enabled")
        val CANVAS_OVER_CELLULAR = booleanPreferencesKey("lw_canvas_over_cellular")
        val LIKED_SONGS_LOCAL_ONLY = stringPreferencesKey("lw_liked_songs_local_only")
        val PODCASTS_ENABLED = booleanPreferencesKey("lw_podcasts_enabled")
        val WATCH_SYNCED_PLAYLIST_IDS = stringSetPreferencesKey("lw_watch_synced_playlist_ids")
        val STOP_PLAYBACK_ON_TASK_REMOVED = booleanPreferencesKey("lw_stop_playback_on_task_removed")
        val PAUSE_ON_ZERO_VOLUME = booleanPreferencesKey("lw_pause_on_zero_volume")
        val PERSISTENT_SHUFFLE = booleanPreferencesKey("persistent_shuffle")
        val SUPPRESS_YOUTUBE_LOGIN_PROMPT = booleanPreferencesKey("lw_suppress_youtube_login_prompt")
        val HAS_DISMISSED_JOIN_SUPPORT_PROMPT = booleanPreferencesKey("lw_has_dismissed_join_support_prompt")
        val JAM_DISPLAY_NAME = stringPreferencesKey("lw_jam_display_name")
        val JAM_SERVER_URL = stringPreferencesKey("lw_jam_server_url")
        val JAM_ROOM_MODE = stringPreferencesKey("lw_jam_room_mode")
        val MUSIC_HAPTICS_ENABLED = booleanPreferencesKey("lw_music_haptics_enabled")
        val MUSIC_HAPTICS_MODE = stringPreferencesKey("lw_music_haptics_mode")
        val MUSIC_HAPTICS_INTENSITY = stringPreferencesKey("lw_music_haptics_intensity")
        val MUSIC_HAPTICS_ENGINE_MODE = stringPreferencesKey("lw_music_haptics_engine_mode")
        val MUSIC_HAPTICS_BATTERY_SAVER = booleanPreferencesKey("lw_music_haptics_battery_saver")
        val USE_LEGACY_TRACK_MENU = booleanPreferencesKey("lw_use_legacy_track_menu")
        val USE_MENU_BLUR = booleanPreferencesKey("lw_use_menu_blur")
    }

    val settings: Flow<MiscSettings> = dataStore.data
        .recoverPreferences("SettingsPreferences")
        .map { p ->
            val rawAddonsJson = p.readSafely(Keys.HTTP_ADDONS_JSON)
            val parsedAddons = if (!rawAddonsJson.isNullOrBlank()) {
                runCatching {
                    Json { ignoreUnknownKeys = true; isLenient = true }.decodeFromString<List<HttpAddonConfig>>(rawAddonsJson)
                }.getOrDefault(emptyList())
            } else emptyList()

            val legacyUrl = p.readSafely(Keys.ADDON_URL)?.trim().orEmpty()
            val legacyName = p.readSafely(Keys.ADDON_NAME)?.trim().orEmpty()
            val legacyEnabled = p.readSafely(Keys.ADDON_ENABLED) ?: true

            val resolvedAddons = when {
                parsedAddons.isNotEmpty() -> parsedAddons
                legacyUrl.isNotBlank() -> listOf(
                    HttpAddonConfig(
                        id = "default_legacy",
                        url = legacyUrl,
                        name = legacyName.ifBlank { "HTTP Addon" },
                        enabled = legacyEnabled
                    )
                )
                else -> emptyList()
            }
            val primaryAddon = resolvedAddons.firstOrNull { it.enabled } ?: resolvedAddons.firstOrNull()

            val resolvedUseCustomFont = p.readSafely(Keys.USE_CUSTOM_FONT) ?: true
            val resolvedAppFont = AppFont.fromId(p.readSafely(Keys.APP_FONT), resolvedUseCustomFont)

            MiscSettings(
                dynamicNowPlayingEnabled = p.readSafely(Keys.DYNAMIC_NOW_PLAYING) ?: false,
                useCustomFont = resolvedAppFont != AppFont.SYSTEM,
                appFont = resolvedAppFont,
                useBoldFont = p.readSafely(Keys.USE_BOLD_FONT) ?: false,
                collapsingNavBar = p.readSafely(Keys.COLLAPSING_NAV_BAR) ?: true,
                preferLosslessStreaming = p.readSafely(Keys.PREFER_LOSSLESS_STREAMING) ?: true,
                hiResStart = HiResStart.fromId(p.readSafely(Keys.HI_RES_START), p.readSafely(Keys.AUTO_UPGRADE_HI_RES)),
                preferProviderModules = p.readSafely(Keys.PREFER_PROVIDER_MODULES) ?: true,
                wifiStreamingQuality = p.readSafely(Keys.WIFI_STREAMING_QUALITY)
                    ?.let(::normalizeStreamingQuality)
                    ?: p.readSafely(Keys.LOSSLESS_QUALITY)?.let(::normalizeStreamingQuality)
                    ?: 27,
                cellularStreamingQuality = p.readSafely(Keys.CELLULAR_STREAMING_QUALITY)
                    ?.let { it.takeIf { q -> q == CELLULAR_QUALITY_AUTO } ?: normalizeStreamingQuality(it) }
                    ?: p.readSafely(Keys.LOSSLESS_QUALITY)?.let(::normalizeStreamingQuality)
                    ?: 5,
                downloadQuality = p.readSafely(Keys.DOWNLOAD_QUALITY)?.takeIf { it in DOWNLOAD_QUALITIES } ?: 27,
                systemEffectsMode = p.readSafely(Keys.SYSTEM_EFFECTS_MODE) ?: false,
                buttonNowPlayingEnabled = p.readSafely(Keys.BUTTON_NOW_PLAYING_ENABLED) ?: false,
                miniPlayerTimelineEnabled = p.readSafely(Keys.MINI_PLAYER_TIMELINE_ENABLED) ?: false,
                nowPlayingMiniLyricsEnabled = p.readSafely(Keys.NOW_PLAYING_MINI_LYRICS_ENABLED) ?: false,
                musicVideoEnabled = p.readSafely(Keys.MUSIC_VIDEO_ENABLED) ?: true,
                showSongVideoSwitch = p.readSafely(Keys.SHOW_SONG_VIDEO_SWITCH) ?: true,
                musicVideoFullBleed = p.readSafely(Keys.MUSIC_VIDEO_FULL_BLEED) ?: false,
                nowPlayingDesign = NowPlayingDesign.fromId(p.readSafely(Keys.NOW_PLAYING_DESIGN)),
                showAutoEqInVolumePanel = p.readSafely(Keys.SHOW_AUTO_EQ_IN_VOLUME_PANEL) ?: true,
                isStudioMasterClarityEnabled = p.readSafely(Keys.MUSIC_ENHANCER) ?: true,
                spatialisation = p.readSafely(Keys.SPATIALISATION) ?: false,
                // Clarity is a single on/off again: always the Reference curve, never bypassed on spatial.
                clarityPreset = 0,
                clarityAtmosBypass = false,
                isBitPerfectEnabled = p.readSafely(Keys.BIT_PERFECT_ENABLED) ?: false,
                dsdOutputMode = DsdOutputMode.fromId(p.readSafely(Keys.DSD_OUTPUT_MODE)),
                wordByWordLyrics = p.readSafely(Keys.WORD_BY_WORD_LYRICS) ?: true,
                estimatedWordByWordLyrics = p.readSafely(Keys.ESTIMATED_WORD_BY_WORD_LYRICS) ?: true,
                contributeLyrics = p.readSafely(Keys.CONTRIBUTE_LYRICS) ?: true,
                lyricsProvider = LyricsProvider.fromId(p.readSafely(Keys.LYRICS_PROVIDER)),
                recommendationSource = RecommendationSource.fromId(p.readSafely(Keys.RECOMMENDATION_SOURCE)),
                statsProvider = p.readSafely(Keys.STATS_PROVIDER)?.takeIf { it.isNotBlank() },
                spotifyPlaylistsSyncEnabled = p.readSafely(Keys.SPOTIFY_PLAYLISTS_SYNC_ENABLED) ?: false,
                lyricsOffsetMs = (p.readSafely(Keys.LYRICS_OFFSET_MS) ?: 0L).coerceIn(-10000L, 10000L),
                lyricsFontScale = (p.readSafely(Keys.LYRICS_FONT_SCALE) ?: 1.0f).coerceIn(0.7f, 1.5f),
                lyricsCentered = p.readSafely(Keys.LYRICS_CENTERED) ?: false,
                crossfadeEnabled = p.readSafely(Keys.CROSSFADE_ENABLED) ?: false,
                autoplaySimilarEnabled = p.readSafely(Keys.AUTOPLAY_SIMILAR_ENABLED) ?: true,
                crossfadeSeconds = (p.readSafely(Keys.CROSSFADE_SECONDS) ?: 5).coerceIn(1, 12),
                lyricsStyle = LyricsStyle.fromId(p.readSafely(Keys.LYRICS_STYLE)),
                seekbarStyle = SeekbarStyle.fromId(p.readSafely(Keys.SEEKBAR_STYLE), p.readSafely(Keys.WAVY_SEEKBAR_ENABLED)),
                wavySeekbarEnabled = SeekbarStyle.fromId(p.readSafely(Keys.SEEKBAR_STYLE), p.readSafely(Keys.WAVY_SEEKBAR_ENABLED)) == SeekbarStyle.WAVY,
                rotatingBackgroundEnabled = NowPlayingBackgroundStyle.fromId(
                    p.readSafely(Keys.NOW_PLAYING_BG_STYLE),
                    p.readSafely(Keys.ROTATING_BACKGROUND_ENABLED),
                ) == NowPlayingBackgroundStyle.FLUID,
                nowPlayingBackgroundStyle = NowPlayingBackgroundStyle.fromId(
                    p.readSafely(Keys.NOW_PLAYING_BG_STYLE),
                    p.readSafely(Keys.ROTATING_BACKGROUND_ENABLED),
                ),
                nowPlayingMonetMode = NowPlayingMonetMode.fromId(p.readSafely(Keys.NOW_PLAYING_MONET_MODE)),
                nowPlayingMediaGlassEnabled = p.readSafely(Keys.NOW_PLAYING_MEDIA_GLASS_ENABLED) ?: false,
                nowPlayingMonetColorHex = p.readSafely(Keys.NOW_PLAYING_MONET_COLOR)
                    ?.takeIf { it.isNotBlank() } ?: "#7C4DFF",
                lyricsRotatingBackgroundEnabled = p.readSafely(Keys.LYRICS_ROTATING_BACKGROUND_ENABLED) ?: false,
                fluidBeatSyncEnabled = p.readSafely(Keys.FLUID_BEAT_SYNC_ENABLED) ?: false,
                keepLyricsScreenAwake = p.readSafely(Keys.KEEP_LYRICS_SCREEN_AWAKE) ?: true,
                lyricsButtonsAutoHideSeconds =
                    sanitizeLyricsButtonsAutoHideSeconds(p.readSafely(Keys.LYRICS_BUTTONS_AUTO_HIDE_SECONDS)),
                translationLanguage = p.readSafely(Keys.TRANSLATION_LANGUAGE)?.trim().orEmpty(),
                alwaysRomanizeLyrics = p.readSafely(Keys.ALWAYS_ROMANIZE_LYRICS) ?: false,
                downloadLyrics = p.readSafely(Keys.DOWNLOAD_LYRICS) ?: true,
                autoSaveLikedOnPlay = p.readSafely(Keys.AUTO_SAVE_LIKED_ON_PLAY) ?: false,
                autoSaveLikedQuality = p.readSafely(Keys.AUTO_SAVE_LIKED_QUALITY)
                    ?.takeIf { it in AUTO_SAVE_QUALITIES } ?: DOWNLOAD_QUALITY_MATCH_PLAYING,
                playlistSortMode = p.readSafely(Keys.PLAYLIST_SORT_MODE) ?: "DATE_DESC",
                downloadSongSort = p.readSafely(Keys.DOWNLOAD_SONG_SORT) ?: "recent",
                downloadArtistSort = p.readSafely(Keys.DOWNLOAD_ARTIST_SORT) ?: "name_az",
                downloadAlbumSort = p.readSafely(Keys.DOWNLOAD_ALBUM_SORT) ?: "title_az",
                appLanguageTag = AppLanguage.fromTag(p.readSafely(Keys.APP_LANGUAGE)).tag,
                downloadFolder = sanitizeDownloadFolderName(p.readSafely(Keys.DOWNLOAD_FOLDER)),
                downloadTreeUri = p.readSafely(Keys.DOWNLOAD_TREE_URI)?.takeIf { it.isNotBlank() }.orEmpty(),
                downloadStructure = DownloadFolderStructure.fromId(p.readSafely(Keys.DOWNLOAD_STRUCTURE)),
                useAlbumArtistForFolders = p.readSafely(Keys.USE_ALBUM_ARTIST_FOLDERS) ?: true,
                primaryArtistOnly = p.readSafely(Keys.PRIMARY_ARTIST_ONLY) ?: true,
                hiddenHomeSections = p.readSafely(Keys.HIDDEN_HOME_SECTIONS) ?: DEFAULT_HIDDEN_HOME_SECTIONS,
                ytMusicHiddenSections = p.readSafely(Keys.YT_MUSIC_HIDDEN_SECTIONS) ?: emptySet(),
                ytMusicSectionsOrder = p.readSafely(Keys.YT_MUSIC_SECTIONS_ORDER)?.split("|||")?.filter { it.isNotBlank() } ?: emptyList(),
                homeSectionsOrder = p.readSafely(Keys.HOME_SECTIONS_ORDER)?.split("|||")?.filter { it.isNotBlank() } ?: emptyList(),
                pinnedHomeSections = p.readSafely(Keys.PINNED_HOME_SECTIONS) ?: emptySet(),
                showUnlistedHomeShelves = p.readSafely(Keys.SHOW_UNLISTED_HOME_SHELVES) ?: false,
                compactQuickAccess = p.readSafely(Keys.COMPACT_QUICK_ACCESS) ?: false,
                addonUrl = primaryAddon?.url ?: legacyUrl,
                addonName = primaryAddon?.name ?: legacyName,
                addonEnabled = primaryAddon?.enabled ?: legacyEnabled,
                httpAddons = resolvedAddons,
                jioSaavnEnabled = p.readSafely(Keys.JIOSAAVN_ENABLED) ?: true,
                addonRace = p.readSafely(Keys.ADDON_RACE) ?: true,
                canvasEnabled = p.readSafely(Keys.CANVAS_ENABLED) ?: true,
                canvasFullBleed = p.readSafely(Keys.CANVAS_FULL_BLEED) ?: true,
                canvasGradientBlurEnabled = p.readSafely(Keys.CANVAS_GRADIENT_BLUR_ENABLED) ?: false,
                canvasOverCellular = p.readSafely(Keys.CANVAS_OVER_CELLULAR) ?: true,
                podcastsEnabled = p.readSafely(Keys.PODCASTS_ENABLED) ?: true,
                stopPlaybackOnTaskRemoved = p.readSafely(Keys.STOP_PLAYBACK_ON_TASK_REMOVED) ?: false,
                pauseOnZeroVolume = p.readSafely(Keys.PAUSE_ON_ZERO_VOLUME) ?: false,
                persistentShuffle = p.readSafely(Keys.PERSISTENT_SHUFFLE) ?: false,
                suppressYouTubeLoginPrompt = p.readSafely(Keys.SUPPRESS_YOUTUBE_LOGIN_PROMPT) ?: false,
                hasDismissedJoinSupportPrompt = p.readSafely(Keys.HAS_DISMISSED_JOIN_SUPPORT_PROMPT) ?: false,
                jamDisplayName = p.readSafely(Keys.JAM_DISPLAY_NAME)?.trim().orEmpty(),
                jamServerUrl = p.readSafely(Keys.JAM_SERVER_URL)?.trim().let { raw ->
                    when {
                        raw.isNullOrBlank() || raw == "wss://jam.clashprojects.qd.je/ws" -> "wss://jam.clashgram.org/ws"
                        else -> raw
                    }
                },
                jamRoomMode = p.readSafely(Keys.JAM_ROOM_MODE)?.trim().takeIf { it == "host_only" || it == "collaborative" } ?: "collaborative",
                musicHapticsEnabled = p.readSafely(Keys.MUSIC_HAPTICS_ENABLED) ?: false,
                musicHapticsMode = MusicHapticsMode.fromName(p.readSafely(Keys.MUSIC_HAPTICS_MODE)),
                musicHapticsIntensity = MusicHapticsIntensity.fromName(p.readSafely(Keys.MUSIC_HAPTICS_INTENSITY)),
                musicHapticsEngineMode = MusicHapticsEngineMode.fromName(p.readSafely(Keys.MUSIC_HAPTICS_ENGINE_MODE)),
                musicHapticsPauseOnBatterySaver = p.readSafely(Keys.MUSIC_HAPTICS_BATTERY_SAVER) ?: true,
                useLegacyTrackMenu = p.readSafely(Keys.USE_LEGACY_TRACK_MENU) ?: false,
                useMenuBlur = p.readSafely(Keys.USE_MENU_BLUR) ?: true,
            )
        }
        // Cold, every one of ~60 collectors (mostly on Main) re-ran this mapping and
        // its JSON parse on each write to this DataStore: 0.5 s main-thread stalls
        // at launch. Map once per change off Main and share one value.
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .shareIn(CoroutineScope(Dispatchers.Default + SupervisorJob()), SharingStarted.Eagerly, replay = 1)

    val storageCacheLimitMb: Flow<Int> = dataStore.data
        .recoverPreferences("SettingsPreferences")
        .map { preferences ->
            (preferences[Keys.STORAGE_CACHE_LIMIT_MB] ?: CacheStoragePolicy.DEFAULT_LIMIT_MB)
                .coerceIn(CacheStoragePolicy.MIN_LIMIT_MB, CacheStoragePolicy.MAX_LIMIT_MB)
        }

    suspend fun setStorageCacheLimitMb(limitMb: Int) {
        val safeLimit = limitMb.coerceIn(CacheStoragePolicy.MIN_LIMIT_MB, CacheStoragePolicy.MAX_LIMIT_MB)
        dataStore.edit { preferences -> preferences[Keys.STORAGE_CACHE_LIMIT_MB] = safeLimit }
        CacheStoragePolicy.setLimitMb(safeLimit)
    }

    val storageCacheClearHistory: Flow<CacheClearHistory> = dataStore.data
        .recoverPreferences("SettingsPreferences")
        .map { preferences ->
            CacheClearHistory(
                clearedAtEpochMs = preferences[Keys.STORAGE_CACHE_LAST_CLEAR_AT] ?: 0L,
                freedBytes = preferences[Keys.STORAGE_CACHE_LAST_CLEAR_FREED_BYTES] ?: 0L,
            )
        }

    suspend fun recordStorageCacheClear(clearedAtEpochMs: Long, freedBytes: Long) {
        dataStore.edit { preferences ->
            preferences[Keys.STORAGE_CACHE_LAST_CLEAR_AT] = clearedAtEpochMs.coerceAtLeast(0L)
            preferences[Keys.STORAGE_CACHE_LAST_CLEAR_FREED_BYTES] = freedBytes.coerceAtLeast(0L)
        }
    }

    val addonUrl: StateFlow<String?> = settings
        .map { it.addonUrl.takeIf { s -> s.isNotBlank() } }
        .stateIn(CoroutineScope(Dispatchers.IO + SupervisorJob()), SharingStarted.Eagerly, null)

    val addonName: StateFlow<String?> = settings
        .map { it.addonName.takeIf { s -> s.isNotBlank() } }
        .stateIn(CoroutineScope(Dispatchers.IO + SupervisorJob()), SharingStarted.Eagerly, null)

    val addonEnabled: StateFlow<Boolean> = settings
        .map { it.addonEnabled }
        .stateIn(CoroutineScope(Dispatchers.IO + SupervisorJob()), SharingStarted.Eagerly, true)

    val httpAddons: StateFlow<List<HttpAddonConfig>> = settings
        .map { it.httpAddons }
        .stateIn(CoroutineScope(Dispatchers.IO + SupervisorJob()), SharingStarted.Eagerly, emptyList())

    val addonRace: StateFlow<Boolean> = settings
        .map { it.addonRace }
        .stateIn(CoroutineScope(Dispatchers.IO + SupervisorJob()), SharingStarted.Eagerly, true)

    val jioSaavnEnabled: StateFlow<Boolean> = settings
        .map { it.jioSaavnEnabled }
        .stateIn(CoroutineScope(Dispatchers.IO + SupervisorJob()), SharingStarted.Eagerly, true)

    suspend fun setAddonRace(enabled: Boolean) {
        dataStore.edit { it[Keys.ADDON_RACE] = enabled }
    }

    suspend fun setJioSaavnEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.JIOSAAVN_ENABLED] = enabled }
    }

    suspend fun moveHttpAddon(id: String, offset: Int) {
        dataStore.edit { prefs ->
            val current = getCurrentAddons(prefs)
            val from = current.indexOfFirst { it.id == id }
            val to = from + offset
            if (from < 0 || to !in current.indices) return@edit
            val updated = current.toMutableList().apply { add(to, removeAt(from)) }
            prefs[Keys.HTTP_ADDONS_JSON] = Json.encodeToString(updated)
            syncLegacyAddonKeys(prefs, updated)
        }
    }

    suspend fun addHttpAddon(url: String, name: String): HttpAddonConfig {
        val trimmedUrl = url.trim()
        val trimmedName = name.trim().ifBlank { "HTTP Addon" }
        val newEntry = HttpAddonConfig(
            id = java.util.UUID.randomUUID().toString(),
            url = trimmedUrl,
            name = trimmedName,
            enabled = true,
        )
        dataStore.edit { prefs ->
            val current = getCurrentAddons(prefs)
            val updated = current + newEntry
            prefs[Keys.HTTP_ADDONS_JSON] = Json.encodeToString(updated)
            syncLegacyAddonKeys(prefs, updated)
        }
        return newEntry
    }

    suspend fun updateHttpAddon(id: String, url: String, name: String?) {
        dataStore.edit { prefs ->
            val current = getCurrentAddons(prefs)
            val updated = current.map {
                if (it.id == id) {
                    it.copy(
                        url = url.trim(),
                        name = name?.trim()?.ifBlank { it.name } ?: it.name
                    )
                } else it
            }
            prefs[Keys.HTTP_ADDONS_JSON] = Json.encodeToString(updated)
            syncLegacyAddonKeys(prefs, updated)
        }
    }

    suspend fun toggleHttpAddon(id: String, enabled: Boolean) {
        dataStore.edit { prefs ->
            val current = getCurrentAddons(prefs)
            val updated = current.map {
                if (it.id == id) it.copy(enabled = enabled) else it
            }
            prefs[Keys.HTTP_ADDONS_JSON] = Json.encodeToString(updated)
            syncLegacyAddonKeys(prefs, updated)
        }
    }

    suspend fun removeHttpAddon(id: String) {
        dataStore.edit { prefs ->
            val current = getCurrentAddons(prefs)
            val updated = current.filterNot { it.id == id }
            prefs[Keys.HTTP_ADDONS_JSON] = Json.encodeToString(updated)
            syncLegacyAddonKeys(prefs, updated)
        }
    }

    private fun getCurrentAddons(prefs: Preferences): List<HttpAddonConfig> {
        val raw = prefs.readSafely(Keys.HTTP_ADDONS_JSON)
        if (!raw.isNullOrBlank()) {
            val parsed = runCatching {
                Json { ignoreUnknownKeys = true; isLenient = true }.decodeFromString<List<HttpAddonConfig>>(raw)
            }.getOrNull()
            if (!parsed.isNullOrEmpty()) return parsed
        }
        val legacyUrl = prefs.readSafely(Keys.ADDON_URL)?.trim().orEmpty()
        val legacyName = prefs.readSafely(Keys.ADDON_NAME)?.trim().orEmpty()
        val legacyEnabled = prefs.readSafely(Keys.ADDON_ENABLED) ?: true
        if (legacyUrl.isNotBlank()) {
            return listOf(
                HttpAddonConfig(
                    id = "default_legacy",
                    url = legacyUrl,
                    name = legacyName.ifBlank { "HTTP Addon" },
                    enabled = legacyEnabled
                )
            )
        }
        return emptyList()
    }

    private fun syncLegacyAddonKeys(prefs: androidx.datastore.preferences.core.MutablePreferences, list: List<HttpAddonConfig>) {
        val primary = list.firstOrNull { it.enabled } ?: list.firstOrNull()
        if (primary != null) {
            prefs[Keys.ADDON_URL] = primary.url
            prefs[Keys.ADDON_NAME] = primary.name
            prefs[Keys.ADDON_ENABLED] = primary.enabled
        } else {
            prefs.remove(Keys.ADDON_URL)
            prefs.remove(Keys.ADDON_NAME)
            prefs.remove(Keys.ADDON_ENABLED)
        }
    }

    suspend fun setAddonUrl(url: String?) {
        dataStore.edit { prefs ->
            val current = getCurrentAddons(prefs)
            val updated = if (url.isNullOrBlank()) {
                if (current.isNotEmpty()) current.drop(1) else emptyList()
            } else {
                if (current.isEmpty()) {
                    listOf(HttpAddonConfig(url = url.trim(), name = "HTTP Addon", enabled = true))
                } else {
                    listOf(current.first().copy(url = url.trim())) + current.drop(1)
                }
            }
            prefs[Keys.HTTP_ADDONS_JSON] = Json.encodeToString(updated)
            syncLegacyAddonKeys(prefs, updated)
        }
    }

    suspend fun setAddonName(name: String?) {
        dataStore.edit { prefs ->
            val current = getCurrentAddons(prefs)
            val updated = if (current.isNotEmpty()) {
                listOf(current.first().copy(name = name?.trim().orEmpty())) + current.drop(1)
            } else current
            prefs[Keys.HTTP_ADDONS_JSON] = Json.encodeToString(updated)
            syncLegacyAddonKeys(prefs, updated)
        }
    }

    suspend fun setAddonEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            val current = getCurrentAddons(prefs)
            val updated = if (current.isNotEmpty()) {
                listOf(current.first().copy(enabled = enabled)) + current.drop(1)
            } else current
            prefs[Keys.HTTP_ADDONS_JSON] = Json.encodeToString(updated)
            syncLegacyAddonKeys(prefs, updated)
        }
    }

    suspend fun setDynamicNowPlaying(enabled: Boolean) {
        dataStore.edit { it[Keys.DYNAMIC_NOW_PLAYING] = enabled }
    }

    suspend fun setUseCustomFont(enabled: Boolean) {
        dataStore.edit {
            it[Keys.USE_CUSTOM_FONT] = enabled
            it[Keys.APP_FONT] = (if (enabled) AppFont.GOOGLE_SANS_FLEX else AppFont.SYSTEM).id
        }
    }

    suspend fun setAppFont(font: AppFont) {
        dataStore.edit {
            it[Keys.APP_FONT] = font.id
            it[Keys.USE_CUSTOM_FONT] = font != AppFont.SYSTEM
        }
    }

    suspend fun setUseBoldFont(enabled: Boolean) {
        dataStore.edit { it[Keys.USE_BOLD_FONT] = enabled }
    }

    suspend fun setCollapsingNavBar(enabled: Boolean) {
        dataStore.edit { it[Keys.COLLAPSING_NAV_BAR] = enabled }
    }

    suspend fun setPodcastsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.PODCASTS_ENABLED] = enabled }
    }

    suspend fun setMusicHapticsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.MUSIC_HAPTICS_ENABLED] = enabled }
    }

    suspend fun setMusicHapticsMode(mode: MusicHapticsMode) {
        dataStore.edit { it[Keys.MUSIC_HAPTICS_MODE] = mode.name }
    }

    suspend fun setMusicHapticsIntensity(intensity: MusicHapticsIntensity) {
        dataStore.edit { it[Keys.MUSIC_HAPTICS_INTENSITY] = intensity.name }
    }

    suspend fun setMusicHapticsEngineMode(engineMode: MusicHapticsEngineMode) {
        dataStore.edit { it[Keys.MUSIC_HAPTICS_ENGINE_MODE] = engineMode.name }
    }

    suspend fun setMusicHapticsPauseOnBatterySaver(pause: Boolean) {
        dataStore.edit { it[Keys.MUSIC_HAPTICS_BATTERY_SAVER] = pause }
    }

    suspend fun updateMusicHapticsConfig(config: MusicHapticsConfig) {
        dataStore.edit {
            it[Keys.MUSIC_HAPTICS_ENABLED] = config.enabled
            it[Keys.MUSIC_HAPTICS_MODE] = config.mode.name
            it[Keys.MUSIC_HAPTICS_INTENSITY] = config.intensity.name
            it[Keys.MUSIC_HAPTICS_ENGINE_MODE] = config.engineMode.name
            it[Keys.MUSIC_HAPTICS_BATTERY_SAVER] = config.pauseOnBatterySaver
        }
    }

    suspend fun setStopPlaybackOnTaskRemoved(enabled: Boolean) {
        dataStore.edit { it[Keys.STOP_PLAYBACK_ON_TASK_REMOVED] = enabled }
    }

    suspend fun setPauseOnZeroVolume(enabled: Boolean) {
        dataStore.edit { it[Keys.PAUSE_ON_ZERO_VOLUME] = enabled }
    }

    suspend fun setPersistentShuffle(enabled: Boolean) {
        dataStore.edit { it[Keys.PERSISTENT_SHUFFLE] = enabled }
    }

    suspend fun setSuppressYouTubeLoginPrompt(suppress: Boolean) {
        dataStore.edit { it[Keys.SUPPRESS_YOUTUBE_LOGIN_PROMPT] = suppress }
    }

    suspend fun setDismissedJoinSupportPrompt(dismissed: Boolean = true) {
        dataStore.edit { it[Keys.HAS_DISMISSED_JOIN_SUPPORT_PROMPT] = dismissed }
    }

    suspend fun setPreferLosslessStreaming(enabled: Boolean) {
        dataStore.edit {
            it[Keys.PREFER_LOSSLESS_STREAMING] = enabled
        }
    }

    suspend fun setHiResStart(mode: HiResStart) {
        dataStore.edit { it[Keys.HI_RES_START] = mode.id }
    }

    suspend fun setPreferProviderModules(enabled: Boolean) {
        dataStore.edit {
            it[Keys.PREFER_PROVIDER_MODULES] = enabled
        }
    }

    suspend fun setWifiStreamingQuality(quality: Int) {
        dataStore.edit {
            val q = quality.takeIf { it in STREAMING_QUALITIES } ?: 27
            if (it[Keys.CELLULAR_STREAMING_QUALITY] == null) {
                // Preserve an existing one-profile preference on both networks the first time
                // the user opens the new controls; fresh installs start cellular at 320 kbps.
                it[Keys.CELLULAR_STREAMING_QUALITY] =
                    it[Keys.LOSSLESS_QUALITY]?.let(::normalizeStreamingQuality) ?: 5
            }
            it[Keys.WIFI_STREAMING_QUALITY] = q
            // Keep the old preference in sync for downgrade compatibility.
            it[Keys.LOSSLESS_QUALITY] = q
        }
    }

    suspend fun setCellularStreamingQuality(quality: Int) {
        dataStore.edit {
            it[Keys.CELLULAR_STREAMING_QUALITY] =
                quality.takeIf { it == CELLULAR_QUALITY_AUTO || it in STREAMING_QUALITIES } ?: 5
        }
    }

    suspend fun setDownloadQuality(quality: Int) {
        dataStore.edit {
            val q = quality.takeIf { it in DOWNLOAD_QUALITIES } ?: 27
            it[Keys.DOWNLOAD_QUALITY] = q
        }
    }

    suspend fun setAutoSaveLikedOnPlay(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_SAVE_LIKED_ON_PLAY] = enabled }
    }

    suspend fun setAutoSaveLikedQuality(quality: Int) {
        dataStore.edit {
            it[Keys.AUTO_SAVE_LIKED_QUALITY] =
                quality.takeIf { q -> q in AUTO_SAVE_QUALITIES } ?: DOWNLOAD_QUALITY_MATCH_PLAYING
        }
    }

    suspend fun setSpatialisation(enabled: Boolean) {
        dataStore.edit {
            it[Keys.SPATIALISATION] = enabled
            if (enabled) it[Keys.BIT_PERFECT_ENABLED] = false
        }
    }

    suspend fun setSystemEffectsMode(enabled: Boolean) {
        dataStore.edit { it[Keys.SYSTEM_EFFECTS_MODE] = enabled }
    }

    suspend fun setMusicVideoEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.MUSIC_VIDEO_ENABLED] = enabled }
    }

    suspend fun setShowAutoEqInVolumePanel(enabled: Boolean) {
        dataStore.edit { it[Keys.SHOW_AUTO_EQ_IN_VOLUME_PANEL] = enabled }
    }

    suspend fun setShowSongVideoSwitch(enabled: Boolean) {
        dataStore.edit { it[Keys.SHOW_SONG_VIDEO_SWITCH] = enabled }
    }

    suspend fun setMusicVideoFullBleed(enabled: Boolean) {
        dataStore.edit { it[Keys.MUSIC_VIDEO_FULL_BLEED] = enabled }
    }

    suspend fun setNowPlayingDesign(design: NowPlayingDesign) {
        dataStore.edit { it[Keys.NOW_PLAYING_DESIGN] = design.id }
    }

    suspend fun setButtonNowPlayingEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.BUTTON_NOW_PLAYING_ENABLED] = enabled }
    }

    suspend fun setMiniPlayerTimelineEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.MINI_PLAYER_TIMELINE_ENABLED] = enabled }
    }

    suspend fun setNowPlayingMiniLyricsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.NOW_PLAYING_MINI_LYRICS_ENABLED] = enabled }
    }

    suspend fun setStudioMasterClarity(enabled: Boolean) {
        dataStore.edit { it[Keys.MUSIC_ENHANCER] = enabled }
    }

    suspend fun setClarityPreset(preset: Int) {
        dataStore.edit { it[Keys.CLARITY_PRESET] = preset.coerceIn(0, 3) }
    }

    suspend fun setClarityAtmosBypass(enabled: Boolean) {
        dataStore.edit { it[Keys.CLARITY_ATMOS_BYPASS] = enabled }
    }

    suspend fun setBitPerfectEnabled(enabled: Boolean) {
        dataStore.edit {
            it[Keys.BIT_PERFECT_ENABLED] = enabled
            if (enabled) it[Keys.SPATIALISATION] = false
        }
    }

    suspend fun setDsdOutputMode(mode: DsdOutputMode) {
        dataStore.edit { it[Keys.DSD_OUTPUT_MODE] = mode.id }
    }

    suspend fun setWordByWordLyrics(enabled: Boolean) {
        dataStore.edit { it[Keys.WORD_BY_WORD_LYRICS] = enabled }
    }

    suspend fun setEstimatedWordByWordLyrics(enabled: Boolean) {
        dataStore.edit { it[Keys.ESTIMATED_WORD_BY_WORD_LYRICS] = enabled }
    }

    suspend fun setContributeLyrics(enabled: Boolean) {
        dataStore.edit { it[Keys.CONTRIBUTE_LYRICS] = enabled }
    }

    suspend fun setLyricsProvider(provider: LyricsProvider) {
        dataStore.edit { it[Keys.LYRICS_PROVIDER] = provider.id }
    }

    suspend fun setRecommendationSource(source: RecommendationSource) {
        dataStore.edit { it[Keys.RECOMMENDATION_SOURCE] = source.id }
    }

    suspend fun setStatsProvider(provider: String?) {
        dataStore.edit { prefs ->
            if (provider.isNullOrBlank()) prefs.remove(Keys.STATS_PROVIDER)
            else prefs[Keys.STATS_PROVIDER] = provider
        }
    }

    suspend fun setSpotifyPlaylistsSyncEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.SPOTIFY_PLAYLISTS_SYNC_ENABLED] = enabled }
    }

    suspend fun setLyricsOffsetMs(offsetMs: Long) {
        dataStore.edit { it[Keys.LYRICS_OFFSET_MS] = offsetMs.coerceIn(-10000L, 10000L) }
    }

    suspend fun quickPlaylistId(): Long? = dataStore.data.first()[Keys.QUICK_PLAYLIST_ID]

    suspend fun setQuickPlaylistId(id: Long) {
        dataStore.edit { it[Keys.QUICK_PLAYLIST_ID] = id }
    }

    /** Counts an add to [playlistId]; the add that reaches the threshold makes it the quick playlist. */
    suspend fun recordPlaylistAdd(playlistId: Long) {
        dataStore.edit { prefs ->
            val (counts, promoted) = com.lastwave.app.data.playlist.QuickPlaylistCounts.record(
                com.lastwave.app.data.playlist.QuickPlaylistCounts.decode(prefs[Keys.QUICK_PLAYLIST_COUNTS]),
                playlistId,
            )
            prefs[Keys.QUICK_PLAYLIST_COUNTS] = com.lastwave.app.data.playlist.QuickPlaylistCounts.encode(counts)
            if (promoted) prefs[Keys.QUICK_PLAYLIST_ID] = playlistId
        }
    }

    val appVolume: Flow<Float> = dataStore.data.map { it[Keys.APP_VOLUME] ?: 1.0f }

    suspend fun setAppVolume(volume: Float) {
        dataStore.edit { it[Keys.APP_VOLUME] = volume.coerceIn(0f, 1f) }
    }

    /**
     * One-time repair: builds since the cast-volume integration saved the
     * Chromecast/TV receiver level as the LOCAL in-app volume, silently
     * capping phone playback (max volume sounded like ~50%). Users cannot
     * tell a polluted value from a chosen one, so restore unity once; the
     * slider still works afterwards.
     */
    suspend fun resetAppVolumeAfterCastFixOnce() {
        dataStore.edit {
            if (it[Keys.APP_VOLUME_CAST_FIX_DONE] != true) {
                it[Keys.APP_VOLUME] = 1.0f
                it[Keys.APP_VOLUME_CAST_FIX_DONE] = true
            }
        }
    }

    suspend fun setLyricsFontScale(scale: Float) {
        dataStore.edit { it[Keys.LYRICS_FONT_SCALE] = scale.coerceIn(0.7f, 1.5f) }
    }

    suspend fun setLyricsCentered(centered: Boolean) {
        dataStore.edit { it[Keys.LYRICS_CENTERED] = centered }
    }

    suspend fun setAutoplaySimilarEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTOPLAY_SIMILAR_ENABLED] = enabled }
    }

    suspend fun setCrossfadeEnabled(enabled: Boolean) {
        dataStore.edit {
            it[Keys.CROSSFADE_ENABLED] = enabled
        }
    }

    suspend fun setCrossfadeSeconds(seconds: Int) {
        dataStore.edit { it[Keys.CROSSFADE_SECONDS] = seconds.coerceIn(1, 12) }
    }

    suspend fun setLyricsStyle(style: LyricsStyle) {
        dataStore.edit { it[Keys.LYRICS_STYLE] = style.id }
    }

    suspend fun setSeekbarStyle(style: SeekbarStyle) {
        dataStore.edit {
            it[Keys.SEEKBAR_STYLE] = style.id
            it[Keys.WAVY_SEEKBAR_ENABLED] = (style == SeekbarStyle.WAVY)
        }
    }

    suspend fun setWavySeekbarEnabled(enabled: Boolean) {
        setSeekbarStyle(if (enabled) SeekbarStyle.WAVY else SeekbarStyle.DEFAULT)
    }

    suspend fun setRotatingBackgroundEnabled(enabled: Boolean) {
        dataStore.edit {
            it[Keys.ROTATING_BACKGROUND_ENABLED] = enabled
            it[Keys.NOW_PLAYING_BG_STYLE] = if (enabled) {
                NowPlayingBackgroundStyle.FLUID.id
            } else {
                NowPlayingBackgroundStyle.STATIC_BLUR.id
            }
        }
    }

    suspend fun setNowPlayingBackgroundStyle(style: NowPlayingBackgroundStyle) {
        dataStore.edit {
            it[Keys.NOW_PLAYING_BG_STYLE] = style.id
            it[Keys.ROTATING_BACKGROUND_ENABLED] = (style == NowPlayingBackgroundStyle.FLUID)
        }
    }

    suspend fun setNowPlayingMonetMode(mode: NowPlayingMonetMode) {
        dataStore.edit { it[Keys.NOW_PLAYING_MONET_MODE] = mode.id }
    }

    suspend fun setNowPlayingMediaGlassEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.NOW_PLAYING_MEDIA_GLASS_ENABLED] = enabled }
    }

    suspend fun setNowPlayingMonetColorHex(hex: String) {
        dataStore.edit {
            it[Keys.NOW_PLAYING_MONET_COLOR] = hex
            it[Keys.NOW_PLAYING_MONET_MODE] = NowPlayingMonetMode.CUSTOM.id
        }
    }

    suspend fun setPlaylistSortMode(mode: String) {
        dataStore.edit { it[Keys.PLAYLIST_SORT_MODE] = mode }
    }

    suspend fun setLyricsRotatingBackgroundEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.LYRICS_ROTATING_BACKGROUND_ENABLED] = enabled }
    }

    suspend fun setFluidBeatSyncEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.FLUID_BEAT_SYNC_ENABLED] = enabled }
    }

    suspend fun setKeepLyricsScreenAwake(enabled: Boolean) {
        dataStore.edit { it[Keys.KEEP_LYRICS_SCREEN_AWAKE] = enabled }
    }

    suspend fun setLyricsButtonsAutoHideSeconds(seconds: Int) {
        dataStore.edit {
            it[Keys.LYRICS_BUTTONS_AUTO_HIDE_SECONDS] = sanitizeLyricsButtonsAutoHideSeconds(seconds)
        }
    }

    suspend fun setTranslationLanguage(language: String) {
        dataStore.edit { it[Keys.TRANSLATION_LANGUAGE] = language.trim() }
    }

    suspend fun setAlwaysRomanizeLyrics(enabled: Boolean) {
        dataStore.edit { it[Keys.ALWAYS_ROMANIZE_LYRICS] = enabled }
    }

    suspend fun setDownloadLyrics(enabled: Boolean) {
        dataStore.edit { it[Keys.DOWNLOAD_LYRICS] = enabled }
    }

    suspend fun setDownloadSongSort(sortId: String) {
        dataStore.edit { it[Keys.DOWNLOAD_SONG_SORT] = sortId }
    }

    suspend fun setDownloadArtistSort(sortId: String) {
        dataStore.edit { it[Keys.DOWNLOAD_ARTIST_SORT] = sortId }
    }

    suspend fun setDownloadAlbumSort(sortId: String) {
        dataStore.edit { it[Keys.DOWNLOAD_ALBUM_SORT] = sortId }
    }

    suspend fun setDownloadFolder(name: String) {
        dataStore.edit { it[Keys.DOWNLOAD_FOLDER] = sanitizeDownloadFolderName(name) }
    }

    /** Persists the user-chosen SAF download folder. Blank clears the
     *  custom location (back to the default Music/<downloadFolder>). */
    suspend fun setDownloadTreeUri(uriString: String) {
        dataStore.edit { prefs ->
            if (uriString.isBlank()) prefs.remove(Keys.DOWNLOAD_TREE_URI)
            else prefs[Keys.DOWNLOAD_TREE_URI] = uriString.trim()
        }
    }

    suspend fun setDownloadStructure(structure: DownloadFolderStructure) {
        dataStore.edit { it[Keys.DOWNLOAD_STRUCTURE] = structure.id }
    }

    suspend fun setUseAlbumArtistForFolders(enabled: Boolean) {
        dataStore.edit { it[Keys.USE_ALBUM_ARTIST_FOLDERS] = enabled }
    }

    suspend fun setPrimaryArtistOnly(enabled: Boolean) {
        dataStore.edit { it[Keys.PRIMARY_ARTIST_ONLY] = enabled }
    }

    suspend fun setHomeSectionVisible(id: String, visible: Boolean) {
        if (HomeSection.entries.none { it.id == id }) return
        dataStore.edit { prefs ->
            val current = prefs.readSafely(Keys.HIDDEN_HOME_SECTIONS) ?: DEFAULT_HIDDEN_HOME_SECTIONS
            prefs[Keys.HIDDEN_HOME_SECTIONS] = if (visible) current - id else current + id
        }
    }

    suspend fun showAllHomeSections() {
        dataStore.edit { it[Keys.HIDDEN_HOME_SECTIONS] = emptySet() }
    }

    suspend fun saveYtMusicSections(order: List<String>, hidden: Set<String>) {
        dataStore.edit { prefs ->
            prefs[Keys.YT_MUSIC_SECTIONS_ORDER] = order.joinToString("|||")
            prefs[Keys.YT_MUSIC_HIDDEN_SECTIONS] = hidden
        }
    }

    suspend fun resetYtMusicSections() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.YT_MUSIC_SECTIONS_ORDER)
            prefs.remove(Keys.YT_MUSIC_HIDDEN_SECTIONS)
        }
    }

    suspend fun saveUniversalHomeSections(order: List<String>, hidden: Set<String>, pinned: Set<String>) {
        dataStore.edit { prefs ->
            prefs[Keys.HOME_SECTIONS_ORDER] = order.joinToString("|||")
            val inApp = hidden.filter { !it.startsWith("yt:") }.toSet()
            val yt = hidden.filter { it.startsWith("yt:") }.map { it.removePrefix("yt:") }.toSet()
            prefs[Keys.HIDDEN_HOME_SECTIONS] = inApp
            prefs[Keys.YT_MUSIC_HIDDEN_SECTIONS] = yt
            prefs[Keys.PINNED_HOME_SECTIONS] = pinned
        }
    }

    suspend fun togglePinHomeSection(sectionKey: String) {
        dataStore.edit { prefs ->
            val currentPinned = prefs.readSafely(Keys.PINNED_HOME_SECTIONS) ?: emptySet()
            val isCurrentlyPinned = sectionKey in currentPinned
            val newPinned = if (isCurrentlyPinned) currentPinned - sectionKey else currentPinned + sectionKey
            prefs[Keys.PINNED_HOME_SECTIONS] = newPinned

            val rawOrder = prefs.readSafely(Keys.HOME_SECTIONS_ORDER)?.split("|||")?.filter { it.isNotBlank() } ?: emptyList()
            val baseList = if (rawOrder.isNotEmpty()) rawOrder.toMutableList() else DEFAULT_SECTION_ORDER.toMutableList()
            if (!isCurrentlyPinned) {
                baseList.remove(sectionKey)
                baseList.add(0, sectionKey)
            }
            prefs[Keys.HOME_SECTIONS_ORDER] = baseList.joinToString("|||")
        }
    }

    suspend fun hideHomeSectionById(sectionKey: String) {
        dataStore.edit { prefs ->
            if (sectionKey.startsWith("yt:")) {
                val ytName = sectionKey.removePrefix("yt:")
                val current = prefs.readSafely(Keys.YT_MUSIC_HIDDEN_SECTIONS) ?: emptySet()
                prefs[Keys.YT_MUSIC_HIDDEN_SECTIONS] = current + ytName
            } else {
                val current = prefs.readSafely(Keys.HIDDEN_HOME_SECTIONS) ?: DEFAULT_HIDDEN_HOME_SECTIONS
                prefs[Keys.HIDDEN_HOME_SECTIONS] = current + sectionKey
            }
        }
    }

    suspend fun setShowUnlistedHomeShelves(enabled: Boolean) {
        dataStore.edit { it[Keys.SHOW_UNLISTED_HOME_SHELVES] = enabled }
    }

    suspend fun setCompactQuickAccess(enabled: Boolean) {
        dataStore.edit { it[Keys.COMPACT_QUICK_ACCESS] = enabled }
    }

    /** Applies updated Home section defaults once after update; user changes afterward persist. */
    suspend fun applyHomeSectionDefaultsIfNeeded() {
        dataStore.edit { prefs ->
            if (prefs[Keys.HOME_SECTIONS_DEFAULTS_V2_APPLIED] == true) return@edit
            prefs.remove(Keys.HOME_SECTIONS_ORDER)
            prefs.remove(Keys.PINNED_HOME_SECTIONS)
            prefs.remove(Keys.YT_MUSIC_SECTIONS_ORDER)
            prefs.remove(Keys.YT_MUSIC_HIDDEN_SECTIONS)
            prefs[Keys.HIDDEN_HOME_SECTIONS] = DEFAULT_HIDDEN_HOME_SECTIONS
            prefs[Keys.HOME_SECTIONS_DEFAULTS_V2_APPLIED] = true
        }
    }

    suspend fun resetUniversalHomeSections() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.HOME_SECTIONS_ORDER)
            prefs.remove(Keys.PINNED_HOME_SECTIONS)
            prefs.remove(Keys.HIDDEN_HOME_SECTIONS)
            prefs.remove(Keys.YT_MUSIC_HIDDEN_SECTIONS)
            prefs.remove(Keys.YT_MUSIC_SECTIONS_ORDER)
            prefs.remove(Keys.SHOW_UNLISTED_HOME_SHELVES)
            prefs.remove(Keys.COMPACT_QUICK_ACCESS)
        }
    }

    /**
     * Synchronous mirror for `attachBaseContext`, which runs before DataStore
     * can deliver a value. commit() on IO: immune to process-kill races and
     * never blocks the UI thread.
     */
    fun readLanguageTagSync(): String =
        runCatching {
            appContext.getSharedPreferences(AppLanguage.SYNC_FILE, Context.MODE_PRIVATE)
                .getString(AppLanguage.SYNC_KEY, AppLanguage.SYSTEM.tag)
        }.getOrNull().let { AppLanguage.fromTag(it).tag }

    suspend fun setAppLanguage(language: AppLanguage) {
        dataStore.edit { it[Keys.APP_LANGUAGE] = language.tag }
        withContext(Dispatchers.IO) {
            runCatching {
                appContext.getSharedPreferences(AppLanguage.SYNC_FILE, Context.MODE_PRIVATE)
                    .edit()
                    .putString(AppLanguage.SYNC_KEY, language.tag)
                    .commit()
            }
        }
    }

    suspend fun setCanvasEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.CANVAS_ENABLED] = enabled }
    }

    suspend fun setCanvasFullBleed(enabled: Boolean) {
        dataStore.edit { it[Keys.CANVAS_FULL_BLEED] = enabled }
    }

    suspend fun setCanvasGradientBlurEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.CANVAS_GRADIENT_BLUR_ENABLED] = enabled }
    }

    suspend fun setCanvasOverCellular(enabled: Boolean) {
        dataStore.edit { it[Keys.CANVAS_OVER_CELLULAR] = enabled }
    }

    val watchSyncedPlaylistIdsSelection: Flow<Set<String>?> = dataStore.data
        .recoverPreferences("SettingsPreferences")
        .map { it.readSafely(Keys.WATCH_SYNCED_PLAYLIST_IDS) }
        .distinctUntilChanged()

    val watchSyncedPlaylistIds: Flow<Set<String>> = watchSyncedPlaylistIdsSelection
        .map { it ?: emptySet() }
        .distinctUntilChanged()

    suspend fun setWatchSyncedPlaylistIds(ids: Set<String>) {
        dataStore.edit { it[Keys.WATCH_SYNCED_PLAYLIST_IDS] = ids }
    }

    /** Likes kept by older builds while "Save to Liked Songs" was off; moved into Liked Songs once on start. */
    val localOnlyLikedTracks: Flow<String> = dataStore.data
        .recoverPreferences("SettingsPreferences")
        .map { it.readSafely(Keys.LIKED_SONGS_LOCAL_ONLY).orEmpty() }

    suspend fun setLocalOnlyLikedTracks(value: String) {
        dataStore.edit { it[Keys.LIKED_SONGS_LOCAL_ONLY] = value }
    }

    suspend fun setJamDisplayName(name: String) {
        dataStore.edit { it[Keys.JAM_DISPLAY_NAME] = name.trim() }
    }

    suspend fun setJamServerUrl(url: String) {
        val trimmed = url.trim().ifEmpty { "wss://jam.clashgram.org/ws" }
        dataStore.edit { it[Keys.JAM_SERVER_URL] = trimmed }
    }

    suspend fun setJamRoomMode(mode: String) {
        dataStore.edit { it[Keys.JAM_ROOM_MODE] = mode }
    }

    suspend fun setLegacyTrackMenu(enabled: Boolean) {
        dataStore.edit { it[Keys.USE_LEGACY_TRACK_MENU] = enabled }
    }

    suspend fun setMenuBlur(enabled: Boolean) {
        dataStore.edit { it[Keys.USE_MENU_BLUR] = enabled }
    }
    private companion object {
        val STREAMING_QUALITIES = setOf(-1, 4, 5, 6, 27, 28)
        val DOWNLOAD_QUALITIES = setOf(DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME, -1, 4, 5, 6, 7, 27, 28)
    }

    private fun normalizeStreamingQuality(quality: Int): Int? = when (quality) {
        in STREAMING_QUALITIES -> quality
        7 -> 27 // Fold the old 24/96 option into the single Hi-Res choice.
        else -> null
    }
}

private const val PLAY_NEXT_TIP_LIMIT = 5
