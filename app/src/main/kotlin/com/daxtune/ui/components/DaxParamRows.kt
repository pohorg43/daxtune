package com.daxtune.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daxtune.ui.theme.DaxTextStyles
import kotlin.math.roundToInt

/** Shared integer parameter row; ExpressiveSlider owns gesture feedback and magnetic physics. */
@Composable
fun DaxSliderRow(
    label: String,
    valueText: String,
    value: Int,
    minRaw: Int,
    maxRaw: Int,
    stepRaw: Int = 1,
    enabled: Boolean = true,
    bipolar: Boolean? = null,
    onChanged: (Int) -> Unit
) {
    val step = stepRaw.coerceAtLeast(1)
    val stepCount = (maxRaw - minRaw) / step
    val steps = if (stepCount in 2..16) stepCount - 1 else 0

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueText,
                style = DaxTextStyles.numericLabelMedium,
                maxLines = 1,
                softWrap = false
            )
        }
        ExpressiveSlider(
            value = value.coerceIn(minRaw, maxRaw).toFloat(),
            onValueChange = { raw ->
                if (enabled) {
                    val bounded = raw.coerceIn(minRaw.toFloat(), maxRaw.toFloat())
                    val snapped = when {
                        bounded <= minRaw -> minRaw
                        bounded >= maxRaw -> maxRaw
                        else -> (minRaw + ((bounded - minRaw) / step).roundToInt() * step)
                            .coerceIn(minRaw, maxRaw)
                    }
                    if (snapped != value) onChanged(snapped)
                }
            },
            valueRange = minRaw.toFloat()..maxRaw.toFloat(),
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            steps = steps,
            bipolar = bipolar
        )
    }
}

/** Fine values remain inspectable while the contained parameter controls are locked. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DaxFineValuesSection(
    title: String,
    showLabel: String,
    hideLabel: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val haptics = rememberDaxHaptics()
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntSize>()
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .clickable(role = Role.Button) {
                    haptics.click()
                    onToggle()
                }
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (expanded) hideLabel else showLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = spatialSpec) + fadeIn(animationSpec = effectsSpec),
            exit = shrinkVertically(animationSpec = spatialSpec) + fadeOut(animationSpec = effectsSpec)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )
        }
    }
}
