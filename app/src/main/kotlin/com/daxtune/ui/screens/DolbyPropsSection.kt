package com.daxtune.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import com.daxtune.core.root.PropSubsystem
import com.daxtune.core.root.PropVerificationStatus
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.components.ExpressiveLoadingIndicator

private enum class PropFilterTab { AUDIO, VISION_ID, PLACEBO }

@Composable
fun DolbyPropsSection(controller: DaxTuneController) {
    LaunchedEffect(Unit) {
        if (controller.dolbyProps.isEmpty() && !controller.isScanningProps) {
            controller.scanDolbyProperties()
        }
    }

    var filterTab by remember { mutableStateOf(PropFilterTab.AUDIO) }
    var editingProp by remember { mutableStateOf<DolbySystemProperty?>(null) }

    val allProps = controller.dolbyProps
    val verifiedCount = allProps.count { it.status != PropVerificationStatus.UNVERIFIED_PLACEBO }
    val placeboCount = allProps.count { it.status == PropVerificationStatus.UNVERIFIED_PLACEBO }

    val filtered = when (filterTab) {
        PropFilterTab.AUDIO -> allProps.filter {
            it.status != PropVerificationStatus.UNVERIFIED_PLACEBO && it.subsystem == PropSubsystem.AUDIO_DAP
        }
        PropFilterTab.VISION_ID -> allProps.filter {
            it.status != PropVerificationStatus.UNVERIFIED_PLACEBO && it.subsystem != PropSubsystem.AUDIO_DAP
        }
        PropFilterTab.PLACEBO -> allProps.filter {
            it.status == PropVerificationStatus.UNVERIFIED_PLACEBO
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Summary Hero Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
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
                        ExpressiveLoadingIndicator(size = 38.dp)
                    } else {
                        OutlinedButton(
                            onClick = { controller.scanDolbyProperties() },
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(stringResource(R.string.props_scan))
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.props_verified_count, verifiedCount),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = stringResource(R.string.props_placebo_count, placeboCount),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                // Filter Tabs
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = filterTab == PropFilterTab.AUDIO,
                        onClick = { filterTab = PropFilterTab.AUDIO },
                        shape = RoundedCornerShape(50),
                        label = { Text(stringResource(R.string.props_tab_audio)) }
                    )
                    FilterChip(
                        selected = filterTab == PropFilterTab.VISION_ID,
                        onClick = { filterTab = PropFilterTab.VISION_ID },
                        shape = RoundedCornerShape(50),
                        label = { Text(stringResource(R.string.props_tab_vision)) }
                    )
                    FilterChip(
                        selected = filterTab == PropFilterTab.PLACEBO,
                        onClick = { filterTab = PropFilterTab.PLACEBO },
                        shape = RoundedCornerShape(50),
                        label = { Text("${stringResource(R.string.props_tab_placebo)} ($placeboCount)") }
                    )
                }
            }
        }

        if (filterTab == PropFilterTab.PLACEBO && filtered.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f))
            ) {
                Text(
                    text = stringResource(R.string.props_placebo_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        if (controller.isScanningProps && allProps.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ExpressiveLoadingIndicator(size = 48.dp)
                Text(stringResource(R.string.props_scanning), style = MaterialTheme.typography.bodySmall)
            }
        } else if (filtered.isEmpty()) {
            Text(
                text = stringResource(R.string.props_empty_tab),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp)
            )
        } else {
            filtered.forEach { prop ->
                DolbyPropCard(
                    prop = prop,
                    onEdit = { editingProp = prop }
                )
            }
        }
    }

    val target = editingProp
    if (target != null) {
        EditDolbyPropDialog(
            prop = target,
            onDismiss = { editingProp = null },
            onSave = { newVal, persist ->
                editingProp = null
                controller.setDolbyProperty(target.name, newVal, persist)
            }
        )
    }
}

