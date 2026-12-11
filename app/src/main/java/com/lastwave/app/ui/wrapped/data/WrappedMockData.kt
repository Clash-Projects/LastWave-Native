package com.lastwave.app.ui.wrapped.data

import androidx.compose.ui.Alignment
import com.lastwave.app.R
import java.text.NumberFormat
import java.util.Locale

object WrappedMockData {
    val stats = WrappedStats(
        year = 2026,
        minutes = 48231,
        daysEquivText = "OVER 33 DAYS IMMERSED IN SOUND.",
        uniqueTracks = 1284,
        uniqueArtists = 312,
        activeDays = 198,
        topGenre = "Pop",
        opening = OpeningData(
            exhibitionLabel = "Exhibition 01 / 09",
            headline = "Every year has a soundtrack.",
            subheadline = "This was yours.",
            archiveLabel = "Annual Listening Archive",
            ribbonAlphaRes = R.drawable.wrapped_opening_ribbon,
        ),
        listeningTimeHeadline = "Some moments pass. Others become music.",
        topSongCaption =
            "You and this song had better chemistry than you had with her. The difference? She left. This track stayed.",
        songs = listOf(
            WrappedTrack(1, "Blinding Lights", "The Weeknd", 284, coverRes = null),
            WrappedTrack(2, "Starboy", "The Weeknd, Daft Punk", 231, coverRes = null),
            WrappedTrack(3, "Save Your Tears", "The Weeknd", 207, coverRes = null),
            WrappedTrack(4, "Creepin'", "Metro Boomin, The Weeknd", 192, coverRes = null),
            WrappedTrack(5, "Die For You", "The Weeknd", 176, coverRes = null),
        ),
        artists = listOf(
            WrappedArtist(1, "The Weeknd", 6842, 14.2, portraitRes = null, Alignment.TopCenter),
            WrappedArtist(2, "Arctic Monkeys", 4236, 8.8, portraitRes = null, Alignment.TopCenter),
            WrappedArtist(3, "Travis Scott", 3580, 7.4, portraitRes = null, Alignment.Center),
            WrappedArtist(4, "Billie Eilish", 3104, 6.4, portraitRes = null, Alignment.TopCenter),
            WrappedArtist(5, "Coldplay", 2760, 5.7, portraitRes = null, Alignment.Center),
        ),
        habits = HabitsData(
            tag = "Temporal Signature",
            headline = "Your music lives after dark.",
            peakHour24 = 23,
            peakHourLabel = "11 PM",
            activeMonth = "August",
            longestStreak = "42 days",
        ),
        archetypes = mapOf(
            ArchetypeId.NIGHT_RIDER to ArchetypeVariant(
                id = ArchetypeId.NIGHT_RIDER,
                label = "Night Rider",
                prefix = "The",
                title = "Night Rider",
                archetypeNumber = "Archetype No. IV",
                quote = "While the world went quiet, your soundtrack kept playing.",
                bgRes = R.drawable.wrapped_night_rider_bg,
                horizonRes = R.drawable.wrapped_night_rider_horizon,
                foregroundRes = R.drawable.wrapped_night_rider_sculpture,
            ),
            ArchetypeId.SUN_BRINGER to ArchetypeVariant(
                id = ArchetypeId.SUN_BRINGER,
                label = "Sun Bringer",
                prefix = "The",
                title = "Sun Bringer",
                archetypeNumber = "Archetype No. IV",
                quote = "The sun had barely clocked in, and you already had a soundtrack.",
                bgRes = R.drawable.wrapped_sun_bringer_bg,
                horizonRes = R.drawable.wrapped_sun_bringer_horizon,
                foregroundRes = R.drawable.wrapped_sun_bringer_sculpture,
            ),
        ),
        verdict = VerdictData(
            openingPrefix = "We ran the numbers.",
            openingAccent = "Here\u2019s what we found.",
            musicAge = 45,
            characterName = "Tony Stark.",
            movieMetadata = "Avengers: Age of Ultron \u00b7 2015",
            caption = "\u201cAn expensive taste in music and a suspicious need for a soundtrack while doing absolutely anything.\u201d",
            portraitRes = R.drawable.wrapped_final_verdict_portrait,
        ),
    )

    val slideTitles = listOf(
        "Your Year in Sound",
        "Listening Time",
        "Most Played Song",
        "Top Five Songs",
        "Top Artist",
        "Top Five Artists",
        "Listening Habits",
        "Listening Archetype",
        "Your Year in One Frame",
        "The Final Verdict",
    )

    fun formatCount(value: Int): String =
        NumberFormat.getNumberInstance(Locale.US).format(value)

    fun formatPercent(value: Double): String =
        String.format(Locale.US, "%.1f%%", value)

    fun slideOrder(index: Int): String =
        (index + 1).toString().padStart(2, '0')

    /**
     * Maps any 0..23 hour on the 24-hour orbital clock (12 AM at top / 0 deg)
     * to its signed target clockwise/CCW target angle matching Card 07.
     * For 23 (11 PM): (23 - 24) * 15f = -15f.
     */
    fun computeClockHandAngleDeg(peakHour24: Int): Float {
        val h = ((peakHour24 % 24) + 24) % 24
        val raw = h * 15f
        return if (raw > 180f) raw - 360f else raw
    }
}
