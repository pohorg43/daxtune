package com.daxtune.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

private sealed interface SliderGestureMode {
    data class Tap(val x: Float) : SliderGestureMode
    data class Drag(val x: Float) : SliderGestureMode
    data object Cancelled : SliderGestureMode
}

/**
 * Material 3 Expressive thick-pill slider with genuine sticky finger-tracking spring physics:
 * - Zero conflict with internal SliderState quantization/feedback loops.
 * - While dragging: thumb tightly tracks finger motion via a fast silky spring (`stiffness=2000f`),
 *   with subtle magnetic pull toward discrete detents (and 0.0 center on bipolar EQ sliders)
 *   and tactile ticks on step crossings.
 * - At track edges: volume-preserving rubber-band stretch when pulling past min/max, rebounding
 *   with bouncy spring on release.
 * - On release / tap / external edits (-0.5/+0.5 dB, Reset): expressive spring settle with gentle overshoot.
 * - Scroll-safe: vertical swipes pass cleanly through to parent verticalScroll / LazyColumn.
 */
@Composable
fun ExpressiveSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    steps: Int = 0
) {
    val haptics = rememberDaxHaptics()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val externalFrac = ((clamped - valueRange.start) / span).coerceIn(0f, 1f)
    val isBipolar = valueRange.start < 0f && valueRange.endInclusive > 0f
    val zeroFrac = if (isBipolar) ((0f - valueRange.start) / span).coerceIn(0f, 1f) else 0f

    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentValueRange by rememberUpdatedState(valueRange)
    val currentSteps by rememberUpdatedState(steps)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentIsBipolar by rememberUpdatedState(isBipolar)
    val currentZeroFrac by rememberUpdatedState(zeroFrac)

    var isInteracting by remember { mutableStateOf(false) }
    var lastNotifiedValue by remember(valueRange, steps) { mutableFloatStateOf(clamped) }

    val visualFraction = remember { Animatable(externalFrac) }
    val edgeStretch = remember { Animatable(0f) }

    val hapticBucketCount = when {
        steps > 0 -> (steps + 1).coerceAtMost(48)
        span <= 32f -> span.roundToInt().coerceAtLeast(1)
        else -> 24
    }
    var lastHapticBucket by remember(valueRange, steps) {
        mutableIntStateOf((externalFrac * hapticBucketCount).roundToInt())
    }
    val currentHapticBucketCount by rememberUpdatedState(hapticBucketCount)

    // Smoothly spring to external changes (Reset, -0.5/+0.5 dB, band switch) when not dragging
    LaunchedEffect(externalFrac, isInteracting) {
        if (!isInteracting) {
            lastNotifiedValue = clamped
            lastHapticBucket = (externalFrac * hapticBucketCount).roundToInt()
            if (abs(visualFraction.targetValue - externalFrac) > 0.0005f) {
                visualFraction.animateTo(
                    targetValue = externalFrac,
                    animationSpec = spring(
                        dampingRatio = 0.62f,
                        stiffness = 500f
                    )
                )
            }
        }
    }

    // Bouncy M3 Expressive morphing for Thumb & Track
    val thumbWidth by animateDpAsState(
        targetValue = if (isInteracting) 2.5.dp else 4.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "sliderThumbW"
    )
    val thumbHeight by animateDpAsState(
        targetValue = if (isInteracting) 44.dp else 36.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "sliderThumbH"
    )
    val baseTrackHeight by animateDpAsState(
        targetValue = if (isInteracting) 21.dp else 18.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "sliderTrackH"
    )

    val colors = SliderDefaults.colors()
    val activeTrackColor = if (enabled) colors.activeTrackColor else colors.disabledActiveTrackColor
    val inactiveTrackColor = if (enabled) colors.inactiveTrackColor else colors.disabledInactiveTrackColor
    val thumbColor = if (enabled) colors.thumbColor else colors.disabledThumbColor
    val activeTickColor = if (enabled) colors.activeTickColor else colors.disabledActiveTickColor
    val inactiveTickColor = if (enabled) colors.inactiveTickColor else colors.disabledInactiveTickColor

    val trackPadPx = with(density) { 10.dp.toPx() }
    val maxStretchPx = with(density) { 8.dp.toPx() }
    val gapPx = with(density) { 6.dp.toPx() }
    val innerCornerPx = with(density) { 4.dp.toPx() }
    val tickRadiusPx = with(density) { 1.6.dp.toPx() }
    val zeroMarkerRadiusPx = with(density) { 2.dp.toPx() }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics(mergeDescendants = true) {
                if (!enabled) disabled()
                setProgress { target ->
                    val rangeSpan = (currentValueRange.endInclusive - currentValueRange.start).coerceAtLeast(0.0001f)
                    val targetFrac = ((target - currentValueRange.start) / rangeSpan).coerceIn(0f, 1f)
                    val snapped = snapFractionToValue(targetFrac, currentValueRange, currentSteps)
                    currentOnValueChange(snapped)
                    true
                }
            }
            .pointerInput(Unit) {
                var followJob: Job? = null
                var stretchJob: Job? = null

                fun xToRawFraction(x: Float): Float {
                    val usable = (size.width - trackPadPx * 2f).coerceAtLeast(1f)
                    return (x - trackPadPx) / usable
                }

                fun emitFromFraction(rawFrac: Float, fireHaptics: Boolean): Pair<Float, Float> {
                    val range = currentValueRange
                    val st = currentSteps
                    val rangeSpan = (range.endInclusive - range.start).coerceAtLeast(0.0001f)
                    val clampedFrac = rawFrac.coerceIn(0f, 1f)
                    val snappedVal = snapFractionToValue(clampedFrac, range, st)
                    val snappedFrac = ((snappedVal - range.start) / rangeSpan).coerceIn(0f, 1f)

                    if (fireHaptics) {
                        val bucket = (snappedFrac * currentHapticBucketCount).roundToInt()
                        if (bucket != lastHapticBucket) {
                            lastHapticBucket = bucket
                            haptics.tick()
                        }
                    }
                    if (abs(snappedVal - lastNotifiedValue) > 0.0001f) {
                        lastNotifiedValue = snappedVal
                        currentOnValueChange(snappedVal)
                    }
                    return snappedVal to snappedFrac
                }

                fun applyDragX(x: Float): Float {
                    val rawFrac = xToRawFraction(x)
                    val over = when {
                        rawFrac < 0f -> rawFrac
                        rawFrac > 1f -> rawFrac - 1f
                        else -> 0f
                    }
                    val targetStretch = if (over == 0f) 0f else {
                        val mag = abs(over)
                        sign(over) * (1f - 1f / (1f + mag * 2.4f))
                    }
                    stretchJob?.cancel()
                    stretchJob = scope.launch {
                        edgeStretch.animateTo(
                            targetValue = targetStretch,
                            animationSpec = spring(dampingRatio = 0.88f, stiffness = 1800f)
                        )
                    }

                    val stickyFrac = computeStickyFraction(
                        rawFrac = rawFrac.coerceIn(0f, 1f),
                        steps = currentSteps,
                        isBipolar = currentIsBipolar,
                        zeroFrac = currentZeroFrac
                    )
                    followJob?.cancel()
                    followJob = scope.launch {
                        visualFraction.animateTo(
                            targetValue = stickyFrac,
                            animationSpec = spring(
                                dampingRatio = 0.84f,
                                stiffness = 2000f
                            )
                        )
                    }

                    val (_, snappedFrac) = emitFromFraction(rawFrac, fireHaptics = true)
                    return snappedFrac
                }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!currentEnabled) return@awaitEachGesture

                    val downPos = down.position
                    val pointerId = down.id
                    val touchSlop = viewConfiguration.touchSlop
                    var lastX = downPos.x

                    // Phase 1: Distinguish Tap vs Horizontal Drag vs Vertical Scroll (105ms press latch)
                    val mode: SliderGestureMode = withTimeoutOrNull(105L) {
                        var detected: SliderGestureMode? = null
                        while (detected == null) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId }
                            if (change == null) {
                                detected = SliderGestureMode.Cancelled
                                break
                            }
                            lastX = change.position.x
                            if (change.changedToUp()) {
                                detected = SliderGestureMode.Tap(downPos.x)
                                break
                            }
                            if (change.isConsumed) {
                                detected = SliderGestureMode.Cancelled
                                break
                            }
                            val dx = change.position.x - downPos.x
                            val dy = change.position.y - downPos.y
                            if (abs(dy) > touchSlop && abs(dy) > abs(dx) * 1.15f) {
                                detected = SliderGestureMode.Cancelled
                                break
                            }
                            if (abs(dx) > touchSlop * 0.4f && abs(dx) >= abs(dy)) {
                                change.consume()
                                detected = SliderGestureMode.Drag(change.position.x)
                                break
                            }
                        }
                        detected
                    } ?: SliderGestureMode.Drag(lastX)

                    when (mode) {
                        SliderGestureMode.Cancelled -> return@awaitEachGesture

                        is SliderGestureMode.Tap -> {
                            val rawFrac = xToRawFraction(mode.x)
                            val (_, snappedFrac) = emitFromFraction(rawFrac, fireHaptics = true)
                            followJob?.cancel()
                            followJob = scope.launch {
                                visualFraction.animateTo(
                                    targetValue = snappedFrac,
                                    animationSpec = spring(
                                        dampingRatio = 0.60f,
                                        stiffness = 520f
                                    )
                                )
                            }
                        }

                        is SliderGestureMode.Drag -> {
                            isInteracting = true
                            var finalSnappedFrac = applyDragX(mode.x)
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                    if (change.changedToUpIgnoreConsumed()) {
                                        change.consume()
                                        break
                                    }
                                    change.consume()
                                    finalSnappedFrac = applyDragX(change.position.x)
                                }
                            } finally {
                                isInteracting = false
                                stretchJob?.cancel()
                                stretchJob = scope.launch {
                                    edgeStretch.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = 0.50f,
                                            stiffness = 420f
                                        )
                                    )
                                }
                                followJob?.cancel()
                                followJob = scope.launch {
                                    visualFraction.animateTo(
                                        targetValue = finalSnappedFrac,
                                        animationSpec = spring(
                                            dampingRatio = 0.56f,
                                            stiffness = 500f
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
    ) {
        val stretch = edgeStretch.value
        val leftStretch = (-stretch).coerceAtLeast(0f) * maxStretchPx
        val rightStretch = stretch.coerceAtLeast(0f) * maxStretchPx

        val leftEdge = (trackPadPx - leftStretch).coerceAtLeast(2f)
        val rightEdge = (size.width - trackPadPx + rightStretch).coerceAtMost(size.width - 2f)
        val trackSpan = (rightEdge - leftEdge).coerceAtLeast(1f)

        val thumbW = thumbWidth.toPx()
        val thumbH = thumbHeight.toPx()
        val trackH = (baseTrackHeight.toPx() - abs(stretch) * 2.5.dp.toPx()).coerceAtLeast(12.dp.toPx())
        val outerCorner = trackH / 2f
        val centerY = size.height / 2f
        val trackTop = centerY - trackH / 2f
        val trackBottom = centerY + trackH / 2f

        val frac = visualFraction.value.coerceIn(0f, 1f)
        val thumbCenterX = leftEdge + frac * trackSpan
        val halfGap = thumbW / 2f + gapPx
        val leftSegmentEnd = (thumbCenterX - halfGap).coerceIn(leftEdge, rightEdge)
        val rightSegmentStart = (thumbCenterX + halfGap).coerceIn(leftEdge, rightEdge)

        fun drawSegment(
            startX: Float,
            endX: Float,
            leftRadius: Float,
            rightRadius: Float,
            color: Color
        ) {
            if (endX - startX < 1.5f) return
            val path = Path().apply {
                addRoundRect(
                    RoundRect(
                        rect = Rect(startX, trackTop, endX, trackBottom),
                        topLeft = CornerRadius(leftRadius, leftRadius),
                        bottomLeft = CornerRadius(leftRadius, leftRadius),
                        topRight = CornerRadius(rightRadius, rightRadius),
                        bottomRight = CornerRadius(rightRadius, rightRadius)
                    )
                )
            }
            drawPath(path = path, color = color)
        }

        if (isBipolar) {
            // Base inactive segments on both sides of thumb gap
            drawSegment(leftEdge, leftSegmentEnd, outerCorner, innerCornerPx, inactiveTrackColor)
            drawSegment(rightSegmentStart, rightEdge, innerCornerPx, outerCorner, inactiveTrackColor)

            // Active centered fill from zeroX toward thumb gap
            val zeroX = leftEdge + zeroFrac * trackSpan
            if (frac > zeroFrac + 0.002f) {
                val fillEnd = leftSegmentEnd
                if (fillEnd > zeroX + 1f) {
                    val leftR = if (zeroX <= leftEdge + 2f) outerCorner else 2.dp.toPx()
                    drawSegment(zeroX, fillEnd, leftR, innerCornerPx, activeTrackColor)
                }
            } else if (frac < zeroFrac - 0.002f) {
                val fillStart = rightSegmentStart
                if (zeroX > fillStart + 1f) {
                    val rightR = if (zeroX >= rightEdge - 2f) outerCorner else 2.dp.toPx()
                    drawSegment(fillStart, zeroX, innerCornerPx, rightR, activeTrackColor)
                }
            }

            // Subtle center 0-marker dot when thumb is away from center
            if (abs(thumbCenterX - zeroX) > halfGap + zeroMarkerRadiusPx * 2f) {
                drawCircle(
                    color = inactiveTickColor.copy(alpha = 0.55f),
                    radius = zeroMarkerRadiusPx,
                    center = Offset(zeroX, centerY)
                )
            }
        } else {
            drawSegment(leftEdge, leftSegmentEnd, outerCorner, innerCornerPx, activeTrackColor)
            drawSegment(rightSegmentStart, rightEdge, innerCornerPx, outerCorner, inactiveTrackColor)
        }

        // Subtle discrete tick marks for coarse stepped sliders (e.g. properties / levels)
        if (steps in 1..14) {
            val segments = steps + 1
            for (i in 1 until segments) {
                val tickFrac = i.toFloat() / segments.toFloat()
                val tx = leftEdge + tickFrac * trackSpan
                if (tx > leftSegmentEnd - tickRadiusPx && tx < rightSegmentStart + tickRadiusPx) continue
                val isActive = if (isBipolar) {
                    val lo = minOf(zeroFrac, frac)
                    val hi = maxOf(zeroFrac, frac)
                    tickFrac in lo..hi
                } else {
                    tickFrac < frac
                }
                drawCircle(
                    color = (if (isActive) activeTickColor else inactiveTickColor).copy(alpha = 0.55f),
                    radius = tickRadiusPx,
                    center = Offset(tx, centerY)
                )
            }
        }

        // Expressive vertical pill thumb
        drawRoundRect(
            color = thumbColor,
            topLeft = Offset(thumbCenterX - thumbW / 2f, centerY - thumbH / 2f),
            size = Size(thumbW, thumbH),
            cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f)
        )
    }
}

