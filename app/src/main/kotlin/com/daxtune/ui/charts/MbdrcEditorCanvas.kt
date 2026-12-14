package com.daxtune.ui.charts

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daxtune.R
import com.daxtune.core.model.BassMbdrcBand
import com.daxtune.core.model.DaxScale
import com.daxtune.ui.components.rememberDaxHaptics
import com.daxtune.ui.theme.DaxTextStyles
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private val MbdrcFrequencyLabels = listOf("47", "141", "234", "328", "469", "656", "844", "1k")
internal const val MBDRC_STEP_RAW = 8
internal const val MBDRC_MIN_THRESHOLD_RAW = -1600
internal const val MBDRC_MAX_THRESHOLD_RAW = 0
internal const val MBDRC_MIN_GAIN_RAW = -480
internal const val MBDRC_MAX_GAIN_RAW = 480

/** Symmetric main-graph Y-axis steps (dB) for [rememberAdaptiveAxisBound]. */
private val MBDRC_AXIS_STEPS = listOf(12f, 18f, 30f)

/** Raw units per dB (DaxScale raw = dB*16): maps an adaptive dB bound to raw extremes. */
private const val MBDRC_RAW_PER_DB = 16f

private data class MbdrcGraphBounds(
    val left: Float,
    val right: Float,
    val top: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(1f)
    val height: Float get() = (bottom - top).coerceAtLeast(1f)
}

