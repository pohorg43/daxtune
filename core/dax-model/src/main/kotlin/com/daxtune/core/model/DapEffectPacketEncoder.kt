package com.daxtune.core.model

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Encodes binary packets matching dolby::EffectParamParser (libdapparamstorage_sp.so @ 0x3344, 0x3430)
 * consumed by DapEffectContext::setParam(paramId = 0x00, packet) in libswdap_sp.so.
 */
object DapEffectPacketEncoder {

    // Standard Android audio_devices_t bitmasks (verified in EndpointParamCache::commit @ 0x138fc4)
    const val AUDIO_DEVICE_OUT_DEFAULT = 0x40000000
    const val AUDIO_DEVICE_OUT_EARPIECE = 0x1
    const val AUDIO_DEVICE_OUT_SPEAKER = 0x2
    const val AUDIO_DEVICE_OUT_WIRED_HEADSET = 0x4
    const val AUDIO_DEVICE_OUT_WIRED_HEADPHONE = 0x8
    const val AUDIO_DEVICE_OUT_BLUETOOTH_A2DP = 0x80
    const val AUDIO_DEVICE_OUT_BLUETOOTH_A2DP_HEADPHONES = 0x100
    const val AUDIO_DEVICE_OUT_USB_DEVICE = 0x4000
    const val AUDIO_DEVICE_OUT_USB_HEADSET = 0x4000000
    const val AUDIO_DEVICE_OUT_BLE_HEADSET = 0x20000000