@Composable
private fun DolbyPropCard(
    prop: DolbySystemProperty,
    onEdit: () -> Unit
) {
    val isPlacebo = prop.status == PropVerificationStatus.UNVERIFIED_PLACEBO
    val containerColor = if (isPlacebo) {
        MaterialTheme.colorScheme.surfaceContainerLowest
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(
            1.dp,
            if (isPlacebo) MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                if (!isPlacebo) {
                    TextButton(onClick = onEdit) {
                        Text(stringResource(R.string.action_edit))
                    }
                }
            }

            // Verification & ro.* badges
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val badgeBg = when (prop.status) {
                    PropVerificationStatus.VERIFIED_CODE_REF -> MaterialTheme.colorScheme.primaryContainer
                    PropVerificationStatus.VERIFIED_BINARY_STR -> MaterialTheme.colorScheme.secondaryContainer
                    PropVerificationStatus.UNVERIFIED_PLACEBO -> MaterialTheme.colorScheme.errorContainer
                }
                val badgeFg = when (prop.status) {
                    PropVerificationStatus.VERIFIED_CODE_REF -> MaterialTheme.colorScheme.onPrimaryContainer
                    PropVerificationStatus.VERIFIED_BINARY_STR -> MaterialTheme.colorScheme.onSecondaryContainer
                    PropVerificationStatus.UNVERIFIED_PLACEBO -> MaterialTheme.colorScheme.onErrorContainer
                }
                val badgeText = when (prop.status) {
                    PropVerificationStatus.VERIFIED_CODE_REF -> stringResource(R.string.props_badge_verified)
                    PropVerificationStatus.VERIFIED_BINARY_STR -> stringResource(R.string.props_badge_binary)
                    PropVerificationStatus.UNVERIFIED_PLACEBO -> stringResource(R.string.props_badge_placebo)
                }
                Surface(shape = RoundedCornerShape(50), color = badgeBg) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
                if (prop.isReadOnly) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.props_badge_ro),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
                prop.verifiedBinaries.take(3).forEach { bin ->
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

            // Live & persisted value line
            val displayVal = prop.currentValue.ifBlank { stringResource(R.string.props_unset) }
            val persistedPart = if (prop.persistedValue.isNotBlank()) "  •  system.prop=${prop.persistedValue}" else ""
            Text(
                text = "= $displayVal$persistedPart",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = if (prop.currentValue.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.primary
            )

            if (prop.note.isNotBlank()) {
                Text(
                    text = prop.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isPlacebo) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun EditDolbyPropDialog(
    prop: DolbySystemProperty,
    onDismiss: () -> Unit,
    onSave: (String, Boolean) -> Unit
) {
    var valueText by remember(prop.name) {
        mutableStateOf(prop.persistedValue.ifBlank { prop.currentValue })
    }
    var persist by remember(prop.name) {
        mutableStateOf(prop.isReadOnly || prop.persistedValue.isNotBlank())
    }

    val quickPresets: List<String> = when {
        prop.name == "vendor.dolby.dap.param.tee" -> listOf("0", "1", "2", "3")
        prop.name.contains("loglevel") -> listOf("0", "1", "2", "3", "4", "6")
        prop.name.contains("metadata.log") || prop.name.contains("pcm_dump") ||
            prop.name.contains("enable") || prop.name.contains("dump") -> listOf("0", "1")
        else -> emptyList()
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
                if (prop.note.isNotBlank()) {
                    Text(
                        text = prop.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (quickPresets.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickPresets.forEach { preset ->
                            FilterChip(
                                selected = valueText == preset,
                                onClick = { valueText = preset },
                                shape = RoundedCornerShape(50),
                                label = { Text(preset) }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = valueText,
                    onValueChange = { valueText = it },
                    label = { Text(stringResource(R.string.props_value_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.props_persist_label),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.props_persist_module_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = persist, onCheckedChange = { persist = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(valueText, persist) },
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