@Composable
internal fun MbdrcOverviewCanvas(
    workingBands: List<BassMbdrcBand>,
    safeIndex: Int,
    enabled: Boolean,
    locked: Boolean,
    onBandSelected: (Int) -> Unit,
    onBandChanged: (Int, BassMbdrcBand) -> Unit
) {
    val haptics = rememberDaxHaptics()
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    var overviewDraggingBand by remember { mutableIntStateOf(-1) }

    val latestBands by rememberUpdatedState(workingBands)
    val latestLocked by rememberUpdatedState(locked)
    val latestOnSelectBand by rememberUpdatedState(onBandSelected)
    val latestOnBandChanged by rememberUpdatedState(onBandChanged)
    val latestHaptics by rememberUpdatedState(haptics)

    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val chartBackground = MaterialTheme.colorScheme.surfaceContainerLowest
    val axisTextStyle = rememberChartAxisLabelStyle()
    val selectedFrequencyTextStyle = remember(axisTextStyle, primary) {
        axisTextStyle.copy(color = primary, fontWeight = FontWeight.SemiBold)
    }
    val frequencyLayouts = remember(textMeasurer, axisTextStyle) {
        MbdrcFrequencyLabels.map { textMeasurer.measure(it, axisTextStyle) }
    }
    val selectedFrequencyLayouts = remember(textMeasurer, selectedFrequencyTextStyle) {
        MbdrcFrequencyLabels.map { textMeasurer.measure(it, selectedFrequencyTextStyle) }
    }
    val overallMixState: State<Float> = rememberChartEnabledMixState(enabled, "mbdrcOverallMix")
    // Per-band overview mixes (0..1 by enabled); each is its own animation
    // handle, read only in the overview draw (multiplied by overallMix there).
    val overviewBandMix0: State<Float> = rememberChartEnabledMixState(workingBands.getOrNull(0)?.enabled == true, "mbdrcOverviewMix0")
    val overviewBandMix1: State<Float> = rememberChartEnabledMixState(workingBands.getOrNull(1)?.enabled == true, "mbdrcOverviewMix1")
    val overviewBandMix2: State<Float> = rememberChartEnabledMixState(workingBands.getOrNull(2)?.enabled == true, "mbdrcOverviewMix2")
    val overviewBandMix3: State<Float> = rememberChartEnabledMixState(workingBands.getOrNull(3)?.enabled == true, "mbdrcOverviewMix3")
    val overviewBandMix4: State<Float> = rememberChartEnabledMixState(workingBands.getOrNull(4)?.enabled == true, "mbdrcOverviewMix4")
    val overviewBandMix5: State<Float> = rememberChartEnabledMixState(workingBands.getOrNull(5)?.enabled == true, "mbdrcOverviewMix5")
    val overviewBandMix6: State<Float> = rememberChartEnabledMixState(workingBands.getOrNull(6)?.enabled == true, "mbdrcOverviewMix6")
    val overviewBandMix7: State<Float> = rememberChartEnabledMixState(workingBands.getOrNull(7)?.enabled == true, "mbdrcOverviewMix7")
    val overviewBandMixStates: List<State<Float>> = remember(overviewBandMix0, overviewBandMix1, overviewBandMix2, overviewBandMix3, overviewBandMix4, overviewBandMix5, overviewBandMix6, overviewBandMix7) {
        listOf(overviewBandMix0, overviewBandMix1, overviewBandMix2, overviewBandMix3, overviewBandMix4, overviewBandMix5, overviewBandMix6, overviewBandMix7)
    }
    val overviewDotScaleState: State<Float> = rememberCouiFaderDotScaleState(overviewDraggingBand >= 0)
    val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }
    val overviewHitRadius = with(density) { 28.dp.toPx() }

    DaxChartSurface(
        isLocked = locked,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
          Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val bands = latestBands
                        if (bands.isEmpty()) return@awaitEachGesture
                        val width = size.width.toFloat()
                        val height = size.height.toFloat()
                         val sidePad = with(density) { 12.dp.toPx() }
                         val colW = (width - sidePad * 2f) / 8f
                          val top = with(density) { 7.dp.toPx() }
                          val bottom = height - with(density) { 22.dp.toPx() }
                         val faderRadius = with(density) { CouiChartFaderTokens.TrackWidth.toPx() / 2f }
                          val centerFor = { index: Int -> sidePad + colW * (index + 0.5f) }
                        var nearestIndex = 0
                        var nearestX = Float.MAX_VALUE
                        bands.indices.forEach { index ->
                            val distance = abs(centerFor(index) - down.position.x)
                             if (distance < nearestX) {
                                  nearestX = distance
                                  nearestIndex = index
                              }
                         }
                         val initial = bands[nearestIndex]
                         val yForRaw = { raw: Float ->
                             valueToFaderY(raw, -480f, 480f, top, bottom, faderRadius)
                         }
                         val zeroY = yForRaw(0f)
                         val dotRaw = initial.postGainRaw.coerceIn(-480, 480)
                         val dotY = yForRaw(dotRaw.toFloat())
                           val columnHitRadius = maxOf(overviewHitRadius, colW * 0.5f)
                         val nearVisual = nearestX <= columnHitRadius &&
                             down.position.y in (minOf(zeroY, dotY) - overviewHitRadius)..(maxOf(zeroY, dotY) + overviewHitRadius)
                         if (nearestX > columnHitRadius || !nearVisual) return@awaitEachGesture

                         if (!latestLocked) {
                             down.consume()
                             overviewDraggingBand = nearestIndex
                         }
                           var moved = false
                           var lastPost = initial.postGainRaw
                           var postAccum = initial.postGainRaw.toFloat()
                           val startY = down.position.y
                           // prevY stays at the touch-down position until the
                           // move threshold is crossed, so the pre-threshold
                           // travel is not dropped on the first drag event.
                           var prevY = down.position.y
                           try {
                               while (true) {
                                   val event = awaitPointerEvent()
                                   val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                   if (!change.pressed) {
                                       if (!moved) {
                                           latestHaptics.tick()
                                           latestOnSelectBand(nearestIndex)
                                       }
                                       break
                                   }
                                   val totalDy = change.position.y - startY
                                   if (abs(totalDy) > with(density) { 3.dp.toPx() }) moved = true
                                   if (moved && !latestLocked) {
                                       change.consume()
                                       // Incremental: only the delta since the
                                       // previous event moves the fader; dragging
                                       // up (negative dy) raises the gain.
                                       val dyPx = change.position.y - prevY
                                       prevY = change.position.y
                                       val rawSpan = (bottom - top).coerceAtLeast(1f)
                                       val rawPerPx = 960f / rawSpan
                                       postAccum = (postAccum - dyPx * rawPerPx)
                                           .coerceIn(MBDRC_MIN_GAIN_RAW.toFloat(), MBDRC_MAX_GAIN_RAW.toFloat())
                                       val raw = snapRaw(postAccum).coerceIn(-480, 480)
                                       if (raw != lastPost) {
                                           lastPost = raw
                                           latestHaptics.tick()
                                           latestOnSelectBand(nearestIndex)
                                           latestOnBandChanged(nearestIndex, initial.copy(postGainRaw = raw))
                                       }
                                   }
                               }
                         } finally {
                             if (overviewDraggingBand == nearestIndex) overviewDraggingBand = -1
                         }
                     }
                 }
         ) {
            val width = size.width
            val height = size.height
         val sidePad = 12.dp.toPx()
         val left = sidePad
         val right = width - sidePad
             val top = 7.dp.toPx()
             val bottom = height - 22.dp.toPx()
          val colW = (width - sidePad * 2f) / 8f
               val zeroY = valueToFaderY(
                   0f, -480f, 480f, top, bottom, CouiChartFaderTokens.TrackWidth.toPx() / 2f
               )
              drawLine(
                  color = outlineVariant.copy(alpha = 0.25f),
                  start = Offset(left, zeroY),
                  end = Offset(right, zeroY),
                  strokeWidth = 0.8.dp.toPx(),
                  pathEffect = gridDash
             )

             workingBands.forEachIndexed { index, item ->
                  val cx = sidePad + colW * (index + 0.5f)
                 val post = item.postGainRaw.coerceIn(-480, 480)
                 val valueY = valueToFaderY(
                     post.toFloat(), -480f, 480f, top, bottom, CouiChartFaderTokens.TrackWidth.toPx() / 2f
                 )
                 val selected = index == safeIndex
            val bandSlotMix = overallMixState.value * (if (index in overviewBandMixStates.indices) overviewBandMixStates[index].value else 0f)
            val slotAlpha = 0.45f + 0.55f * bandSlotMix
                 val slotFill = lerp(onSurfaceVariant, primary, bandSlotMix)
                  val slotDot = lerp(chartBackground, onPrimary, bandSlotMix)
                 drawCouiVerticalFader(
                     centerX = cx,
                     plotTop = top,
                     plotBottom = bottom,
                     zeroY = zeroY,
                     valueY = valueY,
                     isUnipolarDown = false,
                     trackColor = onSurface,
                      fillColor = slotFill,
                      dotColor = slotDot,
                     isSelected = selected,
                     isDragging = overviewDraggingBand == index,
                      alpha = slotAlpha,
                     dotScale = if (overviewDraggingBand == index) overviewDotScaleState.value else 1f
                 )
                 val layout = (if (selected) selectedFrequencyLayouts else frequencyLayouts)[index]
                 val labelX = (cx - layout.size.width / 2f).coerceIn(0f, width - layout.size.width)
                  drawText(
                      layout,
                      color = if (selected) slotFill else Color.Unspecified,
                      topLeft = Offset(labelX, height - layout.size.height - 1.dp.toPx())
                  )
              }
         }
         }
    }
}

