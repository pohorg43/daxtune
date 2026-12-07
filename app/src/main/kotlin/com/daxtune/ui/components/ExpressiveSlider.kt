package com.daxtune.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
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
 * Official Material 3 Expressive thick-pill slider (`material3:1.6.0-alpha02`) with:
 * - Spring-animated thumb morphing (4x36dp -> 2.5x42dp on press/drag via `MotionScheme.fastSpatialSpec()`)
 * - Spring-animated track plumpness (18dp -> 20dp on interaction)
 * - Spring value settling on programmatic changes / resets (instant 1:1 response while dragging)
 * - Subtle disableable taptic tick feedback on step crossings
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
    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val interactionSource = remember { MutableInteractionSource() }
    val isDragged by interactionSource.collectIsDraggedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isInteracting = isDragged || isPressed

    // Expressive spring value glide when value jumps programmatically (e.g., reset/preset/tap),
    // while keeping 0ms 1:1 tracking during active finger dragging!
    val animatedValue by animateFloatAsState(
        targetValue = clamped,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "sliderValueSpring"
    )
    val displayValue = if (isDragged) clamped else animatedValue

    val state = remember(valueRange, steps) {
        SliderState(clamped, steps, valueRange)
    }
    if (abs(state.value - displayValue) > 0.0001f) {
        state.value = displayValue
    }

    // Track last haptic bucket so taptic ticks fire cleanly on step crossings without buzzing
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1f)
    val hapticBucketCount = when {
        steps > 0 -> (steps + 1).coerceAtMost(48)
        span <= 32f -> span.roundToInt().coerceAtLeast(1)
        else -> 24
    }
    var lastHapticBucket by remember(valueRange, steps) {
        mutableIntStateOf((((clamped - valueRange.start) / span) * hapticBucketCount).roundToInt())
    }
    var lastNotifiedValue by remember(valueRange, steps) { mutableFloatStateOf(clamped) }

    // Expressive spring morphing for Thumb & Track
    val thumbWidth by animateDpAsState(
        targetValue = if (isInteracting) 2.5.dp else 4.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "sliderThumbW"
    )
    val thumbHeight by animateDpAsState(
        targetValue = if (isInteracting) 42.dp else 36.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "sliderThumbH"
    )
    val trackHeight by animateDpAsState(
        targetValue = if (isInteracting) 20.dp else 18.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "sliderTrackH"
    )

    val colors = SliderDefaults.colors()
    val isBipolar = valueRange.start < 0f && valueRange.endInclusive > 0f

    Slider(
        state = state,
        onValueChange = { v ->
            state.value = v
            val bucket = (((v - valueRange.start) / span) * hapticBucketCount).roundToInt()
            if (bucket != lastHapticBucket) {
                lastHapticBucket = bucket
                haptics.tick()
            }
            if (v != lastNotifiedValue) {
                lastNotifiedValue = v
                onValueChange(v)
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
