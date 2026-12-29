package com.lastwave.app.ui.player

import com.lastwave.app.ui.theme.LocalIosTheme
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.MoreVert
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.R
import com.lastwave.app.data.local.LyricsProvider
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricsSyncType
import com.lastwave.app.data.lyrics.LyricsTranslation
import com.lastwave.app.data.lyrics.providerForSource
import com.lastwave.app.data.lyrics.translationLanguageName
import com.lastwave.app.data.lyrics.translationWireTarget
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.player.lyricsshare.ShareLyricsDialog
import com.lastwave.app.ui.player.lyricsshare.TrackInfo
import com.lastwave.app.ui.player.lyricsshare.buildLyricsSnapshot
import com.lastwave.app.ui.theme.LiquidGlassPreset
import com.lastwave.app.ui.theme.LocalLiquidGlass
import com.lastwave.app.ui.theme.LocalAppFont
import com.lastwave.app.ui.theme.LocalUseBoldFont
import com.lastwave.app.ui.theme.liquidGlassChrome
import com.lastwave.app.ui.theme.liquidGlassContainerColor
import com.lastwave.app.ui.theme.lyricsBackingFontFamily
import com.lastwave.app.ui.theme.lyricsLeadFontFamily
import com.lastwave.app.ui.theme.lyricsSubLineFontFamily
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The translate switch, kept for the next song, screen and app start. */
internal object LyricsTranslateMemory {
    private const val PREFS = "lyrics_translate"
    private const val KEY_ON = "on"
    private var state: MutableState<Boolean>? = null

    fun state(context: Context): MutableState<Boolean> = state ?: mutableStateOf(
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, false),
    ).also { state = it }

    fun set(context: Context, on: Boolean) {
        state(context).value = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply()
    }
}

/**
 * What Player Lyrics shows on top of the shared lyrics: the sub-line script
 * and the text size preview. It calls the same cached [LyricsTranslation]
 * the lyrics tab uses, but keeps its own copy of the mode so the lyrics tab's
 * state is never written from here.
 */
