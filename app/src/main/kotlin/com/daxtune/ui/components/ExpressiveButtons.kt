package com.daxtune.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class ExpressiveButtonStyle {
    FILLED,
    TONAL,
    OUTLINED,
    OUTLINED_ERROR
}

data class ExpressiveActionItem(
    val label: String,
    val style: ExpressiveButtonStyle = ExpressiveButtonStyle.FILLED,
    val enabled: Boolean = true,
    val isDestructive: Boolean = false,
    val weight: Float = 1f,
    val onClick: () -> Unit
)

/**
 * Official Material 3 Expressive ButtonGroup (`material3:1.6.0-alpha02`):
 * pressing any button smoothly stretches it horizontally with spring physics while squeezing
 * adjacent sibling buttons (`animateWidth(interactionSource)` + `ButtonDefaults.shapes()`).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveActionButtonGroup(
    items: List<ExpressiveActionItem>,
    modifier: Modifier = Modifier,
    height: Dp = 46.dp,
    expandedRatio: Float = ButtonGroupDefaults.ExpandedRatio,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding
) {
    if (items.isEmpty()) return
    val haptics = rememberDaxHaptics()

    ButtonGroup(
        overflowIndicator = {},
        modifier = modifier.fillMaxWidth(),
        expandedRatio = expandedRatio,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { item ->
            customItem(
                buttonGroupContent = {
                    val interactionSource = remember { MutableInteractionSource() }
                    val itemModifier = Modifier
                        .weight(item.weight)
                        .height(height)
                        .animateWidth(interactionSource)
                    val onPress: () -> Unit = {
                        if (item.isDestructive) haptics.reset() else haptics.click()
                        item.onClick()
                    }
                    when (item.style) {
                        ExpressiveButtonStyle.FILLED -> {
                            Button(
                                onClick = onPress,
                                shapes = ButtonDefaults.shapes(),
                                enabled = item.enabled,
                                contentPadding = contentPadding,
                                interactionSource = interactionSource,
                                modifier = itemModifier
                            ) {
                                Text(
                                    text = item.label,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        ExpressiveButtonStyle.TONAL -> {
                            FilledTonalButton(
                                onClick = onPress,
                                shapes = ButtonDefaults.shapes(),
                                enabled = item.enabled,
                                contentPadding = contentPadding,
                                interactionSource = interactionSource,
                                modifier = itemModifier
                            ) {
                                Text(
                                    text = item.label,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        ExpressiveButtonStyle.OUTLINED -> {
                            OutlinedButton(
                                onClick = onPress,
                                shapes = ButtonDefaults.shapes(),
                                enabled = item.enabled,
                                contentPadding = contentPadding,
                                interactionSource = interactionSource,
                                modifier = itemModifier
                            ) {
                                Text(
                                    text = item.label,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        ExpressiveButtonStyle.OUTLINED_ERROR -> {
                            OutlinedButton(
                                onClick = onPress,
                                shapes = ButtonDefaults.shapes(),
                                enabled = item.enabled,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.error.copy(alpha = if (item.enabled) 0.55f else 0.25f)
                                ),
                                contentPadding = contentPadding,
                                interactionSource = interactionSource,
                                modifier = itemModifier
                            ) {
                                Text(
                                    text = item.label,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                },
                menuContent = {}
            )
        }
    }
}

/**
 * Official Material 3 Expressive Connected Toggle Button Group (`material3:1.6.0-alpha02`):
 * combines connected leading/middle/trailing morphing shapes (`ButtonGroupDefaults`)
 * with expressive horizontal stretch-and-squeeze press feedback and taptic ticks.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveConnectedToggleGroup(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
    fillWidth: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    enabled: Boolean = true
) {
    if (options.isEmpty()) return
    val haptics = rememberDaxHaptics()

    ButtonGroup(
        overflowIndicator = {},
        modifier = if (fillWidth) modifier.fillMaxWidth() else modifier,
        expandedRatio = 0.08f,
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        options.forEachIndexed { index, label ->
            customItem(
                buttonGroupContent = {
                    val interactionSource = remember { MutableInteractionSource() }
                    val isSelected = index == selectedIndex
                    val shapes = when {
                        options.size == 1 -> ToggleButtonDefaults.shapesFor(height)
                        index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    }
                    val itemModifier = if (fillWidth) {
                        Modifier.weight(1f).height(height).animateWidth(interactionSource)
                    } else {
                        Modifier.height(height).animateWidth(interactionSource)
                    }
                    FilledTonalToggleButton(
                        checked = isSelected,
                        onCheckedChange = {
                            if (enabled && !isSelected) {
                                haptics.click()
                                onSelected(index)
                            }
                        },
                        enabled = enabled,
                        shapes = shapes,
                        contentPadding = contentPadding,
                        interactionSource = interactionSource,
                        modifier = itemModifier
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                menuContent = {}
            )
        }
    }
}
