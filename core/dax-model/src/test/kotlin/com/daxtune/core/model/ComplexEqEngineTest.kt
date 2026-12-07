package com.daxtune.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.math.abs

class ComplexEqEngineTest {

    @Test
    fun flatStateCompilesToUnityZeroShift() {
        val state = ComplexEqTuningState(
            mode = ComplexEqEditMode.PARAMETRIC,
            phaseMode = ComplexEqPhaseMode.LINEAR,
            baseMode = ComplexEqBaseMode.FLAT,
            preampDb = 0f,
            filters = emptyList()
        )
        val compiled = ComplexEqEngine.compile(state)
        assertEquals(ComplexEqEngine.RAW_CHANNEL_LEN, compiled.leftRaw.size)
        assertEquals(0, compiled.leftRaw[0]) // shift = 0
        for (k in 0 until ComplexEqEngine.BIN_COUNT) {
            assertEquals(32767, compiled.leftRaw[1 + 2 * k])
            assertEquals(0, compiled.leftRaw[2 + 2 * k])
            assertTrue(abs(compiled.leftDb[k]) < 0.05f)
            assertTrue(abs(compiled.leftPhaseDeg[k]) < 0.1f)
        }
    }

    @Test
    fun peakBoostAutoScalesShiftAndMatchesTargetGain() {
        val state = ComplexEqTuningState(
            mode = ComplexEqEditMode.PARAMETRIC,
            phaseMode = ComplexEqPhaseMode.LINEAR,
            filters = listOf(
                PeqFilter(1L, PeqFilterType.PEAK, freqHz = 1312.5f, gainDb = 12.0f, q = 2.0f)
            )
        )
        val compiled = ComplexEqEngine.compile(state)
        assertTrue(compiled.leftRaw[0] >= 2, "Expected shift >= 2 for +12 dB boost, got ${compiled.leftRaw[0]}")
        // Bin 16 is exact 1312.5 Hz
        assertEquals(12.0f, compiled.leftDb[16], 0.15f)
        assertEquals(0.0f, compiled.leftPhaseDeg[16], 0.1f)
        // Far away bin (~20 kHz) stays near 0 dB
        assertEquals(0.0f, compiled.leftDb[70], 0.25f)
    }

    @Test
    fun minimumPhaseProducesNonZeroPhaseWhileLinearKeepsZeroPhase() {
        val filters = listOf(PeqFilter(1L, PeqFilterType.LOW_SHELF, freqHz = 250f, gainDb = 6.0f, q = 0.71f))
        val lin = ComplexEqEngine.compile(
            ComplexEqTuningState(phaseMode = ComplexEqPhaseMode.LINEAR, filters = filters)
        )
        val min = ComplexEqEngine.compile(
            ComplexEqTuningState(phaseMode = ComplexEqPhaseMode.MINIMUM, filters = filters)
        )
        assertTrue(lin.leftPhaseDeg.all { abs(it) < 0.1f })
        assertTrue(min.leftPhaseDeg.any { abs(it) > 8.0f })
        // Magnitudes should match closely
        assertEquals(lin.leftDb[4], min.leftDb[4], 0.15f)
    }

    @Test
    fun microDelayShiftsPhaseWithoutAlteringMagnitude() {
        val state = ComplexEqTuningState(
            mode = ComplexEqEditMode.PARAMETRIC,
            phaseMode = ComplexEqPhaseMode.LINEAR,
            delayRightMs = 0.5f,
            filters = emptyList()
        )
        val compiled = ComplexEqEngine.compile(state)
        for (k in 0 until ComplexEqEngine.BIN_COUNT) {
            assertEquals(0.0f, compiled.rightDb[k], 0.05f)
            assertEquals(0.0f, compiled.leftPhaseDeg[k], 0.05f)
        }
        // At 1031.25 Hz (bin 14), 0.5 ms delay is ~185.6 deg -> wrapped near +-174 deg
        assertTrue(abs(compiled.rightPhaseDeg[14]) > 150f)
    }

    @Test
    fun autoEqParserAndStoreRoundTrip() {
        val sample = """
            Preamp: -4.6 dB
            Filter 1: ON LSC Fc 85 Hz Gain 4.5 dB Q 0.70
            Filter 2: ON PK Fc 2400 Hz Gain -3.2 dB Q 2.10
            Filter 3: OFF HSC Fc 10 kHz Gain 2.0 dB Q 0.71
        """.trimIndent()
        val parsed = ComplexEqEngine.parseAutoEqText(sample)
        assertEquals(-4.6f, parsed.preampDb!!, 0.01f)
        assertEquals(3, parsed.filters.size)
        assertEquals(PeqFilterType.LOW_SHELF, parsed.filters[0].type)
        assertEquals(10000f, parsed.filters[2].freqHz, 0.1f)
        assertEquals(false, parsed.filters[2].enabled)

        val state = ComplexEqTuningState(
            mode = ComplexEqEditMode.PARAMETRIC,
            phaseMode = ComplexEqPhaseMode.MINIMUM,
            baseMode = ComplexEqBaseMode.OVERLAY_OEM,
            preampDb = -4.6f,
            delayRightMs = -0.35f,
            filters = parsed.filters
        )
        val encoded = ComplexEqEngine.serializeStore(mapOf("speaker_music" to state))
        val decoded = ComplexEqEngine.deserializeStore(encoded)["speaker_music"]!!
        assertEquals(state.phaseMode, decoded.phaseMode)
        assertEquals(state.baseMode, decoded.baseMode)
        assertEquals(state.preampDb, decoded.preampDb, 0.001f)
        assertEquals(state.delayRightMs, decoded.delayRightMs, 0.001f)
        assertEquals(state.filters.size, decoded.filters.size)
    }

    @Test
    fun ceqtPacketMatchesDap2WireLayout() {
        val flat = ComplexEqEngine.flatRawChannel()
        val cmd = DapEffectPacketEncoder.encodeComplexEqTuning(
            DapEffectPacketEncoder.AUDIO_DEVICE_OUT_SPEAKER,
            flat,
            flat
        )
        assertEquals(ParameterRegistry.FOURCC_CEQT, cmd.fourccId)
        assertEquals(2 + 2 * 155, cmd.values.size)
        assertEquals(2, cmd.values[0])
        assertEquals(155, cmd.values[1])
    }

    @Test
    fun supportsUpTo32ParametricFilters() {
        val text = buildString {
            appendLine("Preamp: -6.0 dB")
            for (i in 1..32) {
                val freq = 30.0 * Math.pow(600.0, (i - 1) / 31.0)
                appendLine("Filter $i: ON PK Fc ${freq.toInt()} Hz Gain 1.5 dB Q 4.0")
            }
        }
        val parsed = ComplexEqEngine.parseAutoEqText(text)
        assertEquals(32, parsed.filters.size)
        val compiled = ComplexEqEngine.compile(ComplexEqTuningState(filters = parsed.filters, preampDb = -6f))
        assertEquals(ComplexEqEngine.RAW_CHANNEL_LEN, compiled.leftRaw.size)
    }
}
