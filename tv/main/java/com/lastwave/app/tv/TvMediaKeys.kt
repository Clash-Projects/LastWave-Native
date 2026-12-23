package com.lastwave.app.tv

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.lastwave.app.playback.MusicPlayer

/** Dialogs are windows of their own, so the activity never sees the keys pressed in them. */
@Composable
internal fun Modifier.tvMediaKeys(): Modifier {
    val player = LocalTvPlayerViewModel.current?.player ?: return this
    return onPreviewKeyEvent { TvMediaKeys.handle(it.nativeKeyEvent, player) }
}

/** D-pad/select/back stay with Compose; transport keys work from every TV destination. */
object TvMediaKeys {
    fun handle(event: KeyEvent, player: MusicPlayer): Boolean {
        val transport = when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.KEYCODE_BUTTON_START -> 0
            KeyEvent.KEYCODE_MEDIA_PLAY -> 1
            KeyEvent.KEYCODE_MEDIA_PAUSE -> 2
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_BUTTON_R1 -> 3
            KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_BUTTON_L1 -> 4
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD, KeyEvent.KEYCODE_BUTTON_R2 -> 5
            KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD, KeyEvent.KEYCODE_BUTTON_L2 -> 6
            KeyEvent.KEYCODE_MEDIA_STOP -> 7
            else -> return false
        }
        if (event.action != KeyEvent.ACTION_DOWN) return true
        if (event.repeatCount > 0 && transport !in 5..6) return true
        when (transport) {
            0 -> player.togglePlayPause()
            1 -> player.resume()
            2 -> player.pause()
            3 -> player.next()
            4 -> player.previous()
            5 -> player.seekTo(seekPosition(player, 10_000L))
            6 -> player.seekTo(seekPosition(player, -10_000L))
            7 -> player.pause()
        }
        return true
    }

    private fun seekPosition(player: MusicPlayer, changeMs: Long): Long {
        val progress = player.progressState.value
        val target = (progress.positionMs + changeMs).coerceAtLeast(0L)
        return if (progress.durationMs > 0) target.coerceAtMost(progress.durationMs) else target
    }
}
