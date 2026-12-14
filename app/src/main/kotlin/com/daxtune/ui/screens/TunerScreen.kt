package com.daxtune.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.model.DaxDocument
import com.daxtune.core.model.ParamUnit
import com.daxtune.core.model.ParameterRegistry
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.charts.CurvePoint
import com.daxtune.ui.charts.DspCurveCanvas
import com.daxtune.ui.charts.EqualizerCardHeader
import com.daxtune.ui.components.DolbyRouteAndProfileSelector
import com.daxtune.ui.components.ExpressiveConnectedToggleGroup
import com.daxtune.ui.components.ExpressiveLoadingIndicator
import com.daxtune.ui.components.ExpressiveTunerCard
import com.daxtune.ui.components.TunerSliderParamRow
import com.daxtune.ui.components.rememberDaxHaptics
import com.daxtune.ui.theme.DaxDimens
import com.daxtune.ui.theme.LocalDaxAdaptiveLayout

private enum class TunerSection { EQ, PEQ, IEQ, OPTIMIZER, BASS, STAGE, DYNAMICS, REGULATOR, PROPS }

private val TunerSectionSaver = listSaver<TunerSection, String>(
    save = { listOf(it.name) },
    restore = { saved ->
        val name = saved.firstOrNull()
        TunerSection.entries.firstOrNull { it.name == name } ?: TunerSection.EQ
    }
)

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
    // recomposition. Lock/channel flag VALUES are NOT parameters (the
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
    // movable lambda always observes the latest lock/channel values.
    // documents/active arrive as movable parameters; controllers and the
    // holders/setter lambdas below are stable instances.
    val latestGeqLocked by rememberUpdatedState(geqLocked)
    val latestIeqLocked by rememberUpdatedState(ieqLocked)
    val latestOptimizerLocked by rememberUpdatedState(optimizerLocked)
    val latestLinkOptimizerChannels by rememberUpdatedState(linkOptimizerChannels)
    val latestEditRightChannel by rememberUpdatedState(editRightChannel)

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
                    onEditRightChannelChange = { editRightChannel = it }
                )
            }
        }
    }

    val layout = LocalDaxAdaptiveLayout.current
    if (layout.isExpandedWidth) {
        // The selector and the editor scroll independently in the wide layout.
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .width(layout.tunerPanelWidth)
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
 * Routes the active tuning and profile to each editor. EQ and channel controls
 * retain their state when the panel moves between compact and wide layouts.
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
    onEditRightChannelChange: (Boolean) -> Unit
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
                        title = stringResource(R.string.cat_eq),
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
                            showBaseCurve = controller.showStockCurve,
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
                        title = stringResource(R.string.cat_ieq),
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
                            label = stringResource(R.string.tuner_ieq_amount),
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
                            showBaseCurve = controller.showStockCurve,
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
                            val base = baseTuning.optimizerBands.getOrNull(i) ?: return@any true
                            base.gainLeftRaw != cur.gainLeftRaw || base.gainRightRaw != cur.gainRightRaw
                        }
                    }

                    ExpressiveTunerCard {
                        EqualizerCardHeader(
                            title = stringResource(R.string.tuner_audio_optimizer),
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
                            options = listOf(stringResource(R.string.link_lr_channels), stringResource(R.string.ceq_channel_l), stringResource(R.string.ceq_channel_r)),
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
                            showBaseCurve = controller.showStockCurve,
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

                    MbdrcSection(controller, selectedTuning, baseTuning)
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
                DynamicsSection(controller, selectedProfile, ep, selectedTuning, baseTuning)
            }
        }

        TunerSection.REGULATOR -> {
            if (controller.expertModeUnlocked && selectedTuning != null) {
                RegulatorSection(controller, selectedTuning, baseTuning)
            }
        }

        TunerSection.PROPS -> {
                DolbyPropsSection(controller = controller)
            }
    }
}
