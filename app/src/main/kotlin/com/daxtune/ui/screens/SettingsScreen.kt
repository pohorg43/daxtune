package com.daxtune.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.daxtune.BuildConfig
import com.daxtune.R
import com.daxtune.state.DaxTuneController
import com.daxtune.state.PredictiveBackStyle
import com.daxtune.ui.components.DaxIcons
import com.daxtune.ui.components.DaxSectionCard
import com.daxtune.ui.components.ExpressiveConnectedToggleGroup
import com.daxtune.ui.components.rememberDaxHaptics
import com.daxtune.ui.theme.DaxDimens
import com.daxtune.ui.theme.DaxShapeTokens
import com.daxtune.ui.theme.LocalDaxAdaptiveLayout
import com.daxtune.ui.theme.ThemeMode

private val SettingsRowInset = 8.dp
private const val DAXTUNE_GITHUB_URL = "https://github.com/pohorg43/daxtune"
private const val NLSOUND_TELEGRAM_URL = "https://t.me/nlsound_team"

@Composable
fun SettingsScreen(controller: DaxTuneController) {
    val haptics = rememberDaxHaptics()
    var showExpertDialog by rememberSaveable { mutableStateOf(false) }
    var showRemoveOverlayDialog by rememberSaveable { mutableStateOf(false) }

    if (showExpertDialog) {
        AlertDialog(
            onDismissRequest = { showExpertDialog = false },
            shape = MaterialTheme.shapes.extraLarge,
            title = { Text(stringResource(R.string.expert_dialog_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.expert_dialog_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptics.click()
                        controller.expertModeUnlocked = true
                        showExpertDialog = false
                    },
                    shape = CircleShape
                ) {
                    Text(stringResource(R.string.expert_dialog_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    haptics.click()
                    showExpertDialog = false
                }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showRemoveOverlayDialog) {
        AlertDialog(
            onDismissRequest = { showRemoveOverlayDialog = false },
            shape = MaterialTheme.shapes.extraLarge,
            title = { Text(stringResource(R.string.overlay_remove_dialog_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.overlay_remove_dialog_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptics.reset()
                        controller.removeSystemlessOverlay()
                        showRemoveOverlayDialog = false
                    },
                    shape = CircleShape
                ) {
                    Text(
                        stringResource(R.string.overlay_remove_dialog_confirm),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    haptics.click()
                    showRemoveOverlayDialog = false
                }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    val appearanceCard = remember {
        movableContentOf<DaxTuneController> { AppearanceSettingsCard(it) }
    }
    val safetyCard: @Composable () -> Unit = {
        SafetySettingsCard(
            controller = controller,
            onRequestExpertMode = { showExpertDialog = true },
            onRequestRemoveOverlay = { showRemoveOverlayDialog = true }
        )
    }
    val cardSpacing = Arrangement.spacedBy(14.dp)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = DaxDimens.screenHorizontal, vertical = DaxDimens.screenVertical),
        verticalArrangement = cardSpacing
    ) {
        if (LocalDaxAdaptiveLayout.current.isExpandedWidth) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = cardSpacing,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = cardSpacing) {
                    appearanceCard(controller)
                    PredictiveBackSettingsCard(controller)
                    AboutSettingsCard()
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = cardSpacing) {
                    AudioSettingsCard(controller)
                    safetyCard()
                }
            }
        } else {
            appearanceCard(controller)
            AudioSettingsCard(controller)
            PredictiveBackSettingsCard(controller)
            safetyCard()
            AboutSettingsCard()
        }
        Spacer(Modifier.height(10.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AppearanceSettingsCard(controller: DaxTuneController) {
    val haptics = rememberDaxHaptics()
    val contentInset = Modifier.padding(horizontal = SettingsRowInset)
    ExpressiveSettingsCard(title = stringResource(R.string.settings_appearance)) {
        val nextTheme = when (controller.themeMode) {
            ThemeMode.SYSTEM -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.DARK
            ThemeMode.DARK -> ThemeMode.SYSTEM
        }
        var themeSpinStep by rememberSaveable { mutableIntStateOf(0) }
        val buttonScale = remember { Animatable(1f) }
        val buttonScaleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
        LaunchedEffect(themeSpinStep) {
            if (themeSpinStep > 0) {
                buttonScale.snapTo(0.92f)
                buttonScale.animateTo(
                    targetValue = 1f,
                    animationSpec = buttonScaleSpec
                )
            }
        }
        val iconRotation by animateFloatAsState(
            targetValue = themeSpinStep * 180f,
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>(),
            label = "themeIconSpin"
        )
        val themeContainer by animateColorAsState(
            targetValue = when (controller.themeMode) {
                ThemeMode.SYSTEM -> MaterialTheme.colorScheme.primaryContainer
                ThemeMode.LIGHT -> MaterialTheme.colorScheme.tertiaryContainer
                ThemeMode.DARK -> MaterialTheme.colorScheme.secondaryContainer
            },
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "themeBtnContainer"
        )
        val themeContent by animateColorAsState(
            targetValue = when (controller.themeMode) {
                ThemeMode.SYSTEM -> MaterialTheme.colorScheme.onPrimaryContainer
                ThemeMode.LIGHT -> MaterialTheme.colorScheme.onTertiaryContainer
                ThemeMode.DARK -> MaterialTheme.colorScheme.onSecondaryContainer
            },
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "themeBtnContent"
        )
        val themeBorder by animateColorAsState(
            targetValue = when (controller.themeMode) {
                ThemeMode.SYSTEM -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                ThemeMode.LIGHT -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f)
                ThemeMode.DARK -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)
            },
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "themeBtnBorder"
        )

        Row(
            modifier = contentInset.fillMaxWidth(),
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
                    themeSpinStep += 1
                    controller.updateThemeMode(nextTheme)
                },
                modifier = Modifier
                    .height(38.dp)
                    .graphicsLayer {
                        scaleX = buttonScale.value
                        scaleY = buttonScale.value
                    }
                    .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = themeContainer,
                    contentColor = themeContent
                ),
                border = BorderStroke(1.dp, themeBorder)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(
                        imageVector = when (controller.themeMode) {
                            ThemeMode.SYSTEM -> DaxIcons.ThemeSystem
                            ThemeMode.LIGHT -> DaxIcons.ThemeLight
                            ThemeMode.DARK -> DaxIcons.ThemeDark
                        },
                        contentDescription = null,
                        tint = themeContent,
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = iconRotation }
                    )
                    AnimatedContent(
                        targetState = controller.themeMode,
                        transitionSpec = {
                            (slideInVertically { it / 2 } + fadeIn()) togetherWith
                                (slideOutVertically { -it / 2 } + fadeOut())
                        },
                        label = "themeLabelTransition"
                    ) { mode ->
                        val label = when (mode) {
                            ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                            ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                            ThemeMode.DARK -> stringResource(R.string.theme_dark)
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SettingsDivider()
            SettingsToggleRow(
                title = stringResource(R.string.settings_dynamic_color),
                subtitle = stringResource(R.string.settings_dynamic_color_desc),
                checked = controller.useDynamicColor,
                onCheckedChange = { controller.updateDynamicColor(it) }
            )
        }
        SettingsDivider()
        SettingsToggleRow(
            title = stringResource(R.string.settings_show_stock_curve),
            subtitle = stringResource(R.string.settings_show_stock_curve_desc),
            checked = controller.showStockCurve,
            onCheckedChange = controller::updateShowStockCurve
        )
    }
}

@Composable
private fun AudioSettingsCard(controller: DaxTuneController) {
    ExpressiveSettingsCard(title = stringResource(R.string.settings_behavior)) {
        SettingsToggleRow(
            title = stringResource(R.string.live_preview_title),
            subtitle = stringResource(R.string.settings_live_default_desc),
            checked = controller.livePreviewEnabled,
            onCheckedChange = { controller.updateLivePreviewDefault(it) }
        )
        SettingsDivider()
        SettingsToggleRow(
            title = stringResource(R.string.settings_auto_route),
            subtitle = stringResource(R.string.settings_auto_route_desc),
            checked = controller.autoFollowRoute,
            onCheckedChange = { controller.updateAutoFollowRoute(it) }
        )
        SettingsDivider()
        SettingsToggleRow(
            title = stringResource(R.string.settings_haptics),
            subtitle = stringResource(R.string.settings_haptics_desc),
            checked = controller.hapticFeedbackEnabled,
            onCheckedChange = { controller.updateHapticFeedback(it) }
        )
        SettingsDivider()
        SettingsToggleRow(
            title = stringResource(R.string.settings_sync_system_profile),
            subtitle = stringResource(R.string.settings_sync_system_profile_desc),
            checked = controller.syncSystemProfile,
            onCheckedChange = { controller.updateSyncSystemProfile(it) }
        )
        SettingsDivider()
        SettingsToggleRow(
            title = stringResource(R.string.settings_unused_profiles),
            subtitle = stringResource(R.string.settings_unused_profiles_desc),
            checked = controller.showUnusedProfiles,
            onCheckedChange = { controller.updateShowUnusedProfiles(it) }
        )
    }
}

@Composable
private fun PredictiveBackSettingsCard(controller: DaxTuneController) {
    val contentInset = Modifier.padding(horizontal = SettingsRowInset)
    ExpressiveSettingsCard(title = stringResource(R.string.settings_predictive_back)) {
        Text(
            text = stringResource(R.string.settings_predictive_back_style),
            modifier = contentInset,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        ExpressiveConnectedToggleGroup(
            modifier = contentInset,
            options = listOf(
                stringResource(R.string.predictive_back_style_coloros),
                stringResource(R.string.predictive_back_style_material3)
            ),
            selectedIndex = if (controller.predictiveBackStyle == PredictiveBackStyle.MATERIAL_3) 1 else 0,
            onSelected = { idx ->
                controller.updatePredictiveBackStyle(
                    if (idx == 1) PredictiveBackStyle.MATERIAL_3 else PredictiveBackStyle.COLOR_OS
                )
            },
            height = 38.dp,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
        )
        SettingsDivider()
        SettingsToggleRow(
            title = stringResource(R.string.settings_predictive_back_scrim),
            subtitle = stringResource(R.string.settings_predictive_back_scrim_desc),
            checked = controller.predictiveBackScrim,
            onCheckedChange = { controller.updatePredictiveBackScrim(it) }
        )
        SettingsDivider()
        SettingsToggleRow(
            title = stringResource(R.string.settings_predictive_back_full_screen_swipe),
            subtitle = stringResource(R.string.settings_predictive_back_full_screen_swipe_desc),
            checked = controller.predictiveBackFullScreenSwipe,
            onCheckedChange = { controller.updatePredictiveBackFullScreenSwipe(it) }
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SafetySettingsCard(
    controller: DaxTuneController,
    onRequestExpertMode: () -> Unit,
    onRequestRemoveOverlay: () -> Unit
) {
    val haptics = rememberDaxHaptics()
    val contentInset = Modifier.padding(horizontal = SettingsRowInset)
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
        SettingsDivider()
        SettingsToggleRow(
            title = stringResource(R.string.expert_mode_title),
            subtitle = stringResource(R.string.expert_mode_desc),
            checked = controller.expertModeUnlocked,
            onCheckedChange = { want ->
                if (want) onRequestExpertMode()
                else controller.expertModeUnlocked = false
            }
        )
        val quarMod = controller.env?.quarantinedModuleId.orEmpty()
        if (quarMod.isNotBlank()) {
            val restoreBanner = stringResource(R.string.settings_restore_quarantine_banner, quarMod)
            SettingsDivider()
            Column(modifier = contentInset, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_restore_quarantine_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = {
                        haptics.click()
                        controller.restoreQuarantinedModXml(restoreBanner)
                    },
                    enabled = !controller.isResolvingConflict,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.settings_restore_quarantine, quarMod))
                }
            }
        }
        if (controller.env?.daxTuneModuleInstalled == true) {
            SettingsDivider()
            OutlinedButton(
                onClick = {
                    haptics.click()
                    onRequestRemoveOverlay()
                },
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                modifier = contentInset.fillMaxWidth()
            ) {
                Text(stringResource(R.string.action_remove_overlay))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AboutSettingsCard() {
    val context = LocalContext.current
    val haptics = rememberDaxHaptics()
    val contentInset = Modifier.padding(horizontal = SettingsRowInset)
    val openExternalUrl: (String) -> Unit = { url ->
        val _ = runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    ExpressiveSettingsCard(title = stringResource(R.string.settings_about)) {
        Row(
            modifier = contentInset.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "DaxTune v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Surface(
                shape = DaxShapeTokens.pill,
                color = MaterialTheme.colorScheme.surfaceContainerHighest
            ) {
                Text(
                    text = "GNU GPL-3.0",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Text(
            text = stringResource(R.string.settings_about_desc),
            modifier = contentInset,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(
            onClick = {
                haptics.click()
                openExternalUrl(DAXTUNE_GITHUB_URL)
            },
            shapes = ButtonDefaults.shapes(),
            modifier = contentInset.fillMaxWidth()
        ) {
            Text(stringResource(R.string.settings_about_github))
        }
        SettingsDivider()
        Surface(
            modifier = contentInset.fillMaxWidth(),
            shape = DaxShapeTokens.field,
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f),
            border = BorderStroke(
                DaxDimens.borderWidth,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.settings_about_nlsound_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = DaxShapeTokens.pill,
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.settings_about_nlsound_badge),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.settings_about_nlsound_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = {
                        haptics.click()
                        openExternalUrl(NLSOUND_TELEGRAM_URL)
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.settings_about_nlsound_telegram))
                }
            }
        }
    }
}

@Composable
private fun ExpressiveSettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    DaxSectionCard(
        contentPadding = PaddingValues(horizontal = DaxDimens.cardPadding - SettingsRowInset, vertical = 14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = title,
                modifier = Modifier.padding(horizontal = SettingsRowInset),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = SettingsRowInset),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f)
    )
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
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = {
                    haptics.toggle(it)
                    onCheckedChange(it)
                }
            )
            .padding(horizontal = SettingsRowInset, vertical = 6.dp),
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
            onCheckedChange = null
        )
    }
}
