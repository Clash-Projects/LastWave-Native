package com.lastwave.app.ui.player

import com.lastwave.app.ui.theme.LocalRenderingPolicy
import com.lastwave.app.ui.theme.RenderingPolicy
import com.lastwave.app.ui.theme.liquidGlassSource
import com.lastwave.app.ui.theme.rememberBackdrop
import com.lastwave.app.ui.theme.LocalLiquidGlassBackdrop
import com.lastwave.app.playback.PlaybackChromeState
import com.lastwave.app.ui.shell.MainTab
import com.lastwave.app.ui.shell.LiquidBottomTabsBar
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import com.lastwave.app.ui.playlist.PlaylistScreen
import com.lastwave.app.data.music.YouTubeMusicTrack
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.lastwave.app.ui.search.SearchScreen
import com.lastwave.app.ui.search.SearchViewModel
import com.lastwave.app.data.search.SearchTab
import androidx.compose.ui.test.performScrollTo
import com.lastwave.app.ui.settings.SettingsScreen
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import com.lastwave.app.ui.theme.RadioSurfaces
import com.lastwave.app.ui.settings.HapticFeedbackSetting
import com.lastwave.app.ui.settings.SettingsViewModel
import com.lastwave.app.ui.feed.InfiniteRadioHero
import com.lastwave.app.ui.feed.HomeContainerSection
import com.lastwave.app.data.lyrics.LyricLine
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.click
import com.lastwave.app.ui.home.StatisticsScreen
import com.lastwave.app.ui.home.HomeUiState
import com.lastwave.app.ui.home.visibleRows
import com.lastwave.app.data.repository.HomeStats
import com.lastwave.app.ui.home.ArtistAlbumNavBridgeHome
import com.lastwave.app.ui.settings.SettingsTransferGroup
import com.lastwave.app.ui.settings.SettingsToggleCard
import com.lastwave.app.ui.theme.LastWaveTheme
import com.lastwave.app.ui.theme.Md3SchemeBuilder
import com.lastwave.app.ui.theme.LiquidSlider
import com.lastwave.app.ui.theme.ThemedSwitch
import com.lastwave.app.data.repository.ThemeUiState
import com.lastwave.app.data.local.AccentMode
import com.lastwave.app.data.local.ThemeMode
import com.lastwave.app.SettingsFileActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.Alignment
import android.view.KeyEvent
import androidx.activity.BackEventCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import com.lastwave.app.data.repository.HomeTrack
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.local.LyricsProvider
import com.lastwave.app.data.local.SeekbarStyle
import com.lastwave.app.data.local.NowPlayingBackgroundStyle
import com.lastwave.app.ui.settings.LyricsProviderDialog
import com.lastwave.app.ui.settings.SeekbarStyleDialog
import android.content.Context
import org.junit.BeforeClass
import org.junit.AfterClass
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.lastwave.app.MainShellActivity
import com.lastwave.app.R
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.theme.LocalIosTheme
import com.lastwave.app.ui.theme.LocalIsDarkTheme
import com.lastwave.app.ui.theme.LocalLiquidGlass
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Color
import com.lastwave.app.ui.common.LocalPredictiveBackBlur
import kotlin.math.abs
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Focused screenshot test for the two-row FullPlayer Queue header + unified predictive back + Stats list container. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 33)
class QueueHeaderScreenshotTest {
    companion object {
        // A fresh emulator opens the system battery dialog over the first activity.
        // Skip only this one-time prompt for the fixture, restoring its prior state.
        private val prefs get() = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("battery_optimization", Context.MODE_PRIVATE)
        private var previouslyAsked: Boolean? = null

        @JvmStatic @BeforeClass fun prepareFixture() {
            previouslyAsked = if (prefs.contains("asked")) prefs.getBoolean("asked", false) else null
            prefs.edit().putBoolean("asked", true).commit()
        }

        @JvmStatic @AfterClass fun restoreFixture() {
            val previous = previouslyAsked
            if (previous == null) prefs.edit().remove("asked").commit()
            else prefs.edit().putBoolean("asked", previous).commit()
        }
    }

    @get:Rule val compose = createAndroidComposeRule<MainShellActivity>()

    @Test fun captureBothThemes() {
        awaitLaunchHandoff()
        capture(ios = false, glass = false, style = NowPlayingBackgroundStyle.SOLID, name = "queue_header_material_dark.png")
        capture(ios = true, glass = true, style = NowPlayingBackgroundStyle.SOLID, name = "queue_header_ios_dark.png")
        capture(ios = true, glass = true, style = NowPlayingBackgroundStyle.FLUID, name = "queue_header_ios_fluid_dark.png")
    }

