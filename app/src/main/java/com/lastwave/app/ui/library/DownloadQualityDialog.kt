package com.lastwave.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val DOWNLOAD_QUALITIES = listOf(
    0 to "Original",
    320 to "High (MP3 320 kbps)",
    192 to "Medium (MP3 192 kbps)",
    128 to "Low (MP3 128 kbps)",
)

/**
 * Which quality to save one album or playlist at. [current] is what it uses now (null = the general setting).
 * When it's already downloaded, picking one fetches it again.
 */
@Composable
internal fun DownloadQualityDialog(
    current: Int?,
    isDownloaded: Boolean,
    hasYouTubeSongs: Boolean,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember { mutableIntStateOf(current ?: 0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Download quality") },
        text = {
            Column {
                Text(
                    buildString {
                        append("Lower qualities use less space. ")
                        if (isDownloaded) append("This downloads the songs again at the new quality. ")
                        if (hasYouTubeSongs) append("Songs from YouTube Music are always saved at YouTube's quality.")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DOWNLOAD_QUALITIES.forEach { (kbps, label) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { selected = kbps }.padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected == kbps, onClick = { selected = kbps })
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(selected) }) { Text(if (isDownloaded) "Download again" else "Download") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
