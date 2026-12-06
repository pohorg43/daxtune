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
 * Fixed-point scale conversions verified from libswdap_sp.so (1/16 dB resolution).
 */
object DaxScale {
    const val TICKS_PER_DB: Int = 16

    fun rawToDb(raw: Int): Float = raw / 16f

    fun dbToRaw(db: Float): Int = (db * 16f).roundToInt()

    fun clampRaw(raw: Int, minRaw: Int, maxRaw: Int): Int = raw.coerceIn(minRaw, maxRaw)
}
