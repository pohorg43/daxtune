package com.daxtune.ui.screens

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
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
import com.daxtune.BuildConfig
import com.daxtune.R
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.components.rememberDaxHaptics
import com.daxtune.ui.theme.ThemeMode

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(controller: DaxTuneController) {
    val haptics = rememberDaxHaptics()
    var showExpertDialog by remember { mutableStateOf(false) }

    if (showExpertDialog) {
        AlertDialog(
            onDismissRequest = { showExpertDialog = false },
            shape = RoundedCornerShape(28.dp),
            title = { Text(stringResource(R.string.expert_dialog_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.expert_dialog_body)) },
            confirmButton = {
                TextButton(onClick = {
                    controller.expertModeUnlocked = true
                    showExpertDialog = false
                }) {
                    Text(stringResource(R.string.expert_dialog_confirm), color = MaterialTheme.colorScheme.error)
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
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Appearance Card
        ExpressiveSettingsCard(title = stringResource(R.string.settings_appearance)) {
            val currentThemeLabel = when (controller.themeMode) {
                ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                ThemeMode.DARK -> stringResource(R.string.theme_dark)
            }
            val nextTheme = when (controller.themeMode) {
                ThemeMode.SYSTEM -> ThemeMode.LIGHT
                ThemeMode.LIGHT -> ThemeMode.DARK
                ThemeMode.DARK -> ThemeMode.SYSTEM
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.settings_theme),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f).padding(end = 12.dp)
                )
                FilledTonalButton(
                    onClick = {
                        haptics.click()
                        controller.updateThemeMode(nextTheme)
                    },
                    modifier = Modifier.height(38.dp),
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
                ) {
                    Text(
                        text = currentThemeLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                HorizontalDivider()
                SettingsToggleRow(
                    title = stringResource(R.string.settings_dynamic_color),
                    subtitle = stringResource(R.string.settings_dynamic_color_desc),
                    checked = controller.useDynamicColor,
                    onCheckedChange = { controller.updateDynamicColor(it) }
                )
            }
        }

        // Audio & Behavior Card
        ExpressiveSettingsCard(title = stringResource(R.string.settings_behavior)) {
            SettingsToggleRow(
                title = stringResource(R.string.live_preview_title),
                subtitle = stringResource(R.string.settings_live_default_desc),
                checked = controller.livePreviewEnabled,
                onCheckedChange = { controller.updateLivePreviewDefault(it) }
            )
            HorizontalDivider()
            SettingsToggleRow(
                title = stringResource(R.string.settings_auto_route),
                subtitle = stringResource(R.string.settings_auto_route_desc),
                checked = controller.autoFollowRoute,
                onCheckedChange = { controller.updateAutoFollowRoute(it) }
            )
            HorizontalDivider()
            SettingsToggleRow(
                title = stringResource(R.string.settings_haptics),
                subtitle = stringResource(R.string.settings_haptics_desc),
                checked = controller.hapticFeedbackEnabled,
                onCheckedChange = { controller.updateHapticFeedback(it) }
            )
            HorizontalDivider()
            SettingsToggleRow(
                title = stringResource(R.string.settings_unused_profiles),
                subtitle = stringResource(R.string.settings_unused_profiles_desc),
                checked = controller.showUnusedProfiles,
                onCheckedChange = { controller.updateShowUnusedProfiles(it) }
            )
        }

        // Hardware Safety & Overlay Card
        ExpressiveSettingsCard(title = stringResource(R.string.settings_safety)) {
            val mod = controller.env?.externalMod
            val hasExternalMod = mod?.isExternalMod == true && controller.oemStockXmlRaw != null
            SettingsToggleRow(
                title = stringResource(R.string.settings_use_mod_xml),
                subtitle = when {
                    !hasExternalMod -> stringResource(R.string.settings_use_mod_xml_none)
                    !controller.useOemStockAsBase -> stringResource(
                        R.string.settings_use_mod_xml_on,
                        mod.moduleId.ifBlank { "Mod" }
                    )
                    else -> stringResource(R.string.settings_use_mod_xml_off)
                },
                checked = hasExternalMod && !controller.useOemStockAsBase,
                enabled = hasExternalMod,
                onCheckedChange = { useMod -> controller.switchBaseLayer(useOemStock = !useMod) }
            )
            HorizontalDivider()
            SettingsToggleRow(
                title = stringResource(R.string.expert_mode_title),
                subtitle = stringResource(R.string.expert_mode_desc),
                checked = controller.expertModeUnlocked,
                onCheckedChange = { want ->
                    if (want) showExpertDialog = true
                    else controller.expertModeUnlocked = false
                }
            )
            if (controller.env?.daxTuneModuleInstalled == true) {
                HorizontalDivider()
                OutlinedButton(
                    onClick = {
                        haptics.reset()
                        controller.removeSystemlessOverlay()
                    },
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.action_remove_overlay))
                }
            }
        }

        // About Card
        ExpressiveSettingsCard(title = stringResource(R.string.settings_about)) {
            Text(
                text = "DaxTune v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(R.string.settings_about_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "GPL-3.0",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun ExpressiveSettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    val haptics = rememberDaxHaptics()
    val contentAlpha = if (enabled) 1f else 0.45f
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha)
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha)
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = {
                haptics.toggle(it)
                onCheckedChange(it)
            }
        )
    }
}
