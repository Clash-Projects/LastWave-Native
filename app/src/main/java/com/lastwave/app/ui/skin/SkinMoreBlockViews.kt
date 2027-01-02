package com.lastwave.app.ui.skin

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.lastwave.app.R
import com.lastwave.app.data.generate.LocalAudioFormats
import com.lastwave.app.data.genre.GenreResolver
import com.lastwave.app.data.local.AccentMode
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.lyrics.LyricsTranslation
import com.lastwave.app.data.lyrics.translationWireTarget
import com.lastwave.app.data.repository.ThemeRepository
import com.lastwave.app.data.skin.SkinAction
import com.lastwave.app.data.skin.SkinAppSetting
import com.lastwave.app.data.skin.SkinBarStyle
import com.lastwave.app.data.skin.SkinBlurEdge
import com.lastwave.app.data.skin.SkinCommand
import com.lastwave.app.data.skin.SkinElement
import com.lastwave.app.data.skin.SkinPlayer
import com.lastwave.app.data.skin.SkinPlayerElement
import com.lastwave.app.data.skin.SkinSettingType
import com.lastwave.app.data.skin.SkinStore
import com.lastwave.app.data.skin.allElements
import com.lastwave.app.data.skin.isSinging
import com.lastwave.app.data.skin.skinLink
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.navigation.AppRouteNavBridge
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.player.LocalPlayerViewModel
import com.lastwave.app.ui.player.LyricsUiState
import com.lastwave.app.ui.player.rememberBestPartAhead
import com.lastwave.app.ui.player.ModernLyricsPanel
import com.lastwave.app.ui.player.QueuePanel
import com.lastwave.app.ui.player.VolumeSlider
import com.lastwave.app.ui.player.activeLineIndex
import com.lastwave.app.ui.theme.LayerBackdrop
import com.lastwave.app.ui.theme.LocalLiquidGlassBackdrop
import com.lastwave.app.ui.theme.isDeviceGlassCapable
import com.lastwave.app.ui.theme.liquidGlass
import com.lastwave.app.ui.theme.liquidGlassSource
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SkinBlockDependencies {
    fun skinStore(): SkinStore
    fun themeRepository(): ThemeRepository
    fun settingsPreferences(): SettingsPreferences
    fun genreResolver(): GenreResolver
}

internal fun skinDeps(context: Context) =
    EntryPointAccessors.fromApplication(context.applicationContext, SkinBlockDependencies::class.java)

/** States the page needs over time; null fields are states no element asks for. */
internal class SkinFacts(val singing: State<Boolean>?, val genre: String?, val bestPart: Long?)

/** `singing` and `genres` are only worked out when an element's `when` or `states` name them. */
@Composable
internal fun rememberSkinFacts(
    spec: SkinPlayer,
    track: PlayableTrack,
    lyrics: SkinLyricsSource?,
    progressState: StateFlow<PlaybackProgressState>,
): SkinFacts {
    val used = remember(spec) {
        spec.allElements.flatMap { e -> e.conditions + e.motion?.states.orEmpty().map { it.condition } }.map { it.name }.toSet()
    }
    val context = LocalContext.current
    // The app's own cache only: a genre some other screen already looked up.
    val genre = if ("genres" in used) remember(context) { skinDeps(context) }.genreResolver().peekCached(track.title, track.artist) else null
    val singing = if ("singing" in used) {
        val lines = (lyrics?.state as? LyricsUiState.Success)?.takeIf { it.isSynced }?.lines.orEmpty()
        val progress = progressState.collectAsStateWithLifecycle()
        val offset by rememberUpdatedState(lyrics?.offsetMs ?: 0L)
        remember(lines, progress) { derivedStateOf { isSinging(progress.value.positionMs + offset, lines) } }
    } else null
    val bestPart = rememberBestPartAhead(track, lyrics?.state ?: LyricsUiState.Idle, progressState, lyrics?.offsetMs ?: 0L)
    return SkinFacts(singing, genre, bestPart)
}

