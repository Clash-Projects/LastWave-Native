package com.lastwave.app.ui.dj

import androidx.compose.runtime.Composable
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.ui.voice.rememberVoice

/**
 * Talk to the DJ. This is the same voice control as the app-wide mic (one brain): "something chill", "80s", "play Radiohead",
 * "my tops" start the DJ, "skip" skips its category while it is on, and every other command works here too.
 */
@Composable
fun rememberDjTalk(player: MusicPlayer): () -> Unit = rememberVoice("What should the DJ play?").listen
