package com.daxtune.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.daxtune.R
import com.daxtune.core.model.DaxProfile
import com.daxtune.core.model.DaxTuning
import com.daxtune.core.model.ParamUnit
import com.daxtune.core.model.ParameterRegistry
import com.daxtune.core.model.ProfileEndpoint
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.charts.EqualizerCardHeader
import com.daxtune.ui.charts.VolumeLevelerCanvas
import com.daxtune.ui.components.BoolParamRow
import com.daxtune.ui.components.DaxCollapsibleSectionCard
import com.daxtune.ui.components.ExpressiveTunerCard
import com.daxtune.ui.components.TunerSliderParamRow
import kotlin.math.roundToInt

private val profileSteering = listOf(
    "mi-ieq-steering-enable" to R.string.tuner_mi_ieq_steering,
    "mi-dv-leveler-steering-enable" to R.string.tuner_mi_dv_leveler_steering,
    "mi-surround-compressor-steering-enable" to R.string.tuner_mi_surround_compressor_steering,
    "mi-adaptive-virtualizer-steering-enable" to R.string.tuner_mi_adaptive_virtualizer_steering
)
private val endpointSteering = listOf(
    "mi-dialog-enhancer-steering-enable" to R.string.tuner_mi_dialog_enhancer_steering,
    "mi-virtualizer-binaural-steering-enable" to R.string.tuner_mi_virtualizer_binaural_steering
)