/** The song [n] places ahead: 1 is the next one. Under shuffle it asks the player. */
internal fun SkinPage.upcomingTrack(n: Int): PlayableTrack? {
    if (n == 1) return nextTrack()
    val queue = state.queue
    val index = when {
        queue.size < 2 -> -1
        state.shuffleEnabled -> player.peekUpcomingIndices(n).getOrNull(n - 1) ?: -1
        state.currentIndex + n <= queue.lastIndex -> state.currentIndex + n
        state.repeatMode == Player.REPEAT_MODE_ALL -> (state.currentIndex + n) % queue.size
        else -> -1
    }
    return queue.getOrNull(index)
}

/** `cover`, `previous` or `next1` to `next10`. */
internal fun SkinPage.queueTrack(source: String): PlayableTrack? = when (source) {
    "cover" -> track
    "previous" -> if (state.shuffleEnabled) null else state.queue.getOrNull(state.currentIndex - 1)
    else -> source.removePrefix("next").toIntOrNull()?.takeIf { it in 1..10 }?.let { upcomingTrack(it) }
}

private val QueueToken = Regex("next([0-9]{1,2})(title|artist)")

/** `{next2title}` to `{next10artist}`; null for any other token. */
internal fun SkinPage.queueToken(token: String): String? {
    val match = QueueToken.matchEntire(token) ?: return null
    val n = match.groupValues[1].toInt().takeIf { it in 2..10 } ?: return null
    val song = upcomingTrack(n)
    return if (match.groupValues[2] == "title") song?.title.orEmpty() else song?.artist.orEmpty()
}

/** `{translation}`, `{size}` and `{genres}`, each only from what the app already holds. */
@Composable
internal fun rememberFactTokens(template: String, page: SkinPage): Map<String, String> {
    if (FactTokens.none { "{$it}" in template }) return emptyMap()
    val track = page.track
    val context = LocalContext.current
    val tokens = HashMap<String, String>()
    if ("{genres}" in template) {
        tokens["genres"] = remember(context) { skinDeps(context) }.genreResolver().peekCached(track.title, track.artist).orEmpty()
    }
    if ("{size}" in template) {
        val bytes by produceState<Long?>(null, track.playbackUrl) { value = withContext(Dispatchers.IO) { fileSize(context, track.playbackUrl) } }
        tokens["size"] = bytes?.let { Formatter.formatShortFileSize(context, it) }.orEmpty()
    }
    if ("{translation}" in template) tokens["translation"] = rememberTranslatedLine(page)
    return tokens
}

/** The sung line in the app's translation, when it made one for this song before. */
@Composable
private fun rememberTranslatedLine(page: SkinPage): String {
    val source = page.lyrics ?: return ""
    val lines = (source.state as? LyricsUiState.Success)?.takeIf { it.isSynced && !it.isInstrumental }?.lines.orEmpty()
    // The same key and target the lyrics page translates with, so its cache answers.
    val key = page.track.videoId ?: "${page.track.artist}|${page.track.title}"
    val target = translationWireTarget(source.language)
    val subLines by produceState<List<String?>?>(null, lines, key, target) {
        value = if (lines.isEmpty()) null else LyricsTranslation.cached(key, lines, target)
    }
    val translated = subLines ?: return ""
    val progress = page.progressState.collectAsStateWithLifecycle()
    val offset by rememberUpdatedState(source.offsetMs)
    val line by remember(translated, lines, progress) {
        derivedStateOf { translated.getOrNull(activeLineIndex(lines, progress.value.positionMs + offset)).orEmpty() }
    }
    return line
}

private fun fileSize(context: Context, url: String?): Long? {
    val path = LocalAudioFormats.importedPathOrNull(url) ?: return null
    if (!path.startsWith("content://")) return File(path).length().takeIf { it > 0 }
    return runCatching {
        context.contentResolver.query(Uri.parse(path), arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0).takeIf { it > 0 } else null
        }
    }.getOrNull()
}

private val FactTokens = listOf("translation", "size", "genres")

