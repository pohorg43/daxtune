package com.daxtune.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.daxtune.core.model.DaxScale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

data class CurvePoint(
    val frequencyHz: Int,
    val rawValue: Int
)

/**
 * Interactive native Compose Canvas frequency-response curve editor.
 * Renders logarithmic Hz grid, dB scale (1/16 dB), Stock dashed reference curve,
 * and draggable live control points with zero third-party chart dependencies.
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
    modifier: Modifier = Modifier
) {
    if (workingPoints.isEmpty()) return

    var selectedIndex by remember(workingPoints.size) { mutableIntStateOf(-1) }
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val zeroLineColor = MaterialTheme.colorScheme.outline
    val baseLineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val surfaceColor = MaterialTheme.colorScheme.surface

    val minFreqLog = ln(20f)
    val maxFreqLog = ln(22000f)
    val rawSpan = (maxRaw - minRaw).coerceAtLeast(16)

    fun freqToX(freqHz: Int, width: Float): Float {
        val pad = 16f
        val clamped = freqHz.coerceIn(20, 22000).toFloat()
        val norm = ((ln(clamped) - minFreqLog) / (maxFreqLog - minFreqLog)).coerceIn(0f, 1f)
        return pad + norm * (width - pad * 2f)
    }

    fun rawToY(raw: Int, height: Float): Float {
        val pad = 18f
        val norm = ((raw - minRaw).toFloat() / rawSpan.toFloat()).coerceIn(0f, 1f)
        return height - pad - norm * (height - pad * 2f)
    }

    fun yToRaw(y: Float, height: Float): Int {
        val pad = 18f
        val norm = (1f - ((y - pad) / (height - pad * 2f))).coerceIn(0f, 1f)
        val raw = (minRaw + norm * rawSpan).roundToInt()
        val snapped = (raw.toFloat() / stepRaw).roundToInt() * stepRaw
        return snapped.coerceIn(minRaw, maxRaw)
    }

    fun nearestBand(touchX: Float, width: Float): Int {
        var best = 0
        var bestDist = Float.MAX_VALUE
        workingPoints.forEachIndexed { idx, pt ->
            val d = abs(freqToX(pt.frequencyHz, width) - touchX)
            if (d < bestDist) {
                bestDist = d
                best = idx
            }
        }
        return best
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall
            )
            val sel = workingPoints.getOrNull(selectedIndex)
            val baseSel = basePoints.getOrNull(selectedIndex)
            val readout = if (sel != null) {
                val freqStr = if (sel.frequencyHz >= 1000) {
                    "${"%.1f".format(java.util.Locale.US, sel.frequencyHz / 1000f)}kHz"
                } else {
                    "${sel.frequencyHz}Hz"
                }
                val baseStr = baseSel?.let { " (base ${DaxScale.formatDb(it.rawValue)})" }.orEmpty()
                "$freqStr: ${DaxScale.formatDb(sel.rawValue)}$baseStr"
            } else {
                "${DaxScale.formatDb(minRaw)} .. ${DaxScale.formatDb(maxRaw)}"
            }
            Text(
                text = readout,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .pointerInput(workingPoints, minRaw, maxRaw) {
                    detectTapGestures { offset ->
                        val idx = nearestBand(offset.x, size.width.toFloat())
                        selectedIndex = idx
                        val newRaw = yToRaw(offset.y, size.height.toFloat())
                        onPointChanged(idx, newRaw)
                    }
                }
                .pointerInput(workingPoints, minRaw, maxRaw) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            selectedIndex = nearestBand(offset.x, size.width.toFloat())
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val idx = if (selectedIndex in workingPoints.indices) {
                                selectedIndex
                            } else {
                                nearestBand(change.position.x, size.width.toFloat())
                            }
                            selectedIndex = idx
                            val newRaw = yToRaw(change.position.y, size.height.toFloat())
                            onPointChanged(idx, newRaw)
                        }
                    )
                }
        ) {
            val w = size.width
            val h = size.height

            // Vertical log-frequency grid lines
            val freqTicks = listOf(50, 100, 250, 500, 1000, 2000, 4000, 8000, 16000)
            for (f in freqTicks) {
                val x = freqToX(f, w)
                drawLine(gridColor, Offset(x, 12f), Offset(x, h - 12f), strokeWidth = 1f)
            }

            // Horizontal dB grid lines (every 6 dB = 96 raw ticks)
            val startDb6 = ((minRaw / 96) * 96)
            var tick = startDb6
            while (tick <= maxRaw) {
                if (tick in minRaw..maxRaw) {
                    val y = rawToY(tick, h)
                    val isZero = tick == 0
                    drawLine(
                        color = if (isZero) zeroLineColor else gridColor,
                        start = Offset(12f, y),
                        end = Offset(w - 12f, y),
                        strokeWidth = if (isZero) 2f else 1f
                    )
                }
                tick += 96
            }

            // Base (Stock / Mod) dashed reference curve
            if (basePoints.size >= 2) {
                val basePath = Path()
                basePoints.forEachIndexed { idx, pt ->
                    val x = freqToX(pt.frequencyHz, w)
                    val y = rawToY(pt.rawValue, h)
                    if (idx == 0) basePath.moveTo(x, y) else basePath.lineTo(x, y)
                }
                drawPath(
                    path = basePath,
                    color = baseLineColor,
                    style = Stroke(
                        width = 3f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    )
                )
            }

            // Working active curve + soft gradient fill
            if (workingPoints.size >= 2) {
                val linePath = Path()
                val fillPath = Path()
                val zeroY = rawToY(0.coerceIn(minRaw, maxRaw), h)
                workingPoints.forEachIndexed { idx, pt ->
                    val x = freqToX(pt.frequencyHz, w)
                    val y = rawToY(pt.rawValue, h)
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, zeroY)
                        fillPath.lineTo(x, y)
                    } else {
                        val prevX = freqToX(workingPoints[idx - 1].frequencyHz, w)
                        val prevY = rawToY(workingPoints[idx - 1].rawValue, h)
                        val midX = (prevX + x) / 2f
                        linePath.cubicTo(midX, prevY, midX, y, x, y)
                        fillPath.cubicTo(midX, prevY, midX, y, x, y)
                    }
                    if (idx == workingPoints.lastIndex) {
                        fillPath.lineTo(x, zeroY)
                        fillPath.close()
                    }
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(accentColor.copy(alpha = 0.25f), accentColor.copy(alpha = 0.02f))
                    )
                )
                drawPath(
                    path = linePath,
                    color = accentColor,
                    style = Stroke(width = 4.5f, cap = StrokeCap.Round)
                )
            }

            // Draggable band nodes
            workingPoints.forEachIndexed { idx, pt ->
                val x = freqToX(pt.frequencyHz, w)
                val y = rawToY(pt.rawValue, h)
                val isSelected = idx == selectedIndex
                val modified = basePoints.getOrNull(idx)?.rawValue != pt.rawValue
                val radius = if (isSelected) 11f else if (modified) 7.5f else 5.5f
                drawCircle(
                    color = accentColor,
                    radius = radius,
                    center = Offset(x, y)
                )
                if (isSelected) {
                    drawCircle(
                        color = surfaceColor,
                        radius = 4.5f,
                        center = Offset(x, y)
                    )
                }
            }
        }

        // Compact frequency footer labels
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("50", "150", "500", "1k", "3k", "7k", "16k").forEach { lbl ->
                Text(
                    text = lbl,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
