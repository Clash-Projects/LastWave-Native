package com.lastwave.app.ui.setup

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lastwave.app.R
import kotlin.math.abs
import kotlin.math.sin

private const val MaxStyles = 3
private const val MaxArtists = 8

private fun Set<String>.toggle(item: String) = if (item in this) this - item else this + item

private fun LazyGridScope.full(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
internal fun TastePage(
    artists: SetupArtistsViewModel,
    genres: Set<String>,
    moods: Set<String>,
    onGenres: (Set<String>) -> Unit,
    onMoods: (Set<String>) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(148.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        full("header") { PageHeader(stringResource(R.string.setup_taste), stringResource(R.string.setup_taste_hint)) }
        full("genres") { Section(stringResource(R.string.setup_genres), genres.size) }
        itemsIndexed(GenreArtists.keys.toList(), key = { _, it -> it }) { i, genre ->
            val cover = GenreArtists.getValue(genre).first()
            LaunchedEffect(cover, artists.attempt) { artists.load(cover) }
            SoundCard(
                genre, (i * 47 + 330) % 360f, artists.photos[cover], genre in genres,
                genre in genres || genres.size < MaxStyles, Modifier.reveal(2 + i % 6),
            ) { onGenres(genres.toggle(genre)) }
        }
        full("moods") { Section(stringResource(R.string.setup_styles), moods.size) }
        itemsIndexed(MoodArtists.keys.toList(), key = { _, it -> it }) { i, mood ->
            val cover = MoodArtists.getValue(mood)
            LaunchedEffect(cover, artists.attempt) { artists.load(cover) }
            SoundCard(
                mood, (i * 61 + 175) % 360f, artists.photos[cover], mood in moods,
                mood in moods || moods.size < MaxStyles, Modifier.reveal(i % 4),
            ) { onMoods(moods.toggle(mood)) }
        }
    }
}

@Composable
private fun Section(title: String, picked: Int) {
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("$picked / $MaxStyles", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

/** Poster card: a colour wash, the logo's bars, the artist who fronts the style and a scrim for the title. */
@Composable
private fun SoundCard(
    label: String,
    hue: Float,
    photo: String?,
    picked: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val motion = setupMotion()
    val shape = RoundedCornerShape(24.dp)
    val zoom by animateFloatAsState(if (picked && motion) 1.14f else 1f, label = "zoom")
    val light = remember(hue) { Color.hsl(hue, .72f, .46f) }
    val deep = remember(hue) { Color.hsl((hue + 45f) % 360f, .78f, .2f) }
    Box(
        modifier.aspectRatio(1.3f).alpha(if (enabled) 1f else .4f).burst(picked)
            .tap(enabled, Role.Checkbox, onClick).semantics { selected = picked }
            .clip(shape).background(Brush.linearGradient(listOf(light, deep))),
    ) {
        Canvas(Modifier.matchParentSize()) {
            val pitch = size.width / 11f
            repeat(11) { i ->
                val height = size.height * (.18f + .5f * abs(sin(i * .8f + hue)))
                drawRoundRect(
                    Color.White.copy(alpha = .09f), Offset(i * pitch + pitch * .2f, (size.height - height) / 2f),
                    Size(pitch * .55f, height), CornerRadius(pitch),
                )
            }
        }
        if (photo != null) {
            AsyncImage(
                photo, null,
                Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(.72f)
                    .graphicsLayer { scaleX = zoom; scaleY = zoom },
                contentScale = ContentScale.Crop,
            )
        }
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0.24f to light, 0.66f to light.copy(alpha = .12f))))
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to deep.copy(alpha = .94f))))
        Text(
            label,
            Modifier.align(Alignment.BottomStart).padding(14.dp),
            color = Color.White,
            fontFamily = DisplayFont,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 20.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (picked) Box(Modifier.matchParentSize().border(3.dp, Color.White, shape))
        CheckBadge(picked, Modifier.align(Alignment.TopEnd).padding(10.dp), Color.White, deep)
    }
}

