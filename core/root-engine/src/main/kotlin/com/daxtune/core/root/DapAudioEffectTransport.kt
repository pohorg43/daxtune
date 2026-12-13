package com.daxtune.core.root

import android.media.audiofx.AudioEffect
import com.daxtune.core.model.DapEffectPacketEncoder
import java.util.UUID

/**
 * Pure-Kotlin live DSP transport targeting Dolby DAP AudioEffect (libswdap_sp.so).
 *
 * Uses EPHEMERAL AudioEffect attachment (attach -> setParameter -> immediate release) so we NEVER
 * permanently hold priority=10 control over OEM Dolby controller (e.g. com.oplus.audio.effectcenter,
 * priority=1). System Dolby presets and toggles continue working normally alongside DaxTune.
 *
 * Verified in Phase 2 (docs/DOLBY_REVERSE_SPEC.md Section 5.1):
 *   - EFFECT_TYPE_DAP = 46d279d9-9be7-453d-9d7c-ef937f675587
 *   - EFFECT_UUID_DAP = 9d4921da-8225-4f29-aefa-39537a04bcaa
 *   - paramId 0x00 -> DapEffectContext::setParamValues(EffectParamParser packet)
 *   - header word 0 = AUDIO_DEVICE_OUT_DEFAULT (0x40000000) commits default + mCurrentDevice!
 */
class DapAudioEffectTransport {

    private val ctor by lazy {
        AudioEffect::class.java.getConstructor(
            UUID::class.java,
            UUID::class.java,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType
        )
    }

    private val setParamMethod by lazy {
        AudioEffect::class.java.getMethod(
            "setParameter",
            ByteArray::class.java,
            ByteArray::class.java
        )
    }

    private val getParamMethod by lazy {
        AudioEffect::class.java.getMethod(
            "getParameter",
            ByteArray::class.java,
            ByteArray::class.java
        )
    }

    @Synchronized
    fun sendParamPacket(packet: ByteArray): LiveApplyResult {
        var fx: AudioEffect? = null
        return try {
            fx = ctor.newInstance(
                EFFECT_TYPE_DAP,
                EFFECT_UUID_DAP,
                CONTROL_PRIORITY,
                GLOBAL_SESSION_ID
            )
            val paramKey = DapEffectPacketEncoder.int32ToLeBytes(EFFECT_PARAM_SET_VALUES)
            val status = (setParamMethod.invoke(fx, paramKey, packet) as? Int) ?: -1
            if (status == AudioEffect.SUCCESS) {
                LiveApplyResult(true, status, "Applied (${packet.size} B)")
            } else {
                LiveApplyResult(false, status, "AudioEffect.setParameter returned $status")
            }
        } catch (t: Throwable) {
            val cause = t.cause ?: t
            LiveApplyResult(false, -1, "${cause.javaClass.simpleName}: ${cause.message}")
        } finally {
            runCatching { fx?.release() }
        }
    }

    @Synchronized
    fun setBypass(bypass: Boolean): LiveApplyResult {
        var fx: AudioEffect? = null
        return try {
            fx = ctor.newInstance(
                EFFECT_TYPE_DAP,
                EFFECT_UUID_DAP,
                CONTROL_PRIORITY,
                GLOBAL_SESSION_ID
            )
            val key = DapEffectPacketEncoder.int32ToLeBytes(EFFECT_PARAM_SET_BYPASS)
            val value = DapEffectPacketEncoder.int32ToLeBytes(if (bypass) 1 else 0)
            val status = (setParamMethod.invoke(fx, key, value) as? Int) ?: -1
            LiveApplyResult(status == AudioEffect.SUCCESS, status, "Bypass=$bypass status=$status")
        } catch (t: Throwable) {
            val cause = t.cause ?: t
            LiveApplyResult(false, -1, "${cause.javaClass.simpleName}: ${cause.message}")
        } finally {
            runCatching { fx?.release() }
        }
    }

    /**
     * Switches the active Dolby profile directly in `libswdap_sp.so` -> `IDms::setDapParam`
     * using the exact wire format verified in `DolbyAudioEffect.setProfile`:
     *   paramKey = EFFECT_PARAM_SET_DAP_PARAM (0x05)
     *   value    = [0x0A000000 (LE), 1 (LE), profileId (LE)]
     */
    @Synchronized
    fun setDapProfile(profileId: Int): LiveApplyResult {
        var fx: AudioEffect? = null
        return try {
            fx = ctor.newInstance(
                EFFECT_TYPE_DAP,
                EFFECT_UUID_DAP,
                CONTROL_PRIORITY,
                GLOBAL_SESSION_ID
            )
            val key = DapEffectPacketEncoder.int32ToLeBytes(EFFECT_PARAM_SET_DAP_PARAM)
            val payload = ByteArray(12)
            DapEffectPacketEncoder.int32ToLeBytes(DAP_OPCODE_SET_PROFILE).copyInto(payload, 0)
            DapEffectPacketEncoder.int32ToLeBytes(1).copyInto(payload, 4)
            DapEffectPacketEncoder.int32ToLeBytes(profileId).copyInto(payload, 8)
            val status = (setParamMethod.invoke(fx, key, payload) as? Int) ?: -1
            LiveApplyResult(status == AudioEffect.SUCCESS, status, "setDapProfile($profileId) status=$status")
        } catch (t: Throwable) {
            val cause = t.cause ?: t
            LiveApplyResult(false, -1, "${cause.javaClass.simpleName}: ${cause.message}")
        } finally {
            runCatching { fx?.release() }
        }
    }

