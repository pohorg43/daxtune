package com.daxtune.core.model

/**
 * Canonical DSP Domain Model — independent of DAX3 / DAX2 / DS1 XML syntax.
 * UI, Compose Canvas charts, Diff/Presets, and Safety Validator operate exclusively on these models.
 */
data class DaxFormatVersion(
    val major: Int,
    val minor: Int,
    val maintenance: Int
) {
    override fun toString(): String = "$major.$minor.$maintenance"
}

value class EqBand(
    val frequencyHz: Int,
    /** Raw 1/16 dB value. */
    val gainRaw: Int
)

data class OptimizerBand(
    val frequencyHz: Int,
    val gainLeftRaw: Int,
    val gainRightRaw: Int,
    val gainLeftSurroundRaw: Int? = null,
    val gainRightSurroundRaw: Int? = null
)

data class RegulatorBand(
    val frequencyHz: Int,
    val thresholdLowRaw: Int,
    val thresholdHighRaw: Int,
    val isolatedBand: Boolean
)

/**
 * Single band of Dolby Bass MBDRC (`bass-mbdrc-tuning`, FourCC `bmdt`),
 * decoded directly from `dap_cpdp_bass_mbdrc_tuning_set` (8 bands x 10 ints = 80 ints).
 */
data class BassMbdrcBand(
    val enabled: Boolean,
    /** Noise gate / knee 1 threshold (1/16 dB, -2080..0). */
    val thresh1Raw: Int,
    /** Low-level gain (1/16 dB, -2080..480). */
    val gainLowRaw: Int,
    /** Boost knee threshold (1/16 dB, -2080..0, >= thresh1). */
    val thresh2Raw: Int,
    /** Cut knee threshold (1/16 dB, -2080..0, >= thresh2). */
    val thresh3Raw: Int,
    /** Limiter knee threshold (1/16 dB, -2080..0, >= thresh3). */
    val thresh4Raw: Int,
    /** High-level gain (1/16 dB, -2080..480). */
    val gainHighRaw: Int,
    /** Attack time in ms (1..1000). */
    val attackMs: Int,
    /** Release time in ms (1..1000). */
    val releaseMs: Int,
    /** Post-band makeup/output gain (1/16 dB, -2080..480). */
    val postGainRaw: Int
) {
    fun toIntList(): List<Int> {
        val t1 = thresh1Raw.coerceIn(-2080, 0)
        val t2 = thresh2Raw.coerceIn(t1, 0)
        val t3 = thresh3Raw.coerceIn(t2, 0)
        val t4 = thresh4Raw.coerceIn(t3, 0)
        return listOf(
            if (enabled) 1 else 0,
            t1,
            gainLowRaw.coerceIn(-2080, 480),
            t2,
            t3,
            t4,
            gainHighRaw.coerceIn(-2080, 480),
            attackMs.coerceIn(1, 1000),
            releaseMs.coerceIn(1, 1000),
            postGainRaw.coerceIn(-2080, 480)
        )
    }

    companion object {
        const val BAND_COUNT = 8
        const val FIELDS_PER_BAND = 10

        fun parseAll(csv: String): List<BassMbdrcBand> {
            val vals = csv.split(",").mapNotNull { it.trim().toIntOrNull() }
            if (vals.size < BAND_COUNT * FIELDS_PER_BAND) return emptyList()
            return List(BAND_COUNT) { b ->
                val o = b * FIELDS_PER_BAND
                BassMbdrcBand(
                    enabled = vals[o] != 0,
                    thresh1Raw = vals[o + 1],
                    gainLowRaw = vals[o + 2],
                    thresh2Raw = vals[o + 3],
                    thresh3Raw = vals[o + 4],
                    thresh4Raw = vals[o + 5],
                    gainHighRaw = vals[o + 6],
                    attackMs = vals[o + 7],
                    releaseMs = vals[o + 8],
                    postGainRaw = vals[o + 9]
                )
            }
        }

        fun serializeAll(bands: List<BassMbdrcBand>): String =
            bands.flatMap { it.toIntList() }.joinToString(",")

        fun toWireIntArray(bands: List<BassMbdrcBand>): IntArray =
            bands.flatMap { it.toIntList() }.toIntArray()
    }
}

