package com.daxtune.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
import com.daxtune.ui.components.ExpressiveActionButtonGroup
import com.daxtune.ui.components.ExpressiveActionItem
import com.daxtune.ui.components.ExpressiveButtonStyle
import com.daxtune.ui.components.ExpressiveConnectedToggleGroup
import com.daxtune.ui.components.ExpressiveSlider
import com.daxtune.ui.components.rememberDaxHaptics
import java.util.Locale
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
    var lastLiveIpcMs by remember { mutableStateOf(0L) }
    LaunchedEffect(storedState) {
        state = storedState
    }

    val ceqEnabled = selectedTuning.getBool("complex-equalizer-enable")
    val oemLeftRaw = remember(baseTuning) { baseTuning?.getIntList("complex-equalizer-tuning-left").orEmpty() }
    val oemRightRaw = remember(baseTuning) { baseTuning?.getIntList("complex-equalizer-tuning-right").orEmpty() }
    val hasOemCurve = remember(oemLeftRaw, oemRightRaw) {
        ComplexEqEngine.hasNonFlatOemCurve(oemLeftRaw, oemRightRaw)
    }
    val oemLeftDb = remember(oemLeftRaw) { ComplexEqEngine.decodeChannel(oemLeftRaw).magnitudesDb }

    // Compile live for 120 FPS graph display (~0.04 ms on 77 bins)
    val compiled = remember(state, oemLeftRaw, oemRightRaw) {
        ComplexEqEngine.compile(state, oemLeftRaw, oemRightRaw)
    }

    var selectedFilterId by remember(tuningName) { mutableStateOf(state.filters.firstOrNull()?.id) }
    var showPhaseCurve by remember { mutableStateOf(false) }
    var drawChannelMode by remember { mutableStateOf(PeqChannel.BOTH) }
    var showAutoEqSheet by remember { mutableStateOf(false) }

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
            if (now - lastLiveIpcMs >= 33L) {
                lastLiveIpcMs = now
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
        minOf(compiled.leftDb.minOrNull() ?: 0f, compiled.rightDb.minOrNull() ?: 0f)
    }
    val maxDb = remember(compiled) {
        maxOf(compiled.leftDb.maxOrNull() ?: 0f, compiled.rightDb.maxOrNull() ?: 0f)
    }

    // === CARD 1: Master Switch + Mode Toggle + Interactive 77-Bin Graph ===
    PeqCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "PEQ",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = ceqEnabled,
                onCheckedChange = { checked ->
                    haptics.toggle(checked)
                    controller.updateTuningParam(tuningName, "complex-equalizer-enable", checked.toString())
                }
            )
        }

        ExpressiveConnectedToggleGroup(
            options = listOf(
                stringResource(R.string.ceq_mode_parametric),
                stringResource(R.string.ceq_mode_draw)
            ),
            selectedIndex = if (state.mode == ComplexEqEditMode.PARAMETRIC) 0 else 1,
            onSelected = { idx ->
                val newMode = if (idx == 0) ComplexEqEditMode.PARAMETRIC else ComplexEqEditMode.DRAW
                if (newMode != state.mode) {
                    pushState(state.copy(mode = newMode))
                }
            }
        )

        // Compact legend & phase overlay toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(8.dp)) {}
                    Text("L", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(8.dp)) {}
                    Text("R", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = "${"%.1f".format(Locale.US, minDb)}..${"%+.1f".format(Locale.US, maxDb)} dB",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilterChip(
                selected = showPhaseCurve,
                onClick = {
                    haptics.click()
                    showPhaseCurve = !showPhaseCurve
                },
                shape = RoundedCornerShape(50),
                label = {
                    Text(
                        text = stringResource(R.string.ceq_phase_chip),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            )
        }

        ComplexEqEditorCanvas(
            leftDb = compiled.leftDb,
            rightDb = compiled.rightDb,
            leftPhaseDeg = compiled.leftPhaseDeg,
            rightPhaseDeg = compiled.rightPhaseDeg,
            oemLeftDb = if (state.baseMode == ComplexEqBaseMode.OVERLAY_OEM) oemLeftDb else emptyList(),
            mode = state.mode,
            filters = state.filters,
            selectedFilterId = selectedFilterId,
            enabled = ceqEnabled,
            showPhase = showPhaseCurve,
            onSelectFilter = { selectedFilterId = it },
            onDragFilter = { id, newFreq, newGain, isFinal ->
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
                val linked = drawChannelMode == PeqChannel.BOTH
                val nextL = state.drawLeftDb.toMutableList()
                val nextR = if (linked) nextL else state.drawRightDb.toMutableList()
                for (i in indices.indices) {
                    val idx = indices[i]
                    if (idx in 0 until ComplexEqEngine.BIN_COUNT) {
                        if (drawChannelMode == PeqChannel.BOTH || drawChannelMode == PeqChannel.LEFT) {
                            nextL[idx] = dbs[i]
                        }
                        if (drawChannelMode == PeqChannel.RIGHT) {
                            nextR[idx] = dbs[i]
                        }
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
    }

    // === CARD 2: Context Editor (Parametric Filters OR Draw Tools) ===
    if (state.mode == ComplexEqEditMode.PARAMETRIC) {
        PeqCard {
            // Horizontal row of filter chips + Add + AutoEQ
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                state.filters.forEachIndexed { idx, f ->
                    val freqLbl = if (f.freqHz >= 1000f) "${"%.1f".format(Locale.US, f.freqHz / 1000f)}k" else "${f.freqHz.roundToInt()}"
                    val gainLbl = if (f.type == PeqFilterType.HIGH_PASS || f.type == PeqFilterType.LOW_PASS) {
                        f.type.shortCode
                    } else {
                        "${"%+.1f".format(Locale.US, f.gainDb)}"
                    }
                    FilterChip(
                        selected = f.id == selectedFilterId,
                        onClick = {
                            haptics.click()
                            selectedFilterId = f.id
                        },
                        shape = RoundedCornerShape(50),
                        label = {
                            Text(
                                text = "#${idx + 1} $freqLbl $gainLbl",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    )
                }
                if (state.filters.size < ComplexEqEngine.MAX_FILTERS) {
                    FilledTonalButton(
                        onClick = {
                            haptics.click()
                            val nextId = (state.filters.maxOfOrNull { it.id } ?: 0L) + 1L
                            val pickedFreq = pickNextFilterFreqHz(state.filters)
                            val added = PeqFilter(id = nextId, type = PeqFilterType.PEAK, freqHz = pickedFreq, gainDb = 0f, q = 1.41f)
                            selectedFilterId = nextId
                            pushState(state.copy(filters = state.filters + added))
                        },
                        shape = RoundedCornerShape(50)
                    ) {
                        Text("+")
                    }
                }
                OutlinedButton(
                    onClick = {
                        haptics.click()
                        showAutoEqSheet = true
                    },
                    shape = RoundedCornerShape(50)
                ) {
                    Text("AutoEQ")
                }
            }

            val active = state.filters.firstOrNull { it.id == selectedFilterId }
            if (active != null) {
                HorizontalDivider()

                // Filter type selector
                val types = PeqFilterType.entries
                ExpressiveConnectedToggleGroup(
                    options = types.map { it.shortCode },
                    selectedIndex = types.indexOf(active.type).coerceAtLeast(0),
                    onSelected = { idx ->
                        val newType = types[idx]
                        val updated = state.filters.map { if (it.id == active.id) it.copy(type = newType) else it }
                        pushState(state.copy(filters = updated))
                    }
                )

                // Channel selector + Enable toggle + Remove button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val channels = PeqChannel.entries
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        channels.forEach { ch ->
                            FilterChip(
                                selected = active.channel == ch,
                                onClick = {
                                    haptics.click()
                                    val updated = state.filters.map { if (it.id == active.id) it.copy(channel = ch) else it }
                                    pushState(state.copy(filters = updated))
                                },
                                shape = RoundedCornerShape(50),
                                label = { Text(ch.code, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Switch(
                        checked = active.enabled,
                        onCheckedChange = { en ->
                            haptics.toggle(en)
                            val updated = state.filters.map { if (it.id == active.id) it.copy(enabled = en) else it }
                            pushState(state.copy(filters = updated))
                        }
                    )
                    if (state.filters.size > 1) {
                        TextButton(
                            onClick = {
                                haptics.click()
                                val remaining = state.filters.filterNot { it.id == active.id }
                                selectedFilterId = remaining.firstOrNull()?.id
                                pushState(state.copy(filters = remaining))
                            }
                        ) {
                            Text(
                                text = stringResource(R.string.action_delete),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                // Frequency slider (logarithmic 20 Hz .. 20 kHz)
                val minLogF = ln(ComplexEqEngine.MIN_FREQ_HZ.toDouble()).toFloat()
                val maxLogF = ln(ComplexEqEngine.MAX_FREQ_HZ.toDouble()).toFloat()
                val curLogF = ln(active.freqHz.coerceIn(ComplexEqEngine.MIN_FREQ_HZ, ComplexEqEngine.MAX_FREQ_HZ).toDouble()).toFloat()
                PeqSliderRow(
                    label = stringResource(R.string.ceq_frequency),
                    valueText = if (active.freqHz >= 1000f) "${"%.2f".format(Locale.US, active.freqHz / 1000f)} kHz" else "${active.freqHz.roundToInt()} Hz",
                    value = curLogF,
                    valueRange = minLogF..maxLogF,
                    onValueChange = { logV ->
                        val hz = exp(logV.toDouble()).toFloat()
                            .let { if (it < 200f) it.roundToInt().toFloat() else (it / 5f).roundToInt() * 5f }
                            .coerceIn(ComplexEqEngine.MIN_FREQ_HZ, ComplexEqEngine.MAX_FREQ_HZ)
                        val updated = state.filters.map { if (it.id == active.id) it.copy(freqHz = hz) else it }
                        pushState(state.copy(filters = updated), persist = false, autoEnable = !ceqEnabled)
                    },
                    onValueChangeFinished = {
                        pushState(state, persist = true, sendLive = true, autoEnable = !ceqEnabled)
                    }
                )

                // Gain slider (-24 .. +18 dB), hidden for HPF/LPF
                if (active.type != PeqFilterType.HIGH_PASS && active.type != PeqFilterType.LOW_PASS) {
                    PeqSliderRow(
                        label = stringResource(R.string.ceq_gain),
                        valueText = "${"%+.1f".format(Locale.US, active.gainDb)} dB",
                        value = active.gainDb,
                        valueRange = ComplexEqEngine.MIN_GAIN_DB..ComplexEqEngine.MAX_GAIN_DB,
                        onValueChange = { db ->
                            val snapped = (db * 10f).roundToInt() / 10f
                            val updated = state.filters.map { if (it.id == active.id) it.copy(gainDb = snapped) else it }
                            pushState(state.copy(filters = updated), persist = false, autoEnable = !ceqEnabled)
                        },
                        onValueChangeFinished = {
                            pushState(state, persist = true, sendLive = true, autoEnable = !ceqEnabled)
                        }
                    )
                }

                // Q factor slider (logarithmic 0.30 .. 12.0)
                val minLogQ = ln(ComplexEqEngine.MIN_Q.toDouble()).toFloat()
                val maxLogQ = ln(ComplexEqEngine.MAX_Q.toDouble()).toFloat()
                val curLogQ = ln(active.q.coerceIn(ComplexEqEngine.MIN_Q, ComplexEqEngine.MAX_Q).toDouble()).toFloat()
                PeqSliderRow(
                    label = stringResource(R.string.ceq_q_factor),
                    valueText = "${"%.2f".format(Locale.US, active.q)}",
                    value = curLogQ,
                    valueRange = minLogQ..maxLogQ,
                    onValueChange = { logQ ->
                        val q = (exp(logQ.toDouble()).toFloat() * 100f).roundToInt() / 100f
                        val clampedQ = q.coerceIn(ComplexEqEngine.MIN_Q, ComplexEqEngine.MAX_Q)
                        val updated = state.filters.map { if (it.id == active.id) it.copy(q = clampedQ) else it }
                        pushState(state.copy(filters = updated), persist = false, autoEnable = !ceqEnabled)
                    },
                    onValueChangeFinished = {
                        pushState(state, persist = true, sendLive = true, autoEnable = !ceqEnabled)
                    }
                )
            }
        }
    } else {
        // DRAW mode tools card
        PeqCard {
            val drawChannels = PeqChannel.entries
            ExpressiveConnectedToggleGroup(
                options = drawChannels.map { it.code },
                selectedIndex = drawChannels.indexOf(drawChannelMode).coerceAtLeast(0),
                onSelected = { idx ->
                    drawChannelMode = drawChannels[idx]
                    val linked = drawChannelMode == PeqChannel.BOTH
                    if (linked && !state.drawLinked) {
                        pushState(state.copy(drawLinked = true, drawRightDb = state.drawLeftDb))
                    } else if (!linked && state.drawLinked) {
                        pushState(state.copy(drawLinked = false, drawRightDb = state.drawLeftDb))
                    }
                }
            )
            ExpressiveActionButtonGroup(
                items = listOf(
                    ExpressiveActionItem(
                        label = stringResource(R.string.ceq_draw_smooth),
                        style = ExpressiveButtonStyle.TONAL,
                        onClick = {
                            val smL = ComplexEqEngine.smoothDrawCurve(state.drawLeftDb)
                            val smR = if (state.drawLinked) smL else ComplexEqEngine.smoothDrawCurve(state.drawRightDb)
                            pushState(state.copy(drawLeftDb = smL, drawRightDb = smR))
                        }
                    ),
                    ExpressiveActionItem(
                        label = stringResource(R.string.ceq_draw_clear),
                        style = ExpressiveButtonStyle.OUTLINED,
                        onClick = {
                            val zero = List(ComplexEqEngine.BIN_COUNT) { 0f }
                            val nextL = if (drawChannelMode == PeqChannel.RIGHT) state.drawLeftDb else zero
                            val nextR = if (drawChannelMode == PeqChannel.LEFT) state.drawRightDb else zero
                            pushState(state.copy(drawLeftDb = nextL, drawRightDb = nextR))
                        }
                    )
                ),
                height = 42.dp,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
            )
        }
    }

    // === CARD 3: Phase, Base Curve, Preamp, L/R Micro-Delay & Reset ===
    PeqCard {
        Text(
            text = stringResource(R.string.ceq_dsp_phase_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )

        // Phase response mode: Linear (0 deg) vs Minimum Phase
        ExpressiveConnectedToggleGroup(
            options = listOf(
                stringResource(R.string.ceq_phase_linear),
                stringResource(R.string.ceq_phase_minimum)
            ),
            selectedIndex = if (state.phaseMode == ComplexEqPhaseMode.LINEAR) 0 else 1,
            onSelected = { idx ->
                val pm = if (idx == 0) ComplexEqPhaseMode.LINEAR else ComplexEqPhaseMode.MINIMUM
                pushState(state.copy(phaseMode = pm))
            }
        )

        // Base curve mode (shown when OEM has non-flat curve, or user selected OVERLAY_OEM)
        if (hasOemCurve || state.baseMode == ComplexEqBaseMode.OVERLAY_OEM) {
            ExpressiveConnectedToggleGroup(
                options = listOf(
                    stringResource(R.string.ceq_base_flat),
                    stringResource(R.string.ceq_base_oem)
                ),
                selectedIndex = if (state.baseMode == ComplexEqBaseMode.FLAT) 0 else 1,
                onSelected = { idx ->
                    val bm = if (idx == 0) ComplexEqBaseMode.FLAT else ComplexEqBaseMode.OVERLAY_OEM
                    pushState(state.copy(baseMode = bm))
                }
            )
        }

        // Preamp with one-tap Auto anti-clip button
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = stringResource(R.string.ceq_preamp), style = MaterialTheme.typography.bodySmall)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${"%+.1f".format(Locale.US, state.preampDb)} dB",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace
                    )
                    TextButton(
                        onClick = {
                            haptics.click()
                            val suggested = ComplexEqEngine.suggestAutoPreampDb(state, oemLeftRaw, oemRightRaw)
                            pushState(state.copy(preampDb = suggested))
                        }
                    ) {
                        Text(stringResource(R.string.ceq_auto))
                    }
                }
            }
            ExpressiveSlider(
                value = state.preampDb,
                onValueChange = { v ->
                    val snapped = (v * 10f).roundToInt() / 10f
                    pushState(state.copy(preampDb = snapped), persist = false)
                },
                valueRange = -18f..12f,
                onValueChangeFinished = { pushState(state, persist = true, sendLive = true) }
            )
        }

        // L/R Micro-Delay (pure all-pass phase ramp)
        val delayLabel = when {
            state.delayRightMs > 0.01f -> "R +${"%.2f".format(Locale.US, state.delayRightMs)} ms"
            state.delayRightMs < -0.01f -> "L +${"%.2f".format(Locale.US, -state.delayRightMs)} ms"
            else -> "0.00 ms"
        }
        PeqSliderRow(
            label = stringResource(R.string.ceq_delay_lr),
            valueText = delayLabel,
            value = state.delayRightMs,
            valueRange = ComplexEqEngine.MIN_DELAY_MS..ComplexEqEngine.MAX_DELAY_MS,
            onValueChange = { v ->
                val snapped = (v * 20f).roundToInt() / 20f
                pushState(state.copy(delayRightMs = snapped), persist = false)
            },
            onValueChangeFinished = { pushState(state, persist = true, sendLive = true) }
        )

        HorizontalDivider()

        if (hasOemCurve) {
            ExpressiveActionButtonGroup(
                items = listOf(
                    ExpressiveActionItem(
                        label = stringResource(R.string.ceq_reset_filters),
                        style = ExpressiveButtonStyle.OUTLINED,
                        isDestructive = true,
                        onClick = {
                            val cleared = state.copy(
                                preampDb = 0f,
                                delayRightMs = 0f,
                                filters = ComplexEqTuningState.defaultFilters(),
                                drawLeftDb = List(ComplexEqEngine.BIN_COUNT) { 0f },
                                drawRightDb = List(ComplexEqEngine.BIN_COUNT) { 0f }
                            )
                            pushState(cleared, persist = true, sendLive = true)
                        }
                    ),
                    ExpressiveActionItem(
                        label = stringResource(R.string.ceq_restore_stock),
                        style = ExpressiveButtonStyle.TONAL,
                        isDestructive = true,
                        onClick = {
                            controller.resetComplexEqToOem(tuningName)
                        }
                    )
                ),
                height = 42.dp,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
            )
        } else {
            OutlinedButton(
                onClick = {
                    haptics.reset()
                    controller.resetComplexEqToFlat(tuningName)
                },
                modifier = Modifier.fillMaxWidth().height(42.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                shape = RoundedCornerShape(50)
            ) {
                Text(stringResource(R.string.ceq_reset_all), maxLines = 1)
            }
        }
    }

    if (showAutoEqSheet) {
        AutoEqImportExportSheet(
            currentState = state,
            context = context,
            onDismiss = { showAutoEqSheet = false },
            onApply = { preamp, filters ->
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

@Composable
private fun PeqCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun PeqSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodySmall)
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace
            )
        }
        ExpressiveSlider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            onValueChangeFinished = onValueChangeFinished
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutoEqImportExportSheet(
    currentState: ComplexEqTuningState,
    context: Context,
    onDismiss: () -> Unit,
    onApply: (preampDb: Float?, filters: List<PeqFilter>) -> Unit
) {
    val haptics = rememberDaxHaptics()
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val textFieldState = rememberTextFieldState(initialText = ComplexEqEngine.toAutoEqText(currentState))
    val currentText = textFieldState.text.toString()
    val parsed = remember(currentText) { ComplexEqEngine.parseAutoEqText(currentText) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                placeholder = {
                    Text(
                        text = "Preamp: -4.2 dB\nFilter 1: ON PK Fc 105 Hz Gain 3.8 dB Q 0.71",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                },
                shape = RoundedCornerShape(18.dp)
            )

            val summary = buildString {
                append(stringResource(R.string.ceq_autoeq_found, parsed.filters.size))
                parsed.preampDb?.let {
                    append(" · Preamp ${"%+.1f".format(Locale.US, it)} dB")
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
                    haptics.click()
                    onApply(parsed.preampDb, parsed.filters)
                },
                enabled = parsed.filters.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(50)
            ) {
                Text(stringResource(R.string.action_apply))
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}
