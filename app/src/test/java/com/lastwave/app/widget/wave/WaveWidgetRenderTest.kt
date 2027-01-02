package com.lastwave.app.widget.wave

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.os.Parcel
import android.util.SizeF
import android.view.View
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.ViewFlipper
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.lastwave.app.R
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricSyllable
import com.lastwave.app.data.lyrics.VocalRole
import java.io.File
import java.time.Duration
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.util.ReflectionHelpers

/** Draws every Wave widget at real launcher sizes into build/wave-widgets. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class WaveWidgetRenderTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val density = context.resources.displayMetrics.density

    private val sizes = mapOf(
        WaveWidgetKind.STRIP to listOf(SizeF(180f, 72f), SizeF(250f, 48f), SizeF(300f, 72f), SizeF(380f, 104f)),
        WaveWidgetKind.GLASS to listOf(SizeF(110f, 110f), SizeF(160f, 160f), SizeF(180f, 220f), SizeF(300f, 180f)),
        WaveWidgetKind.CIRCULAR to listOf(SizeF(110f, 110f), SizeF(160f, 160f), SizeF(180f, 220f), SizeF(260f, 260f)),
        WaveWidgetKind.LIBRARY to listOf(SizeF(180f, 180f), SizeF(250f, 110f), SizeF(300f, 184f), SizeF(380f, 230f)),
        WaveWidgetKind.LYRICS to listOf(SizeF(180f, 56f), SizeF(250f, 72f), SizeF(300f, 130f), SizeF(380f, 184f), SizeF(220f, 260f)),
    )

    @Before
    fun startSinging() = sing(words("And every light is singing now", 74_000, 2_400),
        words("The city hums along", 77_000, 2_000))

    @After
    fun stopSinging() {
        // Its state outlives a test, and widget 7 may still show its buttons.
        if (!WaveLyrics.lyricsShown(7, playing)) WaveLyrics.toggleControls(7)
        WaveLyrics.song.value = null
    }

    private fun words(text: String, start: Long, length: Long, role: VocalRole = VocalRole.LEAD_LEFT): LyricLine {
        val tokens = text.split(' ')
        val each = length / tokens.size
        return LyricLine(start, length, text, tokens.mapIndexed { i, word -> LyricSyllable(start + i * each, each, word) }, role = role)
    }

    private fun sing(vararg lines: LyricLine, at: Long = 75_000) {
        WaveLyrics.song.value = WaveLyrics.Song("video:1", WaveLyricSheet.of(lines.toList())!!)
        WaveLyrics.setClock(at, 1f)
    }

    private val playing = WaveWidgetState(
        trackId = "video:1", title = "Midnight Current", artist = "LastWave Radio", isPlaying = true, isLiked = true,
        positionMs = 75_000, durationMs = 222_000, shuffleEnabled = true, updatedAtEpochMs = System.currentTimeMillis(),
        nextTracks = (1..4).map { WaveQueueTrack("next:$it", it, "Next $it", "Artist") },
        recentTracks = (1..4).map { WaveQueueTrack("recent:$it", -1, "Recent $it", "Artist") },
    )

    private fun cover(from: Int, to: Int, size: Int = 384): Bitmap =
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), from, to, Shader.TileMode.CLAMP)
            val canvas = Canvas(it)
            canvas.drawPaint(paint)
            paint.shader = null
            paint.color = 0xCCFFFFFF.toInt()
            canvas.drawCircle(size * 0.62f, size * 0.36f, size * 0.18f, paint)
        }

    private fun art(from: Int, to: Int) = cover(from, to).let { square ->
        WaveWidgetArt.Result(
            art = square,
            backdrop = Bitmap.createScaledBitmap(square, 192, 192, true),
            colors = WaveWidgetColors.derive(from, dark = true),
            recentArt = (1..4).associate { "recent:$it" to cover(Color.rgb(60 * it, 90, 160), to, 144) },
            nextArt = (1..4).associate { "next:$it" to cover(Color.rgb(200, 50 * it, 70), from, 144) },
        )
    }

    private val emptyArt = WaveWidgetArt.Result(null, null, null)

    private fun render(kind: WaveWidgetKind, state: WaveWidgetState, art: WaveWidgetArt.Result, size: SizeF): View {
        val view = WaveWidgetViews.buildSize(context, 7, kind, state, art, size).apply(context, FrameLayout(context))
        view.measure(
            View.MeasureSpec.makeMeasureSpec((size.width * density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((size.height * density).toInt(), View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        return view
    }

    private fun drawSheet(name: String) {
        val looks = listOf(
            playing to art(0xFFE0567A.toInt(), 0xFF2B2F77.toInt()),
            playing.copy(isPlaying = false, isLiked = false, shuffleEnabled = false,
                title = "A Very Long Song Title That Cannot Possibly Fit (Extended Remix)") to
                art(0xFFF5E8D0.toInt(), 0xFF9ED8C6.toInt()),
            WaveWidgetState() to emptyArt,
        )
        sizes.forEach { (kind, all) ->
            val gap = (12 * density).toInt()
            val columnWidth = (all.maxOf { it.width } * density).toInt() + gap
            val height = all.sumOf { (it.height * density).toInt() + gap } + gap
            val sheet = Bitmap.createBitmap(columnWidth * looks.size + gap, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sheet).apply { drawColor(0xFF6C8FA8.toInt()) }
            looks.forEachIndexed { column, (state, art) ->
                var top = gap
                all.forEach { size ->
                    val view = render(kind, state, art, size)
                    canvas.save()
                    canvas.translate((gap + column * columnWidth).toFloat(), top.toFloat())
                    view.draw(canvas)
                    canvas.restore()
                    top += view.height + gap
                    assertTextFits(view, "$name $kind ${size.width}x${size.height} look $column")
                }
            }
            val file = File("build/wave-widgets/$name-${kind.name.lowercase()}.png").apply { parentFile!!.mkdirs() }
            file.outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun assertTextFits(root: View, where: String) {
        root.findViewById<View>(R.id.wave_controls)?.let {
            val parent = it.parent as View
            assertWithMessage("$where: the buttons are cut off").that(it.bottom)
                .isAtMost(parent.height - parent.paddingBottom)
        }
        listOf(R.id.wave_title, R.id.wave_artist, R.id.wave_time, R.id.wave_playlist_label,
            R.id.wave_recent_empty, R.id.wave_next_empty, R.id.wave_lyric_song, R.id.wave_lyric_next).forEach { id ->
            // Text inside a hidden row is never laid out.
            val text = root.findViewById<TextView>(id)
                ?.takeIf { it.visibility == View.VISIBLE && it.layout != null } ?: return@forEach
            val name = context.resources.getResourceEntryName(id)
            assertWithMessage("$where: $name is cut off").that(text.height).isAtLeast(text.layout.height)
            val parent = text.parent as View
            assertWithMessage("$where: $name leaves its box").that(text.bottom).isAtMost(parent.height)
            assertWithMessage("$where: $name leaves its box").that(text.top).isAtLeast(0)
        }
        root.findViewById<TextView>(R.id.wave_lyric_frame)?.takeIf { it.layout != null }?.let {
            val rows = minOf(it.layout.lineCount, it.maxLines)
            assertWithMessage("$where: the lyric is cut off").that(it.layout.getLineTop(rows)).isAtMost(it.height)
        }
    }

    @Test
    fun karaoke_filmStrip() {
        val size = SizeF(300f, 130f)
        val art = art(0xFFE0567A.toInt(), 0xFF2B2F77.toInt())
        val long = "This is a really long line that somebody sings very quickly without ever stopping to take a single breath " +
            "because the songwriter had far too many words left over"
        val songs = listOf(
            words("And every light is singing now", 10_000, 2_400),
            words("Second voice answers from the right", 10_000, 2_400, VocalRole.DUET_RIGHT),
            words("كل الأضواء تغني الآن معنا", 10_000, 2_400),
            words("夜 の 光 が 歌 っ て い る", 10_000, 2_400),
            words(long, 10_000, 2_400),
        )
        val moments = listOf(3_000L, 10_400L, 11_200L, 12_300L)
        val gap = (10 * density).toInt()
        val sheet = Bitmap.createBitmap(((300 * density).toInt() + gap) * moments.size, ((130 * density).toInt() + gap) * songs.size,
            Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet).apply { drawColor(0xFF6C8FA8.toInt()) }
        songs.forEachIndexed { row, line ->
            moments.forEachIndexed { column, at ->
                sing(line, words("The city hums along", 14_000, 2_000), at = at)
                val view = render(WaveWidgetKind.LYRICS, playing, art, size)
                assertTextFits(view, "karaoke row $row at $at")
                canvas.save()
                canvas.translate(column * (view.width + gap).toFloat(), row * (view.height + gap).toFloat())
                view.draw(canvas)
                canvas.restore()
            }
        }
        File("build/wave-widgets/karaoke-film.png").apply { parentFile!!.mkdirs() }.outputStream()
            .use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun flipper() = render(WaveWidgetKind.LYRICS, playing, emptyArt, SizeF(300f, 130f))
        .findViewById<ViewFlipper>(R.id.wave_lyric_flipper)

    @Test
    fun karaoke_playsOnlyWhileWordsAreSung() {
        assertThat(flipper().childCount).isGreaterThan(25)

        sing(words("All done", 74_000, 500), at = 75_000)
        assertThat(flipper().childCount).isEqualTo(1)

        // No word timings: the whole line lights up at once.
        sing(LyricLine(74_000, 4_000, "Whole line"), at = 75_000)
        assertThat(flipper().childCount).isEqualTo(1)
    }

    @Test
    fun karaoke_longLineWithoutWordTimesTurnsItsPages() {
        val text = (1..60).joinToString(" ") { "word$it" }
        sing(LyricLine(74_000, 3_000, text), at = 74_000)

        val pages = flipper().let { flipper -> (0 until flipper.childCount).map { (flipper.getChildAt(it) as TextView).text.toString() } }

        assertThat(pages.first()).startsWith("word1 ")
        // Two frames before the line ends, 200 ms each.
        assertThat(pages[13]).endsWith("word60")
        assertThat(pages[13]).doesNotContain("word1 ")
    }

    @Test
    fun karaoke_keepsTheTextOffTheCoverOnRightToLeftPhones() {
        val size = SizeF(300f, 130f)
        val view = WaveWidgetViews.buildSize(context, 7, WaveWidgetKind.LYRICS, playing, art(Color.RED, Color.BLUE), size)
            .apply(context, FrameLayout(context))
        view.layoutDirection = View.LAYOUT_DIRECTION_RTL
        view.measure(
            View.MeasureSpec.makeMeasureSpec((size.width * density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((size.height * density).toInt(), View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)

        assertThat(view.findViewById<View>(R.id.wave_lyric_cover).left).isEqualTo(0)
        assertThat(view.findViewById<View>(R.id.wave_lyric_side).left).isGreaterThan((100 * density).toInt())
    }

    @Test
    fun karaoke_oneUpdateStaysFarBelowWhatAndroidCanDeliver() {
        val parcel = Parcel.obtain()
        try {
            val line = WaveLyrics.sheetFor(playing)!!.let { it.lines[it.indexAt(75_000)] }
            // The pictures travel outside of this limit.
            WaveLyricViews.line(context, line, 75_000, 1f, 170f, 60f, 24f).writeToParcel(parcel, 0)
            println("karaoke update: ${parcel.dataSize()} bytes")
            // The limit is 1 MB, shared by every size the launcher asks for.
            assertThat(parcel.dataSize()).isLessThan(60_000)
        } finally {
            parcel.recycle()
        }
    }

    @Test
    fun karaoke_tapShowsTheButtonsForAWhile() {
        fun shown(id: Int) = render(WaveWidgetKind.LYRICS, playing, emptyArt, SizeF(300f, 130f)).findViewById<View>(id).visibility == View.VISIBLE
        assertThat(shown(R.id.wave_lyric_panel)).isTrue()
        assertThat(shown(R.id.wave_controls)).isFalse()

        WaveLyrics.toggleControls(7)
        assertThat(shown(R.id.wave_controls)).isTrue()
        assertThat(WaveLyrics.lyricsShown(8, playing)).isTrue()

        ShadowSystemClock.advanceBy(Duration.ofMillis(WaveLyrics.CONTROLS_MS + 1))
        assertThat(shown(R.id.wave_lyric_panel)).isTrue()
    }

    @Test
    fun karaoke_showsTheButtonsWhenThereIsNothingToFollow() {
        assertThat(WaveLyrics.lyricsShown(7, playing.copy(isPlaying = false))).isFalse()
        assertThat(WaveLyrics.lyricsShown(7, playing.copy(trackId = "video:2"))).isFalse()
    }

    @Test
    fun everySize_drawsWithoutCuttingText() = drawSheet("normal")

    @Test
    fun largeFont_drawsWithoutCuttingText() {
        RuntimeEnvironment.setFontScale(1.5f)
        drawSheet("large-font")
    }

    @Test
    fun glass_dropsTheOldCoverWhenTheNextTrackHasNone() {
        val size = SizeF(160f, 160f)
        val view = render(WaveWidgetKind.GLASS, playing, art(Color.RED, Color.BLUE), size)
        val surface = view.findViewById<ImageView>(R.id.wave_surface_image)
        assertThat(surface.drawable).isInstanceOf(BitmapDrawable::class.java)

        WaveWidgetViews.buildSize(context, 7, WaveWidgetKind.GLASS, playing.copy(trackId = "video:2"), emptyArt, size)
            .reapply(context, view)

        assertThat(surface.drawable).isNotInstanceOf(BitmapDrawable::class.java)
    }

    @Test
    fun strip_marksShuffleOnAndDropsItWhenTooNarrow() {
        val art = art(Color.RED, Color.BLUE)
        fun shuffle(state: WaveWidgetState, width: Float) =
            render(WaveWidgetKind.STRIP, state, art, SizeF(width, 72f)).findViewById<View>(R.id.wave_shuffle)

        assertThat(shuffle(playing, 300f).background).isNotNull()
        assertThat(shuffle(playing.copy(shuffleEnabled = false), 300f).background).isNull()
        assertThat(shuffle(playing, 180f).visibility).isEqualTo(View.GONE)
    }

    @Test
    fun strip_shuffleHighlightLeavesTheIconSizeAlone() {
        val art = art(Color.RED, Color.BLUE)
        val size = SizeF(300f, 72f)
        val shuffle = render(WaveWidgetKind.STRIP, playing, art, size).findViewById<View>(R.id.wave_shuffle)

        assertThat(shuffle.paddingTop).isEqualTo(0)
    }

    @Test
    fun library_showsTheTotalTimeWhilePlaying() {
        val time = render(WaveWidgetKind.LIBRARY, playing, emptyArt, SizeF(300f, 184f))
            .findViewById<Chronometer>(R.id.wave_time)

        assertThat(time.text.toString()).endsWith(" / 03:42")
        assertThat(time.format).isEqualTo("%s / 03:42")
    }

    @Test
    fun library_onlyLetsTheLauncherCountAtNormalSpeed() {
        val size = SizeF(300f, 184f)
        fun counting(speed: Float): Boolean {
            val view = render(WaveWidgetKind.LIBRARY, playing.copy(speed = speed), emptyArt, size)
            // Chronometer has no getter for it.
            return ReflectionHelpers.getField(view.findViewById<Chronometer>(R.id.wave_time), "mStarted")
        }
        assertThat(counting(1f)).isTrue()
        assertThat(counting(2f)).isFalse()
    }

    @Test
    fun library_keepsItsPlaylistAfterARestoreSwapsTheIds() {
        val drive = WavePlaylistShortcut("user:4", "Night drive")
        val gym = WavePlaylistShortcut("user:5", "Gym")
        WaveWidgetState.saveShortcut(context, 21, drive)
        WaveWidgetState.saveShortcut(context, 22, gym)

        WaveLibraryWidgetProvider().onRestored(context, intArrayOf(21, 22), intArrayOf(22, 23))

        assertThat(WaveWidgetState.shortcut(context, 22)).isEqualTo(drive)
        assertThat(WaveWidgetState.shortcut(context, 23)).isEqualTo(gym)
    }

    @Test
    fun library_showsThePlaylistChosenForThatWidgetOnly() {
        val size = SizeF(300f, 184f)
        fun label() = render(WaveWidgetKind.LIBRARY, playing, emptyArt, size)
            .findViewById<TextView>(R.id.wave_playlist_label).text.toString()

        WaveWidgetState.saveShortcut(context, 8, WavePlaylistShortcut("user:3", "Other widget"))
        assertThat(label()).isEqualTo(context.getString(R.string.wave_widget_playlist_liked))
        WaveWidgetState.saveShortcut(context, 7, WavePlaylistShortcut("user:4", "Night drive"))
        assertThat(label()).isEqualTo("Night drive")
    }
}
