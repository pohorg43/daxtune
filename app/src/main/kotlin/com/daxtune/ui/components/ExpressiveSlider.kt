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
import kotlinx.coroutines.CoroutineStart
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
 * Material 3 Expressive thick-pill slider with zero-lag finger tracking & magnetic detent physics:
 * - Discrete sliders with visible ticks (`steps in 1..16`): thumb magnetically latches to each tick,
 *   flexing subtly (up to ~16% of a step) as the finger pulls away, then snaps with a crisp bouncy
 *   spring + taptic tick when crossing the detent threshold (never cancelling mid-flight on every move).
 * - Continuous / fine-stepped sliders (`steps == 0` or `steps > 16`, e.g. EQ -12..+12 dB): 0 ms direct
 *   finger tracking via `snapTo`, subtle magnetic center detent around 0.0 on bipolar tracks, and
 *   expressive spring settle on release, tap, or button nudges.
 * - Track edges: volume-preserving rubber-band stretch on overscroll with bouncy rebound on release.
 * - Scroll-safe: vertical swipes pass straight through to parent verticalScroll / LazyColumn.
 */
@Composable
fun ExpressiveSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null
) {
    val haptics = rememberDaxHaptics()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val externalFrac = ((clamped - valueRange.start) / span).coerceIn(0f, 1f)
    val isBipolar = valueRange.start < 0f && valueRange.endInclusive > 0f
    val zeroFrac = if (isBipolar) ((0f - valueRange.start) / span).coerceIn(0f, 1f) else 0f
    val isDiscreteMagnetic = steps in 1..16

    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val currentValueRange by rememberUpdatedState(valueRange)
    val currentSteps by rememberUpdatedState(steps)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentIsBipolar by rememberUpdatedState(isBipolar)
    val currentZeroFrac by rememberUpdatedState(zeroFrac)
    val currentIsDiscrete by rememberUpdatedState(isDiscreteMagnetic)

    var isInteracting by remember { mutableStateOf(false) }
    var lastNotifiedValue by remember(valueRange, steps) { mutableFloatStateOf(clamped) }

    // Primary thumb position (0..1); springs on detent hops, taps, and external updates.
    val baseAnim = remember { Animatable(externalFrac) }
    // Subtle magnetic flex offset around the current latched tick during discrete drag.
    val pullAnim = remember { Animatable(0f) }
    // Edge overscroll rubber-band stretch (-1..+1).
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
            if (abs(baseAnim.targetValue - externalFrac) > 0.0005f) {
                baseAnim.animateTo(
                    targetValue = externalFrac,
                    animationSpec = spring(
                        dampingRatio = 0.60f,
                        stiffness = 540f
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
    val dragStartSlopPx = with(density) { 4.dp.toPx() }
    val maxStretchPx = with(density) { 8.dp.toPx() }
    val gapPx = with(density) { 6.dp.toPx() }
    val innerCornerPx = with(density) { 4.dp.toPx() }
    val tickRadiusPx = with(density) { 1.8.dp.toPx() }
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
                    currentOnFinished?.invoke()
                    true
                }
            }
            .pointerInput(Unit) {
                var hopJob: Job? = null
                var releasePullJob: Job? = null
                var releaseStretchJob: Job? = null

                fun xToRawFraction(x: Float): Float {
                    val usable = (size.width - trackPadPx * 2f).coerceAtLeast(1f)
                    return (x - trackPadPx) / usable
                }

                fun emitFromFraction(rawFrac: Float, fireHaptics: Boolean): Pair<Int, Float> {
                    val range = currentValueRange
                    val st = currentSteps
                    val rangeSpan = (range.endInclusive - range.start).coerceAtLeast(0.0001f)
                    val clampedFrac = rawFrac.coerceIn(0f, 1f)
                    val snappedVal = snapFractionToValue(clampedFrac, range, st)
                    val snappedFrac = ((snappedVal - range.start) / rangeSpan).coerceIn(0f, 1f)
                    val stepIdx = if (st > 0) {
                        (clampedFrac * (st + 1)).roundToInt().coerceIn(0, st + 1)
                    } else {
                        -1
                    }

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
                    return stepIdx to snappedFrac
                }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!currentEnabled) return@awaitEachGesture

                    val downPos = down.position
                    val pointerId = down.id
                    val verticalSlop = viewConfiguration.touchSlop
                    var lastX = downPos.x

                    // Phase 1: Ultra-snappy Tap vs Horizontal Drag vs Vertical Scroll (45ms press latch)
                    val mode: SliderGestureMode = withTimeoutOrNull(45L) {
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
                            if (abs(dy) > verticalSlop && abs(dy) > abs(dx) * 1.15f) {
                                detected = SliderGestureMode.Cancelled
                                break
                            }
                            if (abs(dx) > dragStartSlopPx && abs(dx) >= abs(dy)) {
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
                            currentOnFinished?.invoke()
                            hopJob?.cancel()
                            hopJob = scope.launch {
                                baseAnim.animateTo(
                                    targetValue = snappedFrac,
                                    animationSpec = spring(
                                        dampingRatio = 0.58f,
                                        stiffness = 580f
                                    )
                                )
                            }
                        }

                        is SliderGestureMode.Drag -> {
                            isInteracting = true
                            releasePullJob?.cancel()
                            releaseStretchJob?.cancel()

                            var latchedStepIdx = Int.MIN_VALUE
                            var finalSnappedFrac = baseAnim.value

                            fun processFingerX(x: Float, isFirst: Boolean) {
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
                                // Direct 0 ms synchronous rubber-band edge stretch
                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    edgeStretch.snapTo(targetStretch)
                                }

                                val clampedFrac = rawFrac.coerceIn(0f, 1f)
                                val (stepIdx, snappedFrac) = emitFromFraction(rawFrac, fireHaptics = true)
                                finalSnappedFrac = snappedFrac

                                if (currentIsDiscrete) {
                                    // Magnetic detent mode: thumb stays latched to active tick, flexing
                                    // subtly toward finger until crossing threshold, then spring-snaps!
                                    val stepWidth = 1f / (currentSteps + 1).toFloat()
                                    val deltaFromTick = (clampedFrac - snappedFrac).coerceIn(-stepWidth * 0.5f, stepWidth * 0.5f)
                                    val pull = deltaFromTick * 0.30f
                                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        pullAnim.snapTo(pull)
                                    }

                                    if (stepIdx != latchedStepIdx) {
                                        latchedStepIdx = stepIdx
                                        hopJob?.cancel()
                                        hopJob = scope.launch {
                                            baseAnim.animateTo(
                                                targetValue = snappedFrac,
                                                animationSpec = spring(
                                                    dampingRatio = 0.55f,
                                                    stiffness = 780f
                                                )
                                            )
                                        }
                                    }
                                } else {
                                    // Continuous / fine-stepped mode (e.g. EQ, Bass, Hz): 0 ms direct tracking
                                    val directFrac = applyBipolarZeroMagnet(
                                        frac = clampedFrac,
                                        isBipolar = currentIsBipolar,
                                        zeroFrac = currentZeroFrac
                                    )
                                    if (isFirst && abs(baseAnim.value - directFrac) > 0.04f) {
                                        hopJob?.cancel()
                                        hopJob = scope.launch {
                                            baseAnim.animateTo(
                                                targetValue = directFrac,
                                                animationSpec = spring(
                                                    dampingRatio = 0.78f,
                                                    stiffness = 1400f
                                                )
                                            )
                                        }
                                    } else {
                                        hopJob?.cancel()
                                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                            baseAnim.snapTo(directFrac)
                                        }
                                    }
                                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        pullAnim.snapTo(0f)
                                    }
                                }
                            }

                            processFingerX(mode.x, isFirst = true)
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                    if (change.changedToUpIgnoreConsumed()) {
                                        change.consume()
                                        break
                                    }
                                    change.consume()
                                    processFingerX(change.position.x, isFirst = false)
                                }
                            } finally {
                                isInteracting = false
                                currentOnFinished?.invoke()
                                releaseStretchJob?.cancel()
                                releaseStretchJob = scope.launch {
                                    edgeStretch.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = 0.48f,
                                            stiffness = 460f
                                        )
                                    )
                                }
                                releasePullJob?.cancel()
                                releasePullJob = scope.launch {
                                    pullAnim.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = 0.52f,
                                            stiffness = 600f
                                        )
                                    )
                                }
                                if (!currentIsDiscrete) {
                                    hopJob?.cancel()
                                    hopJob = scope.launch {
                                        baseAnim.animateTo(
                                            targetValue = finalSnappedFrac,
                                            animationSpec = spring(
                                                dampingRatio = 0.58f,
                                                stiffness = 620f
                                            )
                                        )
                                    }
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

        val frac = (baseAnim.value + pullAnim.value).coerceIn(0f, 1f)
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
            drawSegment(leftEdge, leftSegmentEnd, outerCorner, innerCornerPx, inactiveTrackColor)
            drawSegment(rightSegmentStart, rightEdge, innerCornerPx, outerCorner, inactiveTrackColor)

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

        // Visible discrete tick dots for magnetic stepped sliders
        if (isDiscreteMagnetic) {
            val segments = steps + 1
            for (i in 0..segments) {
                val tickFrac = i.toFloat() / segments.toFloat()
                val tx = leftEdge + tickFrac * trackSpan
                // Keep end ticks slightly inset inside pill caps
                val clampedTx = tx.coerceIn(leftEdge + outerCorner * 0.65f, rightEdge - outerCorner * 0.65f)
                if (clampedTx > leftSegmentEnd - tickRadiusPx && clampedTx < rightSegmentStart + tickRadiusPx) continue
                val isActive = if (isBipolar) {
                    val lo = minOf(zeroFrac, frac)
                    val hi = maxOf(zeroFrac, frac)
                    tickFrac in lo..hi
                } else {
                    tickFrac < frac
                }
                drawCircle(
                    color = (if (isActive) activeTickColor else inactiveTickColor).copy(alpha = 0.62f),
                    radius = tickRadiusPx,
                    center = Offset(clampedTx, centerY)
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

private fun applyBipolarZeroMagnet(
    frac: Float,
    isBipolar: Boolean,
    zeroFrac: Float
): Float {
    if (!isBipolar) return frac
    val dist = frac - zeroFrac
    val zone = 0.022f
    if (abs(dist) < zone) {
        val u = dist / zone
        return (zeroFrac + (u * 0.25f + u * u * u * 0.75f) * zone).coerceIn(0f, 1f)
    }
    return frac
}
