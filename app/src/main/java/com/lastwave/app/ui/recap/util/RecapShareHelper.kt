package com.lastwave.app.ui.recap.util

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.GraphicsLayer
import androidx.core.graphics.asAndroidBitmap
import androidx.core.graphics.toImageBitmap
import com.lastwave.app.util.FileExportHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.Result

/** 9:16 (1080×1920) recap card capture, save and share. */
@Singleton
class RecapShareHelper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fileExportHelper: FileExportHelper,
) {
    /** Converts a captured [GraphicsLayer] to an Android Bitmap ready for export. */
    fun toAndroidBitmap(graphicsLayer: GraphicsLayer): Bitmap =
        graphicsLayer.toImageBitmap().asAndroidBitmap()

    /** Shares [bitmap] as a PNG through the system share sheet. */
    suspend fun share(activityContext: Context, bitmap: Bitmap, title: String): Result<Unit> =
        fileExportHelper.shareImage(activityContext, bitmap, title)

    /** Saves [bitmap] to Pictures/LastWave via MediaStore (scoped storage, no permission on API 29+). */
    suspend fun saveToGallery(bitmap: Bitmap, title: String): Result<Uri> =
        fileExportHelper.saveImageToGallery(bitmap, title)
}