@Composable
internal fun DynamicsSection(
    controller: DaxTuneController,
    selectedProfile: DaxProfile,
    ep: ProfileEndpoint,
    selectedTuning: DaxTuning,
    baseTuning: DaxTuning?
) {
    val diff = DaxBaseDiff(controller, selectedTuning, baseTuning, selectedProfile, ep)
    var levelerLocked by rememberSaveable(selectedTuning.name, ep.endpointId) {
        mutableStateOf(false)
    }
    val levelerEnableTag = "volume-leveler-enable"
    val levelerAmountTag = "volume-leveler-amount"
    val levelerInTag = "volume-leveler-in-target"
    val levelerOutTag = "volume-leveler-out-target"
    val levelerCompressorTag = "volume-leveler-compressor-enable"
    val levelerReset = DaxBaseReset(
        diff.endpointParam(levelerAmountTag, "0"),
        diff.endpointParam(levelerInTag, "-256"),
        diff.endpointParam(levelerOutTag, "-256"),
        diff.tuningParam(levelerCompressorTag, "false"),
        enable = diff.endpointParam(levelerEnableTag, "false")
    )

    ExpressiveTunerCard {
        EqualizerCardHeader(
            title = stringResource(R.string.tuner_section_leveler),
            checked = ep.getBool(levelerEnableTag),
            onCheckedChange = { next ->
                controller.updateProfileEndpointParam(
                    selectedProfile.id, ep.endpointId, levelerEnableTag, next.toString()
                )
            },
            canReset = levelerReset.changed && !levelerLocked,
            onReset = levelerReset::restore,
            isLocked = levelerLocked,
            onLockToggle = { levelerLocked = it }
        )
        VolumeLevelerCanvas(
            amount = ep.getInt(levelerAmountTag),
            inTargetRaw = ep.getInt(levelerInTag, -256),
            outTargetRaw = ep.getInt(levelerOutTag, -256),
            enabled = ep.getBool(levelerEnableTag),
            isLocked = levelerLocked,
            onTargetsChanged = { inRaw, outRaw ->
                if (!levelerLocked) {
                    val snappedIn = ((inRaw / 16f).roundToInt() * 16).coerceIn(-640, 0)
                    val snappedOut = ((outRaw / 16f).roundToInt() * 16).coerceIn(-640, 0)
                    if (ep.getInt(levelerInTag, -256) != snappedIn) {
                        controller.updateProfileEndpointParam(
                            selectedProfile.id, ep.endpointId, levelerInTag, snappedIn.toString()
                        )
                    }
                    if (ep.getInt(levelerOutTag, -256) != snappedOut) {
                        controller.updateProfileEndpointParam(
                            selectedProfile.id, ep.endpointId, levelerOutTag, snappedOut.toString()
                        )
                    }
                }
            }
        )
        TunerSliderParamRow(
            label = stringResource(R.string.tuner_leveler_amount),
            rawValue = ep.getInt(levelerAmountTag),
            minRaw = 0, maxRaw = 10, unit = ParamUnit.INTEGER,
            onChanged = { if (!levelerLocked) controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, levelerAmountTag, it.toString()) },
            enabled = !levelerLocked
        )
        TunerSliderParamRow(
            label = stringResource(R.string.tuner_leveler_in_target),
            rawValue = ep.getInt(levelerInTag, -256),
            minRaw = -640, maxRaw = 0, unit = ParamUnit.SIXTEENTH_DB, dbFs = true,
            onChanged = { if (!levelerLocked) controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, levelerInTag, it.toString()) },
            enabled = !levelerLocked
        )
        TunerSliderParamRow(
            label = stringResource(R.string.tuner_leveler_out_target),
            rawValue = ep.getInt(levelerOutTag, -256),
            minRaw = -640, maxRaw = 0, unit = ParamUnit.SIXTEENTH_DB, dbFs = true,
            onChanged = { if (!levelerLocked) controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, levelerOutTag, it.toString()) },
            enabled = !levelerLocked
        )
        BoolParamRow(
            label = stringResource(R.string.tuner_leveler_compressor),
            checked = selectedTuning.getBool(levelerCompressorTag),
            onChecked = { if (!levelerLocked) controller.updateTuningParam(selectedTuning.name, levelerCompressorTag, it.toString()) },
            enabled = !levelerLocked
        )
    }

    val vmbSpec = ParameterRegistry.findByTag("volmax-boost")
    val calSpec = ParameterRegistry.findByTag("calibration-boost")
    val modelerReset = DaxBaseReset(
        diff.tuningParam("volume-modeler-calibration", "0"),
        diff.endpointParam("volmax-boost", "0"),
        diff.endpointParam("calibration-boost", "0"),
        diff.endpointParam("peak-value", "256"),
        enable = diff.profileParam("volume-modeler-enable", "false")
    )
    DaxCollapsibleSectionCard(
        title = stringResource(R.string.volume_modeler_limiter_title),
        canReset = modelerReset.changed,
        onReset = modelerReset::restore
    ) {
        BoolParamRow(
            label = stringResource(R.string.ov_toggle_volume_modeler),
            checked = selectedProfile.getBool("volume-modeler-enable"),
            onChecked = { controller.updateProfileParam(selectedProfile.id, "volume-modeler-enable", it.toString()) }
        )
        TunerSliderParamRow(
            label = stringResource(R.string.tuner_volume_modeler_calibration),
            rawValue = selectedTuning.getInt("volume-modeler-calibration"),
            minRaw = if (controller.expertModeUnlocked) -320 else -192,
            maxRaw = if (controller.expertModeUnlocked) 320 else 192,
            unit = ParamUnit.SIXTEENTH_DB,
            onChanged = { controller.updateTuningParam(selectedTuning.name, "volume-modeler-calibration", it.toString()) }
        )
        TunerSliderParamRow(
            label = stringResource(R.string.tuner_volmax_boost),
            rawValue = ep.getInt("volmax-boost"),
            minRaw = 0,
            maxRaw = if (controller.expertModeUnlocked) (vmbSpec?.hardMax ?: 192) else (vmbSpec?.standardMax ?: 96),
            unit = ParamUnit.SIXTEENTH_DB,
            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "volmax-boost", it.toString()) }
        )
        TunerSliderParamRow(
            label = stringResource(R.string.tuner_calibration_boost),
            rawValue = ep.getInt("calibration-boost"),
            minRaw = 0,
            maxRaw = if (controller.expertModeUnlocked) (calSpec?.hardMax ?: 192) else (calSpec?.standardMax ?: 96),
            unit = ParamUnit.SIXTEENTH_DB,
            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "calibration-boost", it.toString()) }
        )
        TunerSliderParamRow(
            label = stringResource(R.string.tuner_peak_limiter_ceiling),
            rawValue = ep.getInt("peak-value", 256),
            minRaw = 1, maxRaw = 256, unit = ParamUnit.INTEGER,
            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "peak-value", it.toString()) }
        )
    }

    val dialogEnable = "dialog-enhancer-enable"
    val dialogReset = DaxBaseReset(
        diff.endpointParam("dialog-enhancer-amount", "0"),
        diff.endpointParam("dialog-enhancer-ducking", "0"),
        enable = diff.endpointParam(dialogEnable, "false")
    )
    DaxCollapsibleSectionCard(
        title = stringResource(R.string.tuner_dialog_enhancer),
        checked = ep.getBool(dialogEnable),
        onCheckedChange = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, dialogEnable, it.toString()) },
        canReset = dialogReset.changed,
        onReset = dialogReset::restore
    ) {
        TunerSliderParamRow(
            label = stringResource(R.string.tuner_dialog_amount),
            rawValue = ep.getInt("dialog-enhancer-amount"),
            minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "dialog-enhancer-amount", it.toString()) }
        )
        TunerSliderParamRow(
            label = stringResource(R.string.tuner_ducking),
            rawValue = ep.getInt("dialog-enhancer-ducking"),
            minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "dialog-enhancer-ducking", it.toString()) }
        )
    }

    val hearingEnable = "hearing-protection-enable"
    val hearingReset = DaxBaseReset(
        diff.endpointParam("hearing-protection-rms-attenuation-target", "0"),
        diff.endpointParam("hearing-protection-rms-averaging-time-win-len", "1"),
        diff.endpointParam("hearing-protection-attenuation-attack-time", "200"),
        diff.endpointParam("hearing-protection-attenuation-release-time", "10"),
        enable = diff.endpointParam(hearingEnable, "false")
    )
    DaxCollapsibleSectionCard(
        title = stringResource(R.string.tuner_section_hearing),
        checked = ep.getBool(hearingEnable),
        onCheckedChange = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, hearingEnable, it.toString()) },
        canReset = hearingReset.changed,
        onReset = hearingReset::restore
    ) {
        TunerSliderParamRow(
            label = stringResource(R.string.tuner_rms_attenuation_target),
            rawValue = ep.getInt("hearing-protection-rms-attenuation-target"),
            minRaw = -1280, maxRaw = 0, unit = ParamUnit.SIXTEENTH_DB,
            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "hearing-protection-rms-attenuation-target", it.toString()) }
        )
        TunerSliderParamRow(
            label = stringResource(R.string.tuner_rms_averaging_window),
            rawValue = ep.getInt("hearing-protection-rms-averaging-time-win-len", 1),
            minRaw = 1, maxRaw = 30, unit = ParamUnit.INTEGER,
            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "hearing-protection-rms-averaging-time-win-len", it.toString()) }
        )
        TunerSliderParamRow(
            label = stringResource(R.string.tuner_attenuation_attack),
            rawValue = ep.getInt("hearing-protection-attenuation-attack-time", 200),
            minRaw = 0, maxRaw = 6000, unit = ParamUnit.MILLISECONDS,
            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "hearing-protection-attenuation-attack-time", it.toString()) }
        )
        TunerSliderParamRow(
            label = stringResource(R.string.tuner_attenuation_release),
            rawValue = ep.getInt("hearing-protection-attenuation-release-time", 10),
            minRaw = 0, maxRaw = 6000, unit = ParamUnit.MILLISECONDS,
            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "hearing-protection-attenuation-release-time", it.toString()) }
        )
    }

    SibilanceSection(controller, selectedTuning, baseTuning)

    val miParams = profileSteering.map { (tag, _) -> diff.profileParam(tag, "false") } +
        endpointSteering.map { (tag, _) -> diff.endpointParam(tag, "false") }
    val miReset = DaxBaseReset(*miParams.toTypedArray())
    DaxCollapsibleSectionCard(
        title = stringResource(R.string.tuner_section_mi),
        canReset = miReset.changed,
        onReset = miReset::restore
    ) {
        profileSteering.forEach { (tag, label) ->
            BoolParamRow(
                label = stringResource(label),
                checked = selectedProfile.getBool(tag),
                onChecked = { controller.updateProfileParam(selectedProfile.id, tag, it.toString()) }
            )
        }
        endpointSteering.forEach { (tag, label) ->
            BoolParamRow(
                label = stringResource(label),
                checked = ep.getBool(tag),
                onChecked = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, tag, it.toString()) }
            )
        }
    }
}
