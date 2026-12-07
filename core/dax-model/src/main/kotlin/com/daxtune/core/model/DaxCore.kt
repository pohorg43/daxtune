package com.daxtune.core.model

import kotlin.math.roundToInt

/**
 * Dolby DAX generation supported by the adapter architecture.
 */
enum class DaxGeneration {
    DAX3,
    DAX2,
    DS1_DAX1,
    UNKNOWN
}

/**
 * Two-tier hardware safety model (approved in ARCHITECTURE_PLAN.md).
 */
enum class SafetyTier {
    /** Everyday DSP tuning parameters with safe soft-clamp bounds. */
    STANDARD,

    /** Hardware-sensitive speaker protection (regulator-tuning), raw XML, and extended gain limits. */
    EXPERT_HARDWARE_RISK
}

enum class ParamCategory {
    EQUALIZER,
    OPTIMIZER,
    BASS_AND_VIRTUALIZER,
    VOLUME_AND_DYNAMICS,
    REGULATOR_PROTECTION,
    MEDIA_INTELLIGENCE,
    ADVANCED_RAW
}

enum class ParamScope {
    PROFILE,
    PROFILE_ENDPOINT,
    TUNING,
    IEQ_PRESET,
    GEQ_PRESET
}

enum class ParamUnit {
    /** Fixed-point 1/16 dB (16 ticks = 1.0 dB). */
    SIXTEENTH_DB,
    HERTZ,
    /** Fixed-point 1/16 octave (e.g. bass-enhancer-width). */
    SIXTEENTH_OCTAVE,
    DB_PER_OCTAVE,
    MILLISECONDS,
    DEGREES,
    BOOLEAN,
    ENUM_INDEX,
    INTEGER,
    INT_ARRAY
}

/**
 * Fixed-point scale conversions verified from libswdap_sp.so (1/16 dB resolution).
 */
object DaxScale {
    const val TICKS_PER_DB: Int = 16

    fun rawToDb(raw: Int): Float = raw / 16f

    fun dbToRaw(db: Float): Int = (db * 16f).roundToInt()

    fun clampRaw(raw: Int, minRaw: Int, maxRaw: Int): Int = raw.coerceIn(minRaw, maxRaw)

    fun formatDb(raw: Int): String {
        val db = rawToDb(raw)
        val sign = if (db > 0f) "+" else ""
        return "$sign${"%.1f".format(java.util.Locale.US, db)} dB"
    }

    /** Encodes 3- or 4-char ASCII FourCC into little-endian int32 as used by Dap2Process::setParam. */
    fun fourccLe(code: String): Int {
        require(code.length in 3..4) { "FourCC must be 3 or 4 ASCII chars: '$code'" }
        val b0 = code[0].code and 0xFF
        val b1 = code[1].code and 0xFF
        val b2 = code[2].code and 0xFF
        val b3 = if (code.length == 4) code[3].code and 0xFF else 0
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    fun decodeFourccLe(id: Int): String {
        val chars = charArrayOf(
            (id and 0xFF).toChar(),
            ((id ushr 8) and 0xFF).toChar(),
            ((id ushr 16) and 0xFF).toChar(),
            ((id ushr 24) and 0xFF).toChar()
        )
        return String(chars).trimEnd('\u0000')
    }
}
