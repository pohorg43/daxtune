package com.daxtune.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.model.DaxProfile
import com.daxtune.core.model.DaxTuning
import com.daxtune.core.model.ParameterRegistry
import com.daxtune.core.model.ProfileEndpoint
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.charts.BassEnhancerCanvas
import com.daxtune.ui.charts.EqualizerCardHeader
import com.daxtune.ui.components.DaxSectionCard
import com.daxtune.ui.components.DaxSliderRow
import com.daxtune.ui.components.rememberDaxHaptics
import com.daxtune.ui.theme.DaxShapeTokens
import java.util.Locale

private const val BE_TAG_ENABLE = "bass-enhancer-enable"
private const val BE_TAG_BOOST = "bass-enhancer-boost"
private const val BE_TAG_CUTOFF = "bass-enhancer-cutoff-frequency"
private const val BE_TAG_WIDTH = "bass-enhancer-width"
private const val BE_TAG_EX_ENABLE = "bass-extraction-enable"
private const val BE_TAG_EX_CUTOFF = "bass-extraction-cutoff-frequency"

private const val BE_BOOST_STEP_RAW = 8
private const val BE_CUTOFF_STEP_HZ = 5
private const val BE_CUTOFF_MIN_HZ = 20
private const val BE_CUTOFF_MAX_HZ = 500
private const val BE_EX_MIN_HZ = 45
private const val BE_EX_MAX_HZ = 500

/**
 * Signed one-decimal dB text without the unit, so callers can append the localized
 * unit resource (dB / dBFS). Zero stays unsigned (`0.0`, not `+0.0`) while positive
 * values keep the `+` prefix. Locale-independent digits so number formatting does
 * not flip between locales.
 */
internal fun formatSignedDbText(db: Float): String =
    String.format(Locale.US, if (db > 0f) "%+.1f" else "%.1f", db)

