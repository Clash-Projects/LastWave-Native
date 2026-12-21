package com.lastwave.app.ui.skin

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinBackgroundType
import com.lastwave.app.data.skin.SkinColor
import com.lastwave.app.data.skin.SkinMini
import com.lastwave.app.data.skin.SkinParser
import com.lastwave.app.data.skin.SkinPlayer
import com.lastwave.app.data.skin.SkinPlayerElement
import com.lastwave.app.data.skin.SkinPress
import com.lastwave.app.ui.player.MiniPlayerAwareSnackbarHost
import com.lastwave.app.ui.theme.LocalIsDarkTheme
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/** Settings > Skins > edit: the common parts of a skin as controls, applied to the app as they change. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkinEditorScreen(onBack: () -> Unit, viewModel: SkinEditorViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val skin by viewModel.skin.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val (canUndo, canRedo) = viewModel.steps.collectAsStateWithLifecycle().value
    val snackbar = remember { SnackbarHostState() }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) viewModel.export(uri)
    }
    LaunchedEffect(notice) {
        val saved = notice ?: return@LaunchedEffect
        snackbar.showSnackbar(context.getString(if (saved) R.string.skin_saved else R.string.skin_save_failed))
        // Cleared last: clearing changes this effect's key, which would cancel the message.
        viewModel.clearNotice()
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(skin?.name ?: stringResource(R.string.skin_edit), maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) }
                },
                actions = {
                    if (canUndo || canRedo) {
                        IconButton(enabled = canUndo, onClick = { viewModel.step(back = true) }) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = stringResource(R.string.skin_set_undo))
                        }
                        IconButton(enabled = canRedo, onClick = { viewModel.step(back = false) }) {
                            Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = stringResource(R.string.skin_set_redo))
                        }
                    }
                    IconButton(onClick = { exporter.launch("${skin?.id ?: "skin"}.lwp") }) {
                        Icon(Icons.Rounded.SaveAlt, contentDescription = stringResource(R.string.skin_export))
                    }
                },
            )
        },
        snackbarHost = { MiniPlayerAwareSnackbarHost(snackbar) },
    ) { padding ->
        skin?.let { current ->
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 120.dp),
            ) {
                ColorSection(current, viewModel)
                LookSection(current, viewModel)
                PlayerSection(current.player, viewModel)
                MiniSection(current.mini, viewModel)
            }
        }
    }
}

@Composable
private fun ColorSection(skin: Skin, viewModel: SkinEditorViewModel) {
    Heading(R.string.skin_ed_colors)
    val appIsDark = LocalIsDarkTheme.current
    var dark by remember { mutableStateOf(appIsDark) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = dark, onClick = { dark = true }, label = { Text(stringResource(R.string.skin_ed_dark)) })
        FilterChip(selected = !dark, onClick = { dark = false }, label = { Text(stringResource(R.string.skin_ed_light)) })
    }
    val colors = if (dark) skin.theme.dark else skin.theme.light
    val mode = if (dark) "dark" else "light"
    val scheme = MaterialTheme.colorScheme
    listOf(
        ColorRole(R.string.skin_ed_accent, "accent", colors.accent, scheme.primary),
        ColorRole(R.string.skin_ed_background, "background", colors.background, scheme.background),
        ColorRole(R.string.skin_ed_surface, "surface", colors.surface, scheme.surface),
        ColorRole(R.string.skin_ed_container, "container", colors.container, scheme.surfaceContainer),
        ColorRole(R.string.skin_ed_ink, "ink", colors.ink, scheme.onSurface),
        ColorRole(R.string.skin_ed_muted, "muted", colors.muted, scheme.onSurfaceVariant),
        ColorRole(R.string.skin_ed_line, "line", colors.line, scheme.outline),
    ).forEach { role ->
        ColorRow(role.label, role.value, role.shown) { viewModel.set("theme.colors.$mode.${role.key}", it) }
    }
}

private class ColorRole(val label: Int, val key: String, val value: SkinColor?, val shown: Color)

@Composable
private fun LookSection(skin: Skin, viewModel: SkinEditorViewModel) {
    val theme = skin.theme
    val pickFont = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.setFile("theme.font", "font", uri)
    }
    val noFile: String? = null
    Heading(R.string.skin_ed_look)
    Choices(R.string.skin_ed_corners, listOf("default", "square", "round"), theme.corners.name) { viewModel.set("theme.corners", it) }
    Amount(R.string.skin_ed_corner_scale, theme.cornerScale, 0f..2f) { viewModel.set("theme.cornerScale", it) }
    Amount(R.string.skin_ed_outline, theme.outline, 0f..4f) { viewModel.set("theme.outline", it) }
    // Any type: file pickers rarely know fonts. The store refuses what it can't use.
    PickRow(R.string.skin_ed_font, theme.font, { viewModel.set("theme.font", noFile) }) { pickFont.launch(arrayOf("*/*")) }
    Toggle(R.string.skin_ed_glass, theme.glass) { viewModel.set("theme.glass", it) }
    Toggle(R.string.skin_ed_cover_tint, theme.coverTint) { viewModel.set("theme.coverTint", it) }
    Choices(R.string.skin_ed_motion, listOf("default", "fade", "cut", "flicker", "glitch"), theme.motion.name) { viewModel.set("theme.motion", it) }
    Toggle(R.string.skin_ed_flicker, theme.press == SkinPress.FLICKER) { viewModel.set("theme.press", if (it) "flicker" else null) }
    Toggle(R.string.skin_ed_terminal, theme.lyrics != null) { viewModel.set("theme.lyrics", if (it) "terminal" else null) }
    Toggle(R.string.skin_ed_tree, theme.queue != null) { viewModel.set("theme.queue", if (it) "tree" else null) }
}

