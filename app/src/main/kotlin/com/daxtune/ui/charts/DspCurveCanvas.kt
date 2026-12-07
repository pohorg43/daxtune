package com.daxtune.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.text.font.FontWeight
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
 * Non-blocking native Compose Canvas frequency-response curve + JamesDSP-inspired band selector
 * and precision horizontal fader.
 *
 * Vertical page scrolling is NEVER blocked: the Canvas only handles tap-to-select a band,
 * while fine editing uses the dedicated horizontal slider and -0.5/+0.5 dB step controls below.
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

    var selectedIndex by remember(workingPoints.size) { mutableIntStateOf(0) }
    val safeIndex = selectedIndex.coerceIn(0, workingPoints.lastIndex)
    val selectedPoint = workingPoints[safeIndex]
    val baseSelectedPoint = basePoints.getOrNull(safeIndex)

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
        val pad = 16f
        val norm = ((raw - minRaw).toFloat() / rawSpan.toFloat()).coerceIn(0f, 1f)
        return height - pad - norm * (height - pad * 2f)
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

    fun formatFreq(hz: Int): String = if (hz >= 1000) {
        val khz = hz / 1000f
        if (khz == khz.toInt().toFloat()) "${khz.toInt()}k" else "${"%.1f".format(java.util.Locale.US, khz)}k"
    } else {
        "$hz"
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium
            )
            val baseStr = baseSelectedPoint?.let { " (base ${DaxScale.formatDb(it.rawValue)})" }.orEmpty()
            Text(
                text = "${formatFreq(selectedPoint.frequencyHz)}Hz: ${DaxScale.formatDb(selectedPoint.rawValue)}$baseStr",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Tap-only frequency curve (NEVER intercepts vertical scroll gestures!)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(175.dp)
                .pointerInput(workingPoints) {
                    detectTapGestures { offset ->
                        selectedIndex = nearestBand(offset.x, size.width.toFloat())
                    }
                }
        ) {
            val w = size.width
            val h = size.height

            // Vertical log-frequency grid
            for (f in listOf(50, 100, 250, 500, 1000, 2000, 4000, 8000, 16000)) {
                val x = freqToX(f, w)
                drawLine(gridColor, Offset(x, 10f), Offset(x, h - 10f), strokeWidth = 1f)
            }

            // Horizontal 6 dB grid
            var tick = (minRaw / 96) * 96
            while (tick <= maxRaw) {
                if (tick in minRaw..maxRaw) {
                    val y = rawToY(tick, h)
                    val isZero = tick == 0
                    drawLine(
                        color = if (isZero) zeroLineColor else gridColor,
                        start = Offset(10f, y),
                        end = Offset(w - 10f, y),
                        strokeWidth = if (isZero) 2f else 1f
                    )
                }
                tick += 96
            }

            // Highlight vertical cursor for selected band
            val selX = freqToX(selectedPoint.frequencyHz, w)
            drawLine(
                color = accentColor.copy(alpha = 0.35f),
                start = Offset(selX, 8f),
                end = Offset(selX, h - 8f),
                strokeWidth = 3f
            )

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

            // Active smooth curve + subtle gradient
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
                        colors = listOf(accentColor.copy(alpha = 0.24f), accentColor.copy(alpha = 0.02f))
                    )
                )
                drawPath(
                    path = linePath,
                    color = accentColor,
                    style = Stroke(width = 4.5f, cap = StrokeCap.Round)
                )
            }

            // Nodes
            workingPoints.forEachIndexed { idx, pt ->
                val x = freqToX(pt.frequencyHz, w)
                val y = rawToY(pt.rawValue, h)
                val isSelected = idx == safeIndex
                val modified = basePoints.getOrNull(idx)?.rawValue != pt.rawValue
                val radius = if (isSelected) 11f else if (modified) 7f else 5f
                drawCircle(color = accentColor, radius = radius, center = Offset(x, y))
                if (isSelected) {
                    drawCircle(color = surfaceColor, radius = 4.5f, center = Offset(x, y))
                }
            }
        }

        // Horizontally scrollable 20-band pills (never fights vertical scroll!)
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
                    label = {
                        Text(
                            text = "${formatFreq(pt.frequencyHz)}${if (isMod) "*" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                )
            }
        }

        // Precision horizontal fader + -0.5/+0.5 dB step & Reset for selected band
        Slider(
            value = selectedPoint.rawValue.coerceIn(minRaw, maxRaw).toFloat(),
            onValueChange = { raw ->
                val snapped = (raw / stepRaw).roundToInt() * stepRaw
                onPointChanged(safeIndex, snapped.coerceIn(minRaw, maxRaw))
            },
            valueRange = minRaw.toFloat()..maxRaw.toFloat(),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = {
                        onPointChanged(safeIndex, (selectedPoint.rawValue - stepRaw).coerceIn(minRaw, maxRaw))
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text("-0.5 dB", style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(
                    onClick = {
                        onPointChanged(safeIndex, (selectedPoint.rawValue + stepRaw).coerceIn(minRaw, maxRaw))
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text("+0.5 dB", style = MaterialTheme.typography.labelSmall)
                }
            }
            if (baseSelectedPoint != null && baseSelectedPoint.rawValue != selectedPoint.rawValue) {
                Spacer(Modifier.width(4.dp))
                TextButton(
                    onClick = { onPointChanged(safeIndex, baseSelectedPoint.rawValue) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("Reset", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
