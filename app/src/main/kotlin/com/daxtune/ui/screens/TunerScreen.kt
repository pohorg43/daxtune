package com.daxtune.ui.screens

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonSize
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.model.BassMbdrcBand
import com.daxtune.core.model.DaxDocument
import com.daxtune.core.model.DaxScale
import com.daxtune.core.model.ParamUnit
import com.daxtune.core.model.ParameterRegistry
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.charts.CurvePoint
import com.daxtune.ui.charts.VolumeLevelerCanvas
import com.daxtune.ui.charts.DspCurveCanvas
import com.daxtune.ui.charts.EqualizerCardHeader
import com.daxtune.ui.charts.MbdrcEditorCanvas
import com.daxtune.ui.components.DolbyRouteAndProfileSelector
import com.daxtune.ui.components.DaxSectionCard
import com.daxtune.ui.components.DaxSliderRow
import com.daxtune.ui.components.ExpressiveConnectedToggleGroup
import com.daxtune.ui.components.ExpressiveLoadingIndicator
import com.daxtune.ui.components.rememberDaxHaptics
import com.daxtune.ui.theme.DaxDimens
import com.daxtune.ui.theme.DaxShapeTokens
import kotlin.math.roundToInt

private enum class TunerSection { EQ, PEQ, IEQ, OPTIMIZER, BASS, STAGE, DYNAMICS, REGULATOR, PROPS }

private val TunerSectionSaver = listSaver<TunerSection, String>(
    save = { listOf(it.name) },
    restore = { saved ->
        val name = saved.firstOrNull()
        TunerSection.entries.firstOrNull { it.name == name } ?: TunerSection.EQ
    }
)

/** Content width at/above which the side-panel + main-pane split is shown. */
private val TunerWideMinWidth = 1000.dp

/** Width of the independently scrolling category/route panel in the wide split. */
private val TunerPanelWidth = 312.dp