@Composable
internal fun MbdrcTransferCanvas(
    workingBands: List<BassMbdrcBand>,
    safeIndex: Int,
    enabled: Boolean,
    locked: Boolean,
    onBandSelected: (Int) -> Unit,
    onBandChanged: (Int, BassMbdrcBand) -> Unit
) {
    val haptics = rememberDaxHaptics()
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val band = workingBands.getOrNull(safeIndex) ?: return
    var selectedKnee by rememberSaveable { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }
    var isGestureActive by remember { mutableStateOf(false) }

    val latestBands by rememberUpdatedState(workingBands)
    val latestSelectedBand by rememberUpdatedState(safeIndex)
    val latestLocked by rememberUpdatedState(locked)
    val latestOnSelectBand by rememberUpdatedState(onBandSelected)
    val latestOnBandChanged by rememberUpdatedState(onBandChanged)
    val latestHaptics by rememberUpdatedState(haptics)

    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val secondary = MaterialTheme.colorScheme.secondary
    val onSecondary = MaterialTheme.colorScheme.onSecondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val chartBackground = MaterialTheme.colorScheme.surfaceContainerLowest
    val zeroLineColor = onSurfaceVariant.copy(alpha = 0.45f)
    val gridColor = outlineVariant.copy(alpha = 0.42f)
    val nodeTextStyle = remember(onSurface) {
        DaxTextStyles.monoLabelSmall.copy(
            color = onSurface,
            fontSize = 9.sp,
            lineHeight = TextUnit.Unspecified,
            letterSpacing = TextUnit.Unspecified,
            fontWeight = FontWeight.SemiBold
        )
    }
    val axisTextStyle = rememberChartAxisLabelStyle()
    // Peak = max |gain| over every point the static five-zone curve can
    // reach: all four knee endpoints (low+post, post x2, high+post) plus
    // postGain itself. The curve is piecewise-linear between the knees, so
    // its extremes are exactly those endpoints. Raw scale (dB*16) retained.
    val peakGainDb = remember(workingBands) {
        var m = 0f
        for (b in workingBands) {
            val rawPeak = maxOf(
                abs(kneeValueRaw(b, 0)),
                abs(b.postGainRaw),
                abs(b.gainLowRaw + b.postGainRaw),
                abs(b.gainHighRaw + b.postGainRaw),
            )
            m = maxOf(m, rawPeak / MBDRC_RAW_PER_DB)
        }
        m
    }
    val axisState = rememberAdaptiveAxisBound(
        peakValue = peakGainDb,
        steps = MBDRC_AXIS_STEPS,
        isGestureActive = isGestureActive,
        label = "chartAxis"
    )
    val targetAxisBound = axisState.targetBound
    val animatedAxisBoundState: State<Float> = axisState.animatedBoundState
    val currentAnimatedAxisBound by rememberUpdatedState(animatedAxisBoundState)

    val xAxisLayouts = remember(textMeasurer, axisTextStyle) {
        listOf("-100", "-75", "-50", "-25", "0").map { textMeasurer.measure(it, axisTextStyle) }
    }
    // Keyed only on targetBound: labels swap once when the step changes, never
    // re-measured per animation frame.
    val yAxisLayouts = remember(textMeasurer, axisTextStyle, targetAxisBound) {
        val half = targetAxisBound / 2f
        listOf(targetAxisBound, half, 0f, -half, -targetAxisBound).map { v ->
            val text = when {
                abs(v) < 0.01f -> "0"
                v > 0f -> "+${v.roundToInt()}"
                else -> "${v.roundToInt()}"
            }
            text to textMeasurer.measure(text, axisTextStyle)
        }
    }
    val kneeLayouts = remember(textMeasurer, nodeTextStyle) {
        List(4) { textMeasurer.measure("${it + 1}", nodeTextStyle) }
    }
    val nodeScaleState: State<Float> = animateFloatAsState(
        targetValue = if (isDragging) 1.26f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "mbdrcNodeSpring"
    )
    val latestNodeScale by rememberUpdatedState(nodeScaleState)
    val overallMixState: State<Float> = rememberChartEnabledMixState(enabled, "mbdrcOverallMix")
    val bandMixState: State<Float> = rememberChartEnabledMixState(band.enabled, "mbdrcBandMix")
    val latestSelectedKnee by rememberUpdatedState(selectedKnee)

    val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }
    val curvePath = remember { Path() }
    val fillPath = remember { Path() }
    val nodeHitRadius = with(density) { 28.dp.toPx() }
    val padLeftPx = with(density) { DaxChartTokens.PlotLeftWithYAxis.toPx() }
    val padRightPx = with(density) { DaxChartTokens.PlotRightPad.toPx() }
    val padBottomPx = with(density) { DaxChartTokens.PlotBottomWithXAxis.toPx() }
    val padTopPx = with(density) { DaxChartTokens.PlotTopWithHud.toPx() }
    // Fill brush is built in drawWithCache (below), keyed on size/palette only.
    val mbdrcGridInputs = remember { intArrayOf(-1600, -1200, -800, -400, 0) }
    // Tick fractions of the animated bound (+1, +1/2, 0, -1/2, -1): raw ticks are
    // fraction * boundRaw, computed in draw without allocating a list per frame.
    val mbdrcTickFractions = remember { floatArrayOf(1f, 0.5f, 0f, -0.5f, -1f) }
    val selectedThresholdRaw = when (selectedKnee) {
        0 -> band.thresh1Raw
        1 -> band.thresh2Raw
        2 -> band.thresh3Raw
        else -> band.thresh4Raw
    }
    val selectedKneeLabel = "K${selectedKnee + 1}"
    val nodeStatus = if (selectedKnee in 0..3) {
        val threshold = DaxScale.formatDb(selectedThresholdRaw).removeSuffix(" dB")
        stringResource(
            R.string.mbdrc_node_gain_status,
            selectedKneeLabel,
            threshold,
            DaxScale.formatDb(kneeValueRaw(band, selectedKnee))
        )
    } else ""

    DaxChartSurface(
        isLocked = locked,
        modifier = Modifier.fillMaxWidth()
     ) {
         Box(modifier = Modifier.fillMaxWidth()) {
         Canvas(
             modifier = Modifier
                 .fillMaxWidth()
                 .height(266.dp)
                  .clip(RoundedCornerShape(DaxChartTokens.CornerRadius))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val bands = latestBands
                        if (bands.isEmpty()) return@awaitEachGesture
                        val width = size.width.toFloat()
                        val height = size.height.toFloat()
                         val bounds = MbdrcGraphBounds(
                             left = with(density) { DaxChartTokens.PlotLeftWithYAxis.toPx() },
                             right = width - with(density) { DaxChartTokens.PlotRightPad.toPx() },
                             top = with(density) { DaxChartTokens.PlotTopWithHud.toPx() },
                             bottom = height - with(density) { DaxChartTokens.PlotBottomWithXAxis.toPx() }
                         )
                         // Pointer mapping reads the latest animated bound
                         // (via rememberUpdatedState) so hit-tests/drag math
                         // track the on-screen scale, not the target step.
                         fun yNow(rawFloat: Float): Float =
                             yFromGain(rawFloat, bounds, currentAnimatedAxisBound.value)
                         // Re-read per event so drag sensitivity tracks the
                         // on-screen (animating) scale, like PEQ axisNow().
                         fun axisRawSpanNow(): Float =
                             (currentAnimatedAxisBound.value * MBDRC_RAW_PER_DB * 2f).coerceAtLeast(1f)
                        val selected = latestSelectedBand.coerceIn(0, bands.lastIndex)
                        val startBand = bands[selected]
                        val thresholds = intArrayOf(startBand.thresh1Raw, startBand.thresh2Raw, startBand.thresh3Raw, startBand.thresh4Raw)
                        val gains = intArrayOf(startBand.gainLowRaw, startBand.postGainRaw, startBand.postGainRaw, startBand.gainHighRaw)
                        fun nodePoint(knee: Int, source: BassMbdrcBand): Offset {
                            val threshold = when (knee) {
                                0 -> source.thresh1Raw
                                1 -> source.thresh2Raw
                                2 -> source.thresh3Raw
                                else -> source.thresh4Raw
                            }
                             val gain = kneeValueRaw(source, knee)
                             val radius = with(density) {
                                 if (knee == latestSelectedKnee) 8.dp.toPx() * latestNodeScale.value else 7.dp.toPx()
                             }
                             val nodeInset = radius + with(density) { 2.dp.toPx() }
                             return Offset(
                                 xFromThreshold(threshold, bounds).coerceIn(bounds.left + nodeInset, bounds.right - nodeInset),
                                 yNow(gain.toFloat()).coerceIn(bounds.top + radius, bounds.bottom - radius)
                             )
                        }
                        var nearestKnee = 0
                        var nearestDistance = Float.MAX_VALUE
                        repeat(4) { knee ->
                                    val point = nodePoint(knee, startBand)
                                    val distance = hypot(point.x - down.position.x, point.y - down.position.y)
                                    if (distance < nearestDistance) {
                                        nearestDistance = distance
                                        nearestKnee = knee
                                    }
                                }
                                if (latestLocked || nearestDistance > nodeHitRadius) {
                                    // Leave non-node gestures unconsumed for the containing page/tab gesture.
                                    return@awaitEachGesture
                                }

                                selectedKnee = nearestKnee
                                latestHaptics.click()
                                latestOnSelectBand(selected)
                                down.consume()
                                isDragging = true
                                isGestureActive = true
                                 var previous = startBand
                                 // Incremental accumulators (float): each event adds only
                                 // the delta since the previous event, scaled by the
                                 // *current* animated axis. A stationary pointer
                                 // therefore cannot move the value when the axis
                                 // animates mid-gesture.
                                 var prevX = down.position.x
                                 var prevY = down.position.y
                                 var totalDx = 0f
                                 var totalDy = 0f
                                 var threshAccum = thresholds[nearestKnee].toFloat()
                                 var gainAccum = when (nearestKnee) {
                                     0 -> startBand.gainLowRaw.toFloat()
                                     1, 2 -> startBand.postGainRaw.toFloat()
                                     else -> startBand.gainHighRaw.toFloat()
                                 }
                                 val targetIndex = nearestKnee
                                 try {
                                     while (true) {
                                         val event = awaitPointerEvent()
                                         val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                         if (!change.pressed) break
                                         val dx = change.position.x - prevX
                                         val dy = change.position.y - prevY
                                         prevX = change.position.x
                                         prevY = change.position.y
                                         totalDx += dx
                                         totalDy += dy
                                         val axisSpan = axisRawSpanNow()
                                         val rawPerYPx = axisSpan / bounds.height.coerceAtLeast(1f)
                                         val rawPerXPx = 1600f / bounds.width.coerceAtLeast(1f)
                                         val verticalDominant = (nearestKnee == 1 || nearestKnee == 2) && abs(totalDy) > abs(totalDx)
                                         if (verticalDominant) {
                                             gainAccum = (gainAccum - dy * rawPerYPx)
                                                 .coerceIn(MBDRC_MIN_GAIN_RAW.toFloat(), MBDRC_MAX_GAIN_RAW.toFloat())
                                             val postGain = snapRaw(gainAccum)
                                                 .coerceIn(MBDRC_MIN_GAIN_RAW, MBDRC_MAX_GAIN_RAW)
                                             if (postGain != previous.postGainRaw) {
                                                 change.consume()
                                                 latestHaptics.tick()
                                                 val updated = previous.copy(postGainRaw = postGain)
                                                 latestOnBandChanged(selected, updated)
                                                 previous = updated
                                             }
                                             continue
                                         }
                                         threshAccum = (threshAccum + dx * rawPerXPx)
                                             .coerceIn(MBDRC_MIN_THRESHOLD_RAW.toFloat(), MBDRC_MAX_THRESHOLD_RAW.toFloat())
                                         val targetThreshold = snapRaw(threshAccum)
                                             .coerceIn(MBDRC_MIN_THRESHOLD_RAW, MBDRC_MAX_THRESHOLD_RAW)
                                         val nextThresholds = orderedThresholds(thresholds, targetIndex, targetThreshold)
                                         var updated = previous.copy(
                                             thresh1Raw = nextThresholds[0],
                                             thresh2Raw = nextThresholds[1],
                                             thresh3Raw = nextThresholds[2],
                                             thresh4Raw = nextThresholds[3]
                                         )
                                         if (nearestKnee == 0 || nearestKnee == 3) {
                                             gainAccum = (gainAccum - dy * rawPerYPx)
                                                 .coerceIn(MBDRC_MIN_GAIN_RAW.toFloat(), MBDRC_MAX_GAIN_RAW.toFloat())
                                             val gain = snapRaw(gainAccum)
                                                 .coerceIn(MBDRC_MIN_GAIN_RAW, MBDRC_MAX_GAIN_RAW)
                                             updated = if (nearestKnee == 0) updated.copy(gainLowRaw = gain) else updated.copy(gainHighRaw = gain)
                                         }
                                         if (updated != previous) {
                                             change.consume()
                                             latestHaptics.tick()
                                             latestOnBandChanged(selected, updated)
                                             previous = updated
                                         } else if (abs(dx) > 1f || abs(dy) > 1f) {
                                             change.consume()
                                         }
                                     }
                                } finally {
                                    isDragging = false
                                    isGestureActive = false
                                }
                            }
                        }
                    .drawWithCache {
                        val plotBottomPx = (size.height - padBottomPx).coerceAtLeast(padTopPx + 1f)
                        val chartFillBrush = Brush.verticalGradient(
                            colors = listOf(
                                primary.copy(alpha = 0.24f),
                                primary.copy(alpha = 0.04f),
                                tertiary.copy(alpha = 0.22f)
                            ),
                            startY = padTopPx, endY = plotBottomPx
                        )
                        val chartFillBrushDisabled = Brush.verticalGradient(
                            colors = listOf(
                                onSurfaceVariant.copy(alpha = 0.24f),
                                onSurfaceVariant.copy(alpha = 0.04f),
                                onSurfaceVariant.copy(alpha = 0.22f)
                            ),
                            startY = padTopPx, endY = plotBottomPx
                        )
                        onDrawBehind {
                            val bounds = MbdrcGraphBounds(
                                left = padLeftPx,
                                right = size.width - padRightPx,
                                top = padTopPx,
                                bottom = size.height - padBottomPx
                            )
                            val drawAxisBound = animatedAxisBoundState.value
                            val effectiveMix = overallMixState.value * bandMixState.value
                            val effectiveAlpha = 0.45f + 0.55f * effectiveMix
                            val grayPrimary = lerp(onSurfaceVariant, primary, effectiveMix)
                            val graySecondary = lerp(onSurfaceVariant, secondary, effectiveMix)
                            val drawBoundRaw = drawAxisBound * MBDRC_RAW_PER_DB
                            fun yDraw(rawFloat: Float): Float = yFromGain(rawFloat, bounds, drawAxisBound)
                            val zeroY = yDraw(0f)
                            val gridInputs = mbdrcGridInputs
                            val tickFractions = mbdrcTickFractions
                    // Everything plot-related stays strictly below the HUD pad.
                    clipRect(left = bounds.left, right = bounds.right, top = bounds.top, bottom = bounds.bottom) {
                        gridInputs.forEachIndexed { _, raw ->
                            val x = xFromThreshold(raw, bounds)
                            drawLine(gridColor, Offset(x, bounds.top), Offset(x, bounds.bottom), 1f, pathEffect = gridDash)
                        }
                        tickFractions.forEach { frac ->
                            val raw = frac * drawBoundRaw
                            val y = yDraw(raw)
                            val isZeroTick = abs(raw) < 0.01f
                            drawLine(
                                color = if (isZeroTick) zeroLineColor else gridColor,
                                start = Offset(bounds.left, y),
                                end = Offset(bounds.right, y),
                                 strokeWidth = if (isZeroTick) 1.dp.toPx() else 1f,
                                pathEffect = if (isZeroTick) null else gridDash
                            )
                        }
                        curvePath.rewind()
                        fillPath.rewind()
                        val samples = 160
                        for (sample in 0..samples) {
                            val xRaw = MBDRC_MIN_THRESHOLD_RAW + (MBDRC_MAX_THRESHOLD_RAW - MBDRC_MIN_THRESHOLD_RAW) * sample / samples
                            val x = xFromThreshold(xRaw, bounds)
                            val y = yDraw(totalGainRaw(band, xRaw))
                            if (sample == 0) {
                                curvePath.moveTo(x, y)
                                fillPath.moveTo(x, zeroY)
                                fillPath.lineTo(x, y)
                            } else {
                                curvePath.lineTo(x, y)
                                fillPath.lineTo(x, y)
                            }
                        }
                        fillPath.lineTo(bounds.right, zeroY)
                        fillPath.close()
                        drawPath(
                            fillPath,
                            brush = chartFillBrushDisabled,
                            alpha = effectiveAlpha * (1f - effectiveMix)
                        )
                        drawPath(
                            fillPath,
                            brush = chartFillBrush,
                            alpha = effectiveAlpha * effectiveMix
                        )
                         drawPath(
                             curvePath,
                             color = grayPrimary.copy(alpha = effectiveAlpha),
                             style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                         )
                    } // clipRect(plot)

                    repeat(4) { knee ->
                        val threshold = when (knee) {
                            0 -> band.thresh1Raw
                            1 -> band.thresh2Raw
                            2 -> band.thresh3Raw
                            else -> band.thresh4Raw
                        }
                        val gain = kneeValueRaw(band, knee)
                        val selectedNode = knee == selectedKnee
                        val radius = (if (selectedNode) 8.dp.toPx() else 7.dp.toPx()) * if (selectedNode) nodeScaleState.value else 1f
                        val nodeInset = radius + 2.dp.toPx()
                        val point = Offset(
                            xFromThreshold(threshold, bounds).coerceIn(bounds.left + nodeInset, bounds.right - nodeInset),
                            yDraw(gain.toFloat()).coerceIn(bounds.top + radius, bounds.bottom - radius)
                        )
                        val nodeFill = if (selectedNode) grayPrimary else graySecondary
                        val nodeContent = if (selectedNode) {
                            lerp(chartBackground, onPrimary, effectiveMix)
                        } else {
                            lerp(chartBackground, onSecondary, effectiveMix)
                        }
                        drawDaxChartNode(
                            center = point,
                            fillColor = nodeFill,
                            surfaceBg = chartBackground,
                            contentColor = nodeContent,
                            radiusPx = radius,
                            isSelected = selectedNode,
                            isDragging = selectedNode && isDragging,
                            alpha = effectiveAlpha,
                            labelLayout = kneeLayouts[knee]
                        )
                    }


                    // Paint labels last (outside the plot clip) so the curves,
                    // fill and node halos cannot wash them out. Label text keys
                    // to targetBound; positions use the animated draw mapping.
                    gridInputs.forEachIndexed { index, raw ->
                        val x = xFromThreshold(raw, bounds)
                        val layout = xAxisLayouts[index]
                         val labelX = (x - layout.size.width / 2f).coerceIn(
                             14.dp.toPx(),
                             size.width - layout.size.width - 14.dp.toPx()
                         )
                         drawText(
                             layout,
                             topLeft = Offset(labelX, size.height - 6.dp.toPx() - layout.firstBaseline)
                         )
                    }
                    tickFractions.forEachIndexed { index, frac ->
                        val raw = frac * drawBoundRaw
                        val y = yDraw(raw)
                        val layout = yAxisLayouts[index].second
                        val labelY = when (index) {
                            0 -> (y + 3.dp.toPx()).coerceAtLeast(bounds.top)
                            tickFractions.lastIndex -> y - layout.size.height - 3.dp.toPx()
                             2 -> y - 2.dp.toPx() - layout.size.height
                             else -> y - layout.size.height / 2f
                        }.coerceIn(0f, size.height - layout.size.height)
                         drawText(layout, topLeft = Offset(8.dp.toPx(), labelY))
                     }
                } // onDrawBehind
            }, // drawWithCache
            onDraw = {}
        )
           if (nodeStatus.isNotBlank()) {
               MbdrcNodeStatusHud(
                   nodeStatus = nodeStatus,
                   overallMixState = overallMixState,
                   bandMixState = bandMixState,
                   onSurfaceVariant = onSurfaceVariant,
                   primary = primary,
                   modifier = Modifier
                       .align(Alignment.TopEnd)
                       .padding(
                           top = DaxChartTokens.HudTopPadding,
                           end = DaxChartTokens.HudEndPadding
                       )
               )
           }
          }
      }
}

