package com.lastwave.app.data.skin

import java.io.File

/**
 * An installed skin: a zip with `skin.json` plus its pictures, fonts and shaders,
 * unpacked into [dir]. Every value here was clamped by [SkinParser]; anything the
 * manifest leaves out stays null and keeps LastWave's own look.
 */
data class Skin(
    val id: String,
    val name: String,
    val author: String?,
    val version: String?,
    val dir: File,
    /** When the manifest was written, so a re-import with the same values still counts as a change. */
    val stamp: Long = 0L,
    val theme: SkinTheme,
    val player: SkinPlayer?,
    /** The bar above the navigation: null keeps LastWave's. */
    val mini: SkinMini? = null,
    /** Picture shown in the Skins list. */
    val preview: String? = null,
    val description: String? = null,
    val options: List<SkinOption> = emptyList(),
    /** What the user set for each of the skin's settings, by id; a switch reads as "true" or "false". */
    val values: Map<String, String> = emptyMap(),
    /** App pages the skin draws itself, some in place of LastWave's. */
    val pages: List<SkinAppPage> = emptyList(),
    /** The user's pick between those and LastWave's own. */
    val pageMode: SkinPageMode = SkinPageMode.BOTH,
    val startup: SkinStartup? = null,
    val chrome: SkinChrome = SkinChrome(),
    val settings: List<SkinSetting> = emptyList(),
    /** Compiled code for its `surface`; runs only in a sandbox and only once the user allows it. */
    val code: SkinCodeRef? = null,
    /** The players the user can pick from; empty for a skin with a lone `player`. */
    val players: List<SkinPlayerChoice> = emptyList(),
    val playerId: String? = null,
    val variantId: String? = null,
    val sheets: List<SkinSheet> = emptyList(),
    /** The app's own look settings it sets while on, by [SkinLooks] id. */
    val looks: Map<String, String> = emptyMap(),
) {
    /** A file the manifest names, only if it really is inside the skin's folder. */
    fun file(relative: String?): File? {
        if (relative.isNullOrBlank()) return null
        val file = File(dir, relative)
        return file.takeIf { it.canonicalPath.startsWith(dir.canonicalPath + File.separator) && it.isFile }
    }
}

/** A switch the skin offers under its name in the Skins list. */
data class SkinOption(val id: String, val name: String, val on: Boolean)

/** ARGB colour as a Long so the model stays free of Compose and Android types. */
@JvmInline
value class SkinColor(val argb: Long)

/** Colours laid over the app's scheme. Any left null keep the scheme's own. */
data class SkinColors(
    val background: SkinColor? = null,
    val surface: SkinColor? = null,
    val container: SkinColor? = null,
    val ink: SkinColor? = null,
    val muted: SkinColor? = null,
    val accent: SkinColor? = null,
    val onAccent: SkinColor? = null,
    val line: SkinColor? = null,
    val error: SkinColor? = null,
) {
    val isEmpty: Boolean get() = this == SkinColors()
}

enum class SkinCorners { DEFAULT, SQUARE, ROUND }

/** DEFAULT keeps LastWave's springs; FADE crossfades; CUT swaps at once; FLICKER and GLITCH step in like an old screen. */
enum class SkinMotion { DEFAULT, FADE, CUT, FLICKER, GLITCH }

enum class SkinPress { DEFAULT, FLICKER }

/** A plain-text lyrics page: every line as a row of a text file, the sung one at the prompt. */
data class SkinLyrics(
    val header: String = "lyrics.txt",
    val prompt: String = "$ ",
    val timestamps: Boolean = true,
    val cursor: Boolean = true,
    val transport: Boolean = true,
    /** Buttons to translate, romanize and share; without them, holding the lyrics still offers all three. */
    val tools: Boolean = true,
)

/** Moments a skin can give a sound. [TAP] is its own buttons, not every tap in the app. */
enum class SkinSound { TAP, SCREEN, OPEN, CLOSE }

/** The queue as a folder tree: played, playing and next, each of which folds. */
data class SkinQueue(val header: String = "queue/", val reorder: Boolean = true)

