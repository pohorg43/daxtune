package com.daxtune.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.root.DolbySystemProperty
import com.daxtune.core.root.PropValueKind
import com.daxtune.core.root.PropVerificationStatus
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.components.ExpressiveConnectedToggleGroup
import com.daxtune.ui.components.ExpressiveLoadingIndicator
import com.daxtune.ui.components.ExpressiveSlider
import com.daxtune.ui.components.rememberDaxHaptics
import com.daxtune.ui.theme.DaxShapeTokens
import com.daxtune.ui.theme.DaxTextStyles
import kotlin.math.roundToInt

@Composable
fun DolbyPropsSection(controller: DaxTuneController) {
    LaunchedEffect(Unit) {
        if (controller.dolbyProps.isEmpty() && !controller.isScanningProps) {
            controller.scanDolbyProperties()
        }
    }

    var showInactive by rememberSaveable { mutableStateOf(false) }

    // Only the prop identity (name) is saveable; the DolbySystemProperty model object
    // itself stays transient and is re-read from controller.dolbyProps on restore.
    var editingPropName by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPropChange by rememberSaveable(
        stateSaver = Saver<Pair<String, String>?, List<String>>(
            save = { it?.let { p -> listOf(p.first, p.second) } },
            restore = { saved -> saved.takeIf { it.size >= 2 }?.let { it[0] to it[1] } }
        )
    ) { mutableStateOf<Pair<String, String>?>(null) }

    val applyOrWarn: (String, String) -> Unit = { key, value ->
        if (controller.env?.daxTuneModuleInstalled == true) {
            controller.setDolbyProperty(key, value, persistToModule = true)
        } else {
            pendingPropChange = key to value
        }
    }

    val allProps = controller.dolbyProps
    val activeProps = allProps.filter { it.status != PropVerificationStatus.UNVERIFIED_PLACEBO }
    val inactiveProps = allProps.filter { it.status == PropVerificationStatus.UNVERIFIED_PLACEBO }
    val displayed = if (showInactive) inactiveProps else activeProps

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Summary & Clickable Colored Status Pills
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = DaxShapeTokens.card,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.props_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.props_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (controller.isScanningProps) {
                        ExpressiveLoadingIndicator(size = 40.dp)
                    } else {
                        OutlinedButton(
                            onClick = { controller.scanDolbyProperties() },
                            shape = DaxShapeTokens.pill
                        ) {
                            Text(stringResource(R.string.props_scan))
                        }
                    }
                }

                // Connected Toggle Button Group (Active vs Inactive)
                ExpressiveConnectedToggleGroup(
                    options = listOf(
                        stringResource(R.string.props_verified_count, activeProps.size),
                        stringResource(R.string.props_inactive_count, inactiveProps.size)
                    ),
                    selectedIndex = if (showInactive) 1 else 0,
                    onSelected = { idx -> showInactive = idx == 1 },
                    height = 42.dp
                )
            }
        }

        if (showInactive && displayed.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = DaxShapeTokens.tile,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
                )
            ) {
                Text(
                    text = stringResource(R.string.props_inactive_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        if (controller.isScanningProps && allProps.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ExpressiveLoadingIndicator(size = 52.dp)
                Text(stringResource(R.string.props_scanning), style = MaterialTheme.typography.bodySmall)
            }
        } else if (displayed.isEmpty()) {
            Text(
                text = stringResource(R.string.props_empty_tab),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp)
            )
        } else {
            displayed.forEach { prop ->
                DolbyPropCard(
                    prop = prop,
                    onDirectValueChange = { newVal -> applyOrWarn(prop.name, newVal) },
                    onTapStringEdit = { editingPropName = prop.name }
                )
            }
        }
    }

    val target = editingPropName?.let { name -> allProps.firstOrNull { it.name == name } }
    if (target != null) {
        EditDolbyPropDialog(
            prop = target,
            onDismiss = { editingPropName = null },
            onSave = { newVal ->
                editingPropName = null
                applyOrWarn(target.name, newVal)
            }
        )
    }

    val pending = pendingPropChange
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { pendingPropChange = null },
            shape = MaterialTheme.shapes.extraLarge,
            title = {
                Text(
                    text = stringResource(R.string.commit_module_dialog_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.commit_module_dialog_body),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingPropChange = null
                        controller.setDolbyProperty(pending.first, pending.second, persistToModule = true)
                    },
                    shape = CircleShape
                ) {
                    Text(stringResource(R.string.commit_module_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingPropChange = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

private fun parseIntRange(hint: String): IntRange? {
    val m = Regex("(-?\\d+)\\s*[–\\-]\\s*(-?\\d+)").find(hint) ?: return null
    val a = m.groupValues[1].toIntOrNull() ?: return null
    val b = m.groupValues[2].toIntOrNull() ?: return null
    return if (b > a) a..b else null
}

@Composable
private fun DolbyPropCard(
    prop: DolbySystemProperty,
    onDirectValueChange: (String) -> Unit,
    onTapStringEdit: () -> Unit
) {
    val haptics = rememberDaxHaptics()
    val isInactive = prop.status == PropVerificationStatus.UNVERIFIED_PLACEBO
    val isBoolFlag = !isInactive && !prop.isReadOnly &&
        (prop.valueKind == PropValueKind.BOOL_ZERO_ONE || prop.valueKind == PropValueKind.BOOL_TRUE_FALSE)
    val intRange = if (!isInactive && prop.valueKind == PropValueKind.INT_RANGE) parseIntRange(prop.rangeHint) else null
    val isStringEditable = !isInactive && !isBoolFlag && intRange == null

    val boolChecked = when (prop.currentValue.lowercase()) {
        "1", "true" -> true
        else -> false
    }

    val currentInt = (prop.currentValue.toIntOrNull()
        ?: prop.persistedValue.toIntOrNull()
        ?: prop.defaultValue.toIntOrNull()
        ?: intRange?.first ?: 0)
    var sliderInt by remember(prop.name, currentInt) { mutableIntStateOf(currentInt) }

    val cardContent: @Composable () -> Unit = {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = prop.name,
                    style = DaxTextStyles.monoLabelLargeSemiBold,
                    modifier = Modifier.weight(1f)
                )
                when {
                    isBoolFlag -> {
                        Switch(
                            checked = boolChecked,
                            onCheckedChange = { enabled ->
                                haptics.toggle(enabled)
                                val nextVal = if (prop.valueKind == PropValueKind.BOOL_TRUE_FALSE) {
                                    if (enabled) "true" else "false"
                                } else {
                                    if (enabled) "1" else "0"
                                }
                                onDirectValueChange(nextVal)
                            }
                        )
                    }
                    intRange != null -> {
                        Surface(
                            shape = DaxShapeTokens.pill,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = sliderInt.toString(),
                                style = DaxTextStyles.numericLabelLargeBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }
                    else -> {
                        val badgeVal = prop.currentValue.ifBlank {
                            prop.defaultValue.ifBlank { stringResource(R.string.props_unset) }
                        }
                        Surface(
                            shape = DaxShapeTokens.pill,
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = badgeVal,
                                style = DaxTextStyles.monoLabelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // Inline Material 3 Expressive stepped slider directly on card for numeric ranges (no Edit button needed!)
            if (intRange != null) {
                val steps = (intRange.last - intRange.first - 1).coerceAtLeast(0)
                ExpressiveSlider(
                    value = sliderInt.coerceIn(intRange.first, intRange.last).toFloat(),
                    onValueChange = { f ->
                        val snapped = f.roundToInt().coerceIn(intRange.first, intRange.last)
                        if (snapped != sliderInt) {
                            sliderInt = snapped
                        }
                    },
                    onValueChangeFinished = {
                        val finalStr = sliderInt.toString()
                        if (finalStr != prop.currentValue.trim()) {
                            onDirectValueChange(finalStr)
                        }
                    },
                    valueRange = intRange.first.toFloat()..intRange.last.toFloat(),
                    steps = steps
                )
            }

            // Clean metadata chips
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = DaxShapeTokens.pill,
                    color = if (isInactive) MaterialTheme.colorScheme.surfaceContainerHighest
                    else MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = if (isInactive) stringResource(R.string.props_badge_inactive)
                        else stringResource(R.string.props_badge_verified),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isInactive) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
                if (prop.isReadOnly) {
                    Surface(
                        shape = DaxShapeTokens.pill,
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.props_badge_ro),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
                if (prop.rangeHint.isNotBlank() && !isBoolFlag) {
                    Surface(
                        shape = DaxShapeTokens.pill,
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.props_range_label, prop.rangeHint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
                prop.verifiedBinaries.take(2).forEach { bin ->
                    Surface(
                        shape = DaxShapeTokens.pill,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest
                    ) {
                        Text(
                            text = bin,
                            style = DaxTextStyles.monoLabelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (!isInactive && prop.persistedValue.isNotBlank()) {
                Text(
                    text = "system.prop = ${prop.persistedValue}",
                    style = DaxTextStyles.monoLabelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }

    if (isStringEditable) {
        Card(
            onClick = onTapStringEdit,
            modifier = Modifier.fillMaxWidth(),
            shape = DaxShapeTokens.compactCard,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
        ) {
            cardContent()
        }
    } else {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = DaxShapeTokens.compactCard,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
        ) {
            cardContent()
        }
    }
}

@Composable
private fun EditDolbyPropDialog(
    prop: DolbySystemProperty,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val valueFieldState = key(prop.name) {
        rememberTextFieldState(
            initialText = prop.persistedValue.ifBlank {
                prop.currentValue.ifBlank { prop.defaultValue }
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text(stringResource(R.string.props_edit_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = prop.name,
                    style = DaxTextStyles.monoLabelLarge
                )
                OutlinedTextField(
                    state = valueFieldState,
                    label = { Text(stringResource(R.string.props_value_label)) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    shape = DaxShapeTokens.field,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(valueFieldState.text.toString()) },
                shape = CircleShape
            ) {
                Text(stringResource(R.string.action_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
