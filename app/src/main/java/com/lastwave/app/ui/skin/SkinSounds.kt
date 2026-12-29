package com.lastwave.app.ui.skin

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinSound

/** A skin's interface sounds. They play as system sounds, so they never touch the music or its focus. */
internal class SkinSounds(context: Context, skin: Skin) {
    private val volume = skin.theme.soundVolume
    private val pool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
    private val ids: Map<SkinSound, Int> = skin.theme.sounds.mapNotNull { (role, path) ->
        skin.file(path)?.takeIf { it.length() <= MAX_BYTES }?.let { role to pool.load(it.path, 1) }
    }.toMap()

    /** Silent for a role without a sound, one still loading, or a file Android cannot decode. */
    fun play(sound: SkinSound) {
        ids[sound]?.let { pool.play(it, volume, volume, 1, 0, 1f) }
    }

    fun release() = pool.release()

    private companion object {
        // SoundPool decodes into about 1 MB; anything longer is music, not a click.
        const val MAX_BYTES = 1024 * 1024
    }
}

internal val LocalSkinSounds = staticCompositionLocalOf<SkinSounds?> { null }

@Composable
internal fun rememberSkinSounds(skin: Skin?): SkinSounds? {
    val context = LocalContext.current.applicationContext
    val sounds = remember(skin?.dir, skin?.stamp, skin?.theme?.sounds, skin?.theme?.soundVolume) {
        skin?.takeIf { it.theme.sounds.isNotEmpty() }?.let { SkinSounds(context, it) }
    }
    DisposableEffect(sounds) { onDispose { sounds?.release() } }
    return sounds
}

/** Plays [sound] each time [key] changes, but not for the value it starts with. */
@Composable
internal fun SkinSoundOnChange(key: Any?, sound: SkinSound) {
    val sounds = LocalSkinSounds.current
    val last = remember { mutableStateOf(key) }
    LaunchedEffect(key) {
        if (last.value != key) {
            last.value = key
            sounds?.play(sound)
        }
    }
}
