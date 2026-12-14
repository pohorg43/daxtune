package com.daxtune.ui.charts

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import com.daxtune.ui.components.ExpressiveActionButtonGroup
import com.daxtune.ui.components.ExpressiveActionItem
import com.daxtune.ui.components.ExpressiveButtonStyle
import com.daxtune.ui.components.ExpressiveSlider
import com.daxtune.ui.components.rememberDaxHaptics
import com.daxtune.ui.components.rememberTapScaleState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.model.DaxScale
import com.daxtune.ui.theme.DaxTextStyles
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

data class CurvePoint(
    val frequencyHz: Int,
    val rawValue: Int
)

/**
 * Material 3 Expressive frequency-response editor:
 * - Uniform Bark/ERB band horizontal spacing across all 20 Dolby bands.
 * - Uses rememberUpdatedState + stable pointerInput(workingPoints.size) so dragging a point
 *   NEVER cancels/freezes when state updates!
 * - Smart hit-tested drag: ONLY grabs & blocks parent scroll when touching within 28dp of a node
 *   (and unlocked). Swiping empty space scrolls the page smoothly.
 * - Crisp circular Reset (counter-clockwise arrow) and Lock buttons in the header.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DspCurveCanvas(
    title: String = "",
    workingPoints: List<CurvePoint>,
    basePoints: List<CurvePoint>,
    minRaw: Int,
    maxRaw: Int,
    stepRaw: Int = 8,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    enabled: Boolean = true,
    onPointChanged: (index: Int, newRaw: Int) -> Unit,
    onResetAll: (() -> Unit)? = null,
    showHeader: Boolean = true,
    externalLocked: Boolean? = null,
    modifier: Modifier = Modifier,
    showBaseCurve: Boolean = true,
    companionPoints: List<CurvePoint> = emptyList(),
    fillCorridorToCompanion: Boolean = false,
    onSelectedBandChanged: ((Int) -> Unit)? = null,
    dbFs: Boolean = false
) {
    if (workingPoints.isEmpty()) return

    val haptics = rememberDaxHaptics()
    val textMeasurer = rememberTextMeasurer()
    // Animated enabled mix kept as a State so Canvas reads it in draw only.
    val activeMixState: State<Float> = rememberChartEnabledMixState(enabled, "dspCurveEnabledMix")
    var selectedIndex by remember(workingPoints.size) { mutableIntStateOf(0) }
    var internalLocked by remember { mutableStateOf(false) }
    val isLocked = externalLocked ?: internalLocked
    var isDraggingNode by remember { mutableStateOf(false) }
    val safeIndex = selectedIndex.coerceIn(0, workingPoints.lastIndex)
    val latestBandChanged by rememberUpdatedState(onSelectedBandChanged)
    LaunchedEffect(safeIndex) { latestBandChanged?.invoke(safeIndex) }
    val selectedPoint = workingPoints[safeIndex]
    val baseSelectedPoint = basePoints.getOrNull(safeIndex)

    // Spring-animated node glow & size while actively dragging a point.
    // State kept un-dereferenced: read inside Canvas draw so slider/chips
    // do not recompose every animation frame.
    val activeNodeScaleState: State<Float> = animateFloatAsState(
        targetValue = if (isDraggingNode) 1.38f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "curveNodeSpring"
    )
    // Spring-gliding highlight pill when switching between frequency bands
    val animatedSelIndexState: State<Float> = animateFloatAsState(
        targetValue = safeIndex.toFloat(),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "curveBandPillSpring"
    )
    // Spring-animated band heights so tapping -0.5/+0.5 dB, sliding, or Reset makes the curve dance smoothly.
    // States (not .value) so only the Canvas draw phase repaints per frame.
    val animatedRawValueStates: List<State<Float>> = workingPoints.mapIndexed { idx, pt ->
        animateFloatAsState(
            targetValue = pt.rawValue.toFloat(),
            animationSpec = spring(
                dampingRatio = if (isDraggingNode && idx == safeIndex) 0.78f else 0.66f,
                stiffness = if (isDraggingNode && idx == safeIndex) 750f else 500f
            ),
            label = "curveBandY_$idx"
        )
    }

    // Keep latest lambdas/state without restarting pointerInput mid-drag!
    val latestPoints by rememberUpdatedState(workingPoints)
    val latestMinRaw by rememberUpdatedState(minRaw)
    val latestMaxRaw by rememberUpdatedState(maxRaw)
    val latestStepRaw by rememberUpdatedState(stepRaw)
    val latestLocked by rememberUpdatedState(isLocked)
    val latestOnChanged by rememberUpdatedState(onPointChanged)
    val latestHaptics by rememberUpdatedState(haptics)

    val density = LocalDensity.current
    val hitRadiusPx = with(density) { 28.dp.toPx() }
    val dragSlopPx = with(density) { 8.dp.toPx() }
    val topPadPx = with(density) { 18.dp.toPx() }
    val leftPadPx = with(density) { DaxChartTokens.PlotLeftWithYAxis.toPx() }
    val rightPadPx = with(density) { 14.dp.toPx() }
    val bandInsetPx = with(density) { 10.dp.toPx() }
    val bottomPadPx = with(density) { DaxChartTokens.PlotBottomWithXAxis.toPx() }
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    // Non-canvas UI (chips) uses the static enabled color; animated visuals
    // inside Canvas read activeMixState.value in draw to avoid recomposing them.
    val staticEnabledAccent = if (enabled) accentColor else onSurfaceVariant
    val axisLabelStyle = rememberChartAxisLabelStyle()
    // Keep a zero tick for asymmetric bipolar ranges such as IEQ's -12..+16 dB.
    val axisLevels = remember(minRaw, maxRaw) {
        when {
            minRaw < 0 && maxRaw > 0 -> listOf(
                maxRaw.toFloat(), maxRaw / 2f, 0f, minRaw / 2f, minRaw.toFloat()
            )
            maxRaw == 0 -> listOf(
                0f, minRaw / 4f, minRaw / 2f, minRaw * 3f / 4f, minRaw.toFloat()
            )
            else -> listOf(0, 1, 2, 3, 4).map { step ->
                maxRaw - ((maxRaw - minRaw) * step / 4f)
            }
        }
    }
    fun formatFreq(hz: Int): String = if (hz >= 1000) {
        val khz = hz / 1000f
        if (khz == khz.toInt().toFloat()) "${khz.toInt()}k" else "${"%.1f".format(java.util.Locale.US, khz)}k"
    } else {
        "$hz"
    }

    val frequencies = workingPoints.map { it.frequencyHz }
    val freqLabelLayouts = remember(textMeasurer, axisLabelStyle, frequencies) {
        if (frequencies.size >= 5) {
            listOf(
                0,
                frequencies.lastIndex / 4,
                frequencies.lastIndex / 2,
                (frequencies.lastIndex * 3) / 4,
                frequencies.lastIndex
            ).map { idx ->
                idx to textMeasurer.measure(text = formatFreq(frequencies[idx]), style = axisLabelStyle)
            }
        } else {
            frequencies.indices.map { idx ->
                idx to textMeasurer.measure(text = formatFreq(frequencies[idx]), style = axisLabelStyle)
            }
        }
    }
    val axisLabelLayouts = remember(textMeasurer, axisLabelStyle, axisLevels) {
        axisLevels.map { raw ->
            val db = raw / 16f
            val label = when {
                abs(db) < 0.01f -> "0"
                db > 0f -> "+${db.roundToInt()}"
                else -> "${db.roundToInt()}"
            }
            raw to textMeasurer.measure(text = label, style = axisLabelStyle)
        }
    }

    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
    val zeroLineColor = onSurfaceVariant.copy(alpha = 0.45f)
    val chartBgColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val surfaceBg = chartBgColor

    fun bandIndexToX(idx: Float, count: Int, width: Float): Float {
        val bandLeft = leftPadPx + bandInsetPx
        val bandRight = width - rightPadPx - bandInsetPx
        if (count <= 1) return (bandLeft + bandRight) / 2f
        val bandW = (bandRight - bandLeft).coerceAtLeast(1f)
        // Keep spring overshoot inside the same inset range as the band nodes.
        val fraction = (idx / (count - 1).toFloat()).coerceIn(0f, 1f)
        return bandLeft + fraction * bandW
    }

    fun indexToX(idx: Int, count: Int, width: Float): Float =
        bandIndexToX(idx.toFloat(), count, width)

    fun rawToYFloat(raw: Float, minR: Int, maxR: Int, height: Float): Float {
        val plotTop = topPadPx
        val plotBottom = height - bottomPadPx
        val span = (maxR - minR).coerceAtLeast(16)
        val norm = ((raw - minR) / span.toFloat()).coerceIn(0f, 1f)
        val plotH = (plotBottom - plotTop).coerceAtLeast(1f)
        return plotBottom - norm * plotH
    }

    fun rawToY(raw: Int, minR: Int, maxR: Int, height: Float): Float =
        rawToYFloat(raw.toFloat(), minR, maxR, height)

    fun yToRaw(y: Float, minR: Int, maxR: Int, stepR: Int, height: Float): Int {
        val plotTop = topPadPx
        val plotBottom = height - bottomPadPx
        val span = (maxR - minR).coerceAtLeast(16)
        val plotH = (plotBottom - plotTop).coerceAtLeast(1f)
        val norm = (1f - ((y - plotTop) / plotH)).coerceIn(0f, 1f)
        val raw = (minR + norm * span).roundToInt()
        val snapped = (raw.toFloat() / stepR).roundToInt() * stepR
        return snapped.coerceIn(minR, maxR)
    }

    val hasAnyChanges = remember(workingPoints, basePoints) {
        workingPoints.indices.any { i -> basePoints.getOrNull(i)?.rawValue != workingPoints[i].rawValue }
    }

    val basePath = remember { Path() }
    val companionPath = remember { Path() }
    val linePath = remember { Path() }
    val fillPath = remember { Path() }
    val baseDash = remember(density) {
        with(density) {
            PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()), 0f)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (showHeader) {
            EqualizerCardHeader(
                title = title,
                canReset = hasAnyChanges && !isLocked,
                onReset = onResetAll,
                isLocked = isLocked,
                onLockToggle = { internalLocked = it },
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }

        DaxChartSurface(
            isLocked = isLocked,
            modifier = Modifier.fillMaxWidth()
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(215.dp)
                    .clip(RoundedCornerShape(DaxChartTokens.CornerRadius))
                    // Stable key (point count ONLY!) so dragging NEVER cancels the gesture coroutine!
                    .pointerInput(workingPoints.size) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            val pts = latestPoints
                            val minR = latestMinRaw
                            val maxR = latestMaxRaw

                            var nearestIdx = 0
                            var nearestDist = Float.MAX_VALUE
                            pts.forEachIndexed { idx, pt ->
                                val dx = indexToX(idx, pts.size, w) - down.position.x
                                val dy = rawToY(pt.rawValue, minR, maxR, h) - down.position.y
                                val dist = hypot(dx, dy)
                                if (dist < nearestDist) {
                                    nearestDist = dist
                                    nearestIdx = idx
                                }
                            }

                            val grabbedNode = !latestLocked && nearestDist <= hitRadiusPx
                            if (grabbedNode) {
                                selectedIndex = nearestIdx
                                isDraggingNode = true
                                latestHaptics.click()
                                down.consume()
                                var lastSentRaw = pts[nearestIdx].rawValue
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                        change.consume()
                                        val newRaw = yToRaw(
                                            change.position.y,
                                            latestMinRaw,
                                            latestMaxRaw,
                                            latestStepRaw,
                                            h
                                        )
                                        if (newRaw != lastSentRaw) {
                                            lastSentRaw = newRaw
                                            latestHaptics.tick()
                                            latestOnChanged(nearestIdx, newRaw)
                                        }
                                    }
                                } finally {
                                    isDraggingNode = false
                                }
                            } else {
                                // Empty area or locked: allow vertical page scrolling cleanly,
                                // select column only on quick tap.
                                var moved = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        if (!moved && !change.isConsumed) {
                                            var bestCol = 0
                                            var bestDx = Float.MAX_VALUE
                                            pts.indices.forEach { idx ->
                                                val d = abs(indexToX(idx, pts.size, w) - down.position.x)
                                                if (d < bestDx) {
                                                    bestDx = d
                                                    bestCol = idx
                                                }
                                            }
                                            selectedIndex = bestCol
                                        }
                                        break
                                    }
                                    val distMoved = hypot(
                                        change.position.x - down.position.x,
                                        change.position.y - down.position.y
                                    )
                                    if (distMoved > dragSlopPx) {
                                        moved = true
                                        break
                                    }
                                }
                            }
                        }
                    }
                    .drawWithCache {
                        val plotBottomPx = (size.height - bottomPadPx).coerceAtLeast(topPadPx + 1f)
                        val activeFillBrush = Brush.verticalGradient(
                            colors = listOf(accentColor.copy(alpha = 0.28f), accentColor.copy(alpha = 0.03f)),
                            startY = topPadPx,
                            endY = plotBottomPx
                        )
                        val disabledFillBrush = Brush.verticalGradient(
                            colors = listOf(onSurfaceVariant.copy(alpha = 0.28f), onSurfaceVariant.copy(alpha = 0.03f)),
                            startY = topPadPx,
                            endY = plotBottomPx
                        )
                        onDrawBehind {
                val w = size.width
                val h = size.height
                val count = workingPoints.size
                val plotLeft = leftPadPx
                val plotRight = w - rightPadPx
                val plotTop = topPadPx
                val plotBottom = h - bottomPadPx
                val bandLeft = plotLeft + bandInsetPx
                val bandRight = plotRight - bandInsetPx
                val bandW = (bandRight - bandLeft).coerceAtLeast(1f)
                val plotH = (plotBottom - plotTop).coerceAtLeast(1f)

                // Read animated states in draw only (no composition reads).
                val activeMix = activeMixState.value
                val contentAlpha = 0.45f + (1f - 0.45f) * activeMix
                val effectiveAccent = lerpColor(onSurfaceVariant, accentColor, activeMix)
                val animatedSelIndex = animatedSelIndexState.value
                val activeNodeScale = activeNodeScaleState.value
                val baseLineColor = onSurfaceVariant.copy(alpha = 0.45f * contentAlpha)

                clipRect(left = plotLeft, top = plotTop, right = plotRight, bottom = plotBottom) {
                    // Horizontal dB grid lines.
                    axisLevels.forEach { raw ->
                        val y = rawToYFloat(raw, minRaw, maxRaw, h)
                        drawLine(
                            color = if (raw == 0f) zeroLineColor else gridColor,
                            start = Offset(plotLeft, y),
                            end = Offset(plotRight, y),
                            strokeWidth = if (raw == 0f) 1.dp.toPx() else 0.5.dp.toPx()
                        )
                    }

                    // Vertical grid at the same five label indices.
                    freqLabelLayouts.forEach { (idx, _) ->
                        val x = indexToX(idx, count, w)
                        drawLine(gridColor, Offset(x, plotTop), Offset(x, plotBottom), strokeWidth = 0.5.dp.toPx())
                    }

                    // Vertical pill highlight behind selected band (glides smoothly with spring physics!)
                    val selX = bandIndexToX(animatedSelIndex, count, w)
                    val pillWidth = (bandW / count.coerceAtLeast(1)).coerceIn(12.dp.toPx(), 18.dp.toPx())
                    drawRoundRect(
                        color = effectiveAccent.copy(alpha = 0.15f * contentAlpha),
                        topLeft = Offset(selX - pillWidth / 2f, plotTop + 2.dp.toPx()),
                        size = Size(pillWidth, plotH - 4.dp.toPx()),
                        cornerRadius = CornerRadius(pillWidth / 2f, pillWidth / 2f)
                    )

                    // Base (Stock / Mod) dashed reference curve
                    if (showBaseCurve && basePoints.size >= 2) {
                        basePath.rewind()
                        basePoints.forEachIndexed { idx, pt ->
                            val x = indexToX(idx, basePoints.size, w)
                            val y = rawToY(pt.rawValue, minRaw, maxRaw, h)
                            if (idx == 0) basePath.moveTo(x, y) else {
                                val px = indexToX(idx - 1, basePoints.size, w)
                                val py = rawToY(basePoints[idx - 1].rawValue, minRaw, maxRaw, h)
                                val midX = (px + x) / 2f
                                basePath.cubicTo(midX, py, midX, y, x, y)
                            }
                        }
                        drawPath(
                            path = basePath,
                            color = baseLineColor,
                            style = Stroke(
                                width = 1.dp.toPx(),
                                pathEffect = baseDash
                            )
                        )
                    }

                    // Active smooth curve + soft vertical gradient fill (driven by spring-animated Y!)
                    if (count >= 2) {
                        linePath.rewind()
                        workingPoints.indices.forEach { idx ->
                            val x = indexToX(idx, count, w)
                            val y = rawToYFloat(animatedRawValueStates[idx].value, minRaw, maxRaw, h)
                            if (idx == 0) {
                                linePath.moveTo(x, y)
                            } else {
                                val px = indexToX(idx - 1, count, w)
                                val py = rawToYFloat(animatedRawValueStates[idx - 1].value, minRaw, maxRaw, h)
                                val midX = (px + x) / 2f
                                linePath.cubicTo(midX, py, midX, y, x, y)
                            }
                        }
                        fillPath.rewind()
                        fillPath.addPath(linePath)
                        val hasCorridor = fillCorridorToCompanion && companionPoints.size == count
                        if (hasCorridor) {
                            // Return along the companion using the same cubic segments in reverse.
                            var prevX = indexToX(count - 1, count, w)
                            var prevY = rawToY(companionPoints.last().rawValue, minRaw, maxRaw, h)
                            fillPath.lineTo(prevX, prevY)
                            companionPath.rewind()
                            companionPath.moveTo(prevX, prevY)
                            for (idx in count - 2 downTo 0) {
                                val x = indexToX(idx, count, w)
                                val y = rawToY(companionPoints[idx].rawValue, minRaw, maxRaw, h)
                                val midX = (prevX + x) / 2f
                                fillPath.cubicTo(midX, prevY, midX, y, x, y)
                                companionPath.cubicTo(midX, prevY, midX, y, x, y)
                                prevX = x
                                prevY = y
                            }
                        } else {
                            val zeroY = rawToY(0.coerceIn(minRaw, maxRaw), minRaw, maxRaw, h)
                            fillPath.lineTo(indexToX(count - 1, count, w), zeroY)
                            fillPath.lineTo(indexToX(0, count, w), zeroY)
                        }
                        fillPath.close()
                        drawPath(
                            path = fillPath,
                            brush = disabledFillBrush,
                            alpha = contentAlpha * (1f - activeMix)
                        )
                        drawPath(
                            path = fillPath,
                            brush = activeFillBrush,
                            alpha = contentAlpha * activeMix
                        )
                        if (hasCorridor) {
                            drawPath(
                                path = companionPath,
                                color = effectiveAccent.copy(alpha = 0.45f * contentAlpha),
                                style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                        drawPath(
                            path = linePath,
                            color = effectiveAccent.copy(alpha = contentAlpha),
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }

                // Band nodes: non-selected points are solid 3dp dots with an
                // opaque surfaceBg mask; selected/drag nodes use the shared
                // helper (radius scaled by activeNodeScale for drag growth).
                workingPoints.indices.forEach { idx ->
                    val x = indexToX(idx, count, w)
                    val y = rawToYFloat(animatedRawValueStates[idx].value, minRaw, maxRaw, h)
                    val isSelected = idx == safeIndex
                    when {
                        isSelected -> drawDaxChartNode(
                            center = Offset(x, y),
                            fillColor = effectiveAccent,
                            surfaceBg = surfaceBg,
                            contentColor = onPrimary,
                            radiusPx = 7.dp.toPx() * activeNodeScale,
                            isSelected = true,
                            isDragging = isDraggingNode,
                            alpha = contentAlpha
                        )
                        else -> {
                            drawCircle(
                                color = surfaceBg,
                                radius = 3.dp.toPx() + 1.dp.toPx(),
                                center = Offset(x, y)
                            )
                            drawCircle(
                                color = effectiveAccent.copy(alpha = contentAlpha),
                                radius = 3.dp.toPx(),
                                center = Offset(x, y)
                            )
                        }
                    }
                }

                // Left db axis labels (not dimmed with the curve content).
                axisLabelLayouts.forEach { (raw, layout) ->
                    val y = rawToYFloat(raw, minRaw, maxRaw, h)
                    val labelY = (y - layout.size.height / 2f).coerceIn(
                        0f, (h - layout.size.height).coerceAtLeast(0f)
                    )
                    drawText(layout, topLeft = Offset(8.dp.toPx(), labelY))
                }

                // Frequency labels inside Canvas at exact indexToX positions.
                freqLabelLayouts.forEach { (idx, layout) ->
                    val x = indexToX(idx, count, w)
                    val labelX = (x - layout.size.width / 2f).coerceIn(
                        0f, (w - layout.size.width).coerceAtLeast(0f)
                    )
                    drawText(
                        layout,
                        topLeft = Offset(labelX, h - bottomPadPx + 3.dp.toPx())
                    )
                }
                        }
                    },
                onDraw = {}
            )
        }

        // Selected band readout
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.chart_selected_band),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            fun formatLevel(raw: Int) = DaxScale.formatDb(raw) + if (dbFs) "FS" else ""
            val baseStr = baseSelectedPoint?.let { "  (${formatLevel(it.rawValue)})" }.orEmpty()
            Text(
                text = "${formatFreq(selectedPoint.frequencyHz)} Hz · ${formatLevel(selectedPoint.rawValue)}$baseStr",
                style = DaxTextStyles.monoLabelLargeSemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }

        ExpressiveSlider(
            value = selectedPoint.rawValue.coerceIn(minRaw, maxRaw).toFloat(),
            onValueChange = { raw ->
                if (!isLocked) {
                    val snapped = (raw / stepRaw).roundToInt() * stepRaw
                    onPointChanged(safeIndex, snapped.coerceIn(minRaw, maxRaw))
                }
            },
            enabled = !isLocked,
            valueRange = minRaw.toFloat()..maxRaw.toFloat(),
            steps = ((maxRaw - minRaw) / stepRaw - 1).coerceAtLeast(0),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ExpressiveActionButtonGroup(
                items = listOf(
                    ExpressiveActionItem(
                        label = DaxScale.formatDb(-stepRaw),
                        style = ExpressiveButtonStyle.OUTLINED,
                        enabled = !isLocked,
                        onClick = {
                            onPointChanged(safeIndex, (selectedPoint.rawValue - stepRaw).coerceIn(minRaw, maxRaw))
                        }
                    ),
                    ExpressiveActionItem(
                        label = DaxScale.formatDb(stepRaw),
                        style = ExpressiveButtonStyle.OUTLINED,
                        enabled = !isLocked,
                        onClick = {
                            onPointChanged(safeIndex, (selectedPoint.rawValue + stepRaw).coerceIn(minRaw, maxRaw))
                        }
                    )
                ),
                height = 38.dp,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.weight(1f)
            )
            if (baseSelectedPoint != null && baseSelectedPoint.rawValue != selectedPoint.rawValue) {
                Spacer(Modifier.width(6.dp))
                TextButton(
                    onClick = {
                        haptics.reset()
                        onPointChanged(safeIndex, baseSelectedPoint.rawValue)
                    },
                    enabled = !isLocked,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(stringResource(R.string.ov_reset_short), style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            workingPoints.forEachIndexed { idx, pt ->
                val isMod = basePoints.getOrNull(idx)?.rawValue != pt.rawValue
                FilterChip(
                    selected = idx == safeIndex,
                    onClick = {
                        haptics.tick()
                        selectedIndex = idx
                    },
                    shape = RoundedCornerShape(50),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = staticEnabledAccent.copy(alpha = 0.25f)
                    ),
                    label = {
                        Text(
                            text = "${formatFreq(pt.frequencyHz)}${if (isMod) "•" else ""}",
                            style = DaxTextStyles.monoLabelSmall
                        )
                    }
                )
            }
        }
    }
}

/**
 * Unified expressive header shared by GEQ, PEQ, IEQ, Audio Optimizer, and Regulator cards:
 * clean title on the left, circular Reset + Lock buttons and optional master Switch on the right.
 */