    data class ParamCommand(
        val audioDevice: Int,
        val fourccId: Int,
        val values: IntArray
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ParamCommand) return false
            return audioDevice == other.audioDevice &&
                fourccId == other.fourccId &&
                values.contentEquals(other.values)
        }

        override fun hashCode(): Int {
            var res = audioDevice
            res = 31 * res + fourccId
            res = 31 * res + values.contentHashCode()
            return res
        }
    }

    /**
     * Wire layout (all little-endian int32):
     *   [commitDevice, numParams, (audioDevice, fourccId, valueCount, values[0..valueCount-1])...]
     *
     * Verified in libswdap_sp.so EndpointParamCache::commit(audio_devices_t, bool) @ 0x138fc4:
     * Passing AUDIO_DEVICE_OUT_DEFAULT (0x40000000) commits both default-cache entries AND
     * falls through to commit mCurrentDevice automatically for any active route!
     */
    fun encodePacket(
        commands: List<ParamCommand>,
        commitDevice: Int = AUDIO_DEVICE_OUT_DEFAULT
    ): ByteArray {
        val totalInts = 2 + commands.sumOf { 3 + it.values.size }
        val buf = ByteBuffer.allocate(totalInts * 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(commitDevice)
        buf.putInt(commands.size)
        for (cmd in commands) {
            buf.putInt(cmd.audioDevice)
            buf.putInt(cmd.fourccId)
            buf.putInt(cmd.values.size)
            for (v in cmd.values) {
                buf.putInt(v)
            }
        }
        return buf.array()
    }

    fun int32ToLeBytes(value: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()

    /** `gebs`: [N, freq[0..N-1], gain[0..N-1]] (verified libswdap_sp.so @ 0x13b8b8). */
    fun encodeGeqBands(audioDevice: Int, bands: List<EqBand>): ParamCommand {
        val n = bands.size
        val arr = IntArray(1 + 2 * n)
        arr[0] = n
        for (i in 0 until n) {
            arr[1 + i] = bands[i].frequencyHz
            arr[1 + n + i] = bands[i].gainRaw
        }
        return ParamCommand(audioDevice, ParameterRegistry.FOURCC_GEBS, arr)
    }

    /** `iebs`: [N, freq[0..N-1], target[0..N-1]] (verified libswdap_sp.so @ 0x13c290). */
    fun encodeIeqBands(audioDevice: Int, bands: List<EqBand>): ParamCommand {
        val n = bands.size
        val arr = IntArray(1 + 2 * n)
        arr[0] = n
        for (i in 0 until n) {
            arr[1 + i] = bands[i].frequencyHz
            arr[1 + n + i] = bands[i].gainRaw
        }
        return ParamCommand(audioDevice, ParameterRegistry.FOURCC_IEBS, arr)
    }

    /** `aobs`: [N, nCh=2, freq[0..N-1], left[0..N-1], right[0..N-1]] (verified libswdap_sp.so @ 0x13c928). */
    fun encodeAudioOptimizerBands(audioDevice: Int, bands: List<OptimizerBand>): ParamCommand {
        val n = bands.size
        val arr = IntArray(2 + 3 * n)
        arr[0] = n
        arr[1] = 2
        for (i in 0 until n) {
            arr[2 + i] = bands[i].frequencyHz
            arr[2 + n + i] = bands[i].gainLeftRaw
            arr[2 + 2 * n + i] = bands[i].gainRightRaw
        }
        return ParamCommand(audioDevice, ParameterRegistry.FOURCC_AOBS, arr)
    }

    /** `arbs`: [N, freq[0..N-1], thr_low[0..N-1], thr_high[0..N-1], isolated[0..N-1]] (verified @ 0x13c048). */
    fun encodeRegulatorBands(audioDevice: Int, bands: List<RegulatorBand>): ParamCommand {
        val n = bands.size
        val arr = IntArray(1 + 4 * n)
        arr[0] = n
        for (i in 0 until n) {
            arr[1 + i] = bands[i].frequencyHz
            arr[1 + n + i] = bands[i].thresholdLowRaw
            arr[1 + 2 * n + i] = bands[i].thresholdHighRaw
            arr[1 + 3 * n + i] = if (bands[i].isolatedBand) 1 else 0
        }
        return ParamCommand(audioDevice, ParameterRegistry.FOURCC_ARBS, arr)
    }

    fun encodeScalar(audioDevice: Int, fourccId: Int, value: Int): ParamCommand =
        ParamCommand(audioDevice, fourccId, intArrayOf(value))

    fun encodeIntArray(audioDevice: Int, fourccId: Int, values: IntArray): ParamCommand =
        ParamCommand(audioDevice, fourccId, values)

    /** `bmdt`: 80 flat ints (8 bands x 10 ints) verified at libswdap_sp.so @ 0x13b528. */
    fun encodeBassMbdrcTuning(audioDevice: Int, bands: List<BassMbdrcBand>): ParamCommand =
        ParamCommand(audioDevice, ParameterRegistry.FOURCC_BMDT, BassMbdrcBand.toWireIntArray(bands))

    /** `rssa`: [nCh=2, nBands=6, left[0..5], right[0..5]] verified at libswdap_sp.so @ 0x13cb94. */
    fun encodeSibilanceAmounts(audioDevice: Int, left: List<Int>, right: List<Int>): ParamCommand {
        val n = 6
        val arr = IntArray(2 + 2 * n)
        arr[0] = 2
        arr[1] = n
        for (i in 0 until n) {
            arr[2 + i] = left.getOrElse(i) { 0 }
            arr[2 + n + i] = right.getOrElse(i) { 0 }
        }
        return ParamCommand(audioDevice, ParameterRegistry.FOURCC_RSSA, arr)
    }

    /** `arsa`: [nCh=2, v0, v1, v2, v3] verified live in DlbDap2Process: setParam(arsa = #5[2, 96, 108, 0, 0]). */
    fun encodeRegulatorStressAmount(audioDevice: Int, values: List<Int>): ParamCommand {
        val arr = IntArray(1 + values.size)
        arr[0] = 2
        for (i in values.indices) arr[1 + i] = values[i]
        return ParamCommand(audioDevice, ParameterRegistry.FOURCC_ARSA, arr)
    }

    /**
     * `ceqt`: Verified in libdlbdsservice_sp.so ComplexEqualizerTranslator::dapTranslate (@ 0x353e8)
     * and libswdap_sp.so Dap2Process::setParam (@ 0x13c16c, 0x13c93c):
     *   [nCh=2, lenPerChannel=155, left[0..154], right[0..154]] (312 ints total).
     * Each channel array is [shift, Re0, Im0, Re1, Im1, ..., Re76, Im76] in Q15.
     */
    fun encodeComplexEqTuning(audioDevice: Int, left: List<Int>, right: List<Int>): ParamCommand {
        val len = ComplexEqEngine.RAW_CHANNEL_LEN
        val arr = IntArray(2 + 2 * len)
        arr[0] = 2
        arr[1] = len
        val safeL = if (left.size == len) left else ComplexEqEngine.flatRawChannel()
        val safeR = if (right.size == len) right else safeL
        for (i in 0 until len) {
            arr[2 + i] = safeL[i]
            arr[2 + len + i] = safeR[i]
        }
        return ParamCommand(audioDevice, ParameterRegistry.FOURCC_CEQT, arr)
    }

    /**
     * `dom`: Verified in OutputModeTranslator::dapTranslate + live DlbDap2Process:
     *   Speaker:   [virtualizerEnable, 0, if (monoDevice) 0 else 1, ...mixMatrix] (95 ints on OPLUS speaker)
     *   Headphone: [virtualizerEnable, 1, 0] (3 ints)
     */
    fun encodeOutputMode(
        audioDevice: Int,
        virtualizerEnabled: Boolean,
        endpointType: String,
        monoDevice: Boolean,
        mixMatrix: List<Int>
    ): ParamCommand {
        val en = if (virtualizerEnabled) 1 else 0
        val isSpeaker = endpointType.equals("speaker", ignoreCase = true) ||
            endpointType.equals("internal_speaker", ignoreCase = true)
        val arr = if (isSpeaker) {
            IntArray(3 + mixMatrix.size).apply {
                this[0] = en
                this[1] = 0
                this[2] = if (monoDevice) 0 else 1
                for (i in mixMatrix.indices) this[3 + i] = mixMatrix[i]
            }
        } else {
            intArrayOf(en, 1, 0)
        }
        return ParamCommand(audioDevice, ParameterRegistry.FOURCC_DOM, arr)
    }

    /** Global profile/GEQ parameters live under AUDIO_DEVICE_OUT_DEFAULT (0x40000000), matching libdlbdsservice_sp.so. */
    fun profileGlobalDevices(): List<Int> = listOf(AUDIO_DEVICE_OUT_DEFAULT)

    /** Endpoint & tuning parameters live under concrete audio_devices_t masks so 0x40000000 is never polluted. */
    fun endpointOnlyDevices(endpointType: String): List<Int> = when (endpointType.lowercase()) {
        "speaker", "internal_speaker" -> listOf(AUDIO_DEVICE_OUT_SPEAKER)
        "headphone" -> listOf(
            AUDIO_DEVICE_OUT_WIRED_HEADPHONE,
            AUDIO_DEVICE_OUT_WIRED_HEADSET,
            AUDIO_DEVICE_OUT_BLUETOOTH_A2DP,
            AUDIO_DEVICE_OUT_BLUETOOTH_A2DP_HEADPHONES,
            AUDIO_DEVICE_OUT_USB_HEADSET,
            AUDIO_DEVICE_OUT_USB_DEVICE,
            AUDIO_DEVICE_OUT_BLE_HEADSET
        )
        "bluetooth" -> listOf(
            AUDIO_DEVICE_OUT_BLUETOOTH_A2DP,
            AUDIO_DEVICE_OUT_BLUETOOTH_A2DP_HEADPHONES,
            AUDIO_DEVICE_OUT_BLE_HEADSET
        )
        "usb" -> listOf(
            AUDIO_DEVICE_OUT_USB_HEADSET,
            AUDIO_DEVICE_OUT_USB_DEVICE
        )
        else -> listOf(AUDIO_DEVICE_OUT_SPEAKER)
    }

    fun endpointTypeToAudioDevices(endpointType: String): List<Int> =
        listOf(AUDIO_DEVICE_OUT_DEFAULT) + endpointOnlyDevices(endpointType)
}
