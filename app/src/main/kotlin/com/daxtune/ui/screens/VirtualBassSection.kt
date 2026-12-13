package com.daxtune.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.model.DaxProfile
import com.daxtune.core.model.DaxScale
import com.daxtune.core.model.DaxTuning
import com.daxtune.core.model.ProfileEndpoint
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.charts.EqualizerCardHeader
import com.daxtune.ui.charts.VirtualBassCompressorCanvas
import com.daxtune.ui.charts.VirtualBassHarmonicsCanvas
import com.daxtune.ui.charts.VirtualBassSpectrumCanvas
import com.daxtune.ui.components.DaxFineValuesSection
import com.daxtune.ui.components.DaxSectionCard
import com.daxtune.ui.components.DaxSliderRow
import com.daxtune.ui.components.ExpressiveConnectedToggleGroup
import com.daxtune.ui.components.rememberDaxHaptics
import com.daxtune.ui.theme.DaxShapeTokens
import com.daxtune.ui.theme.DaxTextStyles
import java.util.Locale

private const val VB_TAG_MODE = "virtual-bass-mode"
private const val VB_TAG_OVERALL = "virtual-bass-overall-gain"
private const val VB_TAG_SLOPE = "virtual-bass-slope-gain"
private const val VB_TAG_ROLLOFF = "virtual-bass-rolloff-gain"
private const val VB_TAG_BLEND = "virtual-bass-blend-linear-gain"
private const val VB_TAG_ENDPOINT = "virtual-bass-process-enable"
private const val VB_TAG_SRC = "virtual-bass-src-freqs"
private const val VB_TAG_MIX = "virtual-bass-mix-freqs"
private const val VB_TAG_MIX_FREQ = "virtual-bass-mix-frequency"
private const val VB_TAG_SUB = "virtual-bass-subgains"
private const val VB_TAG_HARM = "virtual-bass-harmgains"
private const val VB_TAG_HYB = "virtual-bass-hybgains"
private const val VB_TAG_COMP = "virtual-bass-compressor-tuning"

private val VB_SRC_KEYS = listOf("frequency_low", "frequency_high")
private val VB_SRC_FALLBACKS = listOf(40, 151)
private val VB_MIX_KEYS = listOf("frequency_low", "frequency_high")
private val VB_MIX_FALLBACKS = listOf(40, 498)
private val VB_SUB_KEYS = listOf("harmonic_2", "harmonic_3", "harmonic_4")
private val VB_SUB_FALLBACKS = listOf(-6, -30, -192)
private val VB_SLOPE_VALUES = listOf(-3, -2, -1, 0)

private enum class VbView { SPECTRUM, HARMONICS, COMPRESSOR }

private enum class VbBank { SUB, HARM, HYB }

private fun vbRatioText(raw: Int): String = String.format(Locale.US, "%.1f:1", raw / 16f)

private fun vbOrderedAttrs(keys: List<String>, values: List<Int>): Map<String, Int> {
    val map = linkedMapOf<String, Int>()
    keys.zip(values).forEach { (key, value) -> map[key] = value }
    return map
}

// VB bipolar flags are passed explicitly at the DaxSliderRow callsites
// (minRaw < 0 && maxRaw > 0) to avoid deriving them inside the common component.

