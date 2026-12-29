package com.lastwave.app.data.sdui

import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.diagnostics.SentryReporting
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SduiMetricsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = context.getSharedPreferences("sdui_counts", Context.MODE_PRIVATE)
    private val sent = mutableListOf<String>()
    private var code = 204
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        sent += Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8()
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body("".toResponseBody()).build()
    }.build()

    @Before
    fun device() {
        SduiMetrics.forget(context)
        Settings.Secure.putString(context.contentResolver, Settings.Secure.ANDROID_ID, "a1b2c3d4e5f60708")
    }

    @Test
    fun `a failed report is repeated unchanged and then not again for a day`() = runBlocking<Unit> {
        val metrics = SduiMetrics(context).apply { opened(); listened(95_000) }
        code = 503
        assertThat(runCatching { metrics.send(client) }.isFailure).isTrue()
        metrics.listened(60_000)
        code = 204
        // A new process, so the pause after the failure is over.
        SduiMetrics(context).apply { send(client); send(client) }
        assertThat(sent).hasSize(2)
        assertThat(sent[1]).isEqualTo(sent[0])
        assertThat(sent[0]).containsMatch("\"id\":\"[0-9a-f]{32}\"")
        assertThat(sent[0]).containsMatch("\"days\":\\[\\[\\d+,95]]")
        assertThat(sent[0]).doesNotContain("a1b2c3d4e5f60708")
        // What played after the report was made waits for the next one.
        assertThat(prefs.all.filterKeys { it.startsWith("day|") }.values).containsExactly(60L)
    }

    @Test
    fun `opting out sends nothing and forgets what was counted`() = runBlocking<Unit> {
        // The last 20 seconds are still only in memory.
        val metrics = SduiMetrics(context).apply { opened(); listened(95_000); listened(20_000) }
        SentryReporting.setEnabled(context, false)
        // Gone at once, so switching back on before the next report cannot send it.
        assertThat(prefs.all).isEmpty()
        metrics.listened(20_000)
        metrics.opened()
        metrics.send(client)
        assertThat(sent).isEmpty()
        assertThat(prefs.all).isEmpty()
        SentryReporting.setEnabled(context, false)
        SentryReporting.setEnabled(context, true)
        metrics.listened(20_000)
        assertThat(prefs.all).isEmpty()
    }
}
