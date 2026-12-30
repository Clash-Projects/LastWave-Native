package com.lastwave.app.ui.settings

import com.lastwave.app.ui.common.elasticEdges
import com.lastwave.app.ui.skin.SkinCard
import com.lastwave.app.ui.skin.SkinCornerShape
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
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
import androidx.compose.material.icons.rounded.Apps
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
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.lastwave.app.ui.theme.ThemedSwitch as Switch
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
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
import com.lastwave.app.data.local.DEFAULT_HIDDEN_HOME_SECTIONS
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.ui.common.ExpressiveHeader
import com.lastwave.app.ui.common.GlassHeaderLayout
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.common.safeDrawingBottomPadding
import com.lastwave.app.ui.common.safeHorizontalContentPadding
import com.lastwave.app.ui.player.LocalMiniPlayerScrollClearance
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

/** The chip row in the Home header. It is not a feed section, so hiding or showing it never empties Home. */
const val HOME_CHIPS_SECTION = "home_chips"

val ALL_DEFAULT_UNIVERSAL_SECTIONS: List<UniversalSectionItem> = listOf(
    UniversalSectionItem(HOME_CHIPS_SECTION, titleRes = R.string.home_section_chips_title, subtitleRes = R.string.home_section_chips_sub, isYouTube = false, icon = Icons.Rounded.Category),
    UniversalSectionItem("infinite_radio", titleRes = R.string.home_section_infinite_radio_title, subtitleRes = R.string.home_section_infinite_radio_sub, isYouTube = false, icon = Icons.Rounded.Radio),
    UniversalSectionItem("quick_tiles", titleRes = R.string.home_section_quick_tiles_title, subtitleRes = R.string.home_section_quick_tiles_sub, isYouTube = false, icon = Icons.Rounded.Dashboard),
    UniversalSectionItem("quick_dial", titleRes = R.string.feed_quick_dial, subtitleRes = R.string.home_section_quick_dial_sub, isYouTube = false, icon = Icons.Rounded.Apps),
    UniversalSectionItem("taste_strip", titleRes = R.string.home_section_taste_strip_title, subtitleRes = R.string.home_section_taste_strip_sub, isYouTube = false, icon = Icons.Rounded.Sell),
    UniversalSectionItem("discover_new_music", titleRes = R.string.home_section_discover_title, subtitleRes = R.string.home_section_discover_sub, isYouTube = false, icon = Icons.Rounded.Explore),
    UniversalSectionItem("quick_picks", titleRes = R.string.home_section_quick_picks_title, subtitleRes = R.string.home_section_quick_picks_sub, isYouTube = false, icon = Icons.Rounded.Bolt),
    UniversalSectionItem("because_you_listen_to", titleRes = R.string.home_section_because_title, subtitleRes = R.string.home_section_because_sub, isYouTube = false, icon = Icons.Rounded.History),
    UniversalSectionItem("fresh_finds", titleRes = R.string.home_section_fresh_title, subtitleRes = R.string.home_section_fresh_sub, isYouTube = false, icon = Icons.Rounded.Whatshot),
    UniversalSectionItem("yt:Fresh finds, old favorites", rawTitle = "Fresh finds, old & favorites", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Whatshot),
    UniversalSectionItem("preview_queues", titleRes = R.string.home_section_preview_queues_title, subtitleRes = R.string.home_section_preview_queues_sub, isYouTube = false, icon = Icons.Rounded.QueueMusic),
    UniversalSectionItem("yt:Listen again", rawTitle = "Listen again", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Replay),
    UniversalSectionItem("jump_back_in", titleRes = R.string.home_section_jump_title, subtitleRes = R.string.home_section_jump_sub, isYouTube = false, icon = Icons.Rounded.Replay),
    UniversalSectionItem("yt:Forgotten favorites", rawTitle = "Forgotten favorites", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Favorite),
    UniversalSectionItem("yt:Listen together", rawTitle = "Listen together", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Group),
    UniversalSectionItem("yt:Mixes to explore", rawTitle = "Mixes to explore", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Shuffle),
    UniversalSectionItem("spotlight_hero", titleRes = R.string.home_section_spotlight_title, subtitleRes = R.string.home_section_spotlight_sub, isYouTube = false, icon = Icons.Rounded.Star),
    UniversalSectionItem("top_artists", titleRes = R.string.home_section_artists_title, subtitleRes = R.string.home_section_artists_sub, isYouTube = false, icon = Icons.Rounded.People),
    UniversalSectionItem("yt:Favourite to revisit", rawTitle = "Favourite to revisit", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Favorite),
    UniversalSectionItem("heavy_rotation", titleRes = R.string.home_section_heavy_title, subtitleRes = R.string.home_section_heavy_sub, isYouTube = false, icon = Icons.Rounded.Favorite),
    UniversalSectionItem("albums_in_rotation", titleRes = R.string.home_section_albums_title, subtitleRes = R.string.home_section_albums_sub, isYouTube = false, icon = Icons.Rounded.Album),
    UniversalSectionItem("yt:Album for you", rawTitle = "Album for you", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Album),
    UniversalSectionItem("new_releases", titleRes = R.string.home_section_releases_title, subtitleRes = R.string.home_section_releases_sub, isYouTube = false, icon = Icons.Rounded.NewReleases),
    UniversalSectionItem("yt:Cover and remixes", rawTitle = "Cover and remixes", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.GraphicEq),
    UniversalSectionItem("yt:Recaps", rawTitle = "Recaps", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.BarChart),
    UniversalSectionItem("yt:Albums for you", rawTitle = "Albums for you", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Album),
    UniversalSectionItem("trending_charts", titleRes = R.string.home_section_charts_title, subtitleRes = R.string.home_section_charts_sub, isYouTube = false, icon = Icons.Rounded.TrendingUp),
    UniversalSectionItem("yt:From the community", rawTitle = "From the community", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Group),
    UniversalSectionItem("yt:Heard in shorts", rawTitle = "Heard in shorts", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.SmartDisplay),
    UniversalSectionItem("yt:From your library", rawTitle = "From your library", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.LibraryMusic),
    UniversalSectionItem("mixed_for_you", titleRes = R.string.home_section_mixes_title, subtitleRes = R.string.home_section_mixes_sub, isYouTube = false, icon = Icons.Rounded.Shuffle),
    UniversalSectionItem("yt:Your daily discover", rawTitle = "Your daily discover", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.AutoAwesome),
    UniversalSectionItem("yt:Featured playlist for you", rawTitle = "Featured playlist for you", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.QueueMusic),
    UniversalSectionItem("yt:Live performances", rawTitle = "Live performances", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Headphones),
    UniversalSectionItem("podcast_shelf", rawTitle = "Podcasts", rawSubtitle = "Popular podcast shows", isYouTube = false, icon = Icons.Rounded.Mic),
    // Extra default YTM sections
    UniversalSectionItem("yt:Similar to", rawTitle = "Similar to", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Subscriptions),
    UniversalSectionItem("yt:Music video for you", rawTitle = "Music video for you", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.SmartDisplay),
    UniversalSectionItem("yt:Trending songs for you", rawTitle = "Trending songs for you", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.TrendingUp),
    UniversalSectionItem("yt:Recommended music videos", rawTitle = "Recommended music videos", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.SmartDisplay),
    UniversalSectionItem("yt:Energy boosters", rawTitle = "Energy boosters", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Bolt),
    UniversalSectionItem("yt:Feel good", rawTitle = "Feel good", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Favorite),
    UniversalSectionItem("yt:Workout", rawTitle = "Workout", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Whatshot),
    UniversalSectionItem("yt:Relax", rawTitle = "Relax", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Headphones),
    UniversalSectionItem("yt:Focus", rawTitle = "Focus", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.GraphicEq),
    UniversalSectionItem("yt:Commute", rawTitle = "Commute", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Radio),
    UniversalSectionItem("yt:Party", rawTitle = "Party", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.AutoAwesome),
    UniversalSectionItem("yt:Romance", rawTitle = "Romance", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Favorite),
    UniversalSectionItem("yt:Sleep", rawTitle = "Sleep", rawSubtitle = "YouTube Music Section", isYouTube = true, icon = Icons.Rounded.Headphones),
)

