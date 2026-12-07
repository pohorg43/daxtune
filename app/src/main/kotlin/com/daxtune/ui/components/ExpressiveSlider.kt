package com.daxtune.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Material 3 Expressive thick-pill slider (`material3:1.6.0-alpha02`) with genuine spring physics:
 * - Passes `steps = 0` to `SliderState` (handling detent snapping ourselves) so thumb & fill
 *   smoothly spring-glide with gentle elastic overshoot across steps, taps, resets, and drags!
 * - Bouncy spring morphing on Thumb (`4x36dp -> 2.5x44dp`) and Track (`18dp -> 21dp`) on press/drag.
 * - Subtle disableable taptic tick feedback on step crossings.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)

    val interactionSource = remember { MutableInteractionSource() }
    val isDragged by interactionSource.collectIsDraggedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isInteracting = isDragged || isPressed

    // Target value tracks external updates and snapped user gestures; spring animates visual thumb/track!
    var targetValue by remember(valueRange) { mutableFloatStateOf(clamped) }
    LaunchedEffect(clamped) {
        if (abs(targetValue - clamped) > 0.0001f) {
            targetValue = clamped
        }
    }

    val animatedValue by animateFloatAsState(
        targetValue = targetValue,
        animationSpec = spring(
            dampingRatio = if (isDragged) 0.72f else 0.62f,
            stiffness = if (isDragged) 650f else 480f
        ),
        label = "sliderValueSpring"
    )

    // Always steps=0 in SliderState so spring interpolation never gets quantized/killed mid-flight!
    val state = remember(valueRange) {
        SliderState(clamped, 0, valueRange)
    }
    val visualVal = animatedValue.coerceIn(valueRange.start, valueRange.endInclusive)
    if (abs(state.value - visualVal) > 0.00005f) {
        state.value = visualVal
    }

    // Track last haptic bucket so taptic ticks fire cleanly on step crossings without buzzing
    val hapticBucketCount = when {
        steps > 0 -> (steps + 1).coerceAtMost(48)
        span <= 32f -> span.roundToInt().coerceAtLeast(1)
        else -> 24
    }
    var lastHapticBucket by remember(valueRange, steps) {
        mutableIntStateOf((((clamped - valueRange.start) / span) * hapticBucketCount).roundToInt())
    }
    var lastNotifiedValue by remember(valueRange, steps) { mutableFloatStateOf(clamped) }

    // Bouncy M3 Expressive spring morphing for Thumb & Track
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
    val trackHeight by animateDpAsState(
        targetValue = if (isInteracting) 21.dp else 18.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "sliderTrackH"
    )

    val colors = SliderDefaults.colors()
    val isBipolar = valueRange.start < 0f && valueRange.endInclusive > 0f

    Slider(
        state = state,
        onValueChange = { raw ->
            val snapped = if (steps > 0) {
                val segments = steps + 1
                val idx = (((raw - valueRange.start) / span) * segments).roundToInt().coerceIn(0, segments)
                (valueRange.start + (idx.toFloat() / segments.toFloat()) * span)
                    .coerceIn(valueRange.start, valueRange.endInclusive)
            } else {
                raw.coerceIn(valueRange.start, valueRange.endInclusive)
            }

            targetValue = snapped

            val bucket = (((snapped - valueRange.start) / span) * hapticBucketCount).roundToInt()
            if (bucket != lastHapticBucket) {
                lastHapticBucket = bucket
                haptics.tick()
            }
            if (abs(snapped - lastNotifiedValue) > 0.0001f) {
                lastNotifiedValue = snapped
                onValueChange(snapped)
            }
        },
        enabled = enabled,
        colors = colors,
        interactionSource = interactionSource,
        modifier = modifier.fillMaxWidth(),
        thumb = {
            SliderDefaults.Thumb(
                interactionSource = interactionSource,
                colors = colors,
                enabled = enabled,
                thumbSize = DpSize(thumbWidth, thumbHeight)
            )
        },
        track = { sliderState ->
            if (isBipolar) {
                SliderDefaults.CenteredTrack(
                    sliderState = sliderState,
                    modifier = Modifier.height(trackHeight),
                    enabled = enabled,
                    colors = colors,
                    thumbTrackGapSize = 6.dp,
                    trackInsideCornerSize = 4.dp,
                    trackCornerSize = 10.dp
                )
            } else {
                SliderDefaults.Track(
                    sliderState = sliderState,
                    modifier = Modifier.height(trackHeight),
                    enabled = enabled,
                    colors = colors,
                    thumbTrackGapSize = 6.dp,
                    trackInsideCornerSize = 4.dp
                )
            }
        }
    )
}
