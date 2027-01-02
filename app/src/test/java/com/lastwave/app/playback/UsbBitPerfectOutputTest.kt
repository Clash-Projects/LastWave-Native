package com.lastwave.app.playback

import android.app.Application
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34], application = Application::class)
class UsbBitPerfectOutputTest {

    private lateinit var audioManager: AudioManager
    private lateinit var usbDevice: AudioDeviceInfo
    private lateinit var attrs: AudioAttributes
    private val preferredByRate = mutableMapOf<Int, AudioMixerAttributes?>()
    private var supportedModes: List<AudioMixerAttributes> = emptyList()
    private var capturedListener: AudioManager.OnPreferredMixerAttributesChangedListener? = null
    private var connectedDevices: Array<AudioDeviceInfo> = emptyArray()

    private fun pcmFormat(rate: Int, encoding: Int = AudioFormat.ENCODING_PCM_24BIT_PACKED): AudioFormat =
        AudioFormat.Builder()
            .setEncoding(encoding)
            .setSampleRate(rate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
            .build()

    private fun bitPerfectMode(format: AudioFormat): AudioMixerAttributes = mockk {
        every { mixerBehavior } returns AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
        every { this@mockk.format } returns format
    }

    @Before
    fun setUp() {
        preferredByRate.clear()
        capturedListener = null
        attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        usbDevice = mockk(relaxed = true) {
            every { id } returns 42
            every { type } returns AudioDeviceInfo.TYPE_USB_DEVICE
            every { productName } returns "Test USB DAC"
        }
        connectedDevices = arrayOf(usbDevice)
        audioManager = mockk(relaxed = true) {
            every { getDevices(AudioManager.GET_DEVICES_OUTPUTS) } answers { connectedDevices }
            every { getSupportedMixerAttributes(usbDevice) } answers { supportedModes }
            every { setPreferredMixerAttributes(any(), usbDevice, any()) } answers {
                val chosen = arg<AudioMixerAttributes>(2)
                preferredByRate[usbDevice.id] = chosen
                true
            }
            every { getPreferredMixerAttributes(any(), usbDevice) } answers {
                preferredByRate[usbDevice.id]
            }
            every { clearPreferredMixerAttributes(any(), usbDevice) } answers {
                preferredByRate.remove(usbDevice.id)
                true
            }
            every { addOnPreferredMixerAttributesChangedListener(any(), any()) } answers {
                capturedListener = arg(1)
            }
        }
    }

    @Test
    fun grantsAndVerifiesMatchingFormatAndRoute() {
        val fmt96 = pcmFormat(96_000)
        supportedModes = listOf(bitPerfectMode(pcmFormat(96_000)))
        val output = UsbBitPerfectOutput(audioManager)

        output.setAttributes(attrs)
        output.setDevice(usbDevice)
        output.setFormat(fmt96)
        output.setEnabled(true)

        assertThat(output.isConfigured()).isTrue()
        assertThat(output.isConfiguredFor(42, pcmFormat(96_000))).isTrue()
        assertThat(output.isConfiguredFor(99, pcmFormat(96_000))).isFalse()
        assertThat(output.isActualRouteMatched(42)).isTrue()
        assertThat(output.isActualRouteMatched(7)).isFalse()
        assertThat(output.verifyActive()).isTrue()
    }

    @Test
    fun formatMismatchClearsPreviousPreferenceToPreventBuzzing() {
        val fmt48 = pcmFormat(48_000)
        val fmt44 = pcmFormat(44_100)
        supportedModes = listOf(bitPerfectMode(pcmFormat(48_000)))
        val output = UsbBitPerfectOutput(audioManager)

        output.setAttributes(attrs)
        output.setDevice(usbDevice)
        output.setFormat(fmt48)
        output.setEnabled(true)
        assertThat(output.isConfigured()).isTrue()

        output.setFormat(fmt44)
        assertThat(output.isConfigured()).isFalse()
        assertThat(output.lastUnsupportedReason).contains("44100")
        verify(atLeast = 1) { audioManager.clearPreferredMixerAttributes(any(), usbDevice) }
    }

    @Test
    fun externalRevocationInvokesCallbackWithoutClearingOtherAppsPreference() {
        val fmt96 = pcmFormat(96_000)
        supportedModes = listOf(bitPerfectMode(pcmFormat(96_000)))
        val output = UsbBitPerfectOutput(audioManager)
        var lostCalls = 0
        output.onAttributesLost = { lostCalls++ }

        output.setAttributes(attrs)
        output.setDevice(usbDevice)
        output.setFormat(fmt96)
        output.setEnabled(true)
        assertThat(capturedListener).isNotNull()

        capturedListener!!.onPreferredMixerAttributesChanged(attrs, usbDevice, null)

        assertThat(lostCalls).isEqualTo(1)
        assertThat(output.isConfigured()).isFalse()
        verify(exactly = 0) { audioManager.clearPreferredMixerAttributes(any(), usbDevice) }
    }

    @Test
    fun disconnectDuringVerifyActiveFailsClosedAndInvokesOnAttributesLost() {
        val fmt96 = pcmFormat(96_000)
        supportedModes = listOf(bitPerfectMode(pcmFormat(96_000)))
        val output = UsbBitPerfectOutput(audioManager)
        var lostCalls = 0
        output.onAttributesLost = { lostCalls++ }

        output.setAttributes(attrs)
        output.setDevice(usbDevice)
        output.setFormat(fmt96)
        output.setEnabled(true)

        connectedDevices = emptyArray()
        assertThat(output.verifyActive()).isFalse()
        assertThat(lostCalls).isEqualTo(1)
        verify(exactly = 0) { audioManager.clearPreferredMixerAttributes(any(), usbDevice) }
    }

    @Test
    fun releaseClearsPreferredMixerAttributes() {
        val fmt96 = pcmFormat(96_000)
        supportedModes = listOf(bitPerfectMode(pcmFormat(96_000)))
        val output = UsbBitPerfectOutput(audioManager)

        output.setAttributes(attrs)
        output.setDevice(usbDevice)
        output.setFormat(fmt96)
        output.setEnabled(true)
        output.release()

        assertThat(output.isConfigured()).isFalse()
        verify(exactly = 1) { audioManager.clearPreferredMixerAttributes(any(), usbDevice) }
    }
}
