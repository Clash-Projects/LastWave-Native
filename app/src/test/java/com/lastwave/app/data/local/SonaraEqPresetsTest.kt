package com.lastwave.app.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SonaraEqPresetsTest {
    private fun gain(preset: EqPreset, hz: Int): Float =
        preset.gainsDb[EQ_BAND_FREQS_HZ.indexOf(hz)]

    @Test
    fun `reference curves reach all fifteen bands without clipping at the old eight dB limit`() {
        EqualizerPresets.BASS_PRESETS.forEach { preset ->
            assertEquals(EQ_BAND_FREQS_HZ.size, preset.gainsDb.size)
            assertTrue(preset.gainsDb.all { it.isFinite() && it in -EQ_MAX_GAIN_DB..EQ_MAX_GAIN_DB })
            assertEquals(preset, EqualizerPresets.byName(preset.name.lowercase()))
        }
        assertEquals(12f, EQ_MAX_GAIN_DB, 0f)
        assertEquals(9.4f, gain(EqualizerPresets.SUB_BASS, 25), 0.001f)
        assertTrue(gain(EqualizerPresets.HARDSTYLE, 63) > 11f)
        assertEquals(-12f, gain(EqualizerPresets.HARDSTYLE, 250), 0.001f)
        assertEquals(-10f, gain(EqualizerPresets.HARDSTYLE, 16000), 0.001f)
    }

    @Test
    fun `mapping preserves reference frequencies and interpolates between octave bands`() {
        assertEquals(0f, gain(EqualizerPresets.SUB_BASS, 1000), 0.001f)
        assertEquals(-1f, gain(EqualizerPresets.BASS_HEAVY, 4000), 0.001f)
        assertEquals(0f, gain(EqualizerPresets.BASS_HEAVY, 16000), 0.001f)
        // 40 Hz sits between the source's 31 and 62 Hz anchors in log space.
        val expected = 9.4 + (8.5 - 9.4) * kotlin.math.ln(40.0 / 31.0) / kotlin.math.ln(62.0 / 31.0)
        assertEquals(expected.toFloat(), gain(EqualizerPresets.SUB_BASS, 40), 0.001f)
    }

    @Test
    fun `fader labels keep distinct fractional kilohertz frequencies`() {
        assertEquals("1K", eqBandLabel(1000))
        assertEquals("1.6K", eqBandLabel(1600))
        assertEquals("2.5K", eqBandLabel(2500))
        assertEquals("6.3K", eqBandLabel(6300))
        assertEquals("16K", eqBandLabel(16000))
    }

    @Test
    fun `reference preset names are reserved from custom presets`() {
        EqualizerPresets.BASS_PRESETS.forEach {
            assertTrue(eqPresetNameProblem(it.name, EqualizerSettings()) != null)
        }
    }
}
