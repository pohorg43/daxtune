package com.daxtune.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.root.ConfigSourceType
import com.daxtune.core.root.DolbyDeviceEnvironment
import com.daxtune.state.DaxTuneController
import com.daxtune.state.QuickToggleId
import com.daxtune.ui.components.DaxAdaptiveTileGrid
import com.daxtune.ui.components.DaxIcons
import com.daxtune.ui.components.DaxPredictiveModalSheet
import com.daxtune.ui.components.DolbyProfileTilesGrid
import com.daxtune.ui.components.ExpressiveConnectedToggleGroup
import com.daxtune.ui.components.ExpressiveLoadingIndicator
import com.daxtune.ui.components.daxTileBorder
import com.daxtune.ui.components.rememberDaxHaptics
import com.daxtune.ui.components.rememberTapScaleState
import com.daxtune.ui.theme.DaxDimens
import com.daxtune.ui.theme.DaxShapeTokens
import com.daxtune.ui.theme.DaxTextStyles
import com.daxtune.ui.theme.LocalDaxAdaptiveLayout
import kotlin.math.PI
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DashboardScreen(
    controller: DaxTuneController,
    onOpenSettings: () -> Unit = {},
    isVisible: Boolean = true
) {
    val haptics = rememberDaxHaptics()
    val env = controller.env
    val diffCount = controller.currentDiff.entries.size
    val hasConflict = env?.externalMod?.conflictWithDaxTune == true

    var showDiagnosticsSheet by rememberSaveable { mutableStateOf(false) }
    var showQuickEditorSheet by rememberSaveable { mutableStateOf(false) }

    val routeDisplay = if (controller.detectedRouteLabel.equals("Speaker", ignoreCase = true)) {
        stringResource(R.string.endpoint_speaker)
    } else {
        controller.detectedRouteLabel
    }

    // Keep entry animations and card state when the same content moves between panes.
    // Controller/documents are read at the destination, rather than captured by remember.
    val heroContent = remember {
        movableContentOf<DaxTuneController, Boolean, String> { controller, isVisible, routeDisplay ->
            val env = controller.env
            val diffCount = controller.currentDiff.entries.size
            val activeQuickCount = controller.quickToggleIds.count { controller.isQuickToggleChecked(it) }
            val haptics = rememberDaxHaptics()
            DashboardEntry(entryKey = "hero", index = 0) {
                AtmosRemoteHeroCard(
                    isVisible = isVisible,
                    dolbyEnabled = controller.dolbyProcessingEnabled,
                    isToggling = controller.isTogglingDolby,
                    isAutoSaving = controller.isAutoSaving,
                    diffCount = diffCount,
                    activeFeatureCount = activeQuickCount,
                    detectedRouteLabel = routeDisplay,
                    rawRouteLabel = controller.detectedRouteLabel,
                    daxVersionLabel = env?.daxVersion.orEmpty(),
                    customBinaryModId = env?.customBinaryModId.orEmpty(),
                    selectedEndpoint = controller.selectedEndpoint,
                    onToggleDolby = { target ->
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
            }
        }
    }

    val profilesContent = remember {
        movableContentOf<DaxTuneController> { controller ->
            val allProfiles = controller.workingDocument?.profiles.orEmpty()
            if (allProfiles.isNotEmpty()) {
                DashboardEntry(entryKey = "profiles", index = 1) {
                    Column(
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
                            dolbyEnabled = controller.dolbyProcessingEnabled,
                            onSelectProfile = { profile ->
                                controller.selectProfileAndMatchTuning(profile.id, profile.name)
                            }
                        )
                    }
                }
            }
        }
    }

    val quickSoundContent = remember {
        movableContentOf<DaxTuneController, () -> Unit> { controller, onEdit ->
            val quickIds = controller.quickToggleIds
            val haptics = rememberDaxHaptics()
            if (controller.workingDocument != null) {
                DashboardEntry(entryKey = "quick-sound", index = 2) {
                    Column(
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
                                    onEdit()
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
                                    onEdit()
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
                            DaxAdaptiveTileGrid(
                                items = quickIds,
                                key = { it.name },
                                modifier = Modifier.fillMaxWidth()
                            ) { toggleId ->
                                QuickSoundTile(
                                    kind = toggleId,
                                    label = quickToggleLabel(toggleId),
                                    checked = controller.isQuickToggleChecked(toggleId),
                                    dolbyEnabled = controller.dolbyProcessingEnabled,
                                    onToggle = { next ->
                                        haptics.toggle(next)
                                        controller.setQuickToggleChecked(toggleId, next)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val diagnosticsContent = remember {
        movableContentOf<DaxTuneController, () -> Unit> { controller, onOpen ->
            val dolbyOn = controller.dolbyProcessingEnabled
            val diffCount = controller.currentDiff.entries.size
            val hasConflict = controller.env?.externalMod?.conflictWithDaxTune == true
            val haptics = rememberDaxHaptics()
            DashboardEntry(entryKey = "diagnostics", index = 3) {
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
                            onOpen()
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
        }
    }

    val scrollState = rememberScrollState()
    val isWide = LocalDaxAdaptiveLayout.current.isExpandedWidth
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = DaxDimens.screenHorizontal, vertical = DaxDimens.screenVertical),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        AnimatedVisibility(
            visible = hasConflict,
            enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
            exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut()
        ) {
            val modName = env?.externalMod?.moduleId?.ifBlank { "unknown" }.orEmpty()
            val srcPath = env?.externalMod?.sourcePath.orEmpty()
            val canQuarantine = srcPath.startsWith("/data/adb/modules/") &&
                srcPath.endsWith(".xml", ignoreCase = true)
            val canRebase = (controller.savedCommittedPatch?.entries?.isNotEmpty() == true ||
                controller.currentDiff.entries.isNotEmpty()) &&
                !controller.liveMountedXmlRaw.isNullOrBlank()
            val rebasedMsg = stringResource(R.string.conflict_rebased_banner)
            val quarantinedMsg = stringResource(R.string.conflict_quarantined_banner, modName)
            ConflictAlertCard(
                moduleName = modName,
                sourcePath = srcPath,
                canRebase = canRebase,
                canQuarantine = canQuarantine,
                isBusy = controller.isResolvingConflict,
                onRebase = {
                    haptics.click()
                    controller.rebaseSavedPatchOntoExternalMod(rebasedMsg)
                },
                onQuarantine = {
                    haptics.click()
                    controller.quarantineConflictingModXml(quarantinedMsg)
                },
                onOpenSettings = {
                    haptics.click()
                    onOpenSettings()
                }
            )
        }

        if (isWide) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(0.42f),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    heroContent(controller, isVisible, routeDisplay)
                    diagnosticsContent(controller) { showDiagnosticsSheet = true }
                }
                Column(
                    modifier = Modifier.weight(0.58f),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    profilesContent(controller)
                    quickSoundContent(controller) { showQuickEditorSheet = true }
                }
            }
        } else {
            heroContent(controller, isVisible, routeDisplay)
            profilesContent(controller)
            quickSoundContent(controller) { showQuickEditorSheet = true }
            diagnosticsContent(controller) { showDiagnosticsSheet = true }
        }
    }

    // Modular Quick Sound Editor Sheet
    if (showQuickEditorSheet) {
        val sheetState = rememberBottomSheetState(
            SheetValue.Hidden,
            setOf(SheetValue.Hidden, SheetValue.Expanded)
        )
        DaxPredictiveModalSheet(
            onDismissRequest = { showQuickEditorSheet = false },
            sheetState = sheetState,
            shape = DaxShapeTokens.sheet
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
        DaxPredictiveModalSheet(
            onDismissRequest = { showDiagnosticsSheet = false },
            sheetState = sheetState,
            shape = DaxShapeTokens.sheet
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

private val dashboardEntryStateSaver = listSaver<MutableTransitionState<Boolean>, Boolean>(
    save = { listOf(it.targetState) },
    restore = { saved -> MutableTransitionState(saved.firstOrNull() ?: true).apply { targetState = true } }
)

@Composable
private fun DashboardEntry(
    entryKey: String,
    index: Int,
    content: @Composable () -> Unit
) {
    key(entryKey) {
        // Saveable so the one-time stagger does not replay when returning to Overview
        // (SaveableStateProvider keeps the saved state per tab), across config changes,
        // pane moves (movableContentOf), and process-death restore.
        val visibleState = rememberSaveable(entryKey, saver = dashboardEntryStateSaver) {
            MutableTransitionState(false).apply {
                targetState = true
            }
        }
        val delayMillis = index * 55
        val animationSpec = tween<IntOffset>(
            durationMillis = 240,
            delayMillis = delayMillis,
            easing = FastOutSlowInEasing
        )

        AnimatedVisibility(
            visibleState = visibleState,
            enter = fadeIn(
                animationSpec = tween(
                    durationMillis = 220,
                    delayMillis = delayMillis,
                    easing = FastOutSlowInEasing
                )
            ) + slideInVertically(
                initialOffsetY = { fullHeight -> -(fullHeight / 7) },
                animationSpec = animationSpec
            )
        ) {
            content()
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
                            Icon(
                                imageVector = DaxIcons.forQuickToggle(id),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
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
                                Icon(
                                    imageVector = DaxIcons.ChevronUp,
                                    contentDescription = stringResource(R.string.ov_cd_move_up),
                                    tint = upColor,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            SheetIconActionButton(
                                enabled = canMoveDown,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                onClick = { onMove(id, +1) }
                            ) {
                                Icon(
                                    imageVector = DaxIcons.ChevronDown,
                                    contentDescription = stringResource(R.string.ov_cd_move_down),
                                    tint = downColor,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            SheetIconActionButton(
                                enabled = true,
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                onClick = { onRemove(id) }
                            ) {
                                Icon(
                                    imageVector = DaxIcons.Minus,
                                    contentDescription = stringResource(R.string.ov_cd_remove_quick_toggle),
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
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
                            Icon(
                                imageVector = DaxIcons.forQuickToggle(id),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                    Icon(
                                        imageVector = DaxIcons.Plus,
                                        contentDescription = stringResource(R.string.ov_cd_add_quick_toggle),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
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
        controller.detectActiveAudioRoute(autoSelect = false)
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
                DiagLine(stringResource(R.string.diag_active_xml), env.activeXmlPath.ifBlank { "—" })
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
                                    style = DaxTextStyles.monoLabelSmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Accumulates frame time while [running]. Each restart uses a fresh frame timestamp. */
@Composable
private fun rememberPausedElapsedMillisState(running: Boolean): State<Long> {
    val elapsedMillis = remember { mutableLongStateOf(0L) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var lastFrameMillis = withInfiniteAnimationFrameMillis { it }
        while (true) {
            val frameMillis = withInfiniteAnimationFrameMillis { it }
            if (frameMillis > lastFrameMillis) {
                elapsedMillis.longValue += frameMillis - lastFrameMillis
            }
            lastFrameMillis = frameMillis
        }
    }
    return elapsedMillis
}

/** Wave phase for the 5200ms linear Restart tween: 0f..2PI over one period. */
private fun wavePhaseFromElapsed(elapsedMillis: Long): Float {
    val periodMillis = 5200L
    val withinPeriod = (elapsedMillis % periodMillis).toFloat()
    return (2.0 * PI).toFloat() * (withinPeriod / periodMillis.toFloat())
}

/**
 * Power-pulse alpha exactly matching infiniteRepeatable(
 * tween(900ms) with default easing, Reverse) from 0.55f to 1f.
 *
 * Compose's repeatable spec maps play time first (odd iterations reversed:
 * (iter+1)*900 - t), then applies easing to that time. So a reversed leg uses
 * easing(1 - frac), NOT the mirror 1 - easing(frac); with the default
 * FastOutSlowInEasing these differ mid-leg.
 */
private fun powerAlphaFromElapsed(elapsedMillis: Long): Float {
    val durationMillis = 900L
    val iteration = elapsedMillis / durationMillis
    val withinIteration = (elapsedMillis % durationMillis).toFloat()
    val fraction = withinIteration / durationMillis.toFloat()
    val easedFraction = if (iteration % 2L == 0L) {
        FastOutSlowInEasing.transform(fraction)
    } else {
        FastOutSlowInEasing.transform(1f - fraction)
    }
    return 0.55f + (1f - 0.55f) * easedFraction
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
            style = DaxTextStyles.monoBodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun ConflictAlertCard(
    moduleName: String,
    sourcePath: String,
    canRebase: Boolean,
    canQuarantine: Boolean,
    isBusy: Boolean,
    onRebase: () -> Unit,
    onQuarantine: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var showQuarantineDialog by rememberSaveable { mutableStateOf(false) }
    val haptics = rememberDaxHaptics()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = DaxShapeTokens.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.28f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = DaxIcons.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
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
                if (isBusy) {
                    ExpressiveLoadingIndicator(size = 24.dp)
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (canRebase) {
                    Button(
                        onClick = onRebase,
                        enabled = !isBusy,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.conflict_action_rebase),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
                if (canQuarantine) {
                    FilledTonalButton(
                        onClick = {
                            haptics.click()
                            showQuarantineDialog = true
                        },
                        enabled = !isBusy,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.conflict_action_takeover),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
                if (!canRebase && !canQuarantine) {
                    FilledTonalButton(
                        onClick = onOpenSettings,
                        enabled = !isBusy,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.nav_settings),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }

    if (showQuarantineDialog) {
        AlertDialog(
            onDismissRequest = { showQuarantineDialog = false },
            shape = MaterialTheme.shapes.extraLarge,
            title = {
                Text(
                    text = stringResource(R.string.conflict_takeover_dialog_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.conflict_takeover_dialog_body, moduleName),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showQuarantineDialog = false
                        onQuarantine()
                    },
                    shapes = ButtonDefaults.shapes()
                ) {
                    Text(stringResource(R.string.conflict_takeover_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        haptics.click()
                        showQuarantineDialog = false
                    },
                    shapes = ButtonDefaults.shapes()
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AtmosRemoteHeroCard(
    isVisible: Boolean = true,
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
    onToggleDolby: (Boolean) -> Unit,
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
    val powerPulseElapsedState = rememberPausedElapsedMillisState(isVisible && isToggling)

    val waveEnergy = if (dolbyEnabled) {
        0.58f + (activeFeatureCount.coerceIn(0, 6) * 0.07f)
    } else {
        0f
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            AtmosWaveBackdrop(
                isVisible = isVisible,
                active = dolbyEnabled,
                energy = waveEnergy,
                waveColor = if (dolbyEnabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                modifier = Modifier
                    .matchParentSize()
                    .clip(MaterialTheme.shapes.extraLarge)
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
                        shape = DaxShapeTokens.pill,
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
                            Icon(
                                imageVector = when {
                                    rawRouteLabel.contains("bluetooth", ignoreCase = true) -> DaxIcons.Bluetooth
                                    rawRouteLabel.contains("headphone", ignoreCase = true) ||
                                        rawRouteLabel.contains("usb", ignoreCase = true) -> DaxIcons.Headphones
                                    else -> DaxIcons.Speaker
                                },
                                contentDescription = null,
                                tint = contentColor,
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
                                        shape = DaxShapeTokens.pill,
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
                                        shape = DaxShapeTokens.pill,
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
                                            Icon(
                                                imageVector = DaxIcons.Reset,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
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
                        val statusSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
                        AnimatedContent(
                            targetState = dolbyEnabled,
                            transitionSpec = {
                                fadeIn(statusSpec) togetherWith fadeOut(statusSpec)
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
                            .toggleable(
                                value = dolbyEnabled,
                                enabled = !isToggling,
                                role = Role.Switch,
                                onValueChange = onToggleDolby
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = DaxIcons.Power,
                                contentDescription = stringResource(R.string.ov_cd_dolby_power),
                                tint = powerOrbFg,
                                modifier = Modifier.size(26.dp).graphicsLayer {
                                    alpha = if (isToggling) powerAlphaFromElapsed(powerPulseElapsedState.value) else 1f
                                }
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
                                shape = DaxShapeTokens.pill,
                                color = contentColor.copy(alpha = 0.10f)
                            ) {
                                Text(
                                    text = daxVersionLabel,
                                    style = DaxTextStyles.monoLabelMedium,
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
                                shape = DaxShapeTokens.pill,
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
    isVisible: Boolean = true,
    active: Boolean,
    energy: Float,
    waveColor: Color,
    modifier: Modifier = Modifier
) {
    val elapsedState = rememberPausedElapsedMillisState(isVisible && active)
    val animatedEnergyState = animateFloatAsState(
        targetValue = if (active) energy else 0.03f,
        animationSpec = MaterialTheme.motionScheme.slowSpatialSpec(),
        label = "atmosWaveEnergy"
    )
    val paths = remember { List(3) { Path() } }
    val frequencyMultipliers = remember { floatArrayOf(1.0f, 1.65f, 0.7f) }
    val amplitudeMultipliers = remember { floatArrayOf(1.0f, 0.65f, 0.45f) }
    val alphaMultipliers = remember { floatArrayOf(0.14f, 0.09f, 0.06f) }
    val speedMultipliers = remember { floatArrayOf(1f, -1f, 2f) }

    Canvas(modifier = modifier) {
        val phase = wavePhaseFromElapsed(elapsedState.value)
        val w = size.width
        val h = size.height
        val baseY = h * 0.52f
        val maxAmp = h * 0.14f * animatedEnergyState.value
        val steps = 48

        paths.forEachIndexed { idx, path ->
            val freqMul = frequencyMultipliers[idx]
            val ampMul = amplitudeMultipliers[idx]
            val alpha = alphaMultipliers[idx]
            path.rewind()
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
    dolbyEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeAccent = checked && dolbyEnabled
    val interactionSource = remember { MutableInteractionSource() }
    val pressScaleState = rememberTapScaleState(interactionSource, pressedScale = 0.96f)
    val badgeFade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val borderWidth = animateDpAsState(
        targetValue = if (checked) 1.5.dp else 1.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "quickTileBorderWidth"
    )
    val container = animateColorAsState(
        targetValue = if (checked) {
            if (activeAccent) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            }
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "quickTileBg"
    )
    val border = animateColorAsState(
        targetValue = if (checked) {
            if (activeAccent) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            }
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "quickTileBorder"
    )
    val fg = animateColorAsState(
        targetValue = if (checked) {
            if (activeAccent) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSecondaryContainer
            }
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "quickTileFg"
    )
    val pillBg = animateColorAsState(
        targetValue = if (checked) {
            if (activeAccent) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            }
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "quickTilePillBg"
    )
    val pillFg = animateColorAsState(
        targetValue = if (checked) {
            if (activeAccent) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSecondaryContainer
            }
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "quickTilePillFg"
    )

    Card(
        onClick = { onToggle(!checked) },
        interactionSource = interactionSource,
        modifier = modifier
            .height(84.dp)
            .graphicsLayer {
                val s = pressScaleState.value
                scaleX = s
                scaleY = s
            }
            .daxTileBorder(DaxShapeTokens.compactCard, borderWidth, border),
        shape = DaxShapeTokens.compactCard,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind { drawRect(container.value) }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = DaxIcons.forQuickToggle(kind),
                    contentDescription = null,
                    tint = if (activeAccent) {
                        MaterialTheme.colorScheme.primary
                    } else if (checked) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(21.dp)
                )
                AnimatedContent(
                    targetState = checked,
                    modifier = Modifier
                        .clip(DaxShapeTokens.pill)
                        .drawBehind { drawRect(pillBg.value) },
                    transitionSpec = {
                        (fadeIn(badgeFade) togetherWith fadeOut(badgeFade)) using null
                    },
                    contentAlignment = Alignment.Center,
                    label = "quickTileState"
                ) { isOn ->
                    Text(
                        text = stringResource(if (isOn) R.string.ov_state_on else R.string.ov_state_off),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = { pillFg.value },
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (checked) FontWeight.Bold else FontWeight.SemiBold,
                color = { fg.value },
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
