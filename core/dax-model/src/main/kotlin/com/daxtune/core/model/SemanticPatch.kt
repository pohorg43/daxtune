package com.daxtune.core.model

/**
 * Portable semantic patch representing only user-modified DSP parameters.
 * Enables safe preset sharing across devices and 1-tap Rebase over updated external mods (e.g. NLSound).
 */
enum class PatchTargetType {
    GEQ_BAND,
    IEQ_BAND,
    PROFILE_PARAM,
    PROFILE_ENDPOINT_PARAM,
    PROFILE_ENDPOINT_IEQ_REF,
    TUNING_PARAM,
    TUNING_OPTIMIZER_BAND,
    TUNING_REGULATOR_BAND
}

data class PatchEntry(
    val targetType: PatchTargetType,
    /** Scope key: e.g. profileId ("2"), tuningName ("speaker_music"), or presetId ("2"). */
    val containerId: String,
    /** Sub-scope: endpointId ("speaker") or band index ("0"). */
    val subKey: String,
    /** Parameter tag or field name (e.g. "gain", "gain_left", "threshold_low", "bass-enhancer-boost"). */
    val field: String,
    val newValue: String,
    val oldValue: String? = null
)

data class SemanticPatch(
    val name: String,
    val baseSha256: String = "",
    val entries: List<PatchEntry>,
    val deviceModel: String = "",
    val daxVersion: String = "",
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val appVersionCode: Int = 0
) {
    fun isSchemaCompatible(): Boolean =
        schemaVersion in MIN_SUPPORTED_SCHEMA_VERSION..CURRENT_SCHEMA_VERSION

    /**
     * Zero-dependency compact JSON serializer for portable preset export/import.
     */
    fun toJson(): String {
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"schemaVersion\": ").append(schemaVersion).append(",\n")
        if (appVersionCode > 0) {
            sb.append("  \"appVersionCode\": ").append(appVersionCode).append(",\n")
        }
        sb.append("  \"name\": \"").append(escapeJson(name)).append("\",\n")
        if (deviceModel.isNotBlank()) {
            sb.append("  \"deviceModel\": \"").append(escapeJson(deviceModel)).append("\",\n")
        }
        if (daxVersion.isNotBlank()) {
            sb.append("  \"daxVersion\": \"").append(escapeJson(daxVersion)).append("\",\n")
        }
        sb.append("  \"baseSha256\": \"").append(escapeJson(baseSha256)).append("\",\n")
        sb.append("  \"entries\": [\n")
        entries.forEachIndexed { idx, e ->
            sb.append("    {")
            sb.append("\"t\":\"").append(e.targetType.name).append("\",")
            sb.append("\"c\":\"").append(escapeJson(e.containerId)).append("\",")
            sb.append("\"s\":\"").append(escapeJson(e.subKey)).append("\",")
            sb.append("\"f\":\"").append(escapeJson(e.field)).append("\",")
            sb.append("\"v\":\"").append(escapeJson(e.newValue)).append("\"")
            if (e.oldValue != null) {
                sb.append(",\"o\":\"").append(escapeJson(e.oldValue)).append("\"")
            }
            sb.append("}")
            if (idx < entries.lastIndex) sb.append(",")
            sb.append("\n")
        }
        sb.append("  ]\n}")
        return sb.toString()
    }

    companion object {
        const val MIN_SUPPORTED_SCHEMA_VERSION = 1
        const val CURRENT_SCHEMA_VERSION = 1
        fun diff(base: DaxDocument, modified: DaxDocument, name: String = "User Diff", baseSha256: String = ""): SemanticPatch {
            val entries = mutableListOf<PatchEntry>()

            // GEQ presets
            val baseGeq = base.geqPresets.associateBy { it.id }
            for (g in modified.geqPresets) {
                val bg = baseGeq[g.id] ?: continue
                g.bands.forEachIndexed { i, band ->
                    val bb = bg.bands.getOrNull(i)
                    if (bb != null && bb.gainRaw != band.gainRaw) {
                        entries += PatchEntry(
                            PatchTargetType.GEQ_BAND, g.id.toString(), i.toString(),
                            "gain", band.gainRaw.toString(), bb.gainRaw.toString()
                        )
                    }
                }
            }

            // IEQ presets
            val baseIeq = base.ieqPresets.associateBy { it.id }
            for (ieq in modified.ieqPresets) {
                val bi = baseIeq[ieq.id] ?: continue
                ieq.bands.forEachIndexed { i, band ->
                    val bb = bi.bands.getOrNull(i)
                    if (bb != null && bb.gainRaw != band.gainRaw) {
                        entries += PatchEntry(
                            PatchTargetType.IEQ_BAND, ieq.id.toString(), i.toString(),
                            "target", band.gainRaw.toString(), bb.gainRaw.toString()
                        )
                    }
                }
            }

            // Profiles & ProfileEndpoints
            val baseProfiles = base.profiles.associateBy { it.id }
            for (p in modified.profiles) {
                val bp = baseProfiles[p.id] ?: continue
                for ((tag, entry) in p.params) {
                    val oldVal = bp.params[tag]?.value
                    if (oldVal != entry.value) {
                        entries += PatchEntry(
                            PatchTargetType.PROFILE_PARAM, p.id.toString(), "",
                            tag, entry.value, oldVal
                        )
                    }
                }
                for ((epId, ep) in p.endpoints) {
                    val bep = bp.endpoints[epId] ?: continue
                    if (ep.selectedIeqPresetId != bep.selectedIeqPresetId && ep.selectedIeqPresetId != null) {
                        entries += PatchEntry(
                            PatchTargetType.PROFILE_ENDPOINT_IEQ_REF, p.id.toString(), epId,
                            "ieq_preset", ep.selectedIeqPresetId.toString(), bep.selectedIeqPresetId?.toString()
                        )
                    }
                    for ((tag, entry) in ep.params) {
                        val oldVal = bep.params[tag]?.value
                        if (oldVal != entry.value) {
                            entries += PatchEntry(
                                PatchTargetType.PROFILE_ENDPOINT_PARAM, p.id.toString(), epId,
                                tag, entry.value, oldVal
                            )
                        }
                    }
                }
            }

            // Tunings
            val baseTunings = base.tunings.associateBy { it.name }
            for (t in modified.tunings) {
                val bt = baseTunings[t.name] ?: continue
                t.optimizerBands.forEachIndexed { i, band ->
                    val bb = bt.optimizerBands.getOrNull(i) ?: return@forEachIndexed
                    if (bb.gainLeftRaw != band.gainLeftRaw) {
                        entries += PatchEntry(
                            PatchTargetType.TUNING_OPTIMIZER_BAND, t.name, i.toString(),
                            "gain_left", band.gainLeftRaw.toString(), bb.gainLeftRaw.toString()
                        )
                    }
                    if (bb.gainRightRaw != band.gainRightRaw) {
                        entries += PatchEntry(
                            PatchTargetType.TUNING_OPTIMIZER_BAND, t.name, i.toString(),
                            "gain_right", band.gainRightRaw.toString(), bb.gainRightRaw.toString()
                        )
                    }
                }
                t.regulatorBands.forEachIndexed { i, band ->
                    val bb = bt.regulatorBands.getOrNull(i) ?: return@forEachIndexed
                    if (bb.thresholdLowRaw != band.thresholdLowRaw) {
                        entries += PatchEntry(
                            PatchTargetType.TUNING_REGULATOR_BAND, t.name, i.toString(),
                            "threshold_low", band.thresholdLowRaw.toString(), bb.thresholdLowRaw.toString()
                        )
                    }
                    if (bb.thresholdHighRaw != band.thresholdHighRaw) {
                        entries += PatchEntry(
                            PatchTargetType.TUNING_REGULATOR_BAND, t.name, i.toString(),
                            "threshold_high", band.thresholdHighRaw.toString(), bb.thresholdHighRaw.toString()
                        )
                    }
                    if (bb.isolatedBand != band.isolatedBand) {
                        entries += PatchEntry(
                            PatchTargetType.TUNING_REGULATOR_BAND, t.name, i.toString(),
                            "isolated_band", band.isolatedBand.toString(), bb.isolatedBand.toString()
                        )
                    }
                }
                for ((tag, entry) in t.params) {
                    val oldVal = bt.params[tag]?.value
                    if (oldVal != entry.value) {
                        entries += PatchEntry(
                            PatchTargetType.TUNING_PARAM, t.name, "",
                            tag, entry.value, oldVal
                        )
                    }
                }
            }

            return SemanticPatch(name = name, baseSha256 = baseSha256, entries = entries)
        }

        fun fromJson(json: String): SemanticPatch {
            val schemaVer = Regex("\"schemaVersion\"\\s*:\\s*(\\d+)").find(json)?.groupValues?.get(1)?.toIntOrNull()
                ?: CURRENT_SCHEMA_VERSION
            val appVer = Regex("\"appVersionCode\"\\s*:\\s*(\\d+)").find(json)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val name = Regex("\"name\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(json)?.groupValues?.get(1)?.let(::unescapeJson) ?: "Imported"
            val deviceModel = Regex("\"deviceModel\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(json)?.groupValues?.get(1)?.let(::unescapeJson) ?: ""
            val daxVersion = Regex("\"daxVersion\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(json)?.groupValues?.get(1)?.let(::unescapeJson) ?: ""
            val sha = Regex("\"baseSha256\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(json)?.groupValues?.get(1)?.let(::unescapeJson) ?: ""
            val entries = mutableListOf<PatchEntry>()
            val objRegex = Regex("\\{[^{}]*\"t\"\\s*:\\s*\"([^\"]+)\"[^{}]*\\}")
            val kvRegex = Regex("\"([tcsfvo])\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
            for (match in objRegex.findAll(json)) {
                val map = mutableMapOf<String, String>()
                for (kv in kvRegex.findAll(match.value)) {
                    map[kv.groupValues[1]] = unescapeJson(kv.groupValues[2])
                }
                val t = map["t"]?.let { runCatching { PatchTargetType.valueOf(it) }.getOrNull() } ?: continue
                entries += PatchEntry(
                    targetType = t,
                    containerId = map["c"] ?: "",
                    subKey = map["s"] ?: "",
                    field = map["f"] ?: "",
                    newValue = map["v"] ?: "",
                    oldValue = map["o"]
                )
            }
            return SemanticPatch(
                name = name,
                baseSha256 = sha,
                entries = entries,
                deviceModel = deviceModel,
                daxVersion = daxVersion,
                schemaVersion = schemaVer,
                appVersionCode = appVer
            )
        }

        private fun escapeJson(s: String): String =
            s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")

        private fun unescapeJson(s: String): String =
            s.replace("\\n", "\n").replace("\\\"", "\"").replace("\\\\", "\\")
    }
}
