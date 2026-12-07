package com.daxtune.ui.charts

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daxtune.core.model.ComplexEqEditMode
import com.daxtune.core.model.ComplexEqEngine
import com.daxtune.core.model.PeqFilter
import com.daxtune.core.model.PeqFilterType
import com.daxtune.ui.components.rememberDaxHaptics
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Interactive Material 3 Expressive 77-bin Hybrid-QMF Complex Equalizer canvas.
 * Supports:
 * - PARAMETRIC mode: drag numbered PEQ filter nodes directly on the log-frequency curve (X=Hz, Y=dB),
 *   showing both the active filter's individual response and the exact compiled 77-bin L/R response.
 * - DRAW mode: finger-sculpt directly across all 77 QMF bins with smooth cross-bin interpolation.
 * - Optional phase overlay (-180..+180 deg) and OEM reference curve overlay.
 */
@Composable
fun ComplexEqEditorCanvas(
    leftDb: List<Float>,
    rightDb: List<Float>,
    leftPhaseDeg: List<Float>,
    rightPhaseDeg: List<Float>,
    oemLeftDb: List<Float>,
    mode: ComplexEqEditMode,
    filters: List<PeqFilter>,
    selectedFilterId: Long?,
    enabled: Boolean,
    isLocked: Boolean = false,
    showPhase: Boolean,
    onSelectFilter: (Long) -> Unit,
    onDragFilter: (id: Long, freqHz: Float, gainDb: Float, isFinal: Boolean) -> Unit,
    onDrawStroke: (binIndices: IntArray, targetDbs: FloatArray, isFinal: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberDaxHaptics()
    val density = LocalDensity.current

    val minFreq = 20.0
    val maxFreq = 20000.0
    val minLog = ln(minFreq)
    val maxLog = ln(maxFreq)
    val logSpan = maxLog - minLog

    // Determine symmetric Y axis bound with clean steps
    val maxAbsCurve = remember(leftDb, rightDb, filters, mode) {
        var m = 6f
        for (v in leftDb) m = maxOf(m, abs(v))
        for (v in rightDb) m = maxOf(m, abs(v))
        if (mode == ComplexEqEditMode.PARAMETRIC) {
            for (f in filters) if (f.enabled) m = maxOf(m, abs(f.gainDb))
        }
        when {
            m <= 11.5f -> 12f
            m <= 17.5f -> 18f
            else -> 24f
        }
    }

    val activeAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.42f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 600f),
        label = "ceqEditorAlpha"
    )

    val currentMode by rememberUpdatedState(mode)
    val currentFilters by rememberUpdatedState(filters)
    val currentSelectedId by rememberUpdatedState(selectedFilterId)
    val currentLocked by rememberUpdatedState(isLocked)
    val currentAxisBound by rememberUpdatedState(maxAbsCurve)
    val currentOnSelect by rememberUpdatedState(onSelectFilter)
    val currentOnDragFilter by rememberUpdatedState(onDragFilter)
    val currentOnDrawStroke by rememberUpdatedState(onDrawStroke)

    var touchHudText by remember { mutableStateOf<String?>(null) }
    var cursorXFrac by remember { mutableStateOf<Float?>(null) }

    val leftColor = MaterialTheme.colorScheme.primary
    val rightColor = MaterialTheme.colorScheme.tertiary
    val filterPreviewColor = MaterialTheme.colorScheme.secondary
    val phaseColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f * activeAlpha)
    val oemColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.48f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f)
    val zeroColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLowest
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val surfaceContainerHigh = MaterialTheme.colorScheme.surfaceContainerHigh

    val padLeftPx = 0f
    val padRightPx = 0f
    val padTopPx = with(density) { 14.dp.toPx() }
    val padBottomPx = with(density) { 20.dp.toPx() }
    val nodeHitRadiusPx = with(density) { 28.dp.toPx() }
    val labelTextPx = with(density) { 9.5.sp.toPx() }
    val nodeTextPx = with(density) { 10.sp.toPx() }

    val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f)) }
    val oemDash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) }
    val phaseDash = remember { PathEffect.dashPathEffect(floatArrayOf(4f, 5f)) }
    val freqTicks = remember {
        listOf(
            50f to "50",
            100f to "100",
            200f to "200",
            500f to "500",
            1000f to "1k",
            2000f to "2k",
            5000f to "5k",
            10000f to "10k"
        )
    }

    val labelPaint = remember(onSurface, labelTextPx) {
        Paint().apply {
            isAntiAlias = true
            color = onSurface.copy(alpha = 0.62f).toArgb()
            textSize = labelTextPx
            typeface = Typeface.MONOSPACE
        }
    }
    val nodePaint = remember(onPrimary, nodeTextPx) {
        Paint().apply {
            isAntiAlias = true
            color = onPrimary.toArgb()
            textSize = nodeTextPx
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
    }

    // Check if L and R curves meaningfully differ so we don't double-draw identical lines
    val channelsDiffer = remember(leftDb, rightDb) {
        leftDb.size == rightDb.size && leftDb.indices.any { abs(leftDb[it] - rightDb[it]) > 0.15f }
    }

    // Precompute selected filter individual preview curve (80 log-spaced points)
    val selectedFilter = remember(filters, selectedFilterId) {
        filters.firstOrNull { it.id == selectedFilterId }
    }
    val selectedFilterCurve = remember(selectedFilter, mode) {
        if (mode != ComplexEqEditMode.PARAMETRIC || selectedFilter == null || !selectedFilter.enabled) {
            emptyList()
        } else {
            val samples = 72
            List(samples) { i ->
                val frac = i.toDouble() / (samples - 1)
                val fHz = exp(minLog + frac * logSpan)
                frac.toFloat() to ComplexEqEngine.evalFilterMagnitudeDb(selectedFilter, fHz)
            }
        }
    }

    // Map x fraction [0..1] <-> frequency Hz
    fun freqToFrac(freqHz: Float): Float {
        val clamped = freqHz.toDouble().coerceIn(minFreq, maxFreq)
        return ((ln(clamped) - minLog) / logSpan).toFloat().coerceIn(0f, 1f)
    }

    fun fracToFreq(frac: Float): Float {
        return exp(minLog + frac.coerceIn(0f, 1f) * logSpan).toFloat()
            .coerceIn(ComplexEqEngine.MIN_FREQ_HZ, ComplexEqEngine.MAX_FREQ_HZ)
    }

    fun formatFreqShort(hz: Float): String = when {
        hz >= 1000f -> "${"%.1f".format(java.util.Locale.US, hz / 1000f)} kHz"
        else -> "${hz.roundToInt()} Hz"
    }

    // Precompute QMF bin x-fractions on log scale (bins 0..76)
    val binXFracs = remember {
        FloatArray(ComplexEqEngine.BIN_COUNT) { idx ->
            freqToFrac(ComplexEqEngine.QMF_FREQS_HZ[idx])
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(220.dp),
        shape = RoundedCornerShape(20.dp),
        color = surfaceBg,
        border = BorderStroke(
            width = 1.5.dp,
            color = leftColor.copy(alpha = if (isLocked) 0.25f else 0.55f)
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            val plotW = (w - padLeftPx - padRightPx).coerceAtLeast(1f)
                            val plotH = (h - padTopPx - padBottomPx).coerceAtLeast(1f)
                            val axis = currentAxisBound

                            fun xToFrac(px: Float): Float = ((px - padLeftPx) / plotW).coerceIn(0f, 1f)
                            fun yToDb(py: Float): Float {
                                val norm = ((py - padTopPx) / plotH).coerceIn(0f, 1f)
                                return ((1f - 2f * norm) * axis)
                                    .coerceIn(ComplexEqEngine.MIN_GAIN_DB, ComplexEqEngine.MAX_GAIN_DB)
                            }
                            fun fracToX(f: Float): Float = padLeftPx + f * plotW
                            fun dbToY(db: Float): Float = padTopPx + ((axis - db.coerceIn(-axis, axis)) / (2f * axis)) * plotH

                            if (currentMode == ComplexEqEditMode.PARAMETRIC) {
                                // Find nearest PEQ node within hit radius
                                var hitFilter: PeqFilter? = null
                                var bestDist = nodeHitRadiusPx
                                for (f in currentFilters) {
                                    val nx = fracToX(freqToFrac(f.freqHz))
                                    val ny = dbToY(if (f.type == PeqFilterType.HIGH_PASS || f.type == PeqFilterType.LOW_PASS) 0f else f.gainDb)
                                    val d = hypot(down.position.x - nx, down.position.y - ny)
                                    if (d < bestDist) {
                                        bestDist = d
                                        hitFilter = f
                                    }
                                }

                                if (hitFilter != null) {
                                    val dragId = hitFilter.id
                                    if (currentSelectedId != dragId) {
                                        currentOnSelect(dragId)
                                    }
                                    if (currentLocked) return@awaitEachGesture
                                    down.consume()
                                    haptics.tick()
                                    var lastFreq = hitFilter.freqHz
                                    var lastGain = hitFilter.gainDb

                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        val xFrac = xToFrac(ch.position.x)
                                        val newFreq = fracToFreq(xFrac)
                                        val rawDb = yToDb(ch.position.y)
                                        val snappedDb = if (abs(rawDb) < 0.35f) 0f else (rawDb * 10f).roundToInt() / 10f
                                        lastFreq = newFreq
                                        lastGain = snappedDb
                                        cursorXFrac = xFrac
                                        touchHudText = "${formatFreqShort(newFreq)} · ${"%+.1f".format(java.util.Locale.US, snappedDb)} dB"

                                        if (ch.changedToUpIgnoreConsumed()) {
                                            ch.consume()
                                            currentOnDragFilter(dragId, lastFreq, lastGain, true)
                                            break
                                        }
                                        if (ch.position != ch.previousPosition) {
                                            ch.consume()
                                            currentOnDragFilter(dragId, lastFreq, lastGain, false)
                                        }
                                    }
                                    touchHudText = null
                                    cursorXFrac = null
                                }
                            } else {
                                if (currentLocked) return@awaitEachGesture
                                // DRAW mode: direct 77-bin sculpt with linear interpolation across fast swipes
                                down.consume()
                                haptics.tick()

                                fun xFracToNearestBin(xf: Float): Int {
                                    var bestIdx = 0
                                    var bestDiff = Float.MAX_VALUE
                                    for (i in 0 until ComplexEqEngine.BIN_COUNT) {
                                        val d = abs(binXFracs[i] - xf)
                                        if (d < bestDiff) {
                                            bestDiff = d
                                            bestIdx = i
                                        }
                                    }
                                    return bestIdx
                                }

                                fun emitRange(f0: Float, d0: Float, f1: Float, d1: Float, isFinal: Boolean) {
                                    val minXf = minOf(f0, f1)
                                    val maxXf = maxOf(f0, f1)
                                    val idxs = ArrayList<Int>(16)
                                    val dbs = ArrayList<Float>(16)
                                    val spanXf = (maxXf - minXf)
                                    for (i in 0 until ComplexEqEngine.BIN_COUNT) {
                                        val bx = binXFracs[i]
                                        if (bx in minXf..maxXf) {
                                            val t = if (spanXf < 1e-4f) 1f else ((bx - f0) / (f1 - f0)).coerceIn(0f, 1f)
                                            val db = ((d0 + (d1 - d0) * t) * 10f).roundToInt() / 10f
                                            idxs.add(i)
                                            dbs.add(db)
                                        }
                                    }
                                    if (minXf <= binXFracs[0]) {
                                        // Left edge (20..46.875 Hz) maps to DC/sub-bass bins 0 and 1
                                        val dEdge = ((d1) * 10f).roundToInt() / 10f
                                        if (!idxs.contains(0)) { idxs.add(0); dbs.add(dEdge) }
                                        if (!idxs.contains(1)) { idxs.add(1); dbs.add(dEdge) }
                                    }
                                    if (idxs.isEmpty()) {
                                        val nearest = xFracToNearestBin(f1)
                                        idxs.add(nearest)
                                        dbs.add((d1 * 10f).roundToInt() / 10f)
                                    }
                                    currentOnDrawStroke(idxs.toIntArray(), dbs.toFloatArray(), isFinal)
                                }

                                var prevXf = xToFrac(down.position.x)
                                var prevDb = yToDb(down.position.y)
                                cursorXFrac = prevXf
                                touchHudText = "${formatFreqShort(fracToFreq(prevXf))} · ${"%+.1f".format(java.util.Locale.US, prevDb)} dB"
                                emitRange(prevXf, prevDb, prevXf, prevDb, false)

                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    val curXf = xToFrac(ch.position.x)
                                    val rawDb = yToDb(ch.position.y)
                                    val curDb = if (abs(rawDb) < 0.3f) 0f else rawDb
                                    cursorXFrac = curXf
                                    touchHudText = "${formatFreqShort(fracToFreq(curXf))} · ${"%+.1f".format(java.util.Locale.US, curDb)} dB"

                                    if (ch.changedToUpIgnoreConsumed()) {
                                        ch.consume()
                                        emitRange(prevXf, prevDb, curXf, curDb, true)
                                        break
                                    }
                                    if (ch.position != ch.previousPosition) {
                                        ch.consume()
                                        emitRange(prevXf, prevDb, curXf, curDb, false)
                                        prevXf = curXf
                                        prevDb = curDb
                                    }
                                }
                                touchHudText = null
                                cursorXFrac = null
                            }
                        }
                    }
            ) {
                val plotW = (size.width - padLeftPx - padRightPx).coerceAtLeast(1f)
                val plotH = (size.height - padTopPx - padBottomPx).coerceAtLeast(1f)
                val axis = maxAbsCurve

                fun fracToX(f: Float): Float = padLeftPx + f * plotW
                fun dbToY(db: Float): Float = padTopPx + ((axis - db.coerceIn(-axis, axis)) / (2f * axis)) * plotH
                fun phaseToY(deg: Float): Float = padTopPx + ((180f - deg.coerceIn(-180f, 180f)) / 360f) * plotH
                val zeroY = dbToY(0f)

                // Horizontal dB grid + axis labels
                val dbSteps = listOf(axis, axis / 2f, 0f, -axis / 2f, -axis)
                for (db in dbSteps) {
                    val y = dbToY(db)
                    val isZero = abs(db) < 0.01f
                    drawLine(
                        color = if (isZero) zeroColor else gridColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = if (isZero) 1.5.dp.toPx() else 0.8.dp.toPx(),
                        pathEffect = if (isZero) null else gridDash
                    )
                    val lbl = when {
                        isZero -> "0"
                        db > 0 -> "+${db.roundToInt()}"
                        else -> "${db.roundToInt()}"
                    }
                    drawContext.canvas.nativeCanvas.drawText(
                        lbl,
                        6.dp.toPx(),
                        y - 3.dp.toPx(),
                        labelPaint
                    )
                }

                // Vertical log-frequency grid + labels
                for ((hz, lbl) in freqTicks) {
                    val x = fracToX(freqToFrac(hz))
                    drawLine(
                        color = gridColor,
                        start = Offset(x, padTopPx),
                        end = Offset(x, padTopPx + plotH),
                        strokeWidth = 0.8.dp.toPx()
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        lbl,
                        (x - labelPaint.measureText(lbl) * 0.5f).coerceIn(4.dp.toPx(), size.width - 20.dp.toPx()),
                        size.height - 5.dp.toPx(),
                        labelPaint
                    )
                }

                // Helper to draw 77-bin curve edge-to-edge (starts from left edge 20 Hz using DC/sub-bass bin 0)
                fun build77Path(values: List<Float>, mapY: (Float) -> Float): Path {
                    val path = Path()
                    if (values.isEmpty()) return path
                    path.moveTo(0f, mapY(values[0]))
                    for (i in values.indices) {
                        val x = fracToX(binXFracs[i])
                        val y = mapY(values[i])
                        path.lineTo(x, y)
                    }
                    path.lineTo(size.width, mapY(values.last()))
                    return path
                }

                // 1. Optional OEM base reference (dashed)
                if (oemLeftDb.size == ComplexEqEngine.BIN_COUNT && oemLeftDb.any { abs(it) > 0.15f }) {
                    val oemPath = build77Path(oemLeftDb, ::dbToY)
                    drawPath(
                        path = oemPath,
                        color = oemColor,
                        style = Stroke(
                            width = 1.4.dp.toPx(),
                            pathEffect = oemDash,
                            cap = StrokeCap.Round
                        )
                    )
                }

                // 2. Selected filter individual response preview (Parametric mode)
                if (selectedFilterCurve.size >= 2) {
                    val fPath = Path()
                    val fillPath = Path()
                    selectedFilterCurve.forEachIndexed { idx, (xf, db) ->
                        val x = fracToX(xf)
                        val y = dbToY(db)
                        if (idx == 0) {
                            fPath.moveTo(x, y)
                            fillPath.moveTo(x, zeroY)
                            fillPath.lineTo(x, y)
                        } else {
                            fPath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    fillPath.lineTo(fracToX(selectedFilterCurve.last().first), zeroY)
                    fillPath.close()
                    drawPath(path = fillPath, color = filterPreviewColor.copy(alpha = 0.14f * activeAlpha))
                    drawPath(
                        path = fPath,
                        color = filterPreviewColor.copy(alpha = 0.65f * activeAlpha),
                        style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                // 3. Optional Phase curve (-180..+180 deg)
                if (showPhase && leftPhaseDeg.size == ComplexEqEngine.BIN_COUNT) {
                    val phPath = build77Path(leftPhaseDeg, ::phaseToY)
                    drawPath(
                        path = phPath,
                        color = phaseColor,
                        style = Stroke(
                            width = 1.3.dp.toPx(),
                            pathEffect = phaseDash,
                            cap = StrokeCap.Round
                        )
                    )
                    if (rightPhaseDeg.size == ComplexEqEngine.BIN_COUNT &&
                        leftPhaseDeg.indices.any { abs(leftPhaseDeg[it] - rightPhaseDeg[it]) > 1.5f }
                    ) {
                        val phPathR = build77Path(rightPhaseDeg, ::phaseToY)
                        drawPath(
                            path = phPathR,
                            color = rightColor.copy(alpha = 0.55f * activeAlpha),
                            style = Stroke(
                                width = 1.2.dp.toPx(),
                                pathEffect = phaseDash,
                                cap = StrokeCap.Round
                            )
                        )
                    }
                }

                // 4. Main compiled 77-bin magnitude curves (L and optional R)
                if (leftDb.size >= 2) {
                    val pathL = build77Path(leftDb, ::dbToY)
                    val fillL = Path().apply {
                        addPath(pathL)
                        lineTo(size.width, zeroY)
                        lineTo(0f, zeroY)
                        close()
                    }
                    drawPath(
                        path = fillL,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                leftColor.copy(alpha = 0.22f * activeAlpha),
                                leftColor.copy(alpha = 0.03f * activeAlpha)
                            ),
                            startY = padTopPx,
                            endY = padTopPx + plotH
                        )
                    )
                    drawPath(
                        path = pathL,
                        color = leftColor.copy(alpha = activeAlpha),
                        style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                if (channelsDiffer && rightDb.size >= 2) {
                    val pathR = build77Path(rightDb, ::dbToY)
                    drawPath(
                        path = pathR,
                        color = rightColor.copy(alpha = activeAlpha),
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                // 5. Active vertical cursor line during touch gesture
                cursorXFrac?.let { cx ->
                    val x = fracToX(cx)
                    drawLine(
                        color = leftColor.copy(alpha = 0.45f),
                        start = Offset(x, padTopPx),
                        end = Offset(x, padTopPx + plotH),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                // 6. Draggable numbered filter nodes (Parametric mode)
                if (mode == ComplexEqEditMode.PARAMETRIC) {
                    filters.forEachIndexed { idx, f ->
                        val isSel = f.id == selectedFilterId
                        val radius = (if (isSel) 11.5.dp else 9.dp).toPx()
                        val nx = fracToX(freqToFrac(f.freqHz)).coerceIn(radius + 2f, size.width - radius - 2f)
                        val ny = dbToY(
                            if (f.type == PeqFilterType.HIGH_PASS || f.type == PeqFilterType.LOW_PASS) 0f
                            else f.gainDb
                        ).coerceIn(padTopPx + radius, padTopPx + plotH - radius)
                        val nodeColor = when {
                            !f.enabled -> onSurface.copy(alpha = 0.32f)
                            isSel -> leftColor
                            else -> leftColor.copy(alpha = 0.78f * activeAlpha)
                        }
                        if (isSel) {
                            drawCircle(
                                color = leftColor.copy(alpha = 0.24f),
                                radius = radius + 5.dp.toPx(),
                                center = Offset(nx, ny)
                            )
                        }
                        drawCircle(
                            color = nodeColor,
                            radius = radius,
                            center = Offset(nx, ny)
                        )
                        drawCircle(
                            color = surfaceBg,
                            radius = radius,
                            center = Offset(nx, ny),
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                        drawContext.canvas.nativeCanvas.drawText(
                            "${idx + 1}",
                            nx,
                            ny + nodeTextPx * 0.36f,
                            nodePaint
                        )
                    }
                }
            }

            // Floating HUD badge while dragging or drawing
            touchHudText?.let { hud ->
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = 10.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = surfaceContainerHigh.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, leftColor.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = hud,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = onSurface
                    )
                }
            }
        }
    }
}
