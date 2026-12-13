package com.daxtune.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.model.DaxScale
import com.daxtune.ui.components.rememberDaxHaptics
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val SIB_MIN_RAW = -560
private const val LEVELER_MIN_RAW = -640

/** Plain one-decimal dBFS number without a unit; the unit lives in the HUD string resource. */
private fun formatLevelerDb(raw: Int): String {
    val db = raw.coerceIn(LEVELER_MIN_RAW, 0) / 16f
    val clean = if (db == 0f) 0f else db
    return String.format(Locale.US, "%.1f", clean)
}

/**
 * Six downward sibilance cut faders (B1..B6) in -560..0 raw (1/16 dB). The positive
 * Y bound adapts (12/24/35 dB) through [rememberAdaptiveAxisBound]: labels follow the
 * target bound (cached layouts), while drawing and pointer mapping follow the latest
 * animated bound, which can never shrink mid-gesture. All bands render through the
 * shared COUI vertical-fader renderer ([drawCouiVerticalFader], `isUnipolarDown = true`):
 * the value-to-Y mapping ([valueToFaderY] / [faderYToValue]) insets the dot radius from
 * both ends of the track, so the full range stays reachable while the dot never
 * protrudes past the plot edges. The full track (top..bottom, including 0 dB) is
 * hit-tested so even a zero-cut band stays grabbable. Dragging moves that band in
 * 0.5 dB steps (snapped 8 raw) via an incremental float accumulator scaled by the
 * latest animated bound; a locked short tap still selects/shows the HUD, but a
 * locked drag never updates values; empty space passes through for scrolling.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SibilanceCanvas(
    gainsRaw: List<Int>,
    enabled: Boolean,
    isLocked: Boolean,
    onGainChanged: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberDaxHaptics()
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val chartBackground = MaterialTheme.colorScheme.surfaceContainerLowest
    val zeroAxisColor = onSurfaceVariant.copy(alpha = 0.5f)

    var selectedIndex by remember(gainsRaw.size) { mutableIntStateOf(0) }
    var isGestureActive by remember { mutableStateOf(false) }
    var dragIndex by remember { mutableStateOf<Int?>(null) }
    var liveRaw by remember { mutableStateOf<Int?>(null) }
    var showHudRequest by remember { mutableStateOf(0) }

    val safeIndex = selectedIndex.coerceIn(0, (gainsRaw.size - 1).coerceAtLeast(0))
    val selectedRaw = gainsRaw.getOrNull(safeIndex)?.coerceIn(SIB_MIN_RAW, 0) ?: 0
    val hudRaw = if (dragIndex == safeIndex) (liveRaw ?: selectedRaw) else selectedRaw

    val peakDb = gainsRaw.maxOfOrNull { abs(it.coerceIn(SIB_MIN_RAW, 0) / 16f) } ?: 0f
    val axisSteps = remember { listOf(12f, 24f, 35f) }
    val axisState = rememberAdaptiveAxisBound(
        peakValue = peakDb,
        steps = axisSteps,
        isGestureActive = isGestureActive,
        expandMargin = 0.5f,
        shrinkMargin = 2f,
        label = "sibilanceAxisBound"
    )
    val targetBound = axisState.targetBound
    // Direct State from the helper (no SideEffect mirror): reading .value happens
    // only in Canvas draw / pointer handling, so bound animation redraws without
    // recomposing the whole card.
    val animatedBoundState = axisState.animatedBoundState

    val axisTextStyle = rememberChartAxisLabelStyle()
    // Tick labels keyed to the target bound only: they swap once, discretely, with no
    // per-frame re-measure while the animated bound catches up.
    val tickLayouts = remember(textMeasurer, axisTextStyle, targetBound) {
        val tickDbs = when {
            targetBound <= 12f -> listOf(0f, -6f, -12f)
            targetBound <= 24f -> listOf(0f, -12f, -24f)
            else -> listOf(0f, -18f, -35f)
        }
        tickDbs.map { db ->
            val label = if (db == 0f) "0" else db.roundToInt().toString()
            db to textMeasurer.measure(label, axisTextStyle)
        }
    }
    // Selected band label is primary + SemiBold; both variants are cached so selection
    // changes never re-measure.
    val bandLabelTextStyle = remember(axisTextStyle) {
        axisTextStyle.copy(fontWeight = FontWeight.SemiBold)
    }
    val bandLabelLayouts = remember(textMeasurer, axisTextStyle, gainsRaw.size) {
        (1..gainsRaw.size).map { bandNo ->
            "B$bandNo" to textMeasurer.measure("B$bandNo", axisTextStyle)
        }
    }
    val bandLabelSelectedLayouts = remember(textMeasurer, bandLabelTextStyle, gainsRaw.size) {
        (1..gainsRaw.size).map { bandNo ->
            "B$bandNo" to textMeasurer.measure("B$bandNo", bandLabelTextStyle)
        }
    }

    val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }

    val activeMixState: State<Float> = rememberChartEnabledMixState(enabled, "sibilanceActiveMix")

    // Dot grows only while its band is the active drag; merely selected bands stay at
    // the rest size. Stays a State so Canvas reads .value in the draw phase.
    val faderDotScaleState: State<Float> = rememberCouiFaderDotScaleState(
        isDragging = dragIndex != null && dragIndex == safeIndex
    )

    val latestGains by rememberUpdatedState(gainsRaw)
    val latestLocked by rememberUpdatedState(isLocked)
    val latestOnGainChanged by rememberUpdatedState(onGainChanged)
    val latestHaptics by rememberUpdatedState(haptics)
    val latestAnimatedBound by rememberUpdatedState(animatedBoundState)

    val plotLeftPx = with(density) { DaxChartTokens.PlotLeftWithYAxis.toPx() }
    val plotRightPadPx = with(density) { DaxChartTokens.PlotRightPad.toPx() }
    val padTopPx = with(density) { DaxChartTokens.PlotTopWithHud.toPx() }
    val plotTopPx = padTopPx + with(density) { 10.dp.toPx() }
    val bottomPadPx = with(density) { DaxChartTokens.PlotBottomWithXAxis.toPx() }
    val hitRadiusPx = with(density) { 28.dp.toPx() }
    val faderRadiusPx = with(density) { CouiChartFaderTokens.TrackWidth.toPx() / 2f }

    fun centerXForIndex(idx: Int, count: Int, width: Float): Float {
        val plotW = (width - plotLeftPx - plotRightPadPx).coerceAtLeast(1f)
        val colW = plotW / count.coerceAtLeast(1)
        return plotLeftPx + colW * (idx + 0.5f)
    }

    // Downward Y only: 0 dB at the top, negative dB below; labels use the target
    // bound, drawing and gestures use the animated bound passed in here. The dot
    // position comes from the shared mapping so the radius is inset from both plot
    // ends (same value in drawing and pointer handling).
    fun yForDb(db: Float, height: Float, bound: Float): Float {
        val bottom = height - bottomPadPx
        // Bound is a positive magnitude (12/24/35); fader values run -bound..0, with
        // 0 at the top (zeroY) and -bound at the bottom. [valueToFaderY] maps max to
        // top+r and min to bottom-r, so the dot stays inside the plot at full range.
        return valueToFaderY(
            value = db,
            minVal = -bound.coerceAtLeast(0.01f),
            maxVal = 0f,
            plotTop = plotTopPx,
            plotBottom = bottom,
            r = faderRadiusPx
        )
    }

    val hudText = stringResource(
        R.string.dynamics_sibilance_hud,
        safeIndex + 1,
        DaxScale.formatDb(hudRaw)
    )
    val summaryText = stringResource(
        R.string.dynamics_sibilance_hud,
        safeIndex + 1,
        DaxScale.formatDb(selectedRaw)
    )

    DaxChartSurface(
        isLocked = isLocked,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier.semantics { contentDescription = summaryText }
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .clip(RoundedCornerShape(DaxChartTokens.CornerRadius))
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val pts = latestGains
                            if (pts.isEmpty()) return@awaitEachGesture
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()

                            // Grab test: full track (plot top..bottom) distance, so a
                            // band sitting at 0 dB stays grabbable anywhere along its
                            // column; both ends of the track stay reachable.
                            val trackTop = plotTopPx
                            val trackBottom = h - bottomPadPx
                            var nearestIdx = 0
                            var nearestDist = Float.MAX_VALUE
                            pts.forEachIndexed { idx, raw ->
                                val cx = centerXForIndex(idx, pts.size, w)
                                val closestY = down.position.y.coerceIn(trackTop, trackBottom)
                                val dist = hypot(cx - down.position.x, closestY - down.position.y)
                                if (dist < nearestDist) {
                                    nearestDist = dist
                                    nearestIdx = idx
                                }
                            }
                            if (nearestDist > hitRadiusPx) return@awaitEachGesture

                            if (latestLocked) {
                                // Locked short tap: select + surface the HUD on release
                                // without moving the value; locked drags never update.
                                var movedWhileLocked = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        if (!movedWhileLocked) {
                                            selectedIndex = nearestIdx
                                            showHudRequest++
                                        }
                                        break
                                    }
                                    val movedDist = hypot(
                                        change.position.x - down.position.x,
                                        change.position.y - down.position.y
                                    )
                                    if (movedDist > with(density) { 8.dp.toPx() }) movedWhileLocked = true
                                }
                                return@awaitEachGesture
                            }

                            down.consume()
                            selectedIndex = nearestIdx
                            dragIndex = nearestIdx
                            val startRaw = pts[nearestIdx].coerceIn(SIB_MIN_RAW, 0)
                            liveRaw = startRaw
                            isGestureActive = true
                            latestHaptics.click()
                            // Incremental float accumulator (master pattern): each
                            // event adds only stepDy since the previous event, scaled
                            // by the *latest* animated bound, so a stationary pointer
                            // cannot move the value when the axis animates.
                            var accumRaw = startRaw.toFloat()
                            var prevY = down.position.y
                            var lastSentRaw = startRaw
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    change.consume()
                                    val stepDy = change.position.y - prevY
                                    prevY = change.position.y
                                    val curBound = latestAnimatedBound.value.coerceAtLeast(0.01f)
                                    // Radius-inset span: the dot travels (bottom-r)-(top+r),
                                    // so the per-pixel sensitivity follows the same mapping
                                    // as drawing; the full -bound..0 range stays reachable.
                                    val trackSpan = (trackBottom - trackTop - faderRadiusPx * 2f)
                                        .coerceAtLeast(1f)
                                    // Negated: finger down (stepDy>0) must DECREASE the
                                    // gain (more cut, dot moves DOWN) — values run
                                    // -bound..0 with 0 at the top, so the dot/finger
                                    // pairing needs the opposite sign of the raw span fraction.
                                    val dyRaw = -(stepDy / trackSpan) * curBound * 16f
                                    accumRaw = (accumRaw + dyRaw)
                                        .coerceIn(SIB_MIN_RAW.toFloat(), 0f)
                                    val snapped = ((accumRaw / 8f).roundToInt() * 8)
                                        .coerceIn(SIB_MIN_RAW, 0)
                                    liveRaw = snapped
                                    if (snapped != lastSentRaw) {
                                        lastSentRaw = snapped
                                        latestHaptics.tick()
                                        latestOnGainChanged(nearestIdx, snapped)
                                    }
                                }
                            } finally {
                                dragIndex = null
                                liveRaw = null
                                isGestureActive = false
                            }
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                val left = plotLeftPx
                val right = w - plotRightPadPx
                val top = plotTopPx
                val bottom = h - bottomPadPx
                val bound = animatedBoundState.value
                val activeMix = activeMixState.value
                val accentPrimary = lerp(onSurfaceVariant, primary, activeMix)
                val contentAlpha = 0.45f + 0.55f * activeMix
                val zeroY = top
                val count = gainsRaw.size
                // Base alphas per COUI spec; the renderer's `alpha` (contentAlpha,
                // .45 when disabled) is applied on top, so these are not premultiplied
                // here. Disabled state desaturates the accent fill toward gray.
                val fillColor = accentPrimary
                val fillColorNonSelected = accentPrimary.copy(alpha = 0.72f)
                // Dot follows the enabled interpolation like the fill (never raw White).
                val dotColor = lerp(chartBackground, onPrimary, activeMix)

                // Background grid / zero axis first, then the faders on top. No
                // selected column, halo, or protruding tip: all six bands are the
                // shared renderer (fill from 0, dot inset by its radius).
                clipRect(left = left, top = padTopPx, right = right, bottom = bottom) {
                    tickLayouts.forEach { (db, _) ->
                        val y = yForDb(db, h, bound)
                        if (db == 0f) {
                            drawLine(
                                color = zeroAxisColor.copy(alpha = 0.5f * contentAlpha),
                                start = Offset(left, y),
                                end = Offset(right, y),
                                strokeWidth = 1.dp.toPx()
                            )
                        } else {
                            drawLine(
                                color = outlineVariant.copy(alpha = 0.25f * contentAlpha),
                                start = Offset(left, y),
                                end = Offset(right, y),
                                strokeWidth = 1f,
                                pathEffect = gridDash
                            )
                        }
                    }
                }

                // Faders (incl. COUI selected/drag outlines) draw AFTER the plot
                // clip so their outlines/halos are never cut at the plot edges.
                if (count > 0) {
                    gainsRaw.forEachIndexed { idx, raw ->
                        val cx = centerXForIndex(idx, count, w)
                        val valueY = yForDb(raw.coerceIn(SIB_MIN_RAW, 0) / 16f, h, bound)
                        val isSelected = idx == safeIndex
                        val isThisDrag = isSelected && dragIndex == idx
                        drawCouiVerticalFader(
                            centerX = cx,
                            plotTop = top,
                            plotBottom = bottom,
                            zeroY = zeroY,
                            valueY = valueY,
                            isUnipolarDown = true,
                            trackColor = onSurface,
                            fillColor = if (isSelected) fillColor else fillColorNonSelected,
                            dotColor = dotColor,
                            isSelected = isSelected,
                            isDragging = isThisDrag,
                            alpha = contentAlpha,
                            dotScale = if (isThisDrag) faderDotScaleState.value else 1f
                        )
                    }
                }

                // Axis labels are drawn last and are not dimmed with the graph.
                tickLayouts.forEach { (db, layout) ->
                    val y = yForDb(db, h, bound)
                    val labelY = (y - layout.size.height / 2f).coerceIn(
                        0f,
                        (h - layout.size.height).coerceAtLeast(0f)
                    )
                    drawText(layout, topLeft = Offset(8.dp.toPx(), labelY))
                }
                bandLabelLayouts.forEachIndexed { idx, (_, layout) ->
                    val isSelected = idx == safeIndex
                    val activeLayout = if (isSelected) {
                        bandLabelSelectedLayouts.getOrNull(idx)?.second ?: layout
                    } else {
                        layout
                    }
                    val cx = centerXForIndex(idx, count, w)
                    val labelX = (cx - activeLayout.size.width / 2f).coerceIn(
                        plotLeftPx,
                        (w - plotRightPadPx - activeLayout.size.width).coerceAtLeast(plotLeftPx)
                    )
                    if (isSelected) {
                        drawText(activeLayout, topLeft = Offset(labelX, bottom + 5.dp.toPx()), color = accentPrimary)
                    } else {
                        drawText(activeLayout, topLeft = Offset(labelX, bottom + 5.dp.toPx()))
                    }
                }
            }

            if (dragIndex != null || showHudRequest > 0) {
                DaxChartHud(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = DaxChartTokens.HudTopPadding, end = DaxChartTokens.HudEndPadding)
                ) {
                    DaxChartHudDot(color = lerp(onSurfaceVariant, primary, activeMixState.value))
                    DaxChartHudText(text = hudText)
                }
            }
        }
    }
}

/**
 * Volume leveler input/output target editor over -40..0 dBFS on both axes.
 *
 * The drawn curve is an illustrative preview only, not an exact DSP claim: with
 * slope = 1f - (amount.coerceIn(0, 10) / 10f) * 0.78f it follows
 * y = (outTargetRaw / 16f + (x - inTargetRaw / 16f) * slope).coerceIn(-40f, 0f),
 * so amount 0 degenerates to the dashed 1:1 diagonal when the targets match, and a
 * target mismatch deliberately offsets the curve vertically. The node sits at the
 * in/out target with dashed projections to both axes; dragging is anchored to the
 * grab point (no jump) and snaps targets to 1 dB (16 raw).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VolumeLevelerCanvas(
    amount: Int,
    inTargetRaw: Int,
    outTargetRaw: Int,
    enabled: Boolean,
    isLocked: Boolean,
    onTargetsChanged: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberDaxHaptics()
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val chartBackground = MaterialTheme.colorScheme.surfaceContainerLowest

    var isGestureActive by remember { mutableStateOf(false) }
    var liveInRaw by remember { mutableStateOf<Int?>(null) }
    var liveOutRaw by remember { mutableStateOf<Int?>(null) }

    val displayInRaw = (liveInRaw ?: inTargetRaw).coerceIn(LEVELER_MIN_RAW, 0)
    val displayOutRaw = (liveOutRaw ?: outTargetRaw).coerceIn(LEVELER_MIN_RAW, 0)

    val axisTextStyle = rememberChartAxisLabelStyle()
    val tickLayouts = remember(textMeasurer, axisTextStyle) {
        listOf(-40, -30, -20, -10, 0).map { db ->
            db to textMeasurer.measure(db.toString(), axisTextStyle)
        }
    }

    val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }
    val curvePath = remember { Path() }
    val projectionPath = remember { Path() }
    val curveStroke = remember(density) {
        Stroke(width = with(density) { 2.5.dp.toPx() }, cap = StrokeCap.Round)
    }
    val projectionStroke = remember(density) {
        Stroke(width = with(density) { 1.dp.toPx() }, pathEffect = gridDash, cap = StrokeCap.Round)
    }
    val nodeRadiusPx = with(density) { 7.5.dp.toPx() }

    val activeMixState: State<Float> = rememberChartEnabledMixState(enabled, "volumeLevelerActiveMix")

    val latestInRaw by rememberUpdatedState(inTargetRaw)
    val latestOutRaw by rememberUpdatedState(outTargetRaw)
    val latestLocked by rememberUpdatedState(isLocked)
    val latestOnTargetsChanged by rememberUpdatedState(onTargetsChanged)
    val latestHaptics by rememberUpdatedState(haptics)

    // Shared db-axis insets: the 34dp left pad holds the Y labels while the node
    // still draws outside the plot clip (below); the same mappings drive drawing
    // and hit-testing.
    val plotLeftPx = with(density) { DaxChartTokens.PlotLeftWithYAxis.toPx() }
    val plotRightInsetPx = with(density) { DaxChartTokens.PlotRightPad.toPx() }
    val plotTopPx = with(density) { (DaxChartTokens.PlotTopWithHud + 14.dp).toPx() }
    val plotBottomInsetPx = with(density) { DaxChartTokens.PlotBottomWithXAxis.toPx() }
    val hitRadiusPx = with(density) { 28.dp.toPx() }

    fun xForDb(db: Float, width: Float): Float {
        val left = plotLeftPx
        val right = width - plotRightInsetPx
        val frac = ((db.coerceIn(-40f, 0f) + 40f) / 40f).coerceIn(0f, 1f)
        return left + frac * (right - left).coerceAtLeast(1f)
    }

    fun yForDb(db: Float, height: Float): Float {
        val top = plotTopPx
        val bottom = height - plotBottomInsetPx
        val frac = ((db.coerceIn(-40f, 0f) + 40f) / 40f).coerceIn(0f, 1f)
        return bottom - frac * (bottom - top).coerceAtLeast(1f)
    }

    val hudText = stringResource(
        R.string.dynamics_leveler_hud,
        formatLevelerDb(displayInRaw),
        formatLevelerDb(displayOutRaw)
    )
    val summaryText = stringResource(
        R.string.dynamics_leveler_hud,
        formatLevelerDb(inTargetRaw),
        formatLevelerDb(outTargetRaw)
    )

    DaxChartSurface(
        isLocked = isLocked,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier.semantics { contentDescription = summaryText }
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(188.dp)
                    .clip(RoundedCornerShape(DaxChartTokens.CornerRadius))
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (latestLocked) return@awaitEachGesture
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            val plotW = (w - plotLeftPx - plotRightInsetPx).coerceAtLeast(1f)
                            val plotH = (h - plotTopPx - plotBottomInsetPx).coerceAtLeast(1f)

                            val startInRaw = latestInRaw.coerceIn(LEVELER_MIN_RAW, 0)
                            val startOutRaw = latestOutRaw.coerceIn(LEVELER_MIN_RAW, 0)
                            val nodeAtDown = Offset(
                                xForDb(startInRaw / 16f, w),
                                yForDb(startOutRaw / 16f, h)
                            )
                            if (hypot(nodeAtDown.x - down.position.x, nodeAtDown.y - down.position.y) >
                                hitRadiusPx
                            ) {
                                return@awaitEachGesture
                            }

                            down.consume()
                            isGestureActive = true
                            liveInRaw = startInRaw
                            liveOutRaw = startOutRaw
                            latestHaptics.click()
                            val grabX = down.position.x
                            val grabY = down.position.y
                            var lastSentIn = startInRaw
                            var lastSentOut = startOutRaw
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    change.consume()
                                    // Anchored to the grab point (no jump): X moves the
                                    // input target, Y moves the output target, both
                                    // snapped to 1 dB (16 raw).
                                    val deltaInDb = ((change.position.x - grabX) / plotW) * 40f
                                    val deltaOutDb = -((change.position.y - grabY) / plotH) * 40f
                                    val newIn = (((startInRaw + deltaInDb * 16f) / 16f).roundToInt() * 16)
                                        .coerceIn(LEVELER_MIN_RAW, 0)
                                    val newOut = (((startOutRaw + deltaOutDb * 16f) / 16f).roundToInt() * 16)
                                        .coerceIn(LEVELER_MIN_RAW, 0)
                                    liveInRaw = newIn
                                    liveOutRaw = newOut
                                    if (newIn != lastSentIn || newOut != lastSentOut) {
                                        lastSentIn = newIn
                                        lastSentOut = newOut
                                        latestHaptics.tick()
                                        latestOnTargetsChanged(newIn, newOut)
                                    }
                                }
                            } finally {
                                liveInRaw = null
                                liveOutRaw = null
                                isGestureActive = false
                            }
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                val left = plotLeftPx
                val right = w - plotRightInsetPx
                val top = plotTopPx
                val bottom = h - plotBottomInsetPx
                val activeMix = activeMixState.value
                val accentPrimary = lerp(onSurfaceVariant, primary, activeMix)
                val contentAlpha = 0.45f + 0.55f * activeMix
                val nodeX = xForDb(displayInRaw / 16f, w)
                val nodeY = yForDb(displayOutRaw / 16f, h)

                clipRect(left = left, top = top, right = right, bottom = bottom) {
                    tickLayouts.forEach { (db, _) ->
                        val x = xForDb(db.toFloat(), w)
                        drawLine(
                            color = outlineVariant.copy(alpha = 0.22f * contentAlpha),
                            start = Offset(x, top),
                            end = Offset(x, bottom),
                            strokeWidth = 1f
                        )
                        val y = yForDb(db.toFloat(), h)
                        drawLine(
                            color = outlineVariant.copy(alpha = 0.22f * contentAlpha),
                            start = Offset(left, y),
                            end = Offset(right, y),
                            strokeWidth = 1f
                        )
                    }

                    // Calm dashed 1:1 reference diagonal.
                    drawLine(
                        color = onSurfaceVariant.copy(alpha = 0.45f * contentAlpha),
                        start = Offset(left, bottom),
                        end = Offset(right, top),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = gridDash
                    )

                    // Illustrative curve (not an exact DSP claim), per the agreed
                    // expression: amount 0 is the diagonal when targets match.
                    val slope = 1f - (amount.coerceIn(0, 10) / 10f) * 0.78f
                    curvePath.rewind()
                    val samples = 64
                    for (i in 0..samples) {
                        val xDb = -40f + 40f * i.toFloat() / samples.toFloat()
                        val yDb = (displayOutRaw / 16f + (xDb - displayInRaw / 16f) * slope)
                            .coerceIn(-40f, 0f)
                        val x = xForDb(xDb, w)
                        val y = yForDb(yDb, h)
                        if (i == 0) curvePath.moveTo(x, y) else curvePath.lineTo(x, y)
                    }
                    drawPath(
                        path = curvePath,
                        color = accentPrimary.copy(alpha = contentAlpha),
                        style = curveStroke
                    )

                    // Thin dashed projections from the node to both axes.
                    projectionPath.rewind()
                    projectionPath.moveTo(nodeX, nodeY)
                    projectionPath.lineTo(nodeX, bottom)
                    projectionPath.moveTo(nodeX, nodeY)
                    projectionPath.lineTo(left, nodeY)
                    drawPath(
                        path = projectionPath,
                        color = accentPrimary.copy(alpha = 0.55f * contentAlpha),
                        style = projectionStroke
                    )
                }

                // Node drawn outside the plot clip so its halo is never cut at the
                // endpoints; the insets above keep the halo inside the canvas.
                drawDaxChartNode(
                    center = Offset(nodeX, nodeY),
                    fillColor = accentPrimary,
                    surfaceBg = chartBackground,
                    contentColor = onPrimary,
                    radiusPx = nodeRadiusPx,
                    isSelected = isGestureActive,
                    isDragging = isGestureActive,
                    alpha = contentAlpha
                )

                // Axis labels are drawn last and are not dimmed with the graph. The
                // corner tick (-40) gets separate Y (-40 at bottom) and X (-40 at
                // left) labels so the corner never shows two glyphs in one slot.
                tickLayouts.forEach { (db, layout) ->
                    val x = xForDb(db.toFloat(), w)
                    val labelX = (x - layout.size.width / 2f).coerceIn(
                        4.dp.toPx(),
                        (w - layout.size.width - 4.dp.toPx()).coerceAtLeast(4.dp.toPx())
                    )
                    drawText(layout, topLeft = Offset(labelX, bottom + 5.dp.toPx()))

                    if (db != -40) {
                        val y = yForDb(db.toFloat(), h)
                        val labelY = (y - layout.size.height / 2f).coerceIn(
                            0f,
                            (h - layout.size.height).coerceAtLeast(0f)
                        )
                        drawText(layout, topLeft = Offset(6.dp.toPx(), labelY))
                    }
                }
                // Bottommost Y tick (-40): its label sits fully below the plot bottom.
                tickLayouts.firstOrNull { it.first == -40 }?.let { (_, layout) ->
                    val y = yForDb(-40f, h)
                    val labelY = (y + layout.size.height / 2f).coerceIn(
                        bottom,
                        (h - layout.size.height).coerceAtLeast(bottom)
                    )
                    drawText(layout, topLeft = Offset(6.dp.toPx(), labelY))
                }
            }

            DaxChartHud(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = DaxChartTokens.HudTopPadding, end = DaxChartTokens.HudEndPadding)
            ) {
                DaxChartHudDot(color = lerp(onSurfaceVariant, primary, activeMixState.value))
                DaxChartHudText(text = hudText)
            }
        }
    }
}
