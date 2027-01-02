package com.lastwave.app.ui.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.search.SearchHistoryRepository
import com.lastwave.app.data.search.SearchPage
import com.lastwave.app.data.search.SearchRepository
import com.lastwave.app.data.search.SearchResultItem
import com.lastwave.app.data.search.SearchTab
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class VideoSearchPaginationTest {
    @Test
    fun retryKeepsExistingResultsAndStopsAtRepeatedToken() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = mockk<SearchRepository>()
        val history = mockk<SearchHistoryRepository>(relaxed = true)
        every { history.history } returns MutableStateFlow(emptyList<String>())
        val first = SearchResultItem(name = "Mix", videoId = "a", isVideo = true)
        val second = first.copy(videoId = "b")
        coEvery { repository.searchPage(SearchTab.VIDEOS, "mix", null) } returns SearchPage(listOf(first), "more")
        coEvery { repository.searchPage(SearchTab.VIDEOS, "mix", "more") } throws java.io.IOException()
        val vm = SearchViewModel(SavedStateHandle(), repository, history, mockk(relaxed = true))
        try {
            vm.setTab(SearchTab.VIDEOS)
            vm.executeSearch("mix")
            runCurrent()
            vm.loadMore()
            runCurrent()
            assertThat(vm.uiState.value.results).containsExactly(first)
            assertThat(vm.uiState.value.loadMoreFailed).isTrue()
            coEvery { repository.searchPage(SearchTab.VIDEOS, "mix", "more") } returns SearchPage(listOf(first, second), "more")
            vm.loadMore()
            runCurrent()
            assertThat(vm.uiState.value.results).containsExactly(first, second).inOrder()
            assertThat(vm.uiState.value.loadMoreFailed).isFalse()
            assertThat(vm.uiState.value.continuation).isNull()
        } finally {
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }
}
