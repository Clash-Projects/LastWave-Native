package com.lastwave.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.lastwave.app.ui.common.ExpressiveLoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lastwave.app.R
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.ui.common.ExpressiveHeader
import com.lastwave.app.ui.common.GlassHeaderLayout
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.common.safeDrawingBottomPadding
import com.lastwave.app.ui.common.safeHorizontalContentPadding
import com.lastwave.app.ui.player.LocalMiniPlayerScrollClearance
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

val DEFAULT_YT_MUSIC_SECTIONS = listOf(
    "Fresh finds, old favorites",
    "Listen again",
    "Forgotten favorites",
    "Listen together",
    "Mixes to explore",
    "Favourite to revisit",
    "Album for you",
    "Cover and remixes",
    "Recaps",
    "Albums for you",
    "From the community",
    "Heard in shorts",
    "From your library",
    "Your daily discover",
    "Featured playlist for you",
    "Live performances",
    "Similar to",
    "Recommended music videos",
    "COMMUNITY PLAYLISTS",
    "Energy boosters",
    "Feel good",
    "Workout",
    "Relax",
    "Focus",
    "Commute",
    "Party",
    "Romance",
    "Sleep",
)

data class UniversalSectionItem(
    val id: String,
    val titleRes: Int? = null,
    val rawTitle: String? = null,
    val subtitleRes: Int? = null,
    val rawSubtitle: String? = null,
    val isYouTube: Boolean = false,
    val icon: ImageVector,
)