data class SkinShaderRef(
    val file: String,
    /** Re-run every frame with a `time` uniform; off keeps the shader static and free. */
    val animated: Boolean = false,
    /** Adds a `beat` uniform, 0 to 1 with the music; only the Now Playing page has one. */
    val beat: Boolean = false,
    val uniforms: Map<String, Float> = emptyMap(),
    /** Drawn instead where a shader that makes its own picture can't run. */
    val fallback: SkinColor? = null,
)

data class SkinTheme(
    val dark: SkinColors = SkinColors(),
    val light: SkinColors = SkinColors(),
    val corners: SkinCorners = SkinCorners.DEFAULT,
    /** Multiplies every Material corner radius; 1 keeps them. */
    val cornerScale: Float = 1f,
    val font: String? = null,
    /** Cards drawn as a line this wide (dp) in the skin's line colour instead of filled; 0 keeps fills. */
    val outline: Float = 0f,
    /** False turns liquid glass off while the skin is on. */
    val glass: Boolean = true,
    /** False drops the colour washes taken from cover art (feed cards, search). */
    val coverTint: Boolean = true,
    /** How screens come and go. */
    val motion: SkinMotion = SkinMotion.DEFAULT,
    /** Frame rate of the stepped flicker and glitch styles (4–30). */
    val motionFps: Int = 12,
    /** What a tap leaves behind. */
    val press: SkinPress = SkinPress.DEFAULT,
    /** The lyrics page: null keeps LastWave's. */
    val lyrics: SkinLyrics? = null,
    /** The queue page: null keeps LastWave's. */
    val queue: SkinQueue? = null,
    val sounds: Map<SkinSound, String> = emptyMap(),
    val soundVolume: Float = 0.5f,
    /** Full-screen AGSL pass over the whole app (Android 13+). */
    val screenShader: SkinShaderRef? = null,
    /** The `custom` lyrics and queue pages. */
    val lyricsLook: SkinLyricsLook? = null,
    val queueLook: SkinQueueLook? = null,
    /** Runs over covers: live on the skinned player's, still everywhere else. */
    val coverShader: SkinShaderRef? = null,
)

/** [TEXT], [IMAGE], [BOX], [LYRICS], [QUEUE], [SHADER] and [SURFACE] only make sense on a free-form page; [SPACER] only in a `layout`. */
enum class SkinPlayerElement {
    TOP_BAR, ARTWORK, INFO, SEEKBAR, CONTROLS, ACTIONS, SPACER, VISUALIZER, TEXT, IMAGE, BOX, LYRICS, QUEUE, SHADER, SURFACE,
    /** Free-form pages only, like the seven before them; see [SkinBlock]. */
    ROW, COLUMN, STACK, SCROLL, VOLUME, PROGRESS, BUTTON, VECTOR,
    /** Free-form pages only; see [SkinElementExtra]. */
    BLUR, BOTTOMBAR, APP_LYRICS, APP_QUEUE,
}

/** [BEAT] follows the music instead of a clock. */
enum class SkinLoopType { SPIN, PULSE, FLOAT, SWAY, BLINK, BEAT, SHAKE, DRIFT, ZOOM }

/** An element's endless animation; runs only while music plays. */
data class SkinLoop(val type: SkinLoopType, val seconds: Float = 4f, val amount: Float = 0.5f)

enum class SkinAction {
    PLAY, NEXT, PREVIOUS, SHUFFLE, REPEAT, LIKE, LYRICS, QUEUE, COLLAPSE,
    BACK_10, FORWARD_10, BACK_30, FORWARD_30, RESTART, BEST_PART, QUALITY,
    VOLUME_UP, VOLUME_DOWN, MUTE,
    SLEEP_TIMER, SPEED, EQUALIZER, AUTO_EQ, OUTPUT,
    MENU, SHARE, ADD_TO_PLAYLIST, DOWNLOAD, RADIO, ARTIST, ALBUM, DETAILS, VIDEO, JAM,
    LYRICS_STYLE, LYRICS_SIZE, LYRICS_OFFSET, LYRICS_SOURCE, LYRICS_SHARE, LYRICS_OPTIONS, TRANSLATE, ROMANIZE,
    ROTATE, CLOSE,
    FULLSCREEN,
    HOME, STATS, LIBRARY, SEARCH, SETTINGS, DOWNLOADS, DISCOVER,
}

