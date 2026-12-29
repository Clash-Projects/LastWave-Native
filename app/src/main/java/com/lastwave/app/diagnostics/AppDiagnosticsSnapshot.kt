package com.lastwave.app.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlaybackDiagnostics
import com.lastwave.app.playback.isLocalTrack
import java.util.Locale
import java.util.TimeZone

/**
 * Structured, release-safe snapshot appended to exported diagnostics reports.
 * Intentionally excludes credentials, cookies, tokens, account identifiers,
 * and private query strings.
 */
object AppDiagnosticsSnapshot {
    fun build(
        context: Context,
        playerState: MusicPlayerState?,
        settings: MiscSettings?,
        ytConnected: Boolean?,
        ytSyncEnabled: Boolean?,
    ): String = buildString {
        appendLine("---- device & build ----")
        runCatching {
            val isDebuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            val pageSize = runCatching { Os.sysconf(OsConstants._SC_PAGESIZE) }.getOrNull() ?: -1L
            appendLine(
                "brand=${Build.BRAND} manufacturer=${Build.MANUFACTURER} model=${Build.MODEL} " +
                    "device=${Build.DEVICE} sdk=${Build.VERSION.SDK_INT} release=${Build.VERSION.RELEASE} " +
                    "securityPatch=${Build.VERSION.SECURITY_PATCH} abis=${Build.SUPPORTED_ABIS.joinToString(",")} " +
                    "pageSize=$pageSize debuggable=$isDebuggable",
            )
            appendLine(
                "locale=${Locale.getDefault().toLanguageTag()} tz=${TimeZone.getDefault().id} " +
                    "uptimeMs=${SystemClock.elapsedRealtime()} pid=${android.os.Process.myPid()}",
            )
        }.onFailure { appendLine("deviceSnapshotFailed=${it.javaClass.simpleName}") }

        appendLine("---- memory & storage ----")
        runCatching {
            val am = context.getSystemService(ActivityManager::class.java)
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val rt = Runtime.getRuntime()
            val heapUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
            val heapMaxMb = rt.maxMemory() / (1024 * 1024)
            val filesFreeMb = StatFs(context.filesDir.absolutePath).availableBytes / (1024 * 1024)
            val cacheFreeMb = StatFs(context.cacheDir.absolutePath).availableBytes / (1024 * 1024)
            appendLine(
                "availMemMb=${memInfo.availMem / (1024 * 1024)} totalMemMb=${memInfo.totalMem / (1024 * 1024)} " +
                    "lowMemory=${memInfo.lowMemory} heapUsedMb=$heapUsedMb heapMaxMb=$heapMaxMb " +
                    "filesFreeMb=$filesFreeMb cacheFreeMb=$cacheFreeMb",
            )
        }.onFailure { appendLine("memorySnapshotFailed=${it.javaClass.simpleName}") }

        appendLine("---- power & network ----")
        runCatching {
            val pm = context.getSystemService(PowerManager::class.java)
            val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
            val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            appendLine("batteryPct=$pct charging=$charging powerSave=${pm?.isPowerSaveMode}")
        }.onFailure { appendLine("powerSnapshotFailed=${it.javaClass.simpleName}") }

        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val network = cm?.activeNetwork
            val caps = network?.let { cm.getNetworkCapabilities(it) }
            val transport = when {
                caps == null -> "none"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
                else -> "other"
            }
            val metered = cm?.isActiveNetworkMetered
            val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            appendLine("network=$transport metered=$metered validated=$validated")
        }.onFailure { appendLine("networkSnapshotFailed=${it.javaClass.simpleName}") }

        appendLine("---- audio routing & playback state ----")
        runCatching {
            val audio = context.getSystemService(AudioManager::class.java)
            val outputs = audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                ?.joinToString(",") { "${deviceTypeLabel(it.type)}@${it.sampleRates.maxOrNull() ?: 0}" }
                ?: "none"
            appendLine(
                "audioMode=${audio?.mode} musicVol=${audio?.getStreamVolume(AudioManager.STREAM_MUSIC)}/" +
                    "${audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)} muted=${audio?.isStreamMute(AudioManager.STREAM_MUSIC)} " +
                    "outputs=[$outputs]",
            )
        }.onFailure { appendLine("audioSnapshotFailed=${it.javaClass.simpleName}") }