private fun snapFractionToValue(
    clampedFrac: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int
): Float {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val raw = valueRange.start + clampedFrac * span
    return if (steps > 0) {
        val segments = steps + 1
        val idx = (clampedFrac * segments).roundToInt().coerceIn(0, segments)
        (valueRange.start + (idx.toFloat() / segments.toFloat()) * span)
            .coerceIn(valueRange.start, valueRange.endInclusive)
    } else {
        raw.coerceIn(valueRange.start, valueRange.endInclusive)
    }
}

/**
 * Computes a magnetic/sticky visual fraction that continuously follows the finger
 * while subtly pulling toward discrete detents (and toward 0.0 on bipolar EQ sliders).
 */
private fun computeStickyFraction(
    rawFrac: Float,
    steps: Int,
    isBipolar: Boolean,
    zeroFrac: Float
): Float {
    var f = rawFrac.coerceIn(0f, 1f)

    // Gentle magnetic snap-zone around 0.0 on bipolar sliders (e.g. 0.0 dB on EQ)
    if (isBipolar) {
        val distZero = f - zeroFrac
        val zeroZone = 0.028f
        if (abs(distZero) < zeroZone) {
            val u = distZero / zeroZone // -1..1
            val pulled = u * 0.35f + (u * u * u) * 0.65f
            return (zeroFrac + pulled * zeroZone).coerceIn(0f, 1f)
        }
    }

    if (steps > 0) {
        val segments = steps + 1
        val nearestIdx = (f * segments).roundToInt().coerceIn(0, segments)
        val nearestFrac = nearestIdx.toFloat() / segments.toFloat()
        val halfStep = 0.5f / segments.toFloat()
        val u = ((f - nearestFrac) / halfStep).coerceIn(-1f, 1f)
        // Stronger magnetic detent feel for coarse steps, silky micro-detents for fine 0.5 dB EQ
        val magnet = when {
            segments <= 10 -> 0.60f
            segments <= 24 -> 0.42f
            else -> 0.24f
        }
        val pulledU = u * (1f - magnet) + (u * u * u) * magnet
        f = (nearestFrac + pulledU * halfStep).coerceIn(0f, 1f)
    }

    return f
}