    /**
     * Sets the active tuning device ID for a port via `EFFECT_PARAM_SET_SELECTED_TUNING` (0x04),
     * matching `DolbyAudioEffect.setSelectedTuningDevice(port, deviceId)`.
     */
    @Synchronized
    fun setSelectedTuningDevice(portId: Int, deviceId: String): LiveApplyResult {
        var fx: AudioEffect? = null
        return try {
            fx = ctor.newInstance(
                EFFECT_TYPE_DAP,
                EFFECT_UUID_DAP,
                CONTROL_PRIORITY,
                GLOBAL_SESSION_ID
            )
            val key = DapEffectPacketEncoder.int32ToLeBytes(EFFECT_PARAM_SET_SELECTED_TUNING)
            val devBytes = deviceId.toByteArray(Charsets.UTF_8)
            val payload = ByteArray(4 + devBytes.size)
            DapEffectPacketEncoder.int32ToLeBytes(portId).copyInto(payload, 0)
            devBytes.copyInto(payload, 4)
            val status = (setParamMethod.invoke(fx, key, payload) as? Int) ?: -1
            LiveApplyResult(status == AudioEffect.SUCCESS, status, "setSelectedTuningDevice($portId,$deviceId) status=$status")
        } catch (t: Throwable) {
            val cause = t.cause ?: t
            LiveApplyResult(false, -1, "${cause.javaClass.simpleName}: ${cause.message}")
        } finally {
            runCatching { fx?.release() }
        }
    }

    @Synchronized
    fun queryAllSelectedTuningDevices(): Map<String, String> {
        var fx: AudioEffect? = null
        val result = linkedMapOf<String, String>()
        return try {
            fx = ctor.newInstance(
                EFFECT_TYPE_DAP,
                EFFECT_UUID_DAP,
                0,
                GLOBAL_SESSION_ID
            )
            for ((portId, portName) in KNOWN_PORTS) {
                val paramId = (portId shl 16) or EFFECT_PARAM_SET_SELECTED_TUNING
                val key = DapEffectPacketEncoder.int32ToLeBytes(paramId)
                val out = ByteArray(128)
                val rc = runCatching { (getParamMethod.invoke(fx, key, out) as? Int) ?: -1 }.getOrDefault(-1)
                if (rc > 0) {
                    val limit = rc.coerceAtMost(out.size)
                    var end = 0
                    while (end < limit && out[end] != 0.toByte()) end++
                    val raw = String(out, 0, end, Charsets.UTF_8)
                        .filter { it.code in 0x20..0x7E }
                        .trim()
                    val token = raw.split(Regex("\\s+")).firstOrNull().orEmpty()
                    if (token.isNotBlank()) {
                        result[portName] = token
                    }
                }
            }
            result
        } catch (_: Throwable) {
            result
        } finally {
            runCatching { fx?.release() }
        }
    }

    @Synchronized
    fun queryDapCoreVersion(): String {
        var fx: AudioEffect? = null
        return try {
            fx = ctor.newInstance(
                EFFECT_TYPE_DAP,
                EFFECT_UUID_DAP,
                0,
                GLOBAL_SESSION_ID
            )
            val key = DapEffectPacketEncoder.int32ToLeBytes(EFFECT_PARAM_VERSION)
            val out = ByteArray(64)
            val rc = (getParamMethod.invoke(fx, key, out) as? Int) ?: -1
            if (rc > 0) {
                val limit = rc.coerceAtMost(out.size)
                var end = 0
                while (end < limit && out[end] != 0.toByte()) end++
                String(out, 0, end, Charsets.UTF_8)
                    .filter { it.code in 0x20..0x7E }
                    .trim()
            } else {
                ""
            }
        } catch (_: Throwable) {
            ""
        } finally {
            runCatching { fx?.release() }
        }
    }

    @Synchronized
    fun release() {
        // Ephemeral handles are released immediately after each transaction.
    }

    companion object {
        val EFFECT_TYPE_DAP: UUID = UUID.fromString("46d279d9-9be7-453d-9d7c-ef937f675587")
        val EFFECT_UUID_DAP: UUID = UUID.fromString("9d4921da-8225-4f29-aefa-39537a04bcaa")
        const val GLOBAL_SESSION_ID: Int = 0
        const val CONTROL_PRIORITY: Int = 10

        const val EFFECT_PARAM_SET_VALUES: Int = 0x00
        const val EFFECT_PARAM_VERSION: Int = 0x03
        const val EFFECT_PARAM_SET_SELECTED_TUNING: Int = 0x04
        const val EFFECT_PARAM_SET_DAP_PARAM: Int = 0x05
        const val EFFECT_PARAM_SET_BYPASS: Int = 0x12

        const val DAP_OPCODE_SET_PROFILE: Int = 0x0A000000

        val KNOWN_PORTS: List<Pair<Int, String>> = listOf(
            0 to "internal_speaker",
            1 to "hdmi",
            2 to "miracast",
            3 to "headphone",
            4 to "bluetooth",
            5 to "usb"
        )
    }
}
