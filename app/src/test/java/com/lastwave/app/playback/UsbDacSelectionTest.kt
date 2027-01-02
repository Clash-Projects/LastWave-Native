package com.lastwave.app.playback

import android.app.Application
import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.media.AudioManager
import com.decent.usbaudio.UsbAudioDevice
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.playback.usb.UsbExclusiveState
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Before
import org.junit.Test
import org.junit.Assert.assertThrows
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], manifest = Config.NONE, application = Application::class)
class UsbDacSelectionTest {
    private val manager = mockk<UsbManager>(relaxed = true)
    private val audio = mockk<AudioManager>(relaxed = true)
    private lateinit var context: Context
    private lateinit var remote: UsbDevice
    private lateinit var xmos: UsbDevice
    private lateinit var control: UsbInterface
    private lateinit var playback: UsbInterface

    @Before
    fun setUp() {
        context = spyk(RuntimeEnvironment.getApplication())
        every { context.applicationContext } returns context
        every { context.getSystemService(Context.USB_SERVICE) } returns manager
        every { context.getSystemService(Context.AUDIO_SERVICE) } returns audio
        every { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } returns emptyArray()
        remote = device(
            "SG Control Mic", 0x1915, 0x1025,
            iface(0, 0, 3, 0, endpoint(UsbConstants.USB_DIR_IN, UsbConstants.USB_ENDPOINT_XFER_INT)),
            iface(1, 0, 1, 1),
            iface(2, 0, 1, 2),
            iface(2, 1, 1, 2, endpoint(UsbConstants.USB_DIR_IN)),
        )
        control = iface(0, 0, 1, 1)
        playback = iface(1, 1, 1, 2, endpoint(UsbConstants.USB_DIR_OUT))
        xmos = device("XMOS usb audio", 0x20B1, 0x000A, control, iface(1, 0, 1, 2), playback)
        attach(remote, xmos)
        every { manager.hasPermission(remote) } returns false
        every { manager.hasPermission(xmos) } returns true
    }

    @Test
    fun monitorUsesXmosPermissionInsteadOfRemotePermission() {
        val dac = monitor().state.value.dac
        assertThat(dac?.vendorId).isEqualTo(0x20B1)
        assertThat(dac?.productId).isEqualTo(0x000A)
        assertThat(dac?.usbPermissionGranted).isTrue()
    }

    @Test
    fun permittedPlaybackDacArmsExclusiveDespiteUnpermittedRemote() {
        assertThat(player().exclusiveUsbWanted()).isTrue()
    }

    @Test
    fun tvAudioPolicyStillDisablesExclusiveWithPermittedPlaybackDac() {
        val player = player()
        every { player.isTvAudioOnly } returns true
        assertThat(player.exclusiveUsbWanted()).isFalse()
    }

    @Test
    fun permissionDialogTargetsPlaybackDac() {
        every { manager.hasPermission(xmos) } returns false
        monitor().requestPermission()
        verify(exactly = 1) { manager.requestPermission(xmos, any()) }
        verify(exactly = 0) { manager.requestPermission(remote, any()) }
    }

    @Test
    fun exclusiveOpenIgnoresUnpermittedRemoteBeforePermittedDac() {
        assertThat(ExclusiveUsbOutput(context).canOpen()).isTrue()
    }

    @Test
    fun remotePermissionDoesNotAuthorizePlaybackDac() {
        every { manager.hasPermission(remote) } returns true
        every { manager.hasPermission(xmos) } returns false
        assertThat(ExclusiveUsbOutput(context).canOpen()).isFalse()
    }

    @Test
    fun driverDiscoverySkipsCaptureOnlyRemoteInEitherBusOrder() {
        assertThat(driver().findUsbAudioDevice()).isSameInstanceAs(xmos)
        attach(xmos, remote)
        assertThat(driver().findUsbAudioDevice()).isSameInstanceAs(xmos)
    }

    @Test
    fun hardwareVolumeIgnoresRemoteWhenOnlyOnePlaybackDacExists() {
        assertThat(UsbVolumeController.findPermittedAudioDevice(manager)).isSameInstanceAs(xmos)
    }

    @Test
    fun captureOnlyRemoteIsNotAnAvailableDac() {
        attach(remote)
        assertThat(monitor().state.value.dac).isNull()
        assertThat(driver().findUsbAudioDevice()).isNull()
        assertThat(ExclusiveUsbOutput(context).canOpen()).isFalse()
    }

    @Test
    fun deviceAudioClassDoesNotMakeACaptureOnlyRemoteAPlaybackDac() {
        every { remote.deviceClass } returns UsbConstants.USB_CLASS_AUDIO
        attach(remote)
        assertThat(monitor().state.value.dac).isNull()
    }

    @Test
    fun captureOnlyRemoteDoesNotEnableExclusiveAvailability() {
        attach(remote)
        val availability = UsbExclusiveState(context)
        availability.refresh()
        assertThat(availability.isAvailable.value).isFalse()
    }

    @Test
    fun playbackDacEnablesExclusiveAvailability() {
        val availability = UsbExclusiveState(context)
        availability.refresh()
        assertThat(availability.isAvailable.value).isTrue()
    }

