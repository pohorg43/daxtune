package com.daxtune.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/**
 * Official Material 3 Expressive thick-pill slider using `material3:1.6.0-alpha02`
 * `Slider(state)` + tall vertical bar `Thumb` + `Track` / `CenteredTrack` (for bipolar ranges).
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
    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val state = remember(valueRange, steps) {
        SliderState(clamped, steps, valueRange)
    }
    if (state.value != clamped) {
        state.value = clamped
    }
    val interactionSource = remember { MutableInteractionSource() }
    val colors = SliderDefaults.colors()
    val isBipolar = valueRange.start < 0f && valueRange.endInclusive > 0f

    Slider(
        state = state,
        onValueChange = { v ->
            state.value = v
            onValueChange(v)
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
                thumbSize = DpSize(4.dp, 36.dp)
            )
        },
        track = { sliderState ->
            if (isBipolar) {
                SliderDefaults.CenteredTrack(
                    sliderState = sliderState,
                    modifier = Modifier.height(18.dp),
                    enabled = enabled,
                    colors = colors,
                    thumbTrackGapSize = 6.dp,
                    trackInsideCornerSize = 4.dp,
                    trackCornerSize = 10.dp
                )
            } else {
                SliderDefaults.Track(
                    sliderState = sliderState,
                    modifier = Modifier.height(18.dp),
                    enabled = enabled,
                    colors = colors,
                    thumbTrackGapSize = 6.dp,
                    trackInsideCornerSize = 4.dp
                )
            }
        }
    )
}
