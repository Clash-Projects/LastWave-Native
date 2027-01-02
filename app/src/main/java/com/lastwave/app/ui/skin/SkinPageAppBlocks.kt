package com.lastwave.app.ui.skin

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import com.lastwave.app.ui.theme.ThemedFilledIconButton as FilledIconButton
import androidx.compose.material3.FilterChip
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.lastwave.app.R
import com.lastwave.app.data.feed.FeedQuickTile
import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.toPlayableTrack
import com.lastwave.app.data.skin.SkinAlign
import com.lastwave.app.data.skin.SkinBackground
import com.lastwave.app.data.skin.SkinBackgroundType
import com.lastwave.app.data.skin.SkinLyricsLook
import com.lastwave.app.data.skin.SkinPageBlock
import com.lastwave.app.data.skin.SkinPageBlockType
import com.lastwave.app.data.skin.SkinPageGo
import com.lastwave.app.data.skin.SkinPagesParser
import com.lastwave.app.data.skin.SkinReplace
import com.lastwave.app.data.skin.SkinRoute
import com.lastwave.app.data.skin.SkinSource
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.common.LocalAmbientAnimationsActive
import com.lastwave.app.ui.feed.HomeShelfCard
import com.lastwave.app.ui.feed.QuickTilesGrid
import com.lastwave.app.ui.moods.HomeMoodsSection
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.player.PlayerViewModel
import com.lastwave.app.ui.settings.FuzzyMatcher
import com.lastwave.app.ui.settings.MatchResult
import com.lastwave.app.ui.settings.SettingsActionCard
import com.lastwave.app.ui.settings.SettingsGroup
import com.lastwave.app.ui.settings.SettingsSearchIndex
import com.lastwave.app.ui.settings.SettingsTab
import com.lastwave.app.ui.settings.SettingsToggleCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// The blocks that show a part of the app as it already is: its feed, moods, search, settings, lyrics and player.

/** The app's feed shelves, as Home draws them; on Home the live ones, elsewhere the copy Home last loaded. */
@Composable
internal fun SkinFeedShelf(shelf: HomeShelf, scope: SkinPageScope) {
    val player = scope.player
    HomeShelfCard(
        shelf = shelf,
        onPlayTrack = { track, title -> player.play(track.toPlayableTrack(), sourceLabel = title, startRadio = true) },
        onPlayTracksQueue = { tracks, index, title ->
            if (tracks.isNotEmpty()) player.playQueue(tracks.map { it.toPlayableTrack() }, index.coerceIn(0, tracks.lastIndex), title, enableRadioContinuation = true)
        },
        onShuffleTracksQueue = { tracks, title ->
            if (tracks.isNotEmpty()) player.playQueue(tracks.shuffled().map { it.toPlayableTrack() }, 0, "$title Shuffle", enableRadioContinuation = true)
        },
        onEnqueueTracksQueue = { tracks, _ -> if (tracks.isNotEmpty()) player.playNext(tracks.map { it.toPlayableTrack() }) },
        onOpenFeedPlaylist = { scope.open(Screen.FeedPlaylistDetail.createRoute(it)) },
        onOpenAlbum = { title, artist, id -> scope.open(Screen.AlbumDetail.createRoute(title, artist, id)) },
        onTrackLongClick = { tray -> scope.openMenu(PlayableTrack(tray.title, tray.artist, tray.album, tray.artworkUrl, tray.videoId)) },
        onPlayPlaylist = { summary -> scope.feedModel?.playPlaylistSummary(summary) ?: scope.open(Screen.FeedPlaylistDetail.createRoute(summary.id)) },
        onTrackMenu = { scope.openMenu(it.toPlayableTrack()) },
        onOpenPodcastShow = { scope.open(Screen.PodcastShow.createRoute(it)) },
        onPlayPodcastEpisode = { episode, queue, title ->
            player.playPodcastQueue(
                queue.map { it.toPlayableTrack() },
                queue.indexOfFirst { it.videoId == episode.videoId }.coerceAtLeast(0),
                sourceLabel = episode.showName?.takeIf { it.isNotBlank() } ?: title,
            )
        },
    )
}

