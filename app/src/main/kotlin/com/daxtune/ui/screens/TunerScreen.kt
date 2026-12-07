package com.daxtune.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.model.DaxScale
import com.daxtune.core.model.ParamUnit
import com.daxtune.core.model.ParameterRegistry
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.charts.CurvePoint
import com.daxtune.ui.charts.DspCurveCanvas
import com.daxtune.ui.components.ExpressiveLoadingIndicator
import kotlin.math.roundToInt

private enum class TunerSection { EQ, OPTIMIZER, BASS, DYNAMICS, REGULATOR, PROPS }

@Composable
fun TunerScreen(controller: DaxTuneController) {
    val workDoc = controller.workingDocument
    val baseDoc = controller.baseDocument
    if (workDoc == null || baseDoc == null) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ExpressiveLoadingIndicator(size = 56.dp)
            Text(stringResource(R.string.status_probing))
        }
        return
    }

    var section by remember { mutableStateOf(TunerSection.EQ) }
    var linkOptimizerChannels by remember { mutableStateOf(false) }
    var editRightChannel by remember { mutableStateOf(false) }
    var selectedMbdrcBand by remember { mutableIntStateOf(0) }

    val selectedProfile = workDoc.profiles.firstOrNull { it.id == controller.selectedProfileId }
        ?: workDoc.profiles.firstOrNull()
    val selectedTuning = workDoc.tunings.firstOrNull { it.name == controller.selectedTuningName }
        ?: workDoc.tunings.firstOrNull()
    val baseTuning = baseDoc.tunings.firstOrNull { it.name == selectedTuning?.name }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // DSP Category Tabs (always at top for fast switching)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(selected = section == TunerSection.EQ, onClick = { section = TunerSection.EQ }, shape = RoundedCornerShape(50), label = { Text(stringResource(R.string.cat_eq)) })
            FilterChip(selected = section == TunerSection.OPTIMIZER, onClick = { section = TunerSection.OPTIMIZER }, shape = RoundedCornerShape(50), label = { Text(stringResource(R.string.cat_optimizer)) })
            FilterChip(selected = section == TunerSection.BASS, onClick = { section = TunerSection.BASS }, shape = RoundedCornerShape(50), label = { Text(stringResource(R.string.cat_bass)) })
            FilterChip(selected = section == TunerSection.DYNAMICS, onClick = { section = TunerSection.DYNAMICS }, shape = RoundedCornerShape(50), label = { Text(stringResource(R.string.cat_dynamics)) })
            if (controller.expertModeUnlocked) {
                FilterChip(selected = section == TunerSection.REGULATOR, onClick = { section = TunerSection.REGULATOR }, shape = RoundedCornerShape(50), label = { Text(stringResource(R.string.cat_regulator)) })
            }
            FilterChip(selected = section == TunerSection.PROPS, onClick = { section = TunerSection.PROPS }, shape = RoundedCornerShape(50), label = { Text(stringResource(R.string.cat_props)) })
        }

        if (section != TunerSection.PROPS) {
            // Live Preview Bar
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.live_preview_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = controller.lastLiveStatus ?: stringResource(R.string.live_preview_ready),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = controller.livePreviewEnabled,
                        onCheckedChange = { controller.livePreviewEnabled = it }
                    )
                }
            }

            // Endpoint selector
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("speaker" to R.string.endpoint_speaker, "headphone" to R.string.endpoint_headphone).forEach { (ep, lblRes) ->
                    FilterChip(
                        selected = controller.selectedEndpoint == ep,
                        onClick = { controller.selectEndpointAndTuning(ep) },
                        shape = RoundedCornerShape(50),
                        label = { Text(stringResource(lblRes)) }
                    )
                }
            }

            // Profile selector
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                workDoc.profiles.filter { it.group == "default" }.forEach { profile ->
                    FilterChip(
                        selected = profile.id == controller.selectedProfileId,
                        onClick = { controller.selectedProfileId = profile.id },
                        shape = RoundedCornerShape(50),
                        label = { Text(profile.name) }
                    )
                }
            }

            // Tuning selector for current endpoint
            val matchingTunings = workDoc.tunings.filter { it.endpointType == controller.selectedEndpoint }
            if (matchingTunings.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    matchingTunings.forEach { t ->
                        FilterChip(
                            selected = t.name == controller.selectedTuningName,
                            onClick = { controller.selectedTuningName = t.name },
                            shape = RoundedCornerShape(50),
                            label = { Text(t.name) }
                        )
                    }
                }
            }
        }

        when (section) {
            TunerSection.EQ -> {
                val geq = workDoc.geqPresets.firstOrNull { it.id == controller.selectedProfileId }
                val baseGeq = baseDoc.geqPresets.firstOrNull { it.id == controller.selectedProfileId }
                val ep = selectedProfile?.endpoints?.get(controller.selectedEndpoint)
                val spec = ParameterRegistry.findByTag("graphic-equalizer-bands")
                val minR = if (controller.expertModeUnlocked) (spec?.hardMin ?: -384) else (spec?.standardMin ?: -192)
                val maxR = if (controller.expertModeUnlocked) (spec?.hardMax ?: 384) else (spec?.standardMax ?: 192)

                ExpressiveTunerCard {
                    if (ep != null) {
                        BoolParamRow(
                            label = "Graphic Equalizer",
                            checked = ep.getBool("graphic-equalizer-enable"),
                            onChecked = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "graphic-equalizer-enable", it.toString()) }
                        )
                        BoolParamRow(
                            label = "Intelligent EQ (IEQ)",
                            checked = ep.getBool("ieq-enable"),
                            onChecked = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "ieq-enable", it.toString()) }
                        )
                        SliderParamRow(
                            label = "IEQ Amount",
                            rawValue = ep.getInt("ieq-amount"),
                            minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "ieq-amount", it.toString()) }
                        )
                        if (workDoc.ieqPresets.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.tuner_ieq_preset),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                workDoc.ieqPresets.forEach { ieqP ->
                                    FilterChip(
                                        selected = ep.selectedIeqPresetId == ieqP.id,
                                        onClick = { controller.updateProfileEndpointIeqPreset(selectedProfile.id, ep.endpointId, ieqP.id) },
                                        shape = RoundedCornerShape(50),
                                        label = { Text(ieqP.name.ifBlank { "#${ieqP.id}" }) }
                                    )
                                }
                            }
                        }
                    }
                    if (geq != null) {
                        HorizontalDivider()
                        DspCurveCanvas(
                            title = "GEQ (${selectedProfile?.name ?: ""})",
                            workingPoints = geq.bands.map { CurvePoint(it.frequencyHz, it.gainRaw) },
                            basePoints = baseGeq?.bands?.map { CurvePoint(it.frequencyHz, it.gainRaw) }.orEmpty(),
                            minRaw = minR,
                            maxRaw = maxR,
                            onPointChanged = { idx, newRaw -> controller.updateGeqBand(geq.id, idx, newRaw) },
                            onResetAll = { controller.resetGeqPreset(geq.id) }
                        )
                    }
                }

                // Collapsible IEQ 20-Band Curve Editor
                val activeIeqId = ep?.selectedIeqPresetId ?: workDoc.ieqPresets.firstOrNull()?.id
                val activeIeq = workDoc.ieqPresets.firstOrNull { it.id == activeIeqId }
                val baseIeq = baseDoc.ieqPresets.firstOrNull { it.id == activeIeqId }
                if (activeIeq != null) {
                    CollapsibleTunerCard(title = "${stringResource(R.string.tuner_ieq_curve)} (${activeIeq.name})") {
                        val ieqSpec = ParameterRegistry.findByTag("ieq-bands")!!
                        DspCurveCanvas(
                            title = "IEQ ${activeIeq.name}",
                            workingPoints = activeIeq.bands.map { CurvePoint(it.frequencyHz, it.gainRaw) },
                            basePoints = baseIeq?.bands?.map { CurvePoint(it.frequencyHz, it.gainRaw) }.orEmpty(),
                            minRaw = if (controller.expertModeUnlocked) ieqSpec.hardMin else ieqSpec.standardMin,
                            maxRaw = if (controller.expertModeUnlocked) ieqSpec.hardMax else ieqSpec.standardMax,
                            accentColor = MaterialTheme.colorScheme.secondary,
                            onPointChanged = { idx, newRaw -> controller.updateIeqBand(activeIeq.id, idx, newRaw) },
                            onResetAll = { controller.resetIeqPreset(activeIeq.id) }
                        )
                    }
                }

                // Complex Equalizer (Expert only)
                if (controller.expertModeUnlocked && selectedTuning != null && selectedTuning.params.containsKey("complex-equalizer-enable")) {
                    ExpressiveTunerCard {
                        BoolParamRow(
                            label = "Complex Equalizer (FIR)",
                            checked = selectedTuning.getBool("complex-equalizer-enable"),
                            onChecked = { controller.updateTuningParam(selectedTuning.name, "complex-equalizer-enable", it.toString()) }
                        )
                        val leftTaps = selectedTuning.getIntList("complex-equalizer-tuning-left").size
                        val rightTaps = selectedTuning.getIntList("complex-equalizer-tuning-right").size
                        if (leftTaps > 0 || rightTaps > 0) {
                            Text(
                                text = "Complex EQ taps: L=$leftTaps, R=$rightTaps",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            TunerSection.OPTIMIZER -> {
                if (selectedTuning != null) {
                    val spec = ParameterRegistry.findByTag("audio-optimizer-bands")
                    val minR = if (controller.expertModeUnlocked) (spec?.hardMin ?: -480) else (spec?.standardMin ?: -192)
                    val maxR = if (controller.expertModeUnlocked) (spec?.hardMax ?: 480) else (spec?.standardMax ?: 192)

                    ExpressiveTunerCard {
                        BoolParamRow(
                            label = "Audio Optimizer",
                            checked = selectedTuning.getBool("audio-optimizer-enable"),
                            onChecked = { controller.updateTuningParam(selectedTuning.name, "audio-optimizer-enable", it.toString()) }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = linkOptimizerChannels,
                                onClick = { linkOptimizerChannels = !linkOptimizerChannels },
                                shape = RoundedCornerShape(50),
                                label = { Text(stringResource(R.string.link_lr_channels)) }
                            )
                            if (!linkOptimizerChannels) {
                                FilterChip(selected = !editRightChannel, onClick = { editRightChannel = false }, shape = RoundedCornerShape(50), label = { Text("L") })
                                FilterChip(selected = editRightChannel, onClick = { editRightChannel = true }, shape = RoundedCornerShape(50), label = { Text("R") })
                            }
                        }
                        DspCurveCanvas(
                            title = "Audio Optimizer (${if (linkOptimizerChannels) "L+R" else if (editRightChannel) "R" else "L"})",
                            workingPoints = selectedTuning.optimizerBands.map {
                                CurvePoint(it.frequencyHz, if (!linkOptimizerChannels && editRightChannel) it.gainRightRaw else it.gainLeftRaw)
                            },
                            basePoints = baseTuning?.optimizerBands?.map {
                                CurvePoint(it.frequencyHz, if (!linkOptimizerChannels && editRightChannel) it.gainRightRaw else it.gainLeftRaw)
                            }.orEmpty(),
                            minRaw = minR,
                            maxRaw = maxR,
                            onPointChanged = { idx, newRaw ->
                                val cur = selectedTuning.optimizerBands.getOrNull(idx) ?: return@DspCurveCanvas
                                if (linkOptimizerChannels) {
                                    controller.updateOptimizerBand(selectedTuning.name, idx, newRaw, newRaw)
                                } else if (editRightChannel) {
                                    controller.updateOptimizerBand(selectedTuning.name, idx, cur.gainLeftRaw, newRaw)
                                } else {
                                    controller.updateOptimizerBand(selectedTuning.name, idx, newRaw, cur.gainRightRaw)
                                }
                            },
                            onResetAll = { controller.resetOptimizerBands(selectedTuning.name) }
                        )
                    }
                }
            }

            TunerSection.BASS -> {
                if (selectedTuning != null) {
                    val ep = selectedProfile?.endpoints?.get(controller.selectedEndpoint)
                    val bebSpec = ParameterRegistry.findByTag("bass-enhancer-boost")!!

                    // Card 1: Bass Enhancer, Extraction & Primary Virtual Bass
                    ExpressiveTunerCard {
                        if (ep != null) {
                            BoolParamRow(
                                label = "Bass Enhancer",
                                checked = ep.getBool("bass-enhancer-enable"),
                                onChecked = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "bass-enhancer-enable", it.toString()) }
                            )
                        }
                        SliderParamRow(
                            label = "Bass Enhancer Boost",
                            rawValue = selectedTuning.getInt("bass-enhancer-boost"),
                            minRaw = 0,
                            maxRaw = if (controller.expertModeUnlocked) bebSpec.hardMax else bebSpec.standardMax,
                            unit = ParamUnit.SIXTEENTH_DB,
                            onChanged = { controller.updateTuningParam(selectedTuning.name, "bass-enhancer-boost", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Bass Enhancer Cutoff",
                            rawValue = selectedTuning.getInt("bass-enhancer-cutoff-frequency", 105),
                            minRaw = 20, maxRaw = 500, unit = ParamUnit.HERTZ,
                            onChanged = { controller.updateTuningParam(selectedTuning.name, "bass-enhancer-cutoff-frequency", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Bass Enhancer Width",
                            rawValue = selectedTuning.getInt("bass-enhancer-width", 2),
                            minRaw = 2, maxRaw = 64, unit = ParamUnit.SIXTEENTH_OCTAVE,
                            onChanged = { controller.updateTuningParam(selectedTuning.name, "bass-enhancer-width", it.toString()) }
                        )
                        HorizontalDivider()
                        BoolParamRow(
                            label = "Bass Extraction",
                            checked = selectedTuning.getBool("bass-extraction-enable"),
                            onChecked = { controller.updateTuningParam(selectedTuning.name, "bass-extraction-enable", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Bass Extraction Cutoff",
                            rawValue = selectedTuning.getInt("bass-extraction-cutoff-frequency", 200),
                            minRaw = 45, maxRaw = 500, unit = ParamUnit.HERTZ,
                            onChanged = { controller.updateTuningParam(selectedTuning.name, "bass-extraction-cutoff-frequency", it.toString()) }
                        )
                        HorizontalDivider()
                        if (ep != null) {
                            BoolParamRow(
                                label = "Virtual Bass Process",
                                checked = ep.getBool("virtual-bass-process-enable"),
                                onChecked = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "virtual-bass-process-enable", it.toString()) }
                            )
                        }
                        SliderParamRow(
                            label = "Virtual Bass Mode (0–3)",
                            rawValue = selectedTuning.getInt("virtual-bass-mode"),
                            minRaw = 0, maxRaw = 3, unit = ParamUnit.ENUM_INDEX,
                            onChanged = { controller.updateTuningParam(selectedTuning.name, "virtual-bass-mode", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Virtual Bass Overall Gain",
                            rawValue = selectedTuning.getInt("virtual-bass-overall-gain"),
                            minRaw = -480, maxRaw = 0, unit = ParamUnit.SIXTEENTH_DB,
                            onChanged = { controller.updateTuningParam(selectedTuning.name, "virtual-bass-overall-gain", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Virtual Bass Slope Gain",
                            rawValue = selectedTuning.getInt("virtual-bass-slope-gain"),
                            minRaw = -3, maxRaw = 0, unit = ParamUnit.DB_PER_OCTAVE,
                            onChanged = { controller.updateTuningParam(selectedTuning.name, "virtual-bass-slope-gain", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Virtual Bass Rolloff Gain",
                            rawValue = selectedTuning.getInt("virtual-bass-rolloff-gain"),
                            minRaw = -480, maxRaw = 0, unit = ParamUnit.SIXTEENTH_DB,
                            onChanged = { controller.updateTuningParam(selectedTuning.name, "virtual-bass-rolloff-gain", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Virtual Bass Blend Linear Gain",
                            rawValue = selectedTuning.getInt("virtual-bass-blend-linear-gain"),
                            minRaw = -32, maxRaw = 32, unit = ParamUnit.INTEGER,
                            onChanged = { controller.updateTuningParam(selectedTuning.name, "virtual-bass-blend-linear-gain", it.toString()) }
                        )
                    }

                    // Card 2: Bass MBDRC (8-Band Multi-Band DRC — decoded from libswdap_sp.so)
                    val mbdrcBands = selectedTuning.getBassMbdrcBands()
                    if (selectedTuning.params.containsKey("bass-mbdrc-enable") || mbdrcBands.isNotEmpty()) {
                        CollapsibleTunerCard(title = stringResource(R.string.tuner_section_mbdrc)) {
                            BoolParamRow(
                                label = "Bass MBDRC Enable",
                                checked = selectedTuning.getBool("bass-mbdrc-enable"),
                                onChecked = { controller.updateTuningParam(selectedTuning.name, "bass-mbdrc-enable", it.toString()) }
                            )
                            if (mbdrcBands.isNotEmpty()) {
                                val safeIdx = selectedMbdrcBand.coerceIn(0, mbdrcBands.lastIndex)
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    mbdrcBands.forEachIndexed { idx, band ->
                                        FilterChip(
                                            selected = safeIdx == idx,
                                            onClick = { selectedMbdrcBand = idx },
                                            shape = RoundedCornerShape(50),
                                            label = { Text("B${idx + 1}${if (band.enabled) " •" else ""}") }
                                        )
                                    }
                                }
                                val b = mbdrcBands[safeIdx]
                                BoolParamRow(
                                    label = "Band ${safeIdx + 1} Active",
                                    checked = b.enabled,
                                    onChecked = { controller.updateBassMbdrcBand(selectedTuning.name, safeIdx, b.copy(enabled = it)) }
                                )
                                SliderParamRow(
                                    label = "Knee 1 Threshold",
                                    rawValue = b.thresh1Raw,
                                    minRaw = -1600, maxRaw = 0, unit = ParamUnit.SIXTEENTH_DB,
                                    onChanged = { v ->
                                        val t2 = b.thresh2Raw.coerceAtLeast(v)
                                        val t3 = b.thresh3Raw.coerceAtLeast(t2)
                                        val t4 = b.thresh4Raw.coerceAtLeast(t3)
                                        controller.updateBassMbdrcBand(selectedTuning.name, safeIdx, b.copy(thresh1Raw = v, thresh2Raw = t2, thresh3Raw = t3, thresh4Raw = t4))
                                    }
                                )
                                SliderParamRow(
                                    label = "Knee 2 (Boost) Threshold",
                                    rawValue = b.thresh2Raw,
                                    minRaw = -1600, maxRaw = 0, unit = ParamUnit.SIXTEENTH_DB,
                                    onChanged = { v ->
                                        val c = v.coerceAtLeast(b.thresh1Raw)
                                        val t3 = b.thresh3Raw.coerceAtLeast(c)
                                        val t4 = b.thresh4Raw.coerceAtLeast(t3)
                                        controller.updateBassMbdrcBand(selectedTuning.name, safeIdx, b.copy(thresh2Raw = c, thresh3Raw = t3, thresh4Raw = t4))
                                    }
                                )
                                SliderParamRow(
                                    label = "Knee 3 (Cut) Threshold",
                                    rawValue = b.thresh3Raw,
                                    minRaw = -1600, maxRaw = 0, unit = ParamUnit.SIXTEENTH_DB,
                                    onChanged = { v ->
                                        val c = v.coerceAtLeast(b.thresh2Raw)
                                        val t4 = b.thresh4Raw.coerceAtLeast(c)
                                        controller.updateBassMbdrcBand(selectedTuning.name, safeIdx, b.copy(thresh3Raw = c, thresh4Raw = t4))
                                    }
                                )
                                SliderParamRow(
                                    label = "Knee 4 (Limiter) Threshold",
                                    rawValue = b.thresh4Raw,
                                    minRaw = -1600, maxRaw = 0, unit = ParamUnit.SIXTEENTH_DB,
                                    onChanged = { v ->
                                        val c = v.coerceAtLeast(b.thresh3Raw)
                                        controller.updateBassMbdrcBand(selectedTuning.name, safeIdx, b.copy(thresh4Raw = c))
                                    }
                                )
                                SliderParamRow(
                                    label = "Low Gain",
                                    rawValue = b.gainLowRaw,
                                    minRaw = -480, maxRaw = 480, unit = ParamUnit.SIXTEENTH_DB,
                                    onChanged = { controller.updateBassMbdrcBand(selectedTuning.name, safeIdx, b.copy(gainLowRaw = it)) }
                                )
                                SliderParamRow(
                                    label = "High Gain",
                                    rawValue = b.gainHighRaw,
                                    minRaw = -480, maxRaw = 480, unit = ParamUnit.SIXTEENTH_DB,
                                    onChanged = { controller.updateBassMbdrcBand(selectedTuning.name, safeIdx, b.copy(gainHighRaw = it)) }
                                )
                                SliderParamRow(
                                    label = "Post Gain",
                                    rawValue = b.postGainRaw,
                                    minRaw = -480, maxRaw = 480, unit = ParamUnit.SIXTEENTH_DB,
                                    onChanged = { controller.updateBassMbdrcBand(selectedTuning.name, safeIdx, b.copy(postGainRaw = it)) }
                                )
                                SliderParamRow(
                                    label = "Attack Time",
                                    rawValue = b.attackMs,
                                    minRaw = 1, maxRaw = 250, unit = ParamUnit.MILLISECONDS,
                                    onChanged = { controller.updateBassMbdrcBand(selectedTuning.name, safeIdx, b.copy(attackMs = it)) }
                                )
                                SliderParamRow(
                                    label = "Release Time",
                                    rawValue = b.releaseMs,
                                    minRaw = 1, maxRaw = 500, unit = ParamUnit.MILLISECONDS,
                                    onChanged = { controller.updateBassMbdrcBand(selectedTuning.name, safeIdx, b.copy(releaseMs = it)) }
                                )
                            }
                        }
                    }

                    // Card 3: Virtual Bass Advanced (Frequencies, Harmonics, HybGains, Compressor)
                    CollapsibleTunerCard(title = stringResource(R.string.tuner_section_vb_advanced)) {
                        val srcLow = selectedTuning.getAttrInt("virtual-bass-src-freqs", "frequency_low", 40)
                        val srcHigh = selectedTuning.getAttrInt("virtual-bass-src-freqs", "frequency_high", 151)
                        SliderParamRow(
                            label = "Src Freq Low",
                            rawValue = srcLow, minRaw = 30, maxRaw = 90, unit = ParamUnit.HERTZ,
                            onChanged = { v ->
                                controller.updateTuningAttrParam(
                                    selectedTuning.name, "virtual-bass-src-freqs",
                                    linkedMapOf("frequency_low" to v, "frequency_high" to srcHigh),
                                    intArrayOf(v, srcHigh)
                                )
                            }
                        )
                        SliderParamRow(
                            label = "Src Freq High",
                            rawValue = srcHigh, minRaw = 90, maxRaw = 270, unit = ParamUnit.HERTZ,
                            onChanged = { v ->
                                controller.updateTuningAttrParam(
                                    selectedTuning.name, "virtual-bass-src-freqs",
                                    linkedMapOf("frequency_low" to srcLow, "frequency_high" to v),
                                    intArrayOf(srcLow, v)
                                )
                            }
                        )
                        val mixLow = selectedTuning.getAttrInt("virtual-bass-mix-freqs", "frequency_low", 40)
                        val mixHigh = selectedTuning.getAttrInt("virtual-bass-mix-freqs", "frequency_high", 498)
                        SliderParamRow(
                            label = "Mix Freq Low",
                            rawValue = mixLow, minRaw = 0, maxRaw = 375, unit = ParamUnit.HERTZ,
                            onChanged = { v ->
                                controller.updateTuningAttrParam(
                                    selectedTuning.name, "virtual-bass-mix-freqs",
                                    linkedMapOf("frequency_low" to v, "frequency_high" to mixHigh),
                                    intArrayOf(v, mixHigh)
                                )
                            }
                        )
                        SliderParamRow(
                            label = "Mix Freq High",
                            rawValue = mixHigh, minRaw = 281, maxRaw = 938, unit = ParamUnit.HERTZ,
                            onChanged = { v ->
                                controller.updateTuningAttrParam(
                                    selectedTuning.name, "virtual-bass-mix-freqs",
                                    linkedMapOf("frequency_low" to mixLow, "frequency_high" to v),
                                    intArrayOf(mixLow, v)
                                )
                            }
                        )
                        val h2 = selectedTuning.getAttrInt("virtual-bass-subgains", "harmonic_2", -6)
                        val h3 = selectedTuning.getAttrInt("virtual-bass-subgains", "harmonic_3", -30)
                        val h4 = selectedTuning.getAttrInt("virtual-bass-subgains", "harmonic_4", -192)
                        HorizontalDivider()
                        SliderParamRow(
                            label = "Subgain Harmonic 2",
                            rawValue = h2, minRaw = -480, maxRaw = 96, unit = ParamUnit.SIXTEENTH_DB,
                            onChanged = { v ->
                                controller.updateTuningAttrParam(
                                    selectedTuning.name, "virtual-bass-subgains",
                                    linkedMapOf("harmonic_2" to v, "harmonic_3" to h3, "harmonic_4" to h4),
                                    intArrayOf(v, h3, h4)
                                )
                            }
                        )
                        SliderParamRow(
                            label = "Subgain Harmonic 3",
                            rawValue = h3, minRaw = -480, maxRaw = 96, unit = ParamUnit.SIXTEENTH_DB,
                            onChanged = { v ->
                                controller.updateTuningAttrParam(
                                    selectedTuning.name, "virtual-bass-subgains",
                                    linkedMapOf("harmonic_2" to h2, "harmonic_3" to v, "harmonic_4" to h4),
                                    intArrayOf(h2, v, h4)
                                )
                            }
                        )
                        SliderParamRow(
                            label = "Subgain Harmonic 4",
                            rawValue = h4, minRaw = -480, maxRaw = 96, unit = ParamUnit.SIXTEENTH_DB,
                            onChanged = { v ->
                                controller.updateTuningAttrParam(
                                    selectedTuning.name, "virtual-bass-subgains",
                                    linkedMapOf("harmonic_2" to h2, "harmonic_3" to h3, "harmonic_4" to v),
                                    intArrayOf(h2, h3, v)
                                )
                            }
                        )

                        val harmGains = selectedTuning.getIntList("virtual-bass-harmgains")
                        if (harmGains.size == 4) {
                            HorizontalDivider()
                            harmGains.forEachIndexed { idx, gVal ->
                                SliderParamRow(
                                    label = "Harmonic Gain #${idx + 1}",
                                    rawValue = gVal, minRaw = -480, maxRaw = 480, unit = ParamUnit.SIXTEENTH_DB,
                                    onChanged = { nv ->
                                        val next = harmGains.toMutableList().apply { this[idx] = nv }
                                        controller.updateTuningIntArrayParam(selectedTuning.name, "virtual-bass-harmgains", next)
                                    }
                                )
                            }
                        }

                        val hybGains = selectedTuning.getIntList("virtual-bass-hybgains")
                        if (hybGains.size == 6) {
                            HorizontalDivider()
                            hybGains.forEachIndexed { idx, gVal ->
                                SliderParamRow(
                                    label = "Hybrid Gain #${idx + 1}",
                                    rawValue = gVal, minRaw = -480, maxRaw = 480, unit = ParamUnit.SIXTEENTH_DB,
                                    onChanged = { nv ->
                                        val next = hybGains.toMutableList().apply { this[idx] = nv }
                                        controller.updateTuningIntArrayParam(selectedTuning.name, "virtual-bass-hybgains", next)
                                    }
                                )
                            }
                        }

                        val vbComp = selectedTuning.getIntList("virtual-bass-compressor-tuning")
                        if (vbComp.size == 7) {
                            HorizontalDivider()
                            val labels = listOf(
                                Triple("VB Comp Enable", 0, 1),
                                Triple("VB Comp Gain", -384, 384),
                                Triple("VB Comp Threshold", -1600, 0),
                                Triple("VB Comp Ratio", 16, 128),
                                Triple("VB Comp Knee", 0, 192),
                                Triple("VB Comp Attack (ms)", 1, 1000),
                                Triple("VB Comp Release (ms)", 1, 1000)
                            )
                            val units = listOf(
                                ParamUnit.INTEGER, ParamUnit.SIXTEENTH_DB, ParamUnit.SIXTEENTH_DB,
                                ParamUnit.INTEGER, ParamUnit.SIXTEENTH_DB, ParamUnit.MILLISECONDS, ParamUnit.MILLISECONDS
                            )
                            labels.forEachIndexed { idx, (lbl, mn, mx) ->
                                SliderParamRow(
                                    label = lbl,
                                    rawValue = vbComp[idx], minRaw = mn, maxRaw = mx, unit = units[idx],
                                    onChanged = { nv ->
                                        val next = vbComp.toMutableList().apply { this[idx] = nv }
                                        controller.updateTuningIntArrayParam(selectedTuning.name, "virtual-bass-compressor-tuning", next)
                                    }
                                )
                            }
                        }
                    }

                    // Card 4: Surround & Virtualizer (Angles, Modes, Start Band/Bin)
                    CollapsibleTunerCard(title = stringResource(R.string.tuner_section_virtualizer)) {
                        if (ep != null) {
                            BoolParamRow(
                                label = "Surround Decoder",
                                checked = ep.getBool("surround-decoder-enable"),
                                onChecked = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "surround-decoder-enable", it.toString()) }
                            )
                            SliderParamRow(
                                label = "Surround Boost",
                                rawValue = ep.getInt("surround-boost"),
                                minRaw = 0, maxRaw = 96, unit = ParamUnit.SIXTEENTH_DB,
                                onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "surround-boost", it.toString()) }
                            )
                            BoolParamRow(
                                label = "Virtualizer Enable",
                                checked = ep.getBool("virtualizer-enable"),
                                onChecked = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "virtualizer-enable", it.toString()) }
                            )
                            SliderParamRow(
                                label = "Virtualizer Start Band",
                                rawValue = ep.getInt("virtualizer-start-band"),
                                minRaw = 0, maxRaw = 18, unit = ParamUnit.INTEGER,
                                onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "virtualizer-start-band", it.toString()) }
                            )
                            SliderParamRow(
                                label = "Headphone Steerer Distance",
                                rawValue = ep.getInt("headphone-virtualizer-steerer-source-distance", 4),
                                minRaw = 4, maxRaw = 64, unit = ParamUnit.INTEGER,
                                onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "headphone-virtualizer-steerer-source-distance", it.toString()) }
                            )
                        }
                        if (selectedProfile != null) {
                            HorizontalDivider()
                            SliderParamRow(
                                label = "Diffuse Relocating to Front",
                                rawValue = selectedProfile.getInt("surround-decoder-diffuse-relocating-to-front-amount"),
                                minRaw = 0, maxRaw = 8, unit = ParamUnit.INTEGER,
                                onChanged = { controller.updateProfileParam(selectedProfile.id, "surround-decoder-diffuse-relocating-to-front-amount", it.toString()) }
                            )
                            SliderParamRow(
                                label = "Headphone Virtualizer Mode (0–2)",
                                rawValue = selectedProfile.getInt("headphone-virtualizer-mode"),
                                minRaw = 0, maxRaw = 2, unit = ParamUnit.ENUM_INDEX,
                                onChanged = { controller.updateProfileParam(selectedProfile.id, "headphone-virtualizer-mode", it.toString()) }
                            )
                            SliderParamRow(
                                label = "Headphone L/R Angle",
                                rawValue = selectedProfile.getInt("advanced-headphone-virtualizer-lr-angle", 45),
                                minRaw = 0, maxRaw = 90, unit = ParamUnit.DEGREES,
                                onChanged = { controller.updateProfileParam(selectedProfile.id, "advanced-headphone-virtualizer-lr-angle", it.toString()) }
                            )
                        }
                        HorizontalDivider()
                        SliderParamRow(
                            label = "Speaker Virtualizer Mode (0–2)",
                            rawValue = selectedTuning.getInt("speaker-virtualizer-mode"),
                            minRaw = 0, maxRaw = 2, unit = ParamUnit.ENUM_INDEX,
                            onChanged = { controller.updateTuningParam(selectedTuning.name, "speaker-virtualizer-mode", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Height Filter Mode (0–3)",
                            rawValue = selectedTuning.getInt("height-filter-mode"),
                            minRaw = 0, maxRaw = 3, unit = ParamUnit.ENUM_INDEX,
                            onChanged = { controller.updateTuningParam(selectedTuning.name, "height-filter-mode", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Speaker Virtualizer Start Bin",
                            rawValue = selectedTuning.getInt("advanced-speaker-virtualizer-start-bin", 6),
                            minRaw = 0, maxRaw = 76, unit = ParamUnit.INTEGER,
                            onChanged = { controller.updateTuningParam(selectedTuning.name, "advanced-speaker-virtualizer-start-bin", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Front Speaker Angle",
                            rawValue = selectedTuning.getInt("virtualizer-front-speaker-angle", 22),
                            minRaw = 0, maxRaw = 30, unit = ParamUnit.DEGREES,
                            onChanged = { controller.updateTuningParam(selectedTuning.name, "virtualizer-front-speaker-angle", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Height Speaker Angle",
                            rawValue = selectedTuning.getInt("virtualizer-height-speaker-angle", 10),
                            minRaw = 0, maxRaw = 30, unit = ParamUnit.DEGREES,
                            onChanged = { controller.updateTuningParam(selectedTuning.name, "virtualizer-height-speaker-angle", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Surround Speaker Angle",
                            rawValue = selectedTuning.getInt("virtualizer-surround-speaker-angle", 10),
                            minRaw = 0, maxRaw = 30, unit = ParamUnit.DEGREES,
                            onChanged = { controller.updateTuningParam(selectedTuning.name, "virtualizer-surround-speaker-angle", it.toString()) }
                        )
                    }
                }
            }

            TunerSection.DYNAMICS -> {
                val ep = selectedProfile?.endpoints?.get(controller.selectedEndpoint)
                if (ep != null && selectedTuning != null) {
                    val vmbSpec = ParameterRegistry.findByTag("volmax-boost")!!
                    val calSpec = ParameterRegistry.findByTag("calibration-boost")!!

                    // Card 1: Volume Leveler, Modeler, Boost & Peak Limiter
                    ExpressiveTunerCard {
                        BoolParamRow(
                            label = "Volume Leveler",
                            checked = ep.getBool("volume-leveler-enable"),
                            onChecked = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "volume-leveler-enable", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Leveler Amount",
                            rawValue = ep.getInt("volume-leveler-amount"),
                            minRaw = 0, maxRaw = 10, unit = ParamUnit.INTEGER,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "volume-leveler-amount", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Leveler In Target",
                            rawValue = ep.getInt("volume-leveler-in-target", -256),
                            minRaw = -640, maxRaw = 0, unit = ParamUnit.SIXTEENTH_DB,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "volume-leveler-in-target", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Leveler Out Target",
                            rawValue = ep.getInt("volume-leveler-out-target", -256),
                            minRaw = -640, maxRaw = 0, unit = ParamUnit.SIXTEENTH_DB,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "volume-leveler-out-target", it.toString()) }
                        )
                        BoolParamRow(
                            label = "Leveler Compressor",
                            checked = selectedTuning.getBool("volume-leveler-compressor-enable"),
                            onChecked = { controller.updateTuningParam(selectedTuning.name, "volume-leveler-compressor-enable", it.toString()) }
                        )
                        HorizontalDivider()
                        BoolParamRow(
                            label = "Volume Modeler",
                            checked = selectedProfile.getBool("volume-modeler-enable"),
                            onChecked = { controller.updateProfileParam(selectedProfile.id, "volume-modeler-enable", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Volume Modeler Calibration",
                            rawValue = selectedTuning.getInt("volume-modeler-calibration"),
                            minRaw = if (controller.expertModeUnlocked) -320 else -192,
                            maxRaw = if (controller.expertModeUnlocked) 320 else 192,
                            unit = ParamUnit.SIXTEENTH_DB,
                            onChanged = { controller.updateTuningParam(selectedTuning.name, "volume-modeler-calibration", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Volmax Boost",
                            rawValue = ep.getInt("volmax-boost"),
                            minRaw = 0,
                            maxRaw = if (controller.expertModeUnlocked) vmbSpec.hardMax else vmbSpec.standardMax,
                            unit = ParamUnit.SIXTEENTH_DB,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "volmax-boost", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Calibration Boost",
                            rawValue = ep.getInt("calibration-boost"),
                            minRaw = 0,
                            maxRaw = if (controller.expertModeUnlocked) calSpec.hardMax else calSpec.standardMax,
                            unit = ParamUnit.SIXTEENTH_DB,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "calibration-boost", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Peak Limiter Ceiling",
                            rawValue = ep.getInt("peak-value", 256),
                            minRaw = 1, maxRaw = 256, unit = ParamUnit.INTEGER,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "peak-value", it.toString()) }
                        )
                    }

                    // Card 2: Dialog Enhancer & Reverb Suppression
                    ExpressiveTunerCard {
                        BoolParamRow(
                            label = "Dialog Enhancer",
                            checked = ep.getBool("dialog-enhancer-enable"),
                            onChecked = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "dialog-enhancer-enable", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Dialog Enhancer Amount",
                            rawValue = ep.getInt("dialog-enhancer-amount"),
                            minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "dialog-enhancer-amount", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Dialog Enhancer Ducking",
                            rawValue = ep.getInt("dialog-enhancer-ducking"),
                            minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "dialog-enhancer-ducking", it.toString()) }
                        )
                        HorizontalDivider()
                        BoolParamRow(
                            label = "Reverb Suppression",
                            checked = selectedProfile.getBool("reverb-suppression-enable"),
                            onChecked = { controller.updateProfileParam(selectedProfile.id, "reverb-suppression-enable", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Reverb Suppression Amount",
                            rawValue = selectedProfile.getInt("reverb-suppression-amount"),
                            minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
                            onChanged = { controller.updateProfileParam(selectedProfile.id, "reverb-suppression-amount", it.toString()) }
                        )
                    }

                    // Card 3: Hearing Protection (collapsible)
                    CollapsibleTunerCard(title = stringResource(R.string.tuner_section_hearing)) {
                        BoolParamRow(
                            label = "Hearing Protection Enable",
                            checked = ep.getBool("hearing-protection-enable"),
                            onChecked = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "hearing-protection-enable", it.toString()) }
                        )
                        SliderParamRow(
                            label = "RMS Attenuation Target",
                            rawValue = ep.getInt("hearing-protection-rms-attenuation-target"),
                            minRaw = -1280, maxRaw = 0, unit = ParamUnit.SIXTEENTH_DB,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "hearing-protection-rms-attenuation-target", it.toString()) }
                        )
                        SliderParamRow(
                            label = "RMS Averaging Window",
                            rawValue = ep.getInt("hearing-protection-rms-averaging-time-win-len", 1),
                            minRaw = 1, maxRaw = 30, unit = ParamUnit.INTEGER,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "hearing-protection-rms-averaging-time-win-len", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Attenuation Attack",
                            rawValue = ep.getInt("hearing-protection-attenuation-attack-time", 200),
                            minRaw = 0, maxRaw = 6000, unit = ParamUnit.MILLISECONDS,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "hearing-protection-attenuation-attack-time", it.toString()) }
                        )
                        SliderParamRow(
                            label = "Attenuation Release",
                            rawValue = ep.getInt("hearing-protection-attenuation-release-time", 10),
                            minRaw = 0, maxRaw = 6000, unit = ParamUnit.MILLISECONDS,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "hearing-protection-attenuation-release-time", it.toString()) }
                        )
                    }

                    // Card 4: Media Intelligence (all 6 MI steering toggles)
                    CollapsibleTunerCard(title = stringResource(R.string.tuner_section_mi)) {
                        BoolParamRow(
                            label = "MI IEQ Steering",
                            checked = selectedProfile.getBool("mi-ieq-steering-enable"),
                            onChecked = { controller.updateProfileParam(selectedProfile.id, "mi-ieq-steering-enable", it.toString()) }
                        )
                        BoolParamRow(
                            label = "MI DV Leveler Steering",
                            checked = selectedProfile.getBool("mi-dv-leveler-steering-enable"),
                            onChecked = { controller.updateProfileParam(selectedProfile.id, "mi-dv-leveler-steering-enable", it.toString()) }
                        )
                        BoolParamRow(
                            label = "MI Surround Compressor Steering",
                            checked = selectedProfile.getBool("mi-surround-compressor-steering-enable"),
                            onChecked = { controller.updateProfileParam(selectedProfile.id, "mi-surround-compressor-steering-enable", it.toString()) }
                        )
                        BoolParamRow(
                            label = "MI Adaptive Virtualizer Steering",
                            checked = selectedProfile.getBool("mi-adaptive-virtualizer-steering-enable"),
                            onChecked = { controller.updateProfileParam(selectedProfile.id, "mi-adaptive-virtualizer-steering-enable", it.toString()) }
                        )
                        BoolParamRow(
                            label = "MI Dialog Enhancer Steering",
                            checked = ep.getBool("mi-dialog-enhancer-steering-enable"),
                            onChecked = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "mi-dialog-enhancer-steering-enable", it.toString()) }
                        )
                        BoolParamRow(
                            label = "MI Virtualizer Binaural Steering",
                            checked = ep.getBool("mi-virtualizer-binaural-steering-enable"),
                            onChecked = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "mi-virtualizer-binaural-steering-enable", it.toString()) }
                        )
                    }
                }
            }

            TunerSection.REGULATOR -> {
                if (controller.expertModeUnlocked && selectedTuning != null) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(26.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.regulator_warning_banner),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold
                            )
                            BoolParamRow(
                                label = "Regulator Enable (Speaker Protection)",
                                checked = selectedTuning.getBool("regulator-enable"),
                                onChecked = { controller.updateTuningParam(selectedTuning.name, "regulator-enable", it.toString()) }
                            )
                            BoolParamRow(
                                label = "Speaker Distortion Protection",
                                checked = selectedTuning.getBool("regulator-speaker-dist-enable"),
                                onChecked = { controller.updateTuningParam(selectedTuning.name, "regulator-speaker-dist-enable", it.toString()) }
                            )
                            SliderParamRow(
                                label = "Regulator Overdrive",
                                rawValue = selectedTuning.getInt("regulator-overdrive"),
                                minRaw = 0, maxRaw = 192, unit = ParamUnit.SIXTEENTH_DB,
                                onChanged = { controller.updateTuningParam(selectedTuning.name, "regulator-overdrive", it.toString()) }
                            )
                            SliderParamRow(
                                label = "Distortion Slope",
                                rawValue = selectedTuning.getInt("regulator-distortion-slope", 16),
                                minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
                                onChanged = { controller.updateTuningParam(selectedTuning.name, "regulator-distortion-slope", it.toString()) }
                            )
                            SliderParamRow(
                                label = "Timbre Preservation",
                                rawValue = selectedTuning.getInt("regulator-timbre-preservation", 12),
                                minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
                                onChanged = { controller.updateTuningParam(selectedTuning.name, "regulator-timbre-preservation", it.toString()) }
                            )
                            DspCurveCanvas(
                                title = "Regulator Threshold High (dBFS)",
                                workingPoints = selectedTuning.regulatorBands.map { CurvePoint(it.frequencyHz, it.thresholdHighRaw) },
                                basePoints = baseTuning?.regulatorBands?.map { CurvePoint(it.frequencyHz, it.thresholdHighRaw) }.orEmpty(),
                                minRaw = -640,
                                maxRaw = 0,
                                accentColor = MaterialTheme.colorScheme.error,
                                onPointChanged = { idx, newHigh ->
                                    val cur = selectedTuning.regulatorBands.getOrNull(idx) ?: return@DspCurveCanvas
                                    val newLow = (newHigh - 192).coerceAtLeast(-960)
                                    controller.updateRegulatorBand(selectedTuning.name, idx, newLow, newHigh, cur.isolatedBand)
                                },
                                onResetAll = { controller.resetRegulatorBands(selectedTuning.name) }
                            )
                        }
                    }

                    // Sibilance Suppressor & Regulator Stress (collapsible)
                    CollapsibleTunerCard(title = stringResource(R.string.tuner_section_sibilance)) {
                        BoolParamRow(
                            label = "Sibilance Suppressor",
                            checked = selectedTuning.getBool("regulator-sibilance-suppress-enable"),
                            onChecked = { controller.updateTuningParam(selectedTuning.name, "regulator-sibilance-suppress-enable", it.toString()) }
                        )
                        val sibL = selectedTuning.getIntList("regulator-sibilance-suppress-amounts-left")
                        val sibR = selectedTuning.getIntList("regulator-sibilance-suppress-amounts-right")
                        if (sibL.size == 6 && sibR.size == 6) {
                            sibL.forEachIndexed { idx, v ->
                                SliderParamRow(
                                    label = "Sibilance Band ${idx + 1} (L+R)",
                                    rawValue = v, minRaw = -560, maxRaw = 0, unit = ParamUnit.SIXTEENTH_DB,
                                    onChanged = { nv ->
                                        val nextL = sibL.toMutableList().apply { this[idx] = nv }
                                        val nextR = sibR.toMutableList().apply { this[idx] = nv }
                                        controller.updateSibilanceAmounts(selectedTuning.name, nextL, nextR)
                                    }
                                )
                            }
                        }
                        val stress = selectedTuning.getIntList("regulator-stress-amount")
                        if (stress.size == 4) {
                            HorizontalDivider()
                            stress.forEachIndexed { idx, v ->
                                SliderParamRow(
                                    label = "Stress Amount #${idx + 1}",
                                    rawValue = v, minRaw = 0, maxRaw = 288, unit = ParamUnit.SIXTEENTH_DB,
                                    onChanged = { nv ->
                                        val next = stress.toMutableList().apply { this[idx] = nv }
                                        controller.updateTuningIntArrayParam(selectedTuning.name, "regulator-stress-amount", next)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            TunerSection.PROPS -> {
                DolbyPropsSection(controller = controller)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ExpressiveTunerCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
private fun CollapsibleTunerCard(
    title: String,
    initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by remember(title) { mutableStateOf(initiallyExpanded) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { expanded = !expanded }) {
                    Text(
                        if (expanded) stringResource(R.string.action_collapse)
                        else stringResource(R.string.action_expand)
                    )
                }
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content
                )
            }
        }
    }
}

@Composable
private fun BoolParamRow(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

@Composable
private fun SliderParamRow(
    label: String,
    rawValue: Int,
    minRaw: Int,
    maxRaw: Int,
    unit: ParamUnit,
    onChanged: (Int) -> Unit
) {
    val formatted = when (unit) {
        ParamUnit.SIXTEENTH_DB -> DaxScale.formatDb(rawValue)
        ParamUnit.HERTZ -> "$rawValue Hz"
        ParamUnit.SIXTEENTH_OCTAVE -> "${"%.2f".format(java.util.Locale.US, rawValue / 16f)} oct"
        ParamUnit.DB_PER_OCTAVE -> "$rawValue dB/oct"
        ParamUnit.MILLISECONDS -> "$rawValue ms"
        ParamUnit.DEGREES -> "$rawValue°"
        else -> rawValue.toString()
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodySmall)
            Text(
                text = formatted,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace
            )
        }
        Slider(
            value = rawValue.coerceIn(minRaw, maxRaw).toFloat(),
            onValueChange = { onChanged(it.roundToInt()) },
            valueRange = minRaw.toFloat()..maxRaw.toFloat()
        )
    }
}
