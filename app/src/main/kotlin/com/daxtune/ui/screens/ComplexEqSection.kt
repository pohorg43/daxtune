package com.daxtune.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.model.ComplexEqBaseMode
import com.daxtune.core.model.ComplexEqEditMode
import com.daxtune.core.model.ComplexEqEngine
import com.daxtune.core.model.ComplexEqPhaseMode
import com.daxtune.core.model.ComplexEqTuningState
import com.daxtune.core.model.DaxTuning
import com.daxtune.core.model.PeqChannel
import com.daxtune.core.model.PeqFilter
import com.daxtune.core.model.PeqFilterType
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.charts.ComplexEqEditorCanvas
import com.daxtune.ui.charts.EqualizerCardHeader
import com.daxtune.ui.charts.rememberComplexEqRightColor
import com.daxtune.ui.components.BoolParamRow
import com.daxtune.ui.components.DaxIcons
import com.daxtune.ui.components.DaxPredictiveModalSheet
import com.daxtune.ui.components.DaxSectionCard
import com.daxtune.ui.components.ExpressiveActionButtonGroup
import com.daxtune.ui.components.ExpressiveActionItem
import com.daxtune.ui.components.ExpressiveButtonStyle
import com.daxtune.ui.components.ExpressiveConnectedToggleGroup
import com.daxtune.ui.components.ExpressiveSlider
import com.daxtune.ui.components.rememberDaxHaptics
import com.daxtune.ui.components.rememberDaxSheetDismiss
import com.daxtune.ui.theme.DaxShapeTokens
import com.daxtune.ui.theme.DaxTextStyles
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Full-featured 77-band Hybrid QMF Parametric & Draw Complex Equalizer section.
 * Compiles to native DAX3 `complex-equalizer-tuning-left/right` (155 ints Q15) and sends
 * live `ceqt` + `ceon` directly to libswdap_sp.so.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ComplexEqSection(
    controller: DaxTuneController,
    selectedTuning: DaxTuning,
    baseTuning: DaxTuning?
) {
    val haptics = rememberDaxHaptics()
    val context = LocalContext.current
    val tuningName = selectedTuning.name

    val storedState = controller.getComplexEqState(tuningName)
    var state by remember(tuningName) { mutableStateOf(storedState) }
    val lastLiveIpcMs = remember { LongArray(1) }
    LaunchedEffect(storedState) {
        state = storedState
    }

    val ceqEnabled = selectedTuning.getBool("complex-equalizer-enable")
    val oemLeftRaw = remember(baseTuning) { baseTuning?.getIntList("complex-equalizer-tuning-left").orEmpty() }
    val oemRightRaw = remember(baseTuning) { baseTuning?.getIntList("complex-equalizer-tuning-right").orEmpty() }
    val rightChannelColor = rememberComplexEqRightColor()
    val hasOemCurve = remember(oemLeftRaw, oemRightRaw) {
        ComplexEqEngine.hasNonFlatOemCurve(oemLeftRaw, oemRightRaw)
    }
    val oemLeftDb = remember(oemLeftRaw) { ComplexEqEngine.decodeChannel(oemLeftRaw).magnitudesDb }
    val oemRightDb = remember(oemRightRaw) { ComplexEqEngine.decodeChannel(oemRightRaw).magnitudesDb }

    // Compile live for 120 FPS graph display (~0.04 ms on 77 bins)
    val compiled = remember(state, oemLeftRaw, oemRightRaw) {
        ComplexEqEngine.compile(state, oemLeftRaw, oemRightRaw)
    }

    // Primitive per-screen UI state only. ComplexEqTuningState/model copies stay in the
    // controller (getComplexEqState) and are never put into the saved-state Bundle.
    var selectedFilterId by rememberSaveable(tuningName) { mutableStateOf(state.filters.firstOrNull()?.id) }
    var isLocked by rememberSaveable { mutableStateOf(false) }
    var showPhaseCurve by rememberSaveable { mutableStateOf(false) }
    var drawChannelMode by rememberSaveable(
        stateSaver = Saver(
            save = { it.name },
            restore = { saved -> runCatching { PeqChannel.valueOf(saved) }.getOrDefault(PeqChannel.BOTH) }
        )
    ) { mutableStateOf(PeqChannel.BOTH) }
    var showAutoEqSheet by rememberSaveable { mutableStateOf(false) }
    var showDspSettingsSheet by rememberSaveable { mutableStateOf(false) }

    val hasAnyChanges = remember(state, selectedTuning, baseTuning, hasOemCurve) {
        val defaultBase = if (hasOemCurve) ComplexEqBaseMode.OVERLAY_OEM else ComplexEqBaseMode.FLAT
        val stateModified = state.baseMode != defaultBase ||
            state.phaseMode != ComplexEqPhaseMode.LINEAR ||
            abs(state.preampDb) > 0.01f ||
            abs(state.delayRightMs) > 0.01f ||
            state.filters != ComplexEqTuningState.defaultFilters() ||
            state.drawLeftDb.any { abs(it) > 0.01f } ||
            state.drawRightDb.any { abs(it) > 0.01f }
        val xmlModified = baseTuning != null && (
            selectedTuning.params["complex-equalizer-tuning-left"]?.value != baseTuning.params["complex-equalizer-tuning-left"]?.value ||
                selectedTuning.params["complex-equalizer-tuning-right"]?.value != baseTuning.params["complex-equalizer-tuning-right"]?.value
            )
        stateModified || xmlModified
    }

    LaunchedEffect(state.filters) {
        if (selectedFilterId == null || state.filters.none { it.id == selectedFilterId }) {
            selectedFilterId = state.filters.firstOrNull()?.id
        }
    }

    /**
     * 120 FPS state pipeline:
     * - While dragging/drawing (`persist = false`): updates local UI state immediately every touch frame
     *   (zero workingDocument/CSV churn) and throttles only AudioEffect IPC to ~30 Hz.
     * - On commit (`persist = true`): writes CSV into workingDocument, saves PEQ store, and sends exact final `ceqt`.
     */
    fun pushState(
        next: ComplexEqTuningState,
        persist: Boolean = true,
        sendLive: Boolean = true,
        autoEnable: Boolean = false
    ) {
        state = next
        if (persist) {
            controller.updateComplexEqState(
                tuningName = tuningName,
                newState = next,
                persistStore = true,
                sendLiveNow = sendLive,
                autoEnable = autoEnable
            )
        } else if (sendLive) {
            val now = System.currentTimeMillis()
            if (now - lastLiveIpcMs[0] >= 33L) {
                lastLiveIpcMs[0] = now
                val fastCompiled = ComplexEqEngine.compile(next, oemLeftRaw, oemRightRaw)
                controller.sendComplexEqLiveFast(
                    tuningName = tuningName,
                    leftRaw = fastCompiled.leftRaw,
                    rightRaw = fastCompiled.rightRaw,
                    forceEnable = autoEnable
                )
            }
        }
    }

    val minDb = remember(compiled) {
        cleanZero(minOf(compiled.leftDb.minOrNull() ?: 0f, compiled.rightDb.minOrNull() ?: 0f))
    }
    val maxDb = remember(compiled) {
        cleanZero(maxOf(compiled.leftDb.maxOrNull() ?: 0f, compiled.rightDb.maxOrNull() ?: 0f))
    }
    val showClippingWarning = maxDb >= ComplexEqEngine.MAX_GAIN_DB - 0.5f

    fun applyAutoPreamp() {
        if (isLocked) return
        haptics.click()
        val suggested = ComplexEqEngine.suggestAutoPreampDb(state, oemLeftRaw, oemRightRaw)
        pushState(state.copy(preampDb = suggested))
    }

    DaxSectionCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EqualizerCardHeader(
                title = "PEQ",
                checked = ceqEnabled,
                onCheckedChange = { checked ->
                    controller.updateTuningParam(tuningName, "complex-equalizer-enable", checked.toString())
                },
                canReset = hasAnyChanges && !isLocked,
                onReset = {
                    if (!isLocked) {
                        if (hasOemCurve) controller.resetComplexEqToOem(tuningName)
                        else controller.resetComplexEqToFlat(tuningName)
                    }
                },
                isLocked = isLocked,
                onLockToggle = { isLocked = it }
            )

            ExpressiveConnectedToggleGroup(
                options = listOf(
                    stringResource(R.string.ceq_mode_parametric),
                    stringResource(R.string.ceq_mode_draw)
                ),
                selectedIndex = if (state.mode == ComplexEqEditMode.PARAMETRIC) 0 else 1,
                onSelected = { idx ->
                    if (isLocked) return@ExpressiveConnectedToggleGroup
                    val newMode = if (idx == 0) ComplexEqEditMode.PARAMETRIC else ComplexEqEditMode.DRAW
                    if (newMode != state.mode) pushState(state.copy(mode = newMode))
                },
                enabled = !isLocked
            )

            ComplexEqEditorCanvas(
                leftDb = compiled.leftDb,
                rightDb = compiled.rightDb,
                leftPhaseDeg = compiled.leftPhaseDeg,
                rightPhaseDeg = compiled.rightPhaseDeg,
                oemLeftDb = if (state.baseMode == ComplexEqBaseMode.OVERLAY_OEM) oemLeftDb else emptyList(),
                oemRightDb = if (state.baseMode == ComplexEqBaseMode.OVERLAY_OEM) oemRightDb else emptyList(),
                showOemCurve = controller.showStockCurve,
                mode = state.mode,
                filters = state.filters,
                selectedFilterId = selectedFilterId,
                enabled = ceqEnabled,
                isLocked = isLocked,
                rightChannelColor = rightChannelColor,
                legendRangeText = "${"%.1f".format(Locale.US, minDb)}..${"%+.1f".format(Locale.US, maxDb)} dB",
                isClipping = showClippingWarning,
                showPhase = showPhaseCurve,
                onSelectFilter = { selectedFilterId = it },
                onDragFilter = { id, newFreq, newGain, isFinal ->
                    if (isLocked) return@ComplexEqEditorCanvas
                    val updated = state.filters.map { f ->
                        if (f.id != id) f
                        else f.copy(
                            freqHz = newFreq,
                            gainDb = if (f.type == PeqFilterType.HIGH_PASS || f.type == PeqFilterType.LOW_PASS) f.gainDb else newGain
                        )
                    }
                    pushState(
                        next = state.copy(filters = updated),
                        persist = isFinal,
                        sendLive = true,
                        autoEnable = !ceqEnabled
                    )
                },
                onDrawStroke = { indices, dbs, isFinal ->
                    if (isLocked) return@ComplexEqEditorCanvas
                    val linked = drawChannelMode == PeqChannel.BOTH
                    val nextL = state.drawLeftDb.toMutableList()
                    val nextR = if (linked) nextL else state.drawRightDb.toMutableList()
                    for (i in indices.indices) {
                        val idx = indices[i]
                        if (idx in 0 until ComplexEqEngine.BIN_COUNT) {
                            if (drawChannelMode == PeqChannel.BOTH || drawChannelMode == PeqChannel.LEFT) nextL[idx] = dbs[i]
                            if (drawChannelMode == PeqChannel.RIGHT) nextR[idx] = dbs[i]
                        }
                    }
                    val finalR = if (linked) nextL.toList() else nextR.toList()
                    pushState(
                        next = state.copy(
                            drawLeftDb = nextL.toList(),
                            drawRightDb = finalR,
                            drawLinked = linked
                        ),
                        persist = isFinal,
                        sendLive = true,
                        autoEnable = !ceqEnabled
                    )
                }
            )

            CeqClippingBanner(visible = showClippingWarning, enabled = !isLocked, onAuto = ::applyAutoPreamp)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f))

            if (state.mode == ComplexEqEditMode.PARAMETRIC) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        state.filters.forEachIndexed { idx, filter ->
                            val freqLabel = if (filter.freqHz >= 1000f) {
                                "${"%.1f".format(Locale.US, filter.freqHz / 1000f)} kHz"
                            } else {
                                "${filter.freqHz.roundToInt()} Hz"
                            }
                            val filterChipTextColor =
                                if (filter.enabled) Color.Unspecified
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            val filterChipDotColor = if (filter.channel != PeqChannel.BOTH) {
                                when (filter.channel) {
                                    PeqChannel.LEFT -> MaterialTheme.colorScheme.primary
                                    PeqChannel.RIGHT -> rightChannelColor
                                    PeqChannel.BOTH -> Color.Unspecified
                                }
                            } else {
                                Color.Unspecified
                            }
                            FilterChip(
                                selected = filter.id == selectedFilterId,
                                onClick = {
                                    haptics.click()
                                    selectedFilterId = filter.id
                                },
                                shape = CircleShape,
                                label = {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (filter.channel != PeqChannel.BOTH) {
                                            val channelLabel = when (filter.channel) {
                                                PeqChannel.LEFT -> stringResource(R.string.ceq_channel_l)
                                                PeqChannel.RIGHT -> stringResource(R.string.ceq_channel_r)
                                                PeqChannel.BOTH -> ""
                                            }
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = filterChipDotColor,
                                                    modifier = Modifier.size(6.dp)
                                                ) {}
                                                Text(
                                                    "· $channelLabel",
                                                    style = DaxTextStyles.monoLabelSmall,
                                                    color = filterChipTextColor
                                                )
                                            }
                                        }
                                        Text(
                                            "#${idx + 1} $freqLabel",
                                            style = DaxTextStyles.monoLabelSmall,
                                            color = filterChipTextColor
                                        )
                                    }
                                }
                            )
                        }
                    }
                    if (state.filters.size < ComplexEqEngine.MAX_FILTERS) {
                        val pressInteractionSource = remember { MutableInteractionSource() }
                        val isPressed by pressInteractionSource.collectIsPressedAsState()
                        val pressScaleState = animateFloatAsState(
                            targetValue = if (isPressed) 0.90f else 1f,
                            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>(),
                            label = "addFilterPressScale"
                        )
                        Surface(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .graphicsLayer {
                                    scaleX = pressScaleState.value
                                    scaleY = pressScaleState.value
                                    alpha = if (isLocked) 0.45f else 1f
                                }
                                .clickable(
                                    enabled = !isLocked,
                                    role = Role.Button,
                                    interactionSource = pressInteractionSource
                                ) {
                                haptics.click()
                                val nextId = (state.filters.maxOfOrNull { it.id } ?: 0L) + 1L
                                val pickedFreq = pickNextFilterFreqHz(state.filters)
                                val added = PeqFilter(
                                    id = nextId,
                                    type = PeqFilterType.PEAK,
                                    freqHz = pickedFreq,
                                    gainDb = 0f,
                                    q = 1.41f
                                )
                                selectedFilterId = nextId
                                pushState(state.copy(filters = state.filters + added))
                            },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            contentColor = MaterialTheme.colorScheme.primary,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = DaxIcons.Plus,
                                    contentDescription = stringResource(R.string.ceq_add_filter),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                val active = state.filters.firstOrNull { it.id == selectedFilterId }
                if (active != null) {
                    val types = listOf(
                        PeqFilterType.PEAK,
                        PeqFilterType.LOW_SHELF,
                        PeqFilterType.HIGH_SHELF,
                        PeqFilterType.HIGH_PASS,
                        PeqFilterType.LOW_PASS
                    )
                    ExpressiveConnectedToggleGroup(
                        options = listOf(
                            stringResource(R.string.ceq_filter_pk),
                            stringResource(R.string.ceq_filter_ls),
                            stringResource(R.string.ceq_filter_hs),
                            stringResource(R.string.ceq_filter_hp),
                            stringResource(R.string.ceq_filter_lp)
                        ),
                        selectedIndex = types.indexOf(active.type).coerceAtLeast(0),
                        onSelected = { idx ->
                            if (isLocked) return@ExpressiveConnectedToggleGroup
                            val updated = state.filters.map { if (it.id == active.id) it.copy(type = types[idx]) else it }
                            pushState(state.copy(filters = updated))
                        },
                        height = 34.dp,
                        enabled = !isLocked
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val channelBorderColor by animateColorAsState(
                            targetValue = when (active.channel) {
                                PeqChannel.BOTH -> MaterialTheme.colorScheme.outlineVariant
                                PeqChannel.LEFT -> MaterialTheme.colorScheme.primary
                                PeqChannel.RIGHT -> rightChannelColor
                            },
                            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                            label = "channelBorderColor"
                        )
                        val channelBackgroundColor by animateColorAsState(
                            targetValue = when (active.channel) {
                                PeqChannel.BOTH -> MaterialTheme.colorScheme.surfaceContainerLowest
                                PeqChannel.LEFT -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                PeqChannel.RIGHT -> rightChannelColor.copy(alpha = 0.12f)
                            },
                            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                            label = "channelBackgroundColor"
                        )
                        val pressInteractionSource = remember { MutableInteractionSource() }
                        val isPressed by pressInteractionSource.collectIsPressedAsState()
                        val pressScaleState = animateFloatAsState(
                            targetValue = if (isPressed) 0.90f else 1f,
                            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>(),
                            label = "channelPressScale"
                        )
                        Surface(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(CircleShape)
                                .graphicsLayer {
                                    scaleX = pressScaleState.value
                                    scaleY = pressScaleState.value
                                    alpha = if (isLocked) 0.45f else 1f
                                }
                                .clickable(
                                    enabled = !isLocked,
                                    role = Role.Button,
                                    interactionSource = pressInteractionSource
                                ) {
                                haptics.click()
                                val nextChannel = when (active.channel) {
                                    PeqChannel.BOTH -> PeqChannel.LEFT
                                    PeqChannel.LEFT -> PeqChannel.RIGHT
                                    PeqChannel.RIGHT -> PeqChannel.BOTH
                                }
                                val updated = state.filters.map { if (it.id == active.id) it.copy(channel = nextChannel) else it }
                                pushState(state.copy(filters = updated))
                            },
                            shape = CircleShape,
                            color = channelBackgroundColor,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.dp, channelBorderColor)
                        ) {
                            val channelEffectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
                            val channelSpatialSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
                            val channelSizeSpec = MaterialTheme.motionScheme.fastSpatialSpec<IntSize>()
                            AnimatedContent(
                                targetState = active.channel,
                                transitionSpec = {
                                    (fadeIn(channelEffectsSpec) +
                                        scaleIn(
                                            initialScale = 0.82f,
                                            animationSpec = channelSpatialSpec
                                        )) togetherWith
                                        (fadeOut(channelEffectsSpec) +
                                            scaleOut(
                                                targetScale = 0.82f,
                                                animationSpec = channelSpatialSpec
                                            ))
                                },
                                modifier = Modifier.animateContentSize(
                                    animationSpec = channelSizeSpec
                                ),
                                label = "channelLabelTransition"
                            ) { channel ->
                                val label = when (channel) {
                                    PeqChannel.BOTH -> R.string.ceq_channel_lr
                                    PeqChannel.LEFT -> R.string.ceq_channel_l
                                    PeqChannel.RIGHT -> R.string.ceq_channel_r
                                }
                                val dotColor = when (channel) {
                                    PeqChannel.BOTH -> null
                                    PeqChannel.LEFT -> MaterialTheme.colorScheme.primary
                                    PeqChannel.RIGHT -> rightChannelColor
                                }
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    dotColor?.let {
                                        Surface(shape = CircleShape, color = it, modifier = Modifier.size(7.dp)) {}
                                    }
                                    Text(stringResource(label), style = DaxTextStyles.monoLabelSmall)
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Switch(
                            checked = active.enabled,
                            enabled = !isLocked,
                            onCheckedChange = { enabled ->
                                haptics.toggle(enabled)
                                val updated = state.filters.map { if (it.id == active.id) it.copy(enabled = enabled) else it }
                                pushState(state.copy(filters = updated))
                            }
                        )
                        if (state.filters.size > 1) {
                            val pressInteractionSource = remember { MutableInteractionSource() }
                            val isPressed by pressInteractionSource.collectIsPressedAsState()
                            val pressScaleState = animateFloatAsState(
                                targetValue = if (isPressed) 0.90f else 1f,
                                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>(),
                                label = "deletePressScale"
                            )
                            Surface(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .graphicsLayer {
                                        scaleX = pressScaleState.value
                                        scaleY = pressScaleState.value
                                        alpha = if (isLocked) 0.45f else 1f
                                    }
                                    .clickable(
                                        enabled = !isLocked,
                                        role = Role.Button,
                                        interactionSource = pressInteractionSource
                                    ) {
                                    haptics.click()
                                    val remaining = state.filters.filterNot { it.id == active.id }
                                    selectedFilterId = remaining.firstOrNull()?.id
                                    pushState(state.copy(filters = remaining))
                                },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = DaxIcons.Delete,
                                        contentDescription = stringResource(R.string.action_delete),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f))

                    val minLogF = ln(ComplexEqEngine.MIN_FREQ_HZ.toDouble()).toFloat()
                    val maxLogF = ln(ComplexEqEngine.MAX_FREQ_HZ.toDouble()).toFloat()
                    val curLogF = ln(active.freqHz.coerceIn(ComplexEqEngine.MIN_FREQ_HZ, ComplexEqEngine.MAX_FREQ_HZ).toDouble()).toFloat()
                    PeqSliderRow(
                        label = stringResource(R.string.ceq_frequency),
                        bipolar = false,
                        valueText = if (active.freqHz >= 1000f) "${"%.2f".format(Locale.US, active.freqHz / 1000f)} kHz" else "${active.freqHz.roundToInt()} Hz",
                        value = curLogF,
                        valueRange = minLogF..maxLogF,
                        enabled = !isLocked,
                        onValueChange = { logV ->
                            val hz = exp(logV.toDouble()).toFloat()
                                .let { if (it < 200f) it.roundToInt().toFloat() else (it / 5f).roundToInt() * 5f }
                                .coerceIn(ComplexEqEngine.MIN_FREQ_HZ, ComplexEqEngine.MAX_FREQ_HZ)
                            val updated = state.filters.map { if (it.id == active.id) it.copy(freqHz = hz) else it }
                            pushState(state.copy(filters = updated), persist = false, autoEnable = !ceqEnabled)
                        },
                        onValueChangeFinished = { pushState(state, persist = true, sendLive = true, autoEnable = !ceqEnabled) }
                    )
                    if (active.type != PeqFilterType.HIGH_PASS && active.type != PeqFilterType.LOW_PASS) {
                        PeqSliderRow(
                            label = stringResource(R.string.ceq_gain),
                            valueText = "${"%+.1f".format(Locale.US, cleanZero(active.gainDb))} dB",
                            value = active.gainDb,
                            valueRange = ComplexEqEngine.MIN_GAIN_DB..ComplexEqEngine.MAX_GAIN_DB,
                            enabled = !isLocked,
                            onValueChange = { db ->
                                val snapped = cleanZero((db * 10f).roundToInt() / 10f)
                                val updated = state.filters.map { if (it.id == active.id) it.copy(gainDb = snapped) else it }
                                pushState(state.copy(filters = updated), persist = false, autoEnable = !ceqEnabled)
                            },
                            onValueChangeFinished = { pushState(state, persist = true, sendLive = true, autoEnable = !ceqEnabled) }
                        )
                    }
                    val minLogQ = ln(ComplexEqEngine.MIN_Q.toDouble()).toFloat()
                    val maxLogQ = ln(ComplexEqEngine.MAX_Q.toDouble()).toFloat()
                    val curLogQ = ln(active.q.coerceIn(ComplexEqEngine.MIN_Q, ComplexEqEngine.MAX_Q).toDouble()).toFloat()
                    PeqSliderRow(
                        label = stringResource(R.string.ceq_q_factor),
                        bipolar = false,
                        valueText = "${"%.2f".format(Locale.US, cleanZero(active.q))}",
                        value = curLogQ,
                        valueRange = minLogQ..maxLogQ,
                        enabled = !isLocked,
                        onValueChange = { logQ ->
                            val q = (exp(logQ.toDouble()).toFloat() * 100f).roundToInt() / 100f
                            val clampedQ = q.coerceIn(ComplexEqEngine.MIN_Q, ComplexEqEngine.MAX_Q)
                            val updated = state.filters.map { if (it.id == active.id) it.copy(q = clampedQ) else it }
                            pushState(state.copy(filters = updated), persist = false, autoEnable = !ceqEnabled)
                        },
                        onValueChangeFinished = { pushState(state, persist = true, sendLive = true, autoEnable = !ceqEnabled) }
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val drawChannels = PeqChannel.entries
                    ExpressiveConnectedToggleGroup(
                        options = drawChannels.map { channel ->
                            stringResource(
                                when (channel) {
                                    PeqChannel.BOTH -> R.string.ceq_channel_lr
                                    PeqChannel.LEFT -> R.string.ceq_channel_l
                                    PeqChannel.RIGHT -> R.string.ceq_channel_r
                                }
                            )
                        },
                        selectedIndex = drawChannels.indexOf(drawChannelMode).coerceAtLeast(0),
                        onSelected = { idx ->
                            if (isLocked) return@ExpressiveConnectedToggleGroup
                            drawChannelMode = drawChannels[idx]
                            val linked = drawChannelMode == PeqChannel.BOTH
                            if (linked && !state.drawLinked) {
                                pushState(state.copy(drawLinked = true, drawRightDb = state.drawLeftDb))
                            } else if (!linked && state.drawLinked) {
                                pushState(state.copy(drawLinked = false, drawRightDb = state.drawLeftDb))
                            }
                        },
                        modifier = Modifier.weight(0.44f),
                        height = 34.dp,
                        fillWidth = true,
                        enabled = !isLocked
                    )
                    ExpressiveActionButtonGroup(
                        items = listOf(
                            ExpressiveActionItem(
                                label = stringResource(R.string.ceq_draw_smooth),
                                style = ExpressiveButtonStyle.TONAL,
                                enabled = !isLocked,
                                onClick = {
                                    val smL = ComplexEqEngine.smoothDrawCurve(state.drawLeftDb)
                                    val smR = if (state.drawLinked) smL else ComplexEqEngine.smoothDrawCurve(state.drawRightDb)
                                    pushState(state.copy(drawLeftDb = smL, drawRightDb = smR))
                                }
                            ),
                            ExpressiveActionItem(
                                label = stringResource(R.string.ceq_draw_clear),
                                style = ExpressiveButtonStyle.OUTLINED,
                                enabled = !isLocked,
                                onClick = {
                                    val zero = List(ComplexEqEngine.BIN_COUNT) { 0f }
                                    val nextL = if (drawChannelMode == PeqChannel.RIGHT) state.drawLeftDb else zero
                                    val nextR = if (drawChannelMode == PeqChannel.LEFT) state.drawRightDb else zero
                                    pushState(state.copy(drawLeftDb = nextL, drawRightDb = nextR))
                                }
                            )
                        ),
                        modifier = Modifier.weight(0.56f),
                        height = 36.dp,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                    )
                }
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val phaseLabel = stringResource(
            if (state.phaseMode == ComplexEqPhaseMode.LINEAR) R.string.ceq_phase_linear else R.string.ceq_phase_minimum
        )
        val baseLabel = if (state.baseMode == ComplexEqBaseMode.OVERLAY_OEM) {
            stringResource(R.string.ceq_summary_oem)
        } else {
            stringResource(R.string.ceq_summary_flat)
        }
        val delaySuffix = if (abs(state.delayRightMs) > 0.01f) {
            " · ${stringResource(R.string.ceq_summary_delay_lr)}"
        } else {
            ""
        }
        val summary = "$phaseLabel · $baseLabel · ${"%+.1f".format(Locale.US, cleanZero(state.preampDb))} dB$delaySuffix"
        val summaryColor = if (showClippingWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        Surface(
            modifier = Modifier
                .weight(1f)
                .clip(CircleShape)
                .clickable(role = Role.Button) {
                    haptics.click()
                    showDspSettingsSheet = true
                },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = summaryColor,
            border = BorderStroke(
                1.dp,
                if (showClippingWarning) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = summary,
                    modifier = Modifier.weight(1f),
                    style = DaxTextStyles.monoLabelSmall,
                    color = summaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(DaxIcons.ChevronDown, contentDescription = null, modifier = Modifier.size(18.dp), tint = summaryColor)
            }
        }
        OutlinedButton(
            onClick = {
                haptics.click()
                showAutoEqSheet = true
            },
            enabled = !isLocked,
            shape = CircleShape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        ) {
            Text(stringResource(R.string.ceq_autoeq_short))
        }
    }

    if (showDspSettingsSheet) {
        DspSettingsSheet(
            state = state,
            hasOemCurve = hasOemCurve,
            isLocked = isLocked,
            showPhaseCurve = showPhaseCurve,
            onPhaseCurveChange = { showPhaseCurve = it },
            showClippingWarning = showClippingWarning,
            oemLeftRaw = oemLeftRaw,
            oemRightRaw = oemRightRaw,
            onDismiss = { showDspSettingsSheet = false },
            onUpdate = { next, persist -> if (!isLocked) pushState(next, persist = persist, sendLive = true) }
        )
    }
    if (showAutoEqSheet) {
        AutoEqImportExportSheet(
            currentState = state,
            isLocked = isLocked,
            context = context,
            onDismiss = { showAutoEqSheet = false },
            onApply = { preamp, filters ->
                if (isLocked) return@AutoEqImportExportSheet
                val next = state.copy(
                    mode = ComplexEqEditMode.PARAMETRIC,
                    preampDb = preamp ?: state.preampDb,
                    filters = filters
                )
                selectedFilterId = filters.firstOrNull()?.id
                pushState(next, persist = true, sendLive = true, autoEnable = true)
                showAutoEqSheet = false
            }
        )
    }
}

/**
 * Picks the midpoint of the widest logarithmic frequency gap across [30 Hz .. 16 kHz]
 * so adding up to 32 filters distributes nodes evenly without piling up.
 */
private fun pickNextFilterFreqHz(existing: List<PeqFilter>): Float {
    if (existing.isEmpty()) return 1000f
    val minLog = ln(30.0)
    val maxLog = ln(16000.0)
    val sortedLogs = buildList {
        add(minLog)
        existing.map { ln(it.freqHz.coerceIn(30f, 16000f).toDouble()) }.sorted().forEach { add(it) }
        add(maxLog)
    }
    var bestGap = -1.0
    var bestMid = ln(1000.0)
    for (i in 0 until sortedLogs.lastIndex) {
        val gap = sortedLogs[i + 1] - sortedLogs[i]
        if (gap > bestGap) {
            bestGap = gap
            bestMid = (sortedLogs[i] + sortedLogs[i + 1]) * 0.5
        }
    }
    val hz = exp(bestMid).toFloat()
    return (if (hz < 200f) hz.roundToInt().toFloat() else (hz / 5f).roundToInt() * 5f)
        .coerceIn(ComplexEqEngine.MIN_FREQ_HZ, ComplexEqEngine.MAX_FREQ_HZ)
}

/**
 * Maps -0.0 (and tiny negatives that "%.1f" would render as "-0.0") to +0.0;
 * positive values and negatives that render at full precision are untouched.
 */
private fun cleanZero(v: Float): Float = if (v <= 0f && v > -0.05f) 0f else v

@Composable
private fun PeqSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    bipolar: Boolean? = null,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueText,
                style = DaxTextStyles.numericLabelMedium,
                maxLines = 1,
                softWrap = false
            )
        }
        ExpressiveSlider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            enabled = enabled,
            onValueChange = onValueChange,
            valueRange = valueRange,
            onValueChangeFinished = onValueChangeFinished,
            bipolar = bipolar
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CeqClippingBanner(
    visible: Boolean,
    enabled: Boolean = true,
    onAuto: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()) +
            fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
        exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()) +
            fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec())
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.ceq_clipping_warning),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2
                )
                FilledTonalButton(
                    onClick = { if (enabled) onAuto() },
                    enabled = enabled,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(stringResource(R.string.ceq_auto), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DspSettingsSheet(
    state: ComplexEqTuningState,
    hasOemCurve: Boolean,
    isLocked: Boolean,
    showPhaseCurve: Boolean,
    onPhaseCurveChange: (Boolean) -> Unit,
    showClippingWarning: Boolean,
    oemLeftRaw: List<Int>,
    oemRightRaw: List<Int>,
    onDismiss: () -> Unit,
    onUpdate: (ComplexEqTuningState, persist: Boolean) -> Unit
) {
    val haptics = rememberDaxHaptics()
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    fun applyAutoPreamp() {
        if (isLocked) return
        haptics.click()
        val suggested = ComplexEqEngine.suggestAutoPreampDb(state, oemLeftRaw, oemRightRaw)
        onUpdate(state.copy(preampDb = suggested), true)
    }

    DaxPredictiveModalSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = DaxShapeTokens.sheet
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.ceq_dsp_phase_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            ExpressiveConnectedToggleGroup(
                options = listOf(
                    stringResource(R.string.ceq_phase_linear),
                    stringResource(R.string.ceq_phase_minimum)
                ),
                selectedIndex = if (state.phaseMode == ComplexEqPhaseMode.LINEAR) 0 else 1,
                onSelected = { index ->
                    if (!isLocked) {
                        val mode = if (index == 0) ComplexEqPhaseMode.LINEAR else ComplexEqPhaseMode.MINIMUM
                        onUpdate(state.copy(phaseMode = mode), true)
                    }
                },
                height = 38.dp,
                enabled = !isLocked
            )

            if (hasOemCurve || state.baseMode == ComplexEqBaseMode.OVERLAY_OEM) {
                BoolParamRow(
                    label = stringResource(R.string.ceq_base_oem),
                    checked = state.baseMode == ComplexEqBaseMode.OVERLAY_OEM,
                    enabled = !isLocked,
                    onChecked = { checked ->
                        val mode = if (checked) ComplexEqBaseMode.OVERLAY_OEM else ComplexEqBaseMode.FLAT
                        onUpdate(state.copy(baseMode = mode), true)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f))
            }

            BoolParamRow(
                label = stringResource(R.string.ceq_phase_chip),
                checked = showPhaseCurve,
                enabled = true,
                onChecked = onPhaseCurveChange
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f))

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.ceq_preamp), style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${"%+.1f".format(Locale.US, cleanZero(state.preampDb))} dB",
                            style = DaxTextStyles.numericLabelMedium
                        )
                        TextButton(enabled = !isLocked, onClick = ::applyAutoPreamp) {
                            Text(stringResource(R.string.ceq_auto))
                        }
                    }
                }
                ExpressiveSlider(
                    value = state.preampDb,
                    enabled = !isLocked,
                    onValueChange = { value ->
                        val snapped = cleanZero((value * 10f).roundToInt() / 10f)
                        onUpdate(state.copy(preampDb = snapped), false)
                    },
                    valueRange = ComplexEqEngine.MIN_PREAMP_DB..ComplexEqEngine.MAX_PREAMP_DB,
                    onValueChangeFinished = { onUpdate(state, true) }
                )
            }
            CeqClippingBanner(visible = showClippingWarning, enabled = !isLocked, onAuto = ::applyAutoPreamp)

            val delayLabel = when {
                state.delayRightMs > 0.01f -> "R +${"%.2f".format(Locale.US, cleanZero(state.delayRightMs))} ms"
                state.delayRightMs < -0.01f -> "L +${"%.2f".format(Locale.US, cleanZero(-state.delayRightMs))} ms"
                else -> "0.00 ms"
            }
            PeqSliderRow(
                label = stringResource(R.string.ceq_delay_lr),
                valueText = delayLabel,
                value = state.delayRightMs,
                valueRange = ComplexEqEngine.MIN_DELAY_MS..ComplexEqEngine.MAX_DELAY_MS,
                enabled = !isLocked,
                onValueChange = { value ->
                    val snapped = cleanZero((value * 20f).roundToInt() / 20f)
                    onUpdate(state.copy(delayRightMs = snapped), false)
                },
                onValueChangeFinished = { onUpdate(state, true) }
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutoEqImportExportSheet(
    currentState: ComplexEqTuningState,
    isLocked: Boolean = false,
    context: Context,
    onDismiss: () -> Unit,
    onApply: (preampDb: Float?, filters: List<PeqFilter>) -> Unit
) {
    val haptics = rememberDaxHaptics()
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val sheetDismiss = rememberDaxSheetDismiss(sheetState)
    val textFieldState = rememberTextFieldState(initialText = ComplexEqEngine.toAutoEqText(currentState))
    val currentText = textFieldState.text.toString()
    val parsed = remember(currentText) { ComplexEqEngine.parseAutoEqText(currentText) }

    DaxPredictiveModalSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = DaxShapeTokens.sheet
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.ceq_autoeq_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )

            OutlinedTextField(
                state = textFieldState,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp),
                textStyle = DaxTextStyles.monoBodySmall,
                placeholder = {
                    Text(
                        text = "Preamp: -4.2 dB\nFilter 1: ON PK Fc 105 Hz Gain 3.8 dB Q 0.71",
                        style = DaxTextStyles.monoBodySmall
                    )
                },
                shape = RoundedCornerShape(18.dp)
            )

            val summary = buildString {
                append(stringResource(R.string.ceq_autoeq_found, parsed.filters.size))
                parsed.preampDb?.let {
                    append(" · Preamp ${"%+.1f".format(Locale.US, cleanZero(it))} dB")
                }
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.labelMedium,
                color = if (parsed.filters.isNotEmpty()) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        haptics.click()
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                        if (!clip.isNullOrBlank()) {
                            textFieldState.setTextAndPlaceCursorAtEnd(clip)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(stringResource(R.string.action_paste))
                }
                OutlinedButton(
                    onClick = {
                        haptics.click()
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("DaxTune AutoEQ", currentText))
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(stringResource(R.string.action_copy))
                }
            }

            Button(
                onClick = {
                    if (isLocked) return@Button
                    haptics.click()
                    sheetDismiss.dismiss { onApply(parsed.preampDb, parsed.filters) }
                },
                enabled = parsed.filters.isNotEmpty() && !isLocked,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(50)
            ) {
                Text(stringResource(R.string.action_apply))
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}
