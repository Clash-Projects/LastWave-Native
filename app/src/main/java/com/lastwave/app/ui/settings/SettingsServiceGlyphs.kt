package com.lastwave.app.ui.settings

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

internal object SettingsServiceGlyphs {
    val StudioClarity: ImageVector by lazy {
        ImageVector.Builder("StudioClarity", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(2f, 14f)
                lineTo(4.5f, 14f)
                lineTo(7f, 7f)
                lineTo(10.5f, 20f)
                lineTo(13.5f, 10f)
                lineTo(16f, 14f)
                lineTo(21f, 14f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(18f, 2f)
                lineTo(19.2f, 5.2f)
                lineTo(22.4f, 6.4f)
                lineTo(19.2f, 7.6f)
                lineTo(18f, 10.8f)
                lineTo(16.8f, 7.6f)
                lineTo(13.6f, 6.4f)
                lineTo(16.8f, 5.2f)
                close()
            }
        }.build()
    }

    // Source: https://github.com/simple-icons/simple-icons/blob/13.21.0/icons/youtube.svg
    val YouTube: ImageVector by lazy {
        ImageVector.Builder("YouTube", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
                moveTo(23.498f, 6.186f)
                arcTo(3.016f, 3.016f, 0f, false, false, 21.376f, 4.05f)
                curveTo(19.505f, 3.545f, 12f, 3.545f, 12f, 3.545f)
                curveTo(12f, 3.545f, 4.495f, 3.545f, 2.623f, 4.05f)
                arcTo(3.017f, 3.017f, 0f, false, false, 0.502f, 6.186f)
                curveTo(0f, 8.07f, 0f, 12f, 0f, 12f)
                curveTo(0f, 12f, 0f, 15.93f, 0.502f, 17.814f)
                arcTo(3.016f, 3.016f, 0f, false, false, 2.624f, 19.95f)
                curveTo(4.495f, 20.455f, 12f, 20.455f, 12f, 20.455f)
                curveTo(12f, 20.455f, 19.505f, 20.455f, 21.377f, 19.95f)
                arcTo(3.015f, 3.015f, 0f, false, false, 23.499f, 17.814f)
                curveTo(24f, 15.93f, 24f, 12f, 24f, 12f)
                curveTo(24f, 12f, 24f, 8.07f, 23.498f, 6.186f)
                close()
                moveTo(9.545f, 15.568f)
                lineTo(9.545f, 8.432f)
                lineTo(15.818f, 12f)
                close()
            }
        }.build()
    }

    // Discord brand mark (Clyde) built directly with PathBuilder rather than
    // PathParser: Compose's PathParser misparses packed SVG arc flags (00-x).
    val Discord: ImageVector by lazy {
        ImageVector.Builder("Discord", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd,
            ) {
                moveTo(20.3170f, 4.3698f)
                arcTo(19.7913f, 19.7913f, 0.0f, false, false, 15.4319f, 2.8546f)
                arcTo(0.0741f, 0.0741f, 0.0f, false, false, 15.3534f, 2.8917f)
                curveTo(15.1424f, 3.2670f, 14.9087f, 3.7565f, 14.7451f, 4.1412f)
                curveTo(12.9004f, 3.8650f, 11.0651f, 3.8650f, 9.2583f, 4.1412f)
                curveTo(9.0947f, 3.7479f, 8.8525f, 3.2670f, 8.6406f, 2.8917f)
                arcTo(0.0770f, 0.0770f, 0.0f, false, false, 8.5621f, 2.8547f)
                arcTo(19.7363f, 19.7363f, 0.0f, false, false, 3.6769f, 4.3697f)
                arcTo(0.0699f, 0.0699f, 0.0f, false, false, 3.6448f, 4.3974f)
                curveTo(0.5334f, 9.0458f, -0.3190f, 13.5799f, 0.0992f, 18.0578f)
                arcTo(0.0824f, 0.0824f, 0.0f, false, false, 0.1304f, 18.1139f)
                curveTo(2.1832f, 19.6215f, 4.1717f, 20.5367f, 6.1233f, 21.1433f)
                arcTo(0.0777f, 0.0777f, 0.0f, false, false, 6.2075f, 21.1157f)
                curveTo(6.6691f, 20.4853f, 7.0806f, 19.8205f, 7.4335f, 19.1215f)
                arcTo(0.0760f, 0.0760f, 0.0f, false, false, 7.3919f, 19.0158f)
                curveTo(6.7391f, 18.7682f, 6.1176f, 18.4663f, 5.5197f, 18.1235f)
                arcTo(0.0770f, 0.0770f, 0.0f, false, true, 5.5121f, 17.9958f)
                curveTo(5.6379f, 17.9015f, 5.7638f, 17.8035f, 5.8839f, 17.7044f)
                arcTo(0.0743f, 0.0743f, 0.0f, false, true, 5.9615f, 17.6939f)
                curveTo(9.8893f, 19.4872f, 14.1415f, 19.4872f, 18.0229f, 17.6939f)
                arcTo(0.0739f, 0.0739f, 0.0f, false, true, 18.1014f, 17.7034f)
                curveTo(18.2216f, 17.8024f, 18.3474f, 17.9015f, 18.4742f, 17.9958f)
                arcTo(0.0770f, 0.0770f, 0.0f, false, true, 18.4676f, 18.1234f)
                arcTo(12.2986f, 12.2986f, 0.0f, false, true, 16.5946f, 19.0148f)
                arcTo(0.0766f, 0.0766f, 0.0f, false, false, 16.5539f, 19.1215f)
                curveTo(16.9143f, 19.8195f, 17.3258f, 20.4843f, 17.7789f, 21.1147f)
                arcTo(0.0760f, 0.0760f, 0.0f, false, false, 17.8631f, 21.1433f)
                curveTo(19.8241f, 20.5366f, 21.8126f, 19.6214f, 23.8654f, 18.1139f)
                arcTo(0.0770f, 0.0770f, 0.0f, false, false, 23.8967f, 18.0587f)
                curveTo(24.3971f, 12.8817f, 23.0585f, 8.3848f, 20.3482f, 4.3983f)
                arcTo(0.0610f, 0.0610f, 0.0f, false, false, 20.3170f, 4.3697f)
                close()
                moveTo(8.0200f, 15.3312f)
                curveTo(6.8375f, 15.3312f, 5.8631f, 14.2455f, 5.8631f, 12.9122f)
                curveTo(5.8631f, 11.5790f, 6.8186f, 10.4933f, 8.0201f, 10.4933f)
                curveTo(9.2309f, 10.4933f, 10.1958f, 11.5885f, 10.1769f, 12.9123f)
                curveTo(10.1769f, 14.2455f, 9.2214f, 15.3312f, 8.0200f, 15.3312f)
                close()
                moveTo(15.9948f, 15.3312f)
                curveTo(14.8123f, 15.3312f, 13.8379f, 14.2455f, 13.8379f, 12.9122f)
                curveTo(13.8379f, 11.5790f, 14.7933f, 10.4933f, 15.9948f, 10.4933f)
                curveTo(17.2056f, 10.4933f, 18.1705f, 11.5885f, 18.1516f, 12.9123f)
                curveTo(18.1516f, 14.2455f, 17.2056f, 15.3312f, 15.9948f, 15.3312f)
                close()
            }
        }.build()
    }
    val ListenBrainz: ImageVector by lazy {
        ImageVector.Builder("ListenBrainz", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black.copy(alpha = 0.65f))) {
                moveTo(11.5f, 2f); lineTo(2.5f, 7.2f); lineTo(2.5f, 16.8f); lineTo(11.5f, 22f); close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12.5f, 2f); lineTo(21.5f, 7.2f); lineTo(21.5f, 16.8f); lineTo(12.5f, 22f); close()
            }
        }.build()
    }

    /** Rounded radio-wave scrobble mark (pulse wave with broadcast rings) matching Material Rounded icons. */
    val Scrobblers: ImageVector by lazy {
        ImageVector.Builder("Scrobblers", 24.dp, 24.dp, 24f, 24f).apply {
            // Smooth rounded activity wave matching LastWave scrobble tracking
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.3f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(2.8f, 13.5f)
                lineTo(6.2f, 13.5f)
                lineTo(8.6f, 6.2f)
                lineTo(12.2f, 18.0f)
                lineTo(15.6f, 9.2f)
                lineTo(17.8f, 13.5f)
                lineTo(21.2f, 13.5f)
            }
            // Subtle accent pulse dot at the peak of the activity wave
            path(fill = SolidColor(Color.Black.copy(alpha = 0.68f))) {
                moveTo(19.2f, 5.2f)
                arcTo(1.7f, 1.7f, 0f, true, false, 19.2f, 8.6f)
                arcTo(1.7f, 1.7f, 0f, true, false, 19.2f, 5.2f)
                close()
            }
        }.build()
    }

}