val ALL_DEFAULT_UNIVERSAL_SECTIONS: List<UniversalSectionItem> = listOf(
    UniversalSectionItem("quick_tiles", titleRes = R.string.home_section_quick_tiles_title, subtitleRes = R.string.home_section_quick_tiles_sub, isYouTube = false, icon = Icons.Rounded.Dashboard),
    UniversalSectionItem("taste_strip", titleRes = R.string.home_section_taste_strip_title, subtitleRes = R.string.home_section_taste_strip_sub, isYouTube = false, icon = Icons.Rounded.Sell),
    UniversalSectionItem("discover_new_music", titleRes = R.string.home_section_discover_title, subtitleRes = R.string.home_section_discover_sub, isYouTube = false, icon = Icons.Rounded.Explore),
    UniversalSectionItem("preview_queues", titleRes = R.string.home_section_preview_queues_title, subtitleRes = R.string.home_section_preview_queues_sub, isYouTube = false, icon = Icons.Rounded.QueueMusic),
    UniversalSectionItem("quick_picks", titleRes = R.string.home_section_quick_picks_title, subtitleRes = R.string.home_section_quick_picks_sub, isYouTube = false, icon = Icons.Rounded.Bolt),
    UniversalSectionItem("because_you_listen_to", titleRes = R.string.home_section_because_title, subtitleRes = R.string.home_section_because_sub, isYouTube = false, icon = Icons.Rounded.History),
    UniversalSectionItem("fresh_finds", titleRes = R.string.home_section_fresh_title, subtitleRes = R.string.home_section_fresh_sub, isYouTube = false, icon = Icons.Rounded.Whatshot),
    UniversalSectionItem("yt:Fresh finds, old favorites", titleRes = com.lastwave.app.R.string.settings_fresh_finds_old_and_favorites, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Whatshot),
    UniversalSectionItem("yt:Listen again", titleRes = com.lastwave.app.R.string.settings_listen_again, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Replay),
    UniversalSectionItem("jump_back_in", titleRes = R.string.home_section_jump_title, subtitleRes = R.string.home_section_jump_sub, isYouTube = false, icon = Icons.Rounded.Replay),
    UniversalSectionItem("yt:Forgotten favorites", titleRes = com.lastwave.app.R.string.settings_forgotten_favorites, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Favorite),
    UniversalSectionItem("yt:Listen together", titleRes = com.lastwave.app.R.string.settings_listen_together, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Group),
    UniversalSectionItem("yt:Mixes to explore", titleRes = com.lastwave.app.R.string.home_section_mixes_title, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Shuffle),
    UniversalSectionItem("spotlight_hero", titleRes = R.string.home_section_spotlight_title, subtitleRes = R.string.home_section_spotlight_sub, isYouTube = false, icon = Icons.Rounded.Star),
    UniversalSectionItem("top_artists", titleRes = R.string.home_section_artists_title, subtitleRes = R.string.home_section_artists_sub, isYouTube = false, icon = Icons.Rounded.People),
    UniversalSectionItem("yt:Favourite to revisit", titleRes = com.lastwave.app.R.string.settings_favourite_to_revisit, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Favorite),
    UniversalSectionItem("heavy_rotation", titleRes = R.string.home_section_heavy_title, subtitleRes = R.string.home_section_heavy_sub, isYouTube = false, icon = Icons.Rounded.Favorite),
    UniversalSectionItem("albums_in_rotation", titleRes = R.string.home_section_albums_title, subtitleRes = R.string.home_section_albums_sub, isYouTube = false, icon = Icons.Rounded.Album),
    UniversalSectionItem("yt:Album for you", titleRes = com.lastwave.app.R.string.settings_album_for_you, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Album),
    UniversalSectionItem("new_releases", titleRes = R.string.home_section_releases_title, subtitleRes = R.string.home_section_releases_sub, isYouTube = false, icon = Icons.Rounded.NewReleases),
    UniversalSectionItem("yt:Cover and remixes", titleRes = com.lastwave.app.R.string.settings_cover_and_remixes, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.GraphicEq),
    UniversalSectionItem("yt:Recaps", titleRes = com.lastwave.app.R.string.settings_recaps, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.BarChart),
    UniversalSectionItem("yt:Albums for you", titleRes = com.lastwave.app.R.string.home_section_albums_title, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Album),
    UniversalSectionItem("trending_charts", titleRes = R.string.home_section_charts_title, subtitleRes = R.string.home_section_charts_sub, isYouTube = false, icon = Icons.Rounded.TrendingUp),
    UniversalSectionItem("yt:From the community", titleRes = com.lastwave.app.R.string.settings_from_the_community, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Group),
    UniversalSectionItem("yt:Heard in shorts", titleRes = com.lastwave.app.R.string.settings_heard_in_shorts, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.SmartDisplay),
    UniversalSectionItem("yt:From your library", titleRes = com.lastwave.app.R.string.settings_from_your_library, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.LibraryMusic),
    UniversalSectionItem("mixed_for_you", titleRes = R.string.home_section_mixes_title, subtitleRes = R.string.home_section_mixes_sub, isYouTube = false, icon = Icons.Rounded.Shuffle),
    UniversalSectionItem("yt:Your daily discover", titleRes = com.lastwave.app.R.string.settings_your_daily_discover, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.AutoAwesome),
    UniversalSectionItem("yt:Featured playlist for you", titleRes = com.lastwave.app.R.string.settings_featured_playlist_for_you, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.QueueMusic),
    UniversalSectionItem("yt:Live performances", titleRes = com.lastwave.app.R.string.settings_live_performances, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Headphones),
    UniversalSectionItem("friends_activity", titleRes = R.string.home_section_friends_title, subtitleRes = R.string.home_section_friends_sub, isYouTube = false, icon = Icons.Rounded.Group),
    UniversalSectionItem("podcast_shelf", titleRes = com.lastwave.app.R.string.home_section_podcasts_title, subtitleRes = com.lastwave.app.R.string.home_section_podcasts_sub, isYouTube = false, icon = Icons.Rounded.Mic),
    UniversalSectionItem("moods_and_genres", titleRes = R.string.moods_title, subtitleRes = com.lastwave.app.R.string.settings_browse_by_mood_and_genre, isYouTube = false, icon = Icons.Rounded.Category),
    // Extra default YTM sections
    UniversalSectionItem("yt:Similar to", titleRes = com.lastwave.app.R.string.settings_similar_to, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Subscriptions),
    UniversalSectionItem("yt:Music video for you", titleRes = com.lastwave.app.R.string.settings_music_video_for_you, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.SmartDisplay),
    UniversalSectionItem("yt:Trending songs for you", titleRes = com.lastwave.app.R.string.settings_trending_songs_for_you, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.TrendingUp),
    UniversalSectionItem("yt:Recommended music videos", titleRes = com.lastwave.app.R.string.settings_recommended_music_videos, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.SmartDisplay),
    UniversalSectionItem("yt:Energy boosters", titleRes = com.lastwave.app.R.string.settings_energy_boosters, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Bolt),
    UniversalSectionItem("yt:Feel good", titleRes = com.lastwave.app.R.string.settings_feel_good, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Favorite),
    UniversalSectionItem("yt:Workout", titleRes = com.lastwave.app.R.string.settings_workout, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Whatshot),
    UniversalSectionItem("yt:Relax", titleRes = com.lastwave.app.R.string.settings_relax, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Headphones),
    UniversalSectionItem("yt:Focus", titleRes = com.lastwave.app.R.string.player_button_style_focus_title, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.GraphicEq),
    UniversalSectionItem("yt:Commute", titleRes = com.lastwave.app.R.string.settings_commute, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Radio),
    UniversalSectionItem("yt:Party", titleRes = com.lastwave.app.R.string.settings_party, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.AutoAwesome),
    UniversalSectionItem("yt:Romance", titleRes = com.lastwave.app.R.string.settings_romance, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Favorite),
    UniversalSectionItem("yt:Sleep", titleRes = com.lastwave.app.R.string.settings_sleep, subtitleRes = com.lastwave.app.R.string.settings_youtube_music_section, isYouTube = true, icon = Icons.Rounded.Headphones),
)

