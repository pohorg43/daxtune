package com.daxtune.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daxtune.core.model.ComplexEqEditMode
import com.daxtune.core.model.ComplexEqEngine
import com.daxtune.core.model.PeqChannel
import com.daxtune.core.model.PeqFilter
import com.daxtune.core.model.PeqFilterType
import com.daxtune.ui.components.rememberDaxHaptics
import com.daxtune.ui.theme.DaxTextStyles
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.roundToInt

/** Symmetric PEQ Y-axis steps (dB) stepped through by [rememberAdaptiveAxisBound]. */
private val AXIS_STEPS = listOf(12f, 18f, 24f)

/** Sentinel letting callers omit [ComplexEqEditorCanvas]'s right-channel override. */
val ComplexEqUnspecifiedColor: Color = Color.Unspecified

/**
 * Fixed right-channel color, independent of the (possibly dynamic) theme palette so
 * L/R stay visually distinct on any wallpaper-derived scheme.
 */
val ComplexEqRightDark: Color = Color(0xFFFFB47A)

val ComplexEqRightLight: Color = Color(0xFFD96B27)

/**
 * Shared right-channel color for the ComplexEq legend (ComplexEqSection) and canvas:
 * pass `rightChannelColor = rememberComplexEqRightColor()` to the canvas, or read it
 * directly for the legend dot. Honors an explicit [override] (e.g. a future settings
 * picker) and otherwise falls back to the fixed dark/light pair.
 */
@Composable
fun rememberComplexEqRightColor(override: Color = Color.Unspecified): Color = when {
    override != Color.Unspecified -> override
    MaterialTheme.colorScheme.surface.luminance() < 0.5f -> ComplexEqRightDark
    else -> ComplexEqRightLight
}

/** Normalizes -0.0 / tiny negatives to 0f so HUD text never renders "-0.0". */
internal fun formatDbSigned(v: Float): String {
    val normalized = if (abs(v) < 0.05f) 0f else v
    return "%+.1f".format(java.util.Locale.US, normalized)
}

