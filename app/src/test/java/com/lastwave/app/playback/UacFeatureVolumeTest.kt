package com.lastwave.app.playback

import android.hardware.usb.UsbDeviceConnection
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import org.junit.Test

class UacFeatureVolumeTest {

    private fun hexToBytes(hex: String): ByteArray =
        ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }

    private fun shortToLe(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
    )

    private fun rangePayload(min: Int, max: Int, res: Int): ByteArray = byteArrayOf(
        0x01, 0x00,
        (min and 0xFF).toByte(), ((min shr 8) and 0xFF).toByte(),
        (max and 0xFF).toByte(), ((max shr 8) and 0xFF).toByte(),
        (res and 0xFF).toByte(), ((res shr 8) and 0xFF).toByte(),
    )

    // Captured 288-byte descriptors from CX31993 384Khz HIFI AUDIO (vid=0x6cb pid=0x1595):
    // FU 0x02 has bmaControls = [ch0=0x03 (Mute only), ch1=0x0c (Vol only), ch2=0x0c (Vol only)].
    private val cx31993Descriptors = hexToBytes(
        "12010102ef020140cb06951502000102000109020e01030104a032080b000201" +
            "00200009040000000101200009240100020440000008240a0903070000112402" +
            "01010100090203000000000000001224060201030000000c0000000c00000000" +
            "0c24030302030002090000000904010000010220000904010101010220001024" +
            "01010001010000000203000000000624020102100705010dc000010825010000" +
            "0202000904010201010220001024010100010100000002030000000006240201" +
            "03180705010d2001010825010000020200090401030101022000102401010001" +
            "010000000203000000000624020104200705010d800101082501000002020008" +
            "0b020103000000090402000103000000092111010001223f0007058303400007",
    )

    @Test
    fun attachUnmutesMasterCh0OnSplitMuteVolumeFeatureUnit() {
        val volumes = mutableMapOf(1 to 0, 2 to 0)
        val mutes = mutableMapOf(0 to 1)
        val conn = mockk<UsbDeviceConnection>()
        every { conn.rawDescriptors } returns cx31993Descriptors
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
                reqType == 0xA1 && req == 0x02 && cs == 0x02 && ch in 1..2 -> {
                    rangePayload(-12800, 0, 256).copyInto(buf)
                    8
                }
                reqType == 0xA1 && (req == 0x01 || req == 0x81) && cs == 0x02 && ch in 1..2 -> {
                    shortToLe(volumes.getValue(ch)).copyInto(buf)
                    2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x02 && ch in 1..2 -> {
                    volumes[ch] = ((buf[0].toInt() and 0xFF) or ((buf[1].toInt() and 0xFF) shl 8)).toShort().toInt()
                    2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x01 && ch == 0 -> {
                    mutes[0] = buf[0].toInt() and 0xFF
                    1
                }
                else -> -1
            }
        }

        val fu = UacFeatureVolume(conn, controlInterfaceId = 0)
        assertThat(fu.attach()).isTrue()
        assertThat(mutes[0]).isEqualTo(0)

        assertThat(fu.setNormalized(0f)).isTrue()
        assertThat(mutes[0]).isEqualTo(1)

        assertThat(fu.setNormalized(0.5f)).isTrue()
        assertThat(mutes[0]).isEqualTo(0)
    }

    @Test
    fun parkUnityAndUnmuteClearsCh0MuteAndParksCh12AtZeroDbWhenAttachFails() {
        val volumes = mutableMapOf(1 to -12800, 2 to -12800)
        val mutes = mutableMapOf(0 to 1)
        val conn = mockk<UsbDeviceConnection>()
        every { conn.rawDescriptors } returns cx31993Descriptors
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
                reqType == 0xA1 && req == 0x02 && cs == 0x02 && ch in 1..2 -> {
                    rangePayload(-12800, 0, 256).copyInto(buf)
                    8
                }
                // Simulate stuck/slow readback so attach() fails closed (hardwareVolume=false)
                reqType == 0xA1 && (req == 0x01 || req == 0x81) && cs == 0x02 && ch in 1..2 -> {
                    shortToLe(-12800).copyInto(buf)
                    2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x02 && ch in 1..2 -> {
                    volumes[ch] = ((buf[0].toInt() and 0xFF) or ((buf[1].toInt() and 0xFF) shl 8)).toShort().toInt()
                    2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x01 && ch == 0 -> {
                    mutes[0] = buf[0].toInt() and 0xFF
                    1
                }
                else -> -1
            }
        }

        val fu = UacFeatureVolume(conn, controlInterfaceId = 0)
        assertThat(fu.attach()).isFalse()
        assertThat(mutes[0]).isEqualTo(1)

        fu.parkUnityAndUnmute()
        assertThat(mutes[0]).isEqualTo(0)
        assertThat(volumes[1]).isEqualTo(0)
        assertThat(volumes[2]).isEqualTo(0)
    }

    @Test
    fun regularMasterChannelDacRemainsUnchangedAndSkipsMicFeatureUnitsOnPark() {
        // Synthetic descriptor with capture FU 0x05 (mic terminal 0x0201) + playback FU 0x02 (headphones 0x0302)
        val dualFuDescriptors = byteArrayOf(
            0x09, 0x04, 0x00, 0x00, 0x00, 0x01, 0x01, 0x20, 0x00, // AC interface 0
            0x0C, 0x24, 0x06, 0x05, 0x04, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, // Capture FU 0x05
            0x09, 0x24, 0x03, 0x06, 0x01, 0x01, 0x00, 0x05, 0x00, // USB Streaming OT (capture) -> src 0x05
            0x0C, 0x24, 0x06, 0x02, 0x01, 0x0F, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, // Playback FU 0x02
            0x0C, 0x24, 0x03, 0x03, 0x02, 0x03, 0x00, 0x02, 0x09, 0x00, 0x00, 0x00, // Headphones OT -> src 0x02
        )
        val touchedUnits = mutableSetOf<Int>()
        val volumes = mutableMapOf(0 to 0)
        val mutes = mutableMapOf(0 to 1)
        val conn = mockk<UsbDeviceConnection>()
        every { conn.rawDescriptors } returns dualFuDescriptors
        every { conn.controlTransfer(any(), any(), any(), any(), any(), any(), any()) } answers {
            val reqType = arg<Int>(0)
            val req = arg<Int>(1)
            val wValue = arg<Int>(2)
            val wIndex = arg<Int>(3)
            val buf = arg<ByteArray>(4)
            val unit = (wIndex shr 8) and 0xFF
            val cs = (wValue shr 8) and 0xFF
            val ch = wValue and 0xFF
            touchedUnits += unit
            if (unit != 0x02) return@answers -1
            when {
                reqType == 0xA1 && req == 0x02 && cs == 0x02 && ch == 0 -> {
                    rangePayload(-15872, 0, 256).copyInto(buf)
                    8
                }
                reqType == 0xA1 && (req == 0x01 || req == 0x81) && cs == 0x02 && ch == 0 -> {
                    shortToLe(volumes.getValue(0)).copyInto(buf)
                    2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x02 && ch == 0 -> {
                    volumes[0] = ((buf[0].toInt() and 0xFF) or ((buf[1].toInt() and 0xFF) shl 8)).toShort().toInt()
                    2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x01 && ch == 0 -> {
                    mutes[0] = buf[0].toInt() and 0xFF
                    1
                }
                else -> -1
            }
        }

        val fu = UacFeatureVolume(conn, controlInterfaceId = 0)
        assertThat(fu.attach()).isTrue()
        assertThat(mutes[0]).isEqualTo(0)

        touchedUnits.clear()
        fu.parkUnityAndUnmute()
        assertThat(touchedUnits).containsExactly(0x02)
        assertThat(mutes[0]).isEqualTo(0)
        assertThat(volumes[0]).isEqualTo(0)
    }

    // Captured 313-byte descriptors from JLab JBuds Lux USB (vid=0x3654 pid=0x4a55, UAC 1.0):
    // Playback chain: IT 0x01 -> FU 0x02 (ch0=Mute, ch1=Vol, ch2=Vol) -> SEL 0x08 -> OT 0x03 (Speaker).
    // Capture chain:  IT 0x04 -> FU 0x05 -> SEL 0x07 -> OT 0x06 (USB Streaming).
    private val jlabJBudsLuxDescriptors = hexToBytes(
        "12011001ef0201405436554a000101020301090227010401008032080b000301" +
            "0200050904000000010100050a2401000155000201020c240201010100020300" +
            "00000a240602010101020200072405080102000924030301030008000c240204" +
            "1020001000000000092406050401030000072405070105000924030601010207" +
            "0009040100000102000009040101010102000007240101010100112402010202" +
            "100344ac0080bb00007701090503098001010000072501010000000904010201" +
            "0102000007240101010100112402010203180344ac0080bb0000770109050309" +
            "4002010000072501010000000904020000010200000904020101010200000724" +
            "01060101000b24020101021001803e0009058305200001000007250100000000" +
            "09040300010300000009210001000122330007058203100001",
    )

    @Test
    fun jlabJBudsLuxSelectorTopologyUnmutesCh0AndSkipsMicFuOnPark() {
        val touchedUnits = mutableSetOf<Int>()
        val volumes = mutableMapOf(1 to -6400, 2 to -6400)
        val mutes = mutableMapOf(0 to 1)
        val conn = mockk<UsbDeviceConnection>()
        every { conn.rawDescriptors } returns jlabJBudsLuxDescriptors
        every { conn.controlTransfer(any(), any(), any(), any(), any(), any(), any()) } answers {
            val reqType = arg<Int>(0)
            val req = arg<Int>(1)
            val wValue = arg<Int>(2)
            val wIndex = arg<Int>(3)
            val buf = arg<ByteArray>(4)
            val unit = (wIndex shr 8) and 0xFF
            val cs = (wValue shr 8) and 0xFF
            val ch = wValue and 0xFF
            touchedUnits += unit
            if (unit != 0x02) return@answers -1
            when {
                reqType == 0xA1 && req == 0x82 && cs == 0x02 && ch in 1..2 -> {
                    shortToLe(-12800).copyInto(buf); 2
                }
                reqType == 0xA1 && req == 0x83 && cs == 0x02 && ch in 1..2 -> {
                    shortToLe(0).copyInto(buf); 2
                }
                reqType == 0xA1 && req == 0x84 && cs == 0x02 && ch in 1..2 -> {
                    shortToLe(256).copyInto(buf); 2
                }
                reqType == 0xA1 && req == 0x81 && cs == 0x02 && ch in 1..2 -> {
                    shortToLe(volumes.getValue(ch)).copyInto(buf); 2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x02 && ch in 1..2 -> {
                    volumes[ch] = ((buf[0].toInt() and 0xFF) or ((buf[1].toInt() and 0xFF) shl 8)).toShort().toInt()
                    2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x01 && ch == 0 -> {
                    mutes[0] = buf[0].toInt() and 0xFF
                    1
                }
                else -> -1
            }
        }

        val fu = UacFeatureVolume(conn, controlInterfaceId = 0)
        // Before fix, parkUnityAndUnmute() missed FU 0x02 behind Selector 0x08
        // and exited early because allFeatureUnits had both playback (0x02) and mic (0x05).
        fu.parkUnityAndUnmute()
        assertThat(touchedUnits).containsExactly(0x02)
        assertThat(mutes[0]).isEqualTo(0)
        assertThat(volumes[1]).isEqualTo(0)
        assertThat(volumes[2]).isEqualTo(0)

        mutes[0] = 1
        assertThat(fu.attach()).isTrue()
        assertThat(mutes[0]).isEqualTo(0)
    }

    @Test
    fun uac1MinRaw32768WithNarrowRangeDoesNotThrowCoerceIn() {
        val volumes = mutableMapOf(0 to -32512)
        val conn = mockk<UsbDeviceConnection>()
        every { conn.rawDescriptors } returns null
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
                reqType == 0xA1 && req == 0x82 && cs == 0x02 && ch == 0 -> {
                    shortToLe(-32768).copyInto(buf); 2
                }
                reqType == 0xA1 && req == 0x83 && cs == 0x02 && ch == 0 -> {
                    shortToLe(-32512).copyInto(buf); 2
                }
                reqType == 0xA1 && req == 0x84 && cs == 0x02 && ch == 0 -> {
                    shortToLe(512).copyInto(buf); 2
                }
                reqType == 0xA1 && req == 0x81 && cs == 0x02 && ch == 0 -> {
                    shortToLe(volumes.getValue(0)).copyInto(buf); 2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x02 && ch == 0 -> {
                    volumes[0] = ((buf[0].toInt() and 0xFF) or ((buf[1].toInt() and 0xFF) shl 8)).toShort().toInt()
                    2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x01 && ch == 0 -> 1
                else -> -1
            }
        }

        val fu = UacFeatureVolume(conn, controlInterfaceId = 0)
        // Regression for CBHT Audio crash: must not throw IllegalArgumentException on coerceIn
        fu.attach()
    }

    @Test
    fun softwareFallbackMatchesHardwareLevelAtEveryStep() {
        for (step in 1..15) {
            val volume = step / 15f
            val hardwareDb = UacFeatureVolume.encodedVolume(volume) / 256.0
            val softwareDb = 20 * kotlin.math.log10(UacFeatureVolume.perceptualLinearGain(volume).toDouble())
            assertThat(softwareDb).isWithin(1.0).of(hardwareDb)
        }
    }

    @Test
    fun unmutesAfterMuteThatTimedOutButReachedTheDac() {
        var volume = 0
        var muted = 0
        val conn = mockk<UsbDeviceConnection>()
        every { conn.rawDescriptors } returns null
        every { conn.controlTransfer(any(), any(), any(), any(), any(), any(), any()) } answers {
            val reqType = arg<Int>(0)
            val req = arg<Int>(1)
            val wValue = arg<Int>(2)
            val buf = arg<ByteArray>(4)
            val unit = (arg<Int>(3) shr 8) and 0xFF
            val cs = (wValue shr 8) and 0xFF
            if (unit != 0x02 || (wValue and 0xFF) != 0) return@answers -1
            when {
                reqType == 0xA1 && req == 0x01 && cs == 0x02 -> {
                    shortToLe(volume).copyInto(buf); 2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x02 -> {
                    volume = ((buf[0].toInt() and 0xFF) or ((buf[1].toInt() and 0xFF) shl 8)).toShort().toInt()
                    2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x01 -> {
                    muted = buf[0].toInt()
                    if (muted == 1) -1 else 1
                }
                else -> -1
            }
        }

        val fu = UacFeatureVolume(conn, controlInterfaceId = 0)
        assertThat(fu.attach()).isTrue()
        fu.setNormalized(0f)
        assertThat(muted).isEqualTo(1)
        fu.setNormalized(0.5f)
        assertThat(muted).isEqualTo(0)
    }

    @Test
    fun verifiedWriteSucceedsWhenEveryChannelMatchesTarget() {
        val state = mutableMapOf(1 to 0, 2 to 0)
        val ok = UacFeatureVolume.applyVerifiedChannelWrites(
            channels = intArrayOf(1, 2),
            target = -3072,
            write = { ch, value -> state[ch] = value; true },
            read = { ch -> state[ch] },
        )
        assertThat(ok).isTrue()
        assertThat(state).containsExactly(1, -3072, 2, -3072)
    }

    @Test
    fun verifiedWriteFailsClosedWhenAnyChannelWriteFails() {
        val written = mutableListOf<Int>()
        val ok = UacFeatureVolume.applyVerifiedChannelWrites(
            channels = intArrayOf(1, 2),
            target = -2048,
            write = { ch, _ -> written += ch; ch != 2 },
            read = { -2048 },
        )
        assertThat(ok).isFalse()
        assertThat(written).containsExactly(1, 2).inOrder()
    }

    @Test
    fun verifiedWriteFailsClosedOnReadbackMismatchOrUnreadable() {
        val mismatch = UacFeatureVolume.applyVerifiedChannelWrites(
            channels = intArrayOf(1, 2),
            target = -2560,
            write = { _, _ -> true },
            read = { ch -> if (ch == 1) -2560 else -512 },
        )
        assertThat(mismatch).isFalse()

        val unreadable = UacFeatureVolume.applyVerifiedChannelWrites(
            channels = intArrayOf(0),
            target = -2560,
            write = { _, _ -> true },
            read = { null },
        )
        assertThat(unreadable).isFalse()
    }

    @Test
    fun verifiedWriteRejectsEmptyChannelList() {
        val ok = UacFeatureVolume.applyVerifiedChannelWrites(
            channels = IntArray(0),
            target = -1024,
            write = { _, _ -> true },
            read = { -1024 },
        )
        assertThat(ok).isFalse()
    }

    @Test
    fun muteSucceedsOnDacWithoutSeparateMuteControlWhenVolumeVerifies() {
        var volume = 0
        val conn = mockk<UsbDeviceConnection>()
        every { conn.rawDescriptors } returns null
        every { conn.controlTransfer(any(), any(), any(), any(), any(), any(), any()) } answers {
            val reqType = arg<Int>(0)
            val req = arg<Int>(1)
            val wValue = arg<Int>(2)
            val buf = arg<ByteArray>(4)
            val unit = (arg<Int>(3) shr 8) and 0xFF
            val cs = (wValue shr 8) and 0xFF
            if (unit != 0x02 || (wValue and 0xFF) != 0) return@answers -1
            when {
                reqType == 0xA1 && req == 0x01 && cs == 0x02 -> {
                    shortToLe(volume).copyInto(buf); 2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x02 -> {
                    volume = ((buf[0].toInt() and 0xFF) or ((buf[1].toInt() and 0xFF) shl 8)).toShort().toInt()
                    2
                }
                else -> -1
            }
        }

        val fu = UacFeatureVolume(conn, controlInterfaceId = 0)
        assertThat(fu.attach()).isTrue()
        assertThat(fu.setNormalized(0f)).isTrue()
        assertThat(volume).isEqualTo(UacFeatureVolume.MUTE.toShort().toInt())
    }

    @Test
    fun safeStartupRawCapsLoudLevelsAndPreservesQuieterOnes() {
        assertThat(UacFeatureVolume.safeStartupRaw(0, -15872, 0))
            .isEqualTo(UacFeatureVolume.STARTUP_SAFETY_CAP_RAW)
        assertThat(UacFeatureVolume.safeStartupRaw(-2560, -15872, 0))
            .isEqualTo(UacFeatureVolume.STARTUP_SAFETY_CAP_RAW)
        assertThat(UacFeatureVolume.safeStartupRaw(-12800, -15872, 0))
            .isEqualTo(-12800)
        assertThat(UacFeatureVolume.safeStartupRaw(null, -15872, 0))
            .isEqualTo(UacFeatureVolume.STARTUP_SAFETY_CAP_RAW)
        assertThat(UacFeatureVolume.safeStartupRaw(0, -6400, 0))
            .isEqualTo(-6400)
        // 3 dB step grid [-60 dB..0 dB] cannot represent -40 dB; floors to -42 dB.
        assertThat(UacFeatureVolume.safeStartupRaw(0, -15360, 0, resRaw = 768))
            .isEqualTo(-10752)
    }

    @Test
    fun attachAlignsSafetyCapDownwardOnCoarseStepDac() {
        val volumes = mutableMapOf(1 to 0, 2 to 0)
        val mutes = mutableMapOf(0 to 1)
        val conn = mockk<UsbDeviceConnection>()
        every { conn.rawDescriptors } returns cx31993Descriptors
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
                reqType == 0xA1 && req == 0x02 && cs == 0x02 && ch in 1..2 -> {
                    // Range [-60 dB..0 dB] in 3 dB (768) steps.
                    rangePayload(-15360, 0, 768).copyInto(buf)
                    8
                }
                reqType == 0xA1 && (req == 0x01 || req == 0x81) && cs == 0x02 && ch in 1..2 -> {
                    shortToLe(volumes.getValue(ch)).copyInto(buf)
                    2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x02 && ch in 1..2 -> {
                    val value = ((buf[0].toInt() and 0xFF) or ((buf[1].toInt() and 0xFF) shl 8)).toShort().toInt()
                    if ((value - (-15360)) % 768 != 0) return@answers -1
                    volumes[ch] = value
                    2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x01 && ch == 0 -> {
                    mutes[0] = buf[0].toInt() and 0xFF
                    1
                }
                else -> -1
            }
        }

        val fu = UacFeatureVolume(conn, controlInterfaceId = 0)
        assertThat(fu.attach()).isTrue()
        assertThat(fu.capFailed).isFalse()
        assertThat(volumes[1]).isEqualTo(-10752)
        assertThat(volumes[2]).isEqualTo(-10752)
        assertThat(mutes[0]).isEqualTo(0)
    }

    @Test
    fun attachCapsLoudDacToMinus40DbAndRestoreOriginalVolumesRestoresPriorLevel() {
        val volumes = mutableMapOf(1 to 0, 2 to 0)
        val mutes = mutableMapOf(0 to 1)
        val conn = mockk<UsbDeviceConnection>()
        every { conn.rawDescriptors } returns cx31993Descriptors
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
                reqType == 0xA1 && req == 0x02 && cs == 0x02 && ch in 1..2 -> {
                    rangePayload(-12800, 0, 256).copyInto(buf)
                    8
                }
                reqType == 0xA1 && (req == 0x01 || req == 0x81) && cs == 0x02 && ch in 1..2 -> {
                    shortToLe(volumes.getValue(ch)).copyInto(buf)
                    2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x02 && ch in 1..2 -> {
                    volumes[ch] = ((buf[0].toInt() and 0xFF) or ((buf[1].toInt() and 0xFF) shl 8)).toShort().toInt()
                    2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x01 && ch == 0 -> {
                    mutes[0] = buf[0].toInt() and 0xFF
                    1
                }
                else -> -1
            }
        }

        val fu = UacFeatureVolume(conn, controlInterfaceId = 0)
        assertThat(fu.attach()).isTrue()
        assertThat(volumes[1]).isEqualTo(UacFeatureVolume.STARTUP_SAFETY_CAP_RAW)
        assertThat(volumes[2]).isEqualTo(UacFeatureVolume.STARTUP_SAFETY_CAP_RAW)
        assertThat(mutes[0]).isEqualTo(0)

        fu.restoreOriginalVolumes()
        assertThat(volumes[1]).isEqualTo(0)
        assertThat(volumes[2]).isEqualTo(0)
        assertThat(mutes[0]).isEqualTo(0)
    }

    @Test
    fun attachFailsClosedWithoutUnmutingWhenSafetyCapIsRejectedOrIgnored() {
        val volumes = mutableMapOf(1 to 0, 2 to 0)
        val mutes = mutableMapOf(0 to 1)
        val conn = mockk<UsbDeviceConnection>()
        every { conn.rawDescriptors } returns cx31993Descriptors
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
                reqType == 0xA1 && req == 0x02 && cs == 0x02 && ch in 1..2 -> {
                    rangePayload(-12800, 0, 256).copyInto(buf)
                    8
                }
                reqType == 0xA1 && (req == 0x01 || req == 0x81) && cs == 0x02 && ch in 1..2 -> {
                    shortToLe(volumes.getValue(ch)).copyInto(buf)
                    2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x02 && ch in 1..2 -> {
                    val value = ((buf[0].toInt() and 0xFF) or ((buf[1].toInt() and 0xFF) shl 8)).toShort().toInt()
                    // Accept verification probes, reject the -40 dB startup cap on ch 2.
                    if (ch == 2 && value == UacFeatureVolume.STARTUP_SAFETY_CAP_RAW) {
                        -1
                    } else {
                        volumes[ch] = value
                        2
                    }
                }
                reqType == 0x21 && req == 0x01 && cs == 0x01 && ch == 0 -> {
                    mutes[0] = buf[0].toInt() and 0xFF
                    1
                }
                else -> -1
            }
        }

        val fu = UacFeatureVolume(conn, controlInterfaceId = 0)
        assertThat(fu.attach()).isFalse()
        assertThat(fu.capFailed).isTrue()
        assertThat(mutes[0]).isEqualTo(1)
        assertThat(volumes[1]).isEqualTo(0)
        assertThat(volumes[2]).isEqualTo(0)
    }

    @Test
    fun restoreOriginalVolumesPreservesPreAttachLevelAfterVolumeChanges() {
        val volumes = mutableMapOf(1 to -2560, 2 to -2560)
        val mutes = mutableMapOf(0 to 1)
        val conn = mockk<UsbDeviceConnection>()
        every { conn.rawDescriptors } returns cx31993Descriptors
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
                reqType == 0xA1 && req == 0x02 && cs == 0x02 && ch in 1..2 -> {
                    rangePayload(-12800, 0, 256).copyInto(buf)
                    8
                }
                reqType == 0xA1 && (req == 0x01 || req == 0x81) && cs == 0x02 && ch in 1..2 -> {
                    shortToLe(volumes.getValue(ch)).copyInto(buf)
                    2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x02 && ch in 1..2 -> {
                    volumes[ch] = ((buf[0].toInt() and 0xFF) or ((buf[1].toInt() and 0xFF) shl 8)).toShort().toInt()
                    2
                }
                reqType == 0x21 && req == 0x01 && cs == 0x01 && ch == 0 -> {
                    mutes[0] = buf[0].toInt() and 0xFF
                    1
                }
                else -> -1
            }
        }

        val fu = UacFeatureVolume(conn, controlInterfaceId = 0)
        assertThat(fu.attach()).isTrue()
        // Simulate listening level changes and parking unity for software volume.
        assertThat(fu.setNormalized(0.5f)).isTrue()
        assertThat(fu.setNormalized(1f)).isTrue()
        assertThat(volumes[1]).isEqualTo(0)

        fu.restoreOriginalVolumes()
        assertThat(volumes[1]).isEqualTo(-2560)
        assertThat(volumes[2]).isEqualTo(-2560)
    }
}
