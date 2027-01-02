package com.lastwave.app.playback

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.hardware.usb.UsbDeviceConnection
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34], application = Application::class)
class UsbVolumeControllerTest {

    private lateinit var baseContext: Context
    private lateinit var audioManager: AudioManager
    private lateinit var context: Context
    private val streamVolume = AtomicInteger(25)
    private val streamMax = 25
    private var active = false
    private val queuedTasks = mutableListOf<Runnable>()
    private var deferExecutor = false
    private var volumeChangedCount = 0

    // Minimal UAC2 AudioControl descriptors with Feature Unit 0x02 (master ch0 Mute+Volume).
    private val uac2FuDescriptors = byteArrayOf(
        0x09, 0x04, 0x00, 0x00, 0x00, 0x01, 0x01, 0x20, 0x00,
        0x09, 0x24, 0x01, 0x00, 0x02, 0x01, 0x1A, 0x00, 0x00,
        // FU id=0x02, source=0x01, bmaControls[0]=0x0F (Mute + Volume RW)
        0x0E, 0x24, 0x06, 0x02, 0x01,
        0x0F, 0x00, 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00,
    )

    private fun runOnWorker(block: () -> Unit) {
        val failure = AtomicReference<Throwable?>(null)
        val worker = thread(name = "UsbVolumeControllerTestWorker") {
            try {
                block()
            } catch (t: Throwable) {
                failure.set(t)
            }
        }
        worker.join()
        failure.get()?.let { throw it }
    }

