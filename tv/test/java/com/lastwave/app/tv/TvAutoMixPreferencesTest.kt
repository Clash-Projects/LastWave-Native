package com.lastwave.app.tv

import android.app.Application
import com.lastwave.app.data.download.DownloadProgress
import com.lastwave.app.data.download.TrackDownloadManager
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.playlist.TrackLikeController
import com.lastwave.app.playback.automix.api.AutoMixPreferences
import com.lastwave.app.playback.automix.api.AutoMixSettings
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, application = Application::class)
class TvAutoMixPreferencesTest {
    private val autoMix = mockk<AutoMixPreferences>(relaxed = true)
    private val settings = mockk<SettingsPreferences>(relaxed = true)
    private val downloads = mockk<TrackDownloadManager>(relaxed = true)
    private val likes = mockk<TrackLikeController>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        every { autoMix.settings } returns MutableStateFlow(AutoMixSettings())
        every { downloads.downloads } returns MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
        every { likes.likedTrackKeys } returns MutableStateFlow(emptySet())
    }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    @Test
    fun `enabling Automix disables crossfade in the native order`() = runTest {
        TvPlayerViewModel(autoMix, settings, downloads, likes, backgroundScope).setAutoMix(true)
        runCurrent()
        coVerifyOrder {
            autoMix.setAutoMixEnabled(true)
            settings.setCrossfadeEnabled(false)
        }
    }

    @Test
    fun `enabling crossfade disables Automix in the native order`() = runTest {
        TvPlayerViewModel(autoMix, settings, downloads, likes, backgroundScope).setCrossfade(true)
        runCurrent()
        coVerifyOrder {
            settings.setCrossfadeEnabled(true)
            autoMix.setAutoMixEnabled(false)
        }
    }

    @Test
    fun `disabling either transition leaves the other preference alone`() = runTest {
        val model = TvPlayerViewModel(autoMix, settings, downloads, likes, backgroundScope)
        model.setAutoMix(false)
        model.setCrossfade(false)
        runCurrent()
        coVerify(exactly = 1) { autoMix.setAutoMixEnabled(false) }
        coVerify(exactly = 1) { settings.setCrossfadeEnabled(false) }
        coVerify(exactly = 0) { autoMix.setAutoMixEnabled(true) }
        coVerify(exactly = 0) { settings.setCrossfadeEnabled(true) }
    }

    @Test
    fun `transition durations retain the native bounds`() = runTest {
        val model = TvPlayerViewModel(autoMix, settings, downloads, likes, backgroundScope)
        model.setDuration(Int.MIN_VALUE)
        model.setDuration(Int.MAX_VALUE)
        model.setCrossfadeSeconds(Int.MIN_VALUE)
        model.setCrossfadeSeconds(Int.MAX_VALUE)
        runCurrent()
        coVerify(exactly = 1) { autoMix.setTargetDurationSeconds(12) }
        coVerify(exactly = 1) { autoMix.setTargetDurationSeconds(30) }
        coVerify(exactly = 1) { settings.setCrossfadeSeconds(1) }
        coVerify(exactly = 1) { settings.setCrossfadeSeconds(12) }
    }
}
