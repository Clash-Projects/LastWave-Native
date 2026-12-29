package com.lastwave.app.ui.skin

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import com.lastwave.app.ui.theme.ThemedButton as Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import com.lastwave.app.ui.theme.ThemedFilledTonalButton as FilledTonalButton
import com.lastwave.app.ui.theme.ThemedFilledTonalIconButton as FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.lastwave.app.R
import com.lastwave.app.data.artwork.ArtworkNormalizer
import com.lastwave.app.data.skin.SkinAlign
import com.lastwave.app.data.skin.SkinPageBlock
import com.lastwave.app.data.skin.SkinPageBlockType
import com.lastwave.app.data.skin.SkinPageGo
import com.lastwave.app.data.skin.SkinListLayout
import com.lastwave.app.data.skin.SkinRoute
import com.lastwave.app.data.skin.SkinSource
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.PlaylistCover

// A list inside a card, row or column is drawn whole, so it has to stay short.
private const val MAX_NESTED_TILES = 12
private const val MAX_NESTED_SHELVES = 4

/** One block of a skin's page. [inset] is the page's side margin, 0 inside another block. */
@Composable
internal fun SkinPageBlockView(block: SkinPageBlock, scope: SkinPageScope, inset: Dp = 0.dp) {
    val outer = Modifier.fillMaxWidth().padding(horizontal = inset, vertical = if (inset > 0.dp) 6.dp else 0.dp)
    val tap = block.go?.let { go -> { scope.go(go) } }
    when (block.type) {
        SkinPageBlockType.HEADING -> SkinBlockText(block, scope, MaterialTheme.typography.titleLarge, true, outer.semantics { heading() })
        SkinPageBlockType.TEXT -> SkinBlockText(block, scope, MaterialTheme.typography.bodyMedium, false, outer)
        SkinPageBlockType.PICTURE -> AsyncImage(
            model = remember(scope.skin, block.image) { scope.skin.file(block.image) },
            contentDescription = block.text.takeIf { it.isNotBlank() },
            contentScale = if (block.height != null) ContentScale.Crop else ContentScale.FillWidth,
            modifier = outer
                .clip(block.shape(0f))
                .then(if (block.height != null) Modifier.height(block.height.dp) else Modifier)
                .then(if (tap != null) Modifier.clickable(role = Role.Button, onClick = tap) else Modifier),
        )
        SkinPageBlockType.BUTTON -> Box(outer, if (block.align == SkinAlign.CENTER) Alignment.Center else Alignment.CenterStart) {
            val fill = block.fill?.toColor()
            Button(
                onClick = tap ?: {},
                shape = block.corner?.let { RoundedCornerShape(it.dp) } ?: ButtonDefaults.shape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = fill ?: MaterialTheme.colorScheme.primary,
                    contentColor = block.color?.toColor() ?: fill?.let(::inkOn) ?: MaterialTheme.colorScheme.onPrimary,
                ),
            ) { Text(block.text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        SkinPageBlockType.DIVIDER -> HorizontalDivider(
            outer,
            thickness = (block.height ?: 1f).coerceAtMost(16f).dp,
            color = block.color?.toColor() ?: MaterialTheme.colorScheme.outlineVariant,
        )
        SkinPageBlockType.SPACE -> Spacer(Modifier.height((block.height ?: 16f).dp))
        SkinPageBlockType.CARD -> SkinCardBlock(block, scope, tap, outer)
        SkinPageBlockType.ROW -> Row(outer, Arrangement.spacedBy(block.gap.dp), Alignment.CenterVertically) {
            block.children.forEach { child ->
                // Weight 0 fits the content, up to an even share.
                Box(if (child.weight > 0f) Modifier.weight(child.weight) else Modifier.weight(1f, fill = false)) { SkinPageBlockView(child, scope) }
            }
        }
        SkinPageBlockType.COLUMN -> Column(outer, Arrangement.spacedBy(block.gap.dp)) {
            block.children.forEach { SkinPageBlockView(it, scope) }
        }
        SkinPageBlockType.TABS -> SkinTabs(block, scope, outer)
        SkinPageBlockType.SEARCH -> SkinSearchBar(block, scope, outer)
        SkinPageBlockType.PLAYING -> SkinPlaying(block, scope, outer)
        SkinPageBlockType.LINKS -> Column(outer) { block.links.forEach { SkinLinkRow(it, scope) } }
        SkinPageBlockType.STATS -> SkinStats(scope, outer)
        SkinPageBlockType.SONGS, SkinPageBlockType.ALBUMS, SkinPageBlockType.ARTISTS, SkinPageBlockType.PLAYLISTS -> SkinNestedList(block, scope, inset)
        SkinPageBlockType.COVER -> scope.subject?.let { subject ->
            Box(outer, Alignment.Center) {
                val size = if (block.height != null) Modifier.size(block.height.dp) else Modifier.fillMaxWidth().aspectRatio(1f)
                SkinUrlCover(subject.artworkUrl, Icons.Rounded.MusicNote, size.clip(block.shape(20f)))
            }
        }
        SkinPageBlockType.HEADER -> scope.subject?.let { SkinSubjectHeader(it, block, scope, outer) }
        SkinPageBlockType.BIO -> scope.subject?.bio?.takeIf { it.isNotBlank() }?.let { SkinBio(it, block, outer) }
        SkinPageBlockType.FEED -> Column(Modifier.fillMaxWidth()) { scope.feedShelves.take(MAX_NESTED_SHELVES).forEach { SkinFeedShelf(it, scope) } }
        SkinPageBlockType.SPEEDDIAL -> SkinSpeedDial(scope, Modifier.fillMaxWidth().padding(vertical = 6.dp))
        SkinPageBlockType.EXPLORE -> SkinExplore(outer)
        SkinPageBlockType.LIVESEARCH -> SkinLiveSearch(block, scope, outer)
        SkinPageBlockType.ARTIST -> SkinArtistBanner(block, scope, outer)
        SkinPageBlockType.SETTINGS_SEARCH -> SkinSettingsSearch(block, scope, outer)
        SkinPageBlockType.SETTINGS_CATEGORIES -> SkinSettingsCategories(scope, outer)
        SkinPageBlockType.SETTINGS_ITEM -> SkinSettingItemView(block, scope, outer)
        SkinPageBlockType.LYRICS -> SkinPageLyrics(block, scope, outer)
        SkinPageBlockType.SHADER -> SkinPageShader(block, scope, outer)
        SkinPageBlockType.BLUR -> SkinBlurBand(block, scope, outer)
        SkinPageBlockType.PLAYER -> SkinPagePlayer(block, scope, outer)
        SkinPageBlockType.STYLES -> SkinStyles(scope, outer)
    }
}

@Composable
internal fun SkinPageBlock.shape(default: Float): Shape = corner?.let { RoundedCornerShape(it.dp) } ?: SkinCornerShape(default.dp)

@Composable
private fun SkinBlockText(block: SkinPageBlock, scope: SkinPageScope, style: TextStyle, bold: Boolean, modifier: Modifier) {
    val subject = scope.subject
    Text(
        text = if (subject == null) block.text else fillSkinText(block.text) { token ->
            when (token) {
                "title" -> subject.title
                "subtitle" -> subject.subtitle
                "details" -> subject.details
                else -> null
            }
        },
        style = if (block.size == null) style else style.copy(fontSize = block.size.sp, lineHeight = (block.size * 1.25f).sp),
        fontWeight = if (block.bold ?: bold) FontWeight.Bold else FontWeight.Normal,
        color = block.color?.toColor() ?: LocalContentColor.current,
        textAlign = if (block.align == SkinAlign.CENTER) TextAlign.Center else TextAlign.Start,
        modifier = modifier,
    )
}

@Composable
private fun SkinCardBlock(block: SkinPageBlock, scope: SkinPageScope, tap: (() -> Unit)?, modifier: Modifier) {
    val fill = block.fill?.toColor()
    val shape = block.shape(20f)
    val colors = CardDefaults.cardColors(
        containerColor = fill ?: MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = block.color?.toColor() ?: fill?.let(::inkOn) ?: MaterialTheme.colorScheme.onSurface,
    )
    val content: @Composable ColumnScope.() -> Unit = {
        Box {
            remember(scope.skin, block.image) { scope.skin.file(block.image) }?.let {
                AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
            }
            Column(Modifier.fillMaxWidth().padding(block.padding.dp), Arrangement.spacedBy(block.gap.dp)) {
                block.children.forEach { SkinPageBlockView(it, scope) }
            }
        }
    }
    if (tap != null) SkinCard(onClick = tap, modifier = modifier, shape = shape, colors = colors, content = content)
    else SkinCard(modifier = modifier, shape = shape, colors = colors, content = content)
}

@Composable
private fun SkinTabs(block: SkinPageBlock, scope: SkinPageScope, modifier: Modifier) {
    val setting = scope.skin.settings.firstOrNull { it.id == block.setting } ?: return
    Row(modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        setting.choices.forEach { choice ->
            FilterChip(
                selected = scope.skin.values[setting.id] == choice.id,
                onClick = { scope.data.pick(scope.skin.id, setting.id, choice.id) },
                label = { Text(choice.name) },
            )
        }
    }
}

/** On the Search page a working field with a chip for each kind of result the page lists; elsewhere a button that opens it. */
@Composable
internal fun SkinSearchBar(block: SkinPageBlock, scope: SkinPageScope, modifier: Modifier) {
    val hint = block.text.ifBlank { stringResource(R.string.search_hint_yt) }
    val search = scope.search
    val state = scope.searchState
    val shape = block.shape(24f)
    if (search == null || state == null) {
        Surface(
            onClick = { scope.go(SkinPageGo(SkinRoute.SEARCH)) },
            shape = shape,
            color = block.fill?.toColor() ?: MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = block.color?.toColor() ?: MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier,
        ) {
            Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, contentDescription = null)
                Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        return
    }
    val kinds = remember(scope.page) { scope.page.blocks.flatMap { it.resultKinds() }.distinct() }
    LaunchedEffect(kinds, state.tab) {
        if (kinds.isNotEmpty() && kinds.none { it.searchTab == state.tab }) search.setTab(kinds.first().searchTab)
    }
    val focus = LocalFocusManager.current
    Column(modifier, Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = state.query,
            onValueChange = search::setQuery,
            placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) IconButton(onClick = search::clearQuery) {
                    Icon(Icons.Rounded.Clear, contentDescription = stringResource(R.string.search_clear_cd))
                }
            },
            singleLine = true,
            shape = shape,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); search.searchNow() }),
            modifier = Modifier.fillMaxWidth(),
        )
        if (kinds.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            kinds.forEach { kind ->
                val label = when (kind) {
                    SkinPageBlockType.ALBUMS -> R.string.search_tab_albums
                    SkinPageBlockType.ARTISTS -> R.string.search_tab_artists
                    SkinPageBlockType.PLAYLISTS -> R.string.search_tab_playlists
                    else -> R.string.search_tab_tracks
                }
                FilterChip(selected = kind.searchTab == state.tab, onClick = { search.setTab(kind.searchTab) }, label = { Text(stringResource(label)) })
            }
        }
    }
}

