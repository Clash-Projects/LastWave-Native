package com.lastwave.app.ui.voice

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.launch

/** Small round mic that listens for one command and runs it through [VoiceControl]. */
@Composable
fun VoiceMicButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val control = hiltViewModel<VoiceHolder>().control
    val scope = rememberCoroutineScope()
    val listen = rememberListen("Say a command") { said ->
        scope.launch {
            val line = runCatching { control.handle(said) }.getOrDefault("That didn't work")
            Toast.makeText(context, line, Toast.LENGTH_SHORT).show()
        }
    }
    IconButton(
        onClick = listen,
        modifier = modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
    ) { Icon(Icons.Filled.Mic, "Voice control", tint = Color.White.copy(alpha = 0.95f)) }
}
