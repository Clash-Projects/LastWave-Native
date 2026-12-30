package com.lastwave.app.ui.player

import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.Alignment
import android.view.KeyEvent
import androidx.activity.BackEventCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.lastwave.app.ui.common.roundedViewport
import com.lastwave.app.ui.common.elasticEdges
import com.lastwave.app.ui.common.groupPositionFor
import com.lastwave.app.ui.home.MixHeader
import com.lastwave.app.ui.home.TrackRow
import com.lastwave.app.ui.playlist.PlaylistCard
import com.lastwave.app.data.repository.HomeSortMode
import com.lastwave.app.data.repository.HomeTrack
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.local.LyricsProvider
import com.lastwave.app.data.local.SeekbarStyle
import com.lastwave.app.data.local.NowPlayingBackgroundStyle
import com.lastwave.app.ui.settings.LyricsProviderDialog
import com.lastwave.app.ui.settings.SeekbarStyleDialog
import com.lastwave.app.ui.theme.liquidGlassSource
import com.lastwave.app.ui.theme.rememberBackdrop
import com.lastwave.app.ui.common.ExpressiveHeader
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
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Focused screenshot test for the two-row FullPlayer Queue header + unified glass surface. */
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
        compose.waitForIdle()
        capture(ios = false, name = "queue_header_material_dark.png")
        capture(ios = true, name = "queue_header_ios_dark.png")
    }

    private fun capture(ios: Boolean, name: String) {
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
        compose.runOnUiThread {
            compose.activity.setContent {
                val playerViewModel: PlayerViewModel = hiltViewModel()
                MaterialTheme(colorScheme = darkColorScheme()) {
                    CompositionLocalProvider(
                        LocalIosTheme provides ios,
                        LocalIsDarkTheme provides true,
                        LocalLiquidGlass provides ios,
                        LocalMusicPlayer provides compose.activity.musicPlayer.get(),
                        LocalPlayerViewModel provides playerViewModel,
                        LocalAddToPlaylist provides {},
                    ) {
                        FullPlayer(
                            state = MusicPlayerState(
                                current = tracks[15].copy(artworkUrl = "file://${cover.absolutePath}"),
                                queue = tracks,
                                currentIndex = 15,
                                sourceLabel = "Shuffle library",
                                isEndlessQueue = true,
                                durationMs = 210_000L,
                            ),
                            progressState = progress,
                            player = compose.activity.musicPlayer.get(),
                            lyricsState = LyricsUiState.Empty,
                            nowPlayingBackgroundStyle = NowPlayingBackgroundStyle.SOLID,
                            currentTab = FullPlayerTab.QUEUE,
                            onTabChange = {},
                            onRetryLyrics = {},
                            onCollapse = {},
                        )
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
        compose.onAllNodesWithText("Up next").assertCountEquals(1)
        compose.onNodeWithContentDescription(context.getString(R.string.player_back_to_player)).assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.queue_save_title)).assertIsDisplayed()
        val title = compose.onNodeWithText(context.getString(R.string.player_playing_queue)).assertIsDisplayed()
        val source = compose.onNodeWithText("Shuffle library").assertIsDisplayed()
        val next = compose.onNodeWithText("Up next").assertIsDisplayed()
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
        compose.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        compose.onNodeWithText("Up next").assertIsDisplayed()
        saveFrame("cancelled_$name")
    }

    // The launcher can hold the first frame until the app route is ready.
    // A Compose idle callback alone doesn't guarantee a window buffer yet.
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

    private fun saveFrame(name: String, dialog: Boolean = false) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val folder = instrumentation.targetContext.getExternalFilesDir("queue-screenshots")!!
        folder.mkdirs()
        // Capture the app window directly so a transient launch surface can't
        // obscure list and player frames. Dialogs live in a separate window.
        val bitmap = if (dialog) checkNotNull(instrumentation.uiAutomation.takeScreenshot())
            else compose.onRoot().captureToImage().asAndroidBitmap()
        File(folder, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private fun playlist(i: Int) = SavedPlaylist(i.toLong(), "Playlist $i", "Local", "manual", emptyList(), 0L)

    @Test fun scrollingSheetAndBackDoNotCommitPendingChoices() {
        val shown = mutableStateOf("provider")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var commits = 0
        compose.runOnUiThread {
            compose.activity.setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    CompositionLocalProvider(LocalIosTheme provides true, LocalLiquidGlass provides true) {
                        Text("Settings parent")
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

    /** Real row components in a measured, deterministic viewport without account data. */
    @Test fun libraryAndStatsViewports() {
        compose.waitForIdle()
        for (glass in listOf(false, true)) {
            compose.runOnUiThread {
                compose.activity.setContent {
                    // Run the rows in their own window. Replacing the launch host
                    // can otherwise leave Android's splash view over the activity.
                    Dialog(
                        onDismissRequest = {},
                        properties = DialogProperties(usePlatformDefaultWidth = false),
                    ) {
                        MaterialTheme(colorScheme = darkColorScheme()) {
                            CompositionLocalProvider(
                                LocalIosTheme provides glass, LocalLiquidGlass provides glass,
                                LocalMusicPlayer provides compose.activity.musicPlayer.get(),
                            ) {
                                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                                    val source = if (glass) rememberBackdrop(MaterialTheme.colorScheme.background) else null
                                    val inset = if (glass) 100.dp else 0.dp
                                    Box(Modifier.weight(1f).fillMaxWidth()) {
                                        LazyColumn(
                                            state = rememberLazyListState(), overscrollEffect = null,
                                            contentPadding = PaddingValues(top = inset),
                                            modifier = Modifier.padding(top = 100.dp - inset).padding(horizontal = 16.dp)
                                                .fillMaxSize().testTag("library").roundedViewport(top = inset, radius = 28.dp)
                                                .liquidGlassSource(source).elasticEdges(),
                                        ) {
                                            items(40) { i ->
                                                PlaylistCard(playlist(i), false, groupPositionFor(i, 40), null, false,
                                                    "", {}, {}, {}, {}, {}, {}, {}, {}, {})
                                            }
                                        }
                                        ExpressiveHeader(title = "Library", backdrop = source)
                                    }
                                    MixHeader(HomeSortMode.RECENT) {}
                                    LazyColumn(
                                        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)
                                            .testTag("stats").roundedViewport().background(MaterialTheme.colorScheme.surfaceContainer)
                                            .elasticEdges(refresh = true),
                                        overscrollEffect = null,
                                    ) {
                                        items(40) { i ->
                                            TrackRow(HomeTrack("Song $i", "Artist", null, null, 1), null, {}, {}, {})
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            compose.onNodeWithTag("library").assertIsDisplayed()
            compose.onNodeWithTag("stats").assertIsDisplayed()
            saveFrame("lists_${glass}_rest.png", dialog = true)
            for (tag in listOf("stats", "library")) {
                compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 97f) }
            }
            saveFrame("lists_${glass}_partial.png", dialog = true)
            compose.onNodeWithTag("library").performTouchInput { swipeUp() }
            saveFrame("lists_${glass}_fling.png", dialog = true)
        }
    }
}
