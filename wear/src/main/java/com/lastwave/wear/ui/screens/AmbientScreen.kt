package com.lastwave.wear.ui.screens

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.lastwave.core.sync.WearPlaybackState
import java.util.Date

/** The dimmed screen: thin grey text on black, drawn again once a minute and moved a little each time against burn-in. */
@Composable
fun AmbientScreen(state: WearPlaybackState) {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    DisposableEffect(context) {
        val tick = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { now = System.currentTimeMillis() }
        }
        context.registerReceiver(tick, IntentFilter(Intent.ACTION_TIME_TICK))
        onDispose { context.unregisterReceiver(tick) }
    }
    val minute = (now / 60_000L).toInt()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .offset(x = (minute % 5 * 2 - 4).dp, y = (minute % 7 * 2 - 6).dp)
            .padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = DateFormat.getTimeFormat(context).format(Date(now)),
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Light,
            color = Color(0xFFB8B8B8),
            maxLines = 1,
        )
        if (state.title.isNotBlank()) {
            Text(
                text = state.title,
                style = MaterialTheme.typography.titleSmall,
                color = Color(0xFF9A9A9A),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Text(
                text = state.artist,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF7A7A7A),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