/**
 * Interactive Material 3 Expressive 77-bin Hybrid-QMF Complex Equalizer canvas.
 * Supports:
 * - PARAMETRIC mode: drag numbered PEQ filter nodes directly on the log-frequency curve (X=Hz, Y=dB),
 *   showing both the active filter's individual response and the exact compiled 77-bin L/R response.
 * - DRAW mode: finger-sculpt directly across all 77 QMF bins with smooth cross-bin interpolation.
 * - Optional phase overlay (-180..+180 deg) and OEM reference curve overlay.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
    modifier: Modifier = Modifier,
    rightChannelColor: Color = ComplexEqUnspecifiedColor,
    legendRangeText: String? = null,
    isClipping: Boolean = false,
    oemRightDb: List<Float> = emptyList()
) {
    val haptics = rememberDaxHaptics()
    val currentHaptics by rememberUpdatedState(haptics)
    val density = LocalDensity.current

    val minFreq = 20.0
    val maxFreq = 20000.0
    val minLog = ln(minFreq)
    val maxLog = ln(maxFreq)
    val logSpan = maxLog - minLog

    // Determine symmetric Y axis bound with clean steps
    val peakAbs = remember(leftDb, rightDb, filters, mode) {
        var m = 6f
        for (v in leftDb) m = maxOf(m, abs(v))
        for (v in rightDb) m = maxOf(m, abs(v))
        if (mode == ComplexEqEditMode.PARAMETRIC) {
            for (f in filters) if (f.enabled) m = maxOf(m, abs(f.gainDb))
        }
        m
    }
    // Shared adaptive-axis helper owns the target step + animation (expand
    // above upper minus margin, shrink below lower minus margin only while
    // inactive), replacing the local 12/18/24 hysteresis/animate block.
    var isGestureActive by remember { mutableStateOf(false) }
    val axisState = rememberAdaptiveAxisBound(
        peakValue = peakAbs,
        steps = AXIS_STEPS,
        isGestureActive = isGestureActive,
        label = "chartAxis"
    )
    val targetAxisBound = axisState.targetBound
    // Direct State handle: Canvas reads .value in the draw phase only; no
    // composition-time subscription to the animated bound.
    val animatedAxisBoundState: State<Float> = axisState.animatedBoundState
    val activeMixState: State<Float> = rememberChartEnabledMixState(enabled, "ceqActiveMix")

    val currentMode by rememberUpdatedState(mode)
    val currentFilters by rememberUpdatedState(filters)
    val currentSelectedId by rememberUpdatedState(selectedFilterId)
    val currentLocked by rememberUpdatedState(isLocked)
    // Gesture reads the latest animated bound each movement via a
    // rememberUpdatedState wrapper over the State handle (State, not Float,
    // so pointerInput never restarts and never subscribes to the value).
    val currentDrawAxisBound by rememberUpdatedState(animatedAxisBoundState)
    val currentOnSelect by rememberUpdatedState(onSelectFilter)
    val currentOnDragFilter by rememberUpdatedState(onDragFilter)
    val currentOnDrawStroke by rememberUpdatedState(onDrawStroke)
    val currentOemLeftDb by rememberUpdatedState(oemLeftDb)
    val currentOemRightDb by rememberUpdatedState(oemRightDb)

    var touchHudText by remember { mutableStateOf<String?>(null) }
    var cursorXFrac by remember { mutableStateOf<Float?>(null) }

    val leftColor = MaterialTheme.colorScheme.primary
    val rightColor = rememberComplexEqRightColor(rightChannelColor)
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLowest
    val onPrimary = MaterialTheme.colorScheme.onPrimary

    val padLeftPx = with(density) { DaxChartTokens.PlotLeftWithYAxis.toPx() }
    val padRightPx = with(density) { DaxChartTokens.PlotRightPad.toPx() }
    // Fixed HUD strip at the top: plot (grid/path/fill/node) stays strictly
    // below this pad; only the TopEnd HUD floats in it (labels stay outside).
    val padTopPx = with(density) { DaxChartTokens.PlotTopWithHud.toPx() }
    val padBottomPx = with(density) { DaxChartTokens.PlotBottomWithXAxis.toPx() }
    val nodeHitRadiusPx = with(density) { 28.dp.toPx() }
    val oemColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.48f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f)
    val zeroColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val errorColor = MaterialTheme.colorScheme.error
    // Reusable path scratch (8): OEM, selected contour, selected fill,
    // phase L, phase R, curve L, fill L, curve R. Rewound per frame.
    val oemPath = remember { Path() }
    val selectedContourPath = remember { Path() }
    val selectedFillPath = remember { Path() }
    val phasePathL = remember { Path() }
    val phasePathR = remember { Path() }
    val curvePathL = remember { Path() }
    val fillPathL = remember { Path() }
    val curvePathR = remember { Path() }
    // Fill brush is built in drawWithCache (below) from normalized 0..1
    // offsets, so it is allocated only on size/palette change - never per frame.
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

    val textMeasurer = rememberTextMeasurer()
    val axisLabelStyle = rememberChartAxisLabelStyle()
    val nodeLabelStyle = remember(onPrimary) {
        DaxTextStyles.numericLabelLargeBold.copy(
            color = onPrimary,
            fontSize = 10.sp,
            lineHeight = TextUnit.Unspecified,
            letterSpacing = TextUnit.Unspecified
        )
    }
    // Numeral tint kept readable on its node fill: onPrimary (tuned for primary)
    // is too low-contrast on the peach/orange right fill, so use near-black
    // there; other channels keep following onPrimary.
    val nodeLabelStyleRight = remember {
        DaxTextStyles.numericLabelLargeBold.copy(
            color = Color(0xFF201304),
            fontSize = 10.sp,
            lineHeight = TextUnit.Unspecified,
            letterSpacing = TextUnit.Unspecified
        )
    }
    val freqLabelLayouts = remember(textMeasurer, axisLabelStyle, freqTicks) {
        freqTicks.map { (hz, label) ->
            hz to textMeasurer.measure(text = label, style = axisLabelStyle)
        }
    }
    // Keyed to the helper's target step only: labels swap once, discretely,
    // with no per-frame re-measure while the animated bound catches up.
    val dbLabelLayouts = remember(textMeasurer, axisLabelStyle, targetAxisBound) {
        listOf(targetAxisBound, targetAxisBound / 2f, 0f, -targetAxisBound / 2f, -targetAxisBound).map { db ->
            val label = when {
                abs(db) < 0.01f -> "0"
                db > 0f -> "+${db.roundToInt()}"
                else -> "${db.roundToInt()}"
            }
            db to textMeasurer.measure(text = label, style = axisLabelStyle)
        }
    }
    val nodeLabelLayouts = remember(textMeasurer, nodeLabelStyle, filters.size) {
        List(filters.size) { index ->
            textMeasurer.measure(text = "${index + 1}", style = nodeLabelStyle)
        }
    }
    val nodeLabelLayoutsRight = remember(textMeasurer, nodeLabelStyleRight, filters.size) {
        List(filters.size) { index ->
            textMeasurer.measure(text = "${index + 1}", style = nodeLabelStyleRight)
        }
    }

    // Check if L and R curves meaningfully differ so we don't double-draw identical lines
    val channelsDiffer = remember(leftDb, rightDb) {
        leftDb.size == rightDb.size && leftDb.indices.any { abs(leftDb[it] - rightDb[it]) > 0.15f }
    }

    // OEM base (flat 0 dB when no overlay) interpolated on the QMF grid; the
    // per-channel array drives node Y, the selected preview and drag hit-tests.
    // RIGHT falls back to the left OEM curve when no right curve is supplied.
    fun baseDbAtFreq(freqHz: Float, channel: PeqChannel): Float {
        val arr = when (channel) {
            PeqChannel.RIGHT -> if (oemRightDb.size == ComplexEqEngine.BIN_COUNT) oemRightDb else oemLeftDb
            PeqChannel.LEFT, PeqChannel.BOTH -> oemLeftDb
        }
        if (arr.size != ComplexEqEngine.BIN_COUNT) return 0f
        val qmf = ComplexEqEngine.QMF_FREQS_HZ
        if (freqHz <= qmf[0]) return arr[0]
        if (freqHz >= qmf[qmf.lastIndex]) return arr[arr.lastIndex]
        for (i in 1 until qmf.size) {
            if (freqHz <= qmf[i]) {
                val lo = qmf[i - 1].toDouble()
                val hi = qmf[i].toDouble()
                if (hi <= lo) return arr[i]
                val t = ((freqHz.toDouble() - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f)
                return arr[i - 1] + (arr[i] - arr[i - 1]) * t
            }
        }
        return arr[arr.lastIndex]
    }

    fun PeqFilter.nodeDb(): Float = baseDbAtFreq(freqHz, channel) +
        if (type == PeqFilterType.HIGH_PASS || type == PeqFilterType.LOW_PASS) 0f else gainDb

    // Precompute selected filter preview (72 log-spaced points): draw the total
    // contour (base + filter) and fill only between base and total.
    val selectedFilter = remember(filters, selectedFilterId) {
        filters.firstOrNull { it.id == selectedFilterId }
    }
    val selectedFilterCurve = remember(selectedFilter, mode, oemLeftDb, oemRightDb) {
        if (mode != ComplexEqEditMode.PARAMETRIC || selectedFilter == null || !selectedFilter.enabled) {
            emptyList()
        } else {
            val samples = 72
            List(samples) { i ->
                val frac = i.toDouble() / (samples - 1)
                val fHz = exp(minLog + frac * logSpan).toFloat()
                val baseDb = baseDbAtFreq(fHz, selectedFilter.channel)
                val totalDb = baseDb + ComplexEqEngine.evalFilterMagnitudeDb(selectedFilter, fHz.toDouble())
                Triple(frac.toFloat(), baseDb, totalDb)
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

    DaxChartSurface(
        isLocked = isLocked,
        modifier = modifier
            .fillMaxWidth()
            .height(236.dp)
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

                            // Gesture reads the latest OEM arrays so node Y / hit-tests
                            // track the overlay even if it swaps mid-gesture.
                            fun baseDbTouch(freqHz: Float, channel: PeqChannel): Float {
                                val left = currentOemLeftDb
                                val right = currentOemRightDb
                                val arr = when (channel) {
                                    PeqChannel.RIGHT ->
                                        if (right.size == ComplexEqEngine.BIN_COUNT) right else left
                                    PeqChannel.LEFT, PeqChannel.BOTH -> left
                                }
                                if (arr.size != ComplexEqEngine.BIN_COUNT) return 0f
                                val qmf = ComplexEqEngine.QMF_FREQS_HZ
                                if (freqHz <= qmf[0]) return arr[0]
                                if (freqHz >= qmf[qmf.lastIndex]) return arr[arr.lastIndex]
                                for (i in 1 until qmf.size) {
                                    if (freqHz <= qmf[i]) {
                                        val lo = qmf[i - 1].toDouble()
                                        val hi = qmf[i].toDouble()
                                        if (hi <= lo) return arr[i]
                                        val t = ((freqHz.toDouble() - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f)
                                        return arr[i - 1] + (arr[i] - arr[i - 1]) * t
                                    }
                                }
                                return arr[arr.lastIndex]
                            }

                            fun PeqFilter.nodeDbTouch(): Float = baseDbTouch(freqHz, channel) +
                                if (type == PeqFilterType.HIGH_PASS || type == PeqFilterType.LOW_PASS) 0f else gainDb

                            // Read the latest animated bound on every touch so the node
                            // follows the on-screen scale while it is still animating.
                            fun axisNow(): Float = currentDrawAxisBound.value
                            fun xToFrac(px: Float): Float = ((px - padLeftPx) / plotW).coerceIn(0f, 1f)
                            fun yToDb(py: Float): Float {
                                val axis = axisNow()
                                val norm = ((py - padTopPx) / plotH).coerceIn(0f, 1f)
                                return ((1f - 2f * norm) * axis)
                                    .coerceIn(ComplexEqEngine.MIN_GAIN_DB, ComplexEqEngine.MAX_GAIN_DB)
                            }
                            fun fracToX(f: Float): Float = padLeftPx + f * plotW
                            fun dbToY(db: Float): Float {
                                val axis = axisNow()
                                return padTopPx + ((axis - db.coerceIn(-axis, axis)) / (2f * axis)) * plotH
                            }

                            if (currentMode == ComplexEqEditMode.PARAMETRIC) {
                                // Find nearest PEQ node within hit radius
                                var hitFilter: PeqFilter? = null
                                var bestDist = nodeHitRadiusPx
                                for (f in currentFilters) {
                                    val nx = fracToX(freqToFrac(f.freqHz))
                                    val ny = dbToY(f.nodeDbTouch())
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
                                    currentHaptics.tick()
                                    isGestureActive = true
                                    try {
                                        var lastFreq = hitFilter.freqHz
                                        var lastGain = hitFilter.gainDb
                                        // Incremental accumulator: each event adds only the
                                        // position delta since the previous event, scaled
                                        // by the *current* animated axis. A stationary
                                        // pointer therefore cannot move the value when the
                                        // axis animates mid-gesture.
                                        val isShelf = hitFilter.type == PeqFilterType.HIGH_PASS ||
                                            hitFilter.type == PeqFilterType.LOW_PASS
                                        var gainAccum = hitFilter.gainDb
                                        var prevY = down.position.y

                                        while (true) {
                                            val ev = awaitPointerEvent()
                                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                            val xFrac = xToFrac(ch.position.x)
                                            val newFreq = fracToFreq(xFrac)
                                            val dyPx = ch.position.y - prevY
                                            prevY = ch.position.y
                                            val axis = axisNow().coerceAtLeast(0.01f)
                                            val deltaDb = -(dyPx / plotH) * (2f * axis)
                                            gainAccum = (gainAccum + deltaDb)
                                                .coerceIn(ComplexEqEngine.MIN_GAIN_DB, ComplexEqEngine.MAX_GAIN_DB)
                                            val snappedDb = when {
                                                isShelf -> hitFilter.gainDb
                                                abs(gainAccum) < 0.35f -> 0f
                                                else -> (gainAccum * 10f).roundToInt() / 10f
                                            }
                                            lastFreq = newFreq
                                            lastGain = snappedDb
                                            cursorXFrac = xFrac
                                            touchHudText = "${formatFreqShort(newFreq)} · ${formatDbSigned(snappedDb)} dB"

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
                                    } finally {
                                        touchHudText = null
                                        cursorXFrac = null
                                        isGestureActive = false
                                    }
                                }
                            } else {
                                if (currentLocked) return@awaitEachGesture
                                // DRAW mode: direct 77-bin sculpt with linear interpolation across fast swipes
                                down.consume()
                                currentHaptics.tick()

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

                                isGestureActive = true
                                try {
                                    var prevXf = xToFrac(down.position.x)
                                    // Incremental accumulator seeded once at touch-down;
                                    // only per-event dy (scaled by the current axis)
                                    // moves the paint gain, so a stationary finger
                                    // cannot change gain when the axis animates.
                                    var drawAccumDb = yToDb(down.position.y)
                                    var prevDb = if (abs(drawAccumDb) < 0.3f) 0f else drawAccumDb
                                    var prevYpx = down.position.y
                                    cursorXFrac = prevXf
                                    touchHudText = "${formatFreqShort(fracToFreq(prevXf))} · ${formatDbSigned(prevDb)} dB"
                                    emitRange(prevXf, prevDb, prevXf, prevDb, false)

                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        val curXf = xToFrac(ch.position.x)
                                        val dyPx = ch.position.y - prevYpx
                                        prevYpx = ch.position.y
                                        val axisNowDraw = axisNow().coerceAtLeast(0.01f)
                                        drawAccumDb = (drawAccumDb + (-(dyPx / plotH) * (2f * axisNowDraw)))
                                            .coerceIn(ComplexEqEngine.MIN_GAIN_DB, ComplexEqEngine.MAX_GAIN_DB)
                                        val curDb = if (abs(drawAccumDb) < 0.3f) 0f else drawAccumDb
                                        cursorXFrac = curXf
                                        touchHudText = "${formatFreqShort(fracToFreq(curXf))} · ${formatDbSigned(curDb)} dB"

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
                                } finally {
                                    touchHudText = null
                                    cursorXFrac = null
                                    isGestureActive = false
                                }
                            }
                        }
                    }
                    .drawWithCache {
                        val plotTopPx = padTopPx
                        val plotBottomPx = (size.height - padBottomPx).coerceAtLeast(plotTopPx + 1f)
                        val chartFillBrush = Brush.verticalGradient(
                            colors = listOf(
                                leftColor.copy(alpha = 0.22f),
                                leftColor.copy(alpha = 0.03f)
                            ),
                            startY = plotTopPx, endY = plotBottomPx
                        )
                        val chartFillBrushDisabled = Brush.verticalGradient(
                            colors = listOf(
                                onSurfaceVariant.copy(alpha = 0.22f),
                                onSurfaceVariant.copy(alpha = 0.03f)
                            ),
                            startY = plotTopPx, endY = plotBottomPx
                        )
                        onDrawBehind {
                val plotW = (size.width - padLeftPx - padRightPx).coerceAtLeast(1f)
                val plotH = (size.height - padTopPx - padBottomPx).coerceAtLeast(1f)
                val axis = animatedAxisBoundState.value
                val activeMix = activeMixState.value
                val overallAlpha = 0.45f + 0.55f * activeMix
                val grayLeft = lerp(onSurfaceVariant, leftColor, activeMix)
                val grayRight = lerp(onSurfaceVariant, rightColor, activeMix)
                val phaseColor = lerp(
                    onSurfaceVariant,
                    secondaryColor,
                    activeMix
                ).copy(alpha = 0.65f * overallAlpha)
                val brushAlpha = overallAlpha

                fun fracToX(f: Float): Float = padLeftPx + f * plotW
                fun dbToY(db: Float): Float = padTopPx + ((axis - db.coerceIn(-axis, axis)) / (2f * axis)) * plotH
                fun phaseToY(deg: Float): Float = padTopPx + ((180f - deg.coerceIn(-180f, 180f)) / 360f) * plotH
                val zeroY = dbToY(0f)
                // Clip grid and curves to the plot; nodes and labels draw outside it.
                clipRect(left = padLeftPx, right = padLeftPx + plotW, top = padTopPx, bottom = padTopPx + plotH) {

                // Horizontal dB grid (geometry uses the animated bound; label
                // content/height is keyed to the target bound only).
                for ((db, _) in dbLabelLayouts) {
                    val y = dbToY(db)
                    val isZero = abs(db) < 0.01f
                    drawLine(
                        color = if (isZero) zeroColor else gridColor,
                        start = Offset(padLeftPx, y),
                        end = Offset(padLeftPx + plotW, y),
                        strokeWidth = if (isZero) 1.5.dp.toPx() else 0.8.dp.toPx(),
                        pathEffect = if (isZero) null else gridDash
                    )
                }

                // Vertical log-frequency grid (labels below stay outside the clip)
                for ((hz, _) in freqLabelLayouts) {
                    val x = fracToX(freqToFrac(hz))
                    drawLine(
                        color = gridColor,
                        start = Offset(x, padTopPx),
                        end = Offset(x, padTopPx + plotH),
                        strokeWidth = 0.8.dp.toPx()
                    )
                }

                // Helper to draw 77-bin curve edge-to-edge into a reusable Path
                fun build77Path(values: List<Float>, mapY: (Float) -> Float, target: Path): Path {
                    target.rewind()
                    if (values.isEmpty()) return target
                    target.moveTo(padLeftPx, mapY(values[0]))
                    for (i in values.indices) {
                        val x = fracToX(binXFracs[i])
                        val y = mapY(values[i])
                        target.lineTo(x, y)
                    }
                    target.lineTo(padLeftPx + plotW, mapY(values.last()))
                    return target
                }

                // 1. Optional OEM base reference (dashed)
                if (oemLeftDb.size == ComplexEqEngine.BIN_COUNT && oemLeftDb.any { abs(it) > 0.15f }) {
                    build77Path(oemLeftDb, ::dbToY, oemPath)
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

                // 2. Selected filter preview (Parametric mode): contour at total
                // (base + filter), fill only between base and total, tinted by channel.
                if (selectedFilterCurve.size >= 2) {
                    val chanColor = if (selectedFilter?.channel == PeqChannel.RIGHT) grayRight else grayLeft
                    val fPath = selectedContourPath.apply { rewind() }
                    val fillPath = selectedFillPath.apply { rewind() }
                    selectedFilterCurve.forEachIndexed { idx, (xf, baseDb, totalDb) ->
                        val x = fracToX(xf)
                        val yTotal = dbToY(totalDb)
                        if (idx == 0) {
                            fPath.moveTo(x, yTotal)
                            fillPath.moveTo(x, yTotal)
                        } else {
                            fPath.lineTo(x, yTotal)
                            fillPath.lineTo(x, yTotal)
                        }
                    }
                    for (idx in selectedFilterCurve.lastIndex downTo 0) {
                        val (xf, baseDb) = selectedFilterCurve[idx]
                        fillPath.lineTo(fracToX(xf), dbToY(baseDb))
                    }
                    fillPath.close()
                    drawPath(path = fillPath, color = chanColor.copy(alpha = 0.14f * overallAlpha))
                    drawPath(
                        path = fPath,
                        color = chanColor.copy(alpha = 0.65f * overallAlpha),
                        style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                // 3. Optional Phase curve (-180..+180 deg)
                if (showPhase && leftPhaseDeg.size == ComplexEqEngine.BIN_COUNT) {
                    build77Path(leftPhaseDeg, ::phaseToY, phasePathL)
                    drawPath(
                        path = phasePathL,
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
                        build77Path(rightPhaseDeg, ::phaseToY, phasePathR)
                        drawPath(
                            path = phasePathR,
                            color = grayRight.copy(alpha = 0.55f * overallAlpha),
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
                    build77Path(leftDb, ::dbToY, curvePathL)
                    val fillL = fillPathL.apply {
                        rewind()
                        addPath(curvePathL)
                        lineTo(padLeftPx + plotW, zeroY)
                        lineTo(padLeftPx, zeroY)
                        close()
                    }
                    drawPath(path = fillL, brush = chartFillBrushDisabled, alpha = brushAlpha * (1f - activeMix))
                    drawPath(path = fillL, brush = chartFillBrush, alpha = brushAlpha * activeMix)
                    drawPath(
                        path = curvePathL,
                        color = grayLeft.copy(alpha = overallAlpha),
                        style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                if (channelsDiffer && rightDb.size >= 2) {
                    build77Path(rightDb, ::dbToY, curvePathR)
                    drawPath(
                        path = curvePathR,
                        color = grayRight.copy(alpha = overallAlpha),
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                // 5. Active vertical cursor line during touch gesture
                cursorXFrac?.let { cx ->
                    val x = fracToX(cx)
                    drawLine(
                        color = grayLeft.copy(alpha = 0.45f * overallAlpha),
                        start = Offset(x, padTopPx),
                        end = Offset(x, padTopPx + plotH),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                } // clipRect(plot)
                // 6. Draggable numbered filter nodes (Parametric mode)
                if (mode == ComplexEqEditMode.PARAMETRIC) {
                    filters.forEachIndexed { idx, f ->
                        val isSel = f.id == selectedFilterId
                        val radius = (if (isSel) 11.5.dp else 9.dp).toPx()
                        val nx = fracToX(freqToFrac(f.freqHz)).coerceIn(radius + 2f, size.width - radius - 2f)
                        val ny = dbToY(f.nodeDb())
                            .coerceIn(padTopPx + radius, padTopPx + plotH - radius)
                        val isRight = f.channel == PeqChannel.RIGHT
                        val chanColor = if (isRight) grayRight else grayLeft
                        // Per-filter disable adds its own gray/alpha on top of the overall mix.
                        val effColor = if (f.enabled) chanColor
                            else lerp(onSurfaceVariant, chanColor, 0.5f * activeMix)
                        val effAlpha = when {
                            !f.enabled -> 0.32f * overallAlpha
                            isSel -> overallAlpha
                            else -> 0.78f * overallAlpha
                        }
                        val labelColor = if (isRight) Color(0xFF201304) else onPrimary
                        val effContent = if (!f.enabled) {
                            lerp(labelColor, onSurfaceVariant, 0.5f)
                        } else {
                            labelColor
                        }
                        val nodeLabelLayout = if (isRight)
                            nodeLabelLayoutsRight[idx] else nodeLabelLayouts[idx]
                        drawDaxChartNode(
                            center = Offset(nx, ny),
                            fillColor = effColor,
                            surfaceBg = surfaceBg,
                            contentColor = effContent,
                            radiusPx = radius,
                            isSelected = isSel,
                            isDragging = isSel && isGestureActive,
                            alpha = effAlpha,
                            labelLayout = nodeLabelLayout
                        )
                    }
                }


                // Axis labels draw outside the plot clip (below the HUD pad / at
                // the left/bottom edges); grid geometry above uses the animated
                // bound, label content/height keys to the target bound only.
                for ((db, labelLayout) in dbLabelLayouts) {
                    val y = dbToY(db)
                    val labelY = when {
                        db > 0f -> (y + 3.dp.toPx()).coerceAtLeast(padTopPx)
                        db < 0f -> y - 3.dp.toPx() - labelLayout.size.height.toFloat()
                        else -> y - labelLayout.size.height.toFloat() * 0.5f
                    }
                    drawText(
                        textLayoutResult = labelLayout,
                        topLeft = Offset(8.dp.toPx(), labelY)
                    )
                }
                for ((hz, labelLayout) in freqLabelLayouts) {
                    val x = fracToX(freqToFrac(hz))
                    drawText(
                        textLayoutResult = labelLayout,
                        topLeft = Offset(
                            (x - labelLayout.size.width * 0.5f)
                                .coerceIn(4.dp.toPx(), size.width - 4.dp.toPx() - labelLayout.size.width),
                            size.height - 5.dp.toPx() - labelLayout.firstBaseline
                        )
                    )
                }
                        } // onDrawBehind
                    } // drawWithCache
            , onDraw = {})

            // Floating HUD badge while dragging or drawing; compact L/R legend otherwise.
            // Animated mix is read inside the HUD helpers, not by this Box.
            val hudText = touchHudText
            val hudModifier = Modifier
                .align(Alignment.TopEnd)
                .padding(
                    top = DaxChartTokens.HudTopPadding,
                    end = DaxChartTokens.HudEndPadding
                )
            if (hudText != null) {
                ComplexEqDragHud(
                    hudText = hudText,
                    activeMixState = activeMixState,
                    onSurfaceVariant = onSurfaceVariant,
                    leftColor = leftColor,
                    modifier = hudModifier
                )
            } else if (legendRangeText != null) {
                ComplexEqLegendHud(
                    legendRangeText = legendRangeText,
                    isClipping = isClipping,
                    activeMixState = activeMixState,
                    onSurfaceVariant = onSurfaceVariant,
                    leftColor = leftColor,
                    rightColor = rightColor,
                    errorColor = errorColor,
                    modifier = hudModifier
                )
            }
        }
    }
}

/** Drag HUD: animated mix read stays inside this composable's scope. */
@Composable
private fun ComplexEqDragHud(
    hudText: String,
    activeMixState: State<Float>,
    onSurfaceVariant: Color,
    leftColor: Color,
    modifier: Modifier = Modifier
) {
    val hudGrayLeft = lerp(onSurfaceVariant, leftColor, activeMixState.value)
    DaxChartHud(modifier = modifier) {
        DaxChartHudDot(color = hudGrayLeft)
        DaxChartHudText(text = hudText)
    }
}

/** Legend HUD: animated mix read stays inside this composable's scope. */
@Composable
private fun ComplexEqLegendHud(
    legendRangeText: String,
    isClipping: Boolean,
    activeMixState: State<Float>,
    onSurfaceVariant: Color,
    leftColor: Color,
    rightColor: Color,
    errorColor: Color,
    modifier: Modifier = Modifier
) {
    val hudActiveMix = activeMixState.value
    val hudGrayLeft = lerp(onSurfaceVariant, leftColor, hudActiveMix)
    val hudGrayRight = lerp(onSurfaceVariant, rightColor, hudActiveMix)
    DaxChartHud(modifier = modifier) {
        DaxChartHudDot(color = hudGrayLeft)
        DaxChartHudText(text = "L")
        DaxChartHudDot(color = hudGrayRight)
        DaxChartHudText(text = "R")
        DaxChartHudText(
            text = legendRangeText,
            color = if (isClipping) errorColor else onSurfaceVariant
        )
    }
}
