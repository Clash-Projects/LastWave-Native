package com.lastwave.app.ui.search

import com.lastwave.app.ui.theme.controlGlass
import com.lastwave.app.ui.common.GlassHeaderLayout
import com.lastwave.app.ui.theme.isLiquidGlassBackdropSupported
import com.lastwave.app.ui.common.elasticEdges
import com.lastwave.app.ui.common.trackClicks
import com.lastwave.app.ui.theme.LocalIosTheme
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.animateColorAsState
import com.lastwave.app.ui.common.ExplicitTitle
import androidx.compose.runtime.ReadOnlyComposable
import com.lastwave.app.ui.skin.SkinCard
import com.lastwave.app.ui.skin.SkinCornerShape
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.lastwave.app.ui.recognition.MusicRecognitionButton
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import com.lastwave.app.ui.theme.ThemedFilledIconButton as FilledIconButton
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilledTonalToggleButtonDefaults
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import com.lastwave.app.R
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.lastwave.app.data.search.SearchResultItem
import com.lastwave.app.data.search.SearchTab
import com.lastwave.app.ui.common.swipeToQueue
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.ArtworkViewModel
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.common.HeaderActionIcon
import com.lastwave.app.ui.common.GroupGap
import com.lastwave.app.ui.common.GroupPosition
import com.lastwave.app.ui.common.groupPositionFor
import com.lastwave.app.ui.common.groupShape
import com.lastwave.app.ui.common.TrackContextMenuSheet
import com.lastwave.app.ui.common.TrackMenuCapabilities
import com.lastwave.app.ui.common.TrackMenuTarget
import com.lastwave.app.ui.common.TrackMiniTrayData
import com.lastwave.app.ui.common.TrackMiniTraySheet
import com.lastwave.app.ui.common.safeDrawingBottomPadding
import com.lastwave.app.ui.common.safeHorizontalContentPadding
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.player.LocalMiniPlayerScrollClearance

import androidx.compose.foundation.background

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor



private val SearchHeaderShape @Composable @ReadOnlyComposable get() = SkinCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)

private val EXPLORE_GENRES = listOf(
    "Pop", "Rock", "Hip-Hop", "Lo-Fi", "Electronic", "Indie",
    "R&B", "Bollywood", "Jazz", "Metal", "Acoustic", "Chill",
    "Anime", "Classical", "Synthwave",
)