private fun SkinPageBlock.resultKinds(): List<SkinPageBlockType> =
    if (source == SkinSource.RESULTS) listOf(type) else children.flatMap { it.resultKinds() }

@Composable
internal fun SkinPlaying(block: SkinPageBlock, scope: SkinPageScope, modifier: Modifier) {
    val track = scope.current ?: return
    val fill = block.fill?.toColor()
    Surface(
        shape = block.shape(20f),
        color = fill ?: MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = block.color?.toColor() ?: fill?.let(::inkOn) ?: MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    ) {
        Row(
            Modifier
                .clickable(onClickLabel = stringResource(R.string.skin_page_open_player)) { scope.go(SkinPageGo(SkinRoute.PLAYER)) }
                .padding(12.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            SkinTileCover(track.toTile(), SkinPageBlockType.SONGS, Modifier.size(56.dp), null)
            SkinTileText(track.title, track.artist, Modifier.weight(1f))
            IconButton(onClick = scope.player::togglePlayPause) {
                if (scope.isPlaying) Icon(Icons.Rounded.Pause, stringResource(R.string.skin_cd_pause))
                else Icon(Icons.Rounded.PlayArrow, stringResource(R.string.skin_cd_play))
            }
            IconButton(onClick = scope.player::next) { Icon(Icons.Rounded.SkipNext, stringResource(R.string.desc_next)) }
        }
    }
}

@Composable
private fun SkinStats(scope: SkinPageScope, modifier: Modifier) {
    val local by scope.data.stats.collectAsStateWithLifecycle(initialValue = null)
    val stats = local?.stats ?: return
    Row(modifier, Arrangement.spacedBy(8.dp)) {
        listOf(
            R.string.stats_plays to stats.scrobbles,
            R.string.skin_page_hours to (stats.knownListeningSeconds ?: 0L) / 3600,
            R.string.skin_page_songs to stats.trackCount,
            R.string.skin_page_artists to stats.artistCount,
        ).forEach { (label, value) ->
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("%,d".format(value), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(stringResource(label), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private class SkinLink(@StringRes val label: Int, val icon: ImageVector)

private fun linkOf(route: SkinRoute): SkinLink? = when (route) {
    SkinRoute.SEARCH -> SkinLink(R.string.skin_page_link_search, Icons.Rounded.Search)
    SkinRoute.DISCOVER -> SkinLink(R.string.skin_page_link_discover, Icons.Rounded.Explore)
    SkinRoute.GENRES -> SkinLink(R.string.skin_page_link_genres, Icons.Rounded.Album)
    SkinRoute.MOODS -> SkinLink(R.string.skin_page_link_moods, Icons.Rounded.AutoAwesome)
    SkinRoute.STATS -> SkinLink(R.string.skin_page_link_stats, Icons.Rounded.BarChart)
    SkinRoute.DOWNLOADS -> SkinLink(R.string.skin_page_link_downloads, Icons.Rounded.Download)
    SkinRoute.PODCASTS -> SkinLink(R.string.skin_page_link_podcasts, Icons.Rounded.Podcasts)
    SkinRoute.RELEASES -> SkinLink(R.string.skin_page_link_releases, Icons.Rounded.NewReleases)
    SkinRoute.LIKED -> SkinLink(R.string.skin_page_link_liked, Icons.Rounded.Favorite)
    SkinRoute.LOCAL -> SkinLink(R.string.skin_page_link_local, Icons.Rounded.Folder)
    SkinRoute.SETTINGS -> SkinLink(R.string.skin_page_link_settings, Icons.Rounded.Settings)
    SkinRoute.SKINS -> SkinLink(R.string.skin_page_link_skins, Icons.Rounded.Palette)
    SkinRoute.PLAYER -> SkinLink(R.string.skin_page_link_player, Icons.Rounded.MusicNote)
    SkinRoute.PAGE, SkinRoute.PLAY, SkinRoute.SHUFFLE, SkinRoute.BACK -> null
}

@Composable
private fun SkinLinkRow(go: SkinPageGo, scope: SkinPageScope) {
    val link = remember(go) { linkOf(go.route) } ?: return
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { scope.go(go) },
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        Icon(link.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(link.label), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun SkinSubjectHeader(subject: SkinSubject, block: SkinPageBlock, scope: SkinPageScope, modifier: Modifier) {
    val center = block.align == SkinAlign.CENTER
    val align = if (center) TextAlign.Center else TextAlign.Start
    Column(modifier, Arrangement.spacedBy(8.dp), if (center) Alignment.CenterHorizontally else Alignment.Start) {
        if (block.covers) {
            SkinUrlCover(subject.artworkUrl, Icons.Rounded.MusicNote, Modifier.size((block.height ?: 220f).dp).clip(block.shape(20f)))
        }
        Text(
            subject.title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = align,
            modifier = Modifier.semantics { heading() },
        )
        if (subject.subtitle.isNotBlank()) {
            Text(
                subject.subtitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                textAlign = align,
                modifier = subject.artistRoute?.let { route -> Modifier.clickable(role = Role.Button) { scope.open(route) } } ?: Modifier,
            )
        }
        if (subject.details.isNotBlank()) {
            Text(subject.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = align)
        }
        val save = subject.saveAction
        if (subject.tracks.isNotEmpty() || save != null) Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (subject.tracks.isNotEmpty()) {
                Button(onClick = { scope.go(SkinPageGo(SkinRoute.PLAY)) }) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Text(stringResource(R.string.skin_page_play), Modifier.padding(start = 8.dp))
                }
                FilledTonalButton(onClick = { scope.go(SkinPageGo(SkinRoute.SHUFFLE)) }) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = null)
                    Text(stringResource(R.string.desc_shuffle), Modifier.padding(start = 8.dp))
                }
            }
            if (save != null) {
                SkinSaveButton(save, enabled = !save.saving && (save.isArtist || subject.tracks.isNotEmpty()))
            }
        }
    }
}

@Composable
internal fun SkinSaveButton(save: SkinSaveAction, enabled: Boolean = true) {
    val label = stringResource(
        when {
            save.isArtist && save.saved -> R.string.art_following_cd
            save.isArtist -> R.string.art_follow_cd
            save.saved -> R.string.alb_saved_cd
            else -> R.string.alb_save_cd
        },
    )
    FilledTonalIconButton(
        onClick = save.onToggle,
        enabled = enabled && !save.saving,
    ) {
        Icon(
            if (save.saved) Icons.Rounded.Check else Icons.Rounded.BookmarkAdd,
            contentDescription = label,
        )
    }
}

@Composable
private fun SkinBio(text: String, block: SkinPageBlock, modifier: Modifier) {
    var open by rememberSaveable(text) { mutableStateOf(false) }
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = block.color?.toColor() ?: LocalContentColor.current,
        maxLines = if (open) Int.MAX_VALUE else 5,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.clickable(onClickLabel = stringResource(if (open) R.string.skin_page_less else R.string.skin_page_more)) { open = !open },
    )
}

@Composable
internal fun SkinListTitle(block: SkinPageBlock, inset: Dp) = Text(
    block.text,
    style = MaterialTheme.typography.titleLarge,
    fontWeight = FontWeight.Bold,
    color = block.color?.toColor() ?: LocalContentColor.current,
    modifier = Modifier.padding(start = inset, end = inset, top = 8.dp, bottom = 4.dp).semantics { heading() },
)

/** A list inside a card, row or column. */
@Composable
private fun SkinNestedList(block: SkinPageBlock, scope: SkinPageScope, inset: Dp) {
    val all = skinTiles(block, scope).orEmpty()
    if (all.isEmpty()) return
    if (block.layout == SkinListLayout.ROW) return SkinTileStrip(block, all, scope, inset)
    val tiles = remember(all) { all.take(MAX_NESTED_TILES) }
    Column(Modifier.fillMaxWidth()) {
        if (block.text.isNotBlank()) SkinListTitle(block, inset)
        if (block.layout == SkinListLayout.LIST) {
            tiles.forEachIndexed { index, tile -> SkinTileRow(tile, block, scope, inset) { scope.tap(block, tiles, index) } }
        } else {
            tiles.indices.chunked(block.columns).forEach { SkinTileGridRow(it, tiles, block, scope, inset) }
        }
    }
}

/** A list that scrolls sideways. */
@Composable
internal fun SkinTileStrip(block: SkinPageBlock, tiles: List<SkinTile>, scope: SkinPageScope, inset: Dp) {
    Column(Modifier.fillMaxWidth()) {
        if (block.text.isNotBlank()) SkinListTitle(block, inset)
        LazyRow(contentPadding = PaddingValues(horizontal = inset, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(block.gap.dp)) {
            itemsIndexed(tiles) { index, tile ->
                SkinTileCard(tile, block, scope, Modifier.width((block.height ?: 140f).coerceIn(72f, 360f).dp)) { scope.tap(block, tiles, index) }
            }
        }
    }
}

@Composable
internal fun SkinTileGridRow(row: List<Int>, tiles: List<SkinTile>, block: SkinPageBlock, scope: SkinPageScope, inset: Dp) {
    Row(Modifier.fillMaxWidth().padding(horizontal = inset, vertical = (block.gap / 2).dp), Arrangement.spacedBy(block.gap.dp)) {
        row.forEach { index -> SkinTileCard(tiles[index], block, scope, Modifier.weight(1f)) { scope.tap(block, tiles, index) } }
        // A short last row keeps its tiles the same size as the others.
        repeat(block.columns - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun Modifier.tileClicks(tile: SkinTile, scope: SkinPageScope, onClick: () -> Unit): Modifier {
    val track = tile.track
    return combinedClickable(
        role = Role.Button,
        onLongClickLabel = track?.let { stringResource(R.string.skin_page_song_menu) },
        onLongClick = track?.let { { scope.openMenu(it) } },
        onClick = onClick,
    )
}

private fun SkinTile.isCurrent(scope: SkinPageScope): Boolean {
    val playing = scope.current ?: return false
    return track != null && track.title == playing.title && track.artist == playing.artist
}

@Composable
internal fun SkinTileRow(tile: SkinTile, block: SkinPageBlock, scope: SkinPageScope, inset: Dp, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().tileClicks(tile, scope, onClick).heightIn(min = 48.dp).padding(horizontal = inset, vertical = 6.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        if (block.covers) SkinTileCover(tile, block.type, Modifier.size(48.dp), block.corner)
        SkinTileText(tile.title, tile.subtitle, Modifier.weight(1f), tile.isCurrent(scope))
    }
}

@Composable
private fun SkinTileCard(tile: SkinTile, block: SkinPageBlock, scope: SkinPageScope, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.tileClicks(tile, scope, onClick), Arrangement.spacedBy(6.dp)) {
        if (block.covers) SkinTileCover(tile, block.type, Modifier.fillMaxWidth().aspectRatio(1f), block.corner)
        SkinTileText(tile.title, tile.subtitle, Modifier.fillMaxWidth(), tile.isCurrent(scope))
    }
}

@Composable
private fun SkinTileText(title: String, subtitle: String, modifier: Modifier, current: Boolean = false) {
    Column(modifier) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (current) MaterialTheme.colorScheme.primary else Color.Unspecified,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotBlank()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = LocalContentColor.current.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SkinTileCover(tile: SkinTile, type: SkinPageBlockType, modifier: Modifier, corner: Float?) {
    val shape = when {
        corner != null -> RoundedCornerShape(corner.dp)
        type == SkinPageBlockType.ARTISTS -> CircleShape
        else -> SkinCornerShape(12.dp)
    }
    val icon = when (type) {
        SkinPageBlockType.ARTISTS -> Icons.Rounded.Person
        SkinPageBlockType.ALBUMS -> Icons.Rounded.Album
        SkinPageBlockType.PLAYLISTS -> Icons.AutoMirrored.Rounded.QueueMusic
        else -> Icons.Rounded.MusicNote
    }
    val clipped = modifier.clip(shape)
    val playlist = tile.playlist
    when {
        playlist != null -> PlaylistCover(playlist, clipped, cornerRadius = 0.dp)
        // Only songs go through the lookup: it searches by song, and would put some song's cover on an artist.
        tile.track != null -> ArtworkImage(
            name = tile.title,
            artist = tile.artist,
            embeddedUrl = tile.artworkUrl,
            fallbackIcon = icon,
            modifier = clipped.background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        else -> SkinUrlCover(tile.artworkUrl, icon, clipped)
    }
}

/** A cover whose address is known, or the kind's icon without one. */
@Composable
internal fun SkinUrlCover(url: String?, icon: ImageVector, modifier: Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest), Alignment.Center) {
        if (url.isNullOrBlank()) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxSize(0.42f))
        } else {
            AsyncImage(
                model = ArtworkNormalizer.upscaleYoutubeArtwork(url),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