    private fun capture(ios: Boolean, glass: Boolean, style: NowPlayingBackgroundStyle, name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = context.getExternalFilesDir("queue-screenshots")!!.apply { mkdirs() }
        val cover = File(context.cacheDir, "queue-fixture-cover.png").also { file ->
            val bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint().apply {
                shader = LinearGradient(0f, 0f, 256f, 256f, 0xFF6A4A3A.toInt(), 0xFF202A38.toInt(), Shader.TileMode.CLAMP)
            }
            canvas.drawRect(0f, 0f, 256f, 256f, paint)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        // The regression occurred when a middle row was aligned to the top of the viewport.
        val tracks = List(15) { PlayableTrack("Earlier $it", "Artist") } + listOf(
            PlayableTrack("popipo00", "Akiba"),
            PlayableTrack("Black Opium", "Damn Whøre"),
            PlayableTrack("Fire in Your Eyes", "Didiace"),
            PlayableTrack("#Healingheart", "latex fruit"),
            PlayableTrack("Rise Up", "Mellowdy"),
            PlayableTrack("8888EACH DIVINITY", "Yabujin", isExplicit = true),
            PlayableTrack("Higher Intelligence", "Derek Carr"),
            PlayableTrack("every waking moment", "Dazegxd & Dirty Bird"),
            PlayableTrack("Asleep", "Open Ocean"),
        ) + List(12) { PlayableTrack("Later $it", "Artist") }
        val progress = MutableStateFlow(PlaybackProgressState(durationMs = 210_000L))
        val currentTab = mutableStateOf(FullPlayerTab.QUEUE)
        val sleeve = mutableStateOf(false)
        val short = mutableStateOf(false)
        val reference = mutableStateOf(false)
        val preview = mutableStateOf(true)
        val seekStyle = mutableStateOf(SeekbarStyle.DEFAULT)
        compose.runOnUiThread {
            compose.activity.setContent {
                val playerViewModel: PlayerViewModel = hiltViewModel()
                MaterialTheme(colorScheme = darkColorScheme()) {
                    CompositionLocalProvider(
                        LocalDensity provides if (reference.value) Density(2.1f) else LocalDensity.current,
                        LocalIosTheme provides ios,
                        LocalIsDarkTheme provides true,
                        LocalLiquidGlass provides glass,
                        LocalPredictiveBackBlur provides true,
                        LocalMusicPlayer provides compose.activity.musicPlayer.get(),
                        LocalPlayerViewModel provides playerViewModel,
                        LocalAddToPlaylist provides {},
                    ) {
                        val current = tracks[15].copy(artworkUrl = "file://${cover.absolutePath}")
                        Box(when {
                            reference.value -> Modifier.size(409.dp, 910.dp)
                            short.value -> Modifier.heightIn(max = 580.dp)
                            else -> Modifier.fillMaxSize()
                        }.testTag("player_window")) {
                        FullPlayer(
                            canvasFullBleedEnabled = !sleeve.value,
                            nowPlayingMiniLyricsEnabled = sleeve.value && preview.value,
                            seekbarStyle = seekStyle.value,
                            state = MusicPlayerState(
                                current = current,
                                isPlaying = sleeve.value,
                                queue = tracks,
                                currentIndex = 15,
                                sourceLabel = "Shuffle library",
                                isEndlessQueue = true,
                                durationMs = 210_000L,
                            ),
                            progressState = progress,
                            player = compose.activity.musicPlayer.get(),
                            lyricsState = if (sleeve.value && preview.value) LyricsUiState.Success(
                                lines = listOf(LyricLine(0, 6000, "Preview"), LyricLine(6000, 4000, "Next line")),
                                isSynced = true, trackKey = lyricsTrackKey(current),
                            ) else LyricsUiState.Empty,
                            nowPlayingBackgroundStyle = style,
                            currentTab = currentTab.value,
                            onTabChange = { currentTab.value = it },
                            onRetryLyrics = {},
                            onCollapse = {},
                        )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        // Save the frame even if a following geometry/semantics assertion fails.
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(output, name).outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
        compose.onAllNodesWithText("Up next").assertCountEquals(1)
        compose.onNodeWithContentDescription(context.getString(R.string.player_back_to_player)).assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.queue_save_title)).assertIsDisplayed()
        val title = compose.onNodeWithText(context.getString(R.string.player_playing_queue)).assertIsDisplayed()
        val source = compose.onNodeWithText("Shuffle library").assertIsDisplayed()
        val next = compose.onNodeWithText("Up next").assertIsDisplayed()
        val restTitleLeft = title.fetchSemanticsNode().boundsInRoot.left
        val restNextLeft = next.fetchSemanticsNode().boundsInRoot.left
        check(title.fetchSemanticsNode().boundsInRoot.bottom <= source.fetchSemanticsNode().boundsInRoot.top)
        check(source.fetchSemanticsNode().boundsInRoot.bottom < next.fetchSemanticsNode().boundsInRoot.top)
        compose.onNodeWithContentDescription(context.getString(R.string.pd_song_options_cd)).assertIsDisplayed()
        compose.onNodeWithText("16 playing").assertIsDisplayed()
        compose.onNodeWithText("Unlimited").assertIsDisplayed()
        compose.onNodeWithText("popipo00", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Earlier 14", substring = true).assertDoesNotExist()

        val dispatcher = compose.activity.onBackPressedDispatcher
        compose.runOnIdle { dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, BackEventCompat.EDGE_LEFT)) }
        compose.runOnIdle { dispatcher.dispatchOnBackProgressed(BackEventCompat(250f, 400f, 0.4f, BackEventCompat.EDGE_LEFT)) }
        saveFrame("predictive_$name")
        val midTitleLeft = compose.onNodeWithText(context.getString(R.string.player_playing_queue))
            .fetchSemanticsNode().boundsInRoot.left
        val midNextLeft = compose.onNodeWithText("Up next").fetchSemanticsNode().boundsInRoot.left
        val titleShift = midTitleLeft - restTitleLeft
        val nextShift = midNextLeft - restNextLeft
        check(titleShift > 100f) { "Expected header to slide right for $name, got $titleShift" }
        check(abs(titleShift - nextShift) <= 2f) {
            "Expected header and Up next to slide together for $name: header=$titleShift next=$nextShift"
        }

        compose.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        compose.waitForIdle()
        val cancelTitleLeft = compose.onNodeWithText(context.getString(R.string.player_playing_queue))
            .fetchSemanticsNode().boundsInRoot.left
        val cancelNextLeft = compose.onNodeWithText("Up next").fetchSemanticsNode().boundsInRoot.left
        check(abs(cancelTitleLeft - restTitleLeft) <= 2f && abs(cancelNextLeft - restNextLeft) <= 2f) {
            "Expected Queue to settle back at rest for $name: header=$cancelTitleLeft next=$cancelNextLeft"
        }
        saveFrame("cancelled_$name")

        compose.runOnIdle { dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, BackEventCompat.EDGE_LEFT)) }
        compose.runOnIdle { dispatcher.dispatchOnBackProgressed(BackEventCompat(300f, 400f, 0.5f, BackEventCompat.EDGE_LEFT)) }
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.waitUntil(5000) { currentTab.value == FullPlayerTab.NOW_PLAYING }
        compose.waitForIdle()
        compose.onNodeWithText(context.getString(R.string.player_playing_queue)).assertDoesNotExist()
        saveFrame("completed_$name")
        if (style == NowPlayingBackgroundStyle.SOLID) {
            compose.runOnIdle { seekStyle.value = SeekbarStyle.MATERIAL_EXPRESSIVE }
            saveFrame("full_expressive_$name")
            if (ios) {
                check(compose.onNodeWithTag("seek_rail").fetchSemanticsNode().boundsInRoot.bottom <
                    compose.onNodeWithTag("seek_badge").fetchSemanticsNode().boundsInRoot.top)
            }
            compose.runOnIdle { sleeve.value = true }
            saveFrame("sleeve_$name")
            val title = compose.onNodeWithText("popipo00", substring = true).assertIsDisplayed()
            val best = compose.onNodeWithText(context.getString(R.string.player_best_part)).assertIsDisplayed()
            val art = compose.onNodeWithTag("player_sleeve").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            check(art.bottom < best.fetchSemanticsNode().boundsInRoot.top) { "Art $art / Best ${best.fetchSemanticsNode().boundsInRoot}" }
            check(best.fetchSemanticsNode().boundsInRoot.bottom < title.fetchSemanticsNode().boundsInRoot.top)
            fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            fun geometry() = listOf("player_sleeve", "player_transport", "player_utilities").map(::bounds)
            for (tall in listOf(true, false)) {
                compose.runOnIdle {
                    short.value = !tall
                    reference.value = tall
                    progress.value = progress.value.copy(positionMs = 0)
                    preview.value = true
                    seekStyle.value = SeekbarStyle.MATERIAL_EXPRESSIVE
                }
                val prefix = if (tall) "reference" else "short"
                saveFrame("${prefix}_$name", tag = "player_window")
                val initial = geometry()
                val window = bounds("player_window")
                val coverBounds = initial.first()
                val width = coverBounds.width / window.width
                val y = (coverBounds.top - window.top) / window.height
                android.util.Log.i("PlayerGeometry", "SLEEVE $name $prefix $window $initial width=$width y=$y")
                if (tall) {
                    check(abs(width - 816f/920f) < 0.015f && abs(y - 259f/2048f) < 0.005f) {
                        "Reference sleeve geometry $window $initial width=$width y=$y"
                    }
                }
                check(coverBounds.bottom < best.fetchSemanticsNode().boundsInRoot.top)
                check(best.fetchSemanticsNode().boundsInRoot.bottom < title.fetchSemanticsNode().boundsInRoot.top)
                val titleTop = title.fetchSemanticsNode().boundsInRoot.top
                for (choice in SeekbarStyle.entries) {
                    compose.runOnIdle { seekStyle.value = choice }
                    check(geometry() == initial) { "Geometry changed for $choice $prefix $initial ${geometry()}" }
                    check(bounds("seek_rail").bottom < bounds("seek_badge").top)
                }
                compose.runOnIdle {
                    seekStyle.value = SeekbarStyle.MATERIAL_EXPRESSIVE
                    progress.value = progress.value.copy(positionMs = 204_000)
                }
                best.assertDoesNotExist()
                check(geometry() == initial)
                check(title.fetchSemanticsNode().boundsInRoot.top < titleTop)
                compose.runOnIdle { preview.value = false }
                best.assertDoesNotExist()
                val newTop = title.fetchSemanticsNode().boundsInRoot.top
                check(newTop in coverBounds.bottom..(titleTop - 1f))
                check(bounds("seek_badge").bottom < initial[1].top)
                check(geometry() == initial)
                saveFrame("${prefix}_no_caption_$name", tag = "player_window")
            }
            title.assertIsDisplayed()
        }
    }

    // The launcher can hold the first frame until the app route is ready.
    // A Compose idle callback alone doesn't guarantee a window buffer yet.
    private fun awaitLaunchHandoff() {
        // Let the activity receive and remove its system splash before replacing
        // its content. Otherwise the captured surface can still be the launch window.
        compose.waitForIdle()
        android.os.SystemClock.sleep(1500)
        awaitWindowFrame()
    }

    private fun awaitWindowFrame() {
        val committed = java.util.concurrent.atomic.AtomicBoolean(false)
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            view.viewTreeObserver.registerFrameCommitCallback { committed.set(true) }
            view.invalidate()
        }
        compose.waitUntil(8000) { committed.get() }
    }

