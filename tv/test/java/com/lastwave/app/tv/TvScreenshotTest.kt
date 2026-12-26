package com.lastwave.app.tv

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import org.robolectric.android.controller.ActivityController
import org.junit.After
import org.robolectric.shadows.ShadowChoreographer
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import coil.Coil
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.SuccessResult
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.lastwave.app.data.local.AccentMode
import com.lastwave.app.data.local.EqualizerSettings
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.data.local.ThemeMode
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricSyllable
import com.lastwave.app.data.music.HomeChip
import com.lastwave.app.data.repository.ThemeUiState
import com.lastwave.app.data.search.SearchResultItem
import com.lastwave.app.data.search.SearchTab
import com.lastwave.app.data.update.UpdateInfo
import com.lastwave.app.playback.LoudnessSettings
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.player.LyricsStyle
import com.lastwave.app.ui.player.LyricsUiState
import com.lastwave.app.ui.player.toThemeSpec
import com.lastwave.app.ui.search.SearchStatus
import com.lastwave.app.ui.search.SearchUiState
import com.lastwave.app.ui.settings.HomeSectionsViewModel
import com.lastwave.app.ui.settings.SettingsScreenState
import com.lastwave.app.ui.settings.SettingsViewModel
import com.lastwave.app.ui.settings.autoeq.AutoEqViewModel
import com.lastwave.app.ui.theme.LastWaveTheme
import com.lastwave.app.ui.theme.Md3SchemeBuilder
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** Draws every TV page with made-up music into build/tv-screenshots, driving it with remote keys. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-land-television-night-xhdpi")
class TvScreenshotTest {
    private val names = listOf(
        "Midnight Harbor" to "Nova Reyes", "Paper Lanterns" to "The Quiet Coast", "Gravity Falls Slow" to "Imani Vale",
        "Neon Orchard" to "Kite Parade", "Letters to June" to "Sol Marrow", "Glass Rivers" to "Aster & Pine",
        "Second Sunrise" to "Lune Atlas", "Velvet Static" to "Ghost Avenue", "Hold the Morning" to "Marlowe",
        "Saffron Sky" to "Tara Devi", "Long Way Home" to "North Pier", "Echo Chamber Love" to "Vera Knox",
    )
    private val tracks = names.mapIndexed { index, (title, artist) ->
        PlayableTrack(title = title, artist = artist, album = "Coastlines", artworkUrl = "https://art.test/$index", durationMs = 214_000L, isExplicit = index % 3 == 0)
    }
    private var controller: ActivityController<ComponentActivity>? = null
    private val activity: ComponentActivity get() = checkNotNull(controller).get()
    private val focusLog = mutableListOf<String>()
    private val opened = mutableListOf<String>()
    private val covers = AtomicInteger()

