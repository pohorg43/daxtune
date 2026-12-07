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

data class EqBand(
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
    val params: Map<String, RawParamEntry>
) {
    fun getBool(tag: String, default: Boolean = false): Boolean =
        params[tag]?.value?.let { it.equals("true", ignoreCase = true) || it == "1" } ?: default

    fun getInt(tag: String, default: Int = 0): Int =
        params[tag]?.value?.toIntOrNull() ?: default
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