/**
 * True when every toggleable Home section is hidden ("Hide all"). The greeting
 * row is structural, so Home shows it only while at least one toggleable
 * section is enabled.
 */
fun areAllHomeSectionsHidden(hiddenIds: Set<String>): Boolean =
    ALL_DEFAULT_UNIVERSAL_SECTIONS.all { it.id == HOME_CHIPS_SECTION || it.id in hiddenIds }

/** Counts only sections that still exist: hidden titles saved by older versions are not in the list. */
fun visibleHomeSectionCount(hiddenIds: Set<String>): Int =
    ALL_DEFAULT_UNIVERSAL_SECTIONS.count { it.id !in hiddenIds }

/** Default-feed paging is skipped while every Home section is hidden; chip paging and music prefetch stay active. */
fun shouldRequestNextHomePage(
    nearListEnd: Boolean,
    prefetchMusic: Boolean,
    allSectionsHidden: Boolean,
    isChipActive: Boolean,
): Boolean = prefetchMusic || (nearListEnd && !(allSectionsHidden && !isChipActive))

@HiltViewModel
class HomeSectionsViewModel @Inject constructor(
    private val settingsPreferences: SettingsPreferences,
) : ViewModel() {
    data class UiState(
        val sections: List<UniversalSectionItem> = ALL_DEFAULT_UNIVERSAL_SECTIONS,
        val hiddenSections: Set<String> = DEFAULT_HIDDEN_HOME_SECTIONS,
        val pinnedSections: Set<String> = emptySet(),
        val showUnlistedShelves: Boolean = false,
        val compactQuickAccess: Boolean = false,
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
                    .filter { it != "hero_greeting" }
                    .mapNotNull { itemMap[it] }
                    .toMutableList()
                // Older saved layouts have no position for Quick Dial.
                if ("quick_dial" !in storedOrder && "quick_tiles" in storedOrder) {
                    list.add(list.indexOfFirst { it.id == "quick_tiles" }, itemMap.getValue("quick_dial"))
                }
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
                showUnlistedShelves = settings.showUnlistedHomeShelves,
                compactQuickAccess = settings.compactQuickAccess,
                isLoaded = true,
            )
        }
    }

    // Settings writes outlive the screen: leaving while a save is pending must not cancel it.
    fun setShowUnlistedShelves(enabled: Boolean) {
        if (!_uiState.value.isLoaded) return
        _uiState.update { it.copy(showUnlistedShelves = enabled) }
        viewModelScope.launch {
            withContext(NonCancellable) { settingsPreferences.setShowUnlistedHomeShelves(enabled) }
        }
    }

    fun setCompactQuickAccess(enabled: Boolean) {
        if (!_uiState.value.isLoaded) return
        _uiState.update { it.copy(compactQuickAccess = enabled) }
        viewModelScope.launch {
            withContext(NonCancellable) { settingsPreferences.setCompactQuickAccess(enabled) }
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
            hiddenSections = DEFAULT_HIDDEN_HOME_SECTIONS,
            pinnedSections = emptySet(),
            showUnlistedShelves = false,
            compactQuickAccess = false,
            isLoaded = true,
        )
        viewModelScope.launch {
            withContext(NonCancellable) { settingsPreferences.resetUniversalHomeSections() }
        }
    }

    private fun saveState(sections: List<UniversalSectionItem>, hidden: Set<String>, pinned: Set<String>) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                settingsPreferences.saveUniversalHomeSections(
                    order = sections.map { it.id },
                    hidden = hidden,
                    pinned = pinned,
                )
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun HomeSectionsScreen(
    onBack: () -> Unit,
    viewModel: HomeSectionsViewModel = hiltViewModel(),
) {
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

            val listState = rememberLazyListState()
            val haptics = LocalHapticFeedback.current
            var draggingIndex by remember { mutableIntStateOf(-1) }
            var dragOffsetY by remember { mutableFloatStateOf(0f) }

            // The options card is the first LazyColumn item; section rows start after it.
            val sectionItemIndexOffset = 1

            LazyColumn(
                overscrollEffect = null,
                state = listState,
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = 32.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize().safeHorizontalContentPadding().elasticEdges(),
            ) {
                item(key = "home_section_options") {
                    HomeSectionOptionsCard(
                        showUnlistedShelves = uiState.showUnlistedShelves,
                        compactQuickAccess = uiState.compactQuickAccess,
                        onShowUnlistedShelvesChange = viewModel::setShowUnlistedShelves,
                        onCompactQuickAccessChange = viewModel::setCompactQuickAccess,
                    )
                }
                itemsIndexed(uiState.sections, key = { _, item -> item.id }) { index, item ->
                    val isVisible = item.id !in uiState.hiddenSections
                    val isItemPinned = item.id in uiState.pinnedSections
                    val isDragging = draggingIndex == index

                    SkinCard(
                        shape = SkinCornerShape(20.dp),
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
                                contentDescription = "Reorder",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isDragging) 1f else 0.7f),
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .size(36.dp)
                                    .clip(SkinCornerShape(12.dp))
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
                                                val sourceItemIndex = source + sectionItemIndexOffset
                                                val draggedInfo = layoutInfo.visibleItemsInfo
                                                    .firstOrNull { it.index == sourceItemIndex }
                                                    ?: return@detectDragGestures
                                                val draggedCenter = draggedInfo.offset + draggedInfo.size / 2 + dragOffsetY.toInt()
                                                val target = layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                                    val sectionIndex = info.index - sectionItemIndexOffset
                                                    sectionIndex != source &&
                                                        sectionIndex in uiState.sections.indices &&
                                                        draggedCenter in info.offset..(info.offset + info.size)
                                                }?.let { it.index - sectionItemIndexOffset }
                                                if (target != null && target != source) {
                                                    viewModel.moveSectionLive(source, target)
                                                    val targetInfo = layoutInfo.visibleItemsInfo.firstOrNull {
                                                        it.index == target + sectionItemIndexOffset
                                                    }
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
                                            shape = SkinCornerShape(6.dp),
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
                                    contentDescription = if (isItemPinned) "Unpin" else "Pin to top",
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

@Composable
private fun HomeSectionOptionsCard(
    showUnlistedShelves: Boolean,
    compactQuickAccess: Boolean,
    onShowUnlistedShelvesChange: (Boolean) -> Unit,
    onCompactQuickAccessChange: (Boolean) -> Unit,
) {
    SkinCard(
        shape = SkinCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Column(Modifier.padding(vertical = 4.dp)) {
            HomeSectionSwitchRow(
                title = stringResource(R.string.home_sections_show_unlisted_title),
                subtitle = stringResource(R.string.home_sections_show_unlisted_sub),
                checked = showUnlistedShelves,
                onCheckedChange = onShowUnlistedShelvesChange,
            )
            HomeSectionSwitchRow(
                title = stringResource(R.string.home_sections_compact_quick_access_title),
                subtitle = stringResource(R.string.home_sections_compact_quick_access_sub),
                checked = compactQuickAccess,
                onCheckedChange = onCompactQuickAccessChange,
            )
        }
    }
}

@Composable
private fun HomeSectionSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}
