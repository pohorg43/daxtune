package com.daxtune.ui.screens

import com.daxtune.core.model.DaxProfile
import com.daxtune.core.model.DaxTuning
import com.daxtune.core.model.ProfileEndpoint
import com.daxtune.core.model.RawParamEntry
import com.daxtune.state.DaxTuneController

internal class BaseParam(val changed: Boolean, val restore: () -> Unit)

/** A card declares its parameters once for both the Reset button and its action. */
internal class DaxBaseReset(private vararg val params: BaseParam, private val enable: BaseParam? = null) {
    val changed = params.any { it.changed } || enable?.changed == true

    fun restore() {
        if (!changed) return
        params.forEach { if (it.changed) it.restore() }
        // Some parameter writes can enable live processing, even when the document flag is unchanged.
        enable?.restore?.invoke()
    }
}

internal class DaxBaseDiff(
    private val controller: DaxTuneController,
    private val tuning: DaxTuning,
    private val baseTuning: DaxTuning?,
    private val profile: DaxProfile? = null,
    private val endpoint: ProfileEndpoint? = null
) {
    private val baseProfile = controller.baseDocument?.profiles?.firstOrNull { it.id == profile?.id }
    private val baseEndpoint = baseProfile?.endpoints?.get(endpoint?.endpointId)

    private fun baseValue(
        params: Map<String, RawParamEntry>?, current: Map<String, RawParamEntry>?, tag: String, fallback: String?
    ): String? {
        if (params == null || current == null) return null
        return params[tag]?.value ?: fallback.takeIf { tag in current }
    }

    private fun changed(tag: String, value: String?, base: String?, fallback: String?): Boolean {
        if (base == null) return false
        val current = value ?: fallback
        if (tag.endsWith("-enable")) {
            fun enabled(raw: String?) = raw == "1" || raw.equals("true", ignoreCase = true)
            return enabled(current) != enabled(base)
        }
        return current != base
    }

    private fun tuningBase(tag: String, fallback: String?) = baseValue(baseTuning?.params, tuning.params, tag, fallback)
    private fun profileBase(tag: String, fallback: String?) = baseValue(baseProfile?.params, profile?.params, tag, fallback)
    private fun endpointBase(tag: String, fallback: String?) = baseValue(baseEndpoint?.params, endpoint?.params, tag, fallback)

    fun isTuningParamChanged(tag: String, fallback: String? = null) =
        changed(tag, tuning.params[tag]?.value, tuningBase(tag, fallback), fallback)

    fun isProfileParamChanged(tag: String, fallback: String? = null) =
        changed(tag, profile?.params?.get(tag)?.value, profileBase(tag, fallback), fallback)

    fun isEndpointParamChanged(tag: String, fallback: String? = null) =
        changed(tag, endpoint?.params?.get(tag)?.value, endpointBase(tag, fallback), fallback)

    fun tuningParam(tag: String, fallback: String? = null) = BaseParam(isTuningParamChanged(tag, fallback)) {
        tuningBase(tag, fallback)?.let { controller.updateTuningParam(tuning.name, tag, it) }
    }

    fun profileParam(tag: String, fallback: String? = null) = BaseParam(isProfileParamChanged(tag, fallback)) {
        if (profile != null) profileBase(tag, fallback)?.let { controller.updateProfileParam(profile.id, tag, it) }
    }

    fun endpointParam(tag: String, fallback: String? = null) = BaseParam(isEndpointParamChanged(tag, fallback)) {
        if (profile != null && endpoint != null) endpointBase(tag, fallback)?.let {
            controller.updateProfileEndpointParam(profile.id, endpoint.endpointId, tag, it)
        }
    }

    fun isTuningAttrChanged(tag: String, keys: List<String>, fallbacks: List<Int>): Boolean {
        if (baseTuning == null || tag !in baseTuning.params) return false
        return keys.indices.any { i ->
            tuning.getAttrInt(tag, keys[i], fallbacks[i]) != baseTuning.getAttrInt(tag, keys[i], fallbacks[i])
        }
    }

    fun tuningAttrs(tag: String, keys: List<String>, fallbacks: List<Int>) =
        BaseParam(isTuningAttrChanged(tag, keys, fallbacks)) {
            if (baseTuning != null) {
                val values = keys.mapIndexed { i, key -> baseTuning.getAttrInt(tag, key, fallbacks[i]) }
                controller.updateTuningAttrParam(tuning.name, tag, keys.zip(values).toMap(), values.toIntArray())
            }
        }

    fun tuningArray(tag: String, size: Int): BaseParam {
        val values = baseTuning?.getIntList(tag).orEmpty()
        return BaseParam(values.size == size && tuning.getIntList(tag) != values) {
            controller.updateTuningIntArrayParam(tuning.name, tag, values)
        }
    }
}
