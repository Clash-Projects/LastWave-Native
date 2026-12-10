package com.lastwave.app.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceModeTest {

    private val galaxyA12Profile4Gb = DeviceHardwareProfile(
        isLowRamDevice = false,
        totalRamMb = 3_900L,
        cpuCores = 8,
        sdkInt = 31,
        socModel = "Exynos850",
        hardware = "exynos3830",
        board = "s5e3830",
        gpuRenderer = "Mali-G52",
    )

    private val galaxyA12Profile6Gb = DeviceHardwareProfile(
        isLowRamDevice = false,
        totalRamMb = 5_800L,
        cpuCores = 8,
        sdkInt = 31,
        socModel = "Exynos850",
        hardware = "exynos3830",
        board = "s5e3830",
        gpuRenderer = "Mali-G52",
    )

    private val flagshipProfile = DeviceHardwareProfile(
        isLowRamDevice = false,
        totalRamMb = 12_288L,
        cpuCores = 8,
        sdkInt = 35,
        socModel = "SM8650",
        hardware = "qcom",
        board = "pineapple",
        gpuRenderer = "Adreno (TM) 750",
    )

    @Test
    fun `fromId resolves known modes and defaults to AUTO`() {
        assertEquals(PerformanceMode.AUTO, PerformanceMode.fromId("auto"))
        assertEquals(PerformanceMode.FULL, PerformanceMode.fromId("full"))
        assertEquals(PerformanceMode.LITE, PerformanceMode.fromId("lite"))
        assertEquals(PerformanceMode.AUTO, PerformanceMode.fromId(null))
        assertEquals(PerformanceMode.AUTO, PerformanceMode.fromId("unknown"))
    }

    @Test
    fun `classifier detects low-ram and budget devices like Galaxy A12`() {
        assertTrue(PerformanceDeviceClassifier.isLowEndDevice(galaxyA12Profile4Gb))
        assertTrue(PerformanceDeviceClassifier.isLowEndDevice(galaxyA12Profile6Gb))
        assertTrue(
            PerformanceDeviceClassifier.isLowEndDevice(
                flagshipProfile.copy(isLowRamDevice = true),
            ),
        )
        assertFalse(PerformanceDeviceClassifier.isLowEndDevice(flagshipProfile))
    }

    @Test
    fun `resolver respects manual overrides and auto detection`() {
        assertTrue(PerformanceModeResolver.isLiteActive(PerformanceMode.AUTO, galaxyA12Profile4Gb))
        assertFalse(PerformanceModeResolver.isLiteActive(PerformanceMode.AUTO, flagshipProfile))
        assertFalse(PerformanceModeResolver.isLiteActive(PerformanceMode.FULL, galaxyA12Profile4Gb))
        assertTrue(PerformanceModeResolver.isLiteActive(PerformanceMode.LITE, flagshipProfile))
    }

    @Test
    fun `lite policy disables heavy visuals and constrains memory and buffers`() {
        val lite = PerformanceModeResolver.policyFor(PerformanceMode.LITE, flagshipProfile)
        val full = PerformanceModeResolver.policyFor(PerformanceMode.FULL, galaxyA12Profile4Gb)

        assertTrue(lite.isLiteMode)
        assertFalse(lite.allowLiveCanvasVideo)
        assertFalse(lite.allowCanvasMotionBackdrop)
        assertFalse(lite.allowHeavyBlur)
        assertFalse(lite.allowLiquidGlass)
        assertFalse(lite.allowLyricsBlur)
        assertFalse(lite.allowLyricsGlow)
        assertEquals(512, lite.maxArtworkDecodePx)
        assertTrue(lite.useRgb565ForOpaqueArtwork)
        assertTrue(lite.coilMemoryCachePercent < full.coilMemoryCachePercent)
        assertTrue(lite.coilMaxRequests < full.coilMaxRequests)
        assertTrue(lite.exoMaxBufferMs < full.exoMaxBufferMs)
        assertTrue(lite.exoMinBufferMs < full.exoMinBufferMs)
        assertTrue(lite.maxPrefetchConcurrency < full.maxPrefetchConcurrency)
        assertTrue(lite.streamCacheMaxEntries < full.streamCacheMaxEntries)

        assertFalse(full.isLiteMode)
        assertTrue(full.allowLiveCanvasVideo)
        assertTrue(full.allowHeavyBlur)
        assertTrue(full.allowLiquidGlass)
        assertNull(full.maxArtworkDecodePx)
        assertFalse(full.useRgb565ForOpaqueArtwork)
    }
}