@Composable
fun TunerScreen(controller: DaxTuneController) {
    val workDoc = controller.workingDocument
    val baseDoc = controller.baseDocument
    if (workDoc == null || baseDoc == null) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ExpressiveLoadingIndicator(size = 56.dp)
            Text(stringResource(R.string.status_probing))
        }
        return
    }

    // All local UI state is saveable so it survives tab switches (the root
    // SaveableStateHolder in MainActivity), recreation, and section switches.
    // Enums are persisted by name via [TunerSectionSaver]; no DSP model objects
    // are saved (they live in the controller), only these plain flags/indices.
    var section by rememberSaveable(stateSaver = TunerSectionSaver) { mutableStateOf(TunerSection.EQ) }
    var geqLocked by rememberSaveable { mutableStateOf(false) }
    var ieqLocked by rememberSaveable { mutableStateOf(false) }
    var optimizerLocked by rememberSaveable { mutableStateOf(false) }
    var linkOptimizerChannels by rememberSaveable { mutableStateOf(false) }
    var editRightChannel by rememberSaveable { mutableStateOf(false) }
    var selectedMbdrcBand by rememberSaveable { mutableStateOf(0) }
    var mbdrcLocked by rememberSaveable { mutableStateOf(false) }

    // REGULATOR only exists when expert mode is unlocked. If expert mode is
    // turned off while REGULATOR is selected, fall back to EQ for display but
    // keep the saved [section] untouched so re-enabling expert mode restores it.
    val active = if (section == TunerSection.REGULATOR && !controller.expertModeUnlocked) {
        TunerSection.EQ
    } else {
        section
    }

    // Per-section saveable holder: each editor branch keeps its own subtree
    // state (scroll positions, collapsible cards, curves) while switching
    // sections, including sections we are not currently showing.
    val sectionStateHolder = rememberSaveableStateHolder()

    // Documents and the active section are passed as movable parameters (not
    // captured) because edits replace them with immutable copies on every
    // recomposition. Lock/channel/MBDRC flag VALUES are NOT parameters (the
    // movable factories cap at 4 params): they are read through the
    // rememberUpdatedState snapshots below, while setters/holders/controller
    // are stable instances. The movable lambdas are `remember`ed for stable
    // identity, so they can never observe stale state after moving branches.
    // One hoisted scroll state per section, each in a stable keyed scope.
    // rememberScrollState() saves its own state, and the root holder in
    // MainActivity retains all eight across tab switches; the keyed scopes
    // keep each section's position across section switches and across the
    // compact/wide layout moves. No banking/restoring effects, no races.
    // The panel gets its own independent state for the wide split.
    val panelScrollState = rememberScrollState()
    val mainScrollStates = TunerSection.entries.associateWith { sectionKey ->
        key(sectionKey.name) { rememberScrollState() }
    }
    val mainScrollState = mainScrollStates.getValue(active)

    // Flag values are read through updated-state snapshots so a remembered
    // movable lambda always observes the latest lock/channel/MBDRC values.
    // documents/active arrive as movable parameters; controllers and the
    // holders/setter lambdas below are stable instances.
    val latestGeqLocked by rememberUpdatedState(geqLocked)
    val latestIeqLocked by rememberUpdatedState(ieqLocked)
    val latestOptimizerLocked by rememberUpdatedState(optimizerLocked)
    val latestLinkOptimizerChannels by rememberUpdatedState(linkOptimizerChannels)
    val latestEditRightChannel by rememberUpdatedState(editRightChannel)
    val latestSelectedMbdrcBand by rememberUpdatedState(selectedMbdrcBand)
    val latestMbdrcLocked by rememberUpdatedState(mbdrcLocked)

    // Moved as-is between compact (top of the column) and wide (side panel)
    // layouts so the selector keeps its internal state (expanded profile
    // tiles, tuning sheet).
    val panelContent = remember {
        movableContentOf<DaxTuneController, DaxDocument, TunerSection, Boolean> { controllerNow, workDocNow, activeNow, isWide ->
            TunerPanel(
                controller = controllerNow,
                workDoc = workDocNow,
                active = activeNow,
                isWidePanel = isWide,
                panelScrollState = panelScrollState,
                onSelectSection = { section = it }
            )
        }
    }

    // The selected section editor. Moved as-is between the compact single
    // column and the wide main pane so switching layout branch keeps local
    // state (locks/collapsibles are hoisted above; per-section state lives in
    // [sectionStateHolder], keyed by the active section).
    val editorContent = remember {
        movableContentOf<DaxTuneController, DaxDocument, DaxDocument, TunerSection> { controllerNow, workDocNow, baseDocNow, activeNow ->
            sectionStateHolder.SaveableStateProvider(activeNow.name) {
                TunerSectionEditor(
                    controller = controllerNow,
                    workDoc = workDocNow,
                    baseDoc = baseDocNow,
                    active = activeNow,
                    geqLocked = latestGeqLocked,
                    onGeqLockedChange = { geqLocked = it },
                    ieqLocked = latestIeqLocked,
                    onIeqLockedChange = { ieqLocked = it },
                    optimizerLocked = latestOptimizerLocked,
                    onOptimizerLockedChange = { optimizerLocked = it },
                    linkOptimizerChannels = latestLinkOptimizerChannels,
                    onLinkOptimizerChannelsChange = { linkOptimizerChannels = it },
                    editRightChannel = latestEditRightChannel,
                    onEditRightChannelChange = { editRightChannel = it },
                    selectedMbdrcBand = latestSelectedMbdrcBand,
                    onSelectedMbdrcBandChange = { selectedMbdrcBand = it },
                    mbdrcLocked = latestMbdrcLocked,
                    onMbdrcLockedChange = { mbdrcLocked = it }
                )
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        if (maxWidth >= TunerWideMinWidth) {
            // True adaptive split: independently scrolling ~312dp panel holding
            // category selection + route/profile selector, and the selected
            // editor in its own scrolling main pane. The two panes never nest
            // vertical scrolls (the editor content itself does not scroll).
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .width(TunerPanelWidth)
                        .fillMaxHeight()
                ) {
                    panelContent(controller, workDoc, active, true)
                }
                VerticalDivider()
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(mainScrollState)
                        .padding(horizontal = DaxDimens.screenHorizontal, vertical = DaxDimens.tunerScreenVertical),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    editorContent(controller, workDoc, baseDoc, active)
                    Spacer(Modifier.height(12.dp))
                }
            }
        } else {
            // Compact (unchanged behaviour): horizontal category row, route
            // selector and the selected editor in a single scrolling column.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(mainScrollState)
                    .padding(horizontal = DaxDimens.screenHorizontal, vertical = DaxDimens.tunerScreenVertical),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                panelContent(controller, workDoc, active, false)
                editorContent(controller, workDoc, baseDoc, active)
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

/**
 * Category selection plus the route/profile selector.
 *
 * In the wide split this is the side panel: a vertical chip list inside its
 * own independently scrolling column. In compact width it is the existing
 * horizontal chip row plus selector, with no own scroll (the enclosing
 * column scrolls) — behaviour unchanged from before the adaptive split.
 */
@Composable
private fun TunerPanel(
    controller: DaxTuneController,
    workDoc: DaxDocument,
    active: TunerSection,
    isWidePanel: Boolean,
    panelScrollState: ScrollState,
    onSelectSection: (TunerSection) -> Unit
) {
    val haptics = rememberDaxHaptics()
    val chipScrollState = rememberScrollState()
    val routeSelectorStateHolder = rememberSaveableStateHolder()
    val chipShapes = ToggleButtonDefaults.shapesFor(ToggleButtonSize.Small)
    val onSelect = { picked: TunerSection ->
        haptics.click()
        onSelectSection(picked)
    }

    @Composable
    fun TunerChip(target: TunerSection, @StringRes labelRes: Int) {
        ToggleButton(
            checked = active == target,
            onCheckedChange = { if (it) onSelect(target) },
            buttonSize = ToggleButtonSize.Small,
            shapes = chipShapes,
            modifier = (if (isWidePanel) Modifier.fillMaxWidth() else Modifier)
                .semantics { role = Role.RadioButton }
        ) {
            Text(stringResource(labelRes))
        }
    }

    val chipsContent: @Composable ColumnScope.() -> Unit = {
        if (isWidePanel) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TunerChip(TunerSection.EQ, R.string.cat_eq)
                TunerChip(TunerSection.PEQ, R.string.cat_peq)
                TunerChip(TunerSection.IEQ, R.string.cat_ieq)
                TunerChip(TunerSection.OPTIMIZER, R.string.cat_optimizer)
                TunerChip(TunerSection.BASS, R.string.cat_bass)
                TunerChip(TunerSection.STAGE, R.string.cat_stage)
                TunerChip(TunerSection.DYNAMICS, R.string.cat_dynamics)
                if (controller.expertModeUnlocked) {
                    TunerChip(TunerSection.REGULATOR, R.string.cat_regulator)
                }
                TunerChip(TunerSection.PROPS, R.string.cat_props)
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(chipScrollState),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TunerChip(TunerSection.EQ, R.string.cat_eq)
                TunerChip(TunerSection.PEQ, R.string.cat_peq)
                TunerChip(TunerSection.IEQ, R.string.cat_ieq)
                TunerChip(TunerSection.OPTIMIZER, R.string.cat_optimizer)
                TunerChip(TunerSection.BASS, R.string.cat_bass)
                TunerChip(TunerSection.STAGE, R.string.cat_stage)
                TunerChip(TunerSection.DYNAMICS, R.string.cat_dynamics)
                if (controller.expertModeUnlocked) {
                    TunerChip(TunerSection.REGULATOR, R.string.cat_regulator)
                }
                TunerChip(TunerSection.PROPS, R.string.cat_props)
            }
        }
        // Clean ColorOS-inspired + M3 Expressive Route, Tuning Sheet & 2x2 Native Dolby Profile Tiles
        if (active != TunerSection.PROPS) {
            val matchingTunings = remember(workDoc.tunings, controller.selectedEndpoint) {
                workDoc.tunings.filter { it.endpointType == controller.selectedEndpoint }
            }
            routeSelectorStateHolder.SaveableStateProvider("route-selector") {
                DolbyRouteAndProfileSelector(
                    selectedEndpoint = controller.selectedEndpoint,
                    detectedRouteLabel = controller.detectedRouteLabel,
                    selectedProfileId = controller.selectedProfileId,
                    selectedTuningName = controller.selectedTuningName,
                    systemActiveTuningName = controller.realActiveTuningName,
                    profiles = workDoc.profiles,
                    matchingTunings = matchingTunings,
                    showUnusedProfiles = controller.showUnusedProfiles,
                    onSelectEndpoint = { controller.selectEndpointAndTuning(it) },
                    onSelectProfile = { profile -> controller.selectProfileAndMatchTuning(profile.id, profile.name) },
                    onSelectTuning = { controller.selectedTuningName = it },
                    onRefreshLiveState = { controller.detectActiveAudioRoute(autoSelect = false) }
                )
            }
        }
    }

    Column(
        modifier = if (isWidePanel) {
            Modifier
                .fillMaxSize()
                .verticalScroll(panelScrollState)
                .padding(horizontal = DaxDimens.screenHorizontal, vertical = DaxDimens.tunerScreenVertical)
        } else {
            Modifier.fillMaxWidth()
        },
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = chipsContent
    )
}