/** Home's quick access tiles. Mixes that are made on the spot need Home's feed, so other pages leave them out. */
@Composable
internal fun SkinSpeedDial(scope: SkinPageScope, modifier: Modifier) {
    val feed = scope.feed ?: return
    val model = scope.feedModel
    val tiles = remember(feed, model) {
        feed.quickTiles.filter { tile ->
            val account = tile.collection == "yt_liked" || tile.collection == "yt_recent" || tile.playlistId == "yt_liked" || tile.playlistId == "yt_recent"
            (feed.isYtConnected || !account) && (model != null || !tile.needsFeed())
        }
    }
    if (tiles.isEmpty()) return
    Box(modifier) { QuickTilesGrid(tiles = tiles, onTileClick = { scope.quickTile(it) }) }
}

private fun FeedQuickTile.isDiscoverMix() = collection == "discover_mix" || title.contains("Discover Mix", ignoreCase = true)

private fun FeedQuickTile.needsFeed() = playlistId == null && (isDiscoverMix() || collection == "my_mix")

/** The same as a tap on the tile on Home. */
private fun SkinPageScope.quickTile(tile: FeedQuickTile) {
    val model = feedModel
    val playlist = tile.playlistId
    when {
        tile.collection == "radio" -> go(SkinPageGo(SkinRoute.DISCOVER))
        tile.isDiscoverMix() ->
            if (playlist != null) open(Screen.FeedPlaylistDetail.createRoute(playlist))
            else model?.openDiscoverMixPlaylist(tile) { open(Screen.FeedPlaylistDetail.createRoute(it)) }
        tile.collection == "my_mix" -> if (playlist != null) {
            model?.playPlaylistById(playlist, tile.title) ?: open(Screen.FeedPlaylistDetail.createRoute(playlist))
        } else {
            model?.playInfiniteRadio()
        }
        tile.collection == "yt_liked" || playlist == "yt_liked" -> open(Screen.FeedPlaylistDetail.createRoute("yt_liked"))
        tile.collection == "yt_recent" || playlist == "yt_recent" -> open(Screen.FeedPlaylistDetail.createRoute("yt_recent"))
        tile.collection == "new_releases" -> go(SkinPageGo(SkinRoute.RELEASES))
        tile.localPlaylistId != null -> open(Screen.PlaylistDetail.createRoute(tile.localPlaylistId))
        playlist != null -> open(Screen.FeedPlaylistDetail.createRoute(playlist))
        else -> tile.actionVideoId?.takeIf { it.isNotBlank() }?.let { id ->
            player.play(PlayableTrack(tile.title, tile.subtitle.orEmpty(), artworkUrl = tile.artworkUrl, videoId = id), sourceLabel = "Quick Picks")
        }
    }
}

@Composable
internal fun SkinExplore(modifier: Modifier) {
    Box(modifier) { HomeMoodsSection(onLongClick = {}) }
}

/** A search field with the songs it finds below it as you type. */
@Composable
internal fun SkinLiveSearch(block: SkinPageBlock, scope: SkinPageScope, modifier: Modifier) {
    val state = scope.searchState ?: return
    val results = remember(block) { block.copy(type = SkinPageBlockType.SONGS, source = SkinSource.RESULTS) }
    val tiles = remember(state.results, state.tab) { state.tiles(SkinPageBlockType.SONGS).take(MAX_LIVE_RESULTS) }
    Column(modifier) {
        SkinSearchBar(block, scope, Modifier.fillMaxWidth())
        tiles.forEachIndexed { index, tile -> SkinTileRow(tile, results, scope, 0.dp) { scope.tap(results, tiles, index) } }
    }
}

private const val MAX_LIVE_RESULTS = 8

/** The open artist on an artist page; elsewhere the one played most. */
@Composable
internal fun SkinArtistBanner(block: SkinPageBlock, scope: SkinPageScope, modifier: Modifier) {
    val subject = scope.subject?.takeIf { scope.page.replace == SkinReplace.ARTIST }
    val top = if (subject == null) remember(scope.data) { scope.data.topArtist }.collectAsStateWithLifecycle(initialValue = null).value else null
    val name = subject?.title ?: top?.name ?: return
    val tracks = subject?.tracks ?: top?.tracks.orEmpty()
    val open = if (subject == null) Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) {
        scope.open(Screen.ArtistDetail.createRoute(name))
    } else Modifier
    Box(modifier.height((block.height ?: 240f).dp).clip(block.shape(28f)).then(open)) {
        SkinUrlCover(subject?.artworkUrl ?: top?.artworkUrl, Icons.Rounded.Person, Modifier.fillMaxSize())
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f))))
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(16.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            Text(
                name,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = block.color?.toColor() ?: Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            subject?.saveAction?.let { SkinSaveButton(it) }
            if (tracks.isNotEmpty()) FilledIconButton(onClick = { scope.player.playQueue(tracks, sourceLabel = subject?.label ?: name) }) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.skin_page_play))
            }
        }
    }
}