@Composable
fun VirtualBassSection(
    controller: DaxTuneController,
    selectedProfile: DaxProfile?,
    ep: ProfileEndpoint?,
    selectedTuning: DaxTuning,
    baseTuning: DaxTuning?
) {
    var vbLocked by rememberSaveable { mutableStateOf(false) }
    var selectedViewIndex by rememberSaveable { mutableStateOf(0) }
    var fineExpanded by rememberSaveable { mutableStateOf(false) }
    var selectedBankIndex by rememberSaveable { mutableStateOf(0) }
    val haptics = rememberDaxHaptics()

    val vbEnabled = ep?.getBool(VB_TAG_ENDPOINT) ?: false
    val modeRaw = selectedTuning.getInt(VB_TAG_MODE).coerceIn(0, 3)
    val overallRaw = selectedTuning.getInt(VB_TAG_OVERALL)
    val slopeRaw = selectedTuning.getInt(VB_TAG_SLOPE)
    val rolloffRaw = selectedTuning.getInt(VB_TAG_ROLLOFF)
    val blendRaw = selectedTuning.getInt(VB_TAG_BLEND)

    val srcLow = selectedTuning.getAttrInt(VB_TAG_SRC, "frequency_low", VB_SRC_FALLBACKS[0])
    val srcHigh = selectedTuning.getAttrInt(VB_TAG_SRC, "frequency_high", VB_SRC_FALLBACKS[1])
    val mixLow = selectedTuning.getAttrInt(VB_TAG_MIX, "frequency_low", VB_MIX_FALLBACKS[0])
    val mixHigh = selectedTuning.getAttrInt(VB_TAG_MIX, "frequency_high", VB_MIX_FALLBACKS[1])

    val mixFrequency = selectedTuning.getIntList(VB_TAG_MIX_FREQ)
    val subgains = if (selectedTuning.params.containsKey(VB_TAG_SUB)) {
        VB_SUB_KEYS.mapIndexed { index, key ->
            selectedTuning.getAttrInt(VB_TAG_SUB, key, VB_SUB_FALLBACKS[index])
        }
    } else {
        emptyList()
    }
    val harmgains = selectedTuning.getIntList(VB_TAG_HARM)
    val hybgains = selectedTuning.getIntList(VB_TAG_HYB)
    val compressor = selectedTuning.getIntList(VB_TAG_COMP)

    val baseEndpoint = if (ep != null && selectedProfile != null) {
        controller.baseDocument?.profiles?.firstOrNull { it.id == selectedProfile.id }
            ?.endpoints?.get(ep.endpointId)
    } else {
        null
    }

    fun tuningParamChanged(tag: String): Boolean {
        val base = baseTuning ?: return false
        if (!base.params.containsKey(tag)) return false
        return selectedTuning.params[tag]?.value != base.params[tag]?.value
    }

    fun tuningAttrChanged(tag: String, keys: List<String>, fallbacks: List<Int>): Boolean {
        val base = baseTuning ?: return false
        if (!base.params.containsKey(tag)) return false
        return keys.indices.any { index ->
            selectedTuning.getAttrInt(tag, keys[index], fallbacks[index]) !=
                base.getAttrInt(tag, keys[index], fallbacks[index])
        }
    }

    val endpointChanged = baseEndpoint != null && ep != null &&
        ep.getBool(VB_TAG_ENDPOINT) != baseEndpoint.getBool(VB_TAG_ENDPOINT)

    val hasVbChanges = endpointChanged || (baseTuning != null && (
        tuningParamChanged(VB_TAG_MODE) ||
            tuningParamChanged(VB_TAG_OVERALL) ||
            tuningParamChanged(VB_TAG_SLOPE) ||
            tuningParamChanged(VB_TAG_ROLLOFF) ||
            tuningParamChanged(VB_TAG_BLEND) ||
            tuningParamChanged(VB_TAG_MIX_FREQ) ||
            tuningParamChanged(VB_TAG_HARM) ||
            tuningParamChanged(VB_TAG_HYB) ||
            tuningParamChanged(VB_TAG_COMP) ||
            tuningAttrChanged(VB_TAG_SRC, VB_SRC_KEYS, VB_SRC_FALLBACKS) ||
            tuningAttrChanged(VB_TAG_MIX, VB_MIX_KEYS, VB_MIX_FALLBACKS) ||
            tuningAttrChanged(VB_TAG_SUB, VB_SUB_KEYS, VB_SUB_FALLBACKS)
        ))

    fun restoreAllVbFromBaseTuning() {
        val tuningName = selectedTuning.name
        val base = baseTuning
        if (base != null) {
            // Scalar tuning params first (mode/basic) via the plain scalar setter.
            listOf(VB_TAG_MODE, VB_TAG_OVERALL, VB_TAG_SLOPE, VB_TAG_ROLLOFF, VB_TAG_BLEND)
                .forEach { tag ->
                    base.params[tag]?.value?.let { baseValue ->
                        if (selectedTuning.params[tag]?.value != baseValue) {
                            controller.updateTuningParam(tuningName, tag, baseValue)
                        }
                    }
                }

            // Attribute params (src/mix frequencies, subgains) restored atomically,
            // preserving the exact base attribute values and wire order.
            fun restoreAttrs(tag: String, keys: List<String>, fallbacks: List<Int>) {
                if (!base.params.containsKey(tag)) return
                val baseValues = keys.mapIndexed { index, key ->
                    base.getAttrInt(tag, key, fallbacks[index])
                }
                val currentValues = keys.mapIndexed { index, key ->
                    selectedTuning.getAttrInt(tag, key, fallbacks[index])
                }
                if (currentValues != baseValues) {
                    controller.updateTuningAttrParam(
                        tuningName,
                        tag,
                        vbOrderedAttrs(keys, baseValues),
                        baseValues.toIntArray()
                    )
                }
            }
            restoreAttrs(VB_TAG_SRC, VB_SRC_KEYS, VB_SRC_FALLBACKS)
            restoreAttrs(VB_TAG_MIX, VB_MIX_KEYS, VB_MIX_FALLBACKS)
            restoreAttrs(VB_TAG_SUB, VB_SUB_KEYS, VB_SUB_FALLBACKS)

            // Int-array params restored only when the base array has the expected size.
            fun restoreArray(tag: String, expectedSize: Int) {
                val baseValues = base.getIntList(tag)
                if (baseValues.size != expectedSize) return
                if (selectedTuning.getIntList(tag) != baseValues) {
                    controller.updateTuningIntArrayParam(tuningName, tag, baseValues)
                }
            }
            restoreArray(VB_TAG_MIX_FREQ, 2)
            restoreArray(VB_TAG_HARM, 4)
            restoreArray(VB_TAG_HYB, 6)
            restoreArray(VB_TAG_COMP, 7)
        }

        // Endpoint master switch is restored LAST, after every tuning param.
        if (selectedProfile != null && ep != null) {
            val baseEp = controller.baseDocument?.profiles
                ?.firstOrNull { it.id == selectedProfile.id }
                ?.endpoints?.get(ep.endpointId) ?: return
            if (ep.getBool(VB_TAG_ENDPOINT) != baseEp.getBool(VB_TAG_ENDPOINT)) {
                controller.updateProfileEndpointParam(
                    selectedProfile.id,
                    ep.endpointId,
                    VB_TAG_ENDPOINT,
                    baseEp.getBool(VB_TAG_ENDPOINT).toString()
                )
            }
        }
    }

    fun writeSrc(low: Int, high: Int) {
        if (vbLocked) return
        val newLow = low.coerceIn(30, 90)
        val newHigh = high.coerceIn(90, 270).coerceAtLeast(newLow)
        controller.updateTuningAttrParam(
            selectedTuning.name,
            VB_TAG_SRC,
            vbOrderedAttrs(VB_SRC_KEYS, listOf(newLow, newHigh)),
            intArrayOf(newLow, newHigh)
        )
    }

    fun writeMix(low: Int, high: Int) {
        if (vbLocked) return
        val newLow = low.coerceIn(0, 375)
        val newHigh = high.coerceIn(281, 938).coerceAtLeast(newLow)
        controller.updateTuningAttrParam(
            selectedTuning.name,
            VB_TAG_MIX,
            vbOrderedAttrs(VB_MIX_KEYS, listOf(newLow, newHigh)),
            intArrayOf(newLow, newHigh)
        )
    }

    fun writeSubgains(values: List<Int>) {
        if (vbLocked || values.size != 3) return
        controller.updateTuningAttrParam(
            selectedTuning.name,
            VB_TAG_SUB,
            vbOrderedAttrs(VB_SUB_KEYS, values),
            values.toIntArray()
        )
    }

    fun writeArray(tag: String, values: List<Int>) {
        if (vbLocked) return
        controller.updateTuningIntArrayParam(selectedTuning.name, tag, values)
    }

    val presentViews = buildList {
        add(VbView.SPECTRUM)
        add(VbView.HARMONICS)
        if (compressor.size == 7) {
            add(VbView.COMPRESSOR)
        }
    }
    val effectiveViewIndex = selectedViewIndex.coerceIn(0, presentViews.lastIndex)
    val effectiveView = presentViews[effectiveViewIndex]

    val viewLabels = presentViews.map { view ->
        when (view) {
            VbView.SPECTRUM -> stringResource(R.string.vb_view_spectrum)
            VbView.HARMONICS -> stringResource(R.string.vb_view_harmonics)
            VbView.COMPRESSOR -> stringResource(R.string.vb_view_compressor)
        }
    }

    val bankOptions = buildList {
        if (subgains.size == 3) {
            add(VbBank.SUB to stringResource(R.string.vb_bank_sub))
        }
        if (harmgains.size == 4) {
            add(VbBank.HARM to stringResource(R.string.vb_bank_harm))
        }
        if (hybgains.size == 6) {
            add(VbBank.HYB to stringResource(R.string.vb_bank_hybrid))
        }
    }
    val effectiveBankIndex = if (bankOptions.isEmpty()) {
        0
    } else {
        selectedBankIndex.coerceIn(0, bankOptions.lastIndex)
    }
    val effectiveBank = bankOptions.getOrNull(effectiveBankIndex)?.first

    DaxSectionCard(shape = DaxShapeTokens.card) {
        EqualizerCardHeader(
            title = stringResource(R.string.vb_title),
            checked = ep?.getBool(VB_TAG_ENDPOINT),
            onCheckedChange = if (ep != null && selectedProfile != null) {
                { next ->
                    controller.updateProfileEndpointParam(
                        selectedProfile.id,
                        ep.endpointId,
                        VB_TAG_ENDPOINT,
                        next.toString()
                    )
                }
            } else {
                null
            },
            canReset = hasVbChanges && !vbLocked,
            onReset = { restoreAllVbFromBaseTuning() },
            isLocked = vbLocked,
            onLockToggle = { vbLocked = it }
        )

        Spacer(Modifier.height(10.dp))

        ExpressiveConnectedToggleGroup(
            options = listOf(
                stringResource(R.string.vb_mode_off),
                stringResource(R.string.vb_mode_delay),
                stringResource(R.string.vb_mode_harmonic),
                stringResource(R.string.vb_mode_hybrid)
            ),
            selectedIndex = modeRaw,
            onSelected = { index ->
                if (!vbLocked) {
                    controller.updateTuningParam(selectedTuning.name, VB_TAG_MODE, index.toString())
                }
            },
            height = 36.dp,
            enabled = !vbLocked
        )

        Spacer(Modifier.height(8.dp))

        ExpressiveConnectedToggleGroup(
            options = viewLabels,
            selectedIndex = effectiveViewIndex,
            onSelected = { index -> selectedViewIndex = index },
            height = 34.dp
        )

        Spacer(Modifier.height(10.dp))

        Column(modifier = Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())) {
        when (effectiveView) {
            VbView.SPECTRUM -> {
                VirtualBassSpectrumCanvas(
                    srcLow = srcLow,
                    srcHigh = srcHigh,
                    mixLow = mixLow,
                    mixHigh = mixHigh,
                    overallGainRaw = overallRaw,
                    slopeGain = slopeRaw,
                    rolloffGainRaw = rolloffRaw,
                    enabled = vbEnabled && modeRaw != 0,
                    isLocked = vbLocked,
                    onSourceChanged = { low, high -> writeSrc(low, high) },
                    onMixChanged = { low, high -> writeMix(low, high) }
                )

                Spacer(Modifier.height(8.dp))

                val slopeIndex = VB_SLOPE_VALUES.indexOf(slopeRaw)
                    .let { if (it >= 0) it else slopeRaw.coerceIn(-3, 0) + 3 }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.vb_slope_gain),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "${VB_SLOPE_VALUES[slopeIndex]} ${stringResource(R.string.vb_db_per_octave)}",
                        style = DaxTextStyles.numericLabelMedium
                    )
                }
                ExpressiveConnectedToggleGroup(
                    options = listOf("-3", "-2", "-1", "0"),
                    selectedIndex = slopeIndex,
                    onSelected = { index ->
                        if (!vbLocked) {
                            controller.updateTuningParam(
                                selectedTuning.name,
                                VB_TAG_SLOPE,
                                VB_SLOPE_VALUES[index].toString()
                            )
                        }
                    },
                    height = 32.dp,
                    enabled = !vbLocked
                )

                Spacer(Modifier.height(8.dp))

                DaxSliderRow(
                    label = stringResource(R.string.vb_overall_gain),
                    valueText = stringResource(
                        R.string.bass_enhancer_db_value,
                        formatSignedDbText(DaxScale.rawToDb(overallRaw))
                    ),
                    value = overallRaw,
                    minRaw = -480,
                    maxRaw = 0,
                    enabled = !vbLocked,
                    bipolar = false,
                    onChanged = { value ->
                        if (!vbLocked) {
                            controller.updateTuningParam(selectedTuning.name, VB_TAG_OVERALL, value.toString())
                        }
                    }
                )
                DaxSliderRow(
                    label = stringResource(R.string.vb_rolloff_gain),
                    valueText = stringResource(
                        R.string.bass_enhancer_db_value,
                        formatSignedDbText(DaxScale.rawToDb(rolloffRaw))
                    ),
                    value = rolloffRaw,
                    minRaw = -480,
                    maxRaw = 0,
                    enabled = !vbLocked,
                    bipolar = false,
                    onChanged = { value ->
                        if (!vbLocked) {
                            controller.updateTuningParam(selectedTuning.name, VB_TAG_ROLLOFF, value.toString())
                        }
                    }
                )
                DaxSliderRow(
                    label = stringResource(R.string.vb_blend_gain),
                    valueText = blendRaw.toString(),
                    value = blendRaw,
                    minRaw = -32,
                    maxRaw = 32,
                    enabled = !vbLocked,
                    bipolar = true,
                    onChanged = { value ->
                        if (!vbLocked) {
                            controller.updateTuningParam(selectedTuning.name, VB_TAG_BLEND, value.toString())
                        }
                    }
                )

                Spacer(Modifier.height(8.dp))

                HorizontalDivider()

                Spacer(Modifier.height(4.dp))

                DaxFineValuesSection(
                    title = stringResource(R.string.vb_precise_frequencies),
                    showLabel = stringResource(R.string.vb_show),
                    hideLabel = stringResource(R.string.vb_hide),
                    expanded = fineExpanded,
                    onToggle = { fineExpanded = !fineExpanded }
                ) {
                    DaxSliderRow(
                        label = stringResource(R.string.vb_src_low),
                        valueText = stringResource(R.string.bass_enhancer_frequency_value, srcLow),
                        value = srcLow,
                        minRaw = 30,
                        maxRaw = 90,
                        enabled = !vbLocked,
                        bipolar = false,
                        onChanged = { value -> writeSrc(value, srcHigh) }
                    )
                    DaxSliderRow(
                        label = stringResource(R.string.vb_src_high),
                        valueText = stringResource(R.string.bass_enhancer_frequency_value, srcHigh),
                        value = srcHigh,
                        minRaw = 90,
                        maxRaw = 270,
                        enabled = !vbLocked,
                        bipolar = false,
                        onChanged = { value -> writeSrc(srcLow, value) }
                    )
                    DaxSliderRow(
                        label = stringResource(R.string.vb_mix_low),
                        valueText = stringResource(R.string.bass_enhancer_frequency_value, mixLow),
                        value = mixLow,
                        minRaw = 0,
                        maxRaw = 375,
                        enabled = !vbLocked,
                        bipolar = false,
                        onChanged = { value -> writeMix(value, mixHigh) }
                    )
                    DaxSliderRow(
                        label = stringResource(R.string.vb_mix_high),
                        valueText = stringResource(R.string.bass_enhancer_frequency_value, mixHigh),
                        value = mixHigh,
                        minRaw = 281,
                        maxRaw = 938,
                        enabled = !vbLocked,
                        bipolar = false,
                        onChanged = { value -> writeMix(mixLow, value) }
                    )
                    if (mixFrequency.size == 2) {
                        DaxSliderRow(
                            label = stringResource(R.string.vb_mix_frequency_low),
                            valueText = stringResource(
                                R.string.bass_enhancer_frequency_value,
                                mixFrequency[0]
                            ),
                            value = mixFrequency[0],
                            minRaw = 0,
                            maxRaw = 1500,
                            enabled = !vbLocked,
                            bipolar = false,
                            onChanged = { value ->
                                writeArray(
                                    VB_TAG_MIX_FREQ,
                                    listOf(value.coerceAtMost(mixFrequency[1]), mixFrequency[1])
                                )
                            }
                        )
                        DaxSliderRow(
                            label = stringResource(R.string.vb_mix_frequency_high),
                            valueText = stringResource(
                                R.string.bass_enhancer_frequency_value,
                                mixFrequency[1]
                            ),
                            value = mixFrequency[1],
                            minRaw = 0,
                            maxRaw = 1500,
                            enabled = !vbLocked,
                            bipolar = false,
                            onChanged = { value ->
                                writeArray(
                                    VB_TAG_MIX_FREQ,
                                    listOf(mixFrequency[0], value.coerceAtLeast(mixFrequency[0]))
                                )
                            }
                        )
                    }
                }
            }

            VbView.HARMONICS -> {
                if (bankOptions.isEmpty()) {
                    Text(
                        text = stringResource(R.string.vb_no_harmonics),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        bankOptions.forEachIndexed { index, option ->
                            FilterChip(
                                selected = index == effectiveBankIndex,
                                onClick = {
                                    haptics.click()
                                    selectedBankIndex = index
                                },
                                label = { Text(option.second) },
                                shape = CircleShape,
                                modifier = Modifier.height(32.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    when (effectiveBank) {
                        VbBank.SUB -> VirtualBassHarmonicsCanvas(
                            labels = listOf("H2", "H3", "H4"),
                            gainsRaw = subgains,
                            minRaw = -480,
                            maxRaw = 96,
                            enabled = vbEnabled && modeRaw != 0,
                            isLocked = vbLocked,
                            onGainChanged = { index, newRaw ->
                                if (index in subgains.indices) {
                                    writeSubgains(
                                        subgains.mapIndexed { i, value -> if (i == index) newRaw else value }
                                    )
                                }
                            }
                        )

                        VbBank.HARM -> VirtualBassHarmonicsCanvas(
                            labels = listOf("H1", "H2", "H3", "H4"),
                            gainsRaw = harmgains,
                            minRaw = -480,
                            maxRaw = 480,
                            enabled = vbEnabled && modeRaw != 0,
                            isLocked = vbLocked,
                            onGainChanged = { index, newRaw ->
                                if (index in harmgains.indices) {
                                    writeArray(
                                        VB_TAG_HARM,
                                        harmgains.mapIndexed { i, value -> if (i == index) newRaw else value }
                                    )
                                }
                            }
                        )

                        VbBank.HYB -> VirtualBassHarmonicsCanvas(
                            labels = listOf("H1", "H2", "H3", "H4", "H5", "H6"),
                            gainsRaw = hybgains,
                            minRaw = -480,
                            maxRaw = 480,
                            enabled = vbEnabled && modeRaw != 0,
                            isLocked = vbLocked,
                            onGainChanged = { index, newRaw ->
                                if (index in hybgains.indices) {
                                    writeArray(
                                        VB_TAG_HYB,
                                        hybgains.mapIndexed { i, value -> if (i == index) newRaw else value }
                                    )
                                }
                            }
                        )

                        null -> Unit
                    }
                }
            }

            VbView.COMPRESSOR -> {
                if (compressor.size == 7) {
                    val compChecked = compressor[0] == 1
                    VirtualBassCompressorCanvas(
                        compressor = compressor,
                        enabled = vbEnabled && modeRaw != 0 && compChecked,
                        isLocked = vbLocked,
                        onNodeChanged = { thresholdRaw, makeupRaw ->
                            if (!vbLocked) {
                                writeArray(
                                    VB_TAG_COMP,
                                    compressor.mapIndexed { index, value ->
                                        when (index) {
                                            1 -> makeupRaw.coerceIn(-384, 384)
                                            2 -> thresholdRaw.coerceIn(-1600, 0)
                                            else -> value
                                        }
                                    }
                                )
                            }
                        }
                    )

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .toggleable(
                                value = compChecked,
                                enabled = !vbLocked,
                                role = Role.Switch
                            ) { next ->
                                if (!vbLocked) {
                                    haptics.toggle(next)
                                    writeArray(
                                        VB_TAG_COMP,
                                        compressor.mapIndexed { index, value ->
                                            if (index == 0) {
                                                if (next) 1 else 0
                                            } else {
                                                value
                                            }
                                        }
                                    )
                                }
                            }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.vb_compressor_enable),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Switch(
                            checked = compChecked,
                            onCheckedChange = null,
                            enabled = !vbLocked
                        )
                    }

                    Spacer(Modifier.height(4.dp))

                    fun writeCompIndex(index: Int, value: Int) {
                        if (vbLocked || index !in compressor.indices) return
                        writeArray(
                            VB_TAG_COMP,
                            compressor.mapIndexed { i, current -> if (i == index) value else current }
                        )
                    }

                    DaxSliderRow(
                        label = stringResource(R.string.vb_makeup_gain),
                        valueText = stringResource(
                            R.string.bass_enhancer_db_value,
                            formatSignedDbText(DaxScale.rawToDb(compressor.getOrElse(1) { 0 }))
                        ),
                        value = compressor.getOrElse(1) { 0 },
                        minRaw = -384,
                        maxRaw = 384,
                        enabled = !vbLocked,
                        bipolar = true,
                        onChanged = { value -> writeCompIndex(1, value) }
                    )
                    DaxSliderRow(
                        label = stringResource(R.string.vb_threshold),
                        // Latin dB/dBFS in both locales (resource-owner normalized); swap
                        // the dB unit for dBFS directly instead of slicing a HUD string.
                        valueText = DaxScale.formatDb(compressor.getOrElse(2) { 0 })
                            .replace(" dB", " dBFS"),
                        value = compressor.getOrElse(2) { 0 },
                        minRaw = -1600,
                        maxRaw = 0,
                        enabled = !vbLocked,
                        bipolar = false,
                        onChanged = { value -> writeCompIndex(2, value) }
                    )
                    DaxSliderRow(
                        label = stringResource(R.string.vb_ratio),
                        valueText = vbRatioText(compressor.getOrElse(3) { 16 }),
                        value = compressor.getOrElse(3) { 16 },
                        minRaw = 16,
                        maxRaw = 128,
                        enabled = !vbLocked,
                        bipolar = false,
                        onChanged = { value -> writeCompIndex(3, value) }
                    )
                    DaxSliderRow(
                        label = stringResource(R.string.vb_knee),
                        valueText = stringResource(
                            R.string.bass_enhancer_db_value,
                            formatSignedDbText(DaxScale.rawToDb(compressor.getOrElse(4) { 0 }))
                        ),
                        value = compressor.getOrElse(4) { 0 },
                        minRaw = 0,
                        maxRaw = 192,
                        enabled = !vbLocked,
                        bipolar = false,
                        onChanged = { value -> writeCompIndex(4, value) }
                    )
                    DaxSliderRow(
                        label = stringResource(R.string.vb_attack),
                        valueText = stringResource(
                            R.string.mbdrc_ms_value,
                            compressor.getOrElse(5) { 1 }
                        ),
                        value = compressor.getOrElse(5) { 1 },
                        minRaw = 1,
                        maxRaw = 1000,
                        enabled = !vbLocked,
                        bipolar = false,
                        onChanged = { value -> writeCompIndex(5, value) }
                    )
                    DaxSliderRow(
                        label = stringResource(R.string.vb_release),
                        valueText = stringResource(
                            R.string.mbdrc_ms_value,
                            compressor.getOrElse(6) { 1 }
                        ),
                        value = compressor.getOrElse(6) { 1 },
                        minRaw = 1,
                        maxRaw = 1000,
                        enabled = !vbLocked,
                        bipolar = false,
                        onChanged = { value -> writeCompIndex(6, value) }
                    )
                }
            }
        }
        }
    }
}