/**
 * The selected section editor, extracted verbatim from the original single
 * column. Hoisted flags (locks, channel flags, MBDRC band) arrive as values
 * with change callbacks; DSP edits still go through [controller] exactly as
 * before (same haptics touch points, parameters and slider physics).
 */
@Composable
private fun TunerSectionEditor(
    controller: DaxTuneController,
    workDoc: DaxDocument,
    baseDoc: DaxDocument,
    active: TunerSection,
    geqLocked: Boolean,
    onGeqLockedChange: (Boolean) -> Unit,
    ieqLocked: Boolean,
    onIeqLockedChange: (Boolean) -> Unit,
    optimizerLocked: Boolean,
    onOptimizerLockedChange: (Boolean) -> Unit,
    linkOptimizerChannels: Boolean,
    onLinkOptimizerChannelsChange: (Boolean) -> Unit,
    editRightChannel: Boolean,
    onEditRightChannelChange: (Boolean) -> Unit,
    selectedMbdrcBand: Int,
    onSelectedMbdrcBandChange: (Int) -> Unit,
    mbdrcLocked: Boolean,
    onMbdrcLockedChange: (Boolean) -> Unit
) {
    val selectedProfile = workDoc.profiles.firstOrNull { it.id == controller.selectedProfileId }
        ?: workDoc.profiles.firstOrNull()
    val selectedTuning = workDoc.tunings.firstOrNull { it.name == controller.selectedTuningName }
        ?: workDoc.tunings.firstOrNull()
    val baseTuning = baseDoc.tunings.firstOrNull { it.name == selectedTuning?.name }

    when (active) {
        TunerSection.EQ -> {
                val geq = workDoc.geqPresets.firstOrNull { it.id == controller.selectedProfileId }
                val baseGeq = baseDoc.geqPresets.firstOrNull { it.id == controller.selectedProfileId }
                val ep = selectedProfile?.endpoints?.get(controller.selectedEndpoint)
                val spec = ParameterRegistry.findByTag("graphic-equalizer-bands")
                val minR = if (controller.expertModeUnlocked) (spec?.hardMin ?: -576) else (spec?.standardMin ?: -192)
                val maxR = if (controller.expertModeUnlocked) (spec?.hardMax ?: 576) else (spec?.standardMax ?: 192)
                val geqHasChanges = remember(geq, baseGeq) {
                    geq != null && baseGeq != null && geq.bands.indices.any { i ->
                        baseGeq.bands.getOrNull(i)?.gainRaw != geq.bands[i].gainRaw
                    }
                }

                ExpressiveTunerCard {
                    EqualizerCardHeader(
                        title = "GEQ",
                        checked = ep?.getBool("graphic-equalizer-enable"),
                        onCheckedChange = if (ep != null) {
                            { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "graphic-equalizer-enable", it.toString()) }
                        } else null,
                        canReset = geqHasChanges && !geqLocked,
                        onReset = geq?.let { g -> { controller.resetGeqPreset(g.id) } },
                        isLocked = geqLocked,
                        onLockToggle = { onGeqLockedChange(it) }
                    )
                    if (geq != null) {
                        val geqWorkingPoints = remember(geq) {
                            geq.bands.map { CurvePoint(it.frequencyHz, it.gainRaw) }
                        }
                        val geqBasePoints = remember(baseGeq) {
                            baseGeq?.bands?.map { CurvePoint(it.frequencyHz, it.gainRaw) }.orEmpty()
                        }
                        DspCurveCanvas(
                            workingPoints = geqWorkingPoints,
                            basePoints = geqBasePoints,
                            minRaw = minR,
                            maxRaw = maxR,
                            enabled = ep?.getBool("graphic-equalizer-enable") == true,
                            showHeader = false,
                            externalLocked = geqLocked,
                            onPointChanged = { idx, newRaw -> controller.updateGeqBand(geq.id, idx, newRaw) }
                        )
                    }
                }
            }

        TunerSection.PEQ -> {
                if (selectedTuning != null && selectedTuning.params.containsKey("complex-equalizer-enable")) {
                    ComplexEqSection(
                        controller = controller,
                        selectedTuning = selectedTuning,
                        baseTuning = baseTuning
                    )
                } else {
                    ExpressiveTunerCard {
                        Text(
                            text = stringResource(R.string.ceq_unavailable),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

        TunerSection.IEQ -> {
                val ep = selectedProfile?.endpoints?.get(controller.selectedEndpoint)
                val activeIeqId = ep?.selectedIeqPresetId ?: workDoc.ieqPresets.firstOrNull()?.id
                val activeIeq = workDoc.ieqPresets.firstOrNull { it.id == activeIeqId }
                val baseIeq = baseDoc.ieqPresets.firstOrNull { it.id == activeIeqId }
                val ieqHasChanges = remember(activeIeq, baseIeq) {
                    activeIeq != null && baseIeq != null && activeIeq.bands.indices.any { i ->
                        baseIeq.bands.getOrNull(i)?.gainRaw != activeIeq.bands[i].gainRaw
                    }
                }

                ExpressiveTunerCard {
                    EqualizerCardHeader(
                        title = "IEQ",
                        checked = ep?.getBool("ieq-enable"),
                        onCheckedChange = if (ep != null) {
                            { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "ieq-enable", it.toString()) }
                        } else null,
                        canReset = ieqHasChanges && !ieqLocked,
                        onReset = activeIeq?.let { p -> { controller.resetIeqPreset(p.id) } },
                        isLocked = ieqLocked,
                        onLockToggle = { onIeqLockedChange(it) }
                    )
                    if (ep != null) {
                        TunerSliderParamRow(
                            label = "IEQ Amount",
                            rawValue = ep.getInt("ieq-amount", 5),
                            minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "ieq-amount", it.toString()) },
                            enabled = !ieqLocked
                        )
                        if (workDoc.ieqPresets.isNotEmpty()) {
                            val activeIeqIdx = workDoc.ieqPresets.indexOfFirst { it.id == ep.selectedIeqPresetId }
                            ExpressiveConnectedToggleGroup(
                                options = workDoc.ieqPresets.map { ieqP ->
                                    ieqP.name.ifBlank { "#${ieqP.id}" }.replaceFirstChar { it.uppercase() }
                                },
                                selectedIndex = activeIeqIdx,
                                onSelected = { idx ->
                                    val chosen = workDoc.ieqPresets.getOrNull(idx) ?: return@ExpressiveConnectedToggleGroup
                                    controller.updateProfileEndpointIeqPreset(selectedProfile.id, ep.endpointId, chosen.id)
                                },
                                enabled = !ieqLocked,
                                height = 40.dp
                            )
                        }
                    }
                    if (activeIeq != null) {
                        // Registry fallback mirrors the ieq-bands spec
                        // (-30..+30 dB hard, -12..+16 dB standard) so a missing
                        // registry entry degrades instead of crashing.
                        val ieqSpec = ParameterRegistry.findByTag("ieq-bands")
                        val ieqWorkingPoints = remember(activeIeq) {
                            activeIeq.bands.map { CurvePoint(it.frequencyHz, it.gainRaw) }
                        }
                        val ieqBasePoints = remember(baseIeq) {
                            baseIeq?.bands?.map { CurvePoint(it.frequencyHz, it.gainRaw) }.orEmpty()
                        }
                        DspCurveCanvas(
                            workingPoints = ieqWorkingPoints,
                            basePoints = ieqBasePoints,
                            minRaw = if (controller.expertModeUnlocked) (ieqSpec?.hardMin ?: -480) else (ieqSpec?.standardMin ?: -192),
                            maxRaw = if (controller.expertModeUnlocked) (ieqSpec?.hardMax ?: 480) else (ieqSpec?.standardMax ?: 256),
                            accentColor = MaterialTheme.colorScheme.secondary,
                            enabled = ep?.getBool("ieq-enable") == true,
                            showHeader = false,
                            externalLocked = ieqLocked,
                            onPointChanged = { idx, newRaw -> controller.updateIeqBand(activeIeq.id, idx, newRaw) }
                        )
                    }
                }
            }

        TunerSection.OPTIMIZER -> {
                if (selectedTuning != null) {
                    val spec = ParameterRegistry.findByTag("audio-optimizer-bands")
                    val minR = if (controller.expertModeUnlocked) (spec?.hardMin ?: -480) else (spec?.standardMin ?: -192)
                    val maxR = if (controller.expertModeUnlocked) (spec?.hardMax ?: 480) else (spec?.standardMax ?: 192)
                    val optHasChanges = remember(selectedTuning.optimizerBands, baseTuning?.optimizerBands) {
                        baseTuning != null && selectedTuning.optimizerBands.indices.any { i ->
                            val cur = selectedTuning.optimizerBands[i]
                            val base = baseTuning.optimizerBands.getOrNull(i)
                            base?.gainLeftRaw != cur.gainLeftRaw || base?.gainRightRaw != cur.gainRightRaw
                        }
                    }

                    ExpressiveTunerCard {
                        EqualizerCardHeader(
                            title = "Audio Optimizer",
                            checked = selectedTuning.getBool("audio-optimizer-enable"),
                            onCheckedChange = { controller.updateTuningParam(selectedTuning.name, "audio-optimizer-enable", it.toString()) },
                            canReset = optHasChanges && !optimizerLocked,
                            onReset = { controller.resetOptimizerBands(selectedTuning.name) },
                            isLocked = optimizerLocked,
                            onLockToggle = { onOptimizerLockedChange(it) }
                        )
                        val optModeIdx = when {
                            linkOptimizerChannels -> 0
                            !editRightChannel -> 1
                            else -> 2
                        }
                        ExpressiveConnectedToggleGroup(
                            options = listOf(stringResource(R.string.link_lr_channels), "L", "R"),
                            selectedIndex = optModeIdx,
                            onSelected = { idx ->
                                when (idx) {
                                    0 -> onLinkOptimizerChannelsChange(true)
                                    1 -> {
                                        onLinkOptimizerChannelsChange(false)
                                        onEditRightChannelChange(false)
                                    }
                                    else -> {
                                        onLinkOptimizerChannelsChange(false)
                                        onEditRightChannelChange(true)
                                    }
                                }
                            },
                            height = 38.dp
                        )
                        val optEditRight = !linkOptimizerChannels && editRightChannel
                        val optWorkingPoints = remember(selectedTuning.optimizerBands, optEditRight) {
                            selectedTuning.optimizerBands.map {
                                CurvePoint(it.frequencyHz, if (optEditRight) it.gainRightRaw else it.gainLeftRaw)
                            }
                        }
                        val optBasePoints = remember(baseTuning?.optimizerBands, optEditRight) {
                            baseTuning?.optimizerBands?.map {
                                CurvePoint(it.frequencyHz, if (optEditRight) it.gainRightRaw else it.gainLeftRaw)
                            }.orEmpty()
                        }
                        DspCurveCanvas(
                            workingPoints = optWorkingPoints,
                            basePoints = optBasePoints,
                            minRaw = minR,
                            maxRaw = maxR,
                            enabled = selectedTuning.getBool("audio-optimizer-enable"),
                            showHeader = false,
                            externalLocked = optimizerLocked,
                            onPointChanged = { idx, newRaw ->
                                val cur = selectedTuning.optimizerBands.getOrNull(idx) ?: return@DspCurveCanvas
                                if (linkOptimizerChannels) {
                                    controller.updateOptimizerBand(selectedTuning.name, idx, newRaw, newRaw)
                                } else if (editRightChannel) {
                                    controller.updateOptimizerBand(selectedTuning.name, idx, cur.gainLeftRaw, newRaw)
                                } else {
                                    controller.updateOptimizerBand(selectedTuning.name, idx, newRaw, cur.gainRightRaw)
                                }
                            }
                        )
                    }
                }
            }

        TunerSection.BASS -> {
                if (selectedTuning != null) {
                    val ep = selectedProfile?.endpoints?.get(controller.selectedEndpoint)
                    BassEnhancerSection(
                        controller = controller,
                        selectedProfile = selectedProfile,
                        ep = ep,
                        selectedTuning = selectedTuning,
                        baseTuning = baseTuning
                    )

                    VirtualBassSection(
                        controller = controller,
                        selectedProfile = selectedProfile,
                        ep = ep,
                        selectedTuning = selectedTuning,
                        baseTuning = baseTuning
                    )

                    // Card 2: Bass MBDRC (8-Band Multi-Band DRC — decoded from libswdap_sp.so)
                    val mbdrcBands = remember(selectedTuning) { selectedTuning.getBassMbdrcBands() }
                    val baseMbdrcBands = remember(baseTuning) { baseTuning?.getBassMbdrcBands().orEmpty() }
                    if (selectedTuning.params.containsKey("bass-mbdrc-enable") || mbdrcBands.isNotEmpty()) {
                        MbdrcEditorCanvas(
                            title = stringResource(R.string.tuner_section_mbdrc),
                            workingBands = mbdrcBands,
                            baseBands = baseMbdrcBands,
                            enabled = selectedTuning.getBool("bass-mbdrc-enable"),
                            selectedBandIndex = selectedMbdrcBand,
                            locked = mbdrcLocked,
                            onEnabledChange = {
                                controller.updateTuningParam(selectedTuning.name, "bass-mbdrc-enable", it.toString())
                            },
                            onBandSelected = onSelectedMbdrcBandChange,
                            onBandChanged = { index, updated ->
                                controller.updateBassMbdrcBand(selectedTuning.name, index, updated)
                            },
                            onCopyBandToAll = {
                                val sourceIndex = selectedMbdrcBand.coerceIn(0, mbdrcBands.lastIndex)
                                val source = mbdrcBands[sourceIndex]
                                controller.updateAllBassMbdrcBands(
                                    selectedTuning.name,
                                    List(BassMbdrcBand.BAND_COUNT) { source }
                                )
                            },
                            onResetAll = { controller.resetBassMbdrcBands(selectedTuning.name) },
                            onResetBand = { index ->
                                baseMbdrcBands.getOrNull(index)?.let {
                                    controller.updateBassMbdrcBand(selectedTuning.name, index, it)
                                }
                            },
                            onLockChange = onMbdrcLockedChange
                        )
                    }


                }
            }

        TunerSection.STAGE -> {
                if (selectedTuning != null) {
                    StageSection(controller, selectedProfile, selectedProfile?.endpoints?.get(controller.selectedEndpoint), selectedTuning, baseTuning)
                }
            }

        TunerSection.DYNAMICS -> {
                val ep = selectedProfile?.endpoints?.get(controller.selectedEndpoint)
                if (ep != null && selectedTuning != null) {
                    // Registry fallbacks mirror the specs (0..+12 dB hard,
                    // 0..+6 dB standard) so a missing entry degrades, not crashes.
                    val vmbSpec = ParameterRegistry.findByTag("volmax-boost")
                    val calSpec = ParameterRegistry.findByTag("calibration-boost")
                    val baseEndpoint = baseDoc.profiles
                        .firstOrNull { it.id == selectedProfile.id }
                        ?.endpoints?.get(ep.endpointId)
                    var levelerLocked by rememberSaveable(selectedTuning.name, ep.endpointId) {
                        mutableStateOf(false)
                    }
                    val levelerEnableTag = "volume-leveler-enable"
                    val levelerAmountTag = "volume-leveler-amount"
                    val levelerInTag = "volume-leveler-in-target"
                    val levelerOutTag = "volume-leveler-out-target"
                    val levelerCompressorTag = "volume-leveler-compressor-enable"
                    val levelerEndpointTags = listOf(
                        levelerEnableTag,
                        levelerAmountTag,
                        levelerInTag,
                        levelerOutTag
                    )
                    val hasLevelerEndpointChanges = baseEndpoint != null && levelerEndpointTags.any { tag ->
                        baseEndpoint.params.containsKey(tag) && when (tag) {
                            levelerEnableTag -> ep.getBool(tag) != baseEndpoint.getBool(tag)
                            else -> ep.params[tag]?.value != baseEndpoint.params[tag]?.value
                        }
                    }
                    val baseCompressorValue = baseTuning?.params?.get(levelerCompressorTag)?.value
                    val hasCompressorChange = baseCompressorValue != null &&
                        selectedTuning.getBool(levelerCompressorTag) != baseTuning.getBool(levelerCompressorTag)
                    val canResetLeveler = !levelerLocked &&
                        (hasLevelerEndpointChanges || hasCompressorChange)

                    // Card 1: Volume Leveler (canvas + amount/target sliders + compressor)
                    // The lock keeps covering all leveler edits below the master switch
                    // (targets, amount, compressor); the master switch stays active.
                    ExpressiveTunerCard {
                        EqualizerCardHeader(
                            title = stringResource(R.string.tuner_section_leveler),
                            checked = ep.getBool(levelerEnableTag),
                            onCheckedChange = { next ->
                                controller.updateProfileEndpointParam(
                                    selectedProfile.id, ep.endpointId, levelerEnableTag, next.toString()
                                )
                            },
                            canReset = canResetLeveler,
                            onReset = {
                                if (hasLevelerEndpointChanges) {
                                    listOf(levelerAmountTag, levelerInTag, levelerOutTag).forEach { tag ->
                                        baseEndpoint.params[tag]?.value?.let { raw ->
                                            if (ep.params[tag]?.value != raw) {
                                                controller.updateProfileEndpointParam(
                                                    selectedProfile.id, ep.endpointId, tag, raw
                                                )
                                            }
                                        }
                                    }
                                    if (baseEndpoint.params.containsKey(levelerEnableTag)) {
                                        controller.updateProfileEndpointParam(
                                            selectedProfile.id,
                                            ep.endpointId,
                                            levelerEnableTag,
                                            baseEndpoint.getBool(levelerEnableTag).toString()
                                        )
                                    }
                                }
                                if (hasCompressorChange) {
                                    controller.updateTuningParam(
                                        selectedTuning.name, levelerCompressorTag, baseCompressorValue
                                    )
                                }
                            },
                            isLocked = levelerLocked,
                            onLockToggle = { levelerLocked = it }
                        )
                        VolumeLevelerCanvas(
                            amount = ep.getInt("volume-leveler-amount"),
                            inTargetRaw = ep.getInt(levelerInTag, -256),
                            outTargetRaw = ep.getInt(levelerOutTag, -256),
                            enabled = ep.getBool(levelerEnableTag),
                            isLocked = levelerLocked,
                            onTargetsChanged = { inRaw, outRaw ->
                                if (!levelerLocked) {
                                    val snappedIn = ((inRaw / 16f).roundToInt() * 16).coerceIn(-640, 0)
                                    val snappedOut = ((outRaw / 16f).roundToInt() * 16).coerceIn(-640, 0)
                                    if (ep.getInt(levelerInTag, -256) != snappedIn) {
                                        controller.updateProfileEndpointParam(
                                            selectedProfile.id, ep.endpointId, levelerInTag, snappedIn.toString()
                                        )
                                    }
                                    if (ep.getInt(levelerOutTag, -256) != snappedOut) {
                                        controller.updateProfileEndpointParam(
                                            selectedProfile.id, ep.endpointId, levelerOutTag, snappedOut.toString()
                                        )
                                    }
                                }
                            }
                        )
                        TunerSliderParamRow(
                            label = stringResource(R.string.tuner_leveler_amount),
                            rawValue = ep.getInt("volume-leveler-amount"),
                            minRaw = 0, maxRaw = 10, unit = ParamUnit.INTEGER,
                            onChanged = { if (!levelerLocked) controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, levelerAmountTag, it.toString()) },
                            enabled = !levelerLocked
                        )
                        TunerSliderParamRow(
                            label = stringResource(R.string.tuner_leveler_in_target),
                            rawValue = ep.getInt(levelerInTag, -256),
                            minRaw = -640, maxRaw = 0, unit = ParamUnit.SIXTEENTH_DB, dbFs = true,
                            onChanged = { if (!levelerLocked) controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, levelerInTag, it.toString()) },
                            enabled = !levelerLocked
                        )
                        TunerSliderParamRow(
                            label = stringResource(R.string.tuner_leveler_out_target),
                            rawValue = ep.getInt(levelerOutTag, -256),
                            minRaw = -640, maxRaw = 0, unit = ParamUnit.SIXTEENTH_DB, dbFs = true,
                            onChanged = { if (!levelerLocked) controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, levelerOutTag, it.toString()) },
                            enabled = !levelerLocked
                        )
                        BoolParamRow(
                            label = stringResource(R.string.tuner_leveler_compressor),
                            checked = selectedTuning.getBool(levelerCompressorTag),
                            onChecked = { if (!levelerLocked) controller.updateTuningParam(selectedTuning.name, levelerCompressorTag, it.toString()) },
                            enabled = !levelerLocked
                        )
                    }

                    // Card 1b: Volume Modeler & Limiter (split out of the leveler card)
                    ExpressiveTunerCard {
                        Text(
                            text = stringResource(R.string.volume_modeler_limiter_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.fillMaxWidth()
                        )
                        BoolParamRow(
                            label = "Volume Modeler",
                            checked = selectedProfile.getBool("volume-modeler-enable"),
                            onChecked = { controller.updateProfileParam(selectedProfile.id, "volume-modeler-enable", it.toString()) }
                        )
                        TunerSliderParamRow(
                            label = "Volume Modeler Calibration",
                            rawValue = selectedTuning.getInt("volume-modeler-calibration"),
                            minRaw = if (controller.expertModeUnlocked) -320 else -192,
                            maxRaw = if (controller.expertModeUnlocked) 320 else 192,
                            unit = ParamUnit.SIXTEENTH_DB,
                            onChanged = { controller.updateTuningParam(selectedTuning.name, "volume-modeler-calibration", it.toString()) }
                        )
                        TunerSliderParamRow(
                            label = "Volmax Boost",
                            rawValue = ep.getInt("volmax-boost"),
                            minRaw = 0,
                            maxRaw = if (controller.expertModeUnlocked) (vmbSpec?.hardMax ?: 192) else (vmbSpec?.standardMax ?: 96),
                            unit = ParamUnit.SIXTEENTH_DB,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "volmax-boost", it.toString()) }
                        )
                        TunerSliderParamRow(
                            label = "Calibration Boost",
                            rawValue = ep.getInt("calibration-boost"),
                            minRaw = 0,
                            maxRaw = if (controller.expertModeUnlocked) (calSpec?.hardMax ?: 192) else (calSpec?.standardMax ?: 96),
                            unit = ParamUnit.SIXTEENTH_DB,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "calibration-boost", it.toString()) }
                        )
                        TunerSliderParamRow(
                            label = "Peak Limiter Ceiling",
                            rawValue = ep.getInt("peak-value", 256),
                            minRaw = 1, maxRaw = 256, unit = ParamUnit.INTEGER,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "peak-value", it.toString()) }
                        )
                    }

                    // Card 2: Dialog Enhancer & Reverb Suppression
                    ExpressiveTunerCard {
                        BoolParamRow(
                            label = "Dialog Enhancer",
                            checked = ep.getBool("dialog-enhancer-enable"),
                            onChecked = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "dialog-enhancer-enable", it.toString()) }
                        )
                        TunerSliderParamRow(
                            label = "Dialog Enhancer Amount",
                            rawValue = ep.getInt("dialog-enhancer-amount"),
                            minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "dialog-enhancer-amount", it.toString()) }
                        )
                        TunerSliderParamRow(
                            label = "Dialog Enhancer Ducking",
                            rawValue = ep.getInt("dialog-enhancer-ducking"),
                            minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "dialog-enhancer-ducking", it.toString()) }
                        )
                        HorizontalDivider()
                        BoolParamRow(
                            label = "Reverb Suppression",
                            checked = selectedProfile.getBool("reverb-suppression-enable"),
                            onChecked = { controller.updateProfileParam(selectedProfile.id, "reverb-suppression-enable", it.toString()) }
                        )
                        TunerSliderParamRow(
                            label = "Reverb Suppression Amount",
                            rawValue = selectedProfile.getInt("reverb-suppression-amount"),
                            minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
                            onChanged = { controller.updateProfileParam(selectedProfile.id, "reverb-suppression-amount", it.toString()) }
                        )
                    }

                    // Card 3: Hearing Protection (collapsible)
                    CollapsibleTunerCard(title = stringResource(R.string.tuner_section_hearing)) {
                        BoolParamRow(
                            label = "Hearing Protection Enable",
                            checked = ep.getBool("hearing-protection-enable"),
                            onChecked = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "hearing-protection-enable", it.toString()) }
                        )
                        TunerSliderParamRow(
                            label = "RMS Attenuation Target",
                            rawValue = ep.getInt("hearing-protection-rms-attenuation-target"),
                            minRaw = -1280, maxRaw = 0, unit = ParamUnit.SIXTEENTH_DB,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "hearing-protection-rms-attenuation-target", it.toString()) }
                        )
                        TunerSliderParamRow(
                            label = "RMS Averaging Window",
                            rawValue = ep.getInt("hearing-protection-rms-averaging-time-win-len", 1),
                            minRaw = 1, maxRaw = 30, unit = ParamUnit.INTEGER,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "hearing-protection-rms-averaging-time-win-len", it.toString()) }
                        )
                        TunerSliderParamRow(
                            label = "Attenuation Attack",
                            rawValue = ep.getInt("hearing-protection-attenuation-attack-time", 200),
                            minRaw = 0, maxRaw = 6000, unit = ParamUnit.MILLISECONDS,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "hearing-protection-attenuation-attack-time", it.toString()) }
                        )
                        TunerSliderParamRow(
                            label = "Attenuation Release",
                            rawValue = ep.getInt("hearing-protection-attenuation-release-time", 10),
                            minRaw = 0, maxRaw = 6000, unit = ParamUnit.MILLISECONDS,
                            onChanged = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "hearing-protection-attenuation-release-time", it.toString()) }
                        )
                    }

                    // Card 4: Sibilance Suppressor (six-band L+R de-esser)
                    SibilanceSection(controller, selectedTuning, baseTuning)

                    // Card 5: Media Intelligence (all 6 MI steering toggles)
                    CollapsibleTunerCard(title = stringResource(R.string.tuner_section_mi)) {
                        BoolParamRow(
                            label = "MI IEQ Steering",
                            checked = selectedProfile.getBool("mi-ieq-steering-enable"),
                            onChecked = { controller.updateProfileParam(selectedProfile.id, "mi-ieq-steering-enable", it.toString()) }
                        )
                        BoolParamRow(
                            label = "MI DV Leveler Steering",
                            checked = selectedProfile.getBool("mi-dv-leveler-steering-enable"),
                            onChecked = { controller.updateProfileParam(selectedProfile.id, "mi-dv-leveler-steering-enable", it.toString()) }
                        )
                        BoolParamRow(
                            label = "MI Surround Compressor Steering",
                            checked = selectedProfile.getBool("mi-surround-compressor-steering-enable"),
                            onChecked = { controller.updateProfileParam(selectedProfile.id, "mi-surround-compressor-steering-enable", it.toString()) }
                        )
                        BoolParamRow(
                            label = "MI Adaptive Virtualizer Steering",
                            checked = selectedProfile.getBool("mi-adaptive-virtualizer-steering-enable"),
                            onChecked = { controller.updateProfileParam(selectedProfile.id, "mi-adaptive-virtualizer-steering-enable", it.toString()) }
                        )
                        BoolParamRow(
                            label = "MI Dialog Enhancer Steering",
                            checked = ep.getBool("mi-dialog-enhancer-steering-enable"),
                            onChecked = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "mi-dialog-enhancer-steering-enable", it.toString()) }
                        )
                        BoolParamRow(
                            label = "MI Virtualizer Binaural Steering",
                            checked = ep.getBool("mi-virtualizer-binaural-steering-enable"),
                            onChecked = { controller.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "mi-virtualizer-binaural-steering-enable", it.toString()) }
                        )
                    }
                }
            }

        TunerSection.REGULATOR -> {
                if (controller.expertModeUnlocked && selectedTuning != null) {
                    // Master switch stays active while locked (same rule as GEQ/
                    // IEQ/Optimizer); the lock covers every other regulator edit.
                    var regulatorLocked by rememberSaveable(selectedTuning.name) { mutableStateOf(false) }
                    val regEnableTag = "regulator-enable"
                    val regDistTag = "regulator-speaker-dist-enable"
                    val regOverdriveTag = "regulator-overdrive"
                    val regSlopeTag = "regulator-distortion-slope"
                    val regTimbreTag = "regulator-timbre-preservation"
                    val regStressTag = "regulator-stress-amount"
                    val regWorkingPoints = remember(selectedTuning.regulatorBands) {
                        selectedTuning.regulatorBands.map { CurvePoint(it.frequencyHz, it.thresholdHighRaw) }
                    }
                    val regBasePoints = remember(baseTuning?.regulatorBands) {
                        baseTuning?.regulatorBands?.map { CurvePoint(it.frequencyHz, it.thresholdHighRaw) }.orEmpty()
                    }
                    val stress = remember(selectedTuning) {
                        selectedTuning.getIntList(regStressTag)
                    }
                    val baseStress = remember(baseTuning) {
                        baseTuning?.getIntList(regStressTag).orEmpty()
                    }
                    val regHasChanges = remember(
                        selectedTuning,
                        baseTuning,
                        stress,
                        baseStress
                    ) {
                        fun tuningParamChanged(tag: String, default: Int = 0): Boolean =
                            baseTuning != null &&
                                selectedTuning.getInt(tag, default) != baseTuning.getInt(tag, default)
                        fun tuningBoolChanged(tag: String): Boolean =
                            baseTuning != null &&
                                selectedTuning.getBool(tag) != baseTuning.getBool(tag)
                        val bandsChanged = baseTuning != null &&
                            selectedTuning.regulatorBands.indices.any { i ->
                                val cur = selectedTuning.regulatorBands[i]
                                val base = baseTuning.regulatorBands.getOrNull(i)
                                base?.thresholdHighRaw != cur.thresholdHighRaw ||
                                    base?.thresholdLowRaw != cur.thresholdLowRaw
                            }
                        bandsChanged ||
                            tuningBoolChanged(regDistTag) ||
                            tuningParamChanged(regOverdriveTag) ||
                            tuningParamChanged(regSlopeTag, 16) ||
                            tuningParamChanged(regTimbreTag, 12) ||
                            (baseStress.size == stress.size && stress.indices.any { stress[it] != baseStress[it] })
                    }
                    fun resetRegulatorFromBase() {
                        if (baseTuning == null) return
                        if (baseTuning.params.containsKey(regDistTag)) {
                            controller.updateTuningParam(
                                selectedTuning.name,
                                regDistTag,
                                baseTuning.getBool(regDistTag).toString()
                            )
                        }
                        listOf(regOverdriveTag to 0, regSlopeTag to 16, regTimbreTag to 12).forEach { (tag, default) ->
                            if (baseTuning.params.containsKey(tag)) {
                                controller.updateTuningParam(
                                    selectedTuning.name,
                                    tag,
                                    baseTuning.getInt(tag, default).toString()
                                )
                            }
                        }
                        if (baseTuning.regulatorBands.isNotEmpty()) {
                            controller.resetRegulatorBands(selectedTuning.name)
                        }
                        if (baseStress.size == 4 && stress.size == 4) {
                            controller.updateTuningIntArrayParam(selectedTuning.name, regStressTag, baseStress)
                        }
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = DaxShapeTokens.card,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.regulator_warning_banner),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold
                            )
                            EqualizerCardHeader(
                                title = "Regulator",
                                checked = selectedTuning.getBool(regEnableTag),
                                onCheckedChange = { next ->
                                    controller.updateTuningParam(selectedTuning.name, regEnableTag, next.toString())
                                },
                                canReset = regHasChanges && !regulatorLocked,
                                onReset = { resetRegulatorFromBase() },
                                isLocked = regulatorLocked,
                                onLockToggle = { regulatorLocked = it }
                            )
                            BoolParamRow(
                                label = "Speaker Distortion Protection",
                                checked = selectedTuning.getBool(regDistTag),
                                onChecked = { if (!regulatorLocked) controller.updateTuningParam(selectedTuning.name, regDistTag, it.toString()) },
                                enabled = !regulatorLocked
                            )
                            TunerSliderParamRow(
                                label = "Regulator Overdrive",
                                rawValue = selectedTuning.getInt(regOverdriveTag),
                                minRaw = 0, maxRaw = 192, unit = ParamUnit.SIXTEENTH_DB,
                                onChanged = { controller.updateTuningParam(selectedTuning.name, regOverdriveTag, it.toString()) },
                                enabled = !regulatorLocked
                            )
                            TunerSliderParamRow(
                                label = "Distortion Slope",
                                rawValue = selectedTuning.getInt(regSlopeTag, 16),
                                minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
                                onChanged = { controller.updateTuningParam(selectedTuning.name, regSlopeTag, it.toString()) },
                                enabled = !regulatorLocked
                            )
                            TunerSliderParamRow(
                                label = "Timbre Preservation",
                                rawValue = selectedTuning.getInt(regTimbreTag, 12),
                                minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
                                onChanged = { controller.updateTuningParam(selectedTuning.name, regTimbreTag, it.toString()) },
                                enabled = !regulatorLocked
                            )
                            DspCurveCanvas(
                                title = "Regulator Threshold High (dBFS)",
                                workingPoints = regWorkingPoints,
                                basePoints = regBasePoints,
                                minRaw = -640,
                                maxRaw = 0,
                                 accentColor = MaterialTheme.colorScheme.error,
                                 enabled = selectedTuning.getBool(regEnableTag),
                                 showHeader = false,
                                 externalLocked = regulatorLocked,
                                onPointChanged = { idx, newHigh ->
                                    val cur = selectedTuning.regulatorBands.getOrNull(idx) ?: return@DspCurveCanvas
                                    val newLow = (newHigh - 192).coerceAtLeast(-960)
                                    controller.updateRegulatorBand(selectedTuning.name, idx, newLow, newHigh, cur.isolatedBand)
                                },
                                onResetAll = if (regulatorLocked) null else ({ resetRegulatorFromBase() })
                            )
                        }
                    }

                    // Regulator Stress (collapsible, Expert hardware protection)
                    if (stress.size == 4) {
                        CollapsibleTunerCard(title = stringResource(R.string.tuner_section_stress_only)) {
                            stress.forEachIndexed { idx, v ->
                                TunerSliderParamRow(
                                    label = "Stress Amount #${idx + 1}",
                                    rawValue = v, minRaw = 0, maxRaw = 288, unit = ParamUnit.SIXTEENTH_DB,
                                    onChanged = { nv ->
                                        val next = stress.toMutableList().apply { this[idx] = nv }
                                        controller.updateTuningIntArrayParam(selectedTuning.name, "regulator-stress-amount", next)
                                    },
                                    enabled = !regulatorLocked
                                )
                            }
                        }
                    }
                }
            }

        TunerSection.PROPS -> {
                DolbyPropsSection(controller = controller)
            }
    }
}

