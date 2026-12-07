package com.lastwave.app.playback.haptics

enum class MusicHapticsMode(@androidx.annotation.StringRes val labelRes: Int, @androidx.annotation.StringRes val subtitleRes: Int) {
    WHOLE_SONG(
        labelRes = com.lastwave.app.R.string.settings_haptics_mode_whole_song_title,
        subtitleRes = com.lastwave.app.R.string.settings_haptics_mode_whole_song_desc
    ),
    BASS_AND_BEATS(
        labelRes = com.lastwave.app.R.string.settings_haptics_mode_bass_and_beats_title,
        subtitleRes = com.lastwave.app.R.string.settings_haptics_mode_bass_and_beats_desc
    ),
    VOCALS_ONLY(
        labelRes = com.lastwave.app.R.string.settings_haptics_mode_vocals_only_title,
        subtitleRes = com.lastwave.app.R.string.settings_haptics_mode_vocals_only_desc
    );

    companion object {
        fun fromName(name: String?): MusicHapticsMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: WHOLE_SONG
    }
}

enum class MusicHapticsIntensity(@androidx.annotation.StringRes val labelRes: Int, val amplitudeScale: Float, val primitiveScale: Float) {
    LIGHT(labelRes = com.lastwave.app.R.string.haptics_intensity_light, amplitudeScale = 0.40f, primitiveScale = 0.35f),
    MEDIUM(labelRes = com.lastwave.app.R.string.settings_haptics_intensity_medium_title, amplitudeScale = 0.70f, primitiveScale = 0.65f),
    STRONG(labelRes = com.lastwave.app.R.string.settings_haptics_intensity_strong_title, amplitudeScale = 1.00f, primitiveScale = 1.00f);

    companion object {
        fun fromName(name: String?): MusicHapticsIntensity =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: MEDIUM
    }
}

enum class MusicHapticsEngineMode(@androidx.annotation.StringRes val labelRes: Int) {
    AUTO(com.lastwave.app.R.string.settings_haptics_engine_auto_title),
    DSP_PRECISION(com.lastwave.app.R.string.settings_haptics_engine_dsp_precision_title),
    HARDWARE_NATIVE(com.lastwave.app.R.string.settings_haptics_engine_hardware_native_title);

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
