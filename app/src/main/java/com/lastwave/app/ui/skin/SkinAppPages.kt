package com.lastwave.app.ui.skin

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Palette
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.feed.FeedData
import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.search.SearchTab
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinAppPage
import com.lastwave.app.data.skin.SkinBackgroundType
import com.lastwave.app.data.skin.SkinPageBlock
import com.lastwave.app.data.skin.SkinPageBlockType
import com.lastwave.app.data.skin.SkinPageGo
import com.lastwave.app.data.skin.SkinListLayout
import com.lastwave.app.data.skin.SkinReplace
import com.lastwave.app.data.skin.SkinRoute
import com.lastwave.app.data.skin.SkinSource
import com.lastwave.app.data.skin.announcementIndex
import com.lastwave.app.data.skin.pageFor
import com.lastwave.app.data.skin.visibleBlocks
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.common.ExpressiveHeader
import com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator
import com.lastwave.app.ui.common.GlassHeaderLayout
import com.lastwave.app.ui.common.TrackContextMenuSheet
import com.lastwave.app.ui.common.TrackMenuCapabilities
import com.lastwave.app.ui.common.TrackMenuTarget
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.common.safeDrawingBottomPadding
import com.lastwave.app.ui.feed.FeedViewModel
import com.lastwave.app.ui.moods.MoodsRoutes
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.player.LocalMiniPlayerScrollClearance
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.search.SearchStatus
import com.lastwave.app.ui.search.SearchUiState
import com.lastwave.app.ui.search.SearchViewModel
import com.lastwave.app.ui.search.toPlayableTrack
import com.lastwave.app.ui.sdui.OnHomePreview
import com.lastwave.app.ui.sdui.SduiSlot
import com.lastwave.app.ui.shell.FloatingNavDefaults
import com.lastwave.app.widget.wave.WaveWidgetNavigation

/** Opens a route on the app's own navigation; set by LastWaveNavHost. */
internal val LocalSkinNavigate = staticCompositionLocalOf<(String) -> Unit> { {} }

/**
 * The skin's page for [replace] when it has one with something to show, else [original]. One button,
 * always in the same corner, switches between the two, so a skin can never take a page away.
 */
@Composable
internal fun SkinPageSlot(
    replace: SkinReplace,
    /** Null on the main tabs. */
    onBack: (() -> Unit)? = null,
    subject: (@Composable () -> SkinSubjectState)? = null,
    original: @Composable () -> Unit,
) {
    val skin = LocalSkin.current
    val page = skin?.pageFor(replace)
    if (skin == null || page == null || remember(skin, page) { page.visibleBlocks(skin).isEmpty() }) {
        original()
        return
    }
    var skinned by rememberSaveable(skin.id) { mutableStateOf(true) }
    val bottom = if (onBack == null) FloatingNavDefaults.contentBottomPadding() else pushedBottomPadding()
    Box(Modifier.fillMaxSize()) {
        if (skinned) {
            val state = subject?.invoke()
            // The skin cannot show what the app could not load; the original page explains it.
            if (state == SkinSubjectState.Failed) LaunchedEffect(Unit) { skinned = false }
            SkinAppPageView(skin, page, state, bottom, onBack)
        } else {
            original()
        }
        SmallFloatingActionButton(
            onClick = { skinned = !skinned },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = bottom),
        ) {
            Icon(
                Icons.Rounded.Palette,
                contentDescription = stringResource(if (skinned) R.string.skin_page_show_original else R.string.skin_page_show_skin),
            )
        }
    }
}

/** A page of the skin's own, opened with `page:<id>`. Closes itself when the skin that had it is gone. */
@Composable
internal fun SkinOwnPage(id: String, onBack: () -> Unit) {
    val skin = LocalSkin.current
    val page = skin?.pages?.firstOrNull { it.id == id && it.replace == null }
    if (skin == null || page == null || remember(skin, page) { page.visibleBlocks(skin).isEmpty() }) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    SkinAppPageView(skin, page, null, pushedBottomPadding(), onBack)
}

@Composable
private fun pushedBottomPadding(): Dp = 16.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding()

