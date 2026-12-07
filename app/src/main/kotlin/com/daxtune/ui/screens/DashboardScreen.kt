package com.daxtune.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.root.ConfigSourceType
import com.daxtune.core.root.DolbyDeviceEnvironment
import com.daxtune.state.DaxTuneController
import com.daxtune.state.QuickToggleId
import com.daxtune.ui.components.DolbyProfileTilesGrid
import com.daxtune.ui.components.ExpressiveConnectedToggleGroup
import com.daxtune.ui.components.rememberDaxHaptics
import kotlin.math.PI
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DashboardScreen(
    controller: DaxTuneController,
    onOpenSettings: () -> Unit = {}
) {
    val haptics = rememberDaxHaptics()
    val env = controller.env
    val doc = controller.workingDocument
    val diffCount = controller.currentDiff.entries.size
    val dolbyOn = controller.dolbyProcessingEnabled
    val hasConflict = env?.externalMod?.conflictWithDaxTune == true

    var showDiagnosticsSheet by remember { mutableStateOf(false) }
    var showQuickEditorSheet by remember { mutableStateOf(false) }

    val allProfiles = doc?.profiles.orEmpty()
    val quickIds = controller.quickToggleIds
    val activeQuickCount = quickIds.count { controller.isQuickToggleChecked(it) }

    val routeDisplay = if (controller.detectedRouteLabel.equals("Speaker", ignoreCase = true)) {
        stringResource(R.string.endpoint_speaker)
    } else {
        controller.detectedRouteLabel
    }

    val controlsDimAlpha by animateFloatAsState(
        targetValue = if (dolbyOn) 1f else 0.56f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "controlsDimAlpha"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Conditional External Module Conflict Banner
        AnimatedVisibility(
            visible = hasConflict,
            enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
            exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut()
        ) {
            val modName = env?.externalMod?.moduleId?.ifBlank { "unknown" }.orEmpty()
            val modSource = env?.externalMod?.sourcePath.orEmpty()
            ConflictAlertCard(
                moduleName = modName,
                sourcePath = modSource,
                onOpenSettings = {
                    haptics.click()
                    onOpenSettings()
                }
            )
        }

        // 2. Living Atmos Remote Hero Card (with stack+XML version pill from main)
        AtmosRemoteHeroCard(
            dolbyEnabled = dolbyOn,
            isToggling = controller.isTogglingDolby,
            isAutoSaving = controller.isAutoSaving,
            diffCount = diffCount,
            activeFeatureCount = activeQuickCount,
            detectedRouteLabel = routeDisplay,
            rawRouteLabel = controller.detectedRouteLabel,
            daxVersionLabel = env?.daxVersion.orEmpty(),
            customBinaryModId = env?.customBinaryModId.orEmpty(),
            selectedEndpoint = controller.selectedEndpoint,
            onToggleDolby = {
                val target = !dolbyOn
                haptics.toggle(target)
                controller.toggleDolbyProcessing(target)
            },
            onSelectEndpoint = { endpoint ->
                controller.selectEndpointAndTuning(endpoint)
            },
            onReset = {
                haptics.reset()
                controller.panicRestoreLive()
            }
        )

        // 3. Native Dolby Profile Tiles (exact Tuning implementation)
        if (allProfiles.isNotEmpty()) {
            Column(
                modifier = Modifier.alpha(controlsDimAlpha),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.ov_section_profile),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                DolbyProfileTilesGrid(
                    profiles = allProfiles,
                    selectedProfileId = controller.selectedProfileId,
                    showUnusedProfiles = controller.showUnusedProfiles,
                    onSelectProfile = { profile ->
                        controller.selectProfileAndMatchTuning(profile.id, profile.name)
                    }
                )
            }
        }

        // 4. Modular Quick Sound Toggles
        if (doc != null) {
            Column(
                modifier = Modifier.alpha(controlsDimAlpha),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.ov_section_quick_sound),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        onClick = {
                            haptics.click()
                            showQuickEditorSheet = true
                        },
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = stringResource(R.string.ov_quick_edit),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                if (quickIds.isEmpty()) {
                    Surface(
                        onClick = {
                            haptics.click()
                            showQuickEditorSheet = true
                        },
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.ov_quick_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp)
                        )
                    }
                } else {
                    quickIds.chunked(2).forEach { rowIds ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowIds.forEach { toggleId ->
                                val checked = controller.isQuickToggleChecked(toggleId)
                                QuickSoundTile(
                                    kind = toggleId,
                                    label = quickToggleLabel(toggleId),
                                    checked = checked,
                                    onToggle = { next ->
                                        haptics.toggle(next)
                                        controller.setQuickToggleChecked(toggleId, next)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowIds.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // 5. Whisper-Quiet Technical Diagnostics Pill
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            val statusText = if (dolbyOn) {
                stringResource(R.string.ov_status_footer_ready)
            } else {
                stringResource(R.string.ov_status_footer_bypass)
            }
            val dotColor = when {
                hasConflict -> MaterialTheme.colorScheme.error
                dolbyOn -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.outline
            }
            Surface(
                onClick = {
                    haptics.click()
                    showDiagnosticsSheet = true
                },
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier.height(34.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = if (diffCount > 0) "$statusText · $diffCount" else statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }

    // Modular Quick Sound Editor Sheet
    if (showQuickEditorSheet) {
        val sheetState = rememberBottomSheetState(
            SheetValue.Hidden,
            setOf(SheetValue.Hidden, SheetValue.Expanded)
        )
        ModalBottomSheet(
            onDismissRequest = { showQuickEditorSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            QuickTogglesEditorSheetContent(
                activeIds = controller.quickToggleIds,
                onMove = { id, delta ->
                    haptics.click()
                    controller.moveQuickToggle(id, delta)
                },
                onRemove = { id ->
                    haptics.click()
                    controller.removeQuickToggle(id)
                },
                onAdd = { id ->
                    haptics.click()
                    controller.addQuickToggle(id)
                },
                onResetDefaults = {
                    haptics.reset()
                    controller.resetQuickTogglesToDefault()
                }
            )
        }
    }

    // Full Technical Diagnostics Modal Sheet
    if (showDiagnosticsSheet && env != null) {
        val sheetState = rememberBottomSheetState(
            SheetValue.Hidden,
            setOf(SheetValue.Hidden, SheetValue.Expanded)
        )
        ModalBottomSheet(
            onDismissRequest = { showDiagnosticsSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            DiagnosticsSheetContent(
                controller = controller,
                env = env,
                routeDisplay = routeDisplay,
                diffCount = diffCount
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QuickTogglesEditorSheetContent(
    activeIds: List<QuickToggleId>,
    onMove: (QuickToggleId, Int) -> Unit,
    onRemove: (QuickToggleId) -> Unit,
    onAdd: (QuickToggleId) -> Unit,
    onResetDefaults: () -> Unit
) {
    val availableIds = remember(activeIds) {
        QuickToggleId.entries.filterNot { it in activeIds }
    }
    val placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val fadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.ov_quick_sheet_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            TextButton(onClick = onResetDefaults) {
                Text(stringResource(R.string.ov_quick_reset))
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (activeIds.isNotEmpty()) {
                item(key = "header_active") {
                    Text(
                        text = stringResource(R.string.ov_quick_active_section),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .padding(bottom = 2.dp)
                            .animateItem(
                                fadeInSpec = fadeSpec,
                                placementSpec = placementSpec,
                                fadeOutSpec = fadeSpec
                            )
                    )
                }
                itemsIndexed(
                    items = activeIds,
                    key = { _, id -> "active_${id.name}" }
                ) { idx, id ->
                    val canMoveUp = idx > 0
                    val canMoveDown = idx < activeIds.lastIndex
                    val upColor by animateColorAsState(
                        targetValue = if (canMoveUp) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                        label = "moveUpColor"
                    )
                    val downColor by animateColorAsState(
                        targetValue = if (canMoveDown) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                        label = "moveDownColor"
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                fadeInSpec = fadeSpec,
                                placementSpec = placementSpec,
                                fadeOutSpec = fadeSpec
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            QuickSoundGlyph(
                                kind = id,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp)
                            )
                            Text(
                                text = quickToggleLabel(id),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            SheetIconActionButton(
                                enabled = canMoveUp,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                onClick = { onMove(id, -1) }
                            ) {
                                ChevronVerticalGlyph(
                                    up = true,
                                    color = upColor,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            SheetIconActionButton(
                                enabled = canMoveDown,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                onClick = { onMove(id, +1) }
                            ) {
                                ChevronVerticalGlyph(
                                    up = false,
                                    color = downColor,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            SheetIconActionButton(
                                enabled = true,
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                onClick = { onRemove(id) }
                            ) {
                                PlusMinusGlyph(
                                    isPlus = false,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (availableIds.isNotEmpty()) {
                item(key = "header_available") {
                    Text(
                        text = stringResource(R.string.ov_quick_available_section),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .padding(top = 8.dp, bottom = 2.dp)
                            .animateItem(
                                fadeInSpec = fadeSpec,
                                placementSpec = placementSpec,
                                fadeOutSpec = fadeSpec
                            )
                    )
                }
                items(
                    items = availableIds,
                    key = { id -> "avail_${id.name}" }
                ) { id ->
                    Surface(
                        onClick = { onAdd(id) },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                fadeInSpec = fadeSpec,
                                placementSpec = placementSpec,
                                fadeOutSpec = fadeSpec
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            QuickSoundGlyph(
                                kind = id,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                            Text(
                                text = quickToggleLabel(id),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(30.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    PlusMinusGlyph(
                                        isPlus = true,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(14.dp)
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

@Composable
private fun SheetIconActionButton(
    enabled: Boolean,
    containerColor: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = containerColor,
        modifier = Modifier.size(30.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun DiagnosticsSheetContent(
    controller: DaxTuneController,
    env: DolbyDeviceEnvironment,
    routeDisplay: String,
    diffCount: Int
) {
    LaunchedEffect(Unit) {
        controller.refreshLiveDolbyState(syncSelectedTuning = false)
    }

    val mod = env.externalMod
    val sourceLabel = when (mod.sourceType) {
        ConfigSourceType.OEM_STOCK -> stringResource(R.string.base_oem_stock)
        ConfigSourceType.DAXTUNE_OVERLAY -> "DaxTune Overlay · zz_daxtune_overlay"
        ConfigSourceType.BIND_MOUNT -> "${mod.moduleId} · bind-mount"
        ConfigSourceType.OVERLAYFS -> "${mod.moduleId} · OverlayFS"
        ConfigSourceType.NOMOUNT_OR_HIDDEN -> "${mod.moduleId} · NoMount / VFS"
    }
    val realTuningName = controller.realActiveTuningName
    val activeTuningDisplay = remember(realTuningName) {
        realTuningName
            .replace("_", " ")
            .split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { w ->
                w.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
            .ifBlank { "—" }
    }
    val overlayLabel = if (env.daxTuneModuleInstalled) {
        stringResource(R.string.overlay_active)
    } else {
        stringResource(R.string.overlay_inactive)
    }
    val changesLabel = if (diffCount > 0) {
        diffCount.toString()
    } else {
        stringResource(R.string.bento_up_to_date)
    }
    val workDoc = controller.workingDocument

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.ov_status_sheet_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        // Summary Block
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                StatusSheetRow(stringResource(R.string.bento_audio_output), routeDisplay)
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
                StatusSheetRow(stringResource(R.string.tuner_active_tuning), activeTuningDisplay)
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
                StatusSheetRow(stringResource(R.string.ov_status_changes), changesLabel)
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
                StatusSheetRow(stringResource(R.string.ov_status_module), overlayLabel)
            }
        }

        // Technical Stack Block (XML, source, HAL, getprop DAX version, DSP core, RootService)
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DiagLine(stringResource(R.string.diag_xml_source), sourceLabel)
                DiagLine(stringResource(R.string.diag_active_xml), env.activeXmlPath.ifBlank { "not found" })
                if (env.dapCoreVersion.isNotBlank()) {
                    DiagLine(stringResource(R.string.diag_dsp_core), env.dapCoreVersion)
                }
                if (env.xmlFormatVersion.isNotBlank()) {
                    val fmtText = if (env.xmlToolVersion.isNotBlank()) {
                        "${env.xmlFormatVersion} · Tool ${env.xmlToolVersion}"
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
                        "${env.oemPropVersion} · ${stringResource(R.string.diag_rom_prop_ignored)}"
                    } else {
                        env.oemPropVersion
                    }
                    DiagLine(stringResource(R.string.diag_rom_prop), propText)
                }
                if (env.halInfo.isNotBlank()) {
                    DiagLine(stringResource(R.string.diag_hal_service), env.halInfo)
                }
                DiagLine(
                    stringResource(R.string.ov_status_root_service),
                    "UID=${env.rootUid} · PID=${env.rootPid} · ${env.selinuxContext}"
                )
                if (mod.isExternalMod && mod.sourcePath.isNotBlank()) {
                    DiagLine(stringResource(R.string.ov_status_module_source), mod.sourcePath)
                }
                if (env.spatializerXmlPath.isNotBlank()) {
                    DiagLine(stringResource(R.string.ov_status_spatializer), env.spatializerXmlPath)
                }
            }
        }

        // Expert Mode Raw Tuning Inspector
        if (controller.expertModeUnlocked && workDoc != null) {
            val tuning = workDoc.tunings.firstOrNull { it.name == realTuningName }
                ?: workDoc.tunings.firstOrNull { it.name == controller.selectedTuningName }
            if (tuning != null) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Raw Tuning · ${tuning.name}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        tuning.params.values.forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = entry.tag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = entry.value.take(28),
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

@Composable
private fun StatusSheetRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DiagLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConflictAlertCard(
    moduleName: String,
    sourcePath: String,
    onOpenSettings: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            WarningGlyph(
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(22.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.conflict_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = stringResource(R.string.conflict_body, moduleName, sourcePath),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.88f)
                )
            }
            FilledTonalButton(
                onClick = onOpenSettings,
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text(
                    text = stringResource(R.string.nav_settings),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AtmosRemoteHeroCard(
    dolbyEnabled: Boolean,
    isToggling: Boolean,
    isAutoSaving: Boolean,
    diffCount: Int,
    activeFeatureCount: Int,
    detectedRouteLabel: String,
    rawRouteLabel: String,
    daxVersionLabel: String,
    customBinaryModId: String,
    selectedEndpoint: String,
    onToggleDolby: () -> Unit,
    onSelectEndpoint: (String) -> Unit,
    onReset: () -> Unit
) {
    val containerColor by animateColorAsState(
        targetValue = if (dolbyEnabled) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "heroContainer"
    )
    val contentColor by animateColorAsState(
        targetValue = if (dolbyEnabled) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "heroContent"
    )
    val borderColor by animateColorAsState(
        targetValue = if (dolbyEnabled) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.34f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "heroBorder"
    )
    val powerOrbBg by animateColorAsState(
        targetValue = if (dolbyEnabled) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "powerOrbBg"
    )
    val powerOrbFg by animateColorAsState(
        targetValue = if (dolbyEnabled) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "powerOrbFg"
    )
    val powerOrbCorner by animateDpAsState(
        targetValue = if (dolbyEnabled) 20.dp else 30.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "powerOrbCorner"
    )

    val waveEnergy = if (dolbyEnabled) {
        0.58f + (activeFeatureCount.coerceIn(0, 6) * 0.07f)
    } else {
        0f
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            AtmosWaveBackdrop(
                active = dolbyEnabled,
                energy = waveEnergy,
                waveColor = if (dolbyEnabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(28.dp))
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Top Row: Fixed-height Live Audio Route pill + non-jumping Saving / Reset pill
                val topActionState = when {
                    isAutoSaving -> 1
                    diffCount > 0 -> 2
                    else -> 0
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (dolbyEnabled) {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .height(30.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            RouteDeviceGlyph(
                                routeLabel = rawRouteLabel,
                                color = contentColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = detectedRouteLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = contentColor,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    val pillFadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
                    Box(
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .height(30.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        AnimatedContent(
                            targetState = topActionState,
                            transitionSpec = {
                                fadeIn(pillFadeSpec) togetherWith fadeOut(pillFadeSpec)
                            },
                            label = "heroTopActionPill"
                        ) { state ->
                            when (state) {
                                1 -> {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                                        modifier = Modifier.height(30.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 11.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = stringResource(R.string.ov_saving),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = contentColor,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                                2 -> {
                                    Surface(
                                        onClick = onReset,
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                        border = BorderStroke(
                                            1.dp,
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                        ),
                                        modifier = Modifier.height(30.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            ResetArrowGlyph(
                                                color = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = stringResource(R.string.ov_reset_short),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.error,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                                else -> {
                                    Spacer(modifier = Modifier.size(1.dp))
                                }
                            }
                        }
                    }
                }

                // Middle Row: Atmos Headline + Status + Tactile Morphing Power Orb
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.ov_atmos_title),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        AnimatedContent(
                            targetState = dolbyEnabled,
                            transitionSpec = {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                            },
                            label = "atmosStatusText"
                        ) { enabled ->
                            Text(
                                text = if (enabled) {
                                    stringResource(R.string.ov_status_active)
                                } else {
                                    stringResource(R.string.ov_status_bypass)
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                color = contentColor.copy(alpha = 0.78f)
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(powerOrbCorner),
                        color = powerOrbBg,
                        shadowElevation = if (dolbyEnabled) 4.dp else 0.dp,
                        modifier = Modifier
                            .size(60.dp)
                            .clip(RoundedCornerShape(powerOrbCorner))
                            .clickable(enabled = !isToggling, onClick = onToggleDolby)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            PowerSymbolGlyph(
                                color = powerOrbFg,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }

                // Stack + XML Version Pill (transferred from original main Hero card)
                if (daxVersionLabel.isNotBlank() || customBinaryModId.isNotBlank()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (daxVersionLabel.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = contentColor.copy(alpha = 0.10f)
                            ) {
                                Text(
                                    text = daxVersionLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = contentColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp)
                                )
                            }
                        }
                        if (customBinaryModId.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Text(
                                    text = stringResource(R.string.badge_custom_dolby, customBinaryModId),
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

                // Bottom Row: Connected Speaker / Headphones Output Switch
                ExpressiveConnectedToggleGroup(
                    options = listOf(
                        stringResource(R.string.endpoint_speaker),
                        stringResource(R.string.endpoint_headphone)
                    ),
                    selectedIndex = if (selectedEndpoint == "headphone") 1 else 0,
                    onSelected = { idx ->
                        onSelectEndpoint(if (idx == 1) "headphone" else "speaker")
                    },
                    height = 40.dp,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AtmosWaveBackdrop(
    active: Boolean,
    energy: Float,
    waveColor: Color,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "atmosWave")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "atmosWavePhase"
    )
    val animatedEnergy by animateFloatAsState(
        targetValue = if (active) energy else 0.03f,
        animationSpec = MaterialTheme.motionScheme.slowSpatialSpec(),
        label = "atmosWaveEnergy"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val baseY = h * 0.52f
        val maxAmp = h * 0.14f * animatedEnergy
        val steps = 48

        val layers = listOf(
            Triple(1.0f, 1.0f, 0.14f),
            Triple(1.65f, 0.65f, 0.09f),
            Triple(0.7f, 0.45f, 0.06f)
        )
        val speedMultipliers = listOf(1f, -1f, 2f)

        layers.forEachIndexed { idx, (freqMul, ampMul, alpha) ->
            val path = Path()
            val layerPhase = phase * speedMultipliers[idx] + idx * 1.4f
            for (i in 0..steps) {
                val t = i / steps.toFloat()
                val x = t * w
                val envelope = sin(t * PI).toFloat()
                val y = baseY +
                    sin((t * 2.0 * PI * freqMul) + layerPhase).toFloat() * maxAmp * ampMul * envelope
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = waveColor.copy(alpha = alpha),
                style = Stroke(
                    width = (2.4f - idx * 0.45f).dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QuickSoundTile(
    kind: QuickToggleId,
    label: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val container by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "quickTileBg"
    )
    val border by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "quickTileBorder"
    )
    val fg by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "quickTileFg"
    )
    val pillBg by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "quickTilePillBg"
    )
    val pillFg by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "quickTilePillFg"
    )

    Card(
        onClick = { onToggle(!checked) },
        modifier = modifier.height(84.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = container),
        border = BorderStroke(if (checked) 1.5.dp else 1.dp, border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                QuickSoundGlyph(
                    kind = kind,
                    color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = pillBg
                ) {
                    Text(
                        text = if (checked) {
                            stringResource(R.string.ov_state_on)
                        } else {
                            stringResource(R.string.ov_state_off)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = pillFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (checked) FontWeight.Bold else FontWeight.SemiBold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun quickToggleLabel(id: QuickToggleId): String = when (id) {
    QuickToggleId.BASS -> stringResource(R.string.ov_toggle_bass)
    QuickToggleId.SURROUND -> stringResource(R.string.ov_toggle_surround)
    QuickToggleId.DIALOGUE -> stringResource(R.string.ov_toggle_dialogue)
    QuickToggleId.LEVELER -> stringResource(R.string.ov_toggle_leveler)
    QuickToggleId.GEQ -> stringResource(R.string.ov_toggle_geq)
    QuickToggleId.PEQ -> stringResource(R.string.ov_toggle_peq)
    QuickToggleId.IEQ -> stringResource(R.string.ov_toggle_ieq)
    QuickToggleId.OPTIMIZER -> stringResource(R.string.ov_toggle_optimizer)
    QuickToggleId.VIRTUAL_BASS -> stringResource(R.string.ov_toggle_virtual_bass)
    QuickToggleId.SURROUND_DECODER -> stringResource(R.string.ov_toggle_surround_decoder)
    QuickToggleId.BASS_MBDRC -> stringResource(R.string.ov_toggle_bass_mbdrc)
    QuickToggleId.VOLUME_MODELER -> stringResource(R.string.ov_toggle_volume_modeler)
}

// =====================================================================
// Crisp Compose Canvas Vector Glyphs (zero material-icons-extended)
// =====================================================================

@Composable
private fun PowerSymbolGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeWidth = w * 0.12f
        val inset = w * 0.15f
        drawArc(
            color = color,
            startAngle = -52f,
            sweepAngle = 284f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(w - inset * 2f, h - inset * 2f),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )
        drawLine(
            color = color,
            start = Offset(w * 0.5f, h * 0.08f),
            end = Offset(w * 0.5f, h * 0.48f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun RouteDeviceGlyph(routeLabel: String, color: Color, modifier: Modifier = Modifier) {
    val lower = routeLabel.lowercase()
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.11f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when {
            lower.contains("bluetooth") -> {
                val p = Path().apply {
                    moveTo(w * 0.30f, h * 0.28f)
                    lineTo(w * 0.72f, h * 0.70f)
                    lineTo(w * 0.50f, h * 0.88f)
                    lineTo(w * 0.50f, h * 0.12f)
                    lineTo(w * 0.72f, h * 0.30f)
                    lineTo(w * 0.30f, h * 0.72f)
                }
                drawPath(p, color, style = stroke)
            }
            lower.contains("headphone") || lower.contains("usb") -> {
                drawArc(
                    color = color,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.16f, h * 0.16f),
                    size = Size(w * 0.68f, h * 0.68f),
                    style = stroke
                )
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.12f, h * 0.52f),
                    size = Size(w * 0.20f, h * 0.34f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
                )
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.68f, h * 0.52f),
                    size = Size(w * 0.20f, h * 0.34f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
                )
            }
            else -> {
                val speakerBody = Path().apply {
                    moveTo(w * 0.14f, h * 0.38f)
                    lineTo(w * 0.34f, h * 0.38f)
                    lineTo(w * 0.56f, h * 0.18f)
                    lineTo(w * 0.56f, h * 0.82f)
                    lineTo(w * 0.34f, h * 0.62f)
                    lineTo(w * 0.14f, h * 0.62f)
                    close()
                }
                drawPath(speakerBody, color)
                drawArc(
                    color = color,
                    startAngle = -42f,
                    sweepAngle = 84f,
                    useCenter = false,
                    topLeft = Offset(w * 0.44f, h * 0.26f),
                    size = Size(w * 0.42f, h * 0.48f),
                    style = stroke
                )
            }
        }
    }
}

@Composable
private fun ResetArrowGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.14f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawArc(
            color = color,
            startAngle = -140f,
            sweepAngle = 275f,
            useCenter = false,
            topLeft = Offset(w * 0.14f, h * 0.14f),
            size = Size(w * 0.72f, h * 0.72f),
            style = stroke
        )
        val arrow = Path().apply {
            moveTo(w * 0.12f, h * 0.14f)
            lineTo(w * 0.18f, h * 0.40f)
            lineTo(w * 0.42f, h * 0.30f)
        }
        drawPath(arrow, color, style = stroke)
    }
}

@Composable
private fun WarningGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val tri = Path().apply {
            moveTo(w * 0.50f, h * 0.12f)
            lineTo(w * 0.90f, h * 0.86f)
            lineTo(w * 0.10f, h * 0.86f)
            close()
        }
        drawPath(tri, color, style = stroke)
        drawLine(
            color = color,
            start = Offset(w * 0.50f, h * 0.38f),
            end = Offset(w * 0.50f, h * 0.60f),
            strokeWidth = w * 0.10f,
            cap = StrokeCap.Round
        )
        drawCircle(color = color, radius = w * 0.06f, center = Offset(w * 0.50f, h * 0.73f))
    }
}

@Composable
private fun ChevronVerticalGlyph(up: Boolean, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.15f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply {
            if (up) {
                moveTo(w * 0.22f, h * 0.64f)
                lineTo(w * 0.50f, h * 0.34f)
                lineTo(w * 0.78f, h * 0.64f)
            } else {
                moveTo(w * 0.22f, h * 0.36f)
                lineTo(w * 0.50f, h * 0.66f)
                lineTo(w * 0.78f, h * 0.36f)
            }
        }
        drawPath(p, color, style = stroke)
    }
}

@Composable
private fun PlusMinusGlyph(isPlus: Boolean, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.15f
        drawLine(color, Offset(w * 0.22f, h * 0.50f), Offset(w * 0.78f, h * 0.50f), sw, StrokeCap.Round)
        if (isPlus) {
            drawLine(color, Offset(w * 0.50f, h * 0.22f), Offset(w * 0.50f, h * 0.78f), sw, StrokeCap.Round)
        }
    }
}

@Composable
private fun QuickSoundGlyph(kind: QuickToggleId, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.105f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            QuickToggleId.BASS -> {
                drawCircle(color, radius = w * 0.41f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                drawCircle(color, radius = w * 0.17f, center = Offset(w * 0.5f, h * 0.5f))
            }
            QuickToggleId.SURROUND -> {
                drawCircle(color, radius = w * 0.12f, center = Offset(w * 0.5f, h * 0.5f))
                drawArc(
                    color = color,
                    startAngle = -55f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(w * 0.12f, h * 0.12f),
                    size = Size(w * 0.76f, h * 0.76f),
                    style = stroke
                )
                drawArc(
                    color = color,
                    startAngle = 125f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(w * 0.12f, h * 0.12f),
                    size = Size(w * 0.76f, h * 0.76f),
                    style = stroke
                )
            }
            QuickToggleId.DIALOGUE -> {
                drawLine(color, Offset(w * 0.18f, h * 0.40f), Offset(w * 0.18f, h * 0.60f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.39f, h * 0.18f), Offset(w * 0.39f, h * 0.82f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.61f, h * 0.28f), Offset(w * 0.61f, h * 0.72f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.82f, h * 0.38f), Offset(w * 0.82f, h * 0.62f), sw, StrokeCap.Round)
            }
            QuickToggleId.LEVELER -> {
                drawLine(color.copy(alpha = 0.55f), Offset(w * 0.12f, h * 0.24f), Offset(w * 0.88f, h * 0.24f), sw * 0.85f, StrokeCap.Round)
                drawLine(color.copy(alpha = 0.55f), Offset(w * 0.12f, h * 0.76f), Offset(w * 0.88f, h * 0.76f), sw * 0.85f, StrokeCap.Round)
                drawLine(color, Offset(w * 0.16f, h * 0.50f), Offset(w * 0.84f, h * 0.50f), sw * 1.15f, StrokeCap.Round)
                drawCircle(color, radius = w * 0.11f, center = Offset(w * 0.50f, h * 0.50f))
            }
            QuickToggleId.GEQ -> {
                val xs = listOf(0.22f, 0.50f, 0.78f)
                val knobs = listOf(0.62f, 0.32f, 0.50f)
                xs.forEachIndexed { idx, xf ->
                    drawLine(color.copy(alpha = 0.45f), Offset(w * xf, h * 0.16f), Offset(w * xf, h * 0.84f), sw * 0.9f, StrokeCap.Round)
                    drawCircle(color, radius = w * 0.10f, center = Offset(w * xf, h * knobs[idx]))
                }
            }
            QuickToggleId.PEQ -> {
                val curve = Path().apply {
                    moveTo(w * 0.10f, h * 0.66f)
                    cubicTo(w * 0.32f, h * 0.66f, w * 0.36f, h * 0.22f, w * 0.52f, h * 0.26f)
                    cubicTo(w * 0.68f, h * 0.30f, w * 0.72f, h * 0.72f, w * 0.90f, h * 0.56f)
                }
                drawPath(curve, color, style = stroke)
                drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.52f, h * 0.26f))
            }
            QuickToggleId.IEQ -> {
                val p = Path().apply {
                    moveTo(w * 0.50f, h * 0.12f)
                    lineTo(w * 0.60f, h * 0.40f)
                    lineTo(w * 0.88f, h * 0.50f)
                    lineTo(w * 0.60f, h * 0.60f)
                    lineTo(w * 0.50f, h * 0.88f)
                    lineTo(w * 0.40f, h * 0.60f)
                    lineTo(w * 0.12f, h * 0.50f)
                    lineTo(w * 0.40f, h * 0.40f)
                    close()
                }
                drawPath(p, color, style = stroke)
            }
            QuickToggleId.OPTIMIZER -> {
                drawLine(color.copy(alpha = 0.45f), Offset(w * 0.12f, h * 0.50f), Offset(w * 0.88f, h * 0.50f), sw * 0.8f, StrokeCap.Round)
                val p = Path().apply {
                    moveTo(w * 0.14f, h * 0.72f)
                    lineTo(w * 0.42f, h * 0.32f)
                    lineTo(w * 0.64f, h * 0.58f)
                    lineTo(w * 0.86f, h * 0.24f)
                }
                drawPath(p, color, style = stroke)
            }
            QuickToggleId.VIRTUAL_BASS -> {
                drawCircle(color, radius = w * 0.15f, center = Offset(w * 0.5f, h * 0.5f))
                drawCircle(color.copy(alpha = 0.65f), radius = w * 0.30f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                drawCircle(color.copy(alpha = 0.35f), radius = w * 0.44f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
            }
            QuickToggleId.SURROUND_DECODER -> {
                drawRoundRect(color, Offset(w * 0.14f, h * 0.14f), Size(w * 0.24f, h * 0.24f), CornerRadius(w * 0.06f))
                drawRoundRect(color, Offset(w * 0.62f, h * 0.14f), Size(w * 0.24f, h * 0.24f), CornerRadius(w * 0.06f))
                drawRoundRect(color, Offset(w * 0.14f, h * 0.62f), Size(w * 0.24f, h * 0.24f), CornerRadius(w * 0.06f))
                drawRoundRect(color, Offset(w * 0.62f, h * 0.62f), Size(w * 0.24f, h * 0.24f), CornerRadius(w * 0.06f))
                drawCircle(color, radius = w * 0.10f, center = Offset(w * 0.50f, h * 0.50f))
            }
            QuickToggleId.BASS_MBDRC -> {
                drawLine(color, Offset(w * 0.20f, h * 0.78f), Offset(w * 0.20f, h * 0.28f), sw * 1.25f, StrokeCap.Round)
                drawLine(color, Offset(w * 0.50f, h * 0.78f), Offset(w * 0.50f, h * 0.44f), sw * 1.25f, StrokeCap.Round)
                drawLine(color, Offset(w * 0.80f, h * 0.78f), Offset(w * 0.80f, h * 0.58f), sw * 1.25f, StrokeCap.Round)
            }
            QuickToggleId.VOLUME_MODELER -> {
                drawArc(
                    color = color,
                    startAngle = 140f,
                    sweepAngle = 260f,
                    useCenter = false,
                    topLeft = Offset(w * 0.14f, h * 0.14f),
                    size = Size(w * 0.72f, h * 0.72f),
                    style = stroke
                )
                drawLine(color, Offset(w * 0.50f, h * 0.52f), Offset(w * 0.72f, h * 0.30f), sw, StrokeCap.Round)
                drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.50f, h * 0.52f))
            }
        }
    }
}