/** A search over the app's settings; a result opens Settings at it. */
@Composable
internal fun SkinSettingsSearch(block: SkinPageBlock, scope: SkinPageScope, modifier: Modifier) {
    var query by rememberSaveable { mutableStateOf("") }
    val results by produceState(emptyList<MatchResult>(), query) {
        if (query.isBlank()) {
            value = emptyList()
            return@produceState
        }
        delay(150)
        value = withContext(Dispatchers.Default) { FuzzyMatcher.search(query, SettingsSearchIndex.allEntries).take(MAX_LIVE_RESULTS) }
    }
    Column(modifier, Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(80) },
            placeholder = { Text(block.text.ifBlank { stringResource(R.string.skin_page_settings_hint) }, maxLines = 1) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                    Icon(Icons.Rounded.Clear, contentDescription = stringResource(R.string.search_clear_cd))
                }
            },
            singleLine = true,
            shape = block.shape(24f),
            modifier = Modifier.fillMaxWidth(),
        )
        if (results.isNotEmpty()) SettingsGroup(rowCount = results.size) { index, position ->
            val entry = results[index].entry
            SettingsActionCard(
                icon = entry.icon,
                iconContainer = entry.iconContainer(),
                iconTint = entry.iconTint(),
                title = entry.title,
                subtitle = entry.subtitle,
                onClick = { scope.openSettings(entry.parentTab, entry.id) },
                position = position,
            )
        }
    }
}

/** The sections on the first page of Settings, each opening Settings there. */
@Composable
internal fun SkinSettingsCategories(scope: SkinPageScope, modifier: Modifier) {
    Box(modifier) {
        SettingsGroup(rowCount = SettingsSections.size) { index, position ->
            val tab = SettingsSections[index]
            SettingsActionCard(
                icon = tab.icon,
                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                title = stringResource(tab.titleRes),
                subtitle = stringResource(tab.subtitleRes),
                onClick = { scope.openSettings(tab, null) },
                position = position,
            )
        }
    }
}

private val SettingsSections = listOf(
    SettingsTab.APPEARANCE, SettingsTab.AUDIO, SettingsTab.LIBRARY, SettingsTab.CONNECTORS,
    SettingsTab.INTEGRATIONS, SettingsTab.DATA_BACKUP, SettingsTab.ABOUT,
)

private fun SkinPageScope.openSettings(tab: SettingsTab, entry: String?) {
    SkinSettingsLink.open(tab, entry)
    go(SkinPageGo(SkinRoute.SETTINGS))
}

/** One of the app's look switches, flipped where it stands. */
@Composable
internal fun SkinSettingItemView(block: SkinPageBlock, scope: SkinPageScope, modifier: Modifier) {
    val item = remember(block.setting) { SkinPagesParser.settingItem(block.setting) } ?: return
    val on = remember(item) { scope.data.flag(item) }.collectAsStateWithLifecycle(initialValue = null).value ?: return
    Box(modifier) {
        SettingsToggleCard(
            icon = Icons.Rounded.Palette,
            iconContainer = MaterialTheme.colorScheme.secondaryContainer,
            iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
            title = block.text.ifBlank { item.look },
            subtitle = "",
            checked = on,
            onCheckedChange = { scope.data.setFlag(item, it) },
        )
    }
}

