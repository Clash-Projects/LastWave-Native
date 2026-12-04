package com.lastwave.app.ui.dj

import com.lastwave.app.ui.voice.rememberListen

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.lastwave.app.data.dj.DjController
import com.lastwave.app.playback.MusicPlayer
import kotlinx.coroutines.launch

/**
 * Talk to the DJ. Returns a function that opens the system speech prompt; what you say goes through the same parser as the
 * typed box ("something chill", "80s", "play Radiohead", "my tops"), and "skip" / "next" skips the DJ's current category.
 * (Hands-free wake word and Android Auto come later.)
 */
@Composable
fun rememberDjTalk(player: MusicPlayer): () -> Unit {
    val context = LocalContext.current
    val dj = remember { DjController.get(context) }
    val scope = rememberCoroutineScope()
    return rememberListen("What should the DJ play?") { said ->
        val clean = com.lastwave.app.ui.voice.VoiceGrammar.clean(said)
        if (dj.ui.value.active && Regex("^(skip|next|next song|skip this|skip that|skip category)$").matches(clean)) {
            dj.skipCategory(player)
        } else {
            val ask = com.lastwave.app.ui.voice.VoiceGrammar.djAsk(said).ifEmpty { said }
            scope.launch { dj.start(player, dj.engine.parse(ask)) }
        }
    }
}
