package com.daxtune.core.model

/**
 * Verified DSP parameter descriptor grounded in libswdap_sp.so & libdlbdsservice_sp.so disassembly.
 */
data class ParameterSpec(
    val xmlTag: String,
    val fourcc: Int,
    val scope: ParamScope,
    val category: ParamCategory,
    val unit: ParamUnit,
    val safetyTier: SafetyTier,
    val hardMin: Int,
    val hardMax: Int,
    val standardMin: Int = hardMin,
    val standardMax: Int = hardMax,
    val step: Int = 1
) {
    fun clampForTier(raw: Int, expertUnlocked: Boolean): Int {
        val min = if (expertUnlocked) hardMin else standardMin
        val max = if (expertUnlocked) hardMax else standardMax
        return raw.coerceIn(min, max)
    }
}

/**
 * Schema registry of verified DAX3 DSP parameters and their hardware/DSP clamp limits
 * (see docs/DOLBY_REVERSE_SPEC.md Section 4).
 */
object ParameterRegistry {

    // Verified FourCC constants from Dap2Process::setParam (libswdap_sp.so @ 0x13b1ec)
    val FOURCC_GEBS = DaxScale.fourccLe("gebs")
    val FOURCC_IEBS = DaxScale.fourccLe("iebs")
    val FOURCC_AOBS = DaxScale.fourccLe("aobs")
    val FOURCC_ARBS = DaxScale.fourccLe("arbs")
    val FOURCC_VBHG = DaxScale.fourccLe("vbhg")
    val FOURCC_BMDT = DaxScale.fourccLe("bmdt")
    val FOURCC_RSSA = DaxScale.fourccLe("rssa")
    val FOURCC_VBCT = DaxScale.fourccLe("vbct")
    val FOURCC_VBHM = DaxScale.fourccLe("vbhm")
    val FOURCC_VBHB = DaxScale.fourccLe("vbhb")
    val FOURCC_VBSF = DaxScale.fourccLe("vbsf")
    val FOURCC_VBMF = DaxScale.fourccLe("vbmf")
    val FOURCC_VBMX = DaxScale.fourccLe("vbmx")
    val FOURCC_ARSA = DaxScale.fourccLe("arsa")
    val FOURCC_VBON = DaxScale.fourccLe("vbon")
    val FOURCC_VBM = DaxScale.fourccLe("vbm")
    val FOURCC_DOM = DaxScale.fourccLe("dom")
    val FOURCC_CEON = DaxScale.fourccLe("ceon")
    val FOURCC_CEQT = DaxScale.fourccLe("ceqt")

