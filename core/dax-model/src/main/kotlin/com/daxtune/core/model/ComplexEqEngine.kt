package com.daxtune.core.model

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class PeqFilterType(val shortCode: String, val label: String) {
    PEAK("PK", "Peak"),
    LOW_SHELF("LS", "Low Shelf"),
    HIGH_SHELF("HS", "High Shelf"),
    HIGH_PASS("HP", "HPF"),
    LOW_PASS("LP", "LPF")
}

enum class PeqChannel(val code: String) {
    BOTH("LR"),
    LEFT("L"),
    RIGHT("R")
}

enum class ComplexEqPhaseMode {
    LINEAR,
    MINIMUM
}

enum class ComplexEqEditMode {
    PARAMETRIC,
    DRAW
}

enum class ComplexEqBaseMode {
    FLAT,
    OVERLAY_OEM
}

data class PeqFilter(
    val id: Long,
    val type: PeqFilterType = PeqFilterType.PEAK,
    val freqHz: Float = 1000f,
    val gainDb: Float = 0f,
    val q: Float = 1.41f,
    val channel: PeqChannel = PeqChannel.BOTH,
    val enabled: Boolean = true
)

data class ComplexEqTuningState(
    val mode: ComplexEqEditMode = ComplexEqEditMode.PARAMETRIC,
    val phaseMode: ComplexEqPhaseMode = ComplexEqPhaseMode.LINEAR,
    val baseMode: ComplexEqBaseMode = ComplexEqBaseMode.FLAT,
    val preampDb: Float = 0f,
    val delayRightMs: Float = 0f,
    val filters: List<PeqFilter> = defaultFilters(),
    val drawLeftDb: List<Float> = List(ComplexEqEngine.BIN_COUNT) { 0f },
    val drawRightDb: List<Float> = List(ComplexEqEngine.BIN_COUNT) { 0f },
    val drawLinked: Boolean = true
) {
    companion object {
        fun defaultFilters(): List<PeqFilter> = listOf(
            PeqFilter(id = 1L, type = PeqFilterType.LOW_SHELF, freqHz = 85f, gainDb = 0f, q = 0.71f),
            PeqFilter(id = 2L, type = PeqFilterType.PEAK, freqHz = 350f, gainDb = 0f, q = 1.2f),
            PeqFilter(id = 3L, type = PeqFilterType.PEAK, freqHz = 2500f, gainDb = 0f, q = 1.41f),
            PeqFilter(id = 4L, type = PeqFilterType.HIGH_SHELF, freqHz = 9500f, gainDb = 0f, q = 0.71f)
        )
    }
}

data class CompiledComplexEq(
    val leftRaw: List<Int>,
    val rightRaw: List<Int>,
    val leftDb: List<Float>,
    val rightDb: List<Float>,
    val leftPhaseDeg: List<Float>,
    val rightPhaseDeg: List<Float>
)

data class DecodedComplexChannel(
    val magnitudesDb: List<Float>,
    val phasesDeg: List<Float>
)

data class AutoEqParseResult(
    val preampDb: Float?,
    val filters: List<PeqFilter>,
    val skippedLines: Int
)

/**
 * Exact 77-band Hybrid QMF Complex Equalizer engine verified against libswdap_sp.so:
 * - Frequency table: libswdap_sp.so .rodata @ 0x700bc (77 floats at 48 kHz)
 * - DSP multiply:    libswdap_sp.so dap_cpdp_process @ 0x16f178: Y[k] = X[k] * ((Re + j*Im)/32768) * 2^shift
 * - Wire packet:     libswdap_sp.so Dap2Process::setParam @ 0x13c16c (`ceqt`, 2 + 2*155 ints)
 */
