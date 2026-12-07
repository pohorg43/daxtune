package com.daxtune.ui.charts

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.daxtune.ui.components.ExpressiveActionButtonGroup
import com.daxtune.ui.components.ExpressiveActionItem
import com.daxtune.ui.components.ExpressiveButtonStyle
import com.daxtune.ui.components.ExpressiveSlider
import com.daxtune.ui.components.rememberDaxHaptics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.model.DaxScale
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
    title: String,
    workingPoints: List<CurvePoint>,
    basePoints: List<CurvePoint>,
    minRaw: Int,
    maxRaw: Int,
    stepRaw: Int = 8,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onPointChanged: (index: Int, newRaw: Int) -> Unit,
    onResetAll: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (workingPoints.isEmpty()) return

    val haptics = rememberDaxHaptics()
    var selectedIndex by remember(workingPoints.size) { mutableIntStateOf(0) }
    var isLocked by remember { mutableStateOf(false) }
    var isDraggingNode by remember { mutableStateOf(false) }
    val safeIndex = selectedIndex.coerceIn(0, workingPoints.lastIndex)
    val selectedPoint = workingPoints[safeIndex]
    val baseSelectedPoint = basePoints.getOrNull(safeIndex)

    // Spring-animated node glow & size while actively dragging a point
    val activeNodeScale by animateFloatAsState(
        targetValue = if (isDraggingNode) 1.38f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "curveNodeSpring"
    )
    // Spring-gliding highlight pill when switching between frequency bands
    val animatedSelIndex by animateFloatAsState(
        targetValue = safeIndex.toFloat(),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "curveBandPillSpring"
    )
    // Spring-animated band heights so tapping -0.5/+0.5 dB, sliding, or Reset makes the curve dance smoothly
    val animatedRawValues = workingPoints.mapIndexed { idx, pt ->
        animateFloatAsState(
            targetValue = pt.rawValue.toFloat(),
            animationSpec = spring(
                dampingRatio = if (isDraggingNode && idx == safeIndex) 0.78f else 0.66f,
                stiffness = if (isDraggingNode && idx == safeIndex) 750f else 500f
            ),
            label = "curveBandY_$idx"
        ).value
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

    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
    val zeroLineColor = accentColor.copy(alpha = 0.65f)
    val baseLineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    val chartBgColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val borderColor = accentColor.copy(alpha = if (isLocked) 0.25f else 0.58f)
    val surfaceColor = MaterialTheme.colorScheme.surface

    fun indexToX(idx: Int, count: Int, width: Float): Float {
        val pad = 22f
        if (count <= 1) return width / 2f
        return pad + (idx.toFloat() / (count - 1).toFloat()) * (width - pad * 2f)
    }

    fun rawToYFloat(raw: Float, minR: Int, maxR: Int, height: Float): Float {
        val pad = 22f
        val span = (maxR - minR).coerceAtLeast(16)
        val norm = ((raw - minR) / span.toFloat()).coerceIn(0f, 1f)
        return height - pad - norm * (height - pad * 2f)
    }

    fun rawToY(raw: Int, minR: Int, maxR: Int, height: Float): Float =
        rawToYFloat(raw.toFloat(), minR, maxR, height)

    fun yToRaw(y: Float, minR: Int, maxR: Int, stepR: Int, height: Float): Int {
        val pad = 22f
        val span = (maxR - minR).coerceAtLeast(16)
        val norm = (1f - ((y - pad) / (height - pad * 2f))).coerceIn(0f, 1f)
        val raw = (minR + norm * span).roundToInt()
        val snapped = (raw.toFloat() / stepR).roundToInt() * stepR
        return snapped.coerceIn(minR, maxR)
    }

    fun formatFreq(hz: Int): String = if (hz >= 1000) {
        val khz = hz / 1000f
        if (khz == khz.toInt().toFloat()) "${khz.toInt()}k" else "${"%.1f".format(java.util.Locale.US, khz)}k"
    } else {
        "$hz"
    }

    val hasAnyChanges = remember(workingPoints, basePoints) {
        workingPoints.indices.any { i -> basePoints.getOrNull(i)?.rawValue != workingPoints[i].rawValue }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // Expressive Header Row: Title + crisp circular Reset & Lock icon buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onResetAll != null) {
                    CircularChartIconButton(
                        active = false,
                        enabled = hasAnyChanges,
                        onClick = {
                            haptics.reset()
                            onResetAll()
                        }
                    ) { iconColor ->
                        // Clean Material-style counter-clockwise reset arrow (↺)
                        Canvas(modifier = Modifier.size(18.dp)) {
                            val s = size.minDimension
                            val sw = s * 0.115f
                            val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            // Open circular arc from 220° sweeping +290° clockwise back to top-left
                            drawArc(
                                color = iconColor,
                                startAngle = -140f,
                                sweepAngle = 290f,
                                useCenter = false,
                                topLeft = Offset(s * 0.16f, s * 0.16f),
                                size = Size(s * 0.68f, s * 0.68f),
                                style = stroke
                            )
                            // Clean chevron arrowhead at top-left start of arc
                            val tip = Offset(s * 0.22f, s * 0.28f)
                            val arrowPath = Path().apply {
                                moveTo(tip.x + s * 0.02f, tip.y - s * 0.17f)
                                lineTo(tip.x - s * 0.04f, tip.y + s * 0.04f)
                                lineTo(tip.x + s * 0.19f, tip.y + s * 0.03f)
                            }
                            drawPath(arrowPath, color = iconColor, style = stroke)
                        }
                    }
                }
                CircularChartIconButton(
                    active = isLocked,
                    enabled = true,
                    onClick = {
                        val next = !isLocked
                        haptics.toggle(next)
                        isLocked = next
                    }
                ) { iconColor ->
                    Canvas(modifier = Modifier.size(18.dp)) {
                        val w = size.width
                        val h = size.height
                        val sw = w * 0.115f
                        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        drawRoundRect(
                            color = iconColor,
                            topLeft = Offset(w * 0.20f, h * 0.47f),
                            size = Size(w * 0.60f, h * 0.40f),
                            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                            style = stroke
                        )
                        val shackleLift = if (isLocked) 0f else -h * 0.07f
                        drawArc(
                            color = iconColor,
                            startAngle = 180f,
                            sweepAngle = if (isLocked) 180f else 140f,
                            useCenter = false,
                            topLeft = Offset(w * 0.30f, h * 0.18f + shackleLift),
                            size = Size(w * 0.40f, h * 0.40f),
                            style = stroke
                        )
                    }
                }
            }
        }

        // Framed Rounded Chart Surface
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = chartBgColor,
            border = BorderStroke(1.5.dp, borderColor)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(215.dp)
                    .clip(RoundedCornerShape(24.dp))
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
            ) {
                val w = size.width
                val h = size.height
                val count = workingPoints.size

                for (c in 1 until 6) {
                    val x = w * c / 6f
                    drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                }

                var tick = (minRaw / 96) * 96
                while (tick <= maxRaw) {
                    if (tick in minRaw..maxRaw) {
                        val y = rawToY(tick, minRaw, maxRaw, h)
                        val isZero = tick == 0
                        drawLine(
                            color = if (isZero) zeroLineColor else gridColor,
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = if (isZero) 2.5f else 1f
                        )
                    }
                    tick += 96
                }

                // Vertical pill highlight behind selected band (glides smoothly with spring physics!)
                val selX = if (count <= 1) w / 2f else 22f + (animatedSelIndex / (count - 1).toFloat()) * (w - 44f)
                val pillWidth = ((w - 44f) / count.coerceAtLeast(1)).coerceIn(26f, 44f)
                drawRoundRect(
                    color = accentColor.copy(alpha = 0.15f),
                    topLeft = Offset(selX - pillWidth / 2f, 6f),
                    size = Size(pillWidth, h - 12f),
                    cornerRadius = CornerRadius(pillWidth / 2f, pillWidth / 2f)
                )

                // Base (Stock / Mod) dashed reference curve
                if (basePoints.size >= 2) {
                    val basePath = Path()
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
                            width = 2.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        )
                    )
                }

                // Active smooth curve + soft vertical gradient fill (driven by spring-animated Y!)
                if (count >= 2) {
                    val linePath = Path()
                    val fillPath = Path()
                    val zeroY = rawToY(0.coerceIn(minRaw, maxRaw), minRaw, maxRaw, h)
                    workingPoints.indices.forEach { idx ->
                        val x = indexToX(idx, count, w)
                        val y = rawToYFloat(animatedRawValues[idx], minRaw, maxRaw, h)
                        if (idx == 0) {
                            linePath.moveTo(x, y)
                            fillPath.moveTo(x, zeroY)
                            fillPath.lineTo(x, y)
                        } else {
                            val px = indexToX(idx - 1, count, w)
                            val py = rawToYFloat(animatedRawValues[idx - 1], minRaw, maxRaw, h)
                            val midX = (px + x) / 2f
                            linePath.cubicTo(midX, py, midX, y, x, y)
                            fillPath.cubicTo(midX, py, midX, y, x, y)
                        }
                        if (idx == workingPoints.lastIndex) {
                            fillPath.lineTo(x, zeroY)
                            fillPath.close()
                        }
                    }
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(accentColor.copy(alpha = 0.28f), accentColor.copy(alpha = 0.03f))
                        )
                    )
                    drawPath(
                        path = linePath,
                        color = accentColor,
                        style = Stroke(width = 5f, cap = StrokeCap.Round)
                    )
                }

                // Band nodes
                workingPoints.forEachIndexed { idx, pt ->
                    val x = indexToX(idx, count, w)
                    val y = rawToYFloat(animatedRawValues[idx], minRaw, maxRaw, h)
                    val isSelected = idx == safeIndex
                    val modified = basePoints.getOrNull(idx)?.rawValue != pt.rawValue
                    when {
                        isSelected -> {
                            drawCircle(color = accentColor.copy(alpha = 0.25f), radius = 19f * activeNodeScale, center = Offset(x, y))
                            drawCircle(color = surfaceColor, radius = 10.5f * activeNodeScale, center = Offset(x, y))
                            drawCircle(color = accentColor, radius = 10.5f * activeNodeScale, center = Offset(x, y), style = Stroke(width = 4f))
                        }
                        modified -> {
                            drawCircle(color = surfaceColor, radius = 7.5f, center = Offset(x, y))
                            drawCircle(color = accentColor, radius = 7.5f, center = Offset(x, y), style = Stroke(width = 3f))
                        }
                        else -> {
                            drawCircle(color = accentColor.copy(alpha = 0.78f), radius = 5.5f, center = Offset(x, y))
                        }
                    }
                }
            }
        }

        // Aligned frequency axis labels
        val labelIndices = remember(workingPoints.size) {
            if (workingPoints.size >= 5) {
                listOf(
                    0,
                    workingPoints.lastIndex / 4,
                    workingPoints.lastIndex / 2,
                    (workingPoints.lastIndex * 3) / 4,
                    workingPoints.lastIndex
                )
            } else {
                workingPoints.indices.toList()
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            labelIndices.forEach { idx ->
                Text(
                    text = formatFreq(workingPoints[idx].frequencyHz),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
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
            val baseStr = baseSelectedPoint?.let { "  (${DaxScale.formatDb(it.rawValue)})" }.orEmpty()
            Text(
                text = "${formatFreq(selectedPoint.frequencyHz)} Hz · ${DaxScale.formatDb(selectedPoint.rawValue)}$baseStr",
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold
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
                        label = "-0.5 dB",
                        style = ExpressiveButtonStyle.OUTLINED,
                        enabled = !isLocked,
                        onClick = {
                            onPointChanged(safeIndex, (selectedPoint.rawValue - stepRaw).coerceIn(minRaw, maxRaw))
                        }
                    ),
                    ExpressiveActionItem(
                        label = "+0.5 dB",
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
                    Text("Reset", style = MaterialTheme.typography.labelMedium)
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
                        selectedContainerColor = accentColor.copy(alpha = 0.25f)
                    ),
                    label = {
                        Text(
                            text = "${formatFreq(pt.frequencyHz)}${if (isMod) "•" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun CircularChartIconButton(
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit
) {
    val container = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val border = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val iconColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
        active -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = container,
        border = BorderStroke(1.dp, border),
        modifier = Modifier.size(40.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            icon(iconColor)
        }
    }
}

private fun decodeComplexEqMagnitudesDb(raw: List<Int>): List<Float> {
    if (raw.size < 3) return emptyList()
    // Format verified in libswdap_sp.so & DAX3 XML: raw[0] = shift exponent, raw[1..] = 77 Q15 (Re, Im) pairs
    val hasHeader = raw.size % 2 == 1
    val shift = if (hasHeader) raw[0].coerceIn(-8, 8) else 0
    val startIdx = if (hasHeader) 1 else 0
    val scale = 2.0.pow(shift.toDouble()) / 32768.0
    val count = (raw.size - startIdx) / 2
    return List(count) { i ->
        val re = raw[startIdx + i * 2].toDouble()
        val im = raw[startIdx + i * 2 + 1].toDouble()
        val mag = (hypot(re, im) * scale).coerceAtLeast(1e-4)
        (20.0 * log10(mag)).toFloat().coerceIn(-36f, 24f)
    }
}

/**
 * Approximates center frequency (Hz) for Dolby's 77-subband hybrid QMF bank at 48 kHz:
 * - Lower 3 QMF bands (0..1125 Hz) are split into 16 fine subbands (~47..1125 Hz).
 * - Remaining 61 bands span linearly up to Nyquist (24 kHz) at 375 Hz spacing.
 */
private fun qmfSubbandFreqHz(binIndex: Int, totalBins: Int): Float {
    if (totalBins <= 1) return 1000f
    return if (totalBins == 77) {
        if (binIndex < 16) {
            (47f + binIndex * 72f)
        } else {
            (1125f + (binIndex - 15) * 375f).coerceAtMost(24000f)
        }
    } else {
        (40f + (binIndex.toFloat() / (totalBins - 1)) * 23960f)
    }
}

/**
 * Read-only Material 3 Expressive frequency response viewer for Dolby Complex Equalizer
 * (77 complex Q15 QMF subbands per channel, L & R magnitude response in dB).
 */
@Composable
fun ComplexEqResponseCanvas(
    leftRaw: List<Int>,
    rightRaw: List<Int>,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    val leftDb = remember(leftRaw) { decodeComplexEqMagnitudesDb(leftRaw) }
    val rightDb = remember(rightRaw) { decodeComplexEqMagnitudesDb(rightRaw) }
    if (leftDb.isEmpty() && rightDb.isEmpty()) return

    val allVals = remember(leftDb, rightDb) { leftDb + rightDb }
    val minVal = allVals.minOrNull() ?: -6f
    val maxVal = allVals.maxOrNull() ?: 6f
    val boundAbs = maxOf(kotlin.math.abs(minVal), kotlin.math.abs(maxVal))
    val axisBound = when {
        boundAbs <= 5.5f -> 6f
        boundAbs <= 11.5f -> 12f
        boundAbs <= 17.5f -> 18f
        else -> 24f
    }

    val activeAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.42f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 600f),
        label = "ceqAlpha"
    )

    val leftColor = MaterialTheme.colorScheme.primary
    val rightColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
    val zeroColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLowest
    val binsCount = maxOf(leftDb.size, rightDb.size)
    val minLog = ln(40.0)
    val maxLog = ln(24000.0)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(shape = CircleShape, color = leftColor.copy(alpha = activeAlpha), modifier = Modifier.size(8.dp)) {}
                    Text("L", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
                if (rightDb.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(shape = CircleShape, color = rightColor.copy(alpha = activeAlpha), modifier = Modifier.size(8.dp)) {}
                        Text("R", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    text = "$binsCount QMF bins",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "${"%.1f".format(java.util.Locale.US, minVal)}..${"%.1f".format(java.util.Locale.US, maxVal)} dB",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = surfaceBg,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(142.dp)
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                val w = size.width
                val h = size.height
                val span = axisBound * 2f

                fun yForDb(db: Float): Float {
                    val norm = ((axisBound - db) / span).coerceIn(0f, 1f)
                    return norm * h
                }

                fun xForFreq(hz: Float): Float {
                    val norm = ((ln(hz.coerceIn(40f, 24000f).toDouble()) - minLog) / (maxLog - minLog)).toFloat()
                    return norm.coerceIn(0f, 1f) * w
                }

                // Horizontal dB grid lines (-bound, -bound/2, 0, +bound/2, +bound)
                val gridSteps = listOf(-axisBound, -axisBound / 2f, 0f, axisBound / 2f, axisBound)
                gridSteps.forEach { db ->
                    val y = yForDb(db)
                    val isZero = db == 0f
                    drawLine(
                        color = if (isZero) zeroColor else gridColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = if (isZero) 1.5.dp.toPx() else 0.8.dp.toPx(),
                        pathEffect = if (isZero) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null
                    )
                }

                // Vertical log-frequency guide lines (100, 500, 2k, 8k Hz)
                listOf(100f, 500f, 2000f, 8000f).forEach { hz ->
                    val x = xForFreq(hz)
                    drawLine(
                        color = gridColor,
                        start = Offset(x, 0f),
                        end = Offset(x, h),
                        strokeWidth = 0.8.dp.toPx()
                    )
                }

                fun drawCurve(values: List<Float>, color: Color, fillArea: Boolean, dashed: Boolean) {
                    if (values.size < 2) return
                    val pts = values.mapIndexed { idx, db ->
                        Offset(xForFreq(qmfSubbandFreqHz(idx, values.size)), yForDb(db))
                    }
                    val path = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        for (i in 1 until pts.size) {
                            val prev = pts[i - 1]
                            val cur = pts[i]
                            val midX = (prev.x + cur.x) / 2f
                            cubicTo(midX, prev.y, midX, cur.y, cur.x, cur.y)
                        }
                    }
                    if (fillArea) {
                        val zeroY = yForDb(0f)
                        val area = Path().apply {
                            addPath(path)
                            lineTo(pts.last().x, zeroY)
                            lineTo(pts.first().x, zeroY)
                            close()
                        }
                        drawPath(
                            path = area,
                            brush = Brush.verticalGradient(
                                colors = listOf(color.copy(alpha = 0.22f * activeAlpha), color.copy(alpha = 0.02f * activeAlpha))
                            )
                        )
                    }
                    drawPath(
                        path = path,
                        color = color.copy(alpha = activeAlpha),
                        style = Stroke(
                            width = if (dashed) 2.dp.toPx() else 2.6.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 6f)) else null
                        )
                    )
                }

                drawCurve(leftDb, leftColor, fillArea = true, dashed = false)
                drawCurve(rightDb, rightColor, fillArea = false, dashed = leftDb == rightDb)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("40 Hz", "250 Hz", "1 kHz", "4 kHz", "20 kHz").forEach { lbl ->
                Text(
                    text = lbl,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
