package com.daxtune.core.root

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin AArch64 ELF64 binary property verifier for Dolby Audio / DAX / DAP services.
 *
 * Scans native Dolby audio binaries on THIS device (checking PT_LOAD + property_get* imports
 * + AArch64 ADRP+ADD / ADR code references), excluding pure Dolby Vision / HEVC video codecs,
 * and classifies active vs unused properties accurately (matching Overridify's Ground Truth).
 */
object DolbyElfPropScanner {

    private val searchRoots = listOf(
        "/odm/lib64",
        "/odm/bin",
        "/vendor/lib64",
        "/vendor/bin",
        "/system_ext/lib64",
        "/product/lib64"
    )

    private val audioBinaryKeywords = listOf(
        "dolby", "dap", "dax", "dlb", "codecext", "spatial"
    )

    // Pure video / Dolby Vision / HEVC Codec2 binaries excluded from Audio property list
    private val videoBinaryExclusions = listOf(
        "dvs", "hevc", "dolbycodec2", "c2.dolby", "codec2",
        "decoderprocessor", "encoderprocessor", "eglcore", "camera"
    )

    private val propApiMarkers = listOf(
        "property_get",
        "GetProperty",
        "GetBoolProperty",
        "GetIntProperty",
        "GetUintProperty",
        "__system_property_get",
        "__system_property_find",
        "property_set",
        "SetProperty"
    ).map { it.toByteArray(Charsets.US_ASCII) }

    // Matches real Dolby/DAX/DAP property names while avoiding false matches like "adapter"
    private val propNameRegex = Regex(
        "^(ro|persist|vendor|sys|debug)\\.[a-z0-9_.-]*(?:^|\\.|_)(dolby|dax|dap|dlb)[a-z0-9_.-]*$"
    )

    private val excludedPrefixes = listOf(
        "init.svc.", "init.svc_debug_pid.", "ro.boottime.", "cache_key."
    )

    // Pure Dolby Vision / Video codec property substrings excluded from Audio list
    private val videoPropMarkers = listOf(
        "dolby_vision", "dolbyvision", "dolbyv.", ".c2", "dumpyuv",
        "downscale", "overlayts", "c2fence", "swidk", "sync.output",
        "decoder.dump", "encoder.dump", "colormanager.dolby"
    )

    private data class LoadSegment(
        val fileOffset: Long,
        val vaddr: Long,
        val fileSize: Long,
        val flags: Int
    )

    private data class BinaryHit(
        val binaryName: String,
        val codeReferenced: Boolean
    )

    private data class PropMeta(
        val kind: PropValueKind,
        val rangeHint: String,
        val defaultValue: String,
        val note: String
    )

    fun scanDeviceProperties(
        liveProps: Map<String, String>,
        persistedProps: Map<String, String>
    ): List<DolbySystemProperty> {
        val discovered = linkedMapOf<String, MutableList<BinaryHit>>()

        val candidateFiles = collectCandidateBinaries()
        for (file in candidateFiles) {
            val hits = runCatching { scanSingleElf64(file) }.getOrNull() ?: continue
            val shortName = file.name
            for ((prop, isCodeRef) in hits) {
                discovered.getOrPut(prop) { mutableListOf() }.add(BinaryHit(shortName, isCodeRef))
            }
        }

        val result = mutableListOf<DolbySystemProperty>()

        // 1. Active binary-verified Dolby audio properties (including unset ones)
        for ((name, hits) in discovered) {
            val hasCodeRef = hits.any { it.codeReferenced }
            val bins = hits.map { it.binaryName }.distinct().sorted()
            val curVal = liveProps[name].orEmpty()
            val persVal = persistedProps[name].orEmpty()
            val meta = resolveMeta(name, curVal, verified = true)
            result += DolbySystemProperty(
                name = name,
                currentValue = curVal,
                persistedValue = persVal,
                status = if (hasCodeRef) PropVerificationStatus.VERIFIED_CODE_REF else PropVerificationStatus.VERIFIED_BINARY_STR,
                subsystem = classifySubsystem(name, bins),
                valueKind = meta.kind,
                rangeHint = meta.rangeHint,
                defaultValue = meta.defaultValue,
                verifiedBinaries = bins,
                isReadOnly = name.startsWith("ro."),
                note = meta.note
            )
        }

        // 2. Inactive / unused Dolby audio properties present in getprop or system.prop
        val allLiveDolby = (liveProps.keys + persistedProps.keys)
            .filter { isDolbyAudioPropName(it) && !discovered.containsKey(it) }
            .sorted()

        for (name in allLiveDolby) {
            val curVal = liveProps[name].orEmpty()
            val meta = resolveMeta(name, curVal, verified = false)
            result += DolbySystemProperty(
                name = name,
                currentValue = curVal,
                persistedValue = persistedProps[name].orEmpty(),
                status = PropVerificationStatus.UNVERIFIED_PLACEBO,
                subsystem = classifySubsystem(name, emptyList()),
                valueKind = meta.kind,
                rangeHint = meta.rangeHint,
                defaultValue = meta.defaultValue,
                verifiedBinaries = emptyList(),
                isReadOnly = name.startsWith("ro."),
                note = meta.note
            )
        }

        return result.sortedWith(
            compareBy<DolbySystemProperty>(
                { it.status.ordinal },
                { it.subsystem.ordinal },
                { it.name }
            )
        )
    }

    private fun collectCandidateBinaries(): List<File> {
        val out = linkedSetOf<File>()
        for (rootPath in searchRoots) {
            val root = File(rootPath)
            if (!root.isDirectory) continue
            root.walkTopDown()
                .maxDepth(3)
                .filter { f ->
                    if (!f.isFile || !f.canRead()) return@filter false
                    val len = f.length()
                    if (len < 1024L || len > 18L * 1024L * 1024L) return@filter false
                    val lower = f.name.lowercase()
                    if (videoBinaryExclusions.any { lower.contains(it) }) return@filter false
                    audioBinaryKeywords.any { lower.contains(it) }
                }
                .forEach { out.add(it) }
        }
        return out.toList()
    }

    private fun scanSingleElf64(file: File): Map<String, Boolean>? {
        val bytes = file.readBytes()
        if (bytes.size < 64) return null
        if (bytes[0] != 0x7F.toByte() || bytes[1] != 'E'.code.toByte() ||
            bytes[2] != 'L'.code.toByte() || bytes[3] != 'F'.code.toByte() ||
            bytes[4] != 2.toByte() || bytes[5] != 1.toByte()
        ) return null

        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val eMachine = buf.getShort(18).toInt() and 0xFFFF
        if (eMachine != 183) return null // EM_AARCH64

        val ePhoFF = buf.getLong(32)
        val ePhEntSize = buf.getShort(54).toInt() and 0xFFFF
        val ePhNum = buf.getShort(56).toInt() and 0xFFFF
        if (ePhoFF <= 0 || ePhEntSize < 56 || ePhNum <= 0 || ePhNum > 256) return null

        if (!containsAnyMarker(bytes, propApiMarkers)) return null

        val loads = mutableListOf<LoadSegment>()
        for (i in 0 until ePhNum) {
            val off = (ePhoFF + i.toLong() * ePhEntSize).toInt()
            if (off < 0 || off + 56 > bytes.size) break
            val pType = buf.getInt(off)
            if (pType == 1) { // PT_LOAD
                val pFlags = buf.getInt(off + 4)
                val pOffset = buf.getLong(off + 8)
                val pVaddr = buf.getLong(off + 16)
                val pFilesz = buf.getLong(off + 32)
                if (pOffset >= 0 && pFilesz > 0 && pOffset + pFilesz <= bytes.size) {
                    loads += LoadSegment(pOffset, pVaddr, pFilesz, pFlags)
                }
            }
        }
        if (loads.isEmpty()) return null

        val candByName = linkedMapOf<String, MutableList<Long>>()
        extractCandidateStrings(bytes, loads, candByName)
        if (candByName.isEmpty()) return null

        val pageMap = HashMap<Long, MutableList<Pair<Int, String>>>()
        val exactVaddrMap = HashMap<Long, String>()
        for ((name, vaddrs) in candByName) {
            for (va in vaddrs) {
                val page = va and -4096L
                val pageOff = (va and 0xFFFL).toInt()
                pageMap.getOrPut(page) { mutableListOf() }.add(pageOff to name)
                exactVaddrMap[va] = name
            }
        }

        val verifiedCode = HashSet<String>()

        for (seg in loads) {
            if ((seg.flags and 1) == 0) continue
            val start = seg.fileOffset.toInt()
            val nInsns = (seg.fileSize / 4L).toInt()
            for (i in 0 until nInsns) {
                val inst = buf.getInt(start + i * 4)
                val opMasked = inst and 0x9F000000.toInt()
                if (opMasked == 0x90000000.toInt()) {
                    val rd = inst and 0x1F
                    val immlo = (inst ushr 29) and 0x3
                    val immhi = (inst ushr 5) and 0x7FFFF
                    var imm = (immhi shl 2) or immlo
                    if ((imm and (1 shl 20)) != 0) imm = imm or (-1 shl 21)
                    val pc = seg.vaddr + i.toLong() * 4L
                    val targetPage = (pc and -4096L) + (imm.toLong() shl 12)
                    val hits = pageMap[targetPage] ?: continue

                    val limit = minOf(nInsns, i + 10)
                    for (j in (i + 1) until limit) {
                        val inst2 = buf.getInt(start + j * 4)
                        if ((inst2 and 0xFFC00000.toInt()) == 0x91000000.toInt()) {
                            val rn = (inst2 ushr 5) and 0x1F
                            if (rn == rd) {
                                val imm12 = (inst2 ushr 10) and 0xFFF
                                for ((po, pname) in hits) {
                                    if (po == imm12) verifiedCode.add(pname)
                                }
                            }
                        }
                    }
                } else if (opMasked == 0x10000000) {
                    val immlo = (inst ushr 29) and 0x3
                    val immhi = (inst ushr 5) and 0x7FFFF
                    var imm = (immhi shl 2) or immlo
                    if ((imm and (1 shl 20)) != 0) imm = imm or (-1 shl 21)
                    val pc = seg.vaddr + i.toLong() * 4L
                    val hitName = exactVaddrMap[pc + imm.toLong()]
                    if (hitName != null) verifiedCode.add(hitName)
                }
            }
        }

        val out = linkedMapOf<String, Boolean>()
        for (name in candByName.keys) {
            out[name] = verifiedCode.contains(name)
        }
        return out
    }

    private fun extractCandidateStrings(
        bytes: ByteArray,
        loads: List<LoadSegment>,
        out: MutableMap<String, MutableList<Long>>
    ) {
        val n = bytes.size
        var i = 0
        while (i < n) {
            if (!isPropChar(bytes[i])) {
                i++
                continue
            }
            val start = i
            while (i < n && isPropChar(bytes[i])) i++
            val len = i - start
            if (len in 8..92 && i < n && bytes[i] == 0.toByte()) {
                val s = String(bytes, start, len, Charsets.US_ASCII)
                if (isDolbyAudioPropName(s)) {
                    val vaddr = fileOffsetToVaddr(loads, start.toLong())
                    if (vaddr != null) {
                        out.getOrPut(s) { mutableListOf() }.add(vaddr)
                    }
                }
            }
        }
    }

    private fun isPropChar(b: Byte): Boolean {
        val c = b.toInt() and 0xFF
        return (c in 'a'.code..'z'.code) ||
            (c in '0'.code..'9'.code) ||
            c == '.'.code || c == '_'.code || c == '-'.code
    }

    private fun isDolbyAudioPropName(name: String): Boolean {
        if (name.length < 8 || name.length > 92) return false
        if (excludedPrefixes.any { name.startsWith(it) }) return false
        if (name.contains("..") || name.endsWith(".so") || name.endsWith(".")) return false
        val lower = name.lowercase()
        if (videoPropMarkers.any { lower.contains(it) }) return false
        return propNameRegex.matches(name)
    }

    private fun fileOffsetToVaddr(loads: List<LoadSegment>, fileOff: Long): Long? {
        for (seg in loads) {
            if (fileOff >= seg.fileOffset && fileOff < seg.fileOffset + seg.fileSize) {
                return seg.vaddr + (fileOff - seg.fileOffset)
            }
        }
        return null
    }

    private fun containsAnyMarker(data: ByteArray, markers: List<ByteArray>): Boolean {
        for (marker in markers) {
            if (indexOfBytes(data, marker) >= 0) return true
        }
        return false
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || needle.size > haystack.size) return -1
        val first = needle[0]
        val max = haystack.size - needle.size
        var i = 0
        while (i <= max) {
            if (haystack[i] == first) {
                var j = 1
                while (j < needle.size && haystack[i + j] == needle[j]) j++
                if (j == needle.size) return i
            }
            i++
        }
        return -1
    }

    private fun classifySubsystem(name: String, bins: List<String>): PropSubsystem {
        val lower = name.lowercase()
        val binStr = bins.joinToString(",").lowercase()
        return when {
            lower.startsWith("ro.vendor.dolby.") &&
                (lower.endsWith("brand") || lower.endsWith("manufacturer") || lower.endsWith("model") || lower.endsWith("device")) ->
                PropSubsystem.SYSTEM_ID
            lower.contains(".dap.") || lower.contains(".dax.") || lower.contains(".mi.") ||
                lower.contains("loglevel") || lower.contains("audio.dolby") ||
                binStr.contains("swdap") || binStr.contains("dapparam") || binStr.contains("spatializer") ->
                PropSubsystem.AUDIO_DAP
            else -> PropSubsystem.UNKNOWN
        }
    }

    private fun resolveMeta(name: String, currentValue: String, verified: Boolean): PropMeta {
        if (verified) {
            return when (name) {
                "vendor.dolby.dap.param.tee" -> PropMeta(
                    kind = PropValueKind.INT_RANGE,
                    rangeHint = "0–3",
                    defaultValue = "0",
                    note = "note_tee"
                )
                "vendor.dolby.mi.metadata.log" -> PropMeta(
                    kind = PropValueKind.BOOL_ZERO_ONE,
                    rangeHint = "0–1",
                    defaultValue = "0",
                    note = "note_mi_log"
                )
                "vendor.dolby.debug.dap_pcm_dump" -> PropMeta(
                    kind = PropValueKind.BOOL_ZERO_ONE,
                    rangeHint = "0–1",
                    defaultValue = "0",
                    note = "note_pcm_dump"
                )
                "persist.vendor.dolby.loglevel" -> PropMeta(
                    kind = PropValueKind.INT_RANGE,
                    rangeHint = "0–6",
                    defaultValue = "2",
                    note = "note_loglevel"
                )
                "ro.vendor.dolby.brand", "ro.vendor.dolby.manufacturer",
                "ro.vendor.dolby.model", "ro.vendor.dolby.device" -> PropMeta(
                    kind = PropValueKind.STRING,
                    rangeHint = "",
                    defaultValue = "",
                    note = "note_oem_id"
                )
                else -> {
                    val lowerVal = currentValue.lowercase()
                    val kind = when {
                        lowerVal == "true" || lowerVal == "false" -> PropValueKind.BOOL_TRUE_FALSE
                        name.contains("enable") || name.contains("dump") || name.contains(".log") -> PropValueKind.BOOL_ZERO_ONE
                        else -> PropValueKind.STRING
                    }
                    PropMeta(kind = kind, rangeHint = if (kind == PropValueKind.BOOL_ZERO_ONE) "0–1" else "", defaultValue = "", note = "")
                }
            }
        }

        // Careful, accurate verdict keys for inactive properties
        val note = when {
            name == "ro.vendor.dolby.dax.version" -> "note_factory_info"
            name.contains("platform.support.dolby") -> "note_amlogic"
            name.contains("dolby.ds2.") || name.endsWith("dolby.ds.state") -> "note_legacy_ds2"
            name.contains("fade_switch") -> "note_legacy_fade"
            name.contains("profile.default") -> "note_legacy_profile"
            name.contains("dax.support") || name.contains("control.support") ||
                name.contains("dax.version") || name.contains("dolby.eq.half") ||
                name.contains("surround.enable") -> "note_legacy_dax2"
            else -> "note_unused_generic"
        }
        return PropMeta(kind = PropValueKind.STRING, rangeHint = "", defaultValue = "", note = note)
    }
}
