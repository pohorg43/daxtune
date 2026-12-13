package com.daxtune.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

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

    /**
     * Regression: DRAW + linked + FLAT + zero delay must compile byte-identical L/R
     * even when the stored drawRightDb deliberately differs from drawLeftDb.
     * Both phases are exercised; exact equality is required for raw, dB and phase
     * (no tolerance), because compileChannel picks drawLeftDb for both channels
     * when drawLinked, and delayRightMs=0 applies no phase ramp.
     */
    @Test
    fun drawLinkedFlatZeroDelayProducesExactLeftRightEqualityLinearAndMinimum() {
        val leftDraw = drawCurve(seedOffset = 0f)
        val rightDraw = drawCurve(seedOffset = 7.5f) // deliberately differing stored curve
        assertNotEquals(leftDraw, rightDraw, "stored draw curves must differ for this regression to be meaningful")

        for (phase in listOf(ComplexEqPhaseMode.LINEAR, ComplexEqPhaseMode.MINIMUM)) {
            val state = ComplexEqTuningState(
                mode = ComplexEqEditMode.DRAW,
                phaseMode = phase,
                baseMode = ComplexEqBaseMode.FLAT,
                preampDb = -3.0f,
                delayRightMs = 0f,
                drawLeftDb = leftDraw,
                drawRightDb = rightDraw,
                drawLinked = true
            )
            val compiled = ComplexEqEngine.compile(state)
            assertEquals(ComplexEqEngine.RAW_CHANNEL_LEN, compiled.leftRaw.size, "leftRaw size $phase")
            assertEquals(ComplexEqEngine.RAW_CHANNEL_LEN, compiled.rightRaw.size, "rightRaw size $phase")
            assertEquals(ComplexEqEngine.BIN_COUNT, compiled.leftDb.size, "leftDb size $phase")
            assertEquals(ComplexEqEngine.BIN_COUNT, compiled.rightDb.size, "rightDb size $phase")
            assertEquals(compiled.leftRaw, compiled.rightRaw, "raw L/R must be exactly equal: $phase")
            assertEquals(compiled.leftDb, compiled.rightDb, "dB L/R must be exactly equal: $phase")
            assertEquals(
                compiled.leftPhaseDeg, compiled.rightPhaseDeg,
                "phase L/R must be exactly equal: $phase"
            )
        }
    }

    /**
     * Same DRAW/linked/FLAT setup but with drawLinked=false: proves the differing
     * stored drawRightDb is actually honored when unlinking, so the equality
     * above is not vacuous (e.g. caused by both curves being ignored).
     */
    @Test
    fun drawUnlinkedFlatZeroDelayHonorsDifferingRightCurve() {
        val leftDraw = drawCurve(seedOffset = 0f)
        val rightDraw = drawCurve(seedOffset = 7.5f)
        val state = ComplexEqTuningState(
            mode = ComplexEqEditMode.DRAW,
            phaseMode = ComplexEqPhaseMode.LINEAR,
            baseMode = ComplexEqBaseMode.FLAT,
            preampDb = -3.0f,
            delayRightMs = 0f,
            drawLeftDb = leftDraw,
            drawRightDb = rightDraw,
            drawLinked = false
        )
        val compiled = ComplexEqEngine.compile(state)
        assertNotEquals(compiled.leftRaw, compiled.rightRaw, "unlinked L/R raw must differ")
        assertNotEquals(compiled.leftDb, compiled.rightDb, "unlinked L/R dB must differ")
        // LINEAR phase is zero on both sides; magnitude carries the asymmetry.
        assertEquals(compiled.leftPhaseDeg, compiled.rightPhaseDeg, "unlinked LINEAR phase both zero")
        assertTrue(compiled.leftPhaseDeg.all { abs(it) < 0.1f }, "LINEAR phase zero")
    }

    /**
     * Control: OVERLAY_OEM with deliberately differing L/R OEM wire curves must
     * remain asymmetric even in DRAW + linked + zero-delay, because the OEM
     * complex curve is applied per-channel after the (linked) draw curve.
     */
    @Test
    fun drawLinkedOverlayOemWithDifferingOemCurvesRemainsAsymmetric() {
        val leftOem = oemRawCurve(magDb = -2.0f, phaseDeg = 20.0)
        val rightOem = oemRawCurve(magDb = 3.0f, phaseDeg = -35.0)
        assertNotEquals(leftOem, rightOem, "OEM wire curves must differ")
        assertTrue(ComplexEqEngine.hasNonFlatOemCurve(leftOem, rightOem), "OEM curves must be non-flat")

        val state = ComplexEqTuningState(
            mode = ComplexEqEditMode.DRAW,
            phaseMode = ComplexEqPhaseMode.LINEAR,
            baseMode = ComplexEqBaseMode.OVERLAY_OEM,
            preampDb = 0f,
            delayRightMs = 0f,
            drawLeftDb = drawCurve(seedOffset = 0f),
            drawRightDb = drawCurve(seedOffset = 7.5f),
            drawLinked = true
        )
        val compiled = ComplexEqEngine.compile(state, leftOem, rightOem)
        assertNotEquals(compiled.leftRaw, compiled.rightRaw, "OVERLAY_OEM L/R raw must differ")
        assertNotEquals(compiled.leftDb, compiled.rightDb, "OVERLAY_OEM L/R dB must differ")
        assertNotEquals(
            compiled.leftPhaseDeg, compiled.rightPhaseDeg,
            "OVERLAY_OEM L/R phase must differ"
        )
        // Spot-check magnitude ordering at a mid bin: right OEM (+3 dB) > left OEM (-2 dB).
        val k = 20
        assertTrue(
            compiled.rightDb[k] > compiled.leftDb[k] + 4.0f,
            "bin $k rightDb=${compiled.rightDb[k]} leftDb=${compiled.leftDb[k]}"
        )
    }

    /**
     * Non-trivial, smoothly-varying draw curve (77 bins, within the +/-24 dB
     * clamp) so linked equality is checked against real signal, not silence.
     */
    private fun drawCurve(seedOffset: Float): List<Float> =
        List(ComplexEqEngine.BIN_COUNT) { idx ->
            val x = idx.toDouble()
            val off = seedOffset.toDouble()
            (5.0 * kotlin.math.sin(x / 9.0 + off)
                + 3.0 * kotlin.math.sin(x / 3.5 + 1.0 + off * 0.7)).toFloat()
                .coerceIn(-12f, 12f)
        }

    /**
     * Builds a valid 155-int wire channel (shift + 77x Re/Im) with constant
     * magnitude/phase, matching decodeChannel/decodeComplexFloat expectations:
     * shift=0, Re/Im = round(32767 * 10^(dB/20) * (cos,sin)(phase)).
     * Bin 0 is forced real (Im=0) per the QMF convention enforced in compile.
     */
    private fun oemRawCurve(magDb: Float, phaseDeg: Double): List<Int> {
        val mag = 10.0.pow(magDb.toDouble() / 20.0)
        val ph = phaseDeg * PI / 180.0
        val re = (32767.0 * mag * cos(ph)).roundToInt().coerceIn(-32768, 32767)
        val im = (32767.0 * mag * sin(ph)).roundToInt().coerceIn(-32768, 32767)
        val raw = ArrayList<Int>(ComplexEqEngine.RAW_CHANNEL_LEN)
        raw.add(0) // shift
        for (k in 0 until ComplexEqEngine.BIN_COUNT) {
            raw.add(re)
            raw.add(if (k == 0) 0 else im)
        }
        return raw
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