@Composable
fun BassEnhancerSection(
    controller: DaxTuneController,
    selectedProfile: DaxProfile?,
    ep: ProfileEndpoint?,
    selectedTuning: DaxTuning,
    baseTuning: DaxTuning?
) {
    var bassLocked by rememberSaveable { mutableStateOf(false) }
    val haptics = rememberDaxHaptics()
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    val boostSpec = ParameterRegistry.findByTag(BE_TAG_BOOST)
    val maxBoostRaw = if (controller.expertModeUnlocked) {
        boostSpec?.hardMax ?: 384
    } else {
        boostSpec?.standardMax ?: 192
    }
    val minBoostRaw = if (controller.expertModeUnlocked) {
        boostSpec?.hardMin ?: 0
    } else {
        boostSpec?.standardMin ?: 0
    }
    val widthSpec = ParameterRegistry.findByTag(BE_TAG_WIDTH)
    val widthMinRaw = widthSpec?.hardMin ?: 2
    val widthMaxRaw = widthSpec?.hardMax ?: 64

    val bassEnabled = ep?.getBool(BE_TAG_ENABLE) ?: false
    val extractionEnabled = selectedTuning.getBool(BE_TAG_EX_ENABLE)
    val boostRaw = selectedTuning.getInt(BE_TAG_BOOST).coerceIn(minBoostRaw, maxBoostRaw)
    val cutoffHz = selectedTuning.getInt(BE_TAG_CUTOFF, 105).coerceIn(BE_CUTOFF_MIN_HZ, BE_CUTOFF_MAX_HZ)
    val widthRaw = selectedTuning.getInt(BE_TAG_WIDTH, 2).coerceIn(widthMinRaw, widthMaxRaw)
    val extractionCutoffHz = selectedTuning.getInt(BE_TAG_EX_CUTOFF, 200)
        .coerceIn(BE_EX_MIN_HZ, BE_EX_MAX_HZ)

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

    val endpointChanged = baseEndpoint != null && ep != null &&
        ep.getBool(BE_TAG_ENABLE) != baseEndpoint.getBool(BE_TAG_ENABLE)

    val hasBassChanges = endpointChanged || (baseTuning != null && (
        tuningParamChanged(BE_TAG_BOOST) ||
            tuningParamChanged(BE_TAG_CUTOFF) ||
            tuningParamChanged(BE_TAG_WIDTH) ||
            tuningParamChanged(BE_TAG_EX_ENABLE) ||
            tuningParamChanged(BE_TAG_EX_CUTOFF)
        ))

    fun restoreAllBassFromBaseTuning() {
        val tuningName = selectedTuning.name
        val base = baseTuning
        if (base != null) {
            // Scalar tuning params first ...
            listOf(BE_TAG_BOOST, BE_TAG_CUTOFF, BE_TAG_WIDTH, BE_TAG_EX_ENABLE, BE_TAG_EX_CUTOFF)
                .forEach { tag ->
                    base.params[tag]?.value?.let { baseValue ->
                        if (selectedTuning.params[tag]?.value != baseValue) {
                            controller.updateTuningParam(tuningName, tag, baseValue)
                        }
                    }
                }
        }

        // Endpoint master switch is restored LAST, after every tuning param.
        if (selectedProfile != null && ep != null) {
            val baseEp = controller.baseDocument?.profiles
                ?.firstOrNull { it.id == selectedProfile.id }
                ?.endpoints?.get(ep.endpointId) ?: return
            if (ep.getBool(BE_TAG_ENABLE) != baseEp.getBool(BE_TAG_ENABLE)) {
                controller.updateProfileEndpointParam(
                    selectedProfile.id,
                    ep.endpointId,
                    BE_TAG_ENABLE,
                    baseEp.getBool(BE_TAG_ENABLE).toString()
                )
            }
        }
    }

    DaxSectionCard(
        shape = DaxShapeTokens.card,
        modifier = Modifier.animateContentSize(animationSpec = spatialSpec)
    ) {
        EqualizerCardHeader(
            title = stringResource(R.string.bass_enhancer_title),
            checked = ep?.getBool(BE_TAG_ENABLE),
            onCheckedChange = if (ep != null && selectedProfile != null) {
                { next ->
                    controller.updateProfileEndpointParam(
                        selectedProfile.id,
                        ep.endpointId,
                        BE_TAG_ENABLE,
                        next.toString()
                    )
                }
            } else {
                null
            },
            canReset = hasBassChanges && !bassLocked,
            onReset = { restoreAllBassFromBaseTuning() },
            isLocked = bassLocked,
            onLockToggle = { bassLocked = it }
        )

        Spacer(Modifier.height(10.dp))

        BassEnhancerCanvas(
            boostRaw = boostRaw,
            cutoffHz = cutoffHz,
            widthRaw = widthRaw,
            maxBoostRaw = maxBoostRaw,
            extractionEnabled = extractionEnabled,
            extractionCutoffHz = extractionCutoffHz,
            enabled = bassEnabled,
            isLocked = bassLocked,
            onBoostChanged = { value ->
                if (!bassLocked) {
                    controller.updateTuningParam(selectedTuning.name, BE_TAG_BOOST, value.toString())
                }
            },
            onCutoffChanged = { value ->
                if (!bassLocked) {
                    controller.updateTuningParam(selectedTuning.name, BE_TAG_CUTOFF, value.toString())
                }
            },
            onExtractionCutoffChanged = { value ->
                if (!bassLocked) {
                    controller.updateTuningParam(
                        selectedTuning.name, BE_TAG_EX_CUTOFF, value.toString()
                    )
                }
            }
        )

        Spacer(Modifier.height(10.dp))

        DaxSliderRow(
            label = stringResource(R.string.bass_enhancer_boost),
            valueText = stringResource(
                R.string.bass_enhancer_db_value,
                formatSignedDbText(boostRaw / 16f)
            ),
            value = boostRaw,
            minRaw = minBoostRaw,
            maxRaw = maxBoostRaw,
            stepRaw = BE_BOOST_STEP_RAW,
            enabled = !bassLocked,
            bipolar = false,
            onChanged = { value ->
                if (!bassLocked) {
                    controller.updateTuningParam(selectedTuning.name, BE_TAG_BOOST, value.toString())
                }
            }
        )
        DaxSliderRow(
            label = stringResource(R.string.bass_enhancer_frequency),
            valueText = stringResource(R.string.bass_enhancer_frequency_value, cutoffHz),
            value = cutoffHz,
            minRaw = BE_CUTOFF_MIN_HZ,
            maxRaw = BE_CUTOFF_MAX_HZ,
            stepRaw = BE_CUTOFF_STEP_HZ,
            enabled = !bassLocked,
            bipolar = false,
            onChanged = { value ->
                if (!bassLocked) {
                    controller.updateTuningParam(selectedTuning.name, BE_TAG_CUTOFF, value.toString())
                }
            }
        )
        DaxSliderRow(
            label = stringResource(R.string.bass_enhancer_width),
            valueText = stringResource(
                R.string.bass_enhancer_width_value,
                String.format(Locale.US, "%.2f", widthRaw / 16f)
            ),
            value = widthRaw,
            minRaw = widthMinRaw,
            maxRaw = widthMaxRaw,
            stepRaw = 1,
            enabled = !bassLocked,
            bipolar = false,
            onChanged = { value ->
                if (!bassLocked) {
                    controller.updateTuningParam(selectedTuning.name, BE_TAG_WIDTH, value.toString())
                }
            }
        )

        Spacer(Modifier.height(2.dp))

        HorizontalDivider()

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .toggleable(
                    value = extractionEnabled,
                    enabled = !bassLocked,
                    role = Role.Switch
                ) { next ->
                    haptics.toggle(next)
                    controller.updateTuningParam(
                        selectedTuning.name, BE_TAG_EX_ENABLE, next.toString()
                    )
                }
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.bass_extraction_title),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = extractionEnabled,
                onCheckedChange = null,
                enabled = !bassLocked
            )
        }

        AnimatedVisibility(
            visible = extractionEnabled,
            enter = expandVertically(animationSpec = spatialSpec) +
                fadeIn(animationSpec = effectsSpec),
            exit = shrinkVertically(animationSpec = spatialSpec) +
                fadeOut(animationSpec = effectsSpec)
        ) {
            DaxSliderRow(
                label = stringResource(R.string.bass_extraction_cutoff),
                valueText = stringResource(R.string.bass_enhancer_frequency_value, extractionCutoffHz),
                value = extractionCutoffHz,
                minRaw = BE_EX_MIN_HZ,
                maxRaw = BE_EX_MAX_HZ,
                stepRaw = BE_CUTOFF_STEP_HZ,
                enabled = !bassLocked,
                bipolar = false,
                onChanged = { value ->
                    if (!bassLocked) {
                        controller.updateTuningParam(
                            selectedTuning.name, BE_TAG_EX_CUTOFF, value.toString()
                        )
                    }
                }
            )
        }
    }
}
