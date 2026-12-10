package com.lastwave.app.performance

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * User-selectable performance mode.
 *
 * - [AUTO]: enables Lite mode on low-RAM or budget SoC/GPU devices (e.g. Galaxy A12 / Exynos 850).
 * - [FULL]: always keeps flagship visual effects, full buffers, and live Canvas video.
 * - [LITE]: always enables low-overhead rendering, constrained image decoding, and conservative buffers.
 */
enum class PerformanceMode(val id: String) {
    AUTO("auto"),
    FULL("full"),
    LITE("lite");

    companion object {
        fun fromId(id: String?): PerformanceMode =
            entries.firstOrNull { it.id == id } ?: AUTO
    }
}

/**
 * Pure, testable snapshot of hardware characteristics used for [PerformanceMode.AUTO].
 */
data class DeviceHardwareProfile(
    val isLowRamDevice: Boolean,
    val totalRamMb: Long,
    val cpuCores: Int,
    val sdkInt: Int,
    val socModel: String = "",
    val hardware: String = "",
    val board: String = "",
    val gpuRenderer: String = "",
)

/**
 * Pure heuristics for identifying budget/low-end Android hardware where heavy
 * shaders, RenderEffect blurs, live Canvas video, and large buffers cause frame drops or OOMs.
 */
object PerformanceDeviceClassifier {
    private const val LOW_RAM_THRESHOLD_MB = 4_200L
    private const val MID_RAM_THRESHOLD_MB = 6_300L

    private val BUDGET_SOC_TOKENS = listOf(
        "exynos850",
        "exynos3830",
        "s5e3830",
        "universal3830",
        "mt6765",
        "mt6762",
        "mt6761",
        "helio p35",
        "helio g25",
        "helio g35",
        "helio g37",
        "sc9863",
        "ums9230",
        "t606",
        "t610",
        "sdm439",
        "sm4250",
        "sm6115",
    )

    private val BUDGET_GPU_TOKENS = listOf(
        "mali-g52",
        "mali-g31",
        "mali-t830",
        "powervr ge8320",
        "powervr ge8322",
        "adreno (tm) 505",
        "adreno (tm) 506",
        "adreno (tm) 610",
    )

    fun isLowEndDevice(profile: DeviceHardwareProfile): Boolean {
        if (profile.isLowRamDevice) return true
        if (profile.totalRamMb in 1L..LOW_RAM_THRESHOLD_MB) return true

        val combinedSoc = "${profile.socModel} ${profile.hardware} ${profile.board}".lowercase()
        val gpu = profile.gpuRenderer.lowercase()
        val hasBudgetSoc = BUDGET_SOC_TOKENS.any { combinedSoc.contains(it) }
        val hasBudgetGpu = BUDGET_GPU_TOKENS.any { gpu.contains(it) }

        if (profile.totalRamMb in 1L..MID_RAM_THRESHOLD_MB) {
            if (hasBudgetSoc || hasBudgetGpu) return true
            if (profile.cpuCores in 1..4) return true
            if (profile.sdkInt in 1..29) return true
        }

        if (hasBudgetSoc && hasBudgetGpu) return true
        return false
    }
}

/**
 * Resolved runtime policy derived from [PerformanceMode] and device hardware.
 */