object ComplexEqEngine {
    const val BIN_COUNT = 77
    const val RAW_CHANNEL_LEN = 1 + 2 * BIN_COUNT // 155 ints: [shift, Re0, Im0, ..., Re76, Im76]
    const val SAMPLE_RATE_HZ = 48000.0
    const val MIN_FREQ_HZ = 20f
    const val MAX_FREQ_HZ = 20000f
    const val MIN_GAIN_DB = -24f
    const val MAX_GAIN_DB = 24f
    const val MIN_PREAMP_DB = -24f
    const val MAX_PREAMP_DB = 12f
    const val MIN_Q = 0.30f
    const val MAX_Q = 12.0f
    const val MIN_DELAY_MS = -2.0f
    const val MAX_DELAY_MS = 2.0f
    const val MAX_FILTERS = 32

    /**
     * Exact center frequencies (Hz) of Dolby's 77-subband hybrid QMF bank at 48 kHz,
     * extracted verbatim from libswdap_sp.so (.rodata @ 0x700bc).
     */
    val QMF_FREQS_HZ: FloatArray = FloatArray(BIN_COUNT) { idx ->
        when (idx) {
            0 -> 46.875f
            1 -> 46.875f
            2 -> 140.625f
            3 -> 140.625f
            4 -> 234.375f
            5 -> 281.25f
            6 -> 328.125f
            7 -> 421.875f
            8 -> 468.75f
            9 -> 515.625f
            10 -> 656.25f
            11 -> 656.25f
            12 -> 843.75f
            13 -> 843.75f
            14 -> 1031.25f
            15 -> 1218.75f
            else -> (idx - 16 + 3.5f) * 375.0f // 1312.5 Hz .. 23812.5 Hz
        }
    }

    /** Flat unity response [0, 32767, 0, 32767, 0, ...] = 0.0 dB, 0 deg across all 77 bins. */
    fun flatRawChannel(): List<Int> {
        val list = ArrayList<Int>(RAW_CHANNEL_LEN)
        list.add(0)
        repeat(BIN_COUNT) {
            list.add(32767)
            list.add(0)
        }
        return list
    }

    fun decodeChannel(raw: List<Int>): DecodedComplexChannel {
        if (raw.size < 3) return DecodedComplexChannel(emptyList(), emptyList())
        val hasHeader = raw.size % 2 == 1
        val shift = if (hasHeader) raw[0].coerceIn(-8, 8) else 0
        val startIdx = if (hasHeader) 1 else 0
        val scale = 2.0.pow(shift.toDouble()) / 32768.0
        val count = ((raw.size - startIdx) / 2).coerceAtMost(BIN_COUNT)
        val mags = ArrayList<Float>(count)
        val phases = ArrayList<Float>(count)
        for (i in 0 until count) {
            val re = raw[startIdx + i * 2].toDouble()
            val im = raw[startIdx + i * 2 + 1].toDouble()
            val mag = (hypot(re, im) * scale).coerceAtLeast(1e-4)
            mags.add((20.0 * log10(mag)).toFloat().coerceIn(-36f, 24f))
            phases.add(Math.toDegrees(atan2(im, re)).toFloat())
        }
        return DecodedComplexChannel(mags, phases)
    }

    fun hasNonFlatOemCurve(leftRaw: List<Int>, rightRaw: List<Int>): Boolean {
        fun channelNonFlat(raw: List<Int>): Boolean {
            val dec = decodeChannel(raw)
            if (dec.magnitudesDb.isEmpty()) return false
            return dec.magnitudesDb.any { abs(it) > 0.15f } || dec.phasesDeg.any { abs(it) > 1.0f }
        }
        return channelNonFlat(leftRaw) || channelNonFlat(rightRaw)
    }

    private fun decodeComplexFloat(raw: List<Int>?): Pair<DoubleArray, DoubleArray> {
        val re = DoubleArray(BIN_COUNT) { 1.0 }
        val im = DoubleArray(BIN_COUNT) { 0.0 }
        if (raw == null || raw.size < 3) return re to im
        val hasHeader = raw.size % 2 == 1
        val shift = if (hasHeader) raw[0].coerceIn(-8, 8) else 0
        val startIdx = if (hasHeader) 1 else 0
        val scale = 2.0.pow(shift.toDouble()) / 32768.0
        val count = ((raw.size - startIdx) / 2).coerceAtMost(BIN_COUNT)
        for (i in 0 until count) {
            re[i] = raw[startIdx + i * 2].toDouble() * scale
            im[i] = raw[startIdx + i * 2 + 1].toDouble() * scale
        }
        return re to im
    }