/** Smallest and largest size in dp; null leaves that side alone. */
data class SkinLimits(val minWidth: Float? = null, val maxWidth: Float? = null, val minHeight: Float? = null, val maxHeight: Float? = null)

/** One thing placed freely on the Now Playing page. Positions and sizes are fractions of the page. */
data class SkinElement(
    val type: SkinPlayerElement,
    /** Where the element's centre sits. */
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    /** Null sizes the element to its content. */
    val width: Float? = null,
    val height: Float? = null,
    /** Bounds in dp on a size given as a share of the page, or on what the content takes. */
    val limits: SkinLimits = SkinLimits(),
    /** In a column too short for everything in it, this gives up its room before anything else does. */
    val shrink: Boolean = false,
    val rotation: Float = 0f,
    val alpha: Float = 1f,
    val loop: SkinLoop? = null,
    /** Text with `{title}`-style tokens. */
    val text: String = "",
    val textSize: Float = 16f,
    val bold: Boolean = false,
    val align: SkinAlign = SkinAlign.CENTER,
    val font: String? = null,
    val color: SkinColor? = null,
    val corner: Float = 0f,
    val image: String? = null,
    /** Shown instead of [image] while [action] is on: playing, shuffling, repeating, liked. */
    val activeImage: String? = null,
    val action: SkinAction? = null,
    /** Tapping shows or hides every element of this [group]. */
    val toggle: String? = null,
    /** Tapping opens a bubble with these instead. */
    val menu: List<SkinMenuItem> = emptyList(),
    val group: String? = null,
    /** Starts out hidden until something toggles its [group]. */
    val hidden: Boolean = false,
    val motion: SkinElementMotion? = null,
    /** For a lyrics or queue element; null takes the look of the skin's own page. */
    val lyrics: SkinLyricsLook? = null,
    val queue: SkinQueueLook? = null,
    /** What a [SkinPlayerElement.SHADER] draws; over [image] when there is one. */
    val shader: SkinShaderRef? = null,
    /** Share of the room a row or column has left over; null takes only its own size. */
    val weight: Float? = null,
    /** Shows only while all of these hold. */
    val conditions: List<SkinCondition> = emptyList(),
    val block: SkinBlock = SkinBlock(),
    /** `sheet:<id>` or `page:<id>` to open on a tap. */
    val go: String? = null,
    val extra: SkinElementExtra = SkinElementExtra(),
    /** Draws [menu] as the skin's own bubble instead of a dropdown. */
    val menuLook: SkinBubble? = null,
    /** Fit, keys and fullscreen of a [SkinPlayerElement.SURFACE]. */
    val surface: SkinSurface = SkinSurface(),
)

/** Runs [action], or shows and hides the group [toggle]. */
data class SkinMenuItem(val action: SkinAction? = null, val toggle: String? = null, val go: String? = null)

enum class SkinBackgroundType { DEFAULT, COLOR, GRADIENT, IMAGE, ARTWORK, SHADER }

data class SkinBackground(
    val type: SkinBackgroundType = SkinBackgroundType.DEFAULT,
    val color: SkinColor? = null,
    val colors: List<SkinColor> = emptyList(),
    /** Gradient angle in degrees, 0 = top to bottom. */
    val angle: Float = 0f,
    val image: String? = null,
    val blur: Float = 0f,
    val dim: Float = 0f,
    val opacity: Float = 1f,
    val loop: SkinBackgroundLoop? = null,
    /** Drawn over [color] instead of this background's own [type]; [dim] covers them all. */
    val layers: List<SkinBackground> = emptyList(),
    val shader: SkinShaderRef? = null,
    /** Plays over the rest of the background once it is ready. */
    val media: SkinMedia? = null,
)

enum class SkinArtworkShape { ROUNDED, SQUARE, CIRCLE }

