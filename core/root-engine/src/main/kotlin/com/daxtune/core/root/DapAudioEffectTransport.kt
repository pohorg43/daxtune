package com.daxtune.core.root

import android.media.audiofx.AudioEffect
import com.daxtune.core.model.DapEffectPacketEncoder
import java.util.UUID

/**
 * Pure-Kotlin live DSP transport targeting Dolby DAP AudioEffect (libswdap_sp.so).
 *
 * Verified in Phase 2 (docs/DOLBY_REVERSE_SPEC.md Section 5.1):
 *   - EFFECT_TYPE_DAP = 46d279d9-9be7-453d-9d7c-ef937f675587
 *   - EFFECT_UUID_DAP = 9d4921da-8225-4f29-aefa-39537a04bcaa
 *   - paramId 0x00 -> DapEffectContext::setParamValues(EffectParamParser packet)
 *   - paramId 0x12 -> EffectContext::setBypass(int32)
 *   - priority > 1 required to acquire control over OEM client (Priority=1 on OPLUS).
 */
class DapAudioEffectTransport {

    private var effect: AudioEffect? = null

    @Synchronized
    fun ensureConnected(): AudioEffect {
        effect?.let { return it }
        val ctor = AudioEffect::class.java.getConstructor(
            UUID::class.java,
            UUID::class.java,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType
        )
        val instance = ctor.newInstance(
            EFFECT_TYPE_DAP,
            EFFECT_UUID_DAP,
            CONTROL_PRIORITY,
            GLOBAL_SESSION_ID
        )
        effect = instance
        return instance
    }

    @Synchronized
    fun sendParamPacket(packet: ByteArray): LiveApplyResult {
        return try {
            val fx = ensureConnected()
            val setParam = AudioEffect::class.java.getMethod(
                "setParameter",
                ByteArray::class.java,
                ByteArray::class.java
            )
            val paramKey = DapEffectPacketEncoder.int32ToLeBytes(EFFECT_PARAM_SET_VALUES)
            val status = (setParam.invoke(fx, paramKey, packet) as? Int) ?: -1
            if (status == AudioEffect.SUCCESS) {
                LiveApplyResult(true, status, "Applied (${packet.size} bytes)")
            } else {
                LiveApplyResult(false, status, "AudioEffect.setParameter returned $status")
            }
        } catch (t: Throwable) {
            release()
            val cause = t.cause ?: t
            LiveApplyResult(false, -1, "${cause.javaClass.simpleName}: ${cause.message}")
        }
    }

    @Synchronized
    fun setBypass(bypass: Boolean): LiveApplyResult {
        return try {
            val fx = ensureConnected()
            val setParam = AudioEffect::class.java.getMethod(
                "setParameter",
                ByteArray::class.java,
                ByteArray::class.java
            )
            val key = DapEffectPacketEncoder.int32ToLeBytes(EFFECT_PARAM_SET_BYPASS)
            val value = DapEffectPacketEncoder.int32ToLeBytes(if (bypass) 1 else 0)
            val status = (setParam.invoke(fx, key, value) as? Int) ?: -1
            LiveApplyResult(status == AudioEffect.SUCCESS, status, "Bypass=$bypass status=$status")
        } catch (t: Throwable) {
            val cause = t.cause ?: t
            LiveApplyResult(false, -1, "${cause.javaClass.simpleName}: ${cause.message}")
        }
    }

    @Synchronized
    fun release() {
        runCatching { effect?.release() }
        effect = null
    }

    companion object {
        val EFFECT_TYPE_DAP: UUID = UUID.fromString("46d279d9-9be7-453d-9d7c-ef937f675587")
        val EFFECT_UUID_DAP: UUID = UUID.fromString("9d4921da-8225-4f29-aefa-39537a04bcaa")
        const val GLOBAL_SESSION_ID: Int = 0
        const val CONTROL_PRIORITY: Int = 10

        const val EFFECT_PARAM_SET_VALUES: Int = 0x00
        const val EFFECT_PARAM_SET_SELECTED_TUNING: Int = 0x04
        const val EFFECT_PARAM_SET_DAP_PARAM: Int = 0x05
        const val EFFECT_PARAM_SET_BYPASS: Int = 0x12
    }
}