        appendLine("counters: ${PlaybackDiagnostics.countersSummary()}")
        if (playerState != null) {
            val track = playerState.current
            appendLine(
                "player hasTrack=${track != null} videoId=${track?.videoId.orEmpty().ifBlank { "none" }} " +
                    "isLocal=${track?.isLocalTrack() ?: false} index=${playerState.currentIndex}/${playerState.queue.size} " +
                    "playing=${playerState.isPlaying} buffering=${playerState.isBuffering} casting=${playerState.isCasting} " +
                    "posMs=${playerState.positionMs} durMs=${playerState.durationMs} bufMs=${playerState.bufferedPositionMs} " +
                    "repeat=${playerState.repeatMode} shuffle=${playerState.shuffleEnabled} speed=${playerState.speed} " +
                    "appVol=${playerState.appVolume} codec=${playerState.audioCodec ?: "none"} " +
                    "bitrateKbps=${playerState.bitrateKbps ?: -1} rateKHz=${playerState.samplingRateKHz ?: -1} " +
                    "bitDepth=${playerState.bitDepth ?: -1} lossless=${playerState.isLossless} " +
                    "tier=${playerState.playingQualityTier ?: -1} upgrading=${playerState.isQualityUpgradePending} " +
                    "crossfading=${playerState.isCrossfading} error=${playerState.error?.take(80)?.replace('\n', ' ') ?: "none"}",
            )
        }

        if (settings != null) {
            appendLine("---- key settings ----")
            appendLine(
                "wifiQ=${settings.wifiStreamingQuality} cellQ=${settings.cellularStreamingQuality} " +
                    "dlQ=${settings.downloadQuality} preferLossless=${settings.preferLosslessStreaming} " +
                    "hiResStart=${settings.hiResStart} preferModules=${settings.preferProviderModules} " +
                    "bitPerfect=${settings.isBitPerfectEnabled} dsdMode=${settings.dsdOutputMode} " +
                    "clarity=${settings.isStudioMasterClarityEnabled} clarityPreset=${settings.clarityPreset} " +
                    "systemEffects=${settings.systemEffectsMode} crossfade=${settings.crossfadeEnabled}/${settings.crossfadeSeconds}s " +
                    "autoplay=${settings.autoplaySimilarEnabled} zeroVolPause=${settings.pauseOnZeroVolume} " +
                    "persistentShuffle=${settings.persistentShuffle} stopOnTaskRemoved=${settings.stopPlaybackOnTaskRemoved}",
            )
            appendLine(
                "dlLyrics=${settings.downloadLyrics} dlFolder=${settings.downloadFolder} " +
                    "customTreeUri=${settings.downloadTreeUri.isNotBlank()} dlStructure=${settings.downloadStructure} " +
                    "autoSaveLiked=${settings.autoSaveLikedOnPlay} lyricsProvider=${settings.lyricsProvider} " +
                    "wordByWord=${settings.wordByWordLyrics} estimatedWordByWord=${settings.estimatedWordByWordLyrics} useCustomFont=${settings.useCustomFont} " +
                    "appFont=${settings.appFont} boldFont=${settings.useBoldFont} haptics=${settings.musicHapticsEnabled} " +
                    "ytConnected=${ytConnected ?: "unknown"} ytSyncEnabled=${ytSyncEnabled ?: "unknown"}",
            )
        }
    }.trimEnd()

    private fun deviceTypeLabel(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "SPEAKER"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "EARPIECE"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "WIRED_HEADSET"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "WIRED_HP"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "BT_A2DP"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "BT_SCO"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB_DEV"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB_HEADSET"
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB_ACC"
        AudioDeviceInfo.TYPE_HDMI -> "HDMI"
        else -> "TYPE_$type"
    }
}
