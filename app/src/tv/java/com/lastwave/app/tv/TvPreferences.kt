package com.lastwave.app.tv

import com.lastwave.app.data.local.*
import com.lastwave.app.data.lossless.LosslessMusicApi
import com.lastwave.app.ui.player.LyricsStyle
import com.lastwave.app.ui.settings.SettingsViewModel

internal fun tvPlaybackSettings(misc: MiscSettings, vm: SettingsViewModel): List<TvPreference> = listOf(
    tvToggle("Keep playing similar songs", misc.autoplaySimilarEnabled) { vm.setAutoplaySimilarEnabled(it) },
    tvChoice("Recommendations from", misc.recommendationSource, RecommendationSource.entries, { it.name.tvLabel() }) { vm.setRecommendationSource(it) },
    tvToggle("Crossfade", misc.crossfadeEnabled) { vm.setCrossfadeEnabled(it) },
    tvChoice("Crossfade length", misc.crossfadeSeconds, (1..12).toList(), { "$it s" }) { vm.setCrossfadeSeconds(it) },
    tvToggle("Music videos", misc.musicVideoEnabled) { vm.setMusicVideoEnabled(it) },
    tvToggle("Podcasts", misc.podcastsEnabled) { vm.setPodcastsEnabled(it) },
    tvToggle("Stop when the app is closed", misc.stopPlaybackOnTaskRemoved) { vm.setStopPlaybackOnTaskRemoved(it) },
    tvToggle("Pause at zero volume", misc.pauseOnZeroVolume) { vm.setPauseOnZeroVolume(it) },
)

internal fun tvQualitySettings(misc: MiscSettings, vm: SettingsViewModel): List<TvPreference> = listOf(
    tvToggle("Prefer lossless", misc.preferLosslessStreaming) { vm.setPreferLosslessStreaming(it) },
    tvChoice("How songs start", misc.hiResStart, HiResStart.entries, { it.title }) { vm.setHiResStart(it) },
    tvChoice("Streaming quality", misc.wifiStreamingQuality, listOf(28, 27, 6, 5, -1, 4), ::tvQualityLabel) { vm.setWifiStreamingQuality(it) },
    tvChoice("Download quality", misc.downloadQuality, listOf(-2, 28, 27, 7, 6, 5, -1, 4), ::tvQualityLabel) { vm.setDownloadQuality(it) },
    tvToggle("Studio Master clarity", misc.isStudioMasterClarityEnabled) { vm.setStudioMasterClarity(it) },
    tvChoice("Clarity preset", misc.clarityPreset, (0..3).toList(), { listOf("Reference", "Speaker", "Headphone", "DAC")[it.coerceIn(0, 3)] }) { vm.setClarityPreset(it) },
    tvToggle("Skip clarity for spatial audio", misc.clarityAtmosBypass) { vm.setClarityAtmosBypass(it) },
    tvToggle("System audio effects", misc.systemEffectsMode) { vm.setSystemEffectsMode(it) },
)

internal fun tvLyricsSettings(misc: MiscSettings, vm: SettingsViewModel): List<TvPreference> = listOf(
    tvToggle("Word-by-word lyrics", misc.wordByWordLyrics) { vm.setWordByWordLyrics(it) },
    tvChoice("Lyrics source", misc.lyricsProvider, LyricsProvider.entries, { it.title }) { vm.setLyricsProvider(it) },
    tvChoice("Lyrics style", misc.lyricsStyle, LyricsStyle.entries, { it.displayName }) { vm.setLyricsStyle(it) },
    tvToggle("Centred lyrics", misc.lyricsCentered) { vm.setLyricsCentered(it) },
    tvToggle("Keep the screen on with lyrics", misc.keepLyricsScreenAwake) { vm.setKeepLyricsScreenAwake(it) },
    tvToggle("Download lyrics with songs", misc.downloadLyrics) { vm.setDownloadLyrics(it) },
)

internal fun tvPlayerColourSettings(misc: MiscSettings, vm: SettingsViewModel): List<TvPreference> = listOf(
    tvToggle("Colours follow the song", misc.dynamicNowPlayingEnabled) { vm.setDynamicNowPlaying(it) },
    tvToggle("LastWave font", misc.useCustomFont) { vm.setUseCustomFont(it) },
    tvToggle("Bold text", misc.useBoldFont) { vm.setUseBoldFont(it) },
)

internal fun tvQualityLabel(quality: Int): String = when (quality) {
    LosslessMusicApi.QUALITY_DOLBY_ATMOS -> "Dolby Atmos"
    LosslessMusicApi.QUALITY_MAX_HI_RES -> "Hi-Res · 24-bit / 192 kHz"
    LosslessMusicApi.QUALITY_HI_RES_96 -> "Hi-Res · 24-bit / 96 kHz"
    LosslessMusicApi.QUALITY_CD_LOSSLESS -> "CD lossless"
    LosslessMusicApi.QUALITY_MP3_320 -> "Standard · 320 kbps"
    LosslessMusicApi.QUALITY_DATA_SAVER -> "Data saver"
    LosslessMusicApi.QUALITY_YOUTUBE -> "YouTube Music"
    DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME -> "Ask each time"
    else -> quality.toString()
}
