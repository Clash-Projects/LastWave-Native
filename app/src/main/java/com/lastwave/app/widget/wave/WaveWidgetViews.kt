package com.lastwave.app.widget.wave

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.format.DateUtils
import android.text.style.ForegroundColorSpan
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.lastwave.app.R

/** Render each launcher orientation using its actual available dimensions. */
object WaveWidgetViews {
    private const val FOREGROUND = Color.WHITE
    private const val SECONDARY = 0xE0FFFFFF.toInt()
    private const val PROGRESS_STEPS = 1_000

    /** Narrower than this, a button is dropped so the rest stay easy to hit. */
    private const val MIN_BUTTON_DP = 26f

    fun build(
        context: Context,
        appWidgetId: Int,
        kind: WaveWidgetKind,
        state: WaveWidgetState,
        art: WaveWidgetArt.Result = WaveWidgetArt.Result(null, null, null),
    ): RemoteViews {
        val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId)
        val fallback = when (kind) {
            WaveWidgetKind.STRIP -> SizeF(300f, 72f)
            WaveWidgetKind.GLASS, WaveWidgetKind.CIRCULAR -> SizeF(160f, 160f)
            WaveWidgetKind.LIBRARY -> SizeF(288f, 144f)
            WaveWidgetKind.LYRICS -> SizeF(300f, 130f)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                ?.filter { it.width.isFinite() && it.height.isFinite() && it.width > 0 && it.height > 0 }
                ?.distinct()?.take(4).orEmpty()
            if (sizes.isNotEmpty()) {
                return RemoteViews(sizes.associateWith { buildSize(context, appWidgetId, kind, state, art, it) })
            }
        }
        fun dimension(key: String, default: Float) =
            options.getInt(key).takeIf { it > 0 }?.toFloat() ?: default
        val portrait = SizeF(
            dimension(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, fallback.width),
            dimension(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, fallback.height),
        )
        val landscape = SizeF(
            dimension(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, portrait.width),
            dimension(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, portrait.height),
        )
        return RemoteViews(
            buildSize(context, appWidgetId, kind, state, art, landscape),
            buildSize(context, appWidgetId, kind, state, art, portrait),
        )
    }

    internal fun buildSize(
        context: Context,
        widgetId: Int,
        kind: WaveWidgetKind,
        state: WaveWidgetState,
        art: WaveWidgetArt.Result,
        size: SizeF,
    ): RemoteViews {
        val layout = if (kind == WaveWidgetKind.CIRCULAR && minOf(size.width, size.height) < 145f) {
            R.layout.widget_wave_circular_compact
        } else {
            kind.layoutRes
        }
        val views = RemoteViews(context.packageName, layout)
        val accent = (art.colors ?: WaveWidgetColors.derive(0xFF555466.toInt(), dark = true)).accent
        views.setOnClickPendingIntent(R.id.wave_widget_root, WaveWidgetActions.openPending(context, widgetId))
        views.setTextViewText(R.id.wave_title, state.title.takeIf { state.hasTrack }
            ?: context.getString(R.string.wave_widget_nothing_playing))
        views.setTextColor(R.id.wave_title, FOREGROUND)
        views.setTextViewText(R.id.wave_artist, if (state.hasTrack) state.artist
            else context.getString(R.string.wave_widget_tap_to_open))
        views.setTextColor(R.id.wave_artist, SECONDARY)
        bindControls(context, views, widgetId, kind, state)

        when (kind) {
            WaveWidgetKind.STRIP -> bindStrip(context, views, state, art, accent, size)
            WaveWidgetKind.GLASS -> {
                // The launcher reuses the inflated view, so the plain surface has to be set too:
                // skipping it left the previous song's cover behind a track without one.
                art.backdrop?.let {
                    views.setImageViewBitmap(R.id.wave_surface_image, WaveWidgetGraphics.glassSurface(
                        it, accent, size.width, size.height, cornerDp(context, size),
                        // Text, progress and buttons fill the lowest 108dp.
                        textTop = 1f - 108f / size.height))
                } ?: views.setImageViewResource(R.id.wave_surface_image, R.drawable.wave_widget_glass_surface)
                setProgress(views, state)
                fitExtras(views, size.width - 16f, playWeight = 1.5f)
                // Everything but the two text lines takes 76dp; a line is about 1.3 times its text size.
                val textRoom = (size.height - 76f) / 1.3f
                textSize(context, views, R.id.wave_title, if (size.height < 145) 14f else 18f,
                    minOf(size.height * 0.16f, textRoom * 0.56f))
                textSize(context, views, R.id.wave_artist, if (size.height < 145) 11f else 13f,
                    minOf(size.height * 0.12f, textRoom * 0.44f))
                // The title reaches the logo's corner on a short widget.
                views.setViewVisibility(R.id.wave_logo, if (size.height < 145) View.GONE else View.VISIBLE)
                bindPlayButton(views, accent)
            }
            WaveWidgetKind.CIRCULAR -> {
                val side = minOf(size.width, size.height)
                // Keep the artwork, wave ring and controls together on rectangular launcher cells.
                views.setViewPadding(R.id.wave_widget_root,
                    dp(context, (size.width - side) / 2), dp(context, (size.height - side) / 2),
                    dp(context, (size.width - side) / 2), dp(context, (size.height - side) / 2))
                val compact = layout == R.layout.widget_wave_circular_compact
                views.setImageViewBitmap(R.id.wave_surface_image, WaveWidgetGraphics.circular(
                    art.art, accent, state.progressAt(), dp(context, side).coerceIn(256, 640),
                    // Where the title starts above the buttons in each layout.
                    textTop = 1f - (if (compact) 72f else 106f) / side))
                textSize(context, views, R.id.wave_title, if (compact) 12f else 15f, side * 0.12f)
                textSize(context, views, R.id.wave_artist, 12f, side * 0.1f)
                views.setViewVisibility(R.id.wave_artist, if (compact) View.GONE else View.VISIBLE)
                views.setInt(R.id.wave_play_background, "setColorFilter", WaveColorMath.stripBackground(accent))
            }
            WaveWidgetKind.LIBRARY -> {
                bindPlayButton(views, accent)
                bindLibrary(context, views, widgetId, state, art, accent, size)
            }
            WaveWidgetKind.LYRICS -> {
                bindPlayButton(views, accent)
                bindLyrics(context, views, widgetId, state, art, accent, size)
            }
        }
        return views
    }

    private fun bindControls(
        context: Context, views: RemoteViews, widgetId: Int, kind: WaveWidgetKind, state: WaveWidgetState,
    ) {
        val bindings = listOf(
            Triple(R.id.wave_previous, R.id.wave_previous_icon, WaveWidgetActions.ACTION_PREVIOUS),
            Triple(R.id.wave_play, R.id.wave_play_icon, WaveWidgetActions.ACTION_TOGGLE),
            Triple(R.id.wave_next, R.id.wave_next_icon, WaveWidgetActions.ACTION_NEXT),
        )
        bindings.forEach { (view, icon, action) ->
            views.setOnClickPendingIntent(view, WaveWidgetActions.pending(context, widgetId, action))
            views.setInt(icon, "setColorFilter", FOREGROUND)
        }
        views.setImageViewResource(R.id.wave_play_icon,
            if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
        views.setCharSequence(R.id.wave_play, "setContentDescription",
            context.getString(if (state.isPlaying) R.string.wave_widget_pause else R.string.wave_widget_play))
        if (kind != WaveWidgetKind.CIRCULAR) {
            views.setImageViewResource(R.id.wave_like_icon,
                if (state.isLiked) R.drawable.ic_wave_widget_favorite_filled else R.drawable.ic_wave_widget_favorite)
            views.setInt(R.id.wave_like_icon, "setColorFilter", FOREGROUND)
            views.setCharSequence(R.id.wave_like, "setContentDescription",
                context.getString(if (state.isLiked) R.string.wave_widget_unlike else R.string.wave_widget_like))
            views.setOnClickPendingIntent(R.id.wave_like,
                WaveWidgetActions.pending(context, widgetId, WaveWidgetActions.ACTION_LIKE))
        }
        if (kind == WaveWidgetKind.STRIP || kind == WaveWidgetKind.GLASS) {
            // The shuffle glyph has no filled twin, so "on" is a highlight behind it.
            views.setInt(R.id.wave_shuffle, "setBackgroundResource",
                if (state.shuffleEnabled) R.drawable.wave_widget_control_on else 0)
            views.setInt(R.id.wave_shuffle_icon, "setColorFilter", FOREGROUND)
            views.setCharSequence(R.id.wave_shuffle, "setContentDescription",
                context.getString(if (state.shuffleEnabled) R.string.wave_widget_shuffle_on
                    else R.string.wave_widget_shuffle))
            views.setOnClickPendingIntent(R.id.wave_shuffle,
                WaveWidgetActions.pending(context, widgetId, WaveWidgetActions.ACTION_SHUFFLE))
        }
    }

    private fun bindPlayButton(views: RemoteViews, accent: Int) {
        views.setImageViewBitmap(R.id.wave_play_background, WaveWidgetGraphics.playButton(accent))
        views.setInt(R.id.wave_play_icon, "setColorFilter", 0xFF171629.toInt())
    }

    private fun bindStrip(
        context: Context, views: RemoteViews, state: WaveWidgetState,
        art: WaveWidgetArt.Result, accent: Int, size: SizeF,
    ) {
        val tone = WaveColorMath.stripBackground(accent)
        val corner = cornerDp(context, size)
        // Cover-art gradient surface; the launcher measures a real square cover beside the controls.
        views.setImageViewBitmap(R.id.wave_surface_image,
            WaveWidgetGraphics.coverSurface(art.art, tone, size.width, size.height, corner))
        views.setImageViewBitmap(R.id.wave_art, WaveWidgetGraphics.stripArtwork(art.art, tone, corner / size.height))
        val content = (size.width - size.height).coerceAtLeast(0f)
        val slotWidth = content / (3 + fitExtras(views, content, playWeight = 1f))
        // Matches the 0.42 / 0.58 split in the layout, less the 7dp kept for the progress line.
        val textHeight = size.height * 0.42f
        val controlHeight = size.height * 0.58f - 7f
        // Material icons carry built-in padding inside their 24dp box, so they are
        // given a larger box than the old edge-to-edge glyphs to read at the same weight.
        val mainIconSide = minOf(size.height * 0.44f, controlHeight, slotWidth * 0.92f)
        val edgeIconSide = minOf(size.height * 0.34f, controlHeight * 0.8f, slotWidth * 0.8f)
        fun fitIcon(id: Int, iconSide: Float) {
            val horizontal = dp(context, (slotWidth - iconSide).coerceAtLeast(0f) / 2f)
            val vertical = dp(context, (controlHeight - iconSide).coerceAtLeast(0f) / 2f)
            views.setViewPadding(id, horizontal, vertical, horizontal, vertical)
        }
        intArrayOf(R.id.wave_previous_icon, R.id.wave_play_icon, R.id.wave_next_icon)
            .forEach { fitIcon(it, mainIconSide) }
        intArrayOf(R.id.wave_like_icon, R.id.wave_shuffle_icon)
            .forEach { fitIcon(it, edgeIconSide) }
        views.setImageViewResource(R.id.wave_play_icon,
            if (state.isPlaying) R.drawable.ic_wave_strip_pause else R.drawable.ic_wave_strip_play)
        // Two lines need the height; a short strip puts the artist after the title instead.
        val twoLines = size.height >= 76f
        views.setViewVisibility(R.id.wave_artist, if (twoLines) View.VISIBLE else View.GONE)
        if (twoLines) {
            textSize(context, views, R.id.wave_title, size.height * 0.17f, textHeight * 0.45f)
            textSize(context, views, R.id.wave_artist, 12f, textHeight * 0.33f)
        } else {
            textSize(context, views, R.id.wave_title, maxOf(10f, size.height * 0.2f), textHeight * 0.7f)
            if (state.hasTrack && state.artist.isNotBlank()) {
                views.setTextViewText(R.id.wave_title, SpannableStringBuilder(state.title).append(
                    "  ${state.artist}", ForegroundColorSpan(SECONDARY), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE))
            }
        }
        setProgress(views, state)
        views.setViewVisibility(R.id.wave_progress, if (state.hasTrack) View.VISIBLE else View.INVISIBLE)
    }

    private fun bindLibrary(
        context: Context, views: RemoteViews, widgetId: Int, state: WaveWidgetState,
        art: WaveWidgetArt.Result, accent: Int, size: SizeF,
    ) {
        art.art?.let {
            views.setImageViewBitmap(R.id.wave_art, WaveWidgetGraphics.rounded(it))
            views.setImageViewBitmap(R.id.wave_surface_image, WaveWidgetGraphics.coverSurface(
                it, WaveColorMath.stripBackground(accent), size.width, size.height, cornerDp(context, size)))
        } ?: run {
            views.setImageViewResource(R.id.wave_art, R.drawable.wave_widget_art_placeholder)
            views.setImageViewResource(R.id.wave_surface_image, R.drawable.wave_widget_library_surface)
        }
        textSize(context, views, R.id.wave_title, 13f, if (size.height < 130f) 14f else 17f)
        textSize(context, views, R.id.wave_artist, 11f, 14f)
        // On a short widget the time matters more than the artist.
        views.setViewVisibility(R.id.wave_artist, if (size.height >= 150f) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.wave_time, if (size.height >= 130f) View.VISIBLE else View.GONE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && size.height >= 170f) {
            views.setViewLayoutHeight(R.id.wave_library_controls, 48f, TypedValue.COMPLEX_UNIT_DIP)
        }
        // Large system fonts stop growing where the label would lose its end.
        val headerMost = if (size.height < 130f) 13f else 17f
        textSize(context, views, R.id.wave_recent_header, 11f, headerMost)
        textSize(context, views, R.id.wave_next_header, 11f, headerMost)
        textSize(context, views, R.id.wave_time, 11f, size.width * 0.07f)
        textSize(context, views, R.id.wave_playlist_label, 12f, size.width * 0.06f)
        bindClock(views, state)
        // The left column takes 0.45 of what the 8dp gaps leave, split 1 : 1.4 : 1 between the buttons.
        val slot = (size.width - 24f) * 0.45f / 3.4f
        fun padIcon(id: Int, width: Float, most: Float) {
            val side = dp(context, ((width - 26f) / 2f).coerceIn(0f, most))
            views.setViewPadding(id, side, dp(context, most), side, dp(context, most))
        }
        padIcon(R.id.wave_previous_icon, slot, 7f)
        padIcon(R.id.wave_play_icon, slot * 1.4f - 8f, 9f)
        padIcon(R.id.wave_next_icon, slot, 7f)

        views.setOnClickPendingIntent(R.id.wave_search, WaveWidgetActions.searchPending(context, widgetId))
        val shortcut = WaveWidgetState.shortcut(context, widgetId)
        views.setTextViewText(R.id.wave_playlist_label, shortcut.label(context))
        views.setContentDescription(R.id.wave_playlist_shortcut, shortcut.label(context))
        // A narrow widget has room for the playlist's icon or its name, and the name says more.
        val narrow = size.width < 230f
        views.setViewVisibility(R.id.wave_playlist_icon, if (narrow) View.GONE else View.VISIBLE)
        views.setViewPadding(R.id.wave_playlist_shortcut, dp(context, if (narrow) 6f else 10f), 0,
            dp(context, if (narrow) 4f else 8f), 0)
        views.setOnClickPendingIntent(R.id.wave_playlist_shortcut,
            WaveWidgetActions.pending(context, widgetId, WaveWidgetActions.ACTION_PLAYLIST, shortcut.id))

        // The right column takes 0.55 of what the 8dp gaps leave; covers under 34dp are too small to hit.
        val columns = (((size.width - 24f) * 0.55f - 12f) / 34f).toInt().coerceIn(2, 4)
        bindCovers(context, views, state.recentTracks, art.recentArt, columns, R.id.wave_recent_empty,
            intArrayOf(R.id.wave_recent_1, R.id.wave_recent_2, R.id.wave_recent_3, R.id.wave_recent_4)) {
            WaveWidgetActions.pending(context, widgetId, WaveWidgetActions.ACTION_RECENT, it.trackId)
        }
        // One row of large covers beats two rows of tiny ones.
        val showNext = if (size.height >= 172f) View.VISIBLE else View.GONE
        views.setViewVisibility(R.id.wave_next_header, showNext)
        views.setViewVisibility(R.id.wave_next_row, showNext)
        if (showNext == View.VISIBLE) {
            bindCovers(context, views, state.nextTracks, art.nextArt, columns, R.id.wave_next_empty,
                intArrayOf(R.id.wave_next_1, R.id.wave_next_2, R.id.wave_next_3, R.id.wave_next_4)) {
                WaveWidgetActions.pending(context, widgetId, WaveWidgetActions.ACTION_JUMP, it.queueIndex.toString())
            }
        }
    }

    private fun bindLyrics(
        context: Context, views: RemoteViews, widgetId: Int, state: WaveWidgetState,
        art: WaveWidgetArt.Result, accent: Int, size: SizeF,
    ) {
        val cover = when {
            art.art == null -> 0f
            size.height <= size.width * 0.49f -> size.height
            else -> size.width * 0.42f
        }
        views.setImageViewBitmap(R.id.wave_surface_image, WaveWidgetGraphics.lyricSurface(
            art.art, WaveColorMath.stripBackground(accent), size.width, size.height, cornerDp(context, size), cover))
        // The text starts where the cover has nearly faded out.
        val start = maxOf(14f, cover * 0.92f)
        val edge = if (size.height < 76f) 6f else 10f
        views.setViewPadding(R.id.wave_lyric_cover, dp(context, start), 0, 0, 0)
        views.setViewPadding(R.id.wave_lyric_side, 0, dp(context, edge), dp(context, 14f), dp(context, edge))
        val width = size.width - start - 14f
        val showProgress = size.height >= 84f && state.hasTrack
        views.setViewVisibility(R.id.wave_progress, if (showProgress) View.VISIBLE else View.GONE)
        setProgress(views, state)
        val height = size.height - 2 * edge - if (showProgress) 9f else 0f

        val sheet = WaveLyrics.sheetFor(state)
        val showLyrics = WaveLyrics.lyricsShown(widgetId, state)
        views.setViewVisibility(R.id.wave_lyric_panel, if (showLyrics) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.wave_controls, if (showLyrics) View.GONE else View.VISIBLE)
        views.setOnClickPendingIntent(R.id.wave_lyric_tap, if (sheet == null) {
            WaveWidgetActions.openPending(context, widgetId)
        } else {
            WaveWidgetActions.pending(context, widgetId, WaveWidgetActions.ACTION_CONTROLS)
        })

        val titles = if (height >= 84f) View.VISIBLE else View.GONE
        views.setViewVisibility(R.id.wave_title, titles)
        views.setViewVisibility(R.id.wave_artist, titles)
        textSize(context, views, R.id.wave_title, 15f, height * 0.2f)
        textSize(context, views, R.id.wave_artist, 12f, height * 0.15f)
        views.setViewVisibility(R.id.wave_like, if (width >= 150f) View.VISIBLE else View.GONE)

        if (sheet != null && showLyrics) {
            val position = WaveLyrics.positionMs()
            // Before the first line it waits there unlit.
            val index = sheet.indexAt(position).coerceAtLeast(0)
            val line = sheet.lines[index]
            val next = sheet.lines.drop(index + 1).firstOrNull { !it.isBreak }
            val showSong = height >= 84f
            val showNext = height >= 60f && next != null
            views.setViewVisibility(R.id.wave_lyric_song, if (showSong) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.wave_lyric_next, if (showNext) View.VISIBLE else View.GONE)
            views.setTextViewText(R.id.wave_lyric_song,
                listOf(state.title, state.artist).filter(String::isNotBlank).joinToString(" · "))
            views.setTextViewText(R.id.wave_lyric_next, next?.text.orEmpty())
            val songSize = minOf(11f * context.resources.configuration.fontScale, 15f)
            val nextSize = minOf(13f * context.resources.configuration.fontScale, 18f, height * 0.2f)
            views.setTextViewTextSize(R.id.wave_lyric_song, TypedValue.COMPLEX_UNIT_DIP, songSize)
            views.setTextViewTextSize(R.id.wave_lyric_next, TypedValue.COMPLEX_UNIT_DIP, nextSize)
            // A line of text is about 1.3 times its size, plus the 4dp gap in the layout.
            val room = height - (if (showSong) songSize * 1.3f + 4f else 0f) - (if (showNext) nextSize * 1.3f + 4f else 0f)
            views.removeAllViews(R.id.wave_lyric_now)
            views.addView(R.id.wave_lyric_now, WaveLyricViews.line(context, line, position, WaveLyrics.speed, width, room,
                minOf(24f * context.resources.configuration.fontScale, room * 0.6f, 34f)))
            views.setContentDescription(R.id.wave_lyric_now, if (line.isBreak) state.title else line.text)
        }
    }

    private fun bindCovers(
        context: Context, views: RemoteViews, tracks: List<WaveQueueTrack>, covers: Map<String, Bitmap>,
        columns: Int, emptyId: Int, imageIds: IntArray, action: (WaveQueueTrack) -> PendingIntent,
    ) {
        views.setViewVisibility(emptyId, if (tracks.isEmpty()) View.VISIBLE else View.GONE)
        imageIds.forEachIndexed { index, viewId ->
            val track = tracks.getOrNull(index)
            // Missing tracks keep their column so the covers stay the same size.
            views.setViewVisibility(viewId, when {
                index >= columns -> View.GONE
                track == null -> View.INVISIBLE
                else -> View.VISIBLE
            })
            if (index < columns && track != null) {
                covers[track.trackId]?.let { views.setImageViewBitmap(viewId, WaveWidgetGraphics.circle(it)) }
                    ?: views.setImageViewResource(viewId, R.drawable.wave_widget_recent_placeholder)
                views.setCharSequence(viewId, "setContentDescription", "${track.title} · ${track.artist}")
                views.setOnClickPendingIntent(viewId, action(track))
            }
        }
    }

    /**
     * The launcher ticks this clock by itself, so the time moves every second without a push.
     * It only counts real seconds, so at other speeds the progress tick moves the time instead.
     * shortcut: it keeps counting if Android kills the player mid-song, until the next refresh.
     */
    private fun bindClock(views: RemoteViews, state: WaveWidgetState) {
        val position = state.positionAt()
        val total = if (state.durationMs > 0) " / ${DateUtils.formatElapsedTime(state.durationMs / 1000)}" else ""
        val running = state.hasTrack && state.isPlaying && state.speed == 1f
        views.setChronometer(R.id.wave_time, SystemClock.elapsedRealtime() - position, "%s$total", running)
        // A stopped Chronometer shows "now minus base" and a running one keeps the old total until
        // its next tick, so the text is always set too.
        views.setTextViewText(R.id.wave_time,
            if (state.hasTrack) DateUtils.formatElapsedTime(position / 1000) + total else "— / —")
    }

    private fun setProgress(views: RemoteViews, state: WaveWidgetState) =
        views.setProgressBar(R.id.wave_progress, PROGRESS_STEPS, (state.progressAt() * PROGRESS_STEPS).toInt(), false)

    /** Hides shuffle, then like, when the row is too narrow for them. Returns how many stay. */
    private fun fitExtras(views: RemoteViews, width: Float, playWeight: Float): Int {
        val extras = (2 downTo 1).firstOrNull { width / (2 + playWeight + it) >= MIN_BUTTON_DP } ?: 0
        views.setViewVisibility(R.id.wave_like, if (extras >= 1) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.wave_shuffle, if (extras >= 2) View.VISIBLE else View.GONE)
        return extras
    }

    /** The launcher's own widget corner on Android 12+, so its clip and our painted edge line up. */
    private fun cornerDp(context: Context, size: SizeF): Float {
        val corner = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.resources.getDimension(android.R.dimen.system_app_widget_background_radius) /
                context.resources.displayMetrics.density
        } else {
            20f
        }
        return minOf(corner, minOf(size.width, size.height) * 0.3f)
    }

    /** Follows the user's font size up to [maxDp], where the text would be cut off. */
    private fun textSize(context: Context, views: RemoteViews, id: Int, sp: Float, maxDp: Float) =
        views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP,
            minOf(sp * context.resources.configuration.fontScale, maxDp))

    private fun dp(context: Context, value: Float): Int = (value * context.resources.displayMetrics.density).toInt()
}