@Composable
fun EqualizerCardHeader(
    title: String,
    canReset: Boolean,
    onReset: (() -> Unit)?,
    isLocked: Boolean,
    onLockToggle: (Boolean) -> Unit,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val haptics = rememberDaxHaptics()
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onReset != null) DaxResetIconButton(canReset, onReset)
            DaxLockIconButton(isLocked, onLockToggle)
            if (checked != null && onCheckedChange != null) {
                Switch(
                    checked = checked,
                    onCheckedChange = { next ->
                        haptics.toggle(next)
                        onCheckedChange(next)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DaxResetIconButton(canReset: Boolean, onReset: () -> Unit) {
    val haptics = rememberDaxHaptics()
    var spinStep by remember { mutableIntStateOf(0) }
    val rotationState = animateFloatAsState(
        targetValue = spinStep * -360f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "resetRotation"
    )
    CircularChartIconButton(
        active = false,
        enabled = canReset,
        description = stringResource(R.string.ov_reset_short),
        onClick = {
            spinStep++
            haptics.reset()
            onReset()
        }
    ) { iconColor ->
        val arrowPath = remember { Path() }
        Canvas(modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = rotationState.value }) {
            val color = iconColor.value
            val s = size.minDimension
            val sw = s * 0.115f
            val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawArc(
                color = color,
                startAngle = -140f,
                sweepAngle = 290f,
                useCenter = false,
                topLeft = Offset(s * 0.16f, s * 0.16f),
                size = Size(s * 0.68f, s * 0.68f),
                style = stroke
            )
            val tip = Offset(s * 0.22f, s * 0.28f)
            arrowPath.apply {
                reset()
                // Keep the rounded tip within the 16 dp canvas throughout the rotation.
                moveTo(tip.x + s * 0.02f, tip.y - s * 0.13f)
                lineTo(tip.x - s * 0.04f, tip.y + s * 0.04f)
                lineTo(tip.x + s * 0.19f, tip.y + s * 0.03f)
            }
            drawPath(arrowPath, color = color, style = stroke)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DaxLockIconButton(isLocked: Boolean, onLockToggle: (Boolean) -> Unit) {
    val haptics = rememberDaxHaptics()
    val lockMix = animateFloatAsState(
        targetValue = if (isLocked) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "lockShackle"
    )
    CircularChartIconButton(
        active = isLocked,
        enabled = true,
        description = stringResource(if (isLocked) R.string.tuner_unlock else R.string.tuner_lock),
        onClick = {
            val next = !isLocked
            haptics.toggle(next)
            onLockToggle(next)
        }
    ) { iconColor ->
        Canvas(modifier = Modifier.size(16.dp)) {
            val p = lockMix.value.coerceIn(0f, 1f)
            val color = iconColor.value
            val w = size.width
            val h = size.height
            val sw = w * 0.115f
            val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawRoundRect(
                color = color,
                topLeft = Offset(w * 0.20f, h * 0.47f),
                size = Size(w * 0.60f, h * 0.40f),
                cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                style = stroke
            )
            // Keep the left leg seated as the free end swings down to the body.
            val shackleTop = h * (0.11f + 0.07f * p)
            val shackleHeight = h * (0.40f + 0.18f * p)
            drawLine(
                color = color,
                start = Offset(w * 0.30f, h * 0.47f),
                end = Offset(w * 0.30f, shackleTop + shackleHeight * 0.5f),
                strokeWidth = sw,
                cap = StrokeCap.Round
            )
            drawArc(
                color = color,
                startAngle = 180f,
                sweepAngle = 140f + 40f * p,
                useCenter = false,
                topLeft = Offset(w * 0.30f, shackleTop),
                size = Size(w * 0.40f, shackleHeight),
                style = stroke
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CircularChartIconButton(
    active: Boolean,
    enabled: Boolean,
    description: String,
    onClick: () -> Unit,
    icon: @Composable (State<Color>) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressScaleState = rememberTapScaleState(interactionSource, pressedScale = 0.88f)
    val colors = MaterialTheme.colorScheme
    val fadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val activeAlpha = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = fadeSpec,
        label = "chartButtonActive"
    )
    val outlineAlpha = animateFloatAsState(
        targetValue = when {
            active -> 0f
            enabled -> 1f
            else -> 0.35f
        },
        animationSpec = fadeSpec,
        label = "chartButtonOutline"
    )
    val iconColor = animateColorAsState(
        targetValue = when {
            !enabled -> colors.onSurface.copy(alpha = 0.35f)
            active -> colors.onPrimaryContainer
            else -> colors.onSurface
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "chartButtonIcon"
    )
    Box(
        modifier = Modifier
            .size(32.dp)
            .graphicsLayer {
                val s = pressScaleState.value.coerceAtMost(1f)
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .semantics { contentDescription = description }
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        // Fade the two fixed-size backgrounds on their layers without recomposing the button.
        Box(
            Modifier.matchParentSize()
                .graphicsLayer { alpha = outlineAlpha.value }
                .border(1.dp, colors.outlineVariant, CircleShape)
        )
        Box(
            Modifier.matchParentSize()
                .graphicsLayer { alpha = activeAlpha.value }
                .background(colors.primaryContainer, CircleShape)
                .border(1.dp, colors.primary, CircleShape)
        )
        icon(iconColor)
    }
}