@Composable
private fun ExpressiveTunerCard(content: @Composable ColumnScope.() -> Unit) {
    DaxSectionCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(DaxDimens.cardPadding)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CollapsibleTunerCard(
    title: String,
    initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val haptics = rememberDaxHaptics()
    var expanded by rememberSaveable(title, initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    DaxSectionCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = DaxDimens.cardPadding, vertical = 12.dp)
    ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = {
                    haptics.click()
                    expanded = !expanded
                }) {
                    Text(
                        if (expanded) stringResource(R.string.action_collapse)
                        else stringResource(R.string.action_expand)
                    )
                }
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
                exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut()
            ) {
                Column(
                    modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content
                )
            }
    }
}

@Composable
private fun BoolParamRow(
    label: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    val haptics = rememberDaxHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = {
                    haptics.toggle(it)
                    onChecked(it)
                }
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled
        )
    }
}

/**
 * Thin unit-aware wrapper over the shared [DaxSliderRow]: formats the raw
 * value once here (dB/dBFS/Hz/kHz/ms/oct/dB/oct) and forwards the raw range,
 * step, bipolar flag and enabled state. Values advance by one raw tick
 * (1/16 dB for dB units); the shared row selects discrete or continuous motion.
 * [ParamUnit.DB_PER_OCTAVE] is plain integer dB/oct (registry range
 * [-3, 0] dB/oct, no 1/16 scaling).
 *
 * dBFS is a UI-only display variant of [ParamUnit.SIXTEENTH_DB]: pass
 * [dbFs] = true to swap the " dB" suffix for " dBFS" (leveler targets).
 * No core-model enum entry is needed.
 */
