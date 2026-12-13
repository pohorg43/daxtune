package com.daxtune.ui.charts

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** Shared proportions for the compact COUI-style chart faders and frequency handles. */
object CouiChartFaderTokens {
    val TrackWidth = 14.dp
    const val DotRadiusRatio = 0.27f
    const val DragDotRadiusRatio = 0.33f
    val VerticalHandleWidth = 10.dp
    val VerticalHandleHeight = 26.dp
}

/** Returns a multiplier which smoothly animates the dot from 0.27w to 0.33w while dragging. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberCouiFaderDotScale(isDragging: Boolean): Float {
    return rememberCouiFaderDotScaleState(isDragging).value
}

/** A draw-phase animation handle for editors which must not recompose on every frame. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberCouiFaderDotScaleState(isDragging: Boolean): State<Float> = animateFloatAsState(
        targetValue = if (isDragging) {
            CouiChartFaderTokens.DragDotRadiusRatio / CouiChartFaderTokens.DotRadiusRatio
        } else {
            1f
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "couiFaderDotRadius"
    )

/** Maps [maxVal] to the top inset and [minVal] to the bottom inset. */
fun valueToFaderY(
    value: Float,
    minVal: Float,
    maxVal: Float,
    plotTop: Float,
    plotBottom: Float,
    r: Float
): Float {
    val lower = minOf(minVal, maxVal)
    val upper = maxOf(minVal, maxVal)
    val top = minOf(plotTop + r, plotBottom - r)
    val bottom = maxOf(plotTop + r, plotBottom - r)
    val span = (upper - lower).coerceAtLeast(0.000001f)
    val fraction = ((upper - value.coerceIn(lower, upper)) / span).coerceIn(0f, 1f)
    return top + fraction * (bottom - top)
}

/** Inverse of [valueToFaderY], clamped to the supplied value domain. */
fun faderYToValue(
    y: Float,
    minVal: Float,
    maxVal: Float,
    plotTop: Float,
    plotBottom: Float,
    r: Float
): Float {
    val lower = minOf(minVal, maxVal)
    val upper = maxOf(minVal, maxVal)
    val top = minOf(plotTop + r, plotBottom - r)
    val bottom = maxOf(plotTop + r, plotBottom - r)
    val height = (bottom - top).coerceAtLeast(0.000001f)
    val fraction = ((y.coerceIn(top, bottom) - top) / height).coerceIn(0f, 1f)
    return (upper - fraction * (upper - lower)).coerceIn(lower, upper)
}

/** Draws one radius-inset vertical fader with a compact capsule track and COUI-style value dot. */
fun DrawScope.drawCouiVerticalFader(
    centerX: Float,
    plotTop: Float,
    plotBottom: Float,
    zeroY: Float,
    valueY: Float,
    isUnipolarDown: Boolean,
    trackColor: Color,
    fillColor: Color,
    dotColor: Color,
    isSelected: Boolean,
    isDragging: Boolean,
    alpha: Float = 1f,
    dotScale: Float = 1f
) {
    val w = CouiChartFaderTokens.TrackWidth.toPx()
    val r = w / 2f
    val left = centerX - r
    val trackHeight = (plotBottom - plotTop).coerceAtLeast(0f)
    val clampedValueY = valueY.coerceIn(plotTop + r, plotBottom - r)
    val clampedZeroY = zeroY.coerceIn(plotTop + r, plotBottom - r)
    val trackAlpha = if (isSelected) 0.17f else 0.12f

    if (isDragging || isSelected) {
        val outlineWidth = if (isDragging) 3.dp.toPx() else 1.dp.toPx()
        val outlineAlpha = if (isDragging) 0.24f else 0.35f
        val expandedWidth = w + outlineWidth
        drawRoundRect(
            color = fillColor.copy(alpha = fillColor.alpha * outlineAlpha * alpha),
            topLeft = Offset(centerX - expandedWidth / 2f, plotTop - outlineWidth / 2f),
            size = Size(expandedWidth, trackHeight + outlineWidth),
            cornerRadius = CornerRadius(expandedWidth / 2f),
            style = Stroke(width = outlineWidth)
        )
    }

    drawRoundRect(
        color = trackColor.copy(alpha = trackColor.alpha * trackAlpha * alpha),
        topLeft = Offset(left, plotTop),
        size = Size(w, trackHeight),
        cornerRadius = CornerRadius(r, r)
    )

    val fillTop: Float
    val fillBottom: Float
    if (isUnipolarDown) {
        fillTop = plotTop
        fillBottom = clampedValueY + r
    } else {
        fillTop = minOf(clampedZeroY, clampedValueY) - r
        fillBottom = maxOf(clampedZeroY, clampedValueY) + r
    }
    drawRoundRect(
        color = fillColor.copy(alpha = fillColor.alpha * alpha),
        topLeft = Offset(left, fillTop),
        size = Size(w, (fillBottom - fillTop).coerceAtLeast(0f)),
        cornerRadius = CornerRadius(r, r)
    )

    drawCircle(
        color = dotColor.copy(alpha = dotColor.alpha * alpha),
        radius = w * CouiChartFaderTokens.DotRadiusRatio * dotScale,
        center = Offset(centerX, clampedValueY)
    )
}

/** Draws a compact vertical frequency capsule with an optional soft drag halo and center dot. */
fun DrawScope.drawCouiVerticalHandle(
    centerX: Float,
    centerY: Float,
    fillColor: Color,
    dotColor: Color,
    isDragging: Boolean,
    alpha: Float
) {
    val width = CouiChartFaderTokens.VerticalHandleWidth.toPx()
    val height = CouiChartFaderTokens.VerticalHandleHeight.toPx()
    val radius = width / 2f
    val center = Offset(centerX, centerY)
    if (isDragging) {
        val haloWidth = width + 8.dp.toPx()
        val haloHeight = height + 8.dp.toPx()
        drawRoundRect(
            color = fillColor.copy(alpha = fillColor.alpha * 0.22f * alpha),
            topLeft = Offset(centerX - haloWidth / 2f, centerY - haloHeight / 2f),
            size = Size(haloWidth, haloHeight),
            cornerRadius = CornerRadius(haloWidth / 2f)
        )
    }
    drawRoundRect(
        color = fillColor.copy(alpha = fillColor.alpha * alpha),
        topLeft = Offset(centerX - width / 2f, centerY - height / 2f),
        size = Size(width, height),
        cornerRadius = CornerRadius(radius, radius)
    )
    drawCircle(
        color = dotColor.copy(alpha = dotColor.alpha * alpha),
        radius = 2.2.dp.toPx(),
        center = center
    )
}