/**
 * YouTube Music styled search experience with live auto-complete suggestions,
 * persistent search history, top result card and explore tags.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    onBack: () -> Unit = {},
    onOpenArtist: (name: String, browseId: String?) -> Unit = { _, _ -> },
    onOpenAlbum: (title: String, artist: String, browseId: String?) -> Unit = { _, _, _ -> },
    onOpenPlaylist: (playlistId: String) -> Unit = {},
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val textContext = LocalContext.current

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val artworkViewModel: ArtworkViewModel = hiltViewModel()
    val musicPlayer = com.lastwave.app.ui.player.LocalMusicPlayer.current
    val playbackState by musicPlayer.listPlaybackState.collectAsStateWithLifecycle()
    var menuTarget by remember { mutableStateOf<TrackMenuTarget?>(null) }
    var menuPlayableTrack by remember { mutableStateOf<com.lastwave.app.playback.PlayableTrack?>(null) }
    // Long-press (deep press) on a TRACKS row opens the mini tray;
    // the overflow button keeps the full sheet.
    var miniTrayItem by remember { mutableStateOf<SearchResultItem?>(null) }
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var searchFocused by remember { mutableStateOf(false) }
    var keyboardWasVisible by remember { mutableStateOf(false) }
    val keyboardVisible = WindowInsets.isImeVisible
    val keyboardController = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val voiceSearchLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spokenQuery = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spokenQuery.isNullOrBlank()) {
                viewModel.executeSearch(spokenQuery)
            }
        }
    }

    if (!com.lastwave.app.ui.common.LocalBackPreview.current) LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }

    if (!com.lastwave.app.ui.common.LocalBackPreview.current) DisposableEffect(Unit) {
        onDispose {
            keyboardController?.hide()
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(keyboardVisible) {
        if (!keyboardVisible && keyboardWasVisible) focusManager.clearFocus()
        keyboardWasVisible = keyboardVisible
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        GlassHeaderLayout(
            modifier = Modifier.fillMaxSize().adaptiveContentWidth(maxWidth = 860.dp),
            viewportGutter = if (isLiquidGlassBackdropSupported()) 0.dp else null,
            header = { headerModifier, backdrop ->
        Surface(
            shape = SearchHeaderShape,
            color = if (LocalIosTheme.current) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = if (LocalIosTheme.current) 0.dp else 2.dp,
            modifier = headerModifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                    )
                    .padding(horizontal = 16.dp)
                    .padding(top = 6.dp, bottom = 10.dp),
            ) {
                // Top Search Input Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HeaderActionIcon(Icons.AutoMirrored.Rounded.ArrowBack, textContext.getString(R.string.storage_back), onBack)
                    Spacer(Modifier.width(10.dp))

                    val pillBg = if (LocalIosTheme.current) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerHighest


                    BasicTextField(
                        value = state.query,
                        onValueChange = viewModel::setQuery,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                focusManager.clearFocus()
                                viewModel.searchNow()
                            },
                            onDone = {
                                focusManager.clearFocus()
                                viewModel.searchNow()
                            },
                            onGo = {
                                focusManager.clearFocus()
                                viewModel.searchNow()
                            },
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .focusRequester(focusRequester)
                            .onFocusChanged { searchFocused = it.isFocused },
                        decorationBox = { innerTextField ->
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .then(if (backdrop == null) Modifier.background(pillBg)
                                        else Modifier.controlGlass(backdrop, CircleShape, pillBg))
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = stringResource(R.string.search_cd),
                                    tint = if (state.query.isNotEmpty()) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f)
                                    },
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clickable(enabled = state.query.isNotBlank()) {
                                            focusManager.clearFocus()
                                            viewModel.searchNow()
                                        },
                                )
                                Spacer(Modifier.width(10.dp))
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    if (state.query.isEmpty()) {
                                        Text(
                                            text = when (state.tab) {
                                                SearchTab.LOCAL -> stringResource(R.string.search_hint_local)
                                                else -> stringResource(R.string.search_hint_yt)
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.74f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    innerTextField()
                                }
                                if (state.query.isNotEmpty()) {
                                    IconButton(
                                        onClick = viewModel::clearQuery,
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Clear,
                                            contentDescription = stringResource(R.string.search_clear_cd),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        },
                    )

                    AnimatedVisibility(
                        visible = !searchFocused,
                        enter = fadeIn() + expandHorizontally(),
                        exit = fadeOut() + shrinkHorizontally(),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(4.dp))

                            MusicRecognitionButton(key = "recognition_search")

                            IconButton(
                                onClick = {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                        putExtra(
                                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                                        )
                                        putExtra(
                                            RecognizerIntent.EXTRA_PROMPT,
                                            context.getString(R.string.search_voice_prompt),
                                        )
                                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                                    }
                                    try {
                                        voiceSearchLauncher.launch(intent)
                                    } catch (_: ActivityNotFoundException) {
                                        Toast.makeText(
                                            context,
                                            R.string.search_voice_unavailable,
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = stringResource(R.string.search_voice_cd),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Modern Segmented Filter Pills
                SearchFilterPills(
                    selectedTab = state.tab,
                    onTabSelected = viewModel::setTab,
                )
            }
        }

            },
        ) { topInset ->
        Box(Modifier.fillMaxSize().safeHorizontalContentPadding()) {
            when {
                // 1. Live Auto-Complete Suggestions (while actively typing)
                state.isShowingSuggestions && (state.songSuggestions.isNotEmpty() || state.suggestions.isNotEmpty()) -> {
                    val matchingRecent = remember(state.query, state.recentSearches) {
                        val q = state.query.trim().lowercase()
                        if (q.isEmpty()) emptyList()
                        else state.recentSearches.filter { it.lowercase().contains(q) }.take(3)
                    }
                    val nonRecentSuggestions = remember(state.suggestions, matchingRecent) {
                        state.suggestions.filter { !matchingRecent.contains(it) }.distinct()
                    }

                    LazyColumn(
                        overscrollEffect = null,
                        contentPadding = PaddingValues(
                            top = topInset + 8.dp,
                            bottom = 24.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
                        ),
                        modifier = Modifier.fillMaxSize().elasticEdges(),
                    ) {
                        itemsIndexed(state.songSuggestions, key = { index, song -> "song_sugg_${song.videoId}_$index" }) { _, song ->
                            SuggestionRow(
                                fullText = song.name,
                                query = state.query,
                                isHistory = false,
                                onClick = {
                                    focusManager.clearFocus()
                                    viewModel.executeSearch(song.name)
                                },
                                onInsert = { viewModel.setQuery(song.name) },
                                song = song,
                            )
                        }

                        item(key = "explicit_direct_search") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        focusManager.clearFocus()
                                        viewModel.searchNow()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(16.dp))
                                Text(
                                    text = textContext.getString(R.string.search_search_for_value, (state.query.trim()).toString()),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        if (matchingRecent.isNotEmpty()) {
                            itemsIndexed(matchingRecent.distinct(), key = { idx, recentText -> "recent_match_${recentText}_$idx" }) { _, recentText ->
                                SuggestionRow(
                                    fullText = recentText,
                                    query = state.query,
                                    isHistory = true,
                                    onClick = {
                                        focusManager.clearFocus()
                                        viewModel.executeSearch(recentText)
                                    },
                                    onInsert = { viewModel.setQuery(recentText) },
                                )
                            }
                        }

                        itemsIndexed(nonRecentSuggestions, key = { idx, suggestion -> "sugg_${suggestion}_$idx" }) { _, suggestion ->
                            SuggestionRow(
                                fullText = suggestion,
                                query = state.query,
                                isHistory = false,
                                onClick = {
                                    focusManager.clearFocus()
                                    viewModel.executeSearch(suggestion)
                                },
                                onInsert = { viewModel.setQuery(suggestion) },
                            )
                        }
                    }
                }

                // 2. Empty Query State: Show Recent Search History & Explore Tags
                state.query.isBlank() -> {
                    LazyColumn(
                        overscrollEffect = null,
                        contentPadding = PaddingValues(
                            top = topInset + 12.dp,
                            bottom = 24.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
                        ),
                        modifier = Modifier.fillMaxSize().elasticEdges(),
                    ) {
                        if (state.recentSearches.isNotEmpty()) {
                            item(key = "history_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        stringResource(R.string.search_recent),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    TextButton(onClick = viewModel::clearRecentSearches) {
                                        Text(stringResource(R.string.search_clear_all), style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                            itemsIndexed(state.recentSearches.distinct(), key = { idx, recentQuery -> "hist_${recentQuery}_$idx" }) { _, recentQuery ->
                                RecentSearchRow(
                                    text = recentQuery,
                                    onClick = {
                                        focusManager.clearFocus()
                                        viewModel.executeSearch(recentQuery)
                                    },
                                    onDelete = { viewModel.removeRecentSearch(recentQuery) },
                                )
                            }
                            item(key = "history_spacer") {
                                Spacer(Modifier.height(16.dp))
                            }
                        }

                        item(key = "explore_section") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(bottom = 12.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Explore,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        stringResource(R.string.search_explore),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    EXPLORE_GENRES.forEach { genre ->
                                        AssistChip(
                                            onClick = {
                                                focusManager.clearFocus()
                                                viewModel.executeSearch(genre)
                                            },
                                            label = { Text(genre, style = MaterialTheme.typography.labelLarge) },
                                            colors = AssistChipDefaults.assistChipColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                labelColor = MaterialTheme.colorScheme.onSurface,
                                            ),
                                            shape = SkinCornerShape(12.dp),
                                            border = null,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    Crossfade(
                        targetState = state.status,
                        animationSpec = tween(ExpressiveMotion.Standard, easing = FastOutSlowInEasing),
                        label = "searchState",
                    ) { status ->
                        when (status) {
                            SearchStatus.IDLE -> Box(Modifier.fillMaxSize())
                            SearchStatus.LOADING -> Box(Modifier.fillMaxSize().padding(top = topInset), contentAlignment = Alignment.Center) {
                                com.lastwave.app.ui.common.ExpressiveLoadingIndicator()
                            }
                            SearchStatus.ERROR -> Box(Modifier.fillMaxSize().padding(top = topInset), contentAlignment = Alignment.Center) {
                                VideoSearchRetry(onRetry = viewModel::searchNow)
                            }
                            SearchStatus.EMPTY -> Box(Modifier.fillMaxSize().padding(top = topInset), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        Icons.Rounded.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(44.dp),
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Text(stringResource(R.string.search_no_results, state.query), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            SearchStatus.RESULTS -> {
                                val topResult = state.results.firstOrNull()
                                val otherResults = remember(state.results) { state.results.drop(1) }
                                fun isPlaying(item: SearchResultItem): Boolean {
                                    val current = playbackState.current ?: return false
                                    if (!playbackState.isPlaying) return false
                                    if (item.isVideo) return current.videoId == item.videoId
                                    return (state.tab == SearchTab.TRACKS || state.tab == SearchTab.LOCAL || state.tab == SearchTab.PODCASTS) &&
                                        current.title.equals(item.name, ignoreCase = true) &&
                                        (item.artist.isNullOrBlank() || current.artist.equals(item.artist, ignoreCase = true))
                                }

                                fun openResult(item: SearchResultItem) {
                                    when (state.tab) {
                                        SearchTab.ARTISTS -> onOpenArtist(item.name, item.entityId)
                                        SearchTab.ALBUMS -> onOpenAlbum(item.name, item.artist.orEmpty(), item.entityId)
                                        SearchTab.PLAYLISTS -> item.entityId?.let(onOpenPlaylist)
                                        else -> viewModel.playResult(item)
                                    }
                                }

                                fun showMenu(item: SearchResultItem) {
                                    menuPlayableTrack = null
                                    menuTarget = when (state.tab) {
                                        SearchTab.TRACKS, SearchTab.VIDEOS, SearchTab.LOCAL, SearchTab.PODCASTS -> {
                                            menuPlayableTrack = item.toPlayableTrack(podcast = state.tab == SearchTab.PODCASTS)
                                            TrackMenuTarget.Track(item.name, item.artist.orEmpty(), item.url)
                                        }
                                        SearchTab.ARTISTS -> TrackMenuTarget.Artist(item.name, item.url)
                                        SearchTab.ALBUMS -> TrackMenuTarget.Album(item.name, item.artist.orEmpty(), item.url)
                                        SearchTab.PLAYLISTS -> null
                                    }
                                }

                                fun longPress(item: SearchResultItem) {
                                    if (item.isVideo) showMenu(item)
                                    else if (item.canQueue(state.tab)) miniTrayItem = item
                                }

                                LazyColumn(
                                    overscrollEffect = null,
                                    modifier = Modifier.elasticEdges(),
                                    contentPadding = PaddingValues(
                                        top = topInset + 8.dp,
                                        bottom = 24.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
                                    ),
                                ) {
                                    if (topResult != null) {
                                        item(key = "top_result_card", contentType = "top_card") {
                                            TopResultCard(
                                                item = topResult,
                                                tab = state.tab,
                                                isPlaying = isPlaying(topResult),
                                                onPlay = { openResult(topResult) },
                                                onLongClick = { longPress(topResult) },
                                            )
                                            Spacer(Modifier.height(8.dp))
                                        }
                                    }

                                    itemsIndexed(
                                        otherResults,
                                        key = { index, item -> "${item.entityId ?: item.url.ifBlank { "${item.name}_${item.artist.orEmpty()}" }}_$index" },
                                        contentType = { _, _ -> "search_result" },
                                    ) { index, item ->
                                        SearchResultRow(
                                            item = item,
                                            position = groupPositionFor(index, otherResults.size),
                                            tab = state.tab,
                                            isPlaying = isPlaying(item),
                                            onClick = { openResult(item) },
                                            onLongClick = { longPress(item) },
                                            onMenu = { showMenu(item) },
                                        )
                                    }
                                    val token = state.continuation
                                    if (token != null) {
                                        item(key = "video_pagination") {
                                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                                if (state.loadMoreFailed) {
                                                    VideoSearchRetry(onRetry = viewModel::loadMore)
                                                } else {
                                                    LaunchedEffect(token) { viewModel.loadMore() }
                                                    com.lastwave.app.ui.common.ExpressiveLoadingIndicator()
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }

    menuTarget?.let { target ->
        TrackContextMenuSheet(
            target = target,
            playableTrack = menuPlayableTrack,
            capabilities = TrackMenuCapabilities(showDeleteScrobble = state.tab != SearchTab.PODCASTS),
            playbackSourceLabel = "Search",
            onWatchVideo = menuPlayableTrack?.takeIf { it.startInVideoMode }?.let { video ->
                { musicPlayer.play(video, sourceLabel = "Search") }
            },
            onRefreshArtwork = (target as? TrackMenuTarget.Track)?.let { trackTarget ->
                { artworkViewModel.refresh(trackTarget.name, trackTarget.artist) }
            },
            onDismiss = { menuTarget = null },
        )
    }

    miniTrayItem?.let { item ->
        TrackMiniTraySheet(
            data = TrackMiniTrayData(
                title = item.name,
                artist = item.artist.orEmpty(),
                album = item.subtitle,
                artworkUrl = item.artworkUrl,
                videoId = item.videoId,
                durationMs = item.durationMs,
                isExplicit = item.isExplicit,
                sourceLabel = "Search",
                onPlay = { viewModel.playResult(item) },
            ),
            onDismiss = { miniTrayItem = null },
        )
    }
}

@Composable
private fun VideoSearchRetry(onRetry: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.search_video_error), color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onRetry) { Text(stringResource(R.string.video_retry)) }
    }
}

private fun SearchResultItem.canQueue(tab: SearchTab) =
    tab == SearchTab.TRACKS || tab == SearchTab.VIDEOS ||
        (tab == SearchTab.LOCAL && entityId?.startsWith("offline_playlist:") != true)

@Composable
private fun SearchResultArtwork(item: SearchResultItem, tab: SearchTab, isPlaying: Boolean, top: Boolean) {
    val fallback = when (tab) {
        SearchTab.TRACKS -> if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote
        SearchTab.VIDEOS -> Icons.Rounded.SmartDisplay
        SearchTab.LOCAL -> when {
            isPlaying -> Icons.Rounded.GraphicEq
            item.entityId?.startsWith("offline_playlist:") == true -> Icons.AutoMirrored.Rounded.QueueMusic
            else -> Icons.Rounded.MusicNote
        }
        SearchTab.PODCASTS -> if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.Mic
        SearchTab.ARTISTS -> Icons.Rounded.Person
        SearchTab.ALBUMS -> Icons.Rounded.Album
        SearchTab.PLAYLISTS -> Icons.AutoMirrored.Rounded.QueueMusic
    }
    val size = when {
        item.isVideo -> if (top) Modifier.size(100.dp, 56.dp) else Modifier.size(88.dp, 48.dp)
        !top -> Modifier.size(48.dp)
        tab == SearchTab.TRACKS -> Modifier.size(72.dp)
        else -> Modifier.size(68.dp)
    }
    val shape = if (tab == SearchTab.ARTISTS) CircleShape else SkinCornerShape(if (LocalIosTheme.current) 12.dp else if (top) 6.dp else 4.dp)
    Box(modifier = size.clip(shape), contentAlignment = Alignment.Center) {
        if (item.isVideo) {
            // An album-art lookup can replace the selected upload with a different recording.
            Icon(fallback, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            AsyncImage(
                model = item.artworkUrl ?: "https://i.ytimg.com/vi/${item.videoId}/mqdefault.jpg",
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            item.durationMs?.let { duration ->
                Text(
                    text = DateUtils.formatElapsedTime(duration / 1_000L),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    maxLines = 1,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp)
                        .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.9f), SkinCornerShape(4.dp))
                        .padding(horizontal = 4.dp),
                )
            }
        } else {
            ArtworkImage(
                name = item.name,
                artist = item.artist.orEmpty(),
                embeddedUrl = item.artworkUrl,
                fallbackIcon = fallback,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (isPlaying) {
            com.lastwave.app.ui.player.PlayingWaveBars(
                modifier = Modifier.align(if (item.isVideo) Alignment.TopStart else Alignment.BottomEnd)
                    .padding(if (top) 3.dp else 2.dp).size(24.dp, 18.dp),
            )
        }
    }
}

/** Featured Top Result Card styled after YouTube Music hero cards. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun TopResultCard(
    item: SearchResultItem,
    tab: SearchTab,
    isPlaying: Boolean = false,
    onPlay: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val textContext = LocalContext.current

    val queueTrack: (() -> com.lastwave.app.playback.PlayableTrack)? = if (item.canQueue(tab)) ({ item.toPlayableTrack() }) else null
    val ios = LocalIosTheme.current
    val shape = groupShape(GroupPosition.SINGLE)
    val containerColor = if (ios) MaterialTheme.colorScheme.surfaceContainerLow else if (isPlaying) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
    }
    val cardContentColor = MaterialTheme.colorScheme.onSurface
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    SkinCard(
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = cardContentColor,
        ),
        modifier = Modifier
            .swipeToQueue(queueTrack)
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .trackClicks(
                track = queueTrack,
                onClick = onPlay,
                onLongClick = onLongClick?.let { action ->
                    {
                        haptics.performHapticFeedback(
                            androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress,
                        )
                        action()
                    }
                },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .topSongBackground(item)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchResultArtwork(item, tab, isPlaying, top = true)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Surface(
                    shape = SkinCornerShape(6.dp),
                    color = if (ios) Color.Transparent else MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                    modifier = Modifier.padding(bottom = 4.dp),
                ) {
                    Text(
                        when (tab) {
                            SearchTab.TRACKS -> textContext.getString(R.string.search_top_song)
                            SearchTab.VIDEOS -> textContext.getString(R.string.search_top_video)
                            SearchTab.LOCAL -> textContext.getString(R.string.search_local_match)
                            SearchTab.PODCASTS -> textContext.getString(R.string.search_top_podcast)
                            SearchTab.ARTISTS -> textContext.getString(R.string.search_top_artist)
                            SearchTab.ALBUMS -> textContext.getString(R.string.search_top_album)
                            SearchTab.PLAYLISTS -> textContext.getString(R.string.search_top_playlist)
                        },
                        style = if (ios) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (ios) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                ExplicitTitle(item.isExplicit) {
                    Text(
                        item.name,
                        style = if (ios) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val subtitle = when (tab) {
                    SearchTab.TRACKS, SearchTab.VIDEOS -> item.artist.orEmpty()
                    SearchTab.LOCAL -> listOfNotNull(item.artist, item.subtitle).distinct().joinToString(" • ")
                    SearchTab.PODCASTS -> listOfNotNull(item.artist, item.subtitle).distinct().joinToString(" • ")
                    SearchTab.ALBUMS -> item.artist.orEmpty()
                    SearchTab.PLAYLISTS -> item.subtitle.orEmpty()
                    SearchTab.ARTISTS -> item.subtitle.orEmpty().ifBlank { "Artist" }
                }
                if (subtitle.isNotBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                onClick = onPlay,
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier.size(46.dp),
            ) {
                Icon(
                    if (tab == SearchTab.PLAYLISTS) Icons.AutoMirrored.Rounded.ArrowForward else Icons.Rounded.PlayArrow,
                    contentDescription = if (tab == SearchTab.PLAYLISTS) textContext.getString(R.string.search_open_playlist_cd) else textContext.getString(R.string.search_play_top_cd),
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

@Composable
private fun SuggestionRow(
    fullText: String,
    query: String,
    isHistory: Boolean,
    onClick: () -> Unit,
    onInsert: () -> Unit,
    song: SearchResultItem? = null,
) {
    val baseColor = MaterialTheme.colorScheme.onSurface
    val highlightColor = MaterialTheme.colorScheme.primary
    val annotated = remember(fullText, query, baseColor, highlightColor) {
        buildHighlightedSuggestion(fullText, query, baseColor, highlightColor)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (song != null) {
            val thumbnailUrl = remember(song.artworkUrl) { suggestionThumbnailUrl(song.artworkUrl) }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(SkinCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                AsyncImage(
                    model = thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            Icon(
                if (isHistory) Icons.Rounded.History else Icons.Rounded.Search,
                contentDescription = null,
                tint = if (isHistory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = annotated,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 14.dp),
        )
        IconButton(
            onClick = onInsert,
            modifier = Modifier.size(32.dp),
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.search_insert_cd),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = 135f },
            )
        }
    }
}

private fun suggestionThumbnailUrl(url: String?): String? {
    if (url.isNullOrBlank()) return null
    return when {
        url.contains("googleusercontent.com") || url.contains("ggpht.com") ->
            url.substringBeforeLast('=') + "=w120-h120-l90-rj"
        url.contains("ytimg.com") || url.contains("img.youtube.com/vi/") ->
            url.substringBeforeLast('/') + if (url.contains("/vi_webp/")) "/default.webp" else "/default.jpg"
        else -> url
    }
}

private fun buildHighlightedSuggestion(
    suggestion: String,
    query: String,
    baseColor: Color,
    highlightColor: Color,
): AnnotatedString {
    val q = query.trim()
    if (q.isEmpty()) return AnnotatedString(suggestion)
    val idx = suggestion.indexOf(q, ignoreCase = true)
    if (idx < 0 || idx >= suggestion.length) return AnnotatedString(suggestion)
    // Unicode case-folding can change code-unit length, so clamp the match end.
    val matchEnd = (idx + q.length).coerceAtMost(suggestion.length)

    return buildAnnotatedString {
        if (idx > 0) {
            withStyle(SpanStyle(color = baseColor, fontWeight = FontWeight.Normal)) {
                append(suggestion.substring(0, idx))
            }
        }
        withStyle(SpanStyle(color = highlightColor, fontWeight = FontWeight.Bold)) {
            append(suggestion.substring(idx, matchEnd))
        }
        if (matchEnd < suggestion.length) {
            withStyle(SpanStyle(color = baseColor, fontWeight = FontWeight.SemiBold)) {
                append(suggestion.substring(matchEnd))
            }
        }
    }
}

@Composable
private fun RecentSearchRow(
    text: String,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.History,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 14.dp),
        )
        IconButton(
            onClick = onDelete,
            modifier = Modifier.size(32.dp),
        ) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = stringResource(R.string.search_remove_cd),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun SearchResultRow(
    item: SearchResultItem,
    position: GroupPosition,
    tab: SearchTab,
    isPlaying: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val queueTrack: (() -> com.lastwave.app.playback.PlayableTrack)? = if (item.canQueue(tab)) ({ item.toPlayableTrack() }) else null
    val ios = LocalIosTheme.current
    Row(
        modifier = modifier
            .swipeToQueue(queueTrack)
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = if (position == GroupPosition.TOP || position == GroupPosition.MIDDLE) (if (ios) 2.dp else GroupGap) else 0.dp)
            .clip(groupShape(position))
            .background(
                if (isPlaying) MaterialTheme.colorScheme.primaryContainer
                else com.lastwave.app.ui.common.groupContainer,
            )
            .trackClicks(
                track = queueTrack,
                onClick = onClick,
                onLongClick = if (tab == SearchTab.TRACKS || tab == SearchTab.LOCAL) onLongClick else onMenu,
            )
            .padding(horizontal = 12.dp, vertical = if (ios) 8.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchResultArtwork(item, tab, isPlaying, top = false)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            ExplicitTitle(item.isExplicit) {
                Text(
                    item.name,
                    style = if (ios) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isPlaying) FontWeight.Bold else if (ios) FontWeight.Medium else FontWeight.Normal,
                    color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val subtitle = when (tab) {
                SearchTab.TRACKS -> listOfNotNull(item.artist, item.subtitle).joinToString(" \u2022 ")
                SearchTab.LOCAL -> listOfNotNull(item.artist, item.subtitle).distinct().joinToString(" \u2022 ")
                SearchTab.PODCASTS -> listOfNotNull(item.artist, item.subtitle).distinct().joinToString(" \u2022 ")
                SearchTab.VIDEOS -> item.artist.orEmpty()
                SearchTab.ALBUMS -> item.subtitle ?: item.artist.orEmpty()
                SearchTab.PLAYLISTS -> item.subtitle.orEmpty()
                SearchTab.ARTISTS -> item.subtitle.orEmpty()
            }
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = if (ios) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (tab != SearchTab.PLAYLISTS && item.entityId?.startsWith("offline_playlist:") != true) {
            com.lastwave.app.ui.common.OverflowMenuButton(onClick = onMenu)
        }
    }
}

@Composable
private fun SearchFilterPills(
    selectedTab: SearchTab,
    onTabSelected: (SearchTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = listOf(
        SearchTab.TRACKS to R.string.search_tab_tracks,
        SearchTab.VIDEOS to R.string.search_tab_videos,
        SearchTab.LOCAL to R.string.search_tab_local,
        SearchTab.PODCASTS to R.string.search_tab_podcasts,
        SearchTab.ARTISTS to R.string.search_tab_artists,
        SearchTab.ALBUMS to R.string.search_tab_albums,
        SearchTab.PLAYLISTS to R.string.search_tab_playlists,
    )
    if (LocalIosTheme.current) {
        val palette = MaterialTheme.colorScheme
        Row(
            modifier = modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tabs.forEach { (tab, label) ->
                val selected = selectedTab == tab
                val fill by animateColorAsState(
                    if (selected) palette.onSurface else palette.surfaceContainerHigh,
                    label = "filterBackground",
                )
                Text(
                    text = stringResource(label),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) palette.surface else palette.onSurface,
                    modifier = Modifier
                        .selectable(selected, role = Role.Tab) { onTabSelected(tab) }
                        .padding(vertical = 6.dp)
                        .background(fill, CircleShape)
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        }
        return
    }
    val colors = FilledTonalToggleButtonDefaults.filledTonalToggleButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, (tab, labelRes) ->
            val selected = selectedTab == tab
            val shapes = when (index) {
                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                tabs.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            FilledTonalToggleButton(
                checked = selected,
                onCheckedChange = { onTabSelected(tab) },
                shapes = shapes,
                colors = colors,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier.height(36.dp),
            ) {
                Text(
                    text = stringResource(labelRes),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}