@Composable
internal fun CheckBadge(visible: Boolean, modifier: Modifier, fill: Color, ink: Color) {
    val motion = setupMotion()
    AnimatedVisibility(
        visible, modifier,
        enter = if (motion) scaleIn(com.lastwave.app.ui.common.ExpressiveMotion.spatialFast()) + fadeIn() else fadeIn(),
        exit = scaleOut() + fadeOut(),
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = ink)
        }
    }
}

@Composable
internal fun ArtistsPage(
    artists: SetupArtistsViewModel,
    genres: Set<String>,
    picked: List<String>,
    onPicked: (List<String>) -> Unit,
) {
    val focus = LocalFocusManager.current
    val suggested = remember(genres) { suggestedArtists(genres) }
    val shown = if (artists.query.isBlank()) suggested else artists.results.orEmpty()
    fun toggle(name: String) {
        if (name in picked) onPicked(picked - name) else if (picked.size < MaxArtists) onPicked(picked + name)
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(96.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        full("header") {
            Column {
                PageHeader(stringResource(R.string.setup_artists), stringResource(R.string.setup_artist_hint, MaxArtists))
                OutlinedTextField(
                    value = artists.query,
                    onValueChange = artists::search,
                    placeholder = { Text(stringResource(R.string.setup_artist_search)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = {
                        if (artists.query.isNotEmpty()) IconButton({ artists.search("") }) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.setup_clear))
                        }
                    },
                    singleLine = true,
                    shape = CircleShape,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().reveal(2),
                )
                PickedTray(artists, picked, ::toggle)
            }
        }
        if (artists.failed) full("failed") {
            Column(Modifier.fillMaxWidth().glass().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.setup_artist_offline), textAlign = TextAlign.Center)
                TextButton(artists::retry) { Text(stringResource(R.string.setup_retry)) }
            }
        }
        if (artists.query.isNotBlank() && artists.results == null) full("searching") {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                WaveLogo(Modifier.size(48.dp), energy = 2.5f)
            }
        }
        itemsIndexed(shown, key = { _, it -> it }) { i, name ->
            LaunchedEffect(name, artists.attempt) { artists.load(name) }
            val chosen = name in picked
            val enabled = chosen || picked.size < MaxArtists
            Column(
                Modifier.animateItem().reveal(3 + i % 8).alpha(if (enabled) 1f else .4f)
                    .tap(enabled, Role.Checkbox) { toggle(name) }.semantics { selected = chosen },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // The portrait morphs from a circle to a rounded square as it is picked.
                val corner by animateDpAsState(if (chosen) 24.dp else 64.dp, label = "portrait")
                val shape = RoundedCornerShape(corner)
                Box(Modifier.fillMaxWidth().aspectRatio(1f).burst(chosen)) {
                    Portrait(
                        name, artists.photos[name],
                        Modifier.fillMaxSize()
                            .border(if (chosen) 3.dp else 0.dp, if (chosen) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
                            .padding(if (chosen) 6.dp else 0.dp).clip(shape),
                    )
                    CheckBadge(
                        chosen, Modifier.align(Alignment.BottomEnd),
                        MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    name,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PickedTray(artists: SetupArtistsViewModel, picked: List<String>, remove: (String) -> Unit) {
    AnimatedVisibility(picked.isNotEmpty(), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(picked, key = { it }) { name ->
                    LaunchedEffect(name, artists.attempt) { artists.load(name) }
                    val label = stringResource(R.string.setup_remove, name)
                    Box(
                        Modifier.animateItem().size(48.dp).tap { remove(name) }
                            .semantics { contentDescription = label }.padding(4.dp),
                    ) {
                        Portrait(name, artists.photos[name], Modifier.fillMaxSize().clip(CircleShape))
                    }
                }
            }
            Text(
                "${picked.size} / $MaxArtists",
                Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** The artist's photo over their initial, so the tile reads before (or without) the network. */
@Composable
internal fun Portrait(name: String, photo: String?, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.background(Brush.linearGradient(listOf(colors.primaryContainer, colors.tertiaryContainer))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.take(1).uppercase(),
            color = colors.onPrimaryContainer,
            fontFamily = DisplayFont,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 24.sp,
        )
        if (photo != null) AsyncImage(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}