/** A picture of a song in the queue, or the skin's own picture when there is no such song. */
@Composable
internal fun SkinQueuePicture(element: SkinElement, page: SkinPage) {
    val song = page.queueTrack(element.extra.source ?: return)
    val shape = RoundedCornerShape(element.corner.dp)
    val sized = Modifier.fillMaxWidth().then(if (element.height == null) Modifier.aspectRatio(1f) else Modifier.fillMaxHeight()).clip(shape)
    if (song != null) {
        ArtworkImage(name = song.title, artist = song.artist, embeddedUrl = song.artworkUrl, fallbackIcon = Icons.Rounded.MusicNote, modifier = sized)
    } else {
        val file = remember(page.skin, element.image) { page.skin.file(element.image) } ?: return
        AsyncImage(model = file, contentDescription = null, contentScale = ContentScale.Crop, modifier = sized)
    }
}

/** Records the page's background for glass blocks, and for blur bands even while the app's glass is off. */
@Composable
internal fun Modifier.skinBackdropSource(backdrop: LayerBackdrop?, spec: SkinPlayer): Modifier {
    val blurs = remember(spec) { spec.allElements.any { it.type == SkinPlayerElement.BLUR } }
    return if (backdrop != null && blurs && isDeviceGlassCapable()) layerBackdrop(backdrop) else liquidGlassSource(backdrop)
}

/** Blurs the page's background behind it, stronger toward its edge; a tinted band where that cannot run. */
@Composable
internal fun SkinBlurBand(element: SkinElement, page: SkinPage) {
    val extra = element.extra
    val shape = remember(element.corner) { RoundedCornerShape(element.corner.dp) }
    val tints = remember(extra.tints) { extra.tints.map { it.toColor() } }
    val backdrop = LocalSkinGlass.current
    val sized = Modifier.fillMaxWidth().then(if (element.height == null) Modifier.height(96.dp) else Modifier.fillMaxHeight())
    // Same test as [skinBackdropSource], so a band never samples a background nobody recorded.
    val live = backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isDeviceGlassCapable()
    val band = if (live) {
        sized.drawPlainBackdrop(
            backdrop = backdrop!!,
            shape = { shape },
            effects = { if (extra.blur > 0f) blur(extra.blur.dp.toPx()) },
            onDrawBackdrop = { drawBackdrop ->
                drawBackdrop()
                if (extra.edge != SkinBlurEdge.NONE) {
                    edgeBrush(extra.edge, listOf(Color.Transparent, Color.White), size)?.let { drawRect(it, blendMode = BlendMode.DstIn) }
                }
            },
            onDrawSurface = { edgeBrush(extra.edge, tints, size)?.let { drawRect(it) } },
        )
    } else {
        val fallback = tints.ifEmpty { listOf(Color.Black.copy(alpha = if (page.foreground.luminance() > 0.5f) 0.45f else 0.2f)) }
        sized.clip(shape).drawBehind {
            edgeBrush(extra.edge, if (extra.edge == SkinBlurEdge.NONE) fallback else listOf(Color.Transparent) + fallback, size)?.let { drawRect(it) }
        }
    }
    Spacer(band)
}

/** [colors] from the band's weak side to its strong one; null for none. */
private fun edgeBrush(edge: SkinBlurEdge, colors: List<Color>, size: Size): Brush? = when {
    colors.isEmpty() -> null
    colors.size == 1 && edge == SkinBlurEdge.NONE -> Brush.verticalGradient(listOf(colors[0], colors[0]))
    else -> {
        val stops = if (colors.size == 1) listOf(Color.Transparent, colors[0]) else colors
        when (edge) {
            SkinBlurEdge.NONE, SkinBlurEdge.BOTTOM -> Brush.verticalGradient(stops)
            SkinBlurEdge.TOP -> Brush.verticalGradient(stops.reversed())
            SkinBlurEdge.RADIAL -> Brush.radialGradient(stops, radius = size.maxDimension.coerceAtLeast(1f) / 2)
        }
    }
}

