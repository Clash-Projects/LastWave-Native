package com.lastwave.app.ui.settings

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.height
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.feed.FeedData
import com.lastwave.app.data.feed.FeedQuickTile
import com.lastwave.app.data.local.HomeSection
import com.lastwave.app.data.music.HomeChip
import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.sdui.SduiRepository
import com.lastwave.app.playback.ListPlaybackState
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlaybackChromeState
import com.lastwave.app.ui.common.ArtworkViewModel
import com.lastwave.app.ui.feed.FeedScreen
import com.lastwave.app.ui.feed.FeedUiState
import com.lastwave.app.ui.feed.FeedViewModel
import com.lastwave.app.ui.home.ProfileImageViewModel
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.sdui.SduiViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeSectionVisibilityTest {
    @get:Rule val compose = createComposeRule()
    private val allIds = ALL_DEFAULT_UNIVERSAL_SECTIONS.map { it.id }
    private val owner = object : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
    }

    @After
    fun tearDown() {
        owner.viewModelStore.clear()
    }

    @Test
    fun radioAndUnlistedShelvesHaveHomeSectionsToggles() {
        assertThat(ALL_DEFAULT_UNIVERSAL_SECTIONS.map { it.id })
            .containsAtLeast(HomeSection.INFINITE_RADIO.id, "other_shelves")
    }

    @Test
    fun quickAccessOnlyDoesNotRenderAnUnconfiguredShelf() {
        val track = YouTubeMusicTrack("test-track", "Test song", "Test artist")
        showHome(FeedData(nativeShelves = listOf(
            HomeShelf("Pop", items = listOf(HomeShelfItem.Track(track))),
            shelf("Vos favoris"),
        )))

        compose.onNodeWithText("Pop").assertDoesNotExist()
        compose.onNodeWithText("Vos favoris").assertDoesNotExist()
    }

    @Test
    fun quickAccessOnlyDoesNotRenderInfiniteRadio() {
        showHome(FeedData(quickPicks = listOf(
            YouTubeMusicTrack("test-track", "Test song", "Test artist"),
        )))

        compose.onNodeWithText("Infinite Radio").assertDoesNotExist()
    }

    @Test
    fun anOlderCustomizedLayoutKeepsRadioEnabled() {
        showHome(FeedData(quickPicks = listOf(
            YouTubeMusicTrack("test-track", "Test song", "Test artist"),
        )), legacyLayout = true)

        compose.onNodeWithText("Infinite Radio").assertExists()
    }

    @Test
    fun anOlderCustomizedLayoutKeepsUnlistedLocalizedInitialShelves() {
        showHome(FeedData(nativeShelves = listOf(shelf("Vos favoris"))), legacyLayout = true)

        compose.onNodeWithText("Vos favoris").assertExists()
    }

    @Test
    fun anOlderCustomizedLayoutKeepsUnlistedLocalizedPagedShelves() {
        showHome(FeedData(nativeShelves = listOf(shelf("Sleep"))),
            pagedShelves = listOf(shelf("Nuevos descubrimientos")), legacyLayout = true)

        compose.onNodeWithText("Nuevos descubrimientos").assertExists()
    }

    @Test
    fun quickAccessOnlyDoesNotRenderAPagedFallbackShelf() {
        showHome(
            FeedData(nativeShelves = listOf(shelf("Sleep"))),
            pagedShelves = listOf(shelf("Pop"), shelf("Nuevos descubrimientos")),
        )

        compose.onNodeWithText("Pop").assertDoesNotExist()
        compose.onNodeWithText("Nuevos descubrimientos").assertDoesNotExist()
    }

    @Test
    fun otherShelvesCanRenderWhenOnlyTheirToggleIsEnabled() {
        showHome(FeedData(nativeShelves = listOf(shelf("Pop"))),
            visibleIds = setOf("other_shelves"))

        compose.onNodeWithText("Pop").assertExists()
        compose.onNodeWithText("All home sections are hidden").assertDoesNotExist()
    }

    @Test
    fun otherShelvesDoNotRestoreAnIndividuallyHiddenLocalizedTitle() {
        showHome(FeedData(nativeShelves = listOf(shelf("Vos favoris"))),
            legacyLayout = true, hiddenTitles = setOf("Vos favoris"))

        compose.onNodeWithText("Vos favoris").assertDoesNotExist()
    }

    @Test
    fun anEnabledKnownShelfStillRenders() {
        showHome(FeedData(nativeShelves = listOf(shelf("Similar to Test artist"))),
            visibleIds = setOf("yt:Similar to", "because_you_listen_to"))

        compose.onNodeWithText("Similar to Test artist").assertExists()
    }

    @Test
    fun hideAllKeepsTheEmptyState() {
        showHome(FeedData(nativeShelves = listOf(shelf("Pop"))), visibleIds = emptySet())

        compose.onNodeWithText("All home sections are hidden").assertExists()
        compose.onNodeWithText("Pop").assertDoesNotExist()
    }

    @Test
    fun radioCanRenderWhenOnlyItIsEnabled() {
        showHome(FeedData(quickPicks = listOf(
            YouTubeMusicTrack("test-track", "Test song", "Test artist"),
        )), visibleIds = setOf("infinite_radio"))

        compose.onNodeWithText("Infinite Radio").assertExists()
    }

    @Test
    fun quickAccessCardsStayContentSizedInsideTheHomeFeed() {
        val liked = FeedQuickTile(title = "Liked Songs", subtitle = "Saved songs", isLiked = true)
        showHome(FeedData(quickTiles = listOf(liked)))

        val height = compose.onNode(hasText(liked.title) and hasClickAction())
            .getUnclippedBoundsInRoot().height
        println("Home feed Quick access card: ${height.value} dp")
        assertThat(height.value).isAtLeast(48f)
        assertThat(height.value).isAtMost(200f)
    }

    @Test
    fun hiddenQuickAccessDoesNotRenderItsCards() {
        val liked = FeedQuickTile(title = "Liked Songs", subtitle = "Saved songs", isLiked = true)
        showHome(FeedData(
            quickTiles = listOf(liked),
            quickPicks = listOf(YouTubeMusicTrack("test-track", "Test song", "Test artist")),
        ), visibleIds = setOf("infinite_radio"))

        compose.onNodeWithText(liked.title).assertDoesNotExist()
    }

    @Test
    fun anActiveChipKeepsItsOwnShelvesWhenHomeSectionsAreHidden() {
        showHome(FeedData(), visibleIds = emptySet(), chip = HomeChip(title = "Relax"),
            chipShelves = listOf(shelf("Pop")))

        compose.onNodeWithText("Pop").assertExists()
    }

    private fun shelf(title: String) = HomeShelf(title, items = listOf(
        HomeShelfItem.Track(YouTubeMusicTrack("test-track", "Test song", "Test artist")),
    ))

    private fun showHome(
        feed: FeedData,
        visibleIds: Set<String> = setOf("quick_tiles"),
        pagedShelves: List<HomeShelf> = emptyList(),
        chip: HomeChip? = null,
        chipShelves: List<HomeShelf> = emptyList(),
        legacyLayout: Boolean = false,
        hiddenTitles: Set<String> = emptySet(),
    ) {
        val layoutIds = if (legacyLayout) allIds - "infinite_radio" - "other_shelves" else allIds
        val viewModel = mockk<FeedViewModel>(relaxed = true)
        every { viewModel.uiState } returns MutableStateFlow(FeedUiState(
            isLoading = false, feedData = feed, pagedShelves = pagedShelves,
            selectedChip = chip, chipShelves = chipShelves,
        ))
        every { viewModel.hiddenHomeSections } returns MutableStateFlow(
            layoutIds.filterNot { it.startsWith("yt:") || it in visibleIds }.toSet(),
        )
        every { viewModel.ytMusicHiddenSections } returns MutableStateFlow(
            layoutIds.filter { it.startsWith("yt:") && it !in visibleIds }
                .map { it.removePrefix("yt:") }.toSet() + hiddenTitles,
        )
        every { viewModel.ytMusicSectionsOrder } returns MutableStateFlow(emptyList())
        every { viewModel.homeSectionsOrder } returns MutableStateFlow(layoutIds)
        every { viewModel.pinnedHomeSections } returns MutableStateFlow(emptySet())
        every { viewModel.discoveryTracks } returns MutableStateFlow(emptyList())
        every { viewModel.podcastsEnabled } returns MutableStateFlow(true)
        every { viewModel.topGenres } returns MutableStateFlow(emptyList())
        every { viewModel.previewQueues } returns MutableStateFlow(emptyList())
        val player = mockk<MusicPlayer>(relaxed = true)
        every { player.listPlaybackState } returns MutableStateFlow(ListPlaybackState())
        every { player.state } returns MutableStateFlow(MusicPlayerState())
        every { player.chromeState } returns MutableStateFlow(PlaybackChromeState())
        val campaigns = mockk<SduiRepository>(relaxed = true)
        every { campaigns.homePreviews } returns Channel(Channel.CONFLATED)
        every { campaigns.shown(any(), any()) } returns flowOf(emptyList())
        every { campaigns.shownNow(any(), any()) } returns emptyList()
        val sdui = SduiViewModel(campaigns, mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true), mockk(relaxed = true))
        coEvery { sdui.guard.arm(any()) } returns emptyList()
        val profile = mockk<ProfileImageViewModel>(relaxed = true)
        every { profile.image } returns MutableStateFlow(null)
        val artwork = mockk<ArtworkViewModel>(relaxed = true)
        every { artwork.resolved } returns MutableStateFlow(emptyMap())
        every { artwork.isCellular } returns MutableStateFlow(false)
        val models = mapOf(
            SduiViewModel::class.java to sdui,
            ProfileImageViewModel::class.java to profile,
            ArtworkViewModel::class.java to artwork,
        )
        val provider = ViewModelProvider(owner, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = models.getValue(modelClass) as T
        })
        models.keys.forEach { provider[it] }

        compose.setContent {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner, LocalMusicPlayer provides player) {
                MaterialTheme {
                    FeedScreen(
                        onOpenSettings = {}, onOpenSearch = {}, onOpenDiscover = {},
                        onOpenFeedPlaylist = {}, viewModel = viewModel,
                        artistAlbumNavigator = mockk(relaxed = true),
                    )
                }
            }
        }
    }
}
