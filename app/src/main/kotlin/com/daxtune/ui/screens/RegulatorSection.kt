package com.daxtune.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.model.DaxTuning
import com.daxtune.core.model.ParamUnit
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.charts.CurvePoint
import com.daxtune.ui.charts.DspCurveCanvas
import com.daxtune.ui.charts.EqualizerCardHeader
import com.daxtune.ui.charts.RegulatorStressCanvas
import com.daxtune.ui.components.BoolParamRow
import com.daxtune.ui.components.DaxCollapsibleSectionCard
import com.daxtune.ui.components.ExpressiveConnectedToggleGroup
import com.daxtune.ui.components.ExpressiveTunerCard
import com.daxtune.ui.components.TunerSliderParamRow

@Composable
internal fun RegulatorSection(controller: DaxTuneController, selectedTuning: DaxTuning, baseTuning: DaxTuning?) {
    var regulatorLocked by rememberSaveable(selectedTuning.name) { mutableStateOf(false) }
    var editHigh by rememberSaveable(selectedTuning.name) { mutableStateOf(true) }
    val bands = selectedTuning.regulatorBands
    var selectedRegBandIdx by remember(bands.size) { mutableIntStateOf(0) }
    val regEnableTag = "regulator-enable"
    val regDistTag = "regulator-speaker-dist-enable"
    val regOverdriveTag = "regulator-overdrive"
    val regSlopeTag = "regulator-distortion-slope"
    val regTimbreTag = "regulator-timbre-preservation"
    val regStressTag = "regulator-stress-amount"
    val regulatorEnabled = selectedTuning.getBool(regEnableTag)
    val highPoints = remember(bands) { bands.map { CurvePoint(it.frequencyHz, it.thresholdHighRaw) } }
    val lowPoints = remember(bands) { bands.map { CurvePoint(it.frequencyHz, it.thresholdLowRaw) } }
    val regBasePoints = remember(baseTuning?.regulatorBands, editHigh) {
        baseTuning?.regulatorBands?.map {
            CurvePoint(it.frequencyHz, if (editHigh) it.thresholdHighRaw else it.thresholdLowRaw)
        }.orEmpty()
    }
    val stress = remember(selectedTuning.params) { selectedTuning.getIntList(regStressTag) }
    val diff = DaxBaseDiff(controller, selectedTuning, baseTuning)
    val regulatorReset = DaxBaseReset(
        diff.tuningParam(regDistTag, "false"),
        diff.tuningParam(regOverdriveTag, "0"),
        diff.tuningParam(regSlopeTag, "16"),
        diff.tuningParam(regTimbreTag, "12"),
        BaseParam(baseTuning != null && bands != baseTuning.regulatorBands) {
            controller.resetRegulatorBands(selectedTuning.name)
        },
        enable = diff.tuningParam(regEnableTag, "false")
    )

    fun currentTuning() = controller.workingDocument?.tunings?.firstOrNull { it.name == selectedTuning.name }

    ExpressiveTunerCard {
        EqualizerCardHeader(
            title = stringResource(R.string.tuner_audio_regulator),
            checked = regulatorEnabled,
            onCheckedChange = { controller.updateTuningParam(selectedTuning.name, regEnableTag, it.toString()) },
            canReset = regulatorReset.changed && !regulatorLocked,
            onReset = regulatorReset::restore,
            isLocked = regulatorLocked,
            onLockToggle = { regulatorLocked = it }
        )
        BoolParamRow(
            label = stringResource(R.string.tuner_speaker_distortion_protection),
            checked = selectedTuning.getBool(regDistTag),
            onChecked = { controller.updateTuningParam(selectedTuning.name, regDistTag, it.toString()) },
            enabled = !regulatorLocked
        )
        TunerSliderParamRow(
            label = stringResource(R.string.tuner_overdrive),
            rawValue = selectedTuning.getInt(regOverdriveTag),
            minRaw = 0, maxRaw = 192, unit = ParamUnit.SIXTEENTH_DB,
            onChanged = { controller.updateTuningParam(selectedTuning.name, regOverdriveTag, it.toString()) },
            enabled = !regulatorLocked
        )
        TunerSliderParamRow(
            label = stringResource(R.string.tuner_distortion_slope),
            rawValue = selectedTuning.getInt(regSlopeTag, 16),
            minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
            onChanged = { controller.updateTuningParam(selectedTuning.name, regSlopeTag, it.toString()) },
            enabled = !regulatorLocked
        )
        TunerSliderParamRow(
            label = stringResource(R.string.tuner_timbre_preservation),
            rawValue = selectedTuning.getInt(regTimbreTag, 12),
            minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
            onChanged = { controller.updateTuningParam(selectedTuning.name, regTimbreTag, it.toString()) },
            enabled = !regulatorLocked
        )
        if (bands.isNotEmpty()) {
            Text(stringResource(R.string.regulator_thresholds), style = MaterialTheme.typography.titleSmall)
            ExpressiveConnectedToggleGroup(
                options = listOf(stringResource(R.string.regulator_threshold_high), stringResource(R.string.regulator_threshold_low)),
                selectedIndex = if (editHigh) 0 else 1,
                onSelected = { editHigh = it == 0 },
                height = 38.dp
            )
            DspCurveCanvas(
                workingPoints = if (editHigh) highPoints else lowPoints,
                companionPoints = if (editHigh) lowPoints else highPoints,
                fillCorridorToCompanion = true,
                basePoints = regBasePoints,
                showBaseCurve = controller.showStockCurve,
                minRaw = -960,
                maxRaw = 0,
                dbFs = true,
                accentColor = MaterialTheme.colorScheme.error,
                enabled = regulatorEnabled,
                showHeader = false,
                externalLocked = regulatorLocked,
                onSelectedBandChanged = { selectedRegBandIdx = it },
                onPointChanged = { idx, newRaw ->
                    if (regulatorLocked) return@DspCurveCanvas
                    val cur = currentTuning()?.regulatorBands?.getOrNull(idx) ?: return@DspCurveCanvas
                    val high = if (editHigh) newRaw.coerceIn(-640, 0) else cur.thresholdHighRaw
                    val low = if (editHigh) cur.thresholdLowRaw.coerceAtMost(high) else {
                        // An imported High below the editable axis leaves no legal Low until High is raised.
                        if (high < -960) return@DspCurveCanvas
                        newRaw.coerceIn(-960, high)
                    }
                    if (high != cur.thresholdHighRaw || low != cur.thresholdLowRaw) {
                        controller.updateRegulatorBand(selectedTuning.name, idx, low, high, cur.isolatedBand)
                    }
                }
            )
            bands.getOrNull(selectedRegBandIdx)?.let { band ->
                BoolParamRow(
                    label = stringResource(R.string.regulator_isolated),
                    checked = band.isolatedBand,
                    enabled = !regulatorLocked,
                    onChecked = { isolated ->
                        val idx = selectedRegBandIdx
                        val cur = currentTuning()?.regulatorBands?.getOrNull(idx) ?: return@BoolParamRow
                        controller.updateRegulatorBand(selectedTuning.name, idx, cur.thresholdLowRaw, cur.thresholdHighRaw, isolated)
                    }
                )
            }
        }
    }

    if (stress.size == 4) {
        var stressLocked by rememberSaveable(selectedTuning.name) { mutableStateOf(false) }
        val stressReset = DaxBaseReset(diff.tuningArray(regStressTag, 4))
        DaxCollapsibleSectionCard(
            title = stringResource(R.string.tuner_section_stress_only),
            canReset = stressReset.changed && !stressLocked,
            onReset = stressReset::restore,
            isLocked = stressLocked,
            onLockToggle = { stressLocked = it }
        ) {
            RegulatorStressCanvas(
                amountsRaw = stress,
                enabled = regulatorEnabled,
                isLocked = stressLocked,
                onAmountChanged = { idx, raw ->
                    if (stressLocked) return@RegulatorStressCanvas
                    val current = currentTuning()?.getIntList(regStressTag) ?: return@RegulatorStressCanvas
                    if (current.size == 4 && idx in current.indices && current[idx] != raw) {
                        val next = current.toMutableList().apply { this[idx] = raw }
                        controller.updateTuningIntArrayParam(selectedTuning.name, regStressTag, next)
                    }
                }
            )
        }
    }
}
