package com.daxtune.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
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

    val masterOn = controller.dolbyProcessingEnabled
    val heroContainer by animateColorAsState(
        targetValue = if (masterOn) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "heroContainer"
    )
    val heroContent by animateColorAsState(
        targetValue = if (masterOn) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurface,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "heroContent"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Unified M3 Expressive Hero Card with integrated Master Dolby Switch
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = heroContainer)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "Dolby Atmos",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = heroContent
                        )
                        Text(
                            text = if (masterOn) stringResource(R.string.dolby_master_on)
                            else stringResource(R.string.dolby_master_off),
                            style = MaterialTheme.typography.bodySmall,
                            color = heroContent.copy(alpha = 0.85f)
                        )
                    }
                    if (env != null) {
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
                if (env != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = heroContent.copy(alpha = 0.10f)
                        ) {
                            Text(
                                text = env.daxVersion,
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = heroContent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp)
                            )
                        }
                        if (env.customBinaryModId.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Text(
                                    text = stringResource(R.string.badge_custom_dolby, env.customBinaryModId),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Expressive 2-Column Bento Status Grid (Audio Output & Profile | DaxTune Module & Edits)
        if (env != null) {
            val rawProfName = workDoc?.profiles
                ?.firstOrNull { it.id == controller.selectedProfileId }?.name
                ?: "#${controller.selectedProfileId}"
            val localizedProf = localizedDashboardProfileName(rawProfName)
            val routeDisplay = if (controller.detectedRouteLabel.equals("Speaker", ignoreCase = true)) {
                stringResource(R.string.endpoint_speaker)
            } else {
                controller.detectedRouteLabel
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Bento Card A: Audio Output & Active Profile
                Card(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.bento_audio_output),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = routeDisplay,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.bento_profile_prefix, localizedProf),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Bento Card B: DaxTune Systemless Module & Pending Edits (zero ambiguity!)
                Card(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.bento_module_title),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (env.daxTuneModuleInstalled) stringResource(R.string.overlay_active)
                            else stringResource(R.string.overlay_inactive),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (env.daxTuneModuleInstalled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val editSubtitle = when {
                            diffCount > 0 -> stringResource(R.string.dashboard_pending_only, diffCount)
                            env.daxTuneModuleInstalled -> stringResource(R.string.bento_up_to_date)
                            else -> stringResource(R.string.bento_live_only)
                        }
                        Text(
                            text = editSubtitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (diffCount > 0) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (diffCount > 0) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 3. Primary Expressive ButtonGroup Actions (horizontal stretch & squeeze on press!)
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
                            haptics.click()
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

        // 4. Conflict Alert if another module overrode DaxTune's commit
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

        // 5. Sleek Dolby Stack Diagnostics Card (with Refresh & Expand cleanly in header)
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
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(onClick = {
                                haptics.click()
                                controller.refreshAll()
                            }) {
                                Text(stringResource(R.string.action_refresh))
                            }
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
                    }

                    DiagLine(stringResource(R.string.diag_xml_source), sourceLabel)
                    DiagLine(stringResource(R.string.diag_active_xml), env.activeXmlPath.ifBlank { "not found" })

                    AnimatedVisibility(
                        visible = showDiagnostics,
                        enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
                        exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            HorizontalDivider()
                            if (env.dapCoreVersion.isNotBlank()) {
                                DiagLine(stringResource(R.string.diag_dsp_core), env.dapCoreVersion)
                            }
                            if (env.xmlFormatVersion.isNotBlank()) {
                                val fmtText = if (env.xmlToolVersion.isNotBlank()) {
                                    "${env.xmlFormatVersion} (Tool ${env.xmlToolVersion})"
                                } else {
                                    env.xmlFormatVersion
                                }
                                DiagLine(stringResource(R.string.diag_xml_format), fmtText)
                            }
                            if (env.customBinaryModId.isNotBlank()) {
                                DiagLine(stringResource(R.string.diag_custom_binaries), env.customBinaryModId)
                            }
                            if (env.oemPropVersion.isNotBlank()) {
                                val propText = if (env.customBinaryModId.isNotBlank()) {
                                    "${env.oemPropVersion} (${stringResource(R.string.diag_rom_prop_ignored)})"
                                } else {
                                    env.oemPropVersion
                                }
                                DiagLine(stringResource(R.string.diag_rom_prop), propText)
                            }
                            DiagLine(stringResource(R.string.diag_hal_service), env.halInfo)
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

        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun localizedDashboardProfileName(rawName: String): String {
    val key = rawName.lowercase()
    return when {
        key.contains("dynamic") || key.contains("smart") -> stringResource(R.string.profile_dynamic)
        key.contains("movie") -> stringResource(R.string.profile_movie)
        key.contains("music") -> stringResource(R.string.profile_music)
        key.contains("game") -> stringResource(R.string.profile_game)
        key.contains("voice") -> stringResource(R.string.profile_voice)
        else -> rawName
    }
}

@Composable
private fun DiagLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
    }
}
