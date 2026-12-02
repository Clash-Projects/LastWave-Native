package com.lastwave.app.ui.recap.components

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.rememberImagePainter
import coil.request.ImageRequest
import com.lastwave.app.data.recap.RecapArtistRow

/**
 * Hero "My Top Artist" card. Artwork is loaded with [allowHardware(false)][coil.request.ImageRequest.Builder.allowHardware]
 * so it can be captured to a bitmap for sharing. Colours come from MaterialTheme
 * roles — no hard-coded hex — and the artwork thumbnail is only a best-effort
 * hint, never labelled a verified artist photo.
 */
@Composable
fun TopArtistWrappedCard(
    artist: RecapArtistRow,
    month: String,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val painter by remember(artist.artworkUrl) {
        artist.artworkUrl?.let { url ->
            rememberImagePainter(
                request = ImageRequest.Builder(ctx).data(url).size(192, 192).allowHardware(false).build(),
            )
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("My Top Artist", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(month.uppercase() + " RECAP", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(artist.playCount.toString() + " plays", style = MaterialTheme.typography.labelLarge)
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // Subtle vertical accent strip.
                Spacer(modifier = Modifier.width(6.dp).height(56.dp))
                Column(modifier = Modifier.weight(1f)) {
                    painter?.let {
                        androidx.compose.foundation.Image(
                            painter = it,
                            contentDescription = null,
                            modifier = Modifier.size(88.dp).clip(CircleShape)
                                .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(artist.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("PLAY SHARE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${artist.playSharePercent.roundToInt()}%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("TIME LISTENED", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(durationLabel(artist.listeningMs), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun durationLabel(ms: Long): String = when {
    ms <= 0L -> "—"
    ms >= 3_600_000L -> "${ms / 3_600_000L}h ${(ms % 3_600_000L) / 60_000L}m"
    else -> "${ms / 60_000L}m"
}