@Composable
private fun PlayerSection(player: SkinPlayer?, viewModel: SkinEditorViewModel) {
    Heading(R.string.skin_ed_player)
    // Switching off only sets a flag, so a skin's own layout comes back when it is switched on again.
    Toggle(R.string.skin_ed_player_own, player != null) { viewModel.set("player.enabled", it) }
    if (player == null) return
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.setFile("player.background.image", "background", uri)
    }
    val bg = player.background
    Choices(R.string.skin_ed_bg, listOf("default", "color", "gradient", "image", "artwork"), bg.type.name) { viewModel.set("player.background.type", it) }
    when (bg.type) {
        SkinBackgroundType.COLOR ->
            ColorRow(R.string.skin_ed_bg, bg.color, MaterialTheme.colorScheme.background) { viewModel.set("player.background.color", it) }
        SkinBackgroundType.GRADIENT -> {
            // The two ends are editable; a skin's colours in between stay.
            val colors = bg.colors.let { if (it.size >= 2) it else List(2) { _ -> it.firstOrNull() ?: SkinColor(0xFF000000) } }
            listOf(0, colors.lastIndex).forEach { i ->
                ColorRow(R.string.skin_ed_bg, colors[i], Color.Black) { picked ->
                    val next = colors.toMutableList().also { it[i] = SkinParser.color(picked) ?: SkinColor(0xFF000000) }
                    viewModel.set("player.background.colors", JsonArray(next.map { JsonPrimitive(it.hex()) }))
                }
            }
        }
        SkinBackgroundType.IMAGE -> PickRow(R.string.skin_ed_bg_image, bg.image, null) { pickImage.launch(arrayOf("image/*")) }
        else -> Unit
    }
    if (bg.type != SkinBackgroundType.DEFAULT) {
        Amount(R.string.skin_ed_dim, bg.dim, 0f..1f) { viewModel.set("player.background.dim", it) }
    }
    ColorRow(R.string.skin_ed_ink, player.foreground, Color.White) { viewModel.set("player.foreground", it) }
    ColorRow(R.string.skin_ed_accent, player.accent, player.foreground?.toColor() ?: Color.White) { viewModel.set("player.accent", it) }
    val art = player.artwork
    Choices(R.string.skin_ed_cover, listOf("rounded", "square", "circle"), art.shape.name) { viewModel.set("player.artwork.shape", it) }
    Amount(R.string.skin_ed_cover_size, art.size, 0.3f..1f) { viewModel.set("player.artwork.size", it) }
    Toggle(R.string.skin_ed_spin, art.spin) { viewModel.set("player.artwork.spin", it) }
    Amount(R.string.skin_ed_beat, art.beat, 0f..1f) { viewModel.set("player.artwork.beat", it) }
    Choices(R.string.skin_ed_seekbar, listOf("default", "wavy", "waveform"), player.seekbar.name) { viewModel.set("player.seekbar", it) }
    Toggle(R.string.skin_ed_caps, player.info.uppercase) { viewModel.set("player.info.uppercase", it) }
    Choices(R.string.skin_ed_visualizer, listOf("bars", "mirror", "line", "ring"), player.visualizer.style.name) { viewModel.set("player.visualizer.style", it) }

    val free = player.pages.isNotEmpty()
    Toggle(R.string.skin_ed_free, free) { viewModel.setFree(it) }
    if (free) SkinArranger(player, viewModel) else PartsList(player.layout, viewModel)
}

