package com.daxtune.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.model.ComplexEqEngine
import com.daxtune.core.model.DaxProfile
import com.daxtune.core.model.DaxScale
import com.daxtune.core.model.DaxTuning
import com.daxtune.core.model.ParamUnit
import com.daxtune.core.model.ProfileEndpoint
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.charts.EqualizerCardHeader
import com.daxtune.ui.charts.StageRadarCanvas
import com.daxtune.ui.components.DaxCollapsibleSectionCard
import com.daxtune.ui.components.DaxFineValuesSection
import com.daxtune.ui.components.DaxSectionCard
import com.daxtune.ui.components.DaxSliderRow
import com.daxtune.ui.components.ExpressiveConnectedToggleGroup
import com.daxtune.ui.components.TunerSliderParamRow
import com.daxtune.ui.theme.DaxShapeTokens
import java.util.Locale

private const val ST_TAG_VIRTUALIZER_ENABLE = "virtualizer-enable"
private const val ST_TAG_VIRTUALIZER_START_BAND = "virtualizer-start-band"
private const val ST_TAG_HEADPHONE_DISTANCE = "headphone-virtualizer-steerer-source-distance"
private const val ST_TAG_HEADPHONE_MODE = "headphone-virtualizer-mode"
private const val ST_TAG_HEADPHONE_LR_ANGLE = "advanced-headphone-virtualizer-lr-angle"
private const val ST_TAG_SPEAKER_MODE = "speaker-virtualizer-mode"
private const val ST_TAG_HEIGHT_FILTER_MODE = "height-filter-mode"
private const val ST_TAG_SPEAKER_START_BIN = "advanced-speaker-virtualizer-start-bin"
private const val ST_TAG_FRONT_ANGLE = "virtualizer-front-speaker-angle"
private const val ST_TAG_HEIGHT_ANGLE = "virtualizer-height-speaker-angle"
private const val ST_TAG_SURROUND_ANGLE = "virtualizer-surround-speaker-angle"
private const val ST_TAG_SURROUND_DECODER_ENABLE = "surround-decoder-enable"
private const val ST_TAG_SURROUND_BOOST = "surround-boost"
private const val ST_TAG_DIFFUSE_TO_FRONT = "surround-decoder-diffuse-relocating-to-front-amount"

@Composable
private fun StageModeRow(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    locked: Boolean,
    onSelected: (Int) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall)
        ExpressiveConnectedToggleGroup(
            options = options,
            selectedIndex = selectedIndex,
            onSelected = { index ->
                if (locked) return@ExpressiveConnectedToggleGroup
                onSelected(index)
            },
            height = 34.dp,
            enabled = !locked
        )
    }
}

