package com.daxtune.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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

@Composable
fun DashboardScreen(controller: DaxTuneController) {
    val env = controller.env
    val diffCount = controller.currentDiff.entries.size
    var showExpertDialog by remember { mutableStateOf(false) }

    if (showExpertDialog) {
        AlertDialog(
            onDismissRequest = { showExpertDialog = false },
            title = { Text(stringResource(R.string.expert_dialog_title)) },
            text = { Text(stringResource(R.string.expert_dialog_body)) },
            confirmButton = {
                TextButton(onClick = {
                    controller.expertModeUnlocked = true
                    showExpertDialog = false
                }) {
                    Text(stringResource(R.string.expert_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showExpertDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Status & Root banner
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = env?.daxVersion ?: stringResource(R.string.status_probing),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                if (env != null) {
                    Text(
                        text = env.halInfo,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                    val activeProfName = controller.workingDocument?.profiles
                        ?.firstOrNull { it.id == controller.selectedProfileId }?.name
                        ?: "#${controller.selectedProfileId}"
                    Text(
                        text = "${controller.detectedRouteLabel} • $activeProfName",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = stringResource(
                            R.string.dashboard_pending_changes,
                            diffCount,
                            if (env.daxTuneModuleInstalled) stringResource(R.string.overlay_active)
                            else stringResource(R.string.overlay_inactive)
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        // Conflict Alert if another module overrode DaxTune's commit
        if (env?.externalMod?.conflictWithDaxTune == true) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.conflict_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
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

        // External Mod & Layer Selection Card (e.g. NLSound)
        if (env != null) {
            val mod = env.externalMod
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.label_config_layer),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    val sourceLabel = when (mod.sourceType) {
                        ConfigSourceType.OEM_STOCK -> stringResource(R.string.base_oem_stock)
                        ConfigSourceType.DAXTUNE_OVERLAY -> "DaxTune Overlay (zz_daxtune_overlay)"
                        ConfigSourceType.BIND_MOUNT -> "${mod.moduleId} (bind-mount)"
                        ConfigSourceType.OVERLAYFS -> "${mod.moduleId} (OverlayFS)"
                        ConfigSourceType.NOMOUNT_OR_HIDDEN -> "${mod.moduleId} (NoMount / VFS)"
                    }
                    Text(
                        text = sourceLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace
                    )
                    if (mod.isExternalMod && controller.oemStockXmlRaw != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !controller.useOemStockAsBase,
                                onClick = { controller.switchBaseLayer(false) },
                                label = { Text(stringResource(R.string.layer_on_top_of, mod.moduleId.ifBlank { "Mod" })) }
                            )
                            FilterChip(
                                selected = controller.useOemStockAsBase,
                                onClick = { controller.switchBaseLayer(true) },
                                label = { Text(stringResource(R.string.layer_pure_oem)) }
                            )
                        }
                    }
                    HorizontalDivider()
                    Text(
                        text = if (env.goldenBackupExists) {
                            stringResource(R.string.golden_backup_ready)
                        } else {
                            stringResource(R.string.golden_backup_pending)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Primary Actions: Commit & Panic Restore
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = { controller.commitSystemless() },
                enabled = diffCount > 0 || env?.daxTuneModuleInstalled == true,
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.action_commit))
            }
            OutlinedButton(
                onClick = { controller.panicRestoreLive() },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.action_panic_restore))
            }
        }

        // Safety Tier Switch: Standard vs Expert / Hardware Risk
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.expert_mode_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = stringResource(R.string.expert_mode_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = controller.expertModeUnlocked,
                    onCheckedChange = { wantEnable ->
                        if (wantEnable) showExpertDialog = true
                        else controller.expertModeUnlocked = false
                    }
                )
            }
        }

        OutlinedButton(
            onClick = { controller.refreshAll() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.action_refresh))
        }
        Spacer(Modifier.height(8.dp))
    }
}