    @Test
    fun hardwareVolumeDoesNotFollowCaptureOnlyProductHint() {
        every { manager.hasPermission(remote) } returns true
        assertThat(UsbVolumeController.findPermittedAudioDevice(manager, "SG Control Mic")).isNull()
    }

    @Test
    fun twoPlaybackDacsStillNeedAProductHintForHardwareVolume() {
        val other = device("Other DAC", 3, 3, control, playback)
        every { manager.hasPermission(other) } returns true
        attach(remote, xmos, other)
        assertThat(UsbVolumeController.findPermittedAudioDevice(manager)).isNull()
        assertThat(UsbVolumeController.findPermittedAudioDevice(manager, "XMOS usb audio"))
            .isSameInstanceAs(xmos)
    }

    @Test
    fun nonAudioAndBulkOutEndpointsAreNotPlaybackDacs() {
        val bulkAudio = device(
            "Bulk audio", 1, 1,
            iface(1, 1, 1, 2, endpoint(UsbConstants.USB_DIR_OUT, UsbConstants.USB_ENDPOINT_XFER_BULK)),
        )
        val hid = device("HID", 2, 2, iface(1, 1, 3, 2, endpoint(UsbConstants.USB_DIR_OUT)))
        attach(bulkAudio, hid)
        assertThat(driver().findUsbAudioDevice()).isNull()
        assertThat(monitor().state.value.dac).isNull()
    }

    @Test
    fun forceClaimsControlThenPlaybackAndClosesOnStreamingClaimFailure() {
        val conn = mockk<UsbDeviceConnection>(relaxed = true)
        every { manager.openDevice(xmos) } returns conn
        every { conn.claimInterface(control, true) } returns true
        every { conn.claimInterface(playback, true) } returns false
        val driver = driver()
        assertThat(driver.openDevice(xmos)).isNull()
        assertThat(driver.lastOpenError).contains("interface 1 could not be claimed")
        verifyOrder {
            conn.claimInterface(control, true)
            conn.claimInterface(playback, true)
            conn.close()
        }
        verify(exactly = 0) { conn.fileDescriptor }
    }

    @Test
    fun forceClaimsBothInterfacesBeforeHandingOffTheDescriptor() {
        val conn = mockk<UsbDeviceConnection>(relaxed = true)
        every { manager.openDevice(xmos) } returns conn
        every { conn.claimInterface(control, true) } returns true
        every { conn.claimInterface(playback, true) } returns true
        val boundary = IllegalStateException("Stop before native descriptor handoff")
        every { conn.fileDescriptor } throws boundary
        assertThat(assertThrows(IllegalStateException::class.java) { driver().openDevice(xmos) })
            .isSameInstanceAs(boundary)
        verifyOrder {
            conn.claimInterface(control, true)
            conn.claimInterface(playback, true)
            conn.fileDescriptor
        }
    }

    private fun monitor(): UsbDacMonitor {
        val scope = CoroutineScope(SupervisorJob())
        scope.cancel()
        return UsbDacMonitor(context, scope).also { it.refresh() }
    }

    private fun player(): MusicPlayer {
        val monitor = monitor()
        return mockk {
            every { isTvAudioOnly } returns false
            every { isCasting } returns false
            every { bitPerfectEnabled } returns true
            every { usbExclusivePrefEnabled } returns true
            every { usbReleasedWhilePaused } returns false
            every { usbDacMonitor } returns monitor
        }
    }

    private fun driver(): UsbAudioDevice =
        UsbAudioDevice::class.java.getDeclaredConstructor(Context::class.java).run {
            isAccessible = true
            newInstance(context)
        }

    private fun attach(vararg devices: UsbDevice) {
        every { manager.deviceList } returns linkedMapOf(*devices.map { it.deviceName to it }.toTypedArray())
    }

    private fun device(name: String, vendor: Int, product: Int, vararg interfaces: UsbInterface): UsbDevice =
        mockk<UsbDevice> {
            every { productName } returns name
            every { deviceName } returns "/dev/bus/usb/$vendor/$product"
            every { deviceClass } returns 0
            every { vendorId } returns vendor
            every { productId } returns product
            every { interfaceCount } returns interfaces.size
            interfaces.forEachIndexed { index, iface -> every { getInterface(index) } returns iface }
        }

    private fun iface(id: Int, alt: Int, cls: Int, sub: Int, vararg endpoints: UsbEndpoint): UsbInterface =
        mockk<UsbInterface> {
            every { getId() } returns id
            every { alternateSetting } returns alt
            every { interfaceClass } returns cls
            every { interfaceSubclass } returns sub
            every { endpointCount } returns endpoints.size
            endpoints.forEachIndexed { index, endpoint -> every { getEndpoint(index) } returns endpoint }
        }

    private fun endpoint(direction: Int, type: Int = UsbConstants.USB_ENDPOINT_XFER_ISOC): UsbEndpoint =
        mockk<UsbEndpoint> {
            every { getDirection() } returns direction
            every { getType() } returns type
            every { address } returns (direction or 1)
            every { maxPacketSize } returns 512
            every { interval } returns 1
        }
}