    val specs: List<ParameterSpec> = listOf(
        // === EQUALIZER ===
        ParameterSpec(
            xmlTag = "graphic-equalizer-enable",
            fourcc = DaxScale.fourccLe("geon"), // handled via profile/effect
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.EQUALIZER,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "graphic-equalizer-bands",
            fourcc = FOURCC_GEBS,
            scope = ParamScope.GEQ_PRESET,
            category = ParamCategory.EQUALIZER,
            unit = ParamUnit.SIXTEENTH_DB,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -576, hardMax = 576,      // -36..+36 dB in libswdap_sp.so
            standardMin = -192, standardMax = 192, // -12..+12 dB safe limit
            step = 8 // 0.5 dB step
        ),
        ParameterSpec(
            xmlTag = "ieq-enable",
            fourcc = DaxScale.fourccLe("ieon"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.EQUALIZER,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "ieq-amount",
            fourcc = DaxScale.fourccLe("iea"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.EQUALIZER,
            unit = ParamUnit.INTEGER,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 16
        ),
        ParameterSpec(
            xmlTag = "ieq-bands",
            fourcc = FOURCC_IEBS,
            scope = ParamScope.IEQ_PRESET,
            category = ParamCategory.EQUALIZER,
            unit = ParamUnit.SIXTEENTH_DB,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -480, hardMax = 480,      // -30..+30 dB
            standardMin = -192, standardMax = 256, // -12..+16 dB
            step = 8
        ),
        ParameterSpec(
            xmlTag = "complex-equalizer-enable",
            fourcc = FOURCC_CEON,
            scope = ParamScope.TUNING,
            category = ParamCategory.EQUALIZER,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),

        // === AUDIO OPTIMIZER ===
        ParameterSpec(
            xmlTag = "audio-optimizer-enable",
            fourcc = DaxScale.fourccLe("aoon"),
            scope = ParamScope.TUNING,
            category = ParamCategory.OPTIMIZER,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "audio-optimizer-bands",
            fourcc = FOURCC_AOBS,
            scope = ParamScope.TUNING,
            category = ParamCategory.OPTIMIZER,
            unit = ParamUnit.SIXTEENTH_DB,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -480, hardMax = 480,      // -30..+30 dB in libswdap_sp.so
            standardMin = -192, standardMax = 192, // -12..+12 dB
            step = 8
        ),

        // === BASS & VIRTUALIZER ===
        ParameterSpec(
            xmlTag = "bass-enhancer-enable",
            fourcc = DaxScale.fourccLe("beon"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "bass-enhancer-boost",
            fourcc = DaxScale.fourccLe("beb"),
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.SIXTEENTH_DB,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 384,         // 0..+24 dB
            standardMin = 0, standardMax = 192, // 0..+12 dB
            step = 8
        ),
        ParameterSpec(
            xmlTag = "bass-enhancer-cutoff-frequency",
            fourcc = DaxScale.fourccLe("becf"),
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.HERTZ,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 20, hardMax = 2000,
            step = 5
        ),
        ParameterSpec(
            xmlTag = "bass-enhancer-width",
            fourcc = DaxScale.fourccLe("bew"),
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.SIXTEENTH_OCTAVE,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 2, hardMax = 64
        ),
        ParameterSpec(
            xmlTag = "bass-extraction-enable",
            fourcc = DaxScale.fourccLe("bexe"),
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "bass-extraction-cutoff-frequency",
            fourcc = DaxScale.fourccLe("bexf"),
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.HERTZ,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 45, hardMax = 500,
            step = 5
        ),
        ParameterSpec(
            xmlTag = "virtual-bass-mode",
            fourcc = DaxScale.fourccLe("vbm"),
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.ENUM_INDEX,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 3
        ),
        ParameterSpec(
            xmlTag = "virtual-bass-overall-gain",
            fourcc = DaxScale.fourccLe("vbog"),
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.SIXTEENTH_DB,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -480, hardMax = 0,
            step = 8
        ),
        ParameterSpec(
            xmlTag = "virtual-bass-slope-gain",
            fourcc = DaxScale.fourccLe("vbsg"),
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.DB_PER_OCTAVE,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -3, hardMax = 0
        ),
        ParameterSpec(
            xmlTag = "virtual-bass-rolloff-gain",
            fourcc = DaxScale.fourccLe("vbrg"),
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.SIXTEENTH_DB,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -480, hardMax = 0,
            step = 8
        ),
        ParameterSpec(
            xmlTag = "virtual-bass-blend-linear-gain",
            fourcc = DaxScale.fourccLe("vbbg"),
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.INTEGER,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -32, hardMax = 32
        ),
        ParameterSpec(
            xmlTag = "virtual-bass-process-enable",
            fourcc = FOURCC_VBON, // Verified in VirtualBassEnableTranslator + DlbEffectDap (resets DAP VB engine)
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "virtual-bass-src-freqs",
            fourcc = FOURCC_VBSF,
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.INT_ARRAY,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 30, hardMax = 270
        ),
        ParameterSpec(
            xmlTag = "virtual-bass-mix-freqs",
            fourcc = FOURCC_VBMF,
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.INT_ARRAY,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 938
        ),
        ParameterSpec(
            xmlTag = "virtual-bass-mix-frequency",
            fourcc = FOURCC_VBMX,
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.INT_ARRAY,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1500
        ),
        ParameterSpec(
            xmlTag = "virtual-bass-subgains",
            fourcc = FOURCC_VBHG,
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.INT_ARRAY,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -480, hardMax = 96
        ),
        ParameterSpec(
            xmlTag = "virtual-bass-harmgains",
            fourcc = FOURCC_VBHM,
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.INT_ARRAY,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -2080, hardMax = 480
        ),
        ParameterSpec(
            xmlTag = "virtual-bass-hybgains",
            fourcc = FOURCC_VBHB,
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.INT_ARRAY,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -480, hardMax = 480
        ),
        ParameterSpec(
            xmlTag = "virtual-bass-compressor-tuning",
            fourcc = FOURCC_VBCT,
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.INT_ARRAY,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -1600, hardMax = 1000
        ),
        ParameterSpec(
            xmlTag = "bass-mbdrc-enable",
            fourcc = DaxScale.fourccLe("bmde"),
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "bass-mbdrc-tuning",
            fourcc = FOURCC_BMDT,
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.INT_ARRAY,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -2080, hardMax = 1000
        ),
        ParameterSpec(
            xmlTag = "surround-decoder-enable",
            fourcc = DaxScale.fourccLe("ngon"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "surround-decoder-diffuse-relocating-to-front-amount",
            fourcc = DaxScale.fourccLe("sdfa"),
            scope = ParamScope.PROFILE,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.INTEGER,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 8
        ),
        ParameterSpec(
            xmlTag = "surround-boost",
            fourcc = DaxScale.fourccLe("dsb"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.SIXTEENTH_DB,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 96, // 0..+6 dB
            step = 8
        ),
        ParameterSpec(
            xmlTag = "virtualizer-enable",
            fourcc = FOURCC_DOM, // Translated via OutputModeTranslator -> `dom` [enable, endpoint, orientation, ...mix_matrix]
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "virtualizer-start-band",
            fourcc = DaxScale.fourccLe("svsb"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.INTEGER,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 18
        ),
        ParameterSpec(
            xmlTag = "headphone-virtualizer-mode",
            fourcc = DaxScale.fourccLe("hvm"),
            scope = ParamScope.PROFILE,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.ENUM_INDEX,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 2
        ),
        ParameterSpec(
            xmlTag = "headphone-virtualizer-steerer-source-distance",
            fourcc = DaxScale.fourccLe("vssd"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.INTEGER,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 4, hardMax = 64
        ),
        ParameterSpec(
            xmlTag = "advanced-headphone-virtualizer-lr-angle",
            fourcc = DaxScale.fourccLe("hlra"),
            scope = ParamScope.PROFILE,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.DEGREES,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 90
        ),
        ParameterSpec(
            xmlTag = "speaker-virtualizer-mode",
            fourcc = DaxScale.fourccLe("svm"),
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.ENUM_INDEX,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 2
        ),
        ParameterSpec(
            xmlTag = "height-filter-mode",
            fourcc = DaxScale.fourccLe("dhfm"),
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.ENUM_INDEX,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 3
        ),
        ParameterSpec(
            xmlTag = "advanced-speaker-virtualizer-start-bin",
            fourcc = DaxScale.fourccLe("avsb"),
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.INTEGER,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 76
        ),
        ParameterSpec(
            xmlTag = "virtualizer-front-speaker-angle",
            fourcc = DaxScale.fourccLe("dfsa"),
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.DEGREES,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 30
        ),
        ParameterSpec(
            xmlTag = "virtualizer-height-speaker-angle",
            fourcc = DaxScale.fourccLe("dhsa"),
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.DEGREES,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 30
        ),
        ParameterSpec(
            xmlTag = "virtualizer-surround-speaker-angle",
            fourcc = DaxScale.fourccLe("dsa"),
            scope = ParamScope.TUNING,
            category = ParamCategory.BASS_AND_VIRTUALIZER,
            unit = ParamUnit.DEGREES,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 30
        ),

        // === VOLUME & DYNAMICS ===
        ParameterSpec(
            xmlTag = "volume-leveler-enable",
            fourcc = DaxScale.fourccLe("dvle"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "volume-leveler-amount",
            fourcc = DaxScale.fourccLe("dvla"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.INTEGER,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 10
        ),
        ParameterSpec(
            xmlTag = "volume-leveler-in-target",
            fourcc = DaxScale.fourccLe("dvli"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.SIXTEENTH_DB,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -640, hardMax = 0,
            step = 16
        ),
        ParameterSpec(
            xmlTag = "volume-leveler-out-target",
            fourcc = DaxScale.fourccLe("dvlo"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.SIXTEENTH_DB,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -640, hardMax = 0,
            step = 16
        ),
        ParameterSpec(
            xmlTag = "volume-modeler-enable",
            fourcc = DaxScale.fourccLe("dvme"),
            scope = ParamScope.PROFILE,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "volume-modeler-calibration",
            fourcc = DaxScale.fourccLe("dvmc"),
            scope = ParamScope.TUNING,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.SIXTEENTH_DB,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -320, hardMax = 320, // -20..+20 dB
            standardMin = -192, standardMax = 192,
            step = 8
        ),
        ParameterSpec(
            xmlTag = "dialog-enhancer-enable",
            fourcc = DaxScale.fourccLe("deon"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "dialog-enhancer-amount",
            fourcc = DaxScale.fourccLe("dea"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.INTEGER,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 16
        ),
        ParameterSpec(
            xmlTag = "dialog-enhancer-ducking",
            fourcc = DaxScale.fourccLe("ded"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.INTEGER,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 16
        ),
        ParameterSpec(
            xmlTag = "volume-leveler-compressor-enable",
            fourcc = DaxScale.fourccLe("dvlc"),
            scope = ParamScope.TUNING,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "volmax-boost",
            fourcc = DaxScale.fourccLe("vmb"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.SIXTEENTH_DB,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 192,        // 0..+12 dB
            standardMin = 0, standardMax = 96, // 0..+6 dB
            step = 8
        ),
        ParameterSpec(
            xmlTag = "calibration-boost",
            fourcc = DaxScale.fourccLe("plb"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.SIXTEENTH_DB,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 192,
            standardMin = 0, standardMax = 96,
            step = 8
        ),
        ParameterSpec(
            xmlTag = "peak-value",
            fourcc = DaxScale.fourccLe("dplp"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.INTEGER,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 1, hardMax = 256
        ),
        ParameterSpec(
            xmlTag = "reverb-suppression-enable",
            fourcc = DaxScale.fourccLe("rvse"),
            scope = ParamScope.PROFILE,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "reverb-suppression-amount",
            fourcc = DaxScale.fourccLe("rvsa"),
            scope = ParamScope.PROFILE,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.INTEGER,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 16
        ),
        ParameterSpec(
            xmlTag = "hearing-protection-enable",
            fourcc = DaxScale.fourccLe("hpon"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "hearing-protection-rms-averaging-time-win-len",
            fourcc = DaxScale.fourccLe("hptw"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.INTEGER,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 1, hardMax = 30
        ),
        ParameterSpec(
            xmlTag = "hearing-protection-rms-attenuation-target",
            fourcc = DaxScale.fourccLe("hpat"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.SIXTEENTH_DB,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -1280, hardMax = 0,
            step = 16
        ),
        ParameterSpec(
            xmlTag = "hearing-protection-attenuation-attack-time",
            fourcc = DaxScale.fourccLe("hpaa"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.MILLISECONDS,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 6000,
            step = 10
        ),
        ParameterSpec(
            xmlTag = "hearing-protection-attenuation-release-time",
            fourcc = DaxScale.fourccLe("hpar"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.MILLISECONDS,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 6000,
            step = 10
        ),

        // === REGULATOR / HARDWARE PROTECTION (EXPERT ONLY) ===
        ParameterSpec(
            xmlTag = "regulator-enable",
            fourcc = DaxScale.fourccLe("aron"),
            scope = ParamScope.TUNING,
            category = ParamCategory.REGULATOR_PROTECTION,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.EXPERT_HARDWARE_RISK,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "regulator-tuning",
            fourcc = FOURCC_ARBS,
            scope = ParamScope.TUNING,
            category = ParamCategory.REGULATOR_PROTECTION,
            unit = ParamUnit.SIXTEENTH_DB,
            safetyTier = SafetyTier.EXPERT_HARDWARE_RISK,
            hardMin = -2080, hardMax = 0,
            step = 8
        ),
        ParameterSpec(
            xmlTag = "regulator-overdrive",
            fourcc = DaxScale.fourccLe("arod"),
            scope = ParamScope.TUNING,
            category = ParamCategory.REGULATOR_PROTECTION,
            unit = ParamUnit.SIXTEENTH_DB,
            safetyTier = SafetyTier.EXPERT_HARDWARE_RISK,
            hardMin = 0, hardMax = 192, // 0..+12 dB
            step = 8
        ),
        ParameterSpec(
            xmlTag = "regulator-distortion-slope",
            fourcc = DaxScale.fourccLe("ards"),
            scope = ParamScope.TUNING,
            category = ParamCategory.REGULATOR_PROTECTION,
            unit = ParamUnit.INTEGER,
            safetyTier = SafetyTier.EXPERT_HARDWARE_RISK,
            hardMin = 0, hardMax = 16
        ),
        ParameterSpec(
            xmlTag = "regulator-timbre-preservation",
            fourcc = DaxScale.fourccLe("artp"),
            scope = ParamScope.TUNING,
            category = ParamCategory.REGULATOR_PROTECTION,
            unit = ParamUnit.INTEGER,
            safetyTier = SafetyTier.EXPERT_HARDWARE_RISK,
            hardMin = 0, hardMax = 16
        ),
        ParameterSpec(
            xmlTag = "regulator-speaker-dist-enable",
            fourcc = DaxScale.fourccLe("arde"),
            scope = ParamScope.TUNING,
            category = ParamCategory.REGULATOR_PROTECTION,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.EXPERT_HARDWARE_RISK,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "regulator-stress-amount",
            fourcc = FOURCC_ARSA,
            scope = ParamScope.TUNING,
            category = ParamCategory.REGULATOR_PROTECTION,
            unit = ParamUnit.INT_ARRAY,
            safetyTier = SafetyTier.EXPERT_HARDWARE_RISK,
            hardMin = 0, hardMax = 288
        ),
        ParameterSpec(
            xmlTag = "regulator-sibilance-suppress-enable",
            fourcc = DaxScale.fourccLe("rsse"),
            scope = ParamScope.TUNING,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "regulator-sibilance-suppress-amounts-left",
            fourcc = FOURCC_RSSA,
            scope = ParamScope.TUNING,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.INT_ARRAY,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -560, hardMax = 0
        ),
        ParameterSpec(
            xmlTag = "regulator-sibilance-suppress-amounts-right",
            fourcc = FOURCC_RSSA,
            scope = ParamScope.TUNING,
            category = ParamCategory.VOLUME_AND_DYNAMICS,
            unit = ParamUnit.INT_ARRAY,
            safetyTier = SafetyTier.STANDARD,
            hardMin = -560, hardMax = 0
        ),

        // === MEDIA INTELLIGENCE ===
        ParameterSpec(
            xmlTag = "mi-ieq-steering-enable",
            fourcc = DaxScale.fourccLe("miee"),
            scope = ParamScope.PROFILE,
            category = ParamCategory.MEDIA_INTELLIGENCE,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "mi-dv-leveler-steering-enable",
            fourcc = DaxScale.fourccLe("mdle"),
            scope = ParamScope.PROFILE,
            category = ParamCategory.MEDIA_INTELLIGENCE,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "mi-dialog-enhancer-steering-enable",
            fourcc = DaxScale.fourccLe("mdee"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.MEDIA_INTELLIGENCE,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "mi-surround-compressor-steering-enable",
            fourcc = DaxScale.fourccLe("msce"),
            scope = ParamScope.PROFILE,
            category = ParamCategory.MEDIA_INTELLIGENCE,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "mi-adaptive-virtualizer-steering-enable",
            fourcc = DaxScale.fourccLe("mave"),
            scope = ParamScope.PROFILE,
            category = ParamCategory.MEDIA_INTELLIGENCE,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        ),
        ParameterSpec(
            xmlTag = "mi-virtualizer-binaural-steering-enable",
            fourcc = DaxScale.fourccLe("mvbe"),
            scope = ParamScope.PROFILE_ENDPOINT,
            category = ParamCategory.MEDIA_INTELLIGENCE,
            unit = ParamUnit.BOOLEAN,
            safetyTier = SafetyTier.STANDARD,
            hardMin = 0, hardMax = 1
        )
    )

    private val byTag: Map<String, ParameterSpec> = specs.associateBy { it.xmlTag }
    private val byFourcc: Map<Int, ParameterSpec> = specs.filter { it.fourcc != 0 }.associateBy { it.fourcc }

    fun findByTag(xmlTag: String): ParameterSpec? = byTag[xmlTag]

    fun findByFourcc(fourcc: Int): ParameterSpec? = byFourcc[fourcc]
}