data class SkinArtwork(
    val shape: SkinArtworkShape = SkinArtworkShape.ROUNDED,
    val corner: Float = 24f,
    /** Fraction of the player's width. */
    val size: Float = 0.86f,
    val spin: Boolean = false,
    /** Seconds per turn while spinning. */
    val spinSeconds: Float = 12f,
    val borderWidth: Float = 0f,
    val borderColor: SkinColor? = null,
    val shadow: Float = 0f,
    val frame: String? = null,
    /** How much the cover swells with the beat. */
    val beat: Float = 0f,
    val shader: SkinShaderRef? = null,
    /** Plays over the cover once it is ready. */
    val media: SkinMedia? = null,
)

enum class SkinAlign { START, CENTER }

enum class SkinVisualizerStyle { BARS, MIRROR, LINE, RING, DOTS }

data class SkinVisualizer(
    val style: SkinVisualizerStyle = SkinVisualizerStyle.BARS,
    /** Height in dp when it is part of a `layout`. */
    val height: Float = 72f,
    val color: SkinColor? = null,
    /** Share of each slot a bar fills. */
    val thickness: Float = 0.6f,
)

data class SkinInfo(
    val align: SkinAlign = SkinAlign.CENTER,
    val titleSize: Float = 24f,
    val artistSize: Float = 16f,
    val font: String? = null,
    val uppercase: Boolean = false,
)

enum class SkinSeekbar { DEFAULT, WAVY, WAVEFORM }

enum class SkinIcon { PLAY, PAUSE, NEXT, PREVIOUS, SHUFFLE, REPEAT, LYRICS, QUEUE, COLLAPSE, LIKE, LIKED }

data class SkinControls(
    val size: Float = 72f,
    /** Icon images by role; a role without one draws LastWave's icon. */
    val icons: Map<SkinIcon, String> = emptyMap(),
)

data class SkinMini(
    val background: SkinColor? = null,
    val image: String? = null,
    val foreground: SkinColor? = null,
    val height: Float = 64f,
    val corner: Float = 24f,
    val borderWidth: Float = 0f,
    val borderColor: SkinColor? = null,
    val artworkShape: SkinArtworkShape = SkinArtworkShape.ROUNDED,
    val previous: Boolean = false,
    val progress: Boolean = true,
    val uppercase: Boolean = false,
    /** Drawn in place of the bar's own face, placed like a free-form page's elements. */
    val blocks: List<SkinElement> = emptyList(),
    /** dp at each side; null keeps the app's. */
    val margin: Float? = null,
)

data class SkinPlayer(
    val layout: List<SkinPlayerElement>,
    /** Free-form pages to swipe between, each drawn in order; when there are any, [layout] is not used. */
    val pages: List<List<SkinElement>> = emptyList(),
    val background: SkinBackground = SkinBackground(),
    val foreground: SkinColor? = null,
    val accent: SkinColor? = null,
    val artwork: SkinArtwork = SkinArtwork(),
    val info: SkinInfo = SkinInfo(),
    val seekbar: SkinSeekbar = SkinSeekbar.DEFAULT,
    val controls: SkinControls = SkinControls(),
    val visualizer: SkinVisualizer = SkinVisualizer(),
    /** Picture drawn over the whole player, never taking touches. */
    val overlay: String? = null,
    val backgroundShader: SkinShaderRef? = null,
    /** Keyframe animations by name, for the elements to use. */
    val animations: Map<String, SkinAnimation> = emptyMap(),
    /** Rows put above the app's own in the player's overflow menu. */
    val menu: List<SkinMenuRow> = emptyList(),
    /** Free-form pages for a phone on its side, in place of [pages]. */
    val landscapePages: List<List<SkinElement>> = emptyList(),
    /** False when nothing in the skin is made for a phone on its side: LastWave's own player shows there. */
    val landscapeReady: Boolean = false,
) {
    /** The player to draw this way up, null for LastWave's own. */
    fun turned(landscape: Boolean): SkinPlayer? = when {
        !landscape -> this
        landscapePages.isNotEmpty() -> copy(pages = landscapePages)
        else -> takeIf { landscapeReady }
    }
}
