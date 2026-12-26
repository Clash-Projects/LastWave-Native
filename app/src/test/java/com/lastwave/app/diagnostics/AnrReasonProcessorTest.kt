package com.lastwave.app.diagnostics

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import com.google.common.truth.Truth.assertThat
import io.sentry.SentryEvent
import io.sentry.hints.AbnormalExit
import io.sentry.util.HintUtils
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = Application::class)
class AnrReasonProcessorTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun attachesTheReasonOfTheMatchingExitOnly() {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        listOf(1_000L to "Input dispatching timed out", 2_000L to "Broadcast of Intent").forEach { (time, reason) ->
            shadowOf(manager).addApplicationExitInfo(
                ApplicationExitInfoBuilder.newBuilder().setTimestamp(time).setDescription(reason).build(),
            )
        }

        assertThat(reasonFor(1_000L)).isEqualTo("Input dispatching timed out")
        assertThat(reasonFor(3_000L)).isNull()
    }

    private fun reasonFor(exitedAt: Long): Any? {
        val hint = HintUtils.createWithTypeCheckHint(object : AbnormalExit {
            override fun mechanism() = "AppExitInfo"
            override fun ignoreCurrentThread() = false
            override fun timestamp() = exitedAt
        })
        return AnrReasonProcessor(context).process(SentryEvent(), hint).getExtra("anr.reason")
    }
}
