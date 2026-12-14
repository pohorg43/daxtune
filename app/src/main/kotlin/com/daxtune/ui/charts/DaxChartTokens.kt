package com.daxtune.ui.charts

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daxtune.ui.theme.DaxTextStyles

/** Shared chart chrome. The plot never paints into the HUD strip above [PlotTopWithHud]. */
object DaxChartTokens {
    val CornerRadius = 20.dp
    val HudTopPadding = 8.dp
    val HudEndPadding = 10.dp
    val PlotTopWithHud = 40.dp
    val PlotLeftWithYAxis = 34.dp
    val PlotRightPad = 16.dp
    val PlotBottomWithXAxis = 26.dp
}

@Composable
fun rememberChartAxisLabelStyle(): TextStyle {
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    return remember(onSurfaceVariant) {
        DaxTextStyles.monoLabelSmall.copy(
            color = onSurfaceVariant.copy(alpha = 0.65f),
            fontSize = 9.5.sp,
            lineHeight = TextUnit.Unspecified,
            letterSpacing = TextUnit.Unspecified,
            fontWeight = FontWeight.Normal
        )
    }
}

@Composable
fun DaxChartSurface(
    isLocked: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(DaxChartTokens.CornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isLocked) 0.35f else 0.60f)
        )
    ) {
        Box(content = content)
    }
}

@Composable
fun DaxChartHud(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    Surface(
        // Paint the pill at the animated bounds, outside the target-sized content.
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.86f))
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = 2600f
                ),
                alignment = Alignment.TopEnd
            ),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

@Composable
fun DaxChartHudDot(color: Color, modifier: Modifier = Modifier) {
    Box(modifier = modifier.size(8.dp).background(color, CircleShape))
}

@Composable
internal fun DaxChartHudDot(inactive: Color, active: Color, mix: State<Float>) {
    Canvas(Modifier.size(8.dp)) { drawCircle(lerp(inactive, active, mix.value)) }
}

@Composable
fun DaxChartHudText(
    text: String,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Text(
        text = text,
        color = color,
        style = DaxTextStyles.monoLabelSmall,
        maxLines = 1,
        softWrap = false
    )
}

/** Keep the handle intact so animated frames invalidate drawing, not the whole editor. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberChartEnabledMixState(enabled: Boolean, label: String): State<Float> = animateFloatAsState(
    targetValue = if (enabled) 1f else 0f,
    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
    label = label
)

/** Shared node treatment for editable response curves and control points. */
fun DrawScope.drawDaxChartNode(
    center: Offset,
    fillColor: Color,
    surfaceBg: Color,
    contentColor: Color,
    radiusPx: Float,
    isSelected: Boolean,
    isDragging: Boolean,
    alpha: Float = 1f,
    labelLayout: TextLayoutResult? = null
) {
    if (isSelected || isDragging) {
        drawCircle(
            color = fillColor.copy(alpha = fillColor.alpha * (if (isDragging) 0.28f else 0.18f) * alpha),
            radius = radiusPx + (if (isDragging) 8.dp else 5.dp).toPx(),
            center = center
        )
    }
    drawCircle(
        color = surfaceBg.copy(alpha = 1f),
        radius = radiusPx + 1.5.dp.toPx(),
        center = center
    )
    drawCircle(
        color = fillColor.copy(alpha = fillColor.alpha * alpha),
        radius = radiusPx,
        center = center
    )
    if (labelLayout != null) {
        drawText(
            textLayoutResult = labelLayout,
            topLeft = Offset(
                center.x - labelLayout.size.width / 2f,
                center.y - labelLayout.size.height / 2f
            ),
            color = contentColor.copy(alpha = contentColor.alpha * alpha)
        )
    } else {
        drawCircle(
            color = contentColor.copy(alpha = contentColor.alpha * alpha),
            radius = (radiusPx * 0.32f).coerceIn(2.dp.toPx(), 3.dp.toPx()),
            center = center
        )
    }
}

@Stable
data class AdaptiveAxisState(val targetBound: Float, val animatedBoundState: State<Float>) {
    val animatedBound: Float get() = animatedBoundState.value
}

private class FloatHolder(var value: Float)

/** Discrete hysteresis, kept independent of animation and geometry for deterministic boundaries. */
internal fun adaptiveAxisTarget(
    previousBound: Float,
    peakValue: Float,
    steps: List<Float>,
    isGestureActive: Boolean,
    expandMargin: Float,
    shrinkMargin: Float
): Float {
    val peak = if (peakValue.isNaN()) 0f else peakValue.coerceAtLeast(0f)
    var index = steps.indexOfFirst { it >= previousBound }.let {
        if (it < 0) steps.lastIndex else it
    }
    while (index < steps.lastIndex && peak > steps[index] - expandMargin) index++
    if (!isGestureActive) {
        while (index > 0 && peak < steps[index - 1] - shrinkMargin) index--
    }
    return steps[index]
}

/**
 * Labels use [AdaptiveAxisState.targetBound]; drawing and pointer mapping use animatedBound.
 * Expansion is immediate, but an active gesture can never cause the scale to shrink.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberAdaptiveAxisBound(
    peakValue: Float,
    steps: List<Float>,
    isGestureActive: Boolean,
    expandMargin: Float = 0.5f,
    shrinkMargin: Float = 2.0f,
    label: String = "chartAxis"
): AdaptiveAxisState {
    val axisSteps = remember(steps) {
        require(steps.isNotEmpty() && steps.all { it.isFinite() && it > 0f })
        require(steps.zipWithNext().all { (lower, upper) -> lower < upper })
        steps.toList()
    }
    require(expandMargin.isFinite() && expandMargin >= 0f)
    require(shrinkMargin.isFinite() && shrinkMargin >= 0f)
    val previousBound = remember(axisSteps) { FloatHolder(axisSteps.first()) }
    val targetBound = adaptiveAxisTarget(
        previousBound.value, peakValue, axisSteps, isGestureActive, expandMargin, shrinkMargin
    )
    previousBound.value = targetBound
    val animatedBoundState = animateFloatAsState(
        targetValue = targetBound,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = label
    )
    return AdaptiveAxisState(targetBound, animatedBoundState)
}
