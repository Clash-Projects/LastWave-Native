package com.lastwave.app.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import com.lastwave.app.R

internal fun <I> launchSafely(
    launcher: ActivityResultLauncher<I>,
    input: I,
    context: Context,
    unavailableMessage: String = context.getString(R.string.toast_no_picker),
): Boolean = try {
    launcher.launch(input)
    true
} catch (_: ActivityNotFoundException) {
    Toast.makeText(context, unavailableMessage, Toast.LENGTH_SHORT).show()
    false
}
