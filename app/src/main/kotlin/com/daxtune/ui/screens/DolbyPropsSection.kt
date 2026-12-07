package com.daxtune.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.daxtune.core.root.DolbySystemProperty
import com.daxtune.core.root.PropValueKind
import com.daxtune.core.root.PropVerificationStatus
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.components.ExpressiveLoadingIndicator
import com.daxtune.ui.components.ExpressiveSlider
import kotlin.math.roundToInt

@Composable
fun DolbyPropsSection(controller: DaxTuneController) {
    LaunchedEffect(Unit) {
        if (controller.dolbyProps.isEmpty() && !controller.isScanningProps) {
            controller.scanDolbyProperties()
        }
    }

    var showInactive by remember { mutableStateOf(false) }
    var editingProp by remember { mutableStateOf<DolbySystemProperty?>(null) }
    var pendingPropChange by remember { mutableStateOf<Pair<String, String>?>(null) }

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
            shape = RoundedCornerShape(26.dp),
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
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(stringResource(R.string.props_scan))
                        }
                    }
                }

                // Directly clickable colored filter pills (Active vs Inactive)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        onClick = { showInactive = false },
                        shape = RoundedCornerShape(50),
                        color = if (!showInactive) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = if (!showInactive) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                        else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = stringResource(R.string.props_verified_count, activeProps.size),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (!showInactive) FontWeight.Bold else FontWeight.Medium,
                            color = if (!showInactive) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }

                    Surface(
                        onClick = { showInactive = true },
                        shape = RoundedCornerShape(50),
                        color = if (showInactive) MaterialTheme.colorScheme.tertiaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = if (showInactive) BorderStroke(1.5.dp, MaterialTheme.colorScheme.tertiary)
                        else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = stringResource(R.string.props_inactive_count, inactiveProps.size),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (showInactive) FontWeight.Bold else FontWeight.Medium,
                            color = if (showInactive) MaterialTheme.colorScheme.onTertiaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }

        if (showInactive && displayed.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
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
                    onTapStringEdit = { editingProp = prop }
                )
            }
        }
    }

    val target = editingProp
    if (target != null) {
        EditDolbyPropDialog(
            prop = target,
            onDismiss = { editingProp = null },
            onSave = { newVal ->
                editingProp = null
                applyOrWarn(target.name, newVal)
            }
        )
    }

    val pending = pendingPropChange
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { pendingPropChange = null },
            shape = RoundedCornerShape(28.dp),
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
                    shape = RoundedCornerShape(50)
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = prop.name,
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                when {
                    isBoolFlag -> {
                        Switch(
                            checked = boolChecked,
                            onCheckedChange = { enabled ->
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
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = sliderInt.toString(),
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }
                    isStringEditable -> {
                        val badgeVal = prop.currentValue.ifBlank {
                            prop.defaultValue.ifBlank { stringResource(R.string.props_unset) }
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = badgeVal,
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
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
                            onDirectValueChange(snapped.toString())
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
                    shape = RoundedCornerShape(50),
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
                        shape = RoundedCornerShape(50),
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
                        shape = RoundedCornerShape(50),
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
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest
                    ) {
                        Text(
                            text = bin,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (isInactive) {
                val valText = prop.currentValue.ifBlank { stringResource(R.string.props_unset) }
                Text(
                    text = "= $valText",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (prop.persistedValue.isNotBlank()) {
                Text(
                    text = "system.prop = ${prop.persistedValue}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            val localizedNote = resolveLocalizedPropNote(prop.note)
            if (localizedNote.isNotBlank()) {
                Text(
                    text = localizedNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (isStringEditable) {
        Card(
            onClick = onTapStringEdit,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
        ) {
            cardContent()
        }
    } else {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isInactive) MaterialTheme.colorScheme.surfaceContainerLowest
                else MaterialTheme.colorScheme.surfaceContainerLow
            ),
            border = BorderStroke(
                1.dp,
                if (isInactive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
            )
        ) {
            cardContent()
        }
    }
}

@Composable
private fun resolveLocalizedPropNote(code: String): String = when (code) {
    "note_tee" -> stringResource(R.string.prop_note_tee)
    "note_mi_log" -> stringResource(R.string.prop_note_mi_log)
    "note_pcm_dump" -> stringResource(R.string.prop_note_pcm_dump)
    "note_loglevel" -> stringResource(R.string.prop_note_loglevel)
    "note_oem_id" -> stringResource(R.string.prop_note_oem_id)
    "note_factory_info" -> stringResource(R.string.prop_note_factory_info)
    "note_amlogic" -> stringResource(R.string.prop_note_amlogic)
    "note_legacy_ds2" -> stringResource(R.string.prop_note_legacy_ds2)
    "note_legacy_fade" -> stringResource(R.string.prop_note_legacy_fade)
    "note_legacy_profile" -> stringResource(R.string.prop_note_legacy_profile)
    "note_legacy_dax2" -> stringResource(R.string.prop_note_legacy_dax2)
    "note_unused_generic" -> stringResource(R.string.prop_note_unused_generic)
    else -> code
}

@Composable
private fun EditDolbyPropDialog(
    prop: DolbySystemProperty,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var valueText by remember(prop.name) {
        mutableStateOf(prop.persistedValue.ifBlank { prop.currentValue.ifBlank { prop.defaultValue } })
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(stringResource(R.string.props_edit_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = prop.name,
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace
                )
                val localizedNote = resolveLocalizedPropNote(prop.note)
                if (localizedNote.isNotBlank()) {
                    Text(
                        text = localizedNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                @Suppress("DEPRECATION")
                OutlinedTextField(
                    value = valueText,
                    onValueChange = { valueText = it },
                    label = { Text(stringResource(R.string.props_value_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(valueText) },
                shape = RoundedCornerShape(50)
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
