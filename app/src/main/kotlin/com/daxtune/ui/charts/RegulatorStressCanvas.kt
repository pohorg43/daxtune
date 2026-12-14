package com.daxtune.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.model.DaxScale
import com.daxtune.ui.components.rememberDaxHaptics
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val StressBandCount = 4
private const val StressStepRaw = DaxScale.TICKS_PER_DB / 2
private const val StressMaxRaw = 18 * DaxScale.TICKS_PER_DB

private fun snapStressAmount(raw: Float): Int =
    (raw / StressStepRaw).roundToInt().coerceIn(0, StressMaxRaw / StressStepRaw) * StressStepRaw

@Composable
fun RegulatorStressCanvas(
    amountsRaw: List<Int>,
    enabled: Boolean,
    isLocked: Boolean,
    onAmountChanged: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (amountsRaw.size != StressBandCount) return

    var selectedBand by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    val latestAmounts by rememberUpdatedState(amountsRaw)
    val latestOnChange by rememberUpdatedState(onAmountChanged)
    val haptics by rememberUpdatedState(rememberDaxHaptics())
    val axis = rememberAdaptiveAxisBound(
        peakValue = DaxScale.rawToDb(amountsRaw.max().coerceIn(0, StressMaxRaw)),
        steps = remember { listOf(12f, 18f) },
        isGestureActive = dragging,
        label = "regulatorStressAxis"
    )
    val animatedBound = axis.animatedBoundState
    val enabledMix = rememberChartEnabledMixState(enabled, "regulatorStressEnabled")
    val dotScale = rememberCouiFaderDotScaleState(dragging)
    val colors = MaterialTheme.colorScheme
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = rememberChartAxisLabelStyle()
    val bandLabels = (1..StressBandCount).map { stringResource(R.string.regulator_stress_band, it) }
    val bandLayouts = remember(textMeasurer, labelStyle, bandLabels) {
        val selectedStyle = labelStyle.copy(fontWeight = FontWeight.SemiBold)
        bandLabels.map { textMeasurer.measure(it, labelStyle) to textMeasurer.measure(it, selectedStyle) }
    }
    val tickLayouts = remember(textMeasurer, labelStyle, axis.targetBound) {
        (0..axis.targetBound.toInt() step 6).map { db ->
            val label = if (db == 0) "0" else "+$db"
            db.toFloat() to textMeasurer.measure(label, labelStyle)
        }
    }
    val density = LocalDensity.current
    val left = with(density) { DaxChartTokens.PlotLeftWithYAxis.toPx() }
    val rightPad = with(density) { DaxChartTokens.PlotRightPad.toPx() }
    val top = with(density) { DaxChartTokens.PlotTopWithHud.toPx() }
    val bottomPad = with(density) { DaxChartTokens.PlotBottomWithXAxis.toPx() }
    val radius = with(density) { CouiChartFaderTokens.TrackWidth.toPx() / 2f }
    val gridDash = remember(density) {
        with(density) { PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())) }
    }

    fun centerX(band: Int, width: Float) = left + (width - left - rightPad) * (band + 0.5f) / StressBandCount

    DaxChartSurface(isLocked = isLocked, modifier = modifier) {
        Canvas(
            Modifier.fillMaxWidth().height(176.dp).pointerInput(isLocked, density) {
                val hitRadius = 28.dp.toPx()
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val width = size.width.toFloat()
                    val bottom = size.height - bottomPad
                    val trackSpan = bottom - top - 2f * radius
                    if (trackSpan <= 0f || width <= left + rightPad) return@awaitEachGesture
                    val band = (0 until StressBandCount).minBy { abs(down.position.x - centerX(it, width)) }
                    val dx = down.position.x - centerX(band, width)
                    val dy = down.position.y - down.position.y.coerceIn(top, bottom)
                    if (hypot(dx, dy) > hitRadius) return@awaitEachGesture

                    if (!isLocked) down.consume()
                    var lastRaw = latestAmounts[band].coerceIn(0, StressMaxRaw)
                    var accumulated = lastRaw.toFloat()
                    var previousY = down.position.y
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) break
                            if (!change.pressed) {
                                if (!dragging) {
                                    selectedBand = band
                                    haptics.click()
                                }
                                break
                            }
                            val travel = change.position - down.position
                            if (isLocked) {
                                if (travel.getDistance() > slop) break
                                continue
                            }
                            change.consume()
                            val deltaY = if (dragging) change.position.y - previousY else {
                                if (abs(travel.y) <= slop) continue
                                selectedBand = band
                                dragging = true
                                haptics.click()
                                travel.y - travel.y.coerceIn(-slop, slop)
                            }
                            previousY = change.position.y
                            if (deltaY == 0f) continue
                            accumulated = (accumulated - deltaY / trackSpan * animatedBound.value * DaxScale.TICKS_PER_DB)
                                .coerceIn(0f, StressMaxRaw.toFloat())
                            val raw = snapStressAmount(accumulated)
                            if (raw != lastRaw) {
                                lastRaw = raw
                                haptics.tick()
                                latestOnChange(band, raw)
                            }
                        }
                    } finally {
                        dragging = false
                    }
                }
            }
        ) {
            val right = size.width - rightPad
            val bottom = size.height - bottomPad
            if (right <= left || bottom - top <= 2f * radius) return@Canvas
            val bound = animatedBound.value
            val mix = enabledMix.value
            val alpha = 0.45f + 0.55f * mix
            val accent = lerp(colors.onSurfaceVariant, colors.primary, mix)
            val dot = lerp(colors.surfaceContainerLowest, colors.onPrimary, mix)
            fun y(db: Float) = valueToFaderY(db, 0f, bound, top, bottom, radius)
            val zeroY = y(0f)

            clipRect(left = left, top = top, right = right, bottom = bottom) {
                tickLayouts.forEach { (db, _) ->
                    if (db <= bound) {
                        val tickY = y(db)
                        drawLine(colors.outlineVariant.copy(alpha = 0.3f * alpha), Offset(left, tickY),
                            Offset(right, tickY), strokeWidth = 1.dp.toPx(), pathEffect = gridDash)
                    }
                }
            }
            amountsRaw.forEachIndexed { band, raw ->
                val selected = band == selectedBand
                val x = centerX(band, size.width)
                drawCouiVerticalFader(
                    centerX = x, plotTop = top, plotBottom = bottom,
                    zeroY = zeroY, valueY = y(DaxScale.rawToDb(raw.coerceIn(0, StressMaxRaw))),
                    isUnipolarDown = false, trackColor = colors.onSurface,
                    fillColor = if (selected) accent else accent.copy(alpha = 0.72f), dotColor = dot,
                    isSelected = selected, isDragging = selected && dragging, alpha = alpha,
                    dotScale = if (selected) dotScale.value else 1f
                )
                val (normal, emphasized) = bandLayouts[band]
                val layout = if (selected) emphasized else normal
                val origin = Offset(x - layout.size.width / 2f, bottom + 5.dp.toPx())
                if (selected) drawText(layout, topLeft = origin, color = accent) else drawText(layout, topLeft = origin)
            }
            tickLayouts.forEach { (db, layout) ->
                if (db <= bound) drawText(layout, topLeft = Offset(6.dp.toPx(), y(db) - layout.size.height / 2f))
            }
        }

        // Keep each of the four former sliders adjustable through accessibility services.
        Row(Modifier.matchParentSize().padding(start = DaxChartTokens.PlotLeftWithYAxis, end = DaxChartTokens.PlotRightPad,
            top = DaxChartTokens.PlotTopWithHud, bottom = DaxChartTokens.PlotBottomWithXAxis)) {
            amountsRaw.forEachIndexed { band, value ->
                val raw = value.coerceIn(0, StressMaxRaw)
                Spacer(Modifier.weight(1f).fillMaxHeight().semantics {
                    contentDescription = bandLabels[band]
                    stateDescription = DaxScale.formatDb(raw)
                    progressBarRangeInfo = ProgressBarRangeInfo(DaxScale.rawToDb(raw), 0f..18f, StressMaxRaw / StressStepRaw - 1)
                    onClick { selectedBand = band; true }
                    if (!isLocked) setProgress { db ->
                        val next = snapStressAmount(db * DaxScale.TICKS_PER_DB)
                        selectedBand = band
                        if (next != raw) onAmountChanged(band, next)
                        next != raw
                    }
                })
            }
        }
        DaxChartHud(Modifier.align(Alignment.TopEnd).padding(top = DaxChartTokens.HudTopPadding, end = DaxChartTokens.HudEndPadding)) {
            DaxChartHudDot(color = lerp(colors.onSurfaceVariant, colors.primary, enabledMix.value))
            DaxChartHudText(stringResource(R.string.regulator_stress_hud, bandLabels[selectedBand],
                DaxScale.formatDb(amountsRaw[selectedBand].coerceIn(0, StressMaxRaw))))
        }
    }
}
