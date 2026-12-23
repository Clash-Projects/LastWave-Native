package com.lastwave.app.tv

import com.lastwave.app.data.local.*
import com.lastwave.app.data.lossless.LosslessMusicApi
import com.lastwave.app.playback.haptics.*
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
    tvChoice("Streaming quality on mobile data", misc.cellularStreamingQuality, listOf(0, 28, 27, 6, 5, -1, 4), ::tvQualityLabel) { vm.setCellularStreamingQuality(it) },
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
    tvChoice("Player colours from", misc.nowPlayingMonetMode, NowPlayingMonetMode.entries, { it.title }) { vm.setNowPlayingMonetMode(it) },
    tvToggle("LastWave font", misc.useCustomFont) { vm.setUseCustomFont(it) },
    tvToggle("Bold text", misc.useBoldFont) { vm.setUseBoldFont(it) },
)

/** Shared with the phone app and kept here so a restored backup can be edited; the TV screens do not use them. */
internal fun tvPhoneSettings(misc: MiscSettings, vm: SettingsViewModel): List<TvPreference> = listOf(
    tvToggle("Collapsing navigation bar (phone)", misc.collapsingNavBar) { vm.setCollapsingNavBar(it) },
    tvToggle("AutoEQ in the volume panel (phone)", misc.showAutoEqInVolumePanel) { vm.setShowAutoEqInVolumePanel(it) },
    tvToggle("Now playing button (phone)", misc.buttonNowPlayingEnabled) { vm.setButtonNowPlayingEnabled(it) },
    tvToggle("Music haptics", misc.musicHapticsEnabled) { vm.setMusicHapticsEnabled(it) },
    tvChoice("Haptics mode", misc.musicHapticsMode, MusicHapticsMode.entries, { it.label }) { vm.setMusicHapticsMode(it) },
    tvChoice("Haptics strength", misc.musicHapticsIntensity, MusicHapticsIntensity.entries, { it.label }) { vm.setMusicHapticsIntensity(it) },
    tvChoice("Haptics engine", misc.musicHapticsEngineMode, MusicHapticsEngineMode.entries, { it.label }) { vm.setMusicHapticsEngineMode(it) },
    tvToggle("Pause haptics on battery saver", misc.musicHapticsPauseOnBatterySaver) { vm.setMusicHapticsPauseOnBatterySaver(it) },
    tvChoice("Seek bar style (phone)", misc.seekbarStyle, SeekbarStyle.entries, { it.name.tvLabel() }) { vm.setSeekbarStyle(it) },
    tvToggle("Wavy seek bar (phone)", misc.wavySeekbarEnabled) { vm.setWavySeekbarEnabled(it) },
    tvToggle("Rotating background (phone)", misc.rotatingBackgroundEnabled) { vm.setRotatingBackgroundEnabled(it) },
    tvChoice("Player background (phone)", misc.nowPlayingBackgroundStyle, NowPlayingBackgroundStyle.entries, { it.title }) { vm.setNowPlayingBackgroundStyle(it) },
    tvToggle("Rotating lyrics background (phone)", misc.lyricsRotatingBackgroundEnabled) { vm.setLyricsRotatingBackgroundEnabled(it) },
    tvToggle("Background moves with the beat (phone)", misc.fluidBeatSyncEnabled) { vm.setFluidBeatSyncEnabled(it) },
    tvChoice("Hide lyrics buttons after (phone)", misc.lyricsButtonsAutoHideSeconds, listOf(0, 3, 5, 10, 15, 30), { if (it == 0) "Never" else "$it s" }) { vm.setLyricsButtonsAutoHideSeconds(it) },
    tvToggle("Canvas (phone)", misc.canvasEnabled) { vm.setCanvasEnabled(it) },
    tvToggle("Full-screen canvas (phone)", misc.canvasFullBleed) { vm.setCanvasFullBleed(it) },
    tvToggle("Canvas blur (phone)", misc.canvasGradientBlurEnabled) { vm.setCanvasGradientBlurEnabled(it) },
    tvToggle("Canvas on mobile data (phone)", misc.canvasOverCellular) { vm.setCanvasOverCellular(it) },
)

internal fun tvQualityLabel(quality: Int): String = when (quality) {
    LosslessMusicApi.QUALITY_DOLBY_ATMOS -> "Dolby Atmos"
    LosslessMusicApi.QUALITY_MAX_HI_RES -> "Hi-Res · 24-bit / 192 kHz"
    LosslessMusicApi.QUALITY_HI_RES_96 -> "Hi-Res · 24-bit / 96 kHz"
    LosslessMusicApi.QUALITY_CD_LOSSLESS -> "CD lossless"
    LosslessMusicApi.QUALITY_MP3_320 -> "Standard · 320 kbps"
    LosslessMusicApi.QUALITY_DATA_SAVER -> "Data saver"
    LosslessMusicApi.QUALITY_YOUTUBE -> "YouTube Music"
    0 -> "Automatic"
    DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME -> "Ask each time"
    else -> quality.toString()
}