    private fun fakeConnection(
        initialRaw: Int = -2560, // -10 dB
        rejectWritesAfterAttach: () -> Boolean = { false },
        writtenVolumes: MutableList<Int> = mutableListOf(),
    ): UsbDeviceConnection {
        var currentRaw = initialRaw
        var mute = 0
        var attachedOnce = false
        val conn = mockk<UsbDeviceConnection>(relaxed = true)
        every { conn.rawDescriptors } returns uac2FuDescriptors
        every { conn.controlTransfer(any(), any(), any(), any(), any(), any(), any()) } answers {
            val reqType = arg<Int>(0)
            val req = arg<Int>(1)
            val wValue = arg<Int>(2)
            val wIndex = arg<Int>(3)
            val buf = arg<ByteArray>(4)
            val unit = (wIndex shr 8) and 0xFF
            val cs = (wValue shr 8) and 0xFF
            val ch = wValue and 0xFF
            if (unit != 0x02) return@answers -1
            when {
                reqType == 0xA1 && req == 0x02 && cs == 0x02 && ch == 0 -> {
                    val min = -12800
                    val max = 0
                    val res = 256
                    byteArrayOf(
                        0x01, 0x00,
                        (min and 0xFF).toByte(), ((min shr 8) and 0xFF).toByte(),
                        (max and 0xFF).toByte(), ((max shr 8) and 0xFF).toByte(),
                        (res and 0xFF).toByte(), ((res shr 8) and 0xFF).toByte(),
                    ).copyInto(buf)
                    8
                }
                reqType == 0xA1 && (req == 0x01 || req == 0x81) && cs == 0x02 && ch == 0 -> {
                    buf[0] = (currentRaw and 0xFF).toByte()
                    buf[1] = ((currentRaw shr 8) and 0xFF).toByte()
                    2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x02 && ch == 0 -> {
                    if (attachedOnce && rejectWritesAfterAttach()) return@answers -1
                    val raw = ((buf[0].toInt() and 0xFF) or ((buf[1].toInt() and 0xFF) shl 8)).toShort().toInt()
                    currentRaw = raw
                    writtenVolumes += raw
                    if (raw == initialRaw) attachedOnce = true
                    2
                }
                reqType == 0xA1 && (req == 0x01 || req == 0x81) && cs == 0x01 && ch == 0 -> {
                    buf[0] = mute.toByte()
                    1
                }
                reqType == 0x21 && req == 0x01 && cs == 0x01 && ch == 0 -> {
                    mute = buf[0].toInt() and 0xFF
                    1
                }
                else -> -1
            }
        }
        return conn
    }

    private fun newController(): UsbVolumeController = UsbVolumeController(
        appContext = context,
        executor = Executor { task ->
            if (deferExecutor) queuedTasks += task else task.run()
        },
        tag = "UsbVolumeControllerTest",
        isActiveProvider = { active },
        onVolumeChanged = { volumeChangedCount++ },
    )

    @Before
    fun setUp() {
        baseContext = ApplicationProvider.getApplicationContext()
        baseContext.getSharedPreferences("lastwave_exclusive_usb", Context.MODE_PRIVATE).edit().clear().commit()
        audioManager = mockk(relaxed = true)
        every { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) } returns streamMax
        every { audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) } answers { streamVolume.get() }
        every { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, any(), any()) } answers {
            streamVolume.set(arg(1))
        }
        context = object : ContextWrapper(baseContext) {
            override fun getSystemService(name: String): Any? =
                if (name == Context.AUDIO_SERVICE) audioManager else super.getSystemService(name)
        }
        streamVolume.set(25)
        active = false
        queuedTasks.clear()
        deferExecutor = false
        volumeChangedCount = 0
    }

    @Test
    fun configurePreservesFirstSessionRestoreSnapshotAcrossRateSwitch() {
        val writes = mutableListOf<Int>()
        val conn = fakeConnection(initialRaw = -2560, writtenVolumes = writes)
        val controller = newController()

        runOnWorker {
            assertThat(controller.configureFeatureVolume(conn, 0)).isTrue()
            // Re-attach same connection after rate switch: device now reads back the
            // capped level (-10240), yet restore must keep the original -2560 snapshot.
            assertThat(controller.configureFeatureVolume(conn, 0)).isTrue()
            writes.clear()
            controller.clearFeatureVolume(parkUnity = true, clearSession = true)
        }
        // Restoring original volume writes the pre-attach level (-2560), never unity (0).
        assertThat(writes.last()).isEqualTo(-2560)
    }

    @Test
    fun setForceSoftwareVolumeSkipsDelayedParkAfterSessionCloses() {
        val writes = mutableListOf<Int>()
        val conn = fakeConnection(initialRaw = -2560, writtenVolumes = writes)
        deferExecutor = true
        val controller = newController()
        runOnWorker {
            queuedTasks.toList().also { queuedTasks.clear() }.forEach { it.run() }
        }
        active = true

        runOnWorker {
            assertThat(controller.configureFeatureVolume(conn, 0)).isTrue()
            controller.setForceSoftwareVolume(true)
            controller.clearFeatureVolume(parkUnity = false, clearSession = true)
        }
        writes.clear()
        queuedTasks.forEach { it.run() }
        // Session is already closed, so deferred park must not touch the DAC.
        assertThat(writes).isEmpty()
    }

    @Test
    fun pinnedMaxAttachHoldsSafeDefaultAndAlignsOnceActive() {
        streamVolume.set(25)
        val controller = newController()
        active = false

        // First attach while active=false holds safe 0.4f without writing STREAM_MUSIC yet.
        runOnWorker {
            synchronized(controller.stateLock) {
                controller.syncListeningGainLocked()
            }
        }
        assertThat(controller.softwareGainValue).isWithin(1e-3f)
            .of(UacFeatureVolume.perceptualLinearGain(DEFAULT_SAFE_ATTACH_GAIN))
        verify(exactly = 0) { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, any(), any()) }

        // Retrying once active=true aligns STREAM_MUSIC down from 25/25 to 10/25 (0.4f).
        active = true
        runOnWorker {
            synchronized(controller.stateLock) {
                controller.syncListeningGainLocked()
            }
        }
        assertThat(streamVolume.get()).isEqualTo(10)
    }

    @Test
    fun mainThreadHardwareVolumeChangeNeverRaisesSoftwareGainBeforeVerify() {
        val conn = fakeConnection(initialRaw = -2560)
        deferExecutor = true
        val controller = newController()
        runOnWorker {
            queuedTasks.toList().also { queuedTasks.clear() }.forEach { it.run() }
        }
        active = true

        runOnWorker {
            assertThat(controller.configureFeatureVolume(conn, 0)).isTrue()
        }
        // Keep lastAppliedListening=NaN so the queued main-thread SET_CUR has not verified yet.
        controller.setVolume(0.5f)
        assertThat(controller.softwareGainValue).isWithin(1e-4f).of(0.5f)

        // Trigger a main-thread listening gain update while app volume rises to 1.0f.
        controller.setVolume(1.0f)
        streamVolume.set(15)
        controller.syncListeningGain(explicitVol = 15)
        // Before the worker verifies SET_CUR, softwareGainValue must not jump above 0.5f.
        assertThat(controller.hardwareVolume).isTrue()
        assertThat(queuedTasks).isNotEmpty()
        assertThat(controller.softwareGainValue).isWithin(1e-4f).of(0.5f)

        // Once the deferred worker verifies SET_CUR, software gain catches up to app volume.
        queuedTasks.forEach { it.run() }
        assertThat(controller.softwareGainValue).isWithin(1e-4f).of(1.0f)
    }

    @Test
    fun failedSetCurFallsBackToPerceptualSoftwareGainAndParksUnit() {
        var failWrites = false
        val writes = mutableListOf<Int>()
        val conn = fakeConnection(
            initialRaw = -2560,
            rejectWritesAfterAttach = { failWrites },
            writtenVolumes = writes,
        )
        val controller = newController()
        active = true

        runOnWorker {
            assertThat(controller.configureFeatureVolume(conn, 0)).isTrue()
            failWrites = true
            controller.syncListeningGain(explicitVol = 12)
        }
        assertThat(controller.hardwareVolume).isFalse()
        assertThat(controller.softwareGainValue).isWithin(1e-3f)
            .of(UacFeatureVolume.perceptualLinearGain(12f / 25f))
        assertThat(volumeChangedCount).isGreaterThan(0)
    }
}