    @Before
    fun setUp() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        Coil.setImageLoader(ImageLoader.Builder(context).components {
            add(Interceptor { chain ->
                val request = chain.request
                covers.incrementAndGet()
                var cover = fakeCover(request.data.toString())
                request.transformations.forEach { cover = it.transform(cover, chain.size) }
                SuccessResult(BitmapDrawable(context.resources, cover), request, DataSource.MEMORY)
            })
        }.build())
    }

    /** Compose keeps one frame clock for the whole run. A screen left moving would freeze it for the next test. */
    @After
    fun close() {
        controller?.pause()?.stop()?.destroy()
        controller = null
        idle(200)
    }

    @Test fun welcome() = page("01-welcome", menu = false) {
        TvWelcomeLayout(null, listOf(
            TvPageAction("Continue as guest", Icons.Rounded.PlayArrow) {}, TvPageAction("Connect YouTube Music", Icons.Rounded.Person) {},
            TvPageAction("Restore a backup", Icons.Rounded.FolderOpen) {}, TvPageAction("Open downloads", Icons.Rounded.Download) {},
        ))
    }

    @Test fun home() {
        page("02-home", fullScreen = true) { HomePage() }
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)
        save("03-home-card")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        save("04-home-songs")
    }

    @Test fun menu() {
        page("05-explore", route = "tv_explore") { TvExploreScreen {} }
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        save("06-menu-open")
    }

    @Test fun player() {
        player("07-player-lyrics", TvPanel.LYRICS)
        ambient("22-ambient-lyrics")
        player("08-player-cover", null)
        press(KeyEvent.KEYCODE_DPAD_UP)
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)
        save("30-seek-bubble")
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT)
        ambient("23-ambient-cover")
        player("09-player-queue", TvPanel.QUEUE)
        player("10-player-light", TvPanel.LYRICS, light = true)
        player("28-karaoke", TvPanel.LYRICS_FULL)
        ambient("29-karaoke-ambient")
    }

    @Test fun details() {
        page("11-album", fullScreen = true, route = Screen.Playlist.route) {
            TvDetailLayout(
                "Coastlines", "Nova Reyes · 2026 · 12 songs", "https://art.test/0", {},
                listOf(TvPageAction("Shuffle", Icons.Rounded.Shuffle) {}, TvPageAction("Go to artist", Icons.Rounded.Person) {}, TvPageAction("Save to library", Icons.Rounded.LibraryAdd) {}),
                about = "Recorded over one winter by the sea, Coastlines is the third album by Nova Reyes and the first made with a full band.",
            ) { songRows() }
        }
        press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN)
        save("12-album-song")
    }

    @Test fun search() {
        val actions = TvSearchActions({}, {}, {}, {}, {}, {}, {}, {}, {})
        val route = Screen.Search.createRoute()
        page("13-search-recent", route = route) {
            TvSearchLayout(SearchUiState(recentSearches = listOf("nova reyes", "rain playlist", "lofi for work", "kite parade live")), null, actions)
        }
        val results = tracks.mapIndexed { index, it -> SearchResultItem(it.title, it.artist, "u$index", artworkUrl = it.artworkUrl) }
        page("14-search-songs", route = route) { TvSearchLayout(SearchUiState("coast", SearchTab.TRACKS, SearchStatus.RESULTS, results), null, actions) }
        page("15-search-artists", route = route) { TvSearchLayout(SearchUiState("coast", SearchTab.ARTISTS, SearchStatus.RESULTS, results), null, actions) }
    }

    @Test fun library() = page("16-library", route = Screen.Playlist.route) {
        TvLibraryLayout(
            tracks.mapIndexed { index, it -> TvLibraryCard("$index", it.title, "${index * 7 + 9} songs", it.artworkUrl, {}) {} }, null,
            listOf(TvPageAction("Downloads", Icons.Rounded.Download) {}, TvPageAction("Device music", Icons.Rounded.FolderOpen) {}, TvPageAction("New playlist", Icons.Rounded.Add) {}),
            listOf(TvOption("Recent", true) {}, TvOption("Name", false) {}, TvOption("Oldest", false) {}),
        )
    }

    @Test fun settings() {
        page("17-settings", route = Screen.Settings.route) {
            TvSettingsLayout(listOf(
                TvSettingsGroup("Playback", Icons.Rounded.PlayCircle, listOf(
                    tvLink("Automix") {}, tvToggle("Keep playing similar songs", true) {}, tvToggle("Crossfade", false) {},
                    tvChoice("Crossfade length", 6, (1..12).toList(), { "$it s" }) {}, tvToggle("Music videos", true) {},
                )),
                TvSettingsGroup("Sound", Icons.Rounded.GraphicEq, emptyList()), TvSettingsGroup("Lyrics", Icons.Rounded.Lyrics, emptyList()),
                TvSettingsGroup("Appearance", Icons.Rounded.Palette, emptyList()), TvSettingsGroup("Find a setting", Icons.Rounded.Search, emptyList()),
            ))
        }
        press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        save("18-settings-choice")
        assertThat(ShadowDialog.getLatestDialog()?.isShowing).isTrue()
    }

    @Test fun stats() = page("19-stats", route = "tv_explore") {
        androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) {
            TvHeading("Listening stats")
            androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) {
                listOf("Listening time" to "42h 10m", "Consistency" to "86/100 · Great · You listen almost daily", "Best day" to "12 Oct · 96 plays").forEach { (title, value) ->
                    androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { TvStatTile(title, value) {} }
                }
            }
            TvBars((0..23).map { TvBar("%02d".format(it), "${it * 3} plays", ((it * 7) % 24) / 23f, it == 17) })
        }
    }

    @Test fun identify() {
        page("20-identify", route = "tv_explore") { TvRecognitionLayout(null, false, null, null, null, {}, {}, {}, {}) }
        page("21-identified", route = "tv_explore") { TvRecognitionLayout(null, false, "Midnight Harbor", "Nova Reyes", "https://art.test/0", {}, {}, {}, {}) }
    }

    @Test fun `holding OK opens options and its release presses nothing`() {
        var clicks = 0
        var holds = 0
        page(null) { TvCard("Song", "Artist", null, { clicks++ }, onHold = { holds++ }) }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertThat(clicks to holds).isEqualTo(1 to 0)
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        // A long press is timed on the real clock.
        Thread.sleep(700)
        idle(200)
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        assertThat(clicks to holds).isEqualTo(1 to 1)
        // What a panel sees when it takes the focus while OK is still held.
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, repeat = 1)
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        assertThat(clicks to holds).isEqualTo(1 to 1)
    }

    @Test fun `Back opens the menu and OK on the same page returns to it`() {
        var clicks = 0
        page(null, route = "tv_explore") { TvButton("Only button", { clicks++ }) }
        press(KeyEvent.KEYCODE_BACK)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertWithMessage("the page is already open").that(opened).isEmpty()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertThat(clicks).isEqualTo(1)
        press(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        assertThat(opened).hasSize(1)
    }

    @Test fun `a text field takes the keyboard only after OK`() {
        var text by androidx.compose.runtime.mutableStateOf("")
        page(null) { TvTextField(text, { text = it }, "Name") }
        press(KeyEvent.KEYCODE_A)
        assertThat(text).isEmpty()
        press(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_A)
        assertThat(text).isEqualTo("a")
        press(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_B)
        assertThat(text).isEqualTo("a")
        page("24-text-field") { TvTextField("Road trip", {}, "Playlist name") }
    }

    @Test fun `a slider moves in steps and stops at its ends`() {
        assertThat(tvSliderStep(0f, 0.5f, -12f..12f)).isEqualTo(0.5f)
        assertThat(tvSliderStep(0.3f, -0.5f, -12f..12f)).isWithin(0.001f).of(0f)
        assertThat(tvSliderStep(12f, 0.5f, -12f..12f)).isEqualTo(12f)
        assertThat(tvSliderStep(-12f, -0.5f, -12f..12f)).isEqualTo(-12f)
        var gain by androidx.compose.runtime.mutableStateOf(0f)
        page("25-sliders") {
            androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                TvSliderRow("60 Hz", gain, -12f..12f, 0.5f, "%.1f dB".format(gain)) { gain = it }
                TvSettingRow("Preset", "Rock", {})
            }
        }
        press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertThat(gain).isEqualTo(1f)
    }

    @Test fun `a finger moves a slider and it is written once the finger lifts`() {
        var gain by androidx.compose.runtime.mutableStateOf(0f)
        val written = mutableListOf<Float>()
        var row = androidx.compose.ui.geometry.Rect.Zero
        page(null) {
            TvSliderRow(
                "60 Hz", gain, -12f..12f, 0.5f, "", Modifier.onGloballyPositioned { row = it.boundsInWindow() }, { written += gain },
            ) { gain = it }
        }
        // The bar ends before the row's edge, the number and the gap between them: 20, 72 and 20 dp.
        val density = activity.resources.displayMetrics.density
        val end = row.right - 112 * density
        val middle = end - (row.width - 152 * density) * 0.55f / 2
        touch(end - 1f to row.center.y)
        assertThat(gain).isEqualTo(12f)
        assertThat(written).containsExactly(12f)
        touch(end - 1f to row.center.y, (end + middle) / 2 to row.center.y, middle to row.center.y)
        assertThat(gain).isEqualTo(0f)
        assertThat(written).containsExactly(12f, 0f).inOrder()
        // A finger that scrolls the page up over the slider leaves it alone.
        touch(end - 1f to row.center.y, end - 1f to row.center.y - 150f, end - 1f to row.center.y - 300f)
        assertThat(gain).isEqualTo(0f)
    }

    @Test fun `a finger seeks and a touch on hidden controls only shows them`() {
        val pressed = mutableListOf<TvControl>()
        val places = mutableListOf<Long>()
        val state = MusicPlayerState(current = tracks[0], queue = tracks, currentIndex = 0, isPlaying = true)
        show(light = false) {
            CompositionLocalProvider(LocalTvTouch provides true) {
                TvPlayerLayout(
                    state, MutableStateFlow(PlaybackProgressState(73_000L, 200_000L)), liked = false, panel = null, notice = null,
                    onSeek = { places += it }, onControl = { pressed += it },
                ) {}
            }
        }
        save("47-player-touch")
        val density = activity.resources.displayMetrics.density
        val centre = activity.window.decorView.width / 2f
        val bottom = activity.window.decorView.height.toFloat()
        // Up from the edge: 24 dp, the 18 dp hint, a 6 dp gap, the 68 dp button, a gap, the 36 dp seek bar.
        val play = centre to bottom - 82 * density
        ambient("48-ambient-touch")
        touch(play)
        assertThat(pressed).isEmpty()
        touch(play)
        assertThat(pressed).containsExactly(TvControl.PLAY)
        val bar = bottom - 140 * density
        touch(centre - 300f to bar, centre - 100f to bar, centre to bar)
        // The two times beside the bar are about as wide as each other, so its middle is near the screen's.
        assertThat(places).hasSize(1)
        assertThat(places.single()).isIn(com.google.common.collect.Range.closed(95_000L, 105_000L))
    }

    @Test fun `a finger gets a back button on every page but Home`() {
        var back = 0
        fun open(route: String, menuPage: Boolean) {
            show(light = false) {
                CompositionLocalProvider(LocalTvTouch provides true) {
                    androidx.activity.compose.BackHandler { back++ }
                    TvShell(route, tracks[2], true, menuPage, { opened += it }) { TvFocusScope { TvMessage("Nothing here") {} } }
                }
            }
            val density = activity.resources.displayMetrics.density
            touch(50 * density to 49 * density)
        }
        open(Screen.MainShell.route, menuPage = true)
        assertThat(back to opened).isEqualTo(0 to emptyList<String>())
        // From a page of the menu it goes Home, from a page opened on top of one it goes back.
        open(Screen.Settings.route, menuPage = true)
        assertThat(back to opened).isEqualTo(0 to listOf(Screen.MainShell.route))
        save("49-settings-touch")
        open(Screen.MainShell.route, menuPage = false)
        assertThat(back to opened).isEqualTo(1 to listOf(Screen.MainShell.route))
    }

    @Test fun `long title on a focused card`() = page("31-card-long-title") {
        TvCard("A very long song title that cannot fit on one card", "Nova Reyes", "https://art.test/1", {})
    }

    @Test fun browsingStates() {
        val actions = TvSearchActions({}, {}, {}, {}, {}, {}, {}, {}, {})
        page("32-search-empty", route = Screen.Search.createRoute()) {
            TvSearchLayout(SearchUiState("zzzz", SearchTab.TRACKS, SearchStatus.EMPTY), null, actions)
        }
        page("33-album-numbers", fullScreen = true, route = Screen.Playlist.route) {
            TvDetailLayout("Coastlines", "Nova Reyes · 2026 · 12 songs", "https://art.test/0", {}, emptyList()) {
                tracks.forEachIndexed { index, track -> item { TvDetailTrack(index + 1, track, {}, durationMs = 214_000L) } }
            }
        }
        page("34-identify-listening", route = "tv_explore") { TvRecognitionLayout("Listening…", true, null, null, null, {}, {}, null, null) }
    }

    @Test fun soundPages() {
        val vm = mockk<SettingsViewModel>(relaxed = true)
        every { vm.uiState } returns MutableStateFlow(SettingsScreenState())
        every { vm.misc } returns MutableStateFlow(MiscSettings(spatialisation = true, crossfadeEnabled = true))
        every { vm.loudness } returns MutableStateFlow(LoudnessSettings())
        every { vm.equalizer } returns MutableStateFlow(EqualizerSettings(enabled = true))
        val auto = mockk<AutoEqViewModel>(relaxed = true)
        every { auto.enabled } returns MutableStateFlow(false)
        page("40-sound", route = Screen.Settings.route) { TvAudioSettingsScreen({}, vm, auto) }
        press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)
        save("41-equalizer")
    }

    @Test fun homeSections() {
        val vm = mockk<HomeSectionsViewModel>(relaxed = true)
        every { vm.uiState } returns MutableStateFlow(HomeSectionsViewModel.UiState(isLoaded = true))
        page("42-home-sections", route = Screen.Settings.route) { TvHomeSectionsScreen(vm) }
    }

    @Test fun updateAndAccount() {
        val info = UpdateInfo(
            isUpdateAvailable = true, latestVersion = "5.4", currentVersion = "5.3", downloadFileName = "tv.apk", downloadDigest = "x", releaseNotes = "## New\n- Faster start",
        )
        var offered by androidx.compose.runtime.mutableStateOf(false)
        page(null) {
            TvButton("Page", { offered = true })
            if (offered) TvUpdatePrompt(info, {}, {}, {})
        }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        save("46-update-offer")
        page("43-update-download", route = Screen.Settings.route) { TvUpdateLayout(info.copy(downloadProgress = 42), {}, {}, {}) }
        page("44-update-failed", route = Screen.Settings.route) { TvUpdateLayout(info.copy(installError = "The download stopped."), {}, {}, {}) }
        page("45-account-error", route = Screen.Settings.route) {
            TvYouTubeAccountLayout("Sign in to see your playlists.", false, false, "That sign-in has expired.", "", {}, {}, {}, {}, {})
        }
    }

    @Test fun addonsFromPhone() {
        var shown by androidx.compose.runtime.mutableStateOf(false)
        page(null) {
            TvButton("Page", { shown = true })
            if (shown) TvPhoneAddonsDialog({ shown = false }, collect = { null }) {}
        }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        save("47-addons-from-phone")
    }

    @Test fun loading() {
        page("26-loading-home") { TvLoading("Loading music", TvLoadingShape.SHELVES) }
        page("27-loading-album") { TvLoading("Loading album", TvLoadingShape.DETAIL) }
    }

    @Test fun `seeking stays inside the song`() {
        assertThat(tvSeekTarget(4_000L, -10_000L, 200_000L)).isEqualTo(0L)
        assertThat(tvSeekTarget(195_000L, 10_000L, 200_000L)).isEqualTo(200_000L)
        assertThat(tvSeekTarget(50_000L, 10_000L, 200_000L)).isEqualTo(60_000L)
    }

    @Composable
    private fun HomePage() {
        val cards = tracks.map { TvBrowseCard(it.title, it.artist, it.artworkUrl, it) {} }
        TvHomeLayout(
            rows = listOf(
                TvHomeRow("Speed Dial", cards.take(6), "a", TvRowStyle.TILES),
                TvHomeRow("Your mixes", cards.drop(3), "b"),
                TvHomeRow("Quick picks", cards, "c", TvRowStyle.SONGS),
                TvHomeRow("Top artists", cards.map { it.copy(title = it.subtitle.orEmpty(), subtitle = null) }, "d", TvRowStyle.CIRCLES),
            ),
            chips = listOf("Energize", "Relax", "Focus", "Commute").map { HomeChip(it) }, selectedChip = null,
            status = null, error = null, onChip = {}, onRadio = {}, onRefresh = {}, onMore = null,
        )
    }

    private fun androidx.compose.foundation.lazy.LazyListScope.songRows() = tracks.forEach { track ->
        item { TvTrackRow(track.title, track.artist, track.artworkUrl, {}, onHold = {}) }
    }

    private fun player(name: String, panel: TvPanel?, light: Boolean = false) {
        val state = MusicPlayerState(
            current = tracks[0], queue = tracks, currentIndex = 0, isPlaying = true, shuffleEnabled = true,
            audioCodec = "FLAC", samplingRateKHz = 96.0, sourceLabel = "Your mixes",
        )
        val progress = MutableStateFlow(PlaybackProgressState(73_000L, 214_000L))
        val lyrics = LyricsUiState.Success(
            listOf(
                "The harbor lights are calling low", "I left my coat beside the door", "And every wave that comes and goes",
                "Remembers what we waited for", "So hold me till the morning breaks", "Hold me till the tide is still", "We'll count the stars the water takes",
            ).mapIndexed { index, text ->
                val start = 50_000L + index * 8_000L
                LyricLine(start, text = text, syllables = text.split(' ').mapIndexed { word, it -> LyricSyllable(start + word * 1_200L, 1_100L, it) })
            },
            isSynced = true,
        )
        show(light) {
            TvFocusScope(fullScreen = true) {
                TvPlayerLayout(state, progress, liked = true, panel = panel, notice = null, onSeek = {}, onControl = {}) { shown ->
                    if (shown == TvPanel.QUEUE) TvPlayerQueue(state, mockk<MusicPlayer>(relaxed = true))
                    else TvLyricsList(lyrics, progress, 0L, 1f, false, LyricsStyle.WAVE.toThemeSpec(), null, null, large = shown == TvPanel.LYRICS_FULL) {}
                }
            }
        }
        save(name)
    }

    private fun page(name: String?, menu: Boolean = true, fullScreen: Boolean = false, route: String = Screen.MainShell.route, content: @Composable () -> Unit) {
        show(light = false) { TvShell(route, tracks[2], menu, menu, { opened += it }) { TvFocusScope(fullScreen, content) } }
        repeat(40) { if (focusLog.last().contains("true")) return@repeat; Thread.sleep(50); idle(50) }
        if (name != null) save(name)
        assertWithMessage("something is focused on ${name ?: route}: $focusLog").that(focusLog.last()).contains("true")
    }

    private fun show(light: Boolean, content: @Composable () -> Unit) {
        close()
        focusLog.clear()
        covers.set(0)
        // The default is a frame every millisecond, which makes an endless animation take minutes.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val built = Robolectric.buildActivity(ComponentActivity::class.java)
        controller = built
        activity.setTheme(android.R.style.Theme_Material_NoActionBar_Fullscreen)
        built.setup()
        val dark = Md3SchemeBuilder.buildLastWaveDarkScheme(amoled = false)
        val theme = ThemeUiState(
            darkColorScheme = dark, lightColorScheme = Md3SchemeBuilder.buildMonochromeLightScheme(),
            themeMode = if (light) ThemeMode.LIGHT else ThemeMode.DARK, colorScheme = dark, amoled = false,
            mode = AccentMode.MANUAL, accentColorHex = "#C9FB00", isLastWaveTheme = true,
        )
        activity.setContent {
            LastWaveTheme(theme) {
                MaterialTheme(tvColors(MaterialTheme.colorScheme), MaterialTheme.shapes, tvTypography()) {
                    val input = LocalInputModeManager.current
                    Surface(Modifier.fillMaxSize().onFocusChanged { focusLog += "${android.os.SystemClock.uptimeMillis()} ${it.hasFocus} ${input.inputMode}" }, color = MaterialTheme.colorScheme.background, content = content)
                }
            }
        }
        idle(1_500)
    }

    /** The controls hide after a real delay, then fade on the test's clock. */
    private fun ambient(name: String) {
        repeat(80) { Thread.sleep(100); idle(20) }
        idle(4_000)
        save(name)
    }

    /** One step per frame: a paused choreographer draws at most one frame each time the clock moves. */
    private fun idle(ms: Long) = repeat((ms / 16 + 1).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }

    private fun topView(): View = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView ?: activity.window.decorView

    private fun key(action: Int, code: Int, repeat: Int = 0) {
        val now = android.os.SystemClock.uptimeMillis()
        topView().dispatchKeyEvent(KeyEvent(now, now, action, code, repeat))
        idle(50)
    }

    private fun press(vararg codes: Int) {
        codes.forEach { key(KeyEvent.ACTION_DOWN, it); key(KeyEvent.ACTION_UP, it) }
        idle(1_000)
    }

    /** A finger goes down at the first place, along the others, and lifts at the last. */
    private fun touch(vararg places: Pair<Float, Float>) {
        val start = android.os.SystemClock.uptimeMillis()
        fun send(action: Int, place: Pair<Float, Float>) {
            val event = MotionEvent.obtain(start, android.os.SystemClock.uptimeMillis(), action, place.first, place.second, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            topView().dispatchTouchEvent(event)
            event.recycle()
            idle(50)
        }
        send(MotionEvent.ACTION_DOWN, places.first())
        places.drop(1).forEach { send(MotionEvent.ACTION_MOVE, it) }
        send(MotionEvent.ACTION_UP, places.last())
        idle(1_000)
    }

    private fun save(name: String) {
        // Covers load on real threads, then fade in on the test's clock.
        var seen = -1
        for (round in 1..20) {
            Thread.sleep(80)
            idle(150)
            if (round >= 5 && round % 4 == 0) { if (covers.get() in 1..seen) break else seen = covers.get() }
        }
        val root = activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // A cover starts to fade in when it is first drawn, and only this draws.
        root.draw(canvas)
        topView().draw(canvas)
        idle(400)
        root.draw(canvas)
        if (topView() !== root) {
            canvas.drawColor(0x99000000.toInt())
            topView().draw(canvas)
        }
        val file = File("build/tv-screenshots/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun fakeCover(seed: String): Bitmap {
        val random = Random(seed.hashCode() * 31)
        val hue = random.nextFloat() * 360f
        fun shade(shift: Float, s: Float, v: Float) = android.graphics.Color.HSVToColor(floatArrayOf((hue + shift) % 360f, s, v))
        val bitmap = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 400f, 400f, shade(0f, 0.75f, 0.9f), shade(70f, 0.8f, 0.35f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, 400f, 400f, paint)
        paint.shader = null
        repeat(3) {
            paint.color = shade(150f + it * 30f, 0.5f, 0.95f)
            paint.alpha = 150
            canvas.drawCircle(random.nextFloat() * 400f, random.nextFloat() * 400f, 50f + random.nextFloat() * 90f, paint)
        }
        return bitmap
    }
}
