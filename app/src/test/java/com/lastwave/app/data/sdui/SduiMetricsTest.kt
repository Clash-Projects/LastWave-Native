package com.lastwave.app.data.sdui

import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.FirstRun
import com.lastwave.app.data.local.ProfileImagePreferences
import com.lastwave.app.data.local.ThemePreferences
import com.lastwave.app.data.ytmusic.YtMusicPreferences
import com.lastwave.app.diagnostics.SentryReporting
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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

private fun testStore() = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO), produceFile = {
    File.createTempFile("sdui", ".preferences_pb").apply { delete(); deleteOnExit() }
})

/** Metrics of someone with no name and the app's own look. */
internal fun testMetrics(context: Context): SduiMetrics {
    val store = testStore()
    return SduiMetrics(context, ProfileImagePreferences(store, CoroutineScope(Dispatchers.IO)), YtMusicPreferences(store), ThemePreferences(store))
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SduiMetricsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = context.getSharedPreferences("sdui_counts", Context.MODE_PRIVATE)
    private val store = testStore()
    private val profile = ProfileImagePreferences(store, CoroutineScope(Dispatchers.IO))
    private val youTube = YtMusicPreferences(store)
    private fun metrics() = SduiMetrics(context, profile, youTube, ThemePreferences(store))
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
        val metrics = metrics().apply { opened(); listened(95_000) }
        code = 503
        assertThat(runCatching { metrics.send(client) }.isFailure).isTrue()
        metrics.listened(60_000)
        code = 204
        // A new process, so the pause after the failure is over.
        metrics().apply { send(client); send(client) }
        assertThat(sent).hasSize(2)
        assertThat(sent[1]).isEqualTo(sent[0])
        assertThat(sent[0]).containsMatch("\"i\":\"[A-Za-z0-9_-]{22}\"")
        assertThat(sent[0]).containsMatch("\"d\":\\[\\[\\d+,95]]")
        assertThat(sent[0]).doesNotContain("a1b2c3d4e5f60708")
        // What played after the report was made waits for the next one.
        assertThat(prefs.all.filterKeys { it.startsWith("day|") }.values).containsExactly(60L)
    }

    @Test
    fun `a report says little in few characters`() = runBlocking<Unit> {
        val campaign = mockk<SduiCampaign> { every { id } returns "c_1"; every { preview } returns false }
        metrics().apply {
            opened(); view(campaign); view(campaign); count(campaign, SduiMetrics.CLICK); count(campaign, SduiMetrics.CLICK)
            usedWith(SduiMetrics.AUTO)
            send(client)
        }
        val report = Json.parseToJsonElement(sent.single()).jsonObject
        assertThat(report.keys).containsExactly("i", "q", "v", "s", "f", "t", "d", "e")
        assertThat(report["f"].toString()).isEqualTo("[1,3]")
        assertThat(report["t"].toString()).isEqualTo("1")
        assertThat(report["e"]!!.jsonArray.map { it.jsonArray.drop(1).joinToString() }).containsExactly("\"c_1\", 1", "\"c_1\", 2, 2")
    }

    @Test
    fun `the name goes out once, again after a change, and until the server has it`() = runBlocking<Unit> {
        val metrics = metrics()
        suspend fun report(): String? {
            // As if the last report was a day ago.
            prefs.edit().remove("sent_at").apply()
            metrics.opened()
            SduiMetrics::class.java.getDeclaredField("retryAt").apply { isAccessible = true }.setLong(metrics, 0L)
            runCatching { metrics.send(client) }
            return Json.parseToJsonElement(sent.last()).jsonObject["n"]?.jsonPrimitive?.content
        }
        youTube.saveConnection(mapOf("SID" to "x"), "Tube Name", null, null)
        code = 503
        assertThat(report()).isEqualTo("Tube Name")
        code = 204
        assertThat(report()).isEqualTo("Tube Name")
        assertThat(report()).isNull()
        // A name stored before setup disclosed usage statistics stays local.
        context.getSharedPreferences("first_wave", Context.MODE_PRIVATE).edit().putString("name", "Legacy Local").apply()
        assertThat(report()).isNull()
        FirstRun(context).name = "Setup Name"
        assertThat(report()).isEqualTo("Setup Name")
        profile.setDisplayName("Ayush")
        // Dropped by the server, so it does not have the name yet.
        code = 400
        assertThat(report()).isEqualTo("Ayush")
        code = 204
        assertThat(report()).isEqualTo("Ayush")
        assertThat(report()).isNull()
        SentryReporting.setEnabled(context, false)
        SentryReporting.setEnabled(context, true)
        assertThat(report()).isEqualTo("Ayush")
    }

    @Test
    fun `opting out sends nothing and forgets what was counted`() = runBlocking<Unit> {
        // The last 20 seconds are still only in memory.
        val metrics = metrics().apply { opened(); listened(95_000); listened(20_000) }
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
