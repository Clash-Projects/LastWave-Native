package com.lastwave.wear.complication

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.MonochromaticImageComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.lastwave.wear.R
import com.lastwave.wear.WearApp
import com.lastwave.wear.ui.MainActivity

class NowPlayingComplicationService : SuspendingComplicationDataSourceService() {

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val icon = MonochromaticImage.Builder(Icon.createWithResource(this, R.drawable.ic_tile_music)).build()
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                text = PlainComplicationText.Builder("LastWave").build(),
                contentDescription = PlainComplicationText.Builder("LastWave Now Playing").build(),
            ).setMonochromaticImage(icon).build()

            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
                text = PlainComplicationText.Builder("LastWave").build(),
                contentDescription = PlainComplicationText.Builder("LastWave Now Playing").build(),
            ).setTitle(PlainComplicationText.Builder("Now Playing").build())
                .setMonochromaticImage(icon)
                .build()

            ComplicationType.MONOCHROMATIC_IMAGE -> MonochromaticImageComplicationData.Builder(
                monochromaticImage = icon,
                contentDescription = PlainComplicationText.Builder("LastWave").build(),
            ).build()

            else -> null
        }
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val state = WearApp.instance.repository.getLatestSnapshot()
        val tapIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val icon = MonochromaticImage.Builder(Icon.createWithResource(this, R.drawable.ic_tile_music)).build()
        val titleText = if (state.title.isNotBlank()) state.title else "LastWave"
        val artistText = if (state.artist.isNotBlank()) state.artist else "Tap to open"

        return when (request.complicationType) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                text = PlainComplicationText.Builder(titleText.take(10)).build(),
                contentDescription = PlainComplicationText.Builder("LastWave: $titleText").build(),
            )
                .setMonochromaticImage(icon)
                .setTapAction(tapIntent)
                .build()

            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
                text = PlainComplicationText.Builder(titleText).build(),
                contentDescription = PlainComplicationText.Builder("LastWave: $titleText by $artistText").build(),
            )
                .setTitle(PlainComplicationText.Builder(artistText).build())
                .setMonochromaticImage(icon)
                .setTapAction(tapIntent)
                .build()

            ComplicationType.MONOCHROMATIC_IMAGE -> MonochromaticImageComplicationData.Builder(
                monochromaticImage = icon,
                contentDescription = PlainComplicationText.Builder("Open LastWave").build(),
            )
                .setTapAction(tapIntent)
                .build()

            else -> null
        }
    }
}
