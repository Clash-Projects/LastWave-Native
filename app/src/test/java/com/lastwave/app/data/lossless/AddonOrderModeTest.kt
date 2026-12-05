package com.lastwave.app.data.lossless

import com.lastwave.app.data.addon.HybridMediaServer
import com.lastwave.app.data.addon.LoopbackHttpServer
import com.lastwave.app.data.local.HttpAddonConfig
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.plugin.ModuleManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicLong

class AddonOrderModeTest {

    /** Times the first request reached the second addon, and the first addon's first answer. */
    private fun firstCalls(race: Boolean): Pair<Long, Long> = runBlocking {
        val firstAnswered = AtomicLong(Long.MAX_VALUE)
        val secondAsked = AtomicLong(Long.MAX_VALUE)
        fun empty(socket: java.net.Socket) {
            val body = "{\"tracks\":[]}".toByteArray()
            LoopbackHttpServer.writeHeaders(socket, body.size)
            socket.getOutputStream().write(body)
            socket.getOutputStream().flush()
        }
        val first = LoopbackHttpServer { socket ->
            Thread.sleep(300)
            firstAnswered.compareAndSet(Long.MAX_VALUE, System.nanoTime())
            empty(socket)
        }
        val second = LoopbackHttpServer { socket ->
            secondAsked.compareAndSet(Long.MAX_VALUE, System.nanoTime())
            empty(socket)
        }
        val http = OkHttpClient()
        try {
            val settings = mockk<SettingsPreferences>()
            every { settings.settings } returns flowOf(
                MiscSettings(
                    httpAddons = listOf(
                        HttpAddonConfig(id = "a", url = "${first.url}/a/first", enabled = true),
                        HttpAddonConfig(id = "b", url = "${second.url}/a/second", enabled = true),
                    ),
                ),
            )
            every { settings.addonRace } returns MutableStateFlow(race)
            val native = mockk<NativeSecrets>()
            every { native.signAddonRequest(any(), any()) } returns null
            val api = LosslessMusicApi(http, mockk<ModuleManager>(), native, settings, mockk<HybridMediaServer>(relaxUnitFun = true))
            api.resolveStream("Test song", "Test artist", preferredQuality = LosslessMusicApi.QUALITY_CD_LOSSLESS, timeoutMs = 5_000)
            secondAsked.get() to firstAnswered.get()
        } finally {
            first.close()
            second.close()
            http.dispatcher.executorService.shutdown()
            http.connectionPool.evictAll()
        }
    }

    @Test fun orderModeAsksTheNextAddonOnlyAfterTheFirstHasNoStream() {
        val (secondAsked, firstAnswered) = firstCalls(race = false)
        assertTrue("the second addon must be asked, after the first answered", secondAsked != Long.MAX_VALUE && secondAsked >= firstAnswered)
    }

    @Test fun raceModeAsksEveryAddonAtOnce() {
        val (secondAsked, firstAnswered) = firstCalls(race = true)
        assertTrue("the second addon must be asked before the slow first one answers", secondAsked < firstAnswered)
    }
}