private fun snapRaw(raw: Int, step: Int = MBDRC_STEP_RAW): Int =
    (raw.toFloat() / step).roundToInt() * step

private fun snapRaw(raw: Float): Int = snapRaw(raw.roundToInt(), MBDRC_STEP_RAW)

private fun orderedThresholds(current: IntArray, movedIndex: Int, movedRaw: Int): IntArray {
    val result = current.copyOf()
    val next = movedRaw.coerceIn(MBDRC_MIN_THRESHOLD_RAW, MBDRC_MAX_THRESHOLD_RAW)
    val old = result[movedIndex]
    result[movedIndex] = next
    if (next > old) {
        for (index in movedIndex + 1..result.lastIndex) result[index] = result[index].coerceAtLeast(next)
    } else if (next < old) {
        for (index in 0 until movedIndex) result[index] = result[index].coerceAtMost(next)
    }
    return result
}

internal fun editThreshold(band: BassMbdrcBand, index: Int, raw: Int): BassMbdrcBand {
    val values = orderedThresholds(
        intArrayOf(band.thresh1Raw, band.thresh2Raw, band.thresh3Raw, band.thresh4Raw),
        index,
        raw.coerceIn(MBDRC_MIN_THRESHOLD_RAW, MBDRC_MAX_THRESHOLD_RAW)
    )
    return band.copy(thresh1Raw = values[0], thresh2Raw = values[1], thresh3Raw = values[2], thresh4Raw = values[3])
}

