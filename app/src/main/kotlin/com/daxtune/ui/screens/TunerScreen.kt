package com.daxtune.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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

private enum class TunerSection { EQ, OPTIMIZER, BASS, DYNAMICS, REGULATOR }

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
    var linkOptimizerChannels by remember { mutableStateOf(true) }
    var editRightChannel by remember { mutableStateOf(false) }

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
                Column {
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
                    label = { Text(stringResource(lblRes)) }
                )
            }
        }

        // Profile selector (primary profiles)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            workDoc.profiles.filter { it.group == "default" }.forEach { profile ->
                FilterChip(
                    selected = profile.id == controller.selectedProfileId,
                    onClick = { controller.selectedProfileId = profile.id },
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
                        label = { Text(t.name) }
                    )
                }
            }
        }

        // DSP Category Tabs
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(selected = section == TunerSection.EQ, onClick = { section = TunerSection.EQ }, label = { Text(stringResource(R.string.cat_eq)) })
            FilterChip(selected = section == TunerSection.OPTIMIZER, onClick = { section = TunerSection.OPTIMIZER }, label = { Text(stringResource(R.string.cat_optimizer)) })
            FilterChip(selected = section == TunerSection.BASS, onClick = { section = TunerSection.BASS }, label = { Text(stringResource(R.string.cat_bass)) })
            FilterChip(selected = section == TunerSection.DYNAMICS, onClick = { section = TunerSection.DYNAMICS }, label = { Text(stringResource(R.string.cat_dynamics)) })
            if (controller.expertModeUnlocked) {
                FilterChip(selected = section == TunerSection.REGULATOR, onClick = { section = TunerSection.REGULATOR }, label = { Text(stringResource(R.string.cat_regulator)) })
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

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(26.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                }
            }

            TunerSection.OPTIMIZER -> {
                if (selectedTuning != null) {
                    val spec = ParameterRegistry.findByTag("audio-optimizer-bands")
                    val minR = if (controller.expertModeUnlocked) (spec?.hardMin ?: -480) else (spec?.standardMin ?: -192)
                    val maxR = if (controller.expertModeUnlocked) (spec?.hardMax ?: 480) else (spec?.standardMax ?: 192)

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(26.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            BoolParamRow(
                                label = "Audio Optimizer",
                                checked = selectedTuning.getBool("audio-optimizer-enable"),
                                onChecked = { controller.updateTuningParam(selectedTuning.name, "audio-optimizer-enable", it.toString()) }
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = linkOptimizerChannels,
                                    onClick = { linkOptimizerChannels = !linkOptimizerChannels },
                                    label = { Text(stringResource(R.string.link_lr_channels)) }
                                )
                                if (!linkOptimizerChannels) {
                                    FilterChip(selected = !editRightChannel, onClick = { editRightChannel = false }, label = { Text("L") })
                                    FilterChip(selected = editRightChannel, onClick = { editRightChannel = true }, label = { Text("R") })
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
            }

            TunerSection.BASS -> {
                if (selectedTuning != null) {
                    val ep = selectedProfile?.endpoints?.get(controller.selectedEndpoint)
                    val bebSpec = ParameterRegistry.findByTag("bass-enhancer-boost")!!
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(26.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            BoolParamRow(
                                label = "Bass Extraction",
                                checked = selectedTuning.getBool("bass-extraction-enable"),
                                onChecked = { controller.updateTuningParam(selectedTuning.name, "bass-extraction-enable", it.toString()) }
                            )
                            if (ep != null) {
                                HorizontalDivider()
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
                            }
                        }
                    }
                }
            }

            TunerSection.DYNAMICS -> {
                val ep = selectedProfile?.endpoints?.get(controller.selectedEndpoint)
                if (ep != null && selectedTuning != null) {
                    val vmbSpec = ParameterRegistry.findByTag("volmax-boost")!!
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(26.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            HorizontalDivider()
                            SliderParamRow(
                                label = "Volume Modeler Calibration",
                                rawValue = selectedTuning.getInt("volume-modeler-calibration"),
                                minRaw = if (controller.expertModeUnlocked) -320 else -192,
                                maxRaw = if (controller.expertModeUnlocked) 320 else 192,
                                unit = ParamUnit.SIXTEENTH_DB,
                                onChanged = { controller.updateTuningParam(selectedTuning.name, "volume-modeler-calibration", it.toString()) }
                            )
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
                                label = "Volmax Boost",
                                rawValue = ep.getInt("volmax-boost"),
                                minRaw = 0,
                                maxRaw = if (controller.expertModeUnlocked) vmbSpec.hardMax else vmbSpec.standardMax,
                                unit = ParamUnit.SIXTEENTH_DB,
                                onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "volmax-boost", it.toString()) }
                            )
                        }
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
                            SliderParamRow(
                                label = "Regulator Overdrive",
                                rawValue = selectedTuning.getInt("regulator-overdrive"),
                                minRaw = 0, maxRaw = 192, unit = ParamUnit.SIXTEENTH_DB,
                                onChanged = { controller.updateTuningParam(selectedTuning.name, "regulator-overdrive", it.toString()) }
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
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun BoolParamRow(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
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