@Stable
internal class PlayerLyricsUiState(
    private val scope: CoroutineScope,
    private val context: Context,
    private val romanizer: suspend (String, List<LyricLine>) -> LyricsTranslation.RomanizationResult =
        LyricsTranslation::romanize,
    private val translator: suspend (String, List<LyricLine>, String) -> LyricsTranslation.Result =
        LyricsTranslation::translate,
    private val showToast: (String) -> Unit = { message ->
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    },
) {
    var displayMode by mutableStateOf(LyricsDisplayMode.Original)
        private set
    var subLines by mutableStateOf<List<String?>?>(null)
        private set
    var secondarySubLines by mutableStateOf<List<String?>?>(null)
        private set
    var fontScale by mutableFloatStateOf(1f)
    var lines by mutableStateOf<List<LyricLine>?>(null)
        private set
    var shareRequestLineIndex by mutableStateOf<Int?>(null)
    private var trackKey = ""
    private var targetLanguage = ""
    private var romanizedLines: List<String?>? = null
    private var translatedLines: List<String?>? = null
    private var translationJob: Job? = null
    private var romanizationJob: Job? = null
    private var romanizationGeneration = 0L

    fun bind(
        trackKey: String,
        lines: List<LyricLine>?,
        translationLanguage: String,
        alwaysRomanize: Boolean = false,
    ) {
        translationJob?.cancel()
        romanizationJob?.cancel()
        translationJob = null
        romanizationJob = null
        val romGen = ++romanizationGeneration
        this.trackKey = trackKey
        this.lines = lines
        targetLanguage = translationWireTarget(translationLanguage)
        romanizedLines = lines?.takeIf { list -> list.any { !it.transliteration.isNullOrBlank() } }?.map { it.transliteration }
        translatedLines = null
        displayMode = LyricsDisplayMode.Original
        subLines = null
        secondarySubLines = null
        if (!alwaysRomanize || lines.isNullOrEmpty()) return
        if (romanizedLines != null) {
            displayMode = LyricsDisplayMode.Romanized
            publishLines()
            return
        }
        val key = trackKey
        romanizationJob = scope.launch {
            val result = romanizer(key, lines)
            if (romGen == romanizationGeneration && result is LyricsTranslation.RomanizationResult.Romanized) {
                romanizedLines = result.subLines
                displayMode = LyricsDisplayMode.of(true, displayMode.showsTranslation)
                publishLines()
            }
        }
    }

    /** Follows the saved switch, also when the lyrics tab changed it. */
    fun syncTranslation(on: Boolean) {
        if (lines.isNullOrEmpty()) return
        if (on) {
            if (!displayMode.showsTranslation && translationJob?.isActive != true) showTranslation(quiet = true)
        } else {
            hideTranslation()
        }
    }

    private fun hideTranslation() {
        translationJob?.cancel()
        translationJob = null
        displayMode = LyricsDisplayMode.of(displayMode.showsRomanization, false)
        publishLines()
    }

    /** [quiet]: nobody tapped, so a song that needs no translation says nothing. */
    private fun showTranslation(quiet: Boolean) {
        val lines = lines ?: return
        val key = trackKey
        val language = targetLanguage
        if (translatedLines != null) {
            displayMode = LyricsDisplayMode.of(displayMode.showsRomanization, true)
            publishLines()
            return
        }
        translationJob?.cancel()
        translationJob = scope.launch {
            when (val result = translator(key, lines, language)) {
                is LyricsTranslation.Result.Translated -> {
                    translatedLines = result.subLines
                    displayMode = LyricsDisplayMode.of(displayMode.showsRomanization, true)
                    publishLines()
                }
                is LyricsTranslation.Result.SameLanguage -> if (!quiet) {
                    toast(
                        context.getString(
                            R.string.ly_toast_already_language,
                            translationLanguageName(result.language, Locale.getDefault()),
                        ),
                    )
                }
                LyricsTranslation.Result.Unavailable ->
                    if (!quiet) toast(context.getString(R.string.ly_toast_translation_unavailable))
            }
        }
    }

    private fun publishLines() {
        // Keep romanization and translation in dedicated slots so toggling one
        // never swaps text into the other slot while it is already open.
        subLines = if (displayMode.showsRomanization) romanizedLines else null
        secondarySubLines = if (displayMode.showsTranslation) translatedLines else null
    }

    /** [quiet] says nothing when there is no second script to show. */
    fun toggle(target: LyricsDisplayMode, quiet: Boolean = false) {
        val lines = lines ?: return
        fun toast(message: String): List<String?>? = if (quiet) null else this.toast(message)
        val key = trackKey
        when (target) {
            LyricsDisplayMode.Translated -> {
                // The saved switch, not what is shown: on a song that cannot be translated it could never be turned off.
                val on = !LyricsTranslateMemory.state(context).value
                if (on) showTranslation(quiet = false) else hideTranslation()
                LyricsTranslateMemory.set(context, on)
            }
            LyricsDisplayMode.Romanized -> {
                romanizationJob?.cancel()
                romanizationJob = null
                val romGen = ++romanizationGeneration
                if (displayMode.showsRomanization) {
                    displayMode = LyricsDisplayMode.of(false, displayMode.showsTranslation)
                    publishLines()
                    return
                }
                if (romanizedLines != null) {
                    displayMode = LyricsDisplayMode.of(true, displayMode.showsTranslation)
                    publishLines()
                    return
                }
                romanizationJob = scope.launch {
                    val result = when (val r = romanizer(key, lines)) {
                        is LyricsTranslation.RomanizationResult.Romanized -> r.subLines
                        LyricsTranslation.RomanizationResult.AlreadyRomanized -> toast(context.getString(R.string.ly_toast_already_romanized))
                        LyricsTranslation.RomanizationResult.Unavailable -> toast(context.getString(R.string.ly_toast_romanization_unavailable))
                    }
                    if (romGen == romanizationGeneration && result != null) {
                        romanizedLines = result
                        displayMode = LyricsDisplayMode.of(true, displayMode.showsTranslation)
                        publishLines()
                    }
                }
            }
            else -> Unit
        }
    }

    private fun toast(message: String): List<String?>? {
        showToast(message)
        return null
    }
}

@Composable
internal fun rememberPlayerLyricsUiState(
    trackKey: String,
    lyricsState: LyricsUiState,
    translationLanguage: String,
    lyricsFontScale: Float,
    alwaysRomanizeLyrics: Boolean = false,
): PlayerLyricsUiState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val holder = remember { PlayerLyricsUiState(scope, context) }
    // Same eligibility as the lyrics tab: only synced, sung lyrics translate.
    val lines = (lyricsState as? LyricsUiState.Success)
        ?.takeIf { it.isSynced && it.lines.isNotEmpty() && !it.isInstrumental }
        ?.lines
    LaunchedEffect(trackKey, lines, translationLanguage, alwaysRomanizeLyrics) {
        holder.bind(trackKey, lines, translationLanguage, alwaysRomanizeLyrics)
    }
    val translateOn by LyricsTranslateMemory.state(context)
    LaunchedEffect(trackKey, lines, translationLanguage, alwaysRomanizeLyrics, translateOn) {
        holder.syncTranslation(translateOn)
    }
    LaunchedEffect(lyricsFontScale) { holder.fontScale = lyricsFontScale }
    return holder
}