/** The playing song's lyrics, as the skin's lyrics look draws them. */
@Composable
internal fun SkinPageLyrics(block: SkinPageBlock, scope: SkinPageScope, modifier: Modifier) {
    val activity = LocalContext.current.findActivity() ?: return
    // The player's own model, so the lyrics it already loaded are shown and not fetched again.
    val model: PlayerViewModel = hiltViewModel(activity)
    val state by scope.player.stateWithoutProgress.collectAsStateWithLifecycle()
    val track = state.current ?: return
    val lyrics by model.lyricsState.collectAsStateWithLifecycle()
    val offset by model.liveLyricsOffsetMs.collectAsStateWithLifecycle()
    val settings by model.settings.collectAsStateWithLifecycle()
    val look = scope.skin.theme.lyricsLook ?: PageLyricsLook
    val source = SkinLyricsSource(lyrics, offset, settings.translationLanguage, settings.lyricsFontScale)
    SkinLyricsView(
        scope.skin,
        look,
        source,
        rememberSkinLyricsTools(scope.skin, look.subLine, source, track, model.progressState),
        model.progressState,
        scope.player,
        state.speed,
        active = state.isPlaying && !state.isBuffering && LocalAmbientAnimationsActive.current,
        ink = block.color?.toColor() ?: LocalContentColor.current,
        modifier = modifier.height((block.height ?: 320f).dp),
    )
}

private val PageLyricsLook = SkinLyricsLook()

private tailrec fun Context.findActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
internal fun SkinPageShader(block: SkinPageBlock, scope: SkinPageScope, modifier: Modifier) {
    val image = remember(scope.skin, block.image) { scope.skin.file(block.image) }
    SkinShaderBox(scope.skin, block.shader, modifier.height((block.height ?: 200f).dp).clip(block.shape(20f))) {
        if (image != null) AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/** A band of the open or playing cover, or a picture of the skin's, blurred, with words over it. */
@Composable
internal fun SkinBlurBand(block: SkinPageBlock, scope: SkinPageScope, modifier: Modifier) {
    val art = scope.subject?.let { PlayableTrack(it.title, it.subtitle, artworkUrl = it.artworkUrl) } ?: scope.current
    if (block.image == null && art == null) return
    val background = remember(block) {
        SkinBackground(if (block.image != null) SkinBackgroundType.IMAGE else SkinBackgroundType.ARTWORK, image = block.image, blur = block.blur, dim = 0.3f)
    }
    Box(modifier.height((block.height ?: 120f).dp).clip(block.shape(0f)), Alignment.Center) {
        SkinPlayerBackground(scope.skin, background, art ?: PlayableTrack("", ""))
        if (block.text.isNotBlank()) Text(
            block.text,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = block.color?.toColor() ?: Color.White,
            textAlign = if (block.align == SkinAlign.CENTER) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
    }
}

/** The skin's own mini player as a preview that opens the player; without one, the now playing card. */
@Composable
internal fun SkinPagePlayer(block: SkinPageBlock, scope: SkinPageScope, modifier: Modifier) {
    val spec = scope.skin.mini ?: return SkinPlaying(block, scope, modifier)
    val track = scope.current ?: return
    val chrome by scope.player.chromeState.collectAsStateWithLifecycle()
    val open = { scope.go(SkinPageGo(SkinRoute.PLAYER)) }
    SkinMiniPlayer(
        skin = scope.skin,
        spec = spec,
        track = track,
        state = chrome,
        progressState = scope.player.progressState,
        onToggle = { scope.player.togglePlayPause() },
        onPrevious = { scope.player.previous() },
        onNext = { scope.player.next() },
        modifier = modifier.height(spec.height.dp).clickable(onClickLabel = stringResource(R.string.skin_page_open_player), onClick = open),
        onExpand = open,
    )
}

/** Chips for the skin's players and the picked one's sub-styles, the same as Player style on the Skins page. */
@Composable
internal fun SkinStyles(scope: SkinPageScope, modifier: Modifier) {
    val skin = scope.skin
    val variants = skin.players.firstOrNull { it.id == skin.playerId }?.variants.orEmpty()
    Column(modifier, Arrangement.spacedBy(8.dp)) {
        if (skin.players.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            skin.players.forEach { player ->
                FilterChip(
                    selected = player.id == skin.playerId,
                    onClick = { scope.data.setPlayer(skin.id, player.id, null) },
                    label = { Text(player.name) },
                )
            }
        }
        if (variants.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            variants.forEach { variant ->
                FilterChip(
                    selected = variant.id == skin.variantId,
                    onClick = { skin.playerId?.let { scope.data.setPlayer(skin.id, it, variant.id) } },
                    label = { Text(variant.name) },
                )
            }
        }
    }
}