/** What the blocks of one page draw from and do. */
internal class SkinPageScope(
    val skin: Skin,
    val page: SkinAppPage,
    val subject: SkinSubject?,
    val feed: FeedData?,
    /** Home's own feed model; null on other pages. */
    val feedModel: FeedViewModel?,
    val feedShelves: List<HomeShelf>,
    val search: SearchViewModel?,
    val searchState: SearchUiState?,
    val data: SkinPagesViewModel,
    val player: MusicPlayer,
    /** The playing song, to mark its row. */
    val current: PlayableTrack?,
    val isPlaying: Boolean,
    private val navigate: (String) -> Unit,
    private val onBack: (() -> Unit)?,
    val openMenu: (PlayableTrack) -> Unit,
) {
    fun go(go: SkinPageGo) {
        when (go.route) {
            SkinRoute.SEARCH -> navigate(Screen.Search.createRoute())
            SkinRoute.DISCOVER -> navigate(Screen.Discover.route)
            SkinRoute.GENRES -> navigate(Screen.Genres.route)
            SkinRoute.MOODS -> navigate(MoodsRoutes.GROUPS)
            SkinRoute.STATS -> navigate(Screen.ListeningStats.route)
            SkinRoute.DOWNLOADS -> navigate(Screen.Downloads.route)
            SkinRoute.PODCASTS -> navigate(Screen.Podcasts.route)
            SkinRoute.RELEASES -> navigate(Screen.NewReleases.route)
            SkinRoute.LIKED -> data.openBuiltInPlaylist(local = false, navigate)
            SkinRoute.LOCAL -> data.openBuiltInPlaylist(local = true, navigate)
            SkinRoute.SETTINGS -> navigate(Screen.Settings.route)
            SkinRoute.SKINS -> navigate(Screen.Marketplace.route)
            SkinRoute.PLAYER -> WaveWidgetNavigation.requestOpen()
            SkinRoute.PAGE -> go.page?.let { navigate(Screen.SkinPage.createRoute(it)) }
            SkinRoute.PLAY -> playSubject(shuffled = false)
            SkinRoute.SHUFFLE -> playSubject(shuffled = true)
            SkinRoute.BACK -> onBack?.invoke()
        }
    }

    fun open(route: String) = navigate(route)

    private fun playSubject(shuffled: Boolean) {
        val subject = subject ?: return
        if (subject.tracks.isEmpty()) return
        player.playQueue(subject.tracks, sourceLabel = subject.label, startShuffled = shuffled)
    }

    fun tap(block: SkinPageBlock, tiles: List<SkinTile>, index: Int) {
        val tile = tiles[index]
        val track = tile.track
        when {
            track == null -> tile.route?.let(navigate)
            block.source == SkinSource.QUEUE -> player.seekToQueueItem(index)
            // Like the Search page: the song starts, with similar ones after it.
            block.source == SkinSource.RESULTS -> player.play(track, sourceLabel = "Search")
            // History and suggestions are no playlist: as on Home, the song starts its own radio.
            block.source == SkinSource.RECENT || block.source == SkinSource.TOP || block.source == SkinSource.FEED ->
                player.play(track, sourceLabel = block.text.ifBlank { page.title }.ifBlank { "LastWave" })
            else -> {
                val tracks = tiles.mapNotNull { it.track }
                player.playQueue(
                    tracks,
                    tracks.indexOf(track).coerceAtLeast(0),
                    sourceLabel = subject?.label ?: block.text.ifBlank { page.title }.ifBlank { "LastWave" },
                )
            }
        }
    }
}

