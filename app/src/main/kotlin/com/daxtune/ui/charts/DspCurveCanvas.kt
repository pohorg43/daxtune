package com.daxtune.ui.charts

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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.drawscope.Stroke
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
 * Material 3 Expressive frequency-response editor inspired by modern parametric/graphic EQ UX:
 * - Uniform perceptual-band horizontal spacing (Dolby's 20 bands are already Bark/ERB spaced),
 *   so all 20 handles are aligned, balanced, and easy to grab on touchscreens.
 * - Smart hit-tested drag: ONLY grabs & blocks parent scroll when the finger lands directly on a
 *   band handle (and graph is unlocked). Touching empty graph area never blocks vertical scrolling.
 * - Dedicated Lock toggle button + Reset-curve button in the header.
 * - Highlighted vertical band column + dashed Base/Stock comparison curve + fine slider below.
 */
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

    var selectedIndex by remember(workingPoints.size) { mutableIntStateOf(0) }
    var isLocked by remember { mutableStateOf(false) }
    val safeIndex = selectedIndex.coerceIn(0, workingPoints.lastIndex)
    val selectedPoint = workingPoints[safeIndex]
    val baseSelectedPoint = basePoints.getOrNull(safeIndex)

    val density = LocalDensity.current
    val hitRadiusPx = with(density) { 28.dp.toPx() }
    val dragSlopPx = with(density) { 8.dp.toPx() }

    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
    val zeroLineColor = accentColor.copy(alpha = 0.65f)
    val baseLineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    val chartBgColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val borderColor = accentColor.copy(alpha = if (isLocked) 0.28f else 0.55f)
    val surfaceColor = MaterialTheme.colorScheme.surface
    val rawSpan = (maxRaw - minRaw).coerceAtLeast(16)

    fun indexToX(idx: Int, width: Float): Float {
        val pad = 22f
        if (workingPoints.size <= 1) return width / 2f
        val norm = idx.toFloat() / (workingPoints.size - 1).toFloat()
        return pad + norm * (width - pad * 2f)
    }

    fun rawToY(raw: Int, height: Float): Float {
        val pad = 22f
        val norm = ((raw - minRaw).toFloat() / rawSpan.toFloat()).coerceIn(0f, 1f)
        return height - pad - norm * (height - pad * 2f)
    }

    fun yToRaw(y: Float, height: Float): Int {
        val pad = 22f
        val norm = (1f - ((y - pad) / (height - pad * 2f))).coerceIn(0f, 1f)
        val raw = (minRaw + norm * rawSpan).roundToInt()
        val snapped = (raw.toFloat() / stepRaw).roundToInt() * stepRaw
        return snapped.coerceIn(minRaw, maxRaw)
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
        // Expressive Header Row: Title + circular Reset & Lock icon buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onResetAll != null) {
                    CircularChartIconButton(
                        active = false,
                        enabled = hasAnyChanges,
                        onClick = onResetAll
                    ) { iconColor ->
                        // Crisp Reset arrow icon
                        Canvas(modifier = Modifier.size(18.dp)) {
                            val s = size.minDimension
                            val stroke = Stroke(width = s * 0.12f, cap = StrokeCap.Round)
                            drawArc(
                                color = iconColor,
                                startAngle = -45f,
                                sweepAngle = 285f,
                                useCenter = false,
                                topLeft = Offset(s * 0.14f, s * 0.14f),
                                size = Size(s * 0.72f, s * 0.72f),
                                style = stroke
                            )
                            drawLine(iconColor, Offset(s * 0.16f, s * 0.16f), Offset(s * 0.16f, s * 0.42f), strokeWidth = s * 0.12f, cap = StrokeCap.Round)
                            drawLine(iconColor, Offset(s * 0.16f, s * 0.42f), Offset(s * 0.42f, s * 0.42f), strokeWidth = s * 0.12f, cap = StrokeCap.Round)
                        }
                    }
                }
                CircularChartIconButton(
                    active = isLocked,
                    enabled = true,
                    onClick = { isLocked = !isLocked }
                ) { iconColor ->
                    // Crisp Lock / Unlock icon
                    Canvas(modifier = Modifier.size(18.dp)) {
                        val w = size.width
                        val h = size.height
                        val sw = w * 0.11f
                        val stroke = Stroke(width = sw, cap = StrokeCap.Round)
                        // Padlock body
                        drawRoundRect(
                            color = iconColor,
                            topLeft = Offset(w * 0.2f, h * 0.46f),
                            size = Size(w * 0.6f, h * 0.42f),
                            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                            style = stroke
                        )
                        // Shackle (closed when locked, lifted when unlocked)
                        val shackleLift = if (isLocked) 0f else -h * 0.08f
                        drawArc(
                            color = iconColor,
                            startAngle = 180f,
                            sweepAngle = if (isLocked) 180f else 145f,
                            useCenter = false,
                            topLeft = Offset(w * 0.3f, h * 0.16f + shackleLift),
                            size = Size(w * 0.4f, h * 0.42f),
                            style = stroke
                        )
                    }
                }
            }
        }

        // Framed Rounded Chart Surface
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = chartBgColor,
            border = BorderStroke(1.5.dp, borderColor)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .pointerInput(workingPoints, minRaw, maxRaw, isLocked) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()

                            // Find nearest band node in 2D space
                            var nearestIdx = 0
                            var nearestDist = Float.MAX_VALUE
                            workingPoints.forEachIndexed { idx, pt ->
                                val dx = indexToX(idx, w) - down.position.x
                                val dy = rawToY(pt.rawValue, h) - down.position.y
                                val dist = hypot(dx, dy)
                                if (dist < nearestDist) {
                                    nearestDist = dist
                                    nearestIdx = idx
                                }
                            }

                            val grabbedNode = !isLocked && nearestDist <= hitRadiusPx
                            if (grabbedNode) {
                                // Grabbed a specific band node -> block parent scroll & drag vertically!
                                selectedIndex = nearestIdx
                                down.consume()
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    change.consume()
                                    val newRaw = yToRaw(change.position.y, h)
                                    if (newRaw != workingPoints[nearestIdx].rawValue) {
                                        onPointChanged(nearestIdx, newRaw)
                                    }
                                }
                            } else {
                                // Touched empty space (or locked): DO NOT consume move so parent verticalScroll works!
                                // Only select nearest band horizontally if user completes a clean tap.
                                var moved = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        if (!moved && !change.isConsumed) {
                                            // Select nearest horizontal column on clean tap
                                            var bestCol = 0
                                            var bestDx = Float.MAX_VALUE
                                            workingPoints.indices.forEach { idx ->
                                                val d = abs(indexToX(idx, w) - down.position.x)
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
                                        break // Hand off seamlessly to parent verticalScroll
                                    }
                                }
                            }
                        }
                    }
            ) {
                val w = size.width
                val h = size.height

                // Uniform 6-column vertical grid aligned to chart frame
                val vCols = 6
                for (c in 1 until vCols) {
                    val x = w * c / vCols
                    drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                }

                // Horizontal dB grid lines (every 6 dB = 96 raw ticks)
                var tick = (minRaw / 96) * 96
                while (tick <= maxRaw) {
                    if (tick in minRaw..maxRaw) {
                        val y = rawToY(tick, h)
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

                // Vertical translucent pill highlight behind selected band (hxaudio style)
                val selX = indexToX(safeIndex, w)
                val pillWidth = ((w - 44f) / workingPoints.size.coerceAtLeast(1)).coerceIn(26f, 44f)
                drawRoundRect(
                    color = accentColor.copy(alpha = 0.14f),
                    topLeft = Offset(selX - pillWidth / 2f, 6f),
                    size = Size(pillWidth, h - 12f),
                    cornerRadius = CornerRadius(pillWidth / 2f, pillWidth / 2f)
                )

                // Base (Stock / Mod) dashed comparison curve
                if (basePoints.size >= 2) {
                    val basePath = Path()
                    basePoints.forEachIndexed { idx, pt ->
                        val x = indexToX(idx, w)
                        val y = rawToY(pt.rawValue, h)
                        if (idx == 0) basePath.moveTo(x, y) else {
                            val px = indexToX(idx - 1, w)
                            val py = rawToY(basePoints[idx - 1].rawValue, h)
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

                // Active smooth curve + soft gradient fill to 0 dB
                if (workingPoints.size >= 2) {
                    val linePath = Path()
                    val fillPath = Path()
                    val zeroY = rawToY(0.coerceIn(minRaw, maxRaw), h)
                    workingPoints.forEachIndexed { idx, pt ->
                        val x = indexToX(idx, w)
                        val y = rawToY(pt.rawValue, h)
                        if (idx == 0) {
                            linePath.moveTo(x, y)
                            fillPath.moveTo(x, zeroY)
                            fillPath.lineTo(x, y)
                        } else {
                            val px = indexToX(idx - 1, w)
                            val py = rawToY(workingPoints[idx - 1].rawValue, h)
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

                // Band handles (hollow expressive ring on selected/modified nodes)
                workingPoints.forEachIndexed { idx, pt ->
                    val x = indexToX(idx, w)
                    val y = rawToY(pt.rawValue, h)
                    val isSelected = idx == safeIndex
                    val modified = basePoints.getOrNull(idx)?.rawValue != pt.rawValue
                    when {
                        isSelected -> {
                            drawCircle(color = accentColor.copy(alpha = 0.25f), radius = 18f, center = Offset(x, y))
                            drawCircle(color = surfaceColor, radius = 10f, center = Offset(x, y))
                            drawCircle(color = accentColor, radius = 10f, center = Offset(x, y), style = Stroke(width = 4f))
                        }
                        modified -> {
                            drawCircle(color = surfaceColor, radius = 7.5f, center = Offset(x, y))
                            drawCircle(color = accentColor, radius = 7.5f, center = Offset(x, y), style = Stroke(width = 3f))
                        }
                        else -> {
                            drawCircle(color = accentColor.copy(alpha = 0.78f), radius = 5f, center = Offset(x, y))
                        }
                    }
                }
            }
        }

        // Aligned frequency axis labels evenly spaced directly beneath key bands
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

        // Selected band expressive readout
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

        // Precision horizontal slider + -0.5/+0.5 dB & Reset band
        Slider(
            value = selectedPoint.rawValue.coerceIn(minRaw, maxRaw).toFloat(),
            onValueChange = { raw ->
                if (!isLocked) {
                    val snapped = (raw / stepRaw).roundToInt() * stepRaw
                    onPointChanged(safeIndex, snapped.coerceIn(minRaw, maxRaw))
                }
            },
            enabled = !isLocked,
            valueRange = minRaw.toFloat()..maxRaw.toFloat(),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        onPointChanged(safeIndex, (selectedPoint.rawValue - stepRaw).coerceIn(minRaw, maxRaw))
                    },
                    enabled = !isLocked,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    Text("-0.5 dB", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = {
                        onPointChanged(safeIndex, (selectedPoint.rawValue + stepRaw).coerceIn(minRaw, maxRaw))
                    },
                    enabled = !isLocked,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    Text("+0.5 dB", style = MaterialTheme.typography.labelMedium)
                }
            }
            if (baseSelectedPoint != null && baseSelectedPoint.rawValue != selectedPoint.rawValue) {
                Spacer(Modifier.width(4.dp))
                TextButton(
                    onClick = { onPointChanged(safeIndex, baseSelectedPoint.rawValue) },
                    enabled = !isLocked,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("Reset", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Horizontally scrollable pill band strip at bottom (hxaudio style)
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
                    onClick = { selectedIndex = idx },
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
        modifier = Modifier.size(38.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            icon(iconColor)
        }
    }
}