@Composable
private fun TunerSliderParamRow(
    label: String,
    rawValue: Int,
    minRaw: Int,
    maxRaw: Int,
    unit: ParamUnit,
    onChanged: (Int) -> Unit,
    enabled: Boolean = true,
    dbFs: Boolean = false
) {
    val formatted = when (unit) {
        ParamUnit.SIXTEENTH_DB -> if (dbFs) {
            DaxScale.formatDb(rawValue).replace(" dB", " dBFS")
        } else {
            DaxScale.formatDb(rawValue)
        }
        ParamUnit.HERTZ -> if (rawValue >= 1000) {
            val khz = rawValue / 1000f
            if (khz == khz.toInt().toFloat()) "${khz.toInt()} kHz"
            else "${"%.1f".format(java.util.Locale.US, khz)} kHz"
        } else "$rawValue Hz"
        ParamUnit.SIXTEENTH_OCTAVE -> "${"%.2f".format(java.util.Locale.US, rawValue / 16f)} oct"
        ParamUnit.DB_PER_OCTAVE -> "$rawValue dB/oct"
        ParamUnit.MILLISECONDS -> "$rawValue ms"
        ParamUnit.DEGREES -> "$rawValue°"
        else -> rawValue.toString()
    }
    DaxSliderRow(
        label = label,
        valueText = formatted,
        value = rawValue,
        minRaw = minRaw,
        maxRaw = maxRaw,
        stepRaw = 1,
        enabled = enabled,
        bipolar = (minRaw < 0 && maxRaw > 0),
        onChanged = onChanged
    )
}
