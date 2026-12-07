package com.daxtune.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.daxtune.core.root.ConfigSourceType
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.components.ExpressiveActionButtonGroup
import com.daxtune.ui.components.ExpressiveActionItem
import com.daxtune.ui.components.ExpressiveButtonStyle
import com.daxtune.ui.components.rememberDaxHaptics

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DashboardScreen(controller: DaxTuneController) {
    val haptics = rememberDaxHaptics()
    val env = controller.env
    val workDoc = controller.workingDocument
    val diffCount = controller.currentDiff.entries.size
    var showDiagnostics by remember { mutableStateOf(false) }
    var showFirstModuleWarning by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Material 3 Expressive Hero Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = env?.daxVersion ?: stringResource(R.string.status_probing),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    if (env != null) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = if (env.daxTuneModuleInstalled) stringResource(R.string.overlay_active)
                                else stringResource(R.string.overlay_inactive),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                if (env != null) {
                    val activeProfName = workDoc?.profiles
                        ?.firstOrNull { it.id == controller.selectedProfileId }?.name
                        ?: "#${controller.selectedProfileId}"
                    Text(
                        text = "${controller.detectedRouteLabel}  •  $activeProfName",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = env.halInfo,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                    Text(
                        text = stringResource(R.string.dashboard_pending_only, diffCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                    )
                }
            }
        }

        // Master Dolby Processing Toggle Card (hardware-clean EFFECT_PARAM_SET_BYPASS)
        if (env != null) {
            val masterOn = controller.dolbyProcessingEnabled
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (masterOn) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow
                ),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (masterOn) MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.dolby_master_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (masterOn) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (masterOn) stringResource(R.string.dolby_master_on)
                            else stringResource(R.string.dolby_master_off),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (masterOn) MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = masterOn,
                        enabled = !controller.isTogglingDolby,
                        onCheckedChange = {
                            haptics.toggle(it)
                            controller.toggleDolbyProcessing(it)
                        }
                    )
                }
            }
        }

        // Primary Expressive ButtonGroup Actions (horizontal stretch & squeeze feedback on press!)
        AnimatedVisibility(
            visible = diffCount > 0 || env?.daxTuneModuleInstalled == true,
            enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
            exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut()
        ) {
            ExpressiveActionButtonGroup(
                items = listOf(
                    ExpressiveActionItem(
                        label = stringResource(R.string.action_commit),
                        style = ExpressiveButtonStyle.FILLED,
                        onClick = {
                            if (env?.daxTuneModuleInstalled == true) {
                                controller.commitSystemless()
                            } else {
                                showFirstModuleWarning = true
                            }
                        }
                    ),
                    ExpressiveActionItem(
                        label = stringResource(R.string.action_panic_restore),
                        style = ExpressiveButtonStyle.OUTLINED_ERROR,
                        isDestructive = true,
                        onClick = { controller.panicRestoreLive() }
                    )
                ),
                height = 48.dp
            )
        }

        if (showFirstModuleWarning) {
            AlertDialog(
                onDismissRequest = { showFirstModuleWarning = false },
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
                            showFirstModuleWarning = false
                            controller.commitSystemless()
                        },
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(stringResource(R.string.commit_module_dialog_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showFirstModuleWarning = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        // Conflict Alert if another module overrode DaxTune's commit
        if (env?.externalMod?.conflictWithDaxTune == true) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.conflict_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = stringResource(
                            R.string.conflict_body,
                            env.externalMod.moduleId.ifBlank { "unknown" },
                            env.externalMod.sourcePath
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        // Integrated Dolby Stack Diagnostics (with external module info, without noise)
        if (env != null) {
            val mod = env.externalMod
            val sourceLabel = when (mod.sourceType) {
                ConfigSourceType.OEM_STOCK -> stringResource(R.string.base_oem_stock)
                ConfigSourceType.DAXTUNE_OVERLAY -> "DaxTune Overlay (zz_daxtune_overlay)"
                ConfigSourceType.BIND_MOUNT -> "${mod.moduleId} (bind-mount)"
                ConfigSourceType.OVERLAYFS -> "${mod.moduleId} (OverlayFS)"
                ConfigSourceType.NOMOUNT_OR_HIDDEN -> "${mod.moduleId} (NoMount / VFS)"
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.inspector_env_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        TextButton(onClick = {
                            haptics.click()
                            showDiagnostics = !showDiagnostics
                        }) {
                            Text(
                                if (showDiagnostics) stringResource(R.string.action_collapse)
                                else stringResource(R.string.action_expand)
                            )
                        }
                    }

                    DiagLine(stringResource(R.string.diag_active_xml), env.activeXmlPath.ifBlank { "not found" })
                    DiagLine(stringResource(R.string.diag_xml_source), sourceLabel)

                    AnimatedVisibility(
                        visible = showDiagnostics,
                        enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
                        exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            HorizontalDivider()
                            DiagLine("RootService", "UID=${env.rootUid}, PID=${env.rootPid} (${env.selinuxContext})")
                            if (mod.isExternalMod && mod.sourcePath.isNotBlank()) {
                                DiagLine("Module Source", mod.sourcePath)
                            }
                            if (env.spatializerXmlPath.isNotBlank()) {
                                DiagLine("Spatializer XML", env.spatializerXmlPath)
                            }

                            // Raw XML Tuning Inspector when Expert Mode unlocked
                            if (controller.expertModeUnlocked && workDoc != null) {
                                val tuning = workDoc.tunings.firstOrNull { it.name == controller.selectedTuningName }
                                if (tuning != null) {
                                    HorizontalDivider()
                                    Text(
                                        text = "Raw Tuning Inspector (${tuning.name})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    tuning.params.values.forEach { entry ->
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(entry.tag, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                                            Text(
                                                entry.value.take(28),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        OutlinedButton(
            onClick = {
                haptics.click()
                controller.refreshAll()
            },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.action_refresh))
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun DiagLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
    }
}