/** The column layout: which parts there are, top to bottom. */
@Composable
private fun PartsList(layout: List<SkinPlayerElement>, viewModel: SkinEditorViewModel) {
    fun save(next: List<SkinPlayerElement>) {
        viewModel.set("player.layout", JsonArray(next.map { JsonPrimitive(it.key) }))
    }
    Text(stringResource(R.string.skin_ed_parts), Modifier.padding(top = 12.dp))
    layout.forEachIndexed { i, part ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(part.key, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (i > 0) {
                IconButton(onClick = { save(layout.toMutableList().also { it.add(i - 1, it.removeAt(i)) }) }) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "${stringResource(R.string.skin_ed_up)}: ${part.key}")
                }
            }
            // An empty layout means the default one, so the last part stays.
            if (layout.size > 1) {
                TextButton(onClick = { save(layout.filterIndexed { at, _ -> at != i }) }) { Text(stringResource(R.string.skin_ed_remove)) }
            }
        }
    }
    if (layout.size < MAX_PARTS) {
        val missing = LayoutParts.filter { it == SkinPlayerElement.SPACER || it !in layout }
        Choices(R.string.skin_ed_add, missing.map { it.key }, selected = null) { key -> save(layout + missing.first { it.key == key }) }
    }
}

@Composable
private fun MiniSection(mini: SkinMini?, viewModel: SkinEditorViewModel) {
    Heading(R.string.skin_ed_mini)
    Toggle(R.string.skin_ed_mini_own, mini != null) { viewModel.set("miniPlayer.enabled", it) }
    if (mini == null) return
    val scheme = MaterialTheme.colorScheme
    ColorRow(R.string.skin_ed_background, mini.background, scheme.surfaceContainerHigh) { viewModel.set("miniPlayer.background", it) }
    ColorRow(R.string.skin_ed_ink, mini.foreground, scheme.onSurface) { viewModel.set("miniPlayer.foreground", it) }
    Amount(R.string.skin_ed_height, mini.height, 52f..80f) { viewModel.set("miniPlayer.height", it) }
    Amount(R.string.skin_ed_corner_scale, mini.corner, 0f..40f) { viewModel.set("miniPlayer.corner", it) }
    Choices(R.string.skin_ed_cover, listOf("rounded", "square", "circle"), mini.artworkShape.name) { viewModel.set("miniPlayer.artworkShape", it) }
    Toggle(R.string.skin_ed_previous, mini.previous) { viewModel.set("miniPlayer.previous", it) }
    Toggle(R.string.skin_ed_progress, mini.progress) { viewModel.set("miniPlayer.progress", it) }
    Toggle(R.string.skin_ed_caps, mini.uppercase) { viewModel.set("miniPlayer.uppercase", it) }
}

private val LayoutParts = listOf(
    SkinPlayerElement.TOP_BAR, SkinPlayerElement.ARTWORK, SkinPlayerElement.INFO, SkinPlayerElement.SEEKBAR,
    SkinPlayerElement.CONTROLS, SkinPlayerElement.ACTIONS, SkinPlayerElement.VISUALIZER, SkinPlayerElement.SPACER,
)
private const val MAX_PARTS = 16

/** The part's name in `skin.json`. */
internal val SkinPlayerElement.key: String get() = name.lowercase().replace("_", "")