@Composable
fun StageSection(
    controller: DaxTuneController,
    selectedProfile: DaxProfile?,
    ep: ProfileEndpoint?,
    selectedTuning: DaxTuning,
    baseTuning: DaxTuning?
) {
    var stageLocked by rememberSaveable { mutableStateOf(false) }
    var fineExpanded by rememberSaveable { mutableStateOf(false) }
    val fineSpatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()

    val isHeadphoneRoute = controller.selectedEndpoint == "headphone"

    val virtualizerEnabled = ep?.getBool(ST_TAG_VIRTUALIZER_ENABLE) ?: false
    val startBand = (ep?.getInt(ST_TAG_VIRTUALIZER_START_BAND) ?: 0).coerceIn(0, 18)
    val sourceDistance = (ep?.getInt(ST_TAG_HEADPHONE_DISTANCE, 4) ?: 4).coerceIn(4, 64)
    // Runtime normalizes legacy 0 to the canonical mode 2. Keep the raw XML
    // untouched; only normalize the visual selection and new writes here.
    val headphoneMode = if (selectedProfile?.getInt(ST_TAG_HEADPHONE_MODE) == 1) 0 else 1
    val headphoneLrAngle = (selectedProfile?.getInt(ST_TAG_HEADPHONE_LR_ANGLE, 45) ?: 45).coerceIn(0, 90)
    val speakerMode = if (selectedTuning.getInt(ST_TAG_SPEAKER_MODE) == 1) 0 else 1
    val heightFilterMode = when (selectedTuning.getInt(ST_TAG_HEIGHT_FILTER_MODE)) {
        1 -> 1
        2 -> 2
        else -> 0
    }
    val startBin = selectedTuning.getInt(ST_TAG_SPEAKER_START_BIN, 6).coerceIn(0, 76)
    val frontAngle = selectedTuning.getInt(ST_TAG_FRONT_ANGLE, 22).coerceIn(0, 30)
    val heightAngle = selectedTuning.getInt(ST_TAG_HEIGHT_ANGLE, 10).coerceIn(0, 30)
    val surroundAngle = selectedTuning.getInt(ST_TAG_SURROUND_ANGLE, 10).coerceIn(0, 30)

    val decoderEnabled = ep?.getBool(ST_TAG_SURROUND_DECODER_ENABLE) ?: false
    val surroundBoost = (ep?.getInt(ST_TAG_SURROUND_BOOST) ?: 0).coerceIn(0, 96)
    val diffuseToFront = (selectedProfile?.getInt(ST_TAG_DIFFUSE_TO_FRONT) ?: 0).coerceIn(0, 8)

    val diff = DaxBaseDiff(controller, selectedTuning, baseTuning, selectedProfile, ep)
    val virtualizerReset = DaxBaseReset(
        diff.tuningParam(ST_TAG_SPEAKER_MODE),
        diff.tuningParam(ST_TAG_HEIGHT_FILTER_MODE),
        diff.tuningParam(ST_TAG_SPEAKER_START_BIN),
        diff.tuningParam(ST_TAG_FRONT_ANGLE),
        diff.tuningParam(ST_TAG_HEIGHT_ANGLE),
        diff.tuningParam(ST_TAG_SURROUND_ANGLE),
        diff.profileParam(ST_TAG_HEADPHONE_MODE),
        diff.profileParam(ST_TAG_HEADPHONE_LR_ANGLE),
        diff.endpointParam(ST_TAG_VIRTUALIZER_START_BAND),
        diff.endpointParam(ST_TAG_HEADPHONE_DISTANCE),
        enable = diff.endpointParam(ST_TAG_VIRTUALIZER_ENABLE, "false")
    )
    val decoderReset = DaxBaseReset(
        diff.profileParam(ST_TAG_DIFFUSE_TO_FRONT),
        diff.endpointParam(ST_TAG_SURROUND_BOOST),
        enable = diff.endpointParam(ST_TAG_SURROUND_DECODER_ENABLE, "false")
    )

    @Composable
    fun stageBinValueText(bin: Int): String {
        val clamped = bin.coerceIn(0, 76)
        val freqHz = ComplexEqEngine.QMF_FREQS_HZ[clamped.coerceIn(0, ComplexEqEngine.QMF_FREQS_HZ.lastIndex)]
        return if (freqHz < 1000f) {
            stringResource(
                R.string.stage_bin_hz,
                clamped,
                String.format(Locale.US, "%.0f", freqHz)
            )
        } else {
            stringResource(
                R.string.stage_bin_khz,
                clamped,
                String.format(Locale.US, "%.2f", freqHz / 1000f)
            )
        }
    }

    DaxSectionCard(
        shape = DaxShapeTokens.card,
        modifier = Modifier.animateContentSize(animationSpec = fineSpatialSpec)
    ) {
        EqualizerCardHeader(
            title = stringResource(R.string.stage_virtualizer_title),
            checked = ep?.getBool(ST_TAG_VIRTUALIZER_ENABLE),
            onCheckedChange = if (ep != null && selectedProfile != null) {
                { next ->
                    controller.updateProfileEndpointParam(
                        selectedProfile.id,
                        ep.endpointId,
                        ST_TAG_VIRTUALIZER_ENABLE,
                        next.toString()
                    )
                }
            } else {
                null
            },
            canReset = virtualizerReset.changed && !stageLocked,
            onReset = virtualizerReset::restore,
            isLocked = stageLocked,
            onLockToggle = { stageLocked = it }
        )

        Spacer(Modifier.height(10.dp))

        StageRadarCanvas(
            isHeadphoneRoute = isHeadphoneRoute,
            headphoneLrAngle = headphoneLrAngle,
            sourceDistance = sourceDistance,
            frontAngle = frontAngle,
            heightAngle = heightAngle,
            surroundAngle = surroundAngle,
            virtualizerEnabled = virtualizerEnabled,
            isLocked = stageLocked,
            onHeadphonePositionChanged = { angle, distance ->
                if (stageLocked) return@StageRadarCanvas
                if (ep != null && selectedProfile != null) {
                    controller.updateProfileParam(
                        selectedProfile.id,
                        ST_TAG_HEADPHONE_LR_ANGLE,
                        angle.coerceIn(0, 90).toString()
                    )
                    controller.updateProfileEndpointParam(
                        selectedProfile.id,
                        ep.endpointId,
                        ST_TAG_HEADPHONE_DISTANCE,
                        distance.coerceIn(4, 64).toString()
                    )
                }
            },
            onFrontAngleChanged = { angle ->
                if (stageLocked) return@StageRadarCanvas
                controller.updateTuningParam(
                    selectedTuning.name,
                    ST_TAG_FRONT_ANGLE,
                    angle.coerceIn(0, 30).toString()
                )
            },
            onHeightAngleChanged = { angle ->
                if (stageLocked) return@StageRadarCanvas
                controller.updateTuningParam(
                    selectedTuning.name,
                    ST_TAG_HEIGHT_ANGLE,
                    angle.coerceIn(0, 30).toString()
                )
            },
            onSurroundAngleChanged = { angle ->
                if (stageLocked) return@StageRadarCanvas
                controller.updateTuningParam(
                    selectedTuning.name,
                    ST_TAG_SURROUND_ANGLE,
                    angle.coerceIn(0, 30).toString()
                )
            }
        )

        Spacer(Modifier.height(10.dp))

        if (isHeadphoneRoute) {
            StageModeRow(
                label = stringResource(R.string.stage_virtualizer_mode),
                options = listOf(
                    stringResource(R.string.stage_virtualizer_basic),
                    stringResource(R.string.stage_virtualizer_main)
                ),
                selectedIndex = headphoneMode,
                locked = stageLocked,
                onSelected = { index ->
                    if (stageLocked) return@StageModeRow
                    if (selectedProfile != null) {
                        controller.updateProfileParam(
                            selectedProfile.id,
                            ST_TAG_HEADPHONE_MODE,
                            if (index == 0) "1" else "2"
                        )
                    }
                }
            )
        } else {
            StageModeRow(
                label = stringResource(R.string.stage_virtualizer_mode),
                options = listOf(
                    stringResource(R.string.stage_virtualizer_basic),
                    stringResource(R.string.stage_virtualizer_main)
                ),
                selectedIndex = speakerMode,
                locked = stageLocked,
                onSelected = { index ->
                    if (stageLocked) return@StageModeRow
                    controller.updateTuningParam(
                        selectedTuning.name,
                        ST_TAG_SPEAKER_MODE,
                        if (index == 0) "1" else "2"
                    )
                }
            )

            Spacer(Modifier.height(8.dp))

            StageModeRow(
                label = stringResource(R.string.stage_height_filter_mode),
                options = listOf(
                    stringResource(R.string.stage_height_filter_off),
                    "1",
                    "2"
                ),
                selectedIndex = heightFilterMode,
                locked = stageLocked,
                onSelected = { index ->
                    if (stageLocked) return@StageModeRow
                    controller.updateTuningParam(
                        selectedTuning.name,
                        ST_TAG_HEIGHT_FILTER_MODE,
                        index.coerceIn(0, 2).toString()
                    )
                }
            )
        }

        Spacer(Modifier.height(8.dp))

        DaxSliderRow(
            label = stringResource(R.string.stage_start_band),
            valueText = startBand.toString(),
            value = startBand,
            minRaw = 0,
            maxRaw = 18,
            enabled = !stageLocked,
            onChanged = { value ->
                if (stageLocked) return@DaxSliderRow
                if (ep != null && selectedProfile != null) {
                    controller.updateProfileEndpointParam(
                        selectedProfile.id,
                        ep.endpointId,
                        ST_TAG_VIRTUALIZER_START_BAND,
                        value.toString()
                    )
                }
            }
        )

        if (!isHeadphoneRoute) {
            DaxSliderRow(
                label = stringResource(R.string.stage_start_bin),
                valueText = stageBinValueText(startBin),
                value = startBin,
                minRaw = 0,
                maxRaw = 76,
                enabled = !stageLocked,
                onChanged = { value ->
                    if (stageLocked) return@DaxSliderRow
                    controller.updateTuningParam(
                        selectedTuning.name,
                        ST_TAG_SPEAKER_START_BIN,
                        value.toString()
                    )
                }
            )
        }

        Spacer(Modifier.height(2.dp))

        HorizontalDivider()

        Spacer(Modifier.height(4.dp))

        DaxFineValuesSection(
            title = stringResource(R.string.stage_fine_values),
            showLabel = stringResource(R.string.stage_show),
            hideLabel = stringResource(R.string.stage_hide),
            expanded = fineExpanded,
            onToggle = { fineExpanded = !fineExpanded }
        ) {
            if (isHeadphoneRoute) {
                DaxSliderRow(
                    label = stringResource(R.string.stage_lr_angle),
                    valueText = stringResource(R.string.stage_angle_value, headphoneLrAngle),
                    value = headphoneLrAngle,
                    minRaw = 0,
                    maxRaw = 90,
                    enabled = !stageLocked,
                    onChanged = { value ->
                        if (stageLocked) return@DaxSliderRow
                        if (selectedProfile != null) {
                            controller.updateProfileParam(
                                selectedProfile.id,
                                ST_TAG_HEADPHONE_LR_ANGLE,
                                value.toString()
                            )
                        }
                    }
                )
                DaxSliderRow(
                    label = stringResource(R.string.stage_source_distance),
                    valueText = sourceDistance.toString(),
                    value = sourceDistance,
                    minRaw = 4,
                    maxRaw = 64,
                    enabled = !stageLocked,
                    onChanged = { value ->
                        if (stageLocked) return@DaxSliderRow
                        if (ep != null && selectedProfile != null) {
                            controller.updateProfileEndpointParam(
                                selectedProfile.id,
                                ep.endpointId,
                                ST_TAG_HEADPHONE_DISTANCE,
                                value.toString()
                            )
                        }
                    }
                )
            } else {
                DaxSliderRow(
                    label = stringResource(R.string.stage_front),
                    valueText = stringResource(R.string.stage_angle_value, frontAngle),
                    value = frontAngle,
                    minRaw = 0,
                    maxRaw = 30,
                    enabled = !stageLocked,
                    onChanged = { value ->
                        if (stageLocked) return@DaxSliderRow
                        controller.updateTuningParam(
                            selectedTuning.name,
                            ST_TAG_FRONT_ANGLE,
                            value.toString()
                        )
                    }
                )
                DaxSliderRow(
                    label = stringResource(R.string.stage_height),
                    valueText = stringResource(R.string.stage_angle_value, heightAngle),
                    value = heightAngle,
                    minRaw = 0,
                    maxRaw = 30,
                    enabled = !stageLocked,
                    onChanged = { value ->
                        if (stageLocked) return@DaxSliderRow
                        controller.updateTuningParam(
                            selectedTuning.name,
                            ST_TAG_HEIGHT_ANGLE,
                            value.toString()
                        )
                    }
                )
                DaxSliderRow(
                    label = stringResource(R.string.stage_surround),
                    valueText = stringResource(R.string.stage_angle_value, surroundAngle),
                    value = surroundAngle,
                    minRaw = 0,
                    maxRaw = 30,
                    enabled = !stageLocked,
                    onChanged = { value ->
                        if (stageLocked) return@DaxSliderRow
                        controller.updateTuningParam(
                            selectedTuning.name,
                            ST_TAG_SURROUND_ANGLE,
                            value.toString()
                        )
                    }
                )
            }
        }
    }

    DaxCollapsibleSectionCard(
        title = stringResource(R.string.stage_decoder_title),
        checked = decoderEnabled,
        onCheckedChange = if (ep != null && selectedProfile != null) {
            { next -> controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, ST_TAG_SURROUND_DECODER_ENABLE, next.toString()) }
        } else null,
        canReset = decoderReset.changed,
        onReset = decoderReset::restore
    ) {
        DaxSliderRow(
            label = stringResource(R.string.stage_surround_boost),
            valueText = DaxScale.formatDb(surroundBoost),
            value = surroundBoost,
            minRaw = 0,
            maxRaw = 96,
            enabled = ep != null && selectedProfile != null,
            onChanged = { value ->
                if (ep != null && selectedProfile != null) {
                    controller.updateProfileEndpointParam(
                        selectedProfile.id,
                        ep.endpointId,
                        ST_TAG_SURROUND_BOOST,
                        value.toString()
                    )
                }
            }
        )

        DaxSliderRow(
            label = stringResource(R.string.stage_diffuse_to_front),
            valueText = diffuseToFront.toString(),
            value = diffuseToFront,
            minRaw = 0,
            maxRaw = 8,
            enabled = selectedProfile != null,
            onChanged = { value ->
                if (selectedProfile != null) {
                    controller.updateProfileParam(
                        selectedProfile.id,
                        ST_TAG_DIFFUSE_TO_FRONT,
                        value.toString()
                    )
                }
            }
        )
    }

    if (selectedProfile != null) {
        val enableTag = "reverb-suppression-enable"
        val amountTag = "reverb-suppression-amount"
        val reverbReset = DaxBaseReset(diff.profileParam(amountTag, "0"), enable = diff.profileParam(enableTag, "false"))
        DaxCollapsibleSectionCard(
            title = stringResource(R.string.tuner_reverb_suppression),
            checked = selectedProfile.getBool(enableTag),
            onCheckedChange = { controller.updateProfileParam(selectedProfile.id, enableTag, it.toString()) },
            canReset = reverbReset.changed,
            onReset = reverbReset::restore
        ) {
            TunerSliderParamRow(
                label = stringResource(R.string.tuner_suppression_amount),
                rawValue = selectedProfile.getInt(amountTag),
                minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
                onChanged = { controller.updateProfileParam(selectedProfile.id, amountTag, it.toString()) }
            )
        }
    }
}