    @Test fun newSeekbarsCommitOneDragInBothThemes() {
        val progress = MutableStateFlow(PlaybackProgressState(durationMs = 120000L))
        val commits = mutableListOf<Long>()
        val style = mutableStateOf(SeekbarStyle.MATERIAL_EXPRESSIVE)
        val ios = mutableStateOf(false)
        compose.runOnUiThread {
            compose.activity.setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    CompositionLocalProvider(LocalIosTheme provides ios.value) {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            SeekBar(
                                progress, false, "sample", seekbarStyle = style.value,
                                fallbackDurationMs = progress.value.durationMs,
                                onSeek = { commits.add(it) },
                            )
                        }
                    }
                }
            }
        }
        awaitWindowFrame()
        for (theme in listOf(false, true)) {
            for (choice in listOf(SeekbarStyle.MATERIAL_EXPRESSIVE, SeekbarStyle.MINIMAL)) {
                compose.runOnIdle { style.value = choice; ios.value = theme; commits.clear() }
                val rail = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
                rail.assertIsEnabled().performTouchInput {
                    swipeRight(startX = width * 0.12f, endX = width * 0.92f)
                }
                compose.runOnIdle {
                    check(commits.size == 1 && commits.single() in 90000L..120000L) {
                        "Expected one seek near the end for iOS=$theme style=$choice, got $commits"
                    }
                }
            }
        }
    }

    private fun saveFrame(name: String, dialog: Boolean = false, tag: String? = null) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val folder = instrumentation.targetContext.getExternalFilesDir("queue-screenshots")!!
        folder.mkdirs()
        // Capture the app window directly so a transient launch surface can't
        // obscure list and player frames. Dialogs live in a separate window.
        val bitmap = when {
            tag != null -> compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
            dialog -> checkNotNull(instrumentation.uiAutomation.takeScreenshot())
            else -> compose.onRoot().captureToImage().asAndroidBitmap()
        }
        File(folder, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private fun playlist(i: Int) = SavedPlaylist(i.toLong(), "Playlist $i", "Local", "manual", emptyList(), 0L)

    @Test fun glassOverMovingArtwork() {
        awaitLaunchHandoff()
        val offset = mutableStateOf(0f)
        val progress = MutableStateFlow(PlaybackProgressState(durationMs = 160000))
        val bars = listOf(Color.Red, Color.Blue, Color.Green, Color.Magenta, Color.Cyan)
        for (ios in listOf(false, true)) for (mode in listOf("off", "dark", "light", "oled", "performance")) {
            val dark = mode != "light"
            val scheme = if (dark) Md3SchemeBuilder.buildDarkScheme("#427D56", mode == "oled", false, true)
                else Md3SchemeBuilder.buildLightScheme("#427D56")
            compose.runOnUiThread {
                compose.activity.setContent {
                    MaterialTheme(colorScheme = scheme) {
                        CompositionLocalProvider(
                            LocalIosTheme provides ios, LocalIsDarkTheme provides dark,
                            LocalLiquidGlass provides (mode != "off"),
                            LocalRenderingPolicy provides RenderingPolicy.forMode(mode == "performance"),
                            LocalMusicPlayer provides compose.activity.musicPlayer.get(),
                        ) {
                            val source = if (mode == "off") null else rememberBackdrop(scheme.background)
                            check((source == null) == (mode == "off" || mode == "performance"))
                            Box(Modifier.fillMaxWidth().height(300.dp).testTag("glass_stage")) {
                                Box(Modifier.matchParentSize().liquidGlassSource(source)
                                    .background(scheme.background).drawBehind {
                                        val step = size.width / 5f
                                        repeat(6) { i ->
                                            drawRoundRect(bars[i % bars.size], Offset(step * (i - offset.value), 0f),
                                                Size(step * 0.70f, size.height), CornerRadius(18.dp.toPx()))
                                        }
                                    })
                                Column(Modifier.fillMaxWidth().padding(top = 28.dp)) {
                                    MiniPlayer(
                                        state = PlaybackChromeState(current = PlayableTrack("Afterglow", "Studio")),
                                        progressState = progress, onExpand = {}, onToggle = {}, onPrevious = {},
                                        onNext = {}, onClose = {}, bottomPadding = 0.dp, edgeToEdge = false, backdrop = source,
                                    )
                                    if (source != null) LiquidBottomTabsBar(
                                        compact = false, backdrop = source, tabs = MainTab.entries,
                                        selectedIndex = 1, onSelect = {}, onScrubSelect = {},
                                    )
                                }
                            }
                        }
                    }
                }
            }
            compose.runOnIdle { offset.value = 0f }
            awaitWindowFrame()
            saveFrame("glass_${ios}_$mode.png", tag = "glass_stage")
            if (mode == "dark") {
                compose.runOnIdle { offset.value = 0.42f }
                awaitWindowFrame()
                saveFrame("glass_${ios}_moved.png", tag = "glass_stage")
            }
        }
    }

    @Test fun scrollingSheetAndBackDoNotCommitPendingChoices() {
        val shown = mutableStateOf("provider")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var commits = 0
        compose.runOnUiThread {
            compose.activity.setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    val source = rememberBackdrop(Color.DarkGray)
                    CompositionLocalProvider(LocalIosTheme provides true, LocalIsDarkTheme provides true,
                        LocalLiquidGlass provides true, LocalLiquidGlassBackdrop provides source) {
                        Text("Settings parent", Modifier.fillMaxSize().liquidGlassSource(source)
                            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color.Blue, Color.DarkGray, Color.Red))))
                        val dismiss = { shown.value = "" }
                        when (shown.value) {
                            "provider" -> LyricsProviderDialog(LyricsProvider.AUTO, { commits++ }, dismiss)
                            "style" -> SeekbarStyleDialog(SeekbarStyle.DEFAULT, { commits++ }, dismiss)
                            "add" -> AddToPlaylistDialog(
                                PlayableTrack("Song", "Artist"), List(24, ::playlist), dismiss,
                                { _, _ -> commits++ }, { emptySet() }, { emptySet() }, {},
                            )
                            else -> Unit
                        }
                    }
                }
            }
        }
        fun scrollAndCapture(name: String) {
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))[0]
                .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 103f) }
            saveFrame(name, dialog = true)
        }
        fun dismissWithBack() {
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.waitUntil(5000) { shown.value.isEmpty() }
            compose.onNodeWithText("Settings parent").assertExists()
            check(commits == 0)
        }
        scrollAndCapture("lyrics_provider.png")
        dismissWithBack()
        compose.runOnIdle { shown.value = "style" }
        compose.onNodeWithText("Minimal").performClick()
        saveFrame("seekbars.png", dialog = true)
        dismissWithBack()
        compose.runOnIdle { shown.value = "add" }
        scrollAndCapture("playlist_picker.png")
    }

    /** Verifies Stats List header + rows form one continuous rounded container in all theme/glass combinations. */
    @Test fun statisticsScreenHasOneContinuousContainer() {
        compose.waitForIdle()
        fun colorClose(argb: Int, target: Color): Boolean {
            val r = (argb shr 16) and 0xFF
            val g = (argb shr 8) and 0xFF
            val b = argb and 0xFF
            return abs(r - (target.red * 255).toInt()) <= 10 &&
                abs(g - (target.green * 255).toInt()) <= 10 &&
                abs(b - (target.blue * 255).toInt()) <= 10
        }
        val image = java.io.File(compose.activity.cacheDir, "bright-artwork.png")
        val bitmap = android.graphics.Bitmap.createBitmap(48, 48, android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.YELLOW)
        image.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        val artwork = android.net.Uri.fromFile(image).toString()
        val combos = listOf(false to false, false to true, true to false, true to true)
        for ((ios, glass) in combos) {
            val seed = if (ios) "#427D56" else "#BF483B"
            val night = glass || ios
            val original = if (night) Md3SchemeBuilder.buildDarkScheme(seed, glass, false, true)
                else Md3SchemeBuilder.buildLightScheme(seed)
            val scheme = RadioSurfaces(original, night).scheme
            val bg = scheme.background
            val container = scheme.surfaceContainer
            compose.runOnUiThread {
                compose.activity.setContent {
                    // Run in its own window so the launch splash view can never obscure the frame.
                    Dialog(
                        onDismissRequest = {},
                        properties = DialogProperties(usePlatformDefaultWidth = false),
                    ) {
                        MaterialTheme(colorScheme = scheme) {
                            CompositionLocalProvider(
                                LocalIosTheme provides ios,
                                LocalLiquidGlass provides glass,
                                LocalMusicPlayer provides compose.activity.musicPlayer.get(),
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.background,
                                    modifier = Modifier.fillMaxSize().testTag("stats_screen"),
                                ) {
                                    androidx.compose.runtime.key(ios, glass) {
                                        val fixture = HomeUiState(
                                            isLoading = false, username = "Listener",
                                            stats = HomeStats(34000, 15300, 8700, 4900),
                                            nowPlaying = HomeTrack("Playing", "Artist", null, null, 1, true),
                                            allTracks = List(48) { i ->
                                                HomeTrack("Track $i", "Artist", artwork, 1700000000000L - i * 60000L, 1)
                                            },
                                        )
                                        StatisticsScreen(
                                            fixture, fixture.visibleRows(), {}, {}, {}, null,
                                            hiltViewModel(), hiltViewModel<ArtistAlbumNavBridgeHome>().navigator,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            compose.onNodeWithTag("stats").assertIsDisplayed()
            val label = "stats_ios_${ios}_glass_${glass}"
            saveFrame("${label}_rest.png", tag = "stats_screen")

            fun assertContinuousCorners(phase: String) {
                val shot = compose.onNodeWithTag("stats_screen").captureToImage().asAndroidBitmap()
                val containerBounds = compose.onNodeWithTag("stats_container").fetchSemanticsNode().boundsInRoot
                val headingBounds = compose.onNodeWithTag("stats_heading").fetchSemanticsNode().boundsInRoot
                val leftEdge = (containerBounds.left + 2f).toInt().coerceIn(0, shot.width - 1)
                val rightEdge = (containerBounds.right - 2f).toInt().coerceIn(0, shot.width - 1)
                val outerTopY = (headingBounds.top + 2f).toInt().coerceIn(0, shot.height - 1)
                val junctionY1 = (headingBounds.bottom - 5f).toInt().coerceIn(0, shot.height - 1)
                val junctionY2 = (headingBounds.bottom + 18f).toInt().coerceIn(0, shot.height - 1)
                val tlOuter = shot.getPixel(leftEdge, outerTopY)
                val trOuter = shot.getPixel(rightEdge, outerTopY)
                val tlJunction1 = shot.getPixel(leftEdge, junctionY1)
                val trJunction1 = shot.getPixel(rightEdge, junctionY1)
                val tlJunction2 = shot.getPixel(leftEdge, junctionY2)
                val trJunction2 = shot.getPixel(rightEdge, junctionY2)
                shot.recycle()
                check(colorClose(tlOuter, bg) && colorClose(trOuter, bg)) {
                    "Expected rounded outer top corners for $label ($phase): tl=${Integer.toHexString(tlOuter)} tr=${Integer.toHexString(trOuter)}"
                }
                check(
                    colorClose(tlJunction1, container) && colorClose(trJunction1, container) &&
                        colorClose(tlJunction2, container) && colorClose(trJunction2, container),
                ) {
                    "Expected seamless junction below List header for $label ($phase): " +
                        "y1=(${Integer.toHexString(tlJunction1)},${Integer.toHexString(trJunction1)}) " +
                        "y2=(${Integer.toHexString(tlJunction2)},${Integer.toHexString(trJunction2)})"
                }
            }
            assertContinuousCorners("rest")
            compose.onNodeWithTag("stats").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 160f) }
            saveFrame("${label}_scroll.png", tag = "stats_screen")
            assertContinuousCorners("scroll")
            compose.onNodeWithTag("stats").performTouchInput { swipeUp() }
            saveFrame("${label}_fling.png", tag = "stats_screen")
            assertContinuousCorners("fling")
        }
    }

    @Test fun portableSettingsAndOledSurfaces() {
        val actions = mutableListOf<String>()
        val seed = "#BF483B"
        for (ios in listOf(false, true)) for (oled in listOf(false, true)) for (glass in listOf(false, true)) {
            val dark = Md3SchemeBuilder.buildDarkScheme(seed, oled, glass, true)
            val theme = ThemeUiState(
                darkColorScheme = dark, lightColorScheme = Md3SchemeBuilder.buildLightScheme(seed),
                themeMode = ThemeMode.DARK, colorScheme = dark, amoled = oled,
                mode = AccentMode.MANUAL, accentColorHex = seed, liquidGlass = glass, iosTheme = ios,
            )
            compose.runOnUiThread {
                compose.activity.setContent {
                    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                        LastWaveTheme(theme) {
                            val colors = MaterialTheme.colorScheme
                            if (oled) {
                                check(colors.background == Color.Black)
                                check(colors.surfaceContainer == RadioSurfaces(dark, true).scheme.surfaceContainer)
                                check(colors.primary == dark.primary)
                            }
                            Column(Modifier.fillMaxSize().background(colors.background).padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                SettingsToggleCard(
                                    Icons.Rounded.Settings, colors.primaryContainer, colors.onPrimaryContainer,
                                    "AMOLED Mode", "Pure black background", oled, {},
                                )
                                SettingsTransferGroup(null) { actions.add(it) }
                            }
                        }
                    }
                }
            }
            compose.onNodeWithText("Share settings").assertIsDisplayed()
            saveFrame("preferences_ios_${ios}_amoled_${oled}_glass_$glass.png", dialog = true)
            compose.onNodeWithText("Share settings").performClick()
            compose.onNodeWithText("Import settings").performClick()
            compose.runOnIdle {
                check(actions == listOf(SettingsFileActivity.EXPORT, SettingsFileActivity.IMPORT))
                actions.clear()
            }
        }
    }

    @Test fun glassControlsUnderFinger() {
        val checked = mutableStateOf(false)
        val value = mutableStateOf(0.35f)
        var commits = 0
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val resolver = instrumentation.targetContext.contentResolver
        val key = android.provider.Settings.Global.ANIMATOR_DURATION_SCALE
        val original = android.provider.Settings.Global.getFloat(resolver, key, 1f)
        // The screenshot runner turns off the animator scale. Enable it only on
        // that disposable emulator while sampling motion, never on a phone.
        val emulate = original == 0f && android.os.Build.HARDWARE in listOf("ranchu", "goldfish")
        fun scale(n: Float) {
            instrumentation.uiAutomation.executeShellCommand("settings put global animator_duration_scale $n")
                .let { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { stream -> stream.readBytes() } }
        }
        try {
            if (emulate) scale(1f)
            compose.runOnUiThread {
                compose.activity.setContent {
                    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                        MaterialTheme(colorScheme = darkColorScheme()) {
                            CompositionLocalProvider(LocalIosTheme provides true, LocalLiquidGlass provides true) {
                                Column(
                                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(24.dp),
                                ) {
                                    ThemedSwitch(checked.value, { checked.value = it }, Modifier.testTag("switch"))
                                    LiquidSlider(value.value, { value.value = it }, Modifier.fillMaxWidth().height(48.dp),
                                        onValueChangeFinished = { commits++ })
                                }
                            }
                        }
                    }
                }
            }
            val toggle = compose.onNodeWithTag("switch").assertIsDisplayed()
            val slider = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            saveFrame("motion_0_rest.png", dialog = true)
            compose.mainClock.autoAdvance = false
            fun sample(name: String, millis: Long) {
                compose.mainClock.advanceTimeBy(millis)
                saveFrame("motion_$name.png", dialog = true)
            }
            toggle.performTouchInput { down(Offset(width * 0.25f, center.y)) }
            sample("1_press", 64)
            sample("2_hold", 128)
            toggle.performTouchInput { up() }
            sample("3_cross", 80)
            sample("4_release", 96)
            sample("5_settle", 400)
            toggle.assertIsOn()
            slider.performTouchInput { down(Offset(width * 0.35f, center.y)) }
            sample("6_press", 120)
            slider.performTouchInput { moveTo(Offset(width * 0.8f, center.y), 55L) }
            sample("7_right", 64)
            slider.performTouchInput { moveTo(Offset(width * 0.18f, center.y), 55L) }
            sample("8_left", 64)
            slider.performTouchInput { up() }
            sample("9_settle", 420)
            compose.runOnIdle { check(commits == 1 && value.value < 0.35f) }
            compose.mainClock.autoAdvance = true
            lateinit var model: SettingsViewModel
            compose.runOnUiThread {
                compose.activity.setContent {
                    model = hiltViewModel()
                    val state = model.theme.collectAsState().value
                    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                        LastWaveTheme(state.copy(iosTheme = true)) {
                            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().testTag("haptic")) {
                                item { HapticFeedbackSetting(state.uiHaptics, model::setUiHaptics) }
                            }
                        }
                    }
                }
            }
            val row = compose.onNode(isToggleable()).assertIsDisplayed()
            val before = model.theme.value.uiHaptics
            compose.mainClock.autoAdvance = false
            row.performTouchInput { down(Offset(width - 48.dp.toPx(), center.y)) }
            compose.mainClock.advanceTimeBy(80)
            saveFrame("haptic_0_down.png", tag = "haptic")
            row.performTouchInput { up() }
            for (i in 1..8) {
                compose.mainClock.advanceTimeBy(32)
                saveFrame("haptic_${i}_release.png", tag = "haptic")
            }
            compose.mainClock.autoAdvance = true
            compose.waitUntil(5000) { model.theme.value.uiHaptics != before }
            if (before) row.assertIsOff() else row.assertIsOn()
            row.performTouchInput { click(Offset(70.dp.toPx(), center.y)) }
            compose.waitUntil(5000) { model.theme.value.uiHaptics == before }
        } finally {
            compose.mainClock.autoAdvance = true
            if (emulate) scale(original)
        }
    }

    @Test fun settingsBackDismissesOneLayerAndPreservesCancelledDestination() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val dispatcher = compose.activity.onBackPressedDispatcher
        var exits = 0
        fun open(page: String, id: Int) {
            val name = context.getString(id)
            compose.onNodeWithTag("settings_list_$page").performScrollToNode(hasText(name))
            compose.onNodeWithText(name).performClick()
            compose.waitForIdle()
        }
        fun gesture(cancel: Boolean) {
            compose.runOnIdle { dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, BackEventCompat.EDGE_LEFT)) }
            compose.runOnIdle { dispatcher.dispatchOnBackProgressed(BackEventCompat(250f, 400f, 0.4f, BackEventCompat.EDGE_LEFT)) }
            compose.runOnIdle { if (cancel) dispatcher.dispatchOnBackCancelled() else dispatcher.onBackPressed() }
            compose.waitForIdle()
        }
        for (ios in listOf(false, true)) {
            exits = 0
            compose.runOnUiThread {
                compose.activity.setContent {
                    MaterialTheme(colorScheme = darkColorScheme()) {
                        CompositionLocalProvider(
                            LocalIosTheme provides ios,
                            LocalLiquidGlass provides ios,
                            LocalPredictiveBackBlur provides true,
                            LocalMusicPlayer provides compose.activity.musicPlayer.get(),
                        ) {
                            SettingsScreen(onBack = { exits++ })
                        }
                    }
                }
            }
            open("ROOT", R.string.set_cat_appear)
            open("APPEARANCE", R.string.settings_lyrics_settings)
            open("LYRICS", R.string.settings_lyrics_provider)
            val description = compose.onNodeWithText(context.getString(R.string.settings_lyrics_provider_desc))
            description.assertExists()
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.waitForIdle()
            description.assertDoesNotExist()
            compose.onNodeWithTag("settings_list_LYRICS").assertIsDisplayed()
            gesture(true)
            compose.onNodeWithTag("settings_list_LYRICS").assertIsDisplayed()
            gesture(false)
            compose.onNodeWithTag("settings_list_APPEARANCE").assertIsDisplayed()
            compose.onNodeWithContentDescription(context.getString(R.string.settings_search_title)).performClick()
            compose.runOnIdle { dispatcher.onBackPressed() }
            compose.onNodeWithTag("settings_list_APPEARANCE").assertIsDisplayed()
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithTag("settings_list_ROOT").assertIsDisplayed()
            check(exits == 0)
            open("ROOT", R.string.set_cat_about)
            val summary = context.getString(R.string.reporting_summary)
            compose.onNodeWithTag("settings_list_ABOUT").performScrollToNode(hasText(summary))
            val row = compose.onNodeWithText(summary).assertIsDisplayed()
            row.performSemanticsAction(SemanticsActions.OnLongClick) { it() }
            compose.onNodeWithText(context.getString(R.string.settings_usage_statistics_note), substring = true).assertExists()
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithTag("settings_list_ROOT").assertIsDisplayed()
            compose.runOnIdle { dispatcher.onBackPressed() }
            compose.waitForIdle()
            check(exits == 1)
        }
    }

    @Test fun audioSheetVolumeAndReverb() {
        for (ios in listOf(false, true)) for (glass in listOf(false, true)) {
            var level = 0.6f
            compose.runOnUiThread {
                compose.activity.setContent {
                    MaterialTheme(colorScheme = darkColorScheme()) {
                        CompositionLocalProvider(LocalIosTheme provides ios, LocalLiquidGlass provides glass) {
                            Dialog(onDismissRequest = {}) {
                                androidx.compose.foundation.layout.Column(Modifier.testTag("audio_controls")) {
                                    VolumeSlider(level, { level = it })
                                    ReverbCard(compose.activity.musicPlayer.get())
                                }
                            }
                        }
                    }
                }
            }
            saveFrame("audio_${ios}_$glass.png", tag = "audio_controls")
            compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
                .performSemanticsAction(SemanticsActions.SetProgress) { it(0.25f) }
            compose.runOnIdle { check(abs(level - 0.25f) < 0.01f) }
        }
    }

    @Test fun lyricsSliderRespectsThemeAndGlassAndAllowsAccessibilityAdjustment() {
        for (ios in listOf(false, true)) for (glass in listOf(false, true)) {
            var chosen = 1f
            compose.runOnUiThread {
                compose.activity.setContent {
                    MaterialTheme(colorScheme = darkColorScheme()) {
                        CompositionLocalProvider(LocalIosTheme provides ios, LocalLiquidGlass provides glass) {
                            androidx.compose.runtime.key(ios, glass) {
                                LyricsSizeDialog(1f, { chosen = it }, {})
                            }
                        }
                    }
                }
            }
            val slider = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            slider.assertIsDisplayed().performSemanticsAction(SemanticsActions.SetProgress) { it(1.25f) }
            compose.runOnIdle { check(abs(chosen - 1.25f) < 0.01f) }
            saveFrame("size_${ios}_$glass.png", dialog = true)
        }
    }

    @Test fun searchHeaderRetainsFiltersWhileSwitchingAndScrolling() {
        awaitLaunchHandoff()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (ios in listOf(false, true)) {
            lateinit var model: SearchViewModel
            compose.runOnUiThread {
                compose.activity.setContent {
                    MaterialTheme(colorScheme = darkColorScheme()) {
                        CompositionLocalProvider(LocalIosTheme provides ios, LocalLiquidGlass provides ios,
                            LocalMusicPlayer provides compose.activity.musicPlayer.get()) {
                            model = hiltViewModel()
                            Box(Modifier.fillMaxSize().testTag("search_window")) { SearchScreen(viewModel = model) }
                        }
                    }
                }
            }
            compose.waitForIdle()
            compose.runOnIdle { model.setTab(SearchTab.TRACKS) }
            val videos = compose.onNodeWithText(context.getString(R.string.search_tab_videos))
            videos.performScrollTo().performClick()
            compose.runOnIdle { check(model.uiState.value.tab == SearchTab.VIDEOS) }
            val baseline = videos.fetchSemanticsNode().boundsInRoot.top
            saveFrame("search_${ios}_videos.png", tag = "search_window")
            val playlists = compose.onNodeWithText(context.getString(R.string.search_tab_playlists))
            playlists.performScrollTo().performClick()
            compose.runOnIdle { check(model.uiState.value.tab == SearchTab.PLAYLISTS) }
            check(abs(playlists.fetchSemanticsNode().boundsInRoot.top - baseline) < 2f)
            saveFrame("search_${ios}_playlists.png", tag = "search_window")
        }
    }

    @Test fun connectedLibraryControlsAndRadioArt() {
        awaitLaunchHandoff()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cover = File(context.cacheDir, "radio.png")
        val bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply {
            shader = LinearGradient(0f, 0f, 85f, 55f, 0xFFA53528.toInt(), 0xFF258DBC.toInt(), Shader.TileMode.MIRROR)
        }
        Canvas(bitmap).drawPaint(paint)
        cover.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        for (ios in listOf(false, true)) {
            compose.runOnUiThread {
                compose.activity.setContent {
                    MaterialTheme(colorScheme = darkColorScheme()) {
                        CompositionLocalProvider(LocalIosTheme provides ios, LocalLiquidGlass provides ios,
                            LocalMusicPlayer provides compose.activity.musicPlayer.get(), LocalAddToPlaylist provides {}) {
                            Box(Modifier.fillMaxSize().testTag("library_screen")) { PlaylistScreen(onOpenDownloads = {}) }
                        }
                    }
                }
            }
            compose.onNodeWithContentDescription(context.getString(R.string.library_shuffle_all)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.pl_search_playlists)).assertIsDisplayed()
            saveFrame("library_$ios.png", tag = "library_screen")
            if (ios) {
                val shot = compose.onNodeWithTag("library_screen").captureToImage().asAndroidBitmap()
                val y = compose.onNodeWithText(context.getString(R.string.pl_sort_label)).fetchSemanticsNode().boundsInRoot.center.y.toInt()
                for (x in listOf(shot.width / 60, shot.width - shot.width / 60)) {
                    val color = shot.getPixel(x, y)
                    check(android.graphics.Color.red(color) < 100) { "Bright gutter in dark header at $x, $y" }
                }
                shot.recycle()
            }
            compose.runOnUiThread {
                compose.activity.setContent {
                    MaterialTheme(colorScheme = darkColorScheme()) {
                        CompositionLocalProvider(LocalIosTheme provides ios) {
                            Box(Modifier.fillMaxWidth().testTag("radio_art")) {
                                InfiniteRadioHero(listOf(YouTubeMusicTrack("fixture","Fixture","Artist",
                                    artworkUrl = "file://${cover.absolutePath}"))) {}
                            }
                        }
                    }
                }
            }
            compose.waitForIdle()
            awaitWindowFrame()
            saveFrame("cover_$ios.png", tag = "radio_art")
        }
    }

    @Test fun radioAndSettingsUseTheActivePalette() {
        for (ios in listOf(false, true)) for (mode in listOf("light", "dark", "oled")) {
            val seed = if (ios) "#427D56" else "#BF483B"
            val dark = Md3SchemeBuilder.buildDarkScheme(seed, mode == "oled", false, true)
            val light = Md3SchemeBuilder.buildLightScheme(seed)
            val theme = ThemeUiState(
                darkColorScheme = dark, lightColorScheme = light,
                themeMode = if (mode == "light") ThemeMode.LIGHT else ThemeMode.DARK,
                colorScheme = if (mode == "light") light else dark, amoled = mode == "oled",
                mode = AccentMode.MANUAL, accentColorHex = seed, iosTheme = ios,
            )
            compose.runOnUiThread {
                compose.activity.setContent {
                    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                        LastWaveTheme(theme) {
                            Column(Modifier.fillMaxSize().testTag("palette").background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
                                InfiniteRadioHero(emptyList()) {}
                                HomeContainerSection { Text("Preview Queues", Modifier.padding(16.dp)) }
                                Column(Modifier.padding(8.dp)) {
                                    HapticFeedbackSetting(true, {})
                                    SettingsTransferGroup(null) {}
                                }
                            }
                        }
                    }
                }
            }
            saveFrame("radio_${ios}_$mode.png", tag = "palette")
        }
    }
}
