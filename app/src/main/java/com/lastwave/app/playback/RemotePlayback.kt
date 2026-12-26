package com.lastwave.app.playback

/** Another device making the sound: a Cast receiver or LastWave Desktop. */
internal interface RemotePlayback {
    fun load(snapshot: MusicPlayerState, autoplay: Boolean = true)
    fun play(reloadPositionMs: Long)
    fun pause()
    fun seek(positionMs: Long)
    fun setVolume(volume: Float)
    fun setSpeed(speed: Float)
    fun disconnect()
}