@HiltViewModel
class HomeSectionsViewModel @Inject constructor(
    private val settingsPreferences: SettingsPreferences,
) : ViewModel() {
    data class UiState(
        val sections: List<UniversalSectionItem> = ALL_DEFAULT_UNIVERSAL_SECTIONS,
        val hiddenSections: Set<String> = emptySet(),
        val pinnedSections: Set<String> = emptySet(),
        val isLoaded: Boolean = false,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val settings = settingsPreferences.settings.first()
            val hiddenInApp = settings.hiddenHomeSections
            val ytHidden = settings.ytMusicHiddenSections
            val storedOrder = settings.homeSectionsOrder
            val pinned = settings.pinnedHomeSections
            val allHidden = hiddenInApp + ytHidden.map { "yt:$it" }.toSet()

            val defaultList = ALL_DEFAULT_UNIVERSAL_SECTIONS
            val orderedList = if (storedOrder.isEmpty()) {
                defaultList
            } else {
                val itemMap = defaultList.associateBy { it.id }
                val list = storedOrder
                    .filter { it != "hero_greeting" && it != "infinite_radio" }
                    .mapNotNull { itemMap[it] }
                    .toMutableList()
                for (defaultItem in defaultList) {
                    if (list.none { it.id == defaultItem.id }) {
                        list.add(defaultItem)
                    }
                }
                list
            }

            _uiState.value = UiState(
                sections = orderedList,
                hiddenSections = allHidden,
                pinnedSections = pinned,
                isLoaded = true,
            )
        }
    }

    fun moveSection(fromIndex: Int, toIndex: Int) {
        val current = _uiState.value
        if (!current.isLoaded) return
        val list = current.sections.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices) return
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        _uiState.update { it.copy(sections = list) }
        saveState(list, current.hiddenSections, current.pinnedSections)
    }

    fun moveSectionLive(fromIndex: Int, toIndex: Int) {
        val current = _uiState.value
        if (!current.isLoaded) return
        val list = current.sections.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices) return
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        _uiState.update { it.copy(sections = list) }
    }

    fun commitOrder() {
        val current = _uiState.value
        if (!current.isLoaded) return
        saveState(current.sections, current.hiddenSections, current.pinnedSections)
    }

    fun toggleVisibility(id: String, visible: Boolean) {
        val current = _uiState.value
        if (!current.isLoaded) return
        val newHidden = if (visible) current.hiddenSections - id else current.hiddenSections + id
        _uiState.update { it.copy(hiddenSections = newHidden) }
        saveState(current.sections, newHidden, current.pinnedSections)
    }

    fun togglePin(id: String) {
        val current = _uiState.value
        if (!current.isLoaded) return
        val isCurrentlyPinned = id in current.pinnedSections
        val newPinned = if (isCurrentlyPinned) current.pinnedSections - id else current.pinnedSections + id
        val list = current.sections.toMutableList()
        if (!isCurrentlyPinned) {
            val idx = list.indexOfFirst { it.id == id }
            if (idx > 0) {
                val item = list.removeAt(idx)
                list.add(0, item)
            }
        }
        _uiState.update { it.copy(sections = list, pinnedSections = newPinned) }
        saveState(list, current.hiddenSections, newPinned)
    }

    fun showAll() {
        val current = _uiState.value
        if (!current.isLoaded) return
        _uiState.update { it.copy(hiddenSections = emptySet()) }
        saveState(current.sections, emptySet(), current.pinnedSections)
    }

    fun hideAll() {
        val current = _uiState.value
        if (!current.isLoaded) return
        val allHidden = current.hiddenSections + current.sections.map { it.id }
        _uiState.update { it.copy(hiddenSections = allHidden) }
        saveState(current.sections, allHidden, current.pinnedSections)
    }

    fun resetAll() {
        if (!_uiState.value.isLoaded) return
        val defaultList = ALL_DEFAULT_UNIVERSAL_SECTIONS
        _uiState.value = UiState(
            sections = defaultList,
            hiddenSections = emptySet(),
            pinnedSections = emptySet(),
            isLoaded = true,
        )
        viewModelScope.launch {
            settingsPreferences.resetUniversalHomeSections()
        }
    }

    private fun saveState(sections: List<UniversalSectionItem>, hidden: Set<String>, pinned: Set<String>) {
        viewModelScope.launch {
            settingsPreferences.saveUniversalHomeSections(
                order = sections.map { it.id },
                hidden = hidden,
                pinned = pinned,
            )
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun HomeSectionsScreen(
    onBack: () -> Unit,
    viewModel: HomeSectionsViewModel = hiltViewModel(),
) {
    val localizationContext = androidx.compose.ui.platform.LocalContext.current

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val visibleCount = uiState.sections.count { it.id !in uiState.hiddenSections }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        GlassHeaderLayout(
            modifier = Modifier
                .fillMaxSize()
                .adaptiveContentWidth(maxWidth = 860.dp)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            header = { headerModifier, headerBackdrop ->
            ExpressiveHeader(
                modifier = headerModifier,
                backdrop = headerBackdrop,
                title = stringResource(R.string.settings_home_sections),
                subtitle = if (uiState.isLoaded) stringResource(
                    R.string.home_sections_visible,
                    visibleCount,
                    uiState.sections.size,
                ) else null,
                onBack = onBack,
                bottomContent = {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .padding(top = 2.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        TextButton(
                            onClick = { viewModel.showAll() },
                            enabled = uiState.isLoaded && visibleCount < uiState.sections.size,
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.home_sections_show_all))
                        }
                        TextButton(
                            onClick = { viewModel.hideAll() },
                            enabled = uiState.isLoaded && visibleCount > 0,
                        ) {
                            Icon(Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.home_sections_hide_all))
                        }
                    }
                },
            )
            },
        ) { headerInset ->
        Column(Modifier.fillMaxSize().padding(top = headerInset)) {

            if (!uiState.isLoaded) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ExpressiveLoadingIndicator()
                }
                return@Column
            }

            Spacer(Modifier.height(4.dp))

            val listState = rememberLazyListState()
            val haptics = LocalHapticFeedback.current
            var draggingIndex by remember { mutableIntStateOf(-1) }
            var dragOffsetY by remember { mutableFloatStateOf(0f) }

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = 32.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize().safeHorizontalContentPadding(),
            ) {
                itemsIndexed(uiState.sections, key = { _, item -> item.id }) { index, item ->
                    val isVisible = item.id !in uiState.hiddenSections
                    val isItemPinned = item.id in uiState.pinnedSections
                    val isDragging = draggingIndex == index

                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isItemPinned) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else if (isDragging) {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDragging) 10f else 1f)
                            .graphicsLayer {
                                translationY = if (isDragging) dragOffsetY else 0f
                            }
                            .animateItem(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Drag Handle (Queue Style Reorder Button)
                            Icon(
                                imageVector = Icons.Rounded.DragHandle,
                                contentDescription = localizationContext.getString(com.lastwave.app.R.string.settings_reorder),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isDragging) 1f else 0.7f),
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isDragging) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                        else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
                                    )
                                    .padding(6.dp)
                                    .pointerInput(item.id) {
                                        detectDragGestures(
                                            onDragStart = {
                                                draggingIndex = index
                                                dragOffsetY = 0f
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            },
                                            onDragEnd = {
                                                draggingIndex = -1
                                                dragOffsetY = 0f
                                                viewModel.commitOrder()
                                            },
                                            onDragCancel = {
                                                draggingIndex = -1
                                                dragOffsetY = 0f
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                val source = draggingIndex
                                                if (source < 0) return@detectDragGestures
                                                dragOffsetY += dragAmount.y
                                                val layoutInfo = listState.layoutInfo
                                                val draggedInfo = layoutInfo.visibleItemsInfo
                                                    .firstOrNull { it.index == source }
                                                    ?: return@detectDragGestures
                                                val draggedCenter = draggedInfo.offset + draggedInfo.size / 2 + dragOffsetY.toInt()
                                                val target = layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                                    info.index != source &&
                                                        info.index in uiState.sections.indices &&
                                                        draggedCenter in info.offset..(info.offset + info.size)
                                                }?.index
                                                if (target != null && target != source) {
                                                    viewModel.moveSectionLive(source, target)
                                                    val targetInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }
                                                    if (targetInfo != null) {
                                                        dragOffsetY += (draggedInfo.offset - targetInfo.offset).toFloat()
                                                    }
                                                    draggingIndex = target
                                                    haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                                }
                                            }
                                        )
                                    },
                            )

                            // Section Icon
                            Surface(
                                shape = CircleShape,
                                color = if (item.isYouTube) {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = null,
                                        tint = if (item.isYouTube) {
                                            MaterialTheme.colorScheme.onTertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        },
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }

                            Spacer(Modifier.width(10.dp))

                            // Title & Subtitle
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = item.titleRes?.let { stringResource(it) } ?: item.rawTitle.orEmpty(),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isItemPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (item.isYouTube) {
                                        Spacer(Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                                            modifier = Modifier.padding(vertical = 1.dp),
                                        ) {
                                            Text(
                                                text = "YT",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.tertiary,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = item.subtitleRes?.let { stringResource(it) } ?: item.rawSubtitle.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            // Pin Button
                            IconButton(
                                onClick = {
                                    viewModel.togglePin(item.id)
                                },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = if (isItemPinned) Icons.Rounded.PushPin else Icons.Rounded.PushPin,
                                    contentDescription = if (isItemPinned) localizationContext.getString(com.lastwave.app.R.string.pl_unpin) else localizationContext.getString(com.lastwave.app.R.string.pd_pin_top),
                                    tint = if (isItemPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }

                            Spacer(Modifier.width(4.dp))

                            // Visibility Switch
                            Switch(
                                checked = isVisible,
                                onCheckedChange = { checked ->
                                    viewModel.toggleVisibility(item.id, checked)
                                },
                            )
                        }
                    }
                }
            }
        }
        }
    }
}