/** Two cards, two pills or the volume bar along the bottom of a page. */
@Composable
internal fun SkinBottomBar(element: SkinElement, page: SkinPage) {
    val shape = remember(element.corner) { RoundedCornerShape(element.corner.dp) }
    val height = if (element.height == null) Modifier.height(if (element.extra.bar == SkinBarStyle.PILLS) 48.dp else 64.dp) else Modifier.fillMaxHeight()
    Row(Modifier.fillMaxWidth().then(height), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when (element.extra.bar) {
            SkinBarStyle.CARDS -> {
                val line = rememberLyricTokens("{line}", page)["line"].orEmpty().ifBlank { page.track.title }
                BarCard(element, page, shape, stringResource(R.string.skin_cd_lyrics), page.onOpenLyrics) {
                    BarText(line, page, bold = true)
                }
                val next = page.nextTrack()
                BarCard(element, page, shape, stringResource(R.string.skin_cd_queue), page.onOpenQueue) {
                    if (next != null) {
                        ArtworkImage(
                            name = next.title, artist = next.artist, embeddedUrl = next.artworkUrl, fallbackIcon = Icons.Rounded.MusicNote,
                            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            BarText(next.title, page, bold = true)
                            BarText(next.artist, page, bold = false)
                        }
                    } else {
                        BarText(stringResource(R.string.player_playing_queue), page, bold = true)
                    }
                }
            }
            SkinBarStyle.PILLS -> {
                BarCard(element, page, shape, null, page.onOpenLyrics) { BarPill(Icons.Rounded.Lyrics, stringResource(R.string.player_lyrics), page) }
                BarCard(element, page, shape, null, page.onOpenQueue) {
                    BarPill(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.player_playing_queue), page)
                }
            }
            SkinBarStyle.VOLUME -> Box(Modifier.weight(1f).fillMaxHeight().barSurface(element, page, shape).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalLiquidGlassBackdrop provides LocalSkinGlass.current) {
                    VolumeSlider(volume = page.state.appVolume, onVolumeChange = page.player::setAppVolume, primaryColor = element.color?.toColor() ?: page.accent)
                }
            }
        }
    }
}

@Composable
private fun RowScope.BarCard(
    element: SkinElement,
    page: SkinPage,
    shape: Shape,
    label: String?,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    val sounds = LocalSkinSounds.current
    Row(
        Modifier.weight(1f).fillMaxHeight().barSurface(element, page, shape)
            .clickable(role = Role.Button, onClickLabel = label) { sounds?.play(com.lastwave.app.data.skin.SkinSound.TAP); onClick() }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        content = content,
    )
}

/** Glass when asked, then `fill` or `color`, else a faint wash of the page's ink. */
@Composable
private fun Modifier.barSurface(element: SkinElement, page: SkinPage, shape: Shape): Modifier {
    val backdrop = LocalSkinGlass.current
    val fill = (element.extra.fill ?: element.color)?.toColor()
    val glass = when {
        !element.block.glass -> clip(shape)
        backdrop != null -> liquidGlass(backdrop, shape, interactive = false, forceDark = page.foreground.luminance() > 0.5f).clip(shape)
        else -> clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f))
    }
    return glass.background(fill ?: if (element.block.glass) Color.Transparent else page.foreground.copy(alpha = 0.12f))
}

@Composable
private fun BarText(text: String, page: SkinPage, bold: Boolean) = Text(
    text,
    color = if (bold) page.foreground else page.foreground.copy(alpha = 0.7f),
    fontSize = if (bold) 14.sp else 12.sp,
    fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)

@Composable
private fun BarPill(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, page: SkinPage) {
    Icon(icon, contentDescription = null, tint = page.foreground, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(8.dp))
    BarText(text, page, bold = true)
}