private fun kneeValueRaw(band: BassMbdrcBand, knee: Int): Int = when (knee) {
    0 -> band.gainLowRaw + band.postGainRaw
    1, 2 -> band.postGainRaw
    else -> band.gainHighRaw + band.postGainRaw
}

private fun totalGainRaw(band: BassMbdrcBand, inputRaw: Int): Float {
    val staticGain = when {
        inputRaw <= band.thresh1Raw -> band.gainLowRaw.toFloat()
        inputRaw < band.thresh2Raw -> {
            val denominator = (band.thresh2Raw - band.thresh1Raw).coerceAtLeast(1)
            band.gainLowRaw * (band.thresh2Raw - inputRaw).toFloat() / denominator
        }
        inputRaw <= band.thresh3Raw -> 0f
        inputRaw < band.thresh4Raw -> {
            val denominator = (band.thresh4Raw - band.thresh3Raw).coerceAtLeast(1)
            band.gainHighRaw * (inputRaw - band.thresh3Raw).toFloat() / denominator
        }
        else -> band.gainHighRaw.toFloat()
    }
    return staticGain + band.postGainRaw
}

private fun xFromThreshold(raw: Int, bounds: MbdrcGraphBounds): Float =
    bounds.left + ((raw.coerceIn(MBDRC_MIN_THRESHOLD_RAW, MBDRC_MAX_THRESHOLD_RAW) - MBDRC_MIN_THRESHOLD_RAW).toFloat() /
        (MBDRC_MAX_THRESHOLD_RAW - MBDRC_MIN_THRESHOLD_RAW)) * bounds.width