data class PerformancePolicy(
    val isLiteMode: Boolean,
    val allowLiveCanvasVideo: Boolean,
    val allowCanvasMotionBackdrop: Boolean,
    val allowHeavyBlur: Boolean,
    val allowLiquidGlass: Boolean,
    val allowLyricsBlur: Boolean,
    val allowLyricsGlow: Boolean,
    val maxArtworkDecodePx: Int?,
    val useRgb565ForOpaqueArtwork: Boolean,
    val coilMemoryCachePercent: Double,
    val coilMaxRequests: Int,
    val coilMaxRequestsPerHost: Int,
    val exoMinBufferMs: Int,
    val exoMaxBufferMs: Int,
    val exoBackBufferMs: Int,
    val exoBufferForPlaybackMs: Int,
    val exoBufferForPlaybackAfterRebufferMs: Int,
    val maxPrefetchConcurrency: Int,
    val streamCacheMaxEntries: Int,
) {
    companion object {
        val FULL = PerformancePolicy(
            isLiteMode = false,
            allowLiveCanvasVideo = true,
            allowCanvasMotionBackdrop = true,
            allowHeavyBlur = true,
            allowLiquidGlass = true,
            allowLyricsBlur = true,
            allowLyricsGlow = true,
            maxArtworkDecodePx = null,
            useRgb565ForOpaqueArtwork = false,
            coilMemoryCachePercent = 0.18,
            coilMaxRequests = 48,
            coilMaxRequestsPerHost = 8,
            exoMinBufferMs = 45_000,
            exoMaxBufferMs = 120_000,
            exoBackBufferMs = 15_000,
            exoBufferForPlaybackMs = 250,
            exoBufferForPlaybackAfterRebufferMs = 1_500,
            maxPrefetchConcurrency = 3,
            streamCacheMaxEntries = 120,
        )

        val LITE = PerformancePolicy(
            isLiteMode = true,
            allowLiveCanvasVideo = false,
            allowCanvasMotionBackdrop = false,
            allowHeavyBlur = false,
            allowLiquidGlass = false,
            allowLyricsBlur = false,
            allowLyricsGlow = false,
            maxArtworkDecodePx = 512,
            useRgb565ForOpaqueArtwork = true,
            coilMemoryCachePercent = 0.08,
            coilMaxRequests = 16,
            coilMaxRequestsPerHost = 4,
            exoMinBufferMs = 15_000,
            exoMaxBufferMs = 45_000,
            exoBackBufferMs = 5_000,
            exoBufferForPlaybackMs = 500,
            exoBufferForPlaybackAfterRebufferMs = 1_500,
            maxPrefetchConcurrency = 1,
            streamCacheMaxEntries = 40,
        )

        fun fromLiteFlag(isLite: Boolean): PerformancePolicy = if (isLite) LITE else FULL
    }
}

object PerformanceModeResolver {
    fun isLiteActive(mode: PerformanceMode, profile: DeviceHardwareProfile): Boolean = when (mode) {
        PerformanceMode.FULL -> false
        PerformanceMode.LITE -> true
        PerformanceMode.AUTO -> PerformanceDeviceClassifier.isLowEndDevice(profile)
    }

    fun policyFor(mode: PerformanceMode, profile: DeviceHardwareProfile): PerformancePolicy =
        PerformancePolicy.fromLiteFlag(isLiteActive(mode, profile))

    fun readDeviceProfile(context: Context): DeviceHardwareProfile {
        val am = runCatching {
            context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        }.getOrNull()
        val isLowRam = runCatching { am?.isLowRamDevice == true }.getOrDefault(false)
        val totalRamMb = runCatching {
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            if (memInfo.totalMem > 0L) memInfo.totalMem / (1024L * 1024L) else 0L
        }.getOrDefault(0L)
        val cpuCores = runCatching { Runtime.getRuntime().availableProcessors() }.getOrDefault(0)
        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { Build.SOC_MODEL }.getOrDefault("")
        } else {
            ""
        }
        return DeviceHardwareProfile(
            isLowRamDevice = isLowRam,
            totalRamMb = totalRamMb,
            cpuCores = cpuCores,
            sdkInt = Build.VERSION.SDK_INT,
            socModel = socModel,
            hardware = runCatching { Build.HARDWARE }.getOrDefault(""),
            board = runCatching { Build.BOARD }.getOrDefault(""),
        )
    }

    fun policyFor(mode: PerformanceMode, context: Context): PerformancePolicy =
        policyFor(mode, readDeviceProfile(context))

    /**
     * Computes target artwork decode dimensions without enlarging smaller thumbnails.
     *
     * - When [requestedDecodeSizePx] is provided, caps it at [maxArtworkDecodePx] if set.
     * - When [requestedDecodeSizePx] is absent and [maxArtworkDecodePx] is set, preserves
     *   smaller measured layout sizes (e.g. 40dp rows) and only caps dimensions above the limit.
     * - Returns null when no explicit size override should be forced on Coil.
     */
    fun resolveArtworkDecodeDimensions(
        requestedDecodeSizePx: Int?,
        measuredWidthPx: Int,
        measuredHeightPx: Int,
        maxArtworkDecodePx: Int?,
    ): Pair<Int, Int>? {
        if (requestedDecodeSizePx != null) {
            val capped = if (maxArtworkDecodePx != null) {
                minOf(requestedDecodeSizePx, maxArtworkDecodePx)
            } else {
                requestedDecodeSizePx
            }
            return capped to capped
        }
        if (maxArtworkDecodePx == null) return null
        if (measuredWidthPx <= 0 || measuredHeightPx <= 0) return null
        return minOf(measuredWidthPx, maxArtworkDecodePx) to minOf(measuredHeightPx, maxArtworkDecodePx)
    }
}

val LocalPerformancePolicy = staticCompositionLocalOf { PerformancePolicy.FULL }