/**
 * The lyrics screen's own synced list, placed in the Now Playing art area:
 * same rows, styles, word wipe, glow and motion. Styles mirror
 * [ModernLyricsPanel]'s exactly so both screens read 1:1.
 */
@Composable
internal fun PlayerInlineLyrics(
    state: MusicPlayerState,
    player: MusicPlayer,
    lyricsState: LyricsUiState,
    progressState: StateFlow<PlaybackProgressState>,
    lyricsOffsetMs: Long,
    fontScale: Float,
    subLines: List<String?>?,
    displayMode: LyricsDisplayMode,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    secondarySubLines: List<String?>? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onLongClickShare: ((Int) -> Unit)? = null,
) {
    val track = state.current ?: return
    // Each script animates independently so toggling one while the other is
    // visible never jumps row height.
    val subReveal = remember { Animatable(if (subLines != null) 1f else 0f) }
    val secondarySubReveal = remember { Animatable(if (secondarySubLines != null) 1f else 0f) }
    var shownSubLines by remember { mutableStateOf(subLines) }
    var shownSecondarySubLines by remember { mutableStateOf(secondarySubLines) }
    LaunchedEffect(subLines) {
        if (subLines == null) {
            subReveal.animateTo(0f, tween(LYRIC_SUBLINE_CLOSE_MS, easing = FastOutSlowInEasing))
            shownSubLines = null
        } else {
            shownSubLines = subLines
            subReveal.animateTo(1f, tween(LYRIC_SUBLINE_OPEN_MS, easing = FastOutSlowInEasing))
        }
    }
    LaunchedEffect(secondarySubLines) {
        if (secondarySubLines == null) {
            secondarySubReveal.animateTo(0f, tween(LYRIC_SUBLINE_CLOSE_MS, easing = FastOutSlowInEasing))
            shownSecondarySubLines = null
        } else {
            shownSecondarySubLines = secondarySubLines
            secondarySubReveal.animateTo(1f, tween(LYRIC_SUBLINE_OPEN_MS, easing = FastOutSlowInEasing))
        }
    }
    LyricsStateContent(
        lyricsState = lyricsState,
        signature = rememberLyricsSignature(track, lyricsState, accentColor),
        transitionSpec = { fadeIn(tween(ExpressiveMotion.Quick * 2)) togetherWith fadeOut(tween(ExpressiveMotion.Quick * 2)) },
        label = "playerLyricsState",
        modifier = modifier,
    ) { target ->
        when (target) {
            is LyricsUiState.Idle -> Box(Modifier.fillMaxSize())
            is LyricsUiState.Loading -> LyricsSignatureStatus(SignatureMode.Loading)
            is LyricsUiState.Empty, is LyricsUiState.Error -> LyricsSignatureStatus(SignatureMode.NotFound, onRetry)
            is LyricsUiState.Success -> when {
                target.isInstrumental -> ModernEmptyLyricsView(isInstrumental = true, onRetry = onRetry)
                target.isSynced && target.lines.isNotEmpty() -> {
                    val isWordSynced = target.isWordSynced ||
                        remember(target.lines) { target.lines.any { it.hasSyllables } }
                    val isOverallRtl = remember(target.lines) {
                        val meaningful = target.lines.filter { it.text.isNotBlank() && it.text != "♪" }
                        meaningful.isNotEmpty() && meaningful.count { it.isRtl } > meaningful.size / 2
                    }
                    val isAppleMusic = remember(target.source) {
                        target.source?.contains("Apple Music", ignoreCase = true) == true
                    }
                    val currentTextStyle = LocalTextStyle.current
                    val appFont = LocalAppFont.current
                    val boldFont = LocalUseBoldFont.current
                    val lyricsStyle = LocalLyricsStyleState.current.style
                    val themeSpec = lyricsStyle.rememberPlayerSpec()
                    val chosenLeadFont = themeSpec.fontFamily ?: if (LocalIosTheme.current) MaterialTheme.typography.headlineMedium.fontFamily else lyricsLeadFontFamily(boldFont, appFont)
                    val chosenBackingFont = themeSpec.fontFamily ?: if (LocalIosTheme.current) MaterialTheme.typography.titleLarge.fontFamily else lyricsBackingFontFamily(boldFont, appFont)
                    val baseSize = (if (isAppleMusic) 30f else if (isWordSynced) 34f else 32f) * fontScale * themeSpec.fontSizeMultiplier
                    val normalStyle = remember(currentTextStyle, themeSpec, chosenLeadFont, chosenBackingFont, baseSize, appFont, boldFont, lyricsStyle) {
                        currentTextStyle.copy(
                            fontFamily = chosenLeadFont,
                            fontSize = baseSize.sp,
                            lineHeight = (baseSize * themeSpec.lineHeightMultiplier).sp,
                            fontWeight = themeSpec.activeFontWeight,
                            letterSpacing = themeSpec.letterSpacing ?: (-0.6).sp,
                            textMotion = TextMotion.Animated,
                        )
                    }
                    val accompanimentStyle = remember(currentTextStyle, themeSpec, chosenLeadFont, chosenBackingFont, baseSize, appFont, boldFont, lyricsStyle) {
                        val size = baseSize * 0.65f
                        currentTextStyle.copy(
                            fontFamily = chosenBackingFont,
                            fontSize = size.sp,
                            lineHeight = (size * themeSpec.lineHeightMultiplier).sp,
                            fontWeight = themeSpec.inactiveFontWeight,
                            letterSpacing = themeSpec.letterSpacing ?: (-0.3).sp,
                            textMotion = TextMotion.Animated,
                        )
                    }
                    val readingFont = if (LocalIosTheme.current) MaterialTheme.typography.bodyLarge.fontFamily else null
                    val subLineStyle = remember(currentTextStyle, readingFont, fontScale, appFont, boldFont) {
                        currentTextStyle.copy(
                            fontFamily = readingFont ?: lyricsSubLineFontFamily(boldFont, appFont),
                            fontSize = (16f * fontScale).sp,
                            lineHeight = (22f * fontScale).sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = (-0.1).sp,
                            textMotion = TextMotion.Animated,
                        )
                    }
                    CompositionLocalProvider(
                        LocalLayoutDirection provides if (isOverallRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    ) {
                        SyncedLyricsProgressHost(
                            lines = target.lines,
                            isOverallRtl = isOverallRtl,
                            normalStyle = normalStyle,
                            accompanimentStyle = accompanimentStyle,
                            subLineStyle = subLineStyle,
                            subLines = shownSubLines,
                            secondarySubLines = shownSecondarySubLines,
                            subReveal = { subReveal.value },
                            secondarySubReveal = { secondarySubReveal.value },
                            displayMode = displayMode,
                            progressFlow = progressState,
                            state = state,
                            player = player,
                            lyricsOffsetMs = lyricsOffsetMs,
                            lyricsStyle = lyricsStyle,
                            onLongClickLine = onLongClickShare,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                !target.plainLyrics.isNullOrBlank() -> ModernPlainLyricsView(
                    plainLyrics = target.plainLyrics,
                    lyricsFontScale = fontScale,
                    onLongClick = onLongClickShare?.let { { it(-1) } },
                    modifier = Modifier.fillMaxSize(),
                )
                else -> LyricsSignatureStatus(SignatureMode.NotFound, onRetry)
            }
        }
    }
}

/**
 * Player Lyrics' Full Screen and options pair. Same look as the lyrics
 * screen's floating pair and the same [LyricsOptionsMenuDialog], source
 * picker and share sheet behind it; Full Screen opens the lyrics screen.
 */
@Composable
internal fun PlayerLyricsActions(
    ui: PlayerLyricsUiState,
    lyricsState: LyricsUiState,
    track: PlayableTrack,
    progressState: StateFlow<PlaybackProgressState>,
    lyricsOffsetMs: Long,
    resolvedArtworkUrl: String?,
    primaryColor: Color,
    onOpenFullLyrics: () -> Unit,
    onLyricsFontScaleChange: (Float) -> Unit,
    onOpenLyricsOffset: (() -> Unit)?,
    lyricsProviderStatuses: Map<LyricsProvider, LyricsSyncType>,
    onProbeLyricsProviders: (() -> Unit)?,
    onSelectLyricsProvider: ((LyricsProvider) -> Unit)?,
    onTryAnotherLyricsSource: (() -> Unit)?,
) {
    var showOptions by remember { mutableStateOf(false) }
    var showSource by rememberSaveable { mutableStateOf(false) }
    var showShare by rememberSaveable { mutableStateOf(false) }
    var shareLineIndex by rememberSaveable { mutableIntStateOf(-1) }
    LaunchedEffect(ui.shareRequestLineIndex) {
        val req = ui.shareRequestLineIndex ?: return@LaunchedEffect
        shareLineIndex = req
        showShare = true
        ui.shareRequestLineIndex = null
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        LyricsGlassButton(Icons.Rounded.Fullscreen, "Fullscreen lyrics", onOpenFullLyrics)
        Spacer(Modifier.width(10.dp))
        LyricsGlassButton(Icons.Rounded.MoreVert, "Lyrics options") { showOptions = true }
    }
    if (showOptions) {
        LyricsOptionsMenuDialog(
            onDismiss = { showOptions = false },
            onOpenLyricsSource = if (onSelectLyricsProvider != null || onTryAnotherLyricsSource != null) {
                { showSource = true }
            } else null,
            canShareLyrics = lyricsState is LyricsUiState.Success &&
                !lyricsState.isInstrumental &&
                (lyricsState.lines.any { it.text.isNotBlank() } || !lyricsState.plainLyrics.isNullOrBlank()),
            onShareLyrics = {
                shareLineIndex = -1
                showShare = true
            },
            lyricsFontScale = ui.fontScale,
            onLyricsFontScaleChange = {
                ui.fontScale = it
                onLyricsFontScaleChange(it)
            },
            onLyricsFontScalePreview = { ui.fontScale = it },
            displayMode = ui.displayMode,
            translationAvailable = ui.lines != null,
            onToggleTranslation = { ui.toggle(LyricsDisplayMode.Translated) },
            onToggleRomanization = { ui.toggle(LyricsDisplayMode.Romanized) },
            lyricsOffsetMs = lyricsOffsetMs,
            onOpenLyricsOffset = onOpenLyricsOffset,
        )
    }
    if (showSource) {
        LaunchedEffect(Unit) { onProbeLyricsProviders?.invoke() }
        val currentSource = (lyricsState as? LyricsUiState.Success)?.source
        val currentProvider = remember(currentSource) { providerForSource(currentSource) }
        LyricsSourceDialog(
            currentSource = currentSource,
            currentProvider = currentProvider,
            providerStatuses = lyricsProviderStatuses,
            onSelectProvider = { provider ->
                showSource = false
                onSelectLyricsProvider?.invoke(provider)
            },
            onTryAnotherSource = {
                showSource = false
                onTryAnotherLyricsSource?.invoke()
            },
            onDismiss = { showSource = false },
        )
    }
    if (showShare) {
        // A share session keeps the song and line it opened with while playback moves on.
        val snapshot = remember {
            val lines = (lyricsState as? LyricsUiState.Success)?.lines.orEmpty()
            val activeIndex = when {
                shareLineIndex >= 0 -> shareLineIndex
                lines.isNotEmpty() -> activeLineIndex(lines, progressState.value.positionMs + lyricsOffsetMs)
                else -> -1
            }
            buildLyricsSnapshot(
                lyricsState,
                TrackInfo(track.title, track.artist, track.artworkUrl, resolvedArtworkUrl, track, lyricsOffsetMs),
                activeIndex,
            )
        }
        if (snapshot != null) {
            ShareLyricsDialog(
                snapshot = snapshot,
                onDismiss = {
                    showShare = false
                    shareLineIndex = -1
                },
                primaryColor = primaryColor,
            )
        }
    }
}

@Composable
private fun LyricsGlassButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit) {
    val playerForeground = LocalPlayerForeground.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.82f else 1.0f,
        animationSpec = ExpressiveMotion.spatialSpring(),
        label = "playerLyricsButtonScale",
    )
    IconButton(
        onClick = hapticClick(action = onClick),
        interactionSource = interaction,
        modifier = Modifier
            .size(44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .liquidGlassChrome(CircleShape, LocalLiquidGlass.current, LiquidGlassPreset.FloatingControls, interactionSource = interaction)
            .background(liquidGlassContainerColor(playerForeground.copy(alpha = 0.14f))),
    ) {
        Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(24.dp), tint = playerForeground.copy(alpha = 0.90f))
    }
}