    private data class BiquadCoeffs(
        val b0: Double, val b1: Double, val b2: Double,
        val a0: Double, val a1: Double, val a2: Double
    )

    private fun computeRbjBiquad(filter: PeqFilter): BiquadCoeffs {
        val fc = filter.freqHz.toDouble().coerceIn(15.0, SAMPLE_RATE_HZ * 0.49)
        val q = filter.q.toDouble().coerceIn(0.15, 20.0)
        val gainDb = filter.gainDb.toDouble().coerceIn(-30.0, 24.0)
        val w0 = 2.0 * PI * fc / SAMPLE_RATE_HZ
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * q)
        val a = 10.0.pow(gainDb / 40.0) // sqrt(10^(dB/20))

        return when (filter.type) {
            PeqFilterType.PEAK -> BiquadCoeffs(
                b0 = 1.0 + alpha * a,
                b1 = -2.0 * cosW0,
                b2 = 1.0 - alpha * a,
                a0 = 1.0 + alpha / a,
                a1 = -2.0 * cosW0,
                a2 = 1.0 - alpha / a
            )
            PeqFilterType.LOW_SHELF -> {
                val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                BiquadCoeffs(
                    b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha),
                    b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0),
                    b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha),
                    a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha,
                    a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0),
                    a2 = (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha
                )
            }
            PeqFilterType.HIGH_SHELF -> {
                val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                BiquadCoeffs(
                    b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha),
                    b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0),
                    b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha),
                    a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha,
                    a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0),
                    a2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha
                )
            }
            PeqFilterType.LOW_PASS -> BiquadCoeffs(
                b0 = (1.0 - cosW0) / 2.0,
                b1 = 1.0 - cosW0,
                b2 = (1.0 - cosW0) / 2.0,
                a0 = 1.0 + alpha,
                a1 = -2.0 * cosW0,
                a2 = 1.0 - alpha
            )
            PeqFilterType.HIGH_PASS -> BiquadCoeffs(
                b0 = (1.0 + cosW0) / 2.0,
                b1 = -(1.0 + cosW0),
                b2 = (1.0 + cosW0) / 2.0,
                a0 = 1.0 + alpha,
                a1 = -2.0 * cosW0,
                a2 = 1.0 - alpha
            )
        }
    }

    /** Evaluates exact complex transfer function H(e^{j*2*pi*f/fs}) of a biquad at freqHz. */
    private fun evalBiquadComplex(c: BiquadCoeffs, freqHz: Double): Pair<Double, Double> {
        val w = 2.0 * PI * freqHz / SAMPLE_RATE_HZ
        val cos1 = cos(w)
        val sin1 = sin(w)
        val cos2 = cos(2.0 * w)
        val sin2 = sin(2.0 * w)

        val numRe = c.b0 + c.b1 * cos1 + c.b2 * cos2
        val numIm = -(c.b1 * sin1 + c.b2 * sin2)
        val denRe = c.a0 + c.a1 * cos1 + c.a2 * cos2
        val denIm = -(c.a1 * sin1 + c.a2 * sin2)
        val denMagSq = max(denRe * denRe + denIm * denIm, 1e-18)

        val re = (numRe * denRe + numIm * denIm) / denMagSq
        val im = (numIm * denRe - numRe * denIm) / denMagSq
        return re to im
    }

    /** Evaluates a single filter's magnitude in dB at any frequency (for smooth graph preview). */
    fun evalFilterMagnitudeDb(filter: PeqFilter, freqHz: Double): Float {
        if (!filter.enabled) return 0f
        if (filter.type != PeqFilterType.LOW_PASS && filter.type != PeqFilterType.HIGH_PASS && abs(filter.gainDb) < 1e-4f) {
            return 0f
        }
        val (re, im) = evalBiquadComplex(computeRbjBiquad(filter), freqHz)
        return (20.0 * log10(max(hypot(re, im), 1e-5))).toFloat()
    }

    /**
     * Minimum-phase approximation from log-magnitude via discrete odd-symmetric Hilbert transform
     * on the 77-bin frequency grid (used when Draw mode is combined with Minimum Phase).
     */
    private fun hilbertMinPhaseRad(dbBins: List<Float>): DoubleArray {
        val n = BIN_COUNT
        val lnMag = DoubleArray(n) { i ->
            val db = dbBins.getOrElse(i) { 0f }.toDouble()
            db * ln(10.0) / 20.0
        }
        val phase = DoubleArray(n)
        for (k in 1 until n) {
            val fk = QMF_FREQS_HZ[k].toDouble()
            var acc = 0.0
            for (j in 0 until n) {
                if (j == k) continue
                val fj = QMF_FREQS_HZ[j].toDouble()
                val diff = fj - fk
                if (abs(diff) < 1e-3) continue
                val df = when (j) {
                    0 -> 46.875
                    in 1..15 -> max(23.4375, (QMF_FREQS_HZ[j + 1] - QMF_FREQS_HZ[j - 1]) * 0.5)
                    n - 1 -> 375.0
                    else -> 375.0
                }
                acc += (lnMag[j] - lnMag[k]) * (2.0 * fk / (fj * fj - fk * fk)) * df
            }
            phase[k] = (-acc / PI).coerceIn(-PI, PI)
        }
        phase[0] = 0.0
        return phase
    }

    /**
     * Compiles user ComplexEqTuningState (PEQ or Draw + phase mode + preamp + L/R micro-delay
     * + optional OEM overlay) into native 155-int Q15 arrays ready for XML and `ceqt` live DSP.
     */
    fun compile(
        state: ComplexEqTuningState,
        oemLeftRaw: List<Int>? = null,
        oemRightRaw: List<Int>? = null
    ): CompiledComplexEq {
        val (oemLRe, oemLIm) = if (state.baseMode == ComplexEqBaseMode.OVERLAY_OEM) {
            decodeComplexFloat(oemLeftRaw)
        } else {
            DoubleArray(BIN_COUNT) { 1.0 } to DoubleArray(BIN_COUNT) { 0.0 }
        }
        val (oemRRe, oemRIm) = if (state.baseMode == ComplexEqBaseMode.OVERLAY_OEM) {
            decodeComplexFloat(oemRightRaw)
        } else {
            DoubleArray(BIN_COUNT) { 1.0 } to DoubleArray(BIN_COUNT) { 0.0 }
        }

        val left = compileChannel(
            isRight = false,
            state = state,
            oemRe = oemLRe,
            oemIm = oemLIm
        )
        val right = compileChannel(
            isRight = true,
            state = state,
            oemRe = oemRRe,
            oemIm = oemRIm
        )

        return CompiledComplexEq(
            leftRaw = left.raw,
            rightRaw = right.raw,
            leftDb = left.magDb,
            rightDb = right.magDb,
            leftPhaseDeg = left.phaseDeg,
            rightPhaseDeg = right.phaseDeg
        )
    }

    private data class ChannelCompileResult(
        val raw: List<Int>,
        val magDb: List<Float>,
        val phaseDeg: List<Float>
    )

    private fun compileChannel(
        isRight: Boolean,
        state: ComplexEqTuningState,
        oemRe: DoubleArray,
        oemIm: DoubleArray
    ): ChannelCompileResult {
        val reArr = DoubleArray(BIN_COUNT) { 1.0 }
        val imArr = DoubleArray(BIN_COUNT) { 0.0 }
        val preampLin = 10.0.pow(
            state.preampDb.toDouble().coerceIn(MIN_PREAMP_DB.toDouble(), MAX_PREAMP_DB.toDouble()) / 20.0
        )

        when (state.mode) {
            ComplexEqEditMode.PARAMETRIC -> {
                val activeFilters = state.filters.filter { f ->
                    f.enabled && when (f.channel) {
                        PeqChannel.BOTH -> true
                        PeqChannel.LEFT -> !isRight
                        PeqChannel.RIGHT -> isRight
                    }
                }
                val biquads = activeFilters.map { computeRbjBiquad(it) }
                for (k in 0 until BIN_COUNT) {
                    val fk = QMF_FREQS_HZ[k].toDouble()
                    var cRe = preampLin
                    var cIm = 0.0
                    for (bq in biquads) {
                        val (hRe, hIm) = evalBiquadComplex(bq, fk)
                        val nextRe = cRe * hRe - cIm * hIm
                        val nextIm = cRe * hIm + cIm * hRe
                        cRe = nextRe
                        cIm = nextIm
                    }
                    if (state.phaseMode == ComplexEqPhaseMode.LINEAR) {
                        reArr[k] = hypot(cRe, cIm)
                        imArr[k] = 0.0
                    } else {
                        reArr[k] = cRe
                        imArr[k] = cIm
                    }
                }
            }
            ComplexEqEditMode.DRAW -> {
                val drawBins = if (isRight && !state.drawLinked) state.drawRightDb else state.drawLeftDb
                val phases = if (state.phaseMode == ComplexEqPhaseMode.MINIMUM) {
                    hilbertMinPhaseRad(drawBins)
                } else {
                    DoubleArray(BIN_COUNT) { 0.0 }
                }
                for (k in 0 until BIN_COUNT) {
                    val db = drawBins.getOrElse(k) { 0f }.toDouble().coerceIn(-30.0, 24.0)
                    val mag = preampLin * 10.0.pow(db / 20.0)
                    val ph = phases[k]
                    reArr[k] = mag * cos(ph)
                    imArr[k] = mag * sin(ph)
                }
            }
        }

        // Overlay on OEM complex curve if requested: H_total = H_user * H_oem
        if (state.baseMode == ComplexEqBaseMode.OVERLAY_OEM) {
            for (k in 0 until BIN_COUNT) {
                val nRe = reArr[k] * oemRe[k] - imArr[k] * oemIm[k]
                val nIm = reArr[k] * oemIm[k] + imArr[k] * oemRe[k]
                reArr[k] = nRe
                imArr[k] = nIm
            }
        }

        // Apply L/R micro-delay as pure all-pass linear phase ramp: exp(-j * 2*pi*f * delaySec)
        val delayMs = state.delayRightMs.coerceIn(MIN_DELAY_MS, MAX_DELAY_MS)
        val applyDelaySec = when {
            isRight && delayMs > 0.001f -> delayMs.toDouble() / 1000.0
            !isRight && delayMs < -0.001f -> (-delayMs).toDouble() / 1000.0
            else -> 0.0
        }
        if (applyDelaySec > 0.0) {
            for (k in 1 until BIN_COUNT) {
                val angle = -2.0 * PI * QMF_FREQS_HZ[k].toDouble() * applyDelaySec
                val c = cos(angle)
                val s = sin(angle)
                val nRe = reArr[k] * c - imArr[k] * s
                val nIm = reArr[k] * s + imArr[k] * c
                reArr[k] = nRe
                imArr[k] = nIm
            }
        }

        // Bin 0 is real/DC in Dolby's 77-band hybrid QMF bank (Im = 0)
        reArr[0] = hypot(reArr[0], imArr[0])
        imArr[0] = 0.0

        // Auto-select minimum binary shift exponent (0..4) preserving maximum Q15 headroom
        var maxComp = 0.0
        for (k in 0 until BIN_COUNT) {
            maxComp = max(maxComp, max(abs(reArr[k]), abs(imArr[k])))
        }
        var shift = 0
        while (shift < 4 && maxComp > 1.0001 * 2.0.pow(shift.toDouble())) {
            shift++
        }
        val invScale = 32768.0 / 2.0.pow(shift.toDouble())
        val raw = ArrayList<Int>(RAW_CHANNEL_LEN)
        raw.add(shift)

        val magDb = ArrayList<Float>(BIN_COUNT)
        val phaseDeg = ArrayList<Float>(BIN_COUNT)
        val outScale = 2.0.pow(shift.toDouble()) / 32768.0
        for (k in 0 until BIN_COUNT) {
            val qRe = (reArr[k] * invScale).roundToInt().coerceIn(-32768, 32767)
            val qIm = (imArr[k] * invScale).roundToInt().coerceIn(-32768, 32767)
            raw.add(qRe)
            raw.add(qIm)
            val m = max(hypot(qRe.toDouble(), qIm.toDouble()) * outScale, 1e-4)
            magDb.add((20.0 * log10(m)).toFloat().coerceIn(-36f, 24f))
            phaseDeg.add(Math.toDegrees(atan2(qIm.toDouble(), qRe.toDouble())).toFloat())
        }
        return ChannelCompileResult(raw, magDb, phaseDeg)
    }

    /** Suggests anti-clipping negative preamp (dB) so peak gain stays <= 0.0 dB. */
    fun suggestAutoPreampDb(
        state: ComplexEqTuningState,
        oemLeftRaw: List<Int>? = null,
        oemRightRaw: List<Int>? = null
    ): Float {
        val compiled = compile(state.copy(preampDb = 0f), oemLeftRaw, oemRightRaw)
        val peak = max(
            compiled.leftDb.maxOrNull() ?: 0f,
            compiled.rightDb.maxOrNull() ?: 0f
        )
        return if (peak > 0.1f) {
            (-(peak * 10f).roundToInt() / 10f).coerceIn(MIN_PREAMP_DB, 0f)
        } else {
            0f
        }
    }

    /** 3-tap Gaussian smoothing pass for Draw mode curves. */
    fun smoothDrawCurve(bins: List<Float>): List<Float> {
        if (bins.size != BIN_COUNT) return bins
        return List(BIN_COUNT) { i ->
            val prev = bins[(i - 1).coerceAtLeast(0)]
            val curr = bins[i]
            val next = bins[(i + 1).coerceAtMost(BIN_COUNT - 1)]
            ((prev * 0.25f + curr * 0.50f + next * 0.25f) * 10f).roundToInt() / 10f
        }
    }

    /**
     * Parses standard AutoEQ / Equalizer APO / squig.link / Wavelet PEQ text format:
     *   Preamp: -5.4 dB
     *   Filter 1: ON PK Fc 105 Hz Gain 3.8 dB Q 0.71
     *   Filter 2: ON LSC Fc 80 Hz Gain 4.5 dB Q 0.70
     */
    fun parseAutoEqText(text: String): AutoEqParseResult {
        var preamp: Float? = null
        val filters = mutableListOf<PeqFilter>()
        var skipped = 0
        var nextId = 1L

        val preampRegex = Regex("""(?i)preamp\s*:\s*([+-]?\d+(?:[.,]\d+)?)\s*dB?""")
        val filterRegex = Regex(
            """(?i)filter\s*\d*\s*:\s*(ON|OFF)\s+([A-Z0-9_]+)\s+Fc\s+(\d+(?:[.,]\d+)?)\s*(k?Hz)\s*(?:Gain\s+([+-]?\d+(?:[.,]\d+)?)\s*dB)?\s*(?:Q\s+(\d+(?:[.,]\d+)?))?"""
        )

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue
            val pm = preampRegex.find(line)
            if (pm != null) {
                preamp = pm.groupValues[1].replace(',', '.').toFloatOrNull()?.coerceIn(MIN_PREAMP_DB, MAX_PREAMP_DB)
                continue
            }
            val fm = filterRegex.find(line)
            if (fm != null && filters.size < MAX_FILTERS) {
                val enabled = fm.groupValues[1].equals("ON", ignoreCase = true)
                val typeCode = fm.groupValues[2].uppercase()
                val type = when {
                    typeCode.startsWith("PK") || typeCode == "PEQ" -> PeqFilterType.PEAK
                    typeCode.startsWith("LS") -> PeqFilterType.LOW_SHELF
                    typeCode.startsWith("HS") -> PeqFilterType.HIGH_SHELF
                    typeCode.startsWith("HP") -> PeqFilterType.HIGH_PASS
                    typeCode.startsWith("LP") -> PeqFilterType.LOW_PASS
                    else -> PeqFilterType.PEAK
                }
                val rawFreq = fm.groupValues[3].replace(',', '.').toFloatOrNull() ?: continue
                val isKhz = fm.groupValues[4].equals("kHz", ignoreCase = true)
                val freq = (if (isKhz) rawFreq * 1000f else rawFreq).coerceIn(MIN_FREQ_HZ, MAX_FREQ_HZ)
                val gain = fm.groupValues[5].replace(',', '.').toFloatOrNull()?.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB) ?: 0f
                val q = fm.groupValues[6].replace(',', '.').toFloatOrNull()?.coerceIn(MIN_Q, MAX_Q) ?: 1.41f
                filters += PeqFilter(
                    id = nextId++,
                    type = type,
                    freqHz = freq,
                    gainDb = gain,
                    q = q,
                    channel = PeqChannel.BOTH,
                    enabled = enabled
                )
            } else {
                skipped++
            }
        }
        return AutoEqParseResult(preamp, filters, skipped)
    }

    /** Exports parametric filters back to standard AutoEQ / Equalizer APO text. */
    fun toAutoEqText(state: ComplexEqTuningState): String = buildString {
        append("Preamp: ")
        append(String.format(java.util.Locale.US, "%.1f dB\n", state.preampDb))
        state.filters.forEachIndexed { idx, f ->
            val onOff = if (f.enabled) "ON" else "OFF"
            val code = when (f.type) {
                PeqFilterType.PEAK -> "PK"
                PeqFilterType.LOW_SHELF -> "LSC"
                PeqFilterType.HIGH_SHELF -> "HSC"
                PeqFilterType.HIGH_PASS -> "HPQ"
                PeqFilterType.LOW_PASS -> "LPQ"
            }
            val freqStr = if (f.freqHz >= 100f) "${f.freqHz.roundToInt()}" else String.format(java.util.Locale.US, "%.1f", f.freqHz)
            append("Filter ${idx + 1}: $onOff $code Fc $freqStr Hz")
            if (f.type != PeqFilterType.HIGH_PASS && f.type != PeqFilterType.LOW_PASS) {
                append(String.format(java.util.Locale.US, " Gain %.1f dB", f.gainDb))
            }
            append(String.format(java.util.Locale.US, " Q %.2f\n", f.q))
        }
    }.trimEnd()

    /** Compact zero-dependency serialization for persistent PEQ storage per tuning name. */
    fun serializeState(state: ComplexEqTuningState): String = buildString {
        append("v1|")
        append(state.mode.name).append('|')
        append(state.phaseMode.name).append('|')
        append(state.baseMode.name).append('|')
        append(state.preampDb).append('|')
        append(state.delayRightMs).append('|')
        append(if (state.drawLinked) "1" else "0").append('\n')
        append("DL:")
        append(state.drawLeftDb.joinToString(",") { String.format(java.util.Locale.US, "%.2f", it) })
        append('\n')
        append("DR:")
        append(state.drawRightDb.joinToString(",") { String.format(java.util.Locale.US, "%.2f", it) })
        append('\n')
        for (f in state.filters) {
            append("F:")
            append(f.id).append(',')
            append(f.type.name).append(',')
            append(f.freqHz).append(',')
            append(f.gainDb).append(',')
            append(f.q).append(',')
            append(f.channel.name).append(',')
            append(if (f.enabled) "1" else "0").append('\n')
        }
    }

    fun deserializeState(raw: String): ComplexEqTuningState? {
        val lines = raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.isEmpty() || !lines[0].startsWith("v1|")) return null
        val hdr = lines[0].split('|')
        if (hdr.size < 7) return null
        val mode = runCatching { ComplexEqEditMode.valueOf(hdr[1]) }.getOrDefault(ComplexEqEditMode.PARAMETRIC)
        val phase = runCatching { ComplexEqPhaseMode.valueOf(hdr[2]) }.getOrDefault(ComplexEqPhaseMode.LINEAR)
        val base = runCatching { ComplexEqBaseMode.valueOf(hdr[3]) }.getOrDefault(ComplexEqBaseMode.FLAT)
        val preamp = hdr[4].toFloatOrNull()?.coerceIn(MIN_PREAMP_DB, MAX_PREAMP_DB) ?: 0f
        val delay = hdr[5].toFloatOrNull()?.coerceIn(MIN_DELAY_MS, MAX_DELAY_MS) ?: 0f
        val linked = hdr[6] != "0"

        var drawL = List(BIN_COUNT) { 0f }
        var drawR = List(BIN_COUNT) { 0f }
        val filters = mutableListOf<PeqFilter>()

        for (i in 1 until lines.size) {
            val l = lines[i]
            when {
                l.startsWith("DL:") -> {
                    val vals = l.removePrefix("DL:").split(',').mapNotNull { it.toFloatOrNull() }
                    if (vals.size == BIN_COUNT) drawL = vals
                }
                l.startsWith("DR:") -> {
                    val vals = l.removePrefix("DR:").split(',').mapNotNull { it.toFloatOrNull() }
                    if (vals.size == BIN_COUNT) drawR = vals
                }
                l.startsWith("F:") -> {
                    val p = l.removePrefix("F:").split(',')
                    if (p.size >= 7) {
                        val id = p[0].toLongOrNull() ?: (filters.size + 1L)
                        val type = runCatching { PeqFilterType.valueOf(p[1]) }.getOrDefault(PeqFilterType.PEAK)
                        val freq = p[2].toFloatOrNull()?.coerceIn(MIN_FREQ_HZ, MAX_FREQ_HZ) ?: 1000f
                        val gain = p[3].toFloatOrNull()?.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB) ?: 0f
                        val q = p[4].toFloatOrNull()?.coerceIn(MIN_Q, MAX_Q) ?: 1.41f
                        val ch = runCatching { PeqChannel.valueOf(p[5]) }.getOrDefault(PeqChannel.BOTH)
                        val en = p[6] != "0"
                        filters += PeqFilter(id, type, freq, gain, q, ch, en)
                    }
                }
            }
        }
        return ComplexEqTuningState(
            mode = mode,
            phaseMode = phase,
            baseMode = base,
            preampDb = preamp,
            delayRightMs = delay,
            filters = filters,
            drawLeftDb = drawL,
            drawRightDb = drawR,
            drawLinked = linked
        )
    }

    fun serializeStore(map: Map<String, ComplexEqTuningState>): String = buildString {
        for ((name, state) in map) {
            append("===TUNING:").append(name.replace('\n', ' ')).append('\n')
            append(serializeState(state))
        }
    }

    fun deserializeStore(raw: String): Map<String, ComplexEqTuningState> {
        val result = LinkedHashMap<String, ComplexEqTuningState>()
        var currentName: String? = null
        val buf = StringBuilder()
        fun flush() {
            val name = currentName ?: return
            deserializeState(buf.toString())?.let { result[name] = it }
            buf.setLength(0)
        }
        for (line in raw.lineSequence()) {
            if (line.startsWith("===TUNING:")) {
                flush()
                currentName = line.removePrefix("===TUNING:").trim()
            } else {
                buf.append(line).append('\n')
            }
        }
        flush()
        return result
    }
}