/**
 * Maps a raw gain (dB*16) onto the symmetric axis bound [boundDb] (dB).
 * The fixed ±480 raw extremes are replaced by the parameterized bound
 * (`boundDb * 16` raw): 12 dB -> ±192, 18 dB -> ±288, 30 dB -> ±480.
 * Raw gain editing range (±480) is unchanged; only the draw scale moves.
 */
private fun yFromGain(raw: Float, bounds: MbdrcGraphBounds, boundDb: Float): Float {
    val boundRaw = (boundDb * MBDRC_RAW_PER_DB).coerceAtLeast(1f)
    val normalized = ((raw.coerceIn(-boundRaw, boundRaw) + boundRaw) / (2f * boundRaw)).coerceIn(0f, 1f)
    return bounds.bottom - normalized * bounds.height
}

/** Node-status HUD: animated mixes are read inside this composable's scope. */
@Composable
private fun MbdrcNodeStatusHud(
    nodeStatus: String,
    overallMixState: State<Float>,
    bandMixState: State<Float>,
    onSurfaceVariant: Color,
    primary: Color,
    modifier: Modifier = Modifier
) {
    val hudMix = overallMixState.value * bandMixState.value
    val hudDot = lerp(onSurfaceVariant, primary, hudMix)
    DaxChartHud(modifier = modifier) {
        DaxChartHudDot(color = hudDot)
        DaxChartHudText(text = nodeStatus)
    }
}
