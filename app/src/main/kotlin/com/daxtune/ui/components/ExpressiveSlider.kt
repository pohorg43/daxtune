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
 * Material 3 Expressive thick-pill slider with critically damped (zero-overshoot) physics:
 * - Discrete sliders with ticks (`steps in 1..16`): single continuous `thumbAnim` latches cleanly to
 *   each tick, gently flexing in the direction the finger pulls away from the tick center, and gliding
 *   forward directly from its current position into the next tick with `DampingRatioNoBouncy` (no
 *   backward kick, no overshoot bounce).
 * - Continuous / fine-stepped sliders (`steps == 0` or `steps > 16`, e.g. EQ -12..+12 dB): 0 ms direct
 *   linear finger tracking with a crisp magnetic snap-zone at 0.0 dB on bipolar tracks.
 * - Track edges: volume-preserving rubber-band stretch on overscroll with smooth non-bouncy rebound.
 * - Scroll-safe: vertical swipes pass cleanly through to parent verticalScroll / LazyColumn.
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

    // Single unified thumb position (0..1) — eliminates jump-back discontinuities completely.
    val thumbAnim = remember { Animatable(externalFrac) }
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

    // Smoothly glide to external changes (Reset, -0.5/+0.5 dB, band switch) when not dragging
    LaunchedEffect(externalFrac, isInteracting) {
        if (!isInteracting) {
            lastNotifiedValue = clamped
            lastHapticBucket = (externalFrac * hapticBucketCount).roundToInt()
            if (abs(thumbAnim.targetValue - externalFrac) > 0.0005f) {
                thumbAnim.animateTo(
                    targetValue = externalFrac,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = 700f
                    )
                )
            }
        }
    }

    // Crisp M3 Expressive morphing for Thumb & Track (no unwanted bounce)
    val thumbWidth by animateDpAsState(
        targetValue = if (isInteracting) 2.5.dp else 4.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "sliderThumbW"
    )
    val thumbHeight by animateDpAsState(
        targetValue = if (isInteracting) 44.dp else 36.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "sliderThumbH"
    )
    val baseTrackHeight by animateDpAsState(
        targetValue = if (isInteracting) 21.dp else 18.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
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
                    val effectiveFrac = if (!currentIsDiscrete && currentIsBipolar) {
                        applyBipolarZeroMagnet(clampedFrac, true, currentZeroFrac)
                    } else {
                        clampedFrac
                    }
                    val snappedVal = snapFractionToValue(effectiveFrac, range, st)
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

                    // Phase 1: Snappy Tap vs Horizontal Drag vs Vertical Scroll (45ms press latch)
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
                            hopJob = scope.launch {
                                thumbAnim.animateTo(
                                    targetValue = snappedFrac,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = 850f
                                    )
                                )
                            }
                        }

                        is SliderGestureMode.Drag -> {
                            isInteracting = true
                            releaseStretchJob?.cancel()

                            var latchedStepIdx = Int.MIN_VALUE
                            var finalSnappedFrac = thumbAnim.value
                            // Tracks whether finger has crossed or moved away from the newly latched tick center
                            // so thumb never pulls backward right after hopping into a tick.
                            var enteredSideSign = 0f
                            var flexUnlocked = false
                            var prevFingerFrac = xToRawFraction(mode.x).coerceIn(0f, 1f)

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
                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    edgeStretch.snapTo(targetStretch)
                                }

                                val clampedFrac = rawFrac.coerceIn(0f, 1f)
                                val fingerDelta = clampedFrac - prevFingerFrac
                                prevFingerFrac = clampedFrac

                                val (stepIdx, snappedFrac) = emitFromFraction(rawFrac, fireHaptics = true)
                                finalSnappedFrac = snappedFrac

                                if (currentIsDiscrete) {
                                    if (stepIdx != latchedStepIdx) {
                                        latchedStepIdx = stepIdx
                                        val deltaToTick = clampedFrac - snappedFrac
                                        enteredSideSign = sign(deltaToTick)
                                        // On initial touch right next to a tick, allow flex once finger moves past center
                                        flexUnlocked = abs(deltaToTick) < 0.005f
                                        // Glide smoothly forward directly from current thumbAnim.value with zero bounce!
                                        hopJob = scope.launch {
                                            thumbAnim.animateTo(
                                                targetValue = snappedFrac,
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                    stiffness = 1050f
                                                )
                                            )
                                        }
                                    } else {
                                        val deltaFromTick = clampedFrac - snappedFrac
                                        if (!flexUnlocked) {
                                            // Unlock subtle magnetic flex once finger passes tick center OR reverses away from it
                                            val crossedCenter = enteredSideSign == 0f || sign(deltaFromTick) != enteredSideSign
                                            val reversingAway = enteredSideSign != 0f &&
                                                sign(fingerDelta) == enteredSideSign &&
                                                abs(fingerDelta) > 0.003f
                                            if (crossedCenter || reversingAway) {
                                                flexUnlocked = true
                                            }
                                        }
                                        if (flexUnlocked && hopJob?.isActive != true) {
                                            val stepWidth = 1f / (currentSteps + 1).toFloat()
                                            val clampedDelta = deltaFromTick.coerceIn(-stepWidth * 0.5f, stepWidth * 0.5f)
                                            val flexTarget = (snappedFrac + clampedDelta * 0.24f).coerceIn(0f, 1f)
                                            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                thumbAnim.snapTo(flexTarget)
                                            }
                                        }
                                    }
                                } else {
                                    // Continuous / fine-stepped mode (EQ, Bass, Hz): 0 ms direct linear tracking
                                    val directFrac = applyBipolarZeroMagnet(
                                        frac = clampedFrac,
                                        isBipolar = currentIsBipolar,
                                        zeroFrac = currentZeroFrac
                                    )
                                    if (isFirst && abs(thumbAnim.value - directFrac) > 0.04f) {
                                        hopJob = scope.launch {
                                            thumbAnim.animateTo(
                                                targetValue = directFrac,
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                    stiffness = 1400f
                                                )
                                            )
                                        }
                                    } else {
                                        hopJob?.cancel()
                                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                            thumbAnim.snapTo(directFrac)
                                        }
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
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = 650f
                                        )
                                    )
                                }
                                hopJob = scope.launch {
                                    thumbAnim.animateTo(
                                        targetValue = finalSnappedFrac,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = 900f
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

        val frac = thumbAnim.value.coerceIn(0f, 1f)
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
    val snapDeadzone = 0.012f
    if (abs(dist) <= snapDeadzone) return zeroFrac
    val pullZone = 0.036f
    if (abs(dist) < pullZone) {
        val u = ((abs(dist) - snapDeadzone) / (pullZone - snapDeadzone)).coerceIn(0f, 1f)
        val eased = u * u
        return (zeroFrac + sign(dist) * eased * pullZone).coerceIn(0f, 1f)
    }
    return frac
}
