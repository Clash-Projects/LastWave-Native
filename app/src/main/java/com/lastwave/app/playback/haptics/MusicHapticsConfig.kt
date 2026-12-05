package com.lastwave.app.playback.haptics

enum class MusicHapticsMode(@androidx.annotation.StringRes val labelRes: Int, @androidx.annotation.StringRes val subtitleRes: Int) {
    WHOLE_SONG(
        labelRes = com.lastwave.app.R.string.ui_usb_35505efc28c1,
        subtitleRes = com.lastwave.app.R.string.ui_usb_7e933ec4e5bd
    ),
    BASS_AND_BEATS(
        labelRes = com.lastwave.app.R.string.ui_bass_beats_bdd901,
        subtitleRes = com.lastwave.app.R.string.ui_usb_50ae634f02ae
    ),
    VOCALS_ONLY(
        labelRes = com.lastwave.app.R.string.ui_usb_660d124ff4fd,
        subtitleRes = com.lastwave.app.R.string.ui_usb_759d2ad81772
    );

    companion object {
        fun fromName(name: String?): MusicHapticsMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: WHOLE_SONG
    }
}

enum class MusicHapticsIntensity(@androidx.annotation.StringRes val labelRes: Int, val amplitudeScale: Float, val primitiveScale: Float) {
    LIGHT(labelRes = com.lastwave.app.R.string.haptics_intensity_light, amplitudeScale = 0.40f, primitiveScale = 0.35f),
    MEDIUM(labelRes = com.lastwave.app.R.string.ui_usb_d404968ea90b, amplitudeScale = 0.70f, primitiveScale = 0.65f),
    STRONG(labelRes = com.lastwave.app.R.string.ui_usb_cf8468705371, amplitudeScale = 1.00f, primitiveScale = 1.00f);

    companion object {
        fun fromName(name: String?): MusicHapticsIntensity =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: MEDIUM
    }
}

enum class MusicHapticsEngineMode(@androidx.annotation.StringRes val labelRes: Int) {
    AUTO(com.lastwave.app.R.string.ui_usb_fde46ebcd2de),
    DSP_PRECISION(com.lastwave.app.R.string.ui_usb_899167cea178),
    HARDWARE_NATIVE(com.lastwave.app.R.string.ui_usb_7700dc78a2d2);

    companion object {
        fun fromName(name: String?): MusicHapticsEngineMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: AUTO
    }
}

data class MusicHapticsConfig(
    val enabled: Boolean = false,
    val mode: MusicHapticsMode = MusicHapticsMode.WHOLE_SONG,
    val intensity: MusicHapticsIntensity = MusicHapticsIntensity.MEDIUM,
    val engineMode: MusicHapticsEngineMode = MusicHapticsEngineMode.AUTO,
    val pauseOnBatterySaver: Boolean = true
)