data class IeqPreset(
    val id: Int,
    val name: String,
    val bands: List<EqBand>
)

data class GeqPreset(
    val id: Int,
    val bands: List<EqBand>
)

/**
 * Generic scalar or comma-separated raw parameter value preserved for unknown OEM tags as well.
 */
data class RawParamEntry(
    val tag: String,
    val value: String,
    val attributes: Map<String, String> = emptyMap()
)

data class ProfileEndpoint(
    val endpointId: String, // e.g. "speaker", "headphone", "other"
    val selectedIeqPresetId: Int?,
    val params: Map<String, RawParamEntry>
) {
    fun getBool(tag: String, default: Boolean = false): Boolean =
        params[tag]?.value?.let { it.equals("true", ignoreCase = true) || it == "1" } ?: default

    fun getInt(tag: String, default: Int = 0): Int =
        params[tag]?.value?.toIntOrNull() ?: default
}

data class DaxProfile(
    val id: Int,
    val name: String,
    val group: String,
    val params: Map<String, RawParamEntry>,
    val endpoints: Map<String, ProfileEndpoint>
) {
    fun getBool(tag: String, default: Boolean = false): Boolean =
        params[tag]?.value?.let { it.equals("true", ignoreCase = true) || it == "1" } ?: default

    fun getInt(tag: String, default: Int = 0): Int =
        params[tag]?.value?.toIntOrNull() ?: default
}

data class DeviceTuningRef(
    val deviceId: String,
    val endpointPort: String
)

data class DaxTuning(
    val name: String,
    val endpointType: String, // "speaker", "headphone", "other"
    val monoDevice: Boolean,
    val tunedRate: Int,
    val orientation: Int,
    val outputChannels: Int,
    val deviceRefs: List<DeviceTuningRef>,
    val optimizerBands: List<OptimizerBand>,
    val regulatorBands: List<RegulatorBand>,
    val params: Map<String, RawParamEntry>,
    /** Flattened mix_matrix ints from `<output-mode><mix_matrix><element value="..."/>` for live `dom`. */
    val outputMixMatrix: List<Int> = emptyList()
) {
    fun getBool(tag: String, default: Boolean = false): Boolean =
        params[tag]?.value?.let { it.equals("true", ignoreCase = true) || it == "1" } ?: default

    fun getInt(tag: String, default: Int = 0): Int =
        params[tag]?.value?.toIntOrNull() ?: default

    fun getIntList(tag: String): List<Int> =
        params[tag]?.value?.split(",")?.mapNotNull { it.trim().toIntOrNull() }.orEmpty()

    fun getAttrInt(tag: String, attr: String, default: Int = 0): Int {
        val entry = params[tag] ?: return default
        entry.attributes[attr]?.toIntOrNull()?.let { return it }
        // Fallback: parse "k=v,k2=v2" format from value string
        for (part in entry.value.split(",")) {
            val idx = part.indexOf('=')
            if (idx > 0 && part.substring(0, idx).trim() == attr) {
                part.substring(idx + 1).trim().toIntOrNull()?.let { return it }
            }
        }
        return default
    }

    fun getBassMbdrcBands(): List<BassMbdrcBand> =
        params["bass-mbdrc-tuning"]?.value?.let { BassMbdrcBand.parseAll(it) }.orEmpty()
}

data class DaxDocument(
    val generation: DaxGeneration,
    val formatVersion: DaxFormatVersion,
    val toolVersion: DaxFormatVersion?,
    val ieqPresets: List<IeqPreset>,
    val geqPresets: List<GeqPreset>,
    val profiles: List<DaxProfile>,
    val tunings: List<DaxTuning>
)