/** The app's own lyrics or queue view, with everything it does, inside a skin page. */
@Composable
internal fun SkinAppView(element: SkinElement, page: SkinPage) {
    val area = LocalSkinArea.current
    // Inside a scroll the view would get endless room, which a list cannot take.
    val bounded = Modifier.layout { measurable, room ->
        val placeable = measurable.measure(if (room.hasBoundedHeight) room else room.copy(maxHeight = maxOf(area.size.height, room.minHeight)))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
    Column(bounded.fillMaxWidth().fillMaxHeight()) {
        val queue = element.type == SkinPlayerElement.APP_QUEUE
        if (element.extra.header) {
            Text(
                stringResource(if (queue) R.string.player_playing_queue else R.string.player_lyrics),
                color = page.foreground,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        CompositionLocalProvider(LocalLiquidGlassBackdrop provides LocalSkinGlass.current) {
            if (queue) QueuePanel(page.state, page.player, modifier = Modifier.weight(1f).fillMaxWidth())
            else SkinAppLyrics(page, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun SkinAppLyrics(page: SkinPage, modifier: Modifier) {
    val viewModel = LocalPlayerViewModel.current ?: return
    val lyrics = page.lyrics ?: return
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val statuses by viewModel.lyricsProviderStatuses.collectAsStateWithLifecycle()
    ModernLyricsPanel(
        state = page.state,
        player = page.player,
        lyricsState = lyrics.state,
        progressState = page.progressState,
        onRetry = viewModel::retryLyrics,
        onOpenLyricsOffset = { page.actions.open = SkinAction.LYRICS_OFFSET },
        lyricsFontScale = settings.lyricsFontScale,
        onLyricsFontScaleChange = viewModel::setLyricsFontScale,
        lyricsStyle = settings.lyricsStyle,
        onLyricsStyleChange = viewModel::setLyricsStyle,
        modifier = modifier,
        lyricsOffsetMs = lyrics.offsetMs,
        translationLanguage = lyrics.language,
        primaryColor = page.accent,
        secondaryColor = page.accent,
        tertiaryColor = page.accent,
        lyricsProviderStatuses = statuses,
        onProbeLyricsProviders = viewModel::probeLyricsProviders,
        onSelectLyricsProvider = viewModel::selectLyricsProvider,
        onTryAnotherLyricsSource = viewModel::tryAnotherLyricsSource,
    )
}

@Composable
internal fun commandLabel(command: SkinCommand): String = when (command) {
    is SkinCommand.Set -> stringResource(R.string.skin_cmd_set)
    is SkinCommand.Link -> stringResource(R.string.skin_cmd_link)
    is SkinCommand.Search -> stringResource(R.string.search_cd)
    is SkinCommand.App -> stringResource(R.string.skin_cmd_app)
}

/** Does a tapped `set:`, `link:`, `search:` or `app:` action once, then lets it go. */
@Composable
internal fun SkinCommandHost(page: SkinPage, command: SkinCommand) {
    val context = LocalContext.current
    val bridge: AppRouteNavBridge? = if (command is SkinCommand.Search) hiltViewModel<AppRouteNavBridge>() else null
    LaunchedEffect(command) {
        val deps = skinDeps(context)
        val track = page.track
        val value: (String) -> String? = { token ->
            when (token) {
                "title" -> track.title
                "artist" -> track.artist
                "album" -> track.album.orEmpty()
                else -> stateToken(token, page.state, page::nextTrack) ?: page.queueToken(token)
            }
        }
        when (command) {
            is SkinCommand.Set -> {
                val setting = page.skin.settings.firstOrNull { it.id == command.id }
                    // Picking a new picture deletes the one the user chose, so only they may change it.
                    ?.takeIf { it.type != SkinSettingType.PICTURE }
                val raw = command.value ?: if (setting?.type == SkinSettingType.SWITCH) {
                    (page.skin.values[setting.id]?.toBoolean() != true).toString()
                } else null
                val clean = raw?.let { setting?.valid(it) }
                if (setting != null && clean != null) withContext(NonCancellable) { deps.skinStore().setSetting(page.skin.id, setting.id, clean) }
            }
            is SkinCommand.Link -> skinLink(command.template, value)?.let { url ->
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: ActivityNotFoundException) {
                }
            }
            is SkinCommand.Search -> {
                page.onCollapse()
                bridge?.routeNavigator?.navigateTo(Screen.Search.createRoute(fillSkinText(command.template, value).take(200)))
            }
            is SkinCommand.App -> withContext(NonCancellable) {
                when (command.setting) {
                    SkinAppSetting.BLUR -> deps.settingsPreferences().setMenuBlur(command.on)
                    SkinAppSetting.GLASS -> deps.themeRepository().setLiquidGlass(command.on)
                    SkinAppSetting.PUREBLACK -> deps.themeRepository().setAmoled(command.on)
                    SkinAppSetting.DYNAMICCOLOR -> deps.themeRepository().setMode(if (command.on) AccentMode.DYNAMIC else AccentMode.MANUAL)
                }
            }
        }
        if (page.actions.command === command) page.actions.command = null
    }
}