@Composable
private fun SkinAppPageView(skin: Skin, page: SkinAppPage, state: SkinSubjectState?, bottom: Dp, onBack: (() -> Unit)?) {
    val data: SkinPagesViewModel = hiltViewModel()
    val player = LocalMusicPlayer.current
    val playback by player.listPlaybackState.collectAsStateWithLifecycle()
    val subject = (state as? SkinSubjectState.Ready)?.subject
    val wantsSearch = remember(page) { page.replace == SkinReplace.SEARCH || page.blocks.any { it.has(SkinPageBlockType.LIVESEARCH) } }
    val search = if (wantsSearch) hiltViewModel<SearchViewModel>() else null
    val searchState = search?.uiState?.collectAsStateWithLifecycle()?.value
    var menuTrack by remember { mutableStateOf<PlayableTrack?>(null) }
    val feedNeeded = remember(page) {
        page.blocks.any { it.uses(SkinSource.FEED) || it.has(SkinPageBlockType.FEED) || it.has(SkinPageBlockType.SPEEDDIAL) }
    }
    val feedModel: FeedViewModel? = if (feedNeeded && page.replace == SkinReplace.HOME) hiltViewModel<FeedViewModel>() else null
    val feed = pageFeed(feedNeeded, feedModel, data)
    val feedShelves = if (remember(page) { page.blocks.any { it.has(SkinPageBlockType.FEED) } }) homeShelves(feed, feedModel) else emptyList()
    val scope = SkinPageScope(
        skin, page, subject, feed, feedModel, feedShelves, search, searchState, data, player, playback.current, playback.isPlaying,
        LocalSkinNavigate.current, onBack, openMenu = { menuTrack = it },
    )
    val blocks = remember(skin, page) { page.visibleBlocks(skin) }
    // Read here, not inside the list: each song of a long list is then its own lazy row.
    val tiles = blocks.mapIndexed { at, block -> key(at, block) { skinTiles(block, scope) } }

    val announcements = remember(blocks) { if (page.replace == SkinReplace.HOME) announcementIndex(blocks) else -1 }
    val listState = rememberLazyListState()
    if (page.replace == SkinReplace.HOME) OnHomePreview { listState.scrollToItem(0) }

    // An edge-to-edge page lets a picture-like first block run under the status bar; anything else keeps clear of it.
    val bleed = page.edge && blocks.firstOrNull()?.type in BleedBlocks
    val content: @Composable (Dp) -> Unit = { top ->
        Box(Modifier.fillMaxSize()) {
            SkinPageBackground(scope)
            LazyColumn(
                modifier = Modifier.fillMaxSize().adaptiveContentWidth().align(Alignment.TopCenter),
                state = listState,
                // Past the corner button too, so it never sits on the last row for good.
                contentPadding = PaddingValues(top = if (bleed) 0.dp else top + 8.dp, bottom = bottom + 64.dp),
            ) {
                // The margins the page gives its own blocks.
                fun announce(at: Int) {
                    if (at == announcements) item(key = "sdui_home") { SduiSlot("home", PaddingValues(horizontal = 16.dp, vertical = 6.dp)) }
                }
                blocks.forEachIndexed { at, block ->
                    announce(at)
                    val list = tiles[at].orEmpty()
                    when {
                        bleed && at == 0 -> item { SkinPageBlockView(block, scope) }
                        block.type == SkinPageBlockType.FEED -> items(feedShelves) { SkinFeedShelf(it, scope) }
                        block.type.isList && list.isEmpty() -> Unit
                        block.type.isList && block.layout == SkinListLayout.ROW -> item { SkinTileStrip(block, list, scope, 16.dp) }
                        block.type.isList -> {
                            if (block.text.isNotBlank()) item { SkinListTitle(block, 16.dp) }
                            if (block.layout == SkinListLayout.LIST) {
                                itemsIndexed(list) { index, tile -> SkinTileRow(tile, block, scope, 16.dp) { scope.tap(block, list, index) } }
                            } else {
                                items(list.indices.chunked(block.columns)) { row -> SkinTileGridRow(row, list, block, scope, 16.dp) }
                            }
                        }
                        else -> item { SkinPageBlockView(block, scope, inset = 16.dp) }
                    }
                }
                announce(blocks.size)
                val lists = blocks.indices.filter { blocks[it].type.isList }
                when {
                    state == SkinSubjectState.Loading -> item {
                        Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { ExpressiveInlineLoadingIndicator() }
                    }
                    lists.isNotEmpty() && lists.all { tiles[it]?.isEmpty() == true } &&
                        (searchState == null || searchState.status == SearchStatus.EMPTY) -> item {
                        Text(
                            stringResource(R.string.skin_page_empty),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(48.dp),
                        )
                    }
                }
            }
        }
    }
    if (page.header) {
        GlassHeaderLayout(
            modifier = Modifier.fillMaxSize(),
            header = { modifier, backdrop ->
                ExpressiveHeader(page.title.ifBlank { subject?.title.orEmpty() }, modifier, onBack = onBack, backdrop = backdrop)
            },
            content = content,
        )
    } else {
        content(WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
    }

    menuTrack?.let { track ->
        TrackContextMenuSheet(
            target = TrackMenuTarget.Track(track.title, track.artist, ""),
            capabilities = TrackMenuCapabilities(showDeleteScrobble = false),
            playableTrack = track,
            onDismiss = { menuTrack = null },
        )
    }
}

@Composable
private fun SkinPageBackground(scope: SkinPageScope) {
    val background = scope.page.background
    if (background.type == SkinBackgroundType.DEFAULT) return
    val art = scope.subject?.let { PlayableTrack(it.title, it.subtitle, artworkUrl = it.artworkUrl) } ?: scope.current
    // With nothing open and nothing playing there is no cover to draw.
    if (background.type == SkinBackgroundType.ARTWORK && art == null) return
    SkinPlayerBackground(scope.skin, background, art ?: PlayableTrack("", ""))
}

/** Home loads the feed as its own page does; any other page shows the copy already loaded. */
@Composable
private fun pageFeed(needed: Boolean, model: FeedViewModel?, data: SkinPagesViewModel): FeedData? {
    if (!needed) return null
    if (model == null) return remember { data.cachedFeed() }
    LifecycleResumeEffect(model) {
        model.onVisible()
        onPauseOrDispose { }
    }
    return model.uiState.collectAsStateWithLifecycle().value.feedData
}

private fun SkinPageBlock.uses(source: SkinSource): Boolean = this.source == source || children.any { it.uses(source) }

private fun SkinPageBlock.has(type: SkinPageBlockType): Boolean = this.type == type || children.any { it.has(type) }

private val BleedBlocks = setOf(
    SkinPageBlockType.PICTURE, SkinPageBlockType.ARTIST, SkinPageBlockType.BLUR, SkinPageBlockType.SHADER, SkinPageBlockType.COVER,
)

/** The shelves Home shows: its first page, then the ones it loaded since, without those the user hid. */
@Composable
private fun homeShelves(feed: FeedData?, model: FeedViewModel?): List<HomeShelf> {
    val paged = model?.uiState?.collectAsStateWithLifecycle()?.value?.pagedShelves.orEmpty()
    val hidden = model?.ytMusicHiddenSections?.collectAsStateWithLifecycle()?.value.orEmpty()
    return remember(feed, paged, hidden) {
        (feed?.nativeShelves.orEmpty() + paged).distinctBy { it.title }.filter { it.items.isNotEmpty() && it.title !in hidden }
    }
}

/** Null while a list is still loading; empty for blocks that are no list. */
@Composable
internal fun skinTiles(block: SkinPageBlock, scope: SkinPageScope): List<SkinTile>? {
    val source = block.source ?: return emptyList()
    val all = when (source) {
        SkinSource.THIS -> when (block.type) {
            SkinPageBlockType.SONGS -> scope.subject?.songs
            SkinPageBlockType.ALBUMS -> scope.subject?.albums
            else -> scope.subject?.artists
        }
        SkinSource.SINGLES -> scope.subject?.singles
        SkinSource.RESULTS -> remember(scope.searchState?.results, scope.searchState?.tab) { scope.searchState?.tiles(block.type) }
        SkinSource.FEED -> remember(scope.feed) { scope.feed?.tiles(block.type) }
        else -> remember(block.type, source, block.limit) { scope.data.tiles(block.type, source, block.limit ?: 20) }
            .collectAsStateWithLifecycle(initialValue = null).value
    }
    val limit = block.limit
    return remember(all, limit) { if (limit != null) all?.take(limit) else all }
}

/** The tab of the app's search that fills this kind of list. */
internal val SkinPageBlockType.searchTab: SearchTab
    get() = when (this) {
        SkinPageBlockType.ALBUMS -> SearchTab.ALBUMS
        SkinPageBlockType.ARTISTS -> SearchTab.ARTISTS
        SkinPageBlockType.PLAYLISTS -> SearchTab.PLAYLISTS
        else -> SearchTab.TRACKS
    }

internal fun SearchUiState.tiles(type: SkinPageBlockType): List<SkinTile> = if (tab != type.searchTab) emptyList() else results.mapNotNull {
    when (type) {
        SkinPageBlockType.ALBUMS -> albumTile(it.name, it.artist.orEmpty(), it.artworkUrl, it.entityId, subtitle = it.subtitle ?: it.artist.orEmpty())
        SkinPageBlockType.ARTISTS ->
            SkinTile(it.name, it.subtitle.orEmpty(), artworkUrl = it.artworkUrl, route = Screen.ArtistDetail.createRoute(it.name, it.entityId))
        SkinPageBlockType.PLAYLISTS -> it.entityId?.let { id -> feedPlaylistTile(id, it.name, it.subtitle.orEmpty(), it.artworkUrl) }
        else -> it.toPlayableTrack().toTile()
    }
}

private fun FeedData.tiles(type: SkinPageBlockType): List<SkinTile> = when (type) {
    SkinPageBlockType.SONGS -> quickPicks.map { it.toPlayableTrack().toTile() }
    SkinPageBlockType.ALBUMS -> recentAlbums.map { albumTile(it.title, it.artist, it.artworkUrl, it.browseId) }
    SkinPageBlockType.ARTISTS ->
        topArtists.map { SkinTile(it.name, artworkUrl = it.artworkUrl, route = Screen.ArtistDetail.createRoute(it.name, it.browseId)) }
    else -> (ytSuggestedPlaylists + nativeShelves.flatMap { it.items }.filterIsInstance<HomeShelfItem.Playlist>().map { it.playlist })
        .distinctBy { it.id }
        .map { feedPlaylistTile(it.id, it.title, it.author.orEmpty(), it.artworkUrl) }
}

/** YouTube lists albums among playlists; their ids say which is which. */
private fun feedPlaylistTile(id: String, title: String, subtitle: String, artworkUrl: String?) =
    if (id.startsWith("MPRE")) albumTile(title, subtitle, artworkUrl, id)
    else SkinTile(title, subtitle, artworkUrl = artworkUrl, route = Screen.FeedPlaylistDetail.createRoute(id))
