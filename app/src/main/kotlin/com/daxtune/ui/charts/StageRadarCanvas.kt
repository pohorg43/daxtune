package com.daxtune.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.ui.components.rememberDaxHaptics
import com.daxtune.ui.theme.DaxTextStyles
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private const val STAGE_HP_ANGLE_MIN = 0
private const val STAGE_HP_ANGLE_MAX = 90
private const val STAGE_DIST_MIN = 4
private const val STAGE_DIST_MAX = 64
private const val STAGE_SP_ANGLE_MIN = 0
private const val STAGE_SP_ANGLE_MAX = 30
private const val STAGE_SP_VISUAL_MAX_DEG = 66f
private const val STAGE_HP_VISUAL_MAX_DEG = 85f

/**
 * Single source of truth for the working stage radius, shared by drawing and
 * pointer hit-testing/mapping so both always agree. The working radius is the
 * smaller of the width- and top-limited radii reduced by [shrinkPx]
 * (12.dp.toPx() at the call sites), leaving room for the outer angle labels.
 */
private fun stageWorkingMaxRadiusPx(
    width: Float,
    height: Float,
    sidePadPx: Float,
    bottomReservedPx: Float,
    plotTopPx: Float,
    selectedHaloRadiusPx: Float,
    headHeightPx: Float,
    shrinkPx: Float
): Float {
    val byWidth = (width / 2f - sidePadPx - selectedHaloRadiusPx).coerceAtLeast(1f)
    val byTop = (height - bottomReservedPx - plotTopPx - selectedHaloRadiusPx - headHeightPx * 0.2f)
        .coerceAtLeast(1f)
    return (minOf(byWidth, byTop) - shrinkPx).coerceAtLeast(1f)
}

private enum class StageDragKind { HEADPHONE, FRONT, HEIGHT, SURROUND }

/**
 * Top-down UI parameter visualization for the stage controls. Angles are shown from the
 * upward vertical and every editable group is drawn as a mirrored pair about the vertical
 * center line, so changing one node mirrors to the other side. This canvas only edits the
 * parameters passed in; it makes no claim about the downstream DSP or acoustic result.
 */
@Composable
fun StageRadarCanvas(
    isHeadphoneRoute: Boolean,
    headphoneLrAngle: Int,
    sourceDistance: Int,
    frontAngle: Int,
    heightAngle: Int,
    surroundAngle: Int,
    virtualizerEnabled: Boolean,
    isLocked: Boolean,
    onHeadphonePositionChanged: (angle: Int, distance: Int) -> Unit,
    onFrontAngleChanged: (Int) -> Unit,
    onHeightAngleChanged: (Int) -> Unit,
    onSurroundAngleChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberDaxHaptics()
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val onTertiary = MaterialTheme.colorScheme.onTertiary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val chartBackground = MaterialTheme.colorScheme.surfaceContainerLowest
    val surroundColor = rememberComplexEqRightColor()

    // State, not a plain Float: Canvas/HUD read .value so the disabled fade
    // redraws without recomposing the whole card (interp + alpha stay in Canvas).
    val activeMixState: State<Float> = rememberChartEnabledMixState(
        virtualizerEnabled,
        "stageActiveMix"
    )

    var dragKind by remember { mutableStateOf<StageDragKind?>(null) }
    var liveHpAngle by remember { mutableIntStateOf(0) }
    var liveHpDistance by remember { mutableIntStateOf(0) }
    var liveFrontAngle by remember { mutableIntStateOf(0) }
    var liveHeightAngle by remember { mutableIntStateOf(0) }
    var liveSurroundAngle by remember { mutableIntStateOf(0) }

    val latestIsHeadphoneRoute by rememberUpdatedState(isHeadphoneRoute)
    val latestHpAngle by rememberUpdatedState(headphoneLrAngle.coerceIn(STAGE_HP_ANGLE_MIN, STAGE_HP_ANGLE_MAX))
    val latestDistance by rememberUpdatedState(sourceDistance.coerceIn(STAGE_DIST_MIN, STAGE_DIST_MAX))
    val latestFrontAngle by rememberUpdatedState(frontAngle.coerceIn(STAGE_SP_ANGLE_MIN, STAGE_SP_ANGLE_MAX))
    val latestHeightAngle by rememberUpdatedState(heightAngle.coerceIn(STAGE_SP_ANGLE_MIN, STAGE_SP_ANGLE_MAX))
    val latestSurroundAngle by rememberUpdatedState(surroundAngle.coerceIn(STAGE_SP_ANGLE_MIN, STAGE_SP_ANGLE_MAX))
    val latestLocked by rememberUpdatedState(isLocked)
    val latestOnHeadphone by rememberUpdatedState(onHeadphonePositionChanged)
    val latestOnFront by rememberUpdatedState(onFrontAngleChanged)
    val latestOnHeight by rememberUpdatedState(onHeightAngleChanged)
    val latestOnSurround by rememberUpdatedState(onSurroundAngleChanged)
    val latestHaptics by rememberUpdatedState(haptics)

    val sidePadPx = with(density) { 16.dp.toPx() }
    val plotTopPx = with(density) { (DaxChartTokens.PlotTopWithHud + 16.dp).toPx() }
    val bottomReservedPx = with(density) { 26.dp.toPx() }
    val hitRadiusPx = with(density) { 28.dp.toPx() }
    val nodeRadiusPx = with(density) { 10.5.dp.toPx() }
    val activeNodeRadiusPx = with(density) { 12.dp.toPx() }
    val selectedHaloRadiusPx = with(density) { 17.dp.toPx() }
    val headWidthPx = with(density) { 34.dp.toPx() }
    val headHeightPx = with(density) { 26.dp.toPx() }
    // Working-radius shrink and outer-label clearance, in px at the call site.
    val workingRadiusShrinkPx = with(density) { 12.dp.toPx() }
    val angleLabelRadiusOffsetPx = with(density) { 18.dp.toPx() }
    val angleLabelMarginPx = with(density) { 10.dp.toPx() }
    val rayDash = remember(density) {
        PathEffect.dashPathEffect(
            with(density) { floatArrayOf(4.dp.toPx(), 4.dp.toPx()) },
            0f
        )
    }
    // Cached frame geometry: the ring fractions / ray angles are constant, so
    // hoisting them avoids per-frame listOf allocations in Canvas.
    val hpRingFractions = remember { floatArrayOf(0.33f, 0.66f, 1f) }
    val hpRayAnglesDeg = remember {
        floatArrayOf(0f, STAGE_HP_VISUAL_MAX_DEG / 2f, STAGE_HP_VISUAL_MAX_DEG)
    }
    val spRayAnglesDeg = remember {
        floatArrayOf(0f, STAGE_SP_VISUAL_MAX_DEG / 2f, STAGE_SP_VISUAL_MAX_DEG)
    }
    val spRingFractions = remember { floatArrayOf(0.96f, 0.68f, 0.40f) }
    val bothSides = remember { floatArrayOf(-1f, 1f) }
    val rightSideOnly = remember { floatArrayOf(1f) }

    // Density-derived geometry is refreshed through updated state as well, so the
    // stable pointerInput(Unit) block reads current values after density changes.
    val latestSidePadPx by rememberUpdatedState(sidePadPx)
    val latestPlotTopPx by rememberUpdatedState(plotTopPx)
    val latestBottomReservedPx by rememberUpdatedState(bottomReservedPx)
    val latestHitRadiusPx by rememberUpdatedState(hitRadiusPx)
    val latestSelectedHaloRadiusPx by rememberUpdatedState(selectedHaloRadiusPx)
    val latestHeadHeightPx by rememberUpdatedState(headHeightPx)
    val latestWorkingRadiusShrinkPx by rememberUpdatedState(workingRadiusShrinkPx)

    fun maxRadiusPx(width: Float, height: Float): Float =
        stageWorkingMaxRadiusPx(
            width = width,
            height = height,
            sidePadPx = sidePadPx,
            bottomReservedPx = bottomReservedPx,
            plotTopPx = plotTopPx,
            selectedHaloRadiusPx = selectedHaloRadiusPx,
            headHeightPx = headHeightPx,
            shrinkPx = workingRadiusShrinkPx
        )

    fun speakerVisualAngle(angle: Int): Float =
        angle.coerceIn(STAGE_SP_ANGLE_MIN, STAGE_SP_ANGLE_MAX) *
            (STAGE_SP_VISUAL_MAX_DEG / STAGE_SP_ANGLE_MAX)

    fun headphoneVisualAngle(angle: Int): Float =
        angle.coerceIn(STAGE_HP_ANGLE_MIN, STAGE_HP_ANGLE_MAX) *
            (STAGE_HP_VISUAL_MAX_DEG / STAGE_HP_ANGLE_MAX)

    fun polarPoint(
        centerX: Float,
        centerY: Float,
        angleDeg: Float,
        radiusPx: Float,
        sign: Float
    ): Offset {
        val rad = angleDeg * PI.toFloat() / 180f
        return Offset(
            x = centerX + sign * radiusPx * sin(rad),
            y = centerY - radiusPx * cos(rad)
        )
    }

    // Min working radius (22% of max): distance 4 (closest) maps to minR, not to
    // the centre, so node pairs never collapse onto the listener head; the inverse
    // below preserves the same distance meaning and clamping.
    fun headphoneRadiusPx(distance: Int, maxRadius: Float): Float {
        val minR = maxRadius * 0.22f
        val frac = (distance.coerceIn(STAGE_DIST_MIN, STAGE_DIST_MAX) - STAGE_DIST_MIN).toFloat() /
            (STAGE_DIST_MAX - STAGE_DIST_MIN).toFloat()
        return minR + frac.coerceIn(0f, 1f) * (maxRadius - minR)
    }

    fun headphoneRaysAngleFromPosition(
        centerX: Float,
        centerY: Float,
        pos: Offset,
        maxRadius: Float
    ): Pair<Int, Int> {
        val dx = pos.x - centerX
        val dy = pos.y - centerY
        val radius = hypot(dx, dy)
        val visualAngle = (atan2(abs(dx), -dy) * 180f / PI.toFloat())
            .coerceIn(0f, STAGE_HP_VISUAL_MAX_DEG)
        val angle = (visualAngle * STAGE_HP_ANGLE_MAX / STAGE_HP_VISUAL_MAX_DEG)
            .roundToInt().coerceIn(STAGE_HP_ANGLE_MIN, STAGE_HP_ANGLE_MAX)
        val minR = maxRadius * 0.22f
        val distFrac = if (maxRadius > 1f) {
            ((radius - minR) / (maxRadius - minR)).coerceIn(0f, 1f)
        } else {
            0f
        }
        val distance = (STAGE_DIST_MIN + distFrac * (STAGE_DIST_MAX - STAGE_DIST_MIN)).roundToInt()
            .coerceIn(STAGE_DIST_MIN, STAGE_DIST_MAX)
        return angle to distance
    }

    fun speakerAngleFromPosition(centerX: Float, centerY: Float, pos: Offset): Int {
        val dx = pos.x - centerX
        val dy = pos.y - centerY
        val visualAngle = (atan2(abs(dx), -dy) * 180f / PI.toFloat())
            .coerceIn(0f, STAGE_SP_VISUAL_MAX_DEG)
        return (visualAngle * STAGE_SP_ANGLE_MAX / STAGE_SP_VISUAL_MAX_DEG)
            .roundToInt().coerceIn(STAGE_SP_ANGLE_MIN, STAGE_SP_ANGLE_MAX)
    }

    val clampedHpAngle = headphoneLrAngle.coerceIn(STAGE_HP_ANGLE_MIN, STAGE_HP_ANGLE_MAX)
    val clampedDistance = sourceDistance.coerceIn(STAGE_DIST_MIN, STAGE_DIST_MAX)
    val clampedFront = frontAngle.coerceIn(STAGE_SP_ANGLE_MIN, STAGE_SP_ANGLE_MAX)
    val clampedHeight = heightAngle.coerceIn(STAGE_SP_ANGLE_MIN, STAGE_SP_ANGLE_MAX)
    val clampedSurround = surroundAngle.coerceIn(STAGE_SP_ANGLE_MIN, STAGE_SP_ANGLE_MAX)

    val headphoneHudText = stringResource(
        R.string.stage_headphone_hud,
        clampedHpAngle,
        clampedDistance
    )
    val frontShort = stringResource(R.string.stage_front_short)
    val heightShort = stringResource(R.string.stage_height_short)
    val surroundShort = stringResource(R.string.stage_surround_short)
    val frontLabel = stringResource(R.string.stage_front)
    val heightLabel = stringResource(R.string.stage_height)
    val surroundLabel = stringResource(R.string.stage_surround)

    val frontShortHud = stringResource(R.string.stage_angle_hud, frontShort, clampedFront)
    val heightShortHud = stringResource(R.string.stage_angle_hud, heightShort, clampedHeight)
    val surroundShortHud = stringResource(R.string.stage_angle_hud, surroundShort, clampedSurround)
    val frontFullHud = stringResource(R.string.stage_angle_hud, frontLabel, clampedFront)
    val heightFullHud = stringResource(R.string.stage_angle_hud, heightLabel, clampedHeight)
    val surroundFullHud = stringResource(R.string.stage_angle_hud, surroundLabel, clampedSurround)

    val hudText = if (isHeadphoneRoute) {
        if (dragKind == StageDragKind.HEADPHONE) {
            stringResource(
                R.string.stage_headphone_hud,
                liveHpAngle.coerceIn(STAGE_HP_ANGLE_MIN, STAGE_HP_ANGLE_MAX),
                liveHpDistance.coerceIn(STAGE_DIST_MIN, STAGE_DIST_MAX)
            )
        } else {
            headphoneHudText
        }
    } else {
        when (dragKind) {
            StageDragKind.FRONT -> stringResource(R.string.stage_angle_hud, frontLabel, liveFrontAngle)
            StageDragKind.HEIGHT -> stringResource(R.string.stage_angle_hud, heightLabel, liveHeightAngle)
            StageDragKind.SURROUND -> stringResource(R.string.stage_angle_hud, surroundLabel, liveSurroundAngle)
            else -> frontShortHud + " · " + heightShortHud + " · " + surroundShortHud
        }
    }

    val summaryText = if (isHeadphoneRoute) {
        headphoneHudText
    } else {
        frontFullHud + " · " + heightFullHud + " · " + surroundFullHud
    }

    val labelLLayout = remember(textMeasurer, onPrimary) {
        textMeasurer.measure("L", DaxTextStyles.monoLabelSmall.copy(color = onPrimary))
    }
    val labelRLayout = remember(textMeasurer, onPrimary) {
        textMeasurer.measure("R", DaxTextStyles.monoLabelSmall.copy(color = onPrimary))
    }
    val frontNodeLayout = remember(textMeasurer, frontShort, onPrimary) {
        textMeasurer.measure(frontShort, DaxTextStyles.monoLabelSmall.copy(color = onPrimary))
    }
    val heightNodeLayout = remember(textMeasurer, heightShort, onTertiary) {
        textMeasurer.measure(heightShort, DaxTextStyles.monoLabelSmall.copy(color = onTertiary))
    }
    val surroundNodeText = if (surroundColor.luminance() > 0.5f) Color(0xFF201304) else onPrimary
    val surroundNodeLayout = remember(textMeasurer, surroundShort, surroundNodeText) {
        textMeasurer.measure(surroundShort, DaxTextStyles.monoLabelSmall.copy(color = surroundNodeText))
    }
    val angleLabelStyle = rememberChartAxisLabelStyle()
    val speakerAngleLayouts = remember(textMeasurer, angleLabelStyle) {
        listOf(0, 15, 30).map { angle -> angle to textMeasurer.measure("$angle°", angleLabelStyle) }
    }
    val headphoneAngleLayouts = remember(textMeasurer, angleLabelStyle) {
        listOf(0, 45, 90).map { angle -> angle to textMeasurer.measure("$angle°", angleLabelStyle) }
    }

    val chartShape = RoundedCornerShape(DaxChartTokens.CornerRadius)

    DaxChartSurface(
        isLocked = isLocked,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier.semantics { contentDescription = summaryText }
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(228.dp)
                    .clip(chartShape)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (latestLocked) return@awaitEachGesture
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            if (w <= 1f || h <= 1f) return@awaitEachGesture
                            val centerX = w / 2f
                            val centerY = h - latestBottomReservedPx
                            val maxRadius = stageWorkingMaxRadiusPx(
                                width = w,
                                height = h,
                                sidePadPx = latestSidePadPx,
                                bottomReservedPx = latestBottomReservedPx,
                                plotTopPx = latestPlotTopPx,
                                selectedHaloRadiusPx = latestSelectedHaloRadiusPx,
                                headHeightPx = latestHeadHeightPx,
                                shrinkPx = latestWorkingRadiusShrinkPx
                            )

                            val isHp = latestIsHeadphoneRoute
                            val kind: StageDragKind
                            var lastHpAngle = 0
                            var lastHpDistance = 0
                            var lastAngle = 0
                            var lastTickAngle = 0
                            var lastTickDistance = 0

                            if (isHp) {
                                val radius = headphoneRadiusPx(latestDistance, maxRadius)
                                val visualAngle = headphoneVisualAngle(latestHpAngle)
                                val leftNode = polarPoint(centerX, centerY, visualAngle, radius, -1f)
                                val rightNode = polarPoint(centerX, centerY, visualAngle, radius, 1f)
                                val leftDist = hypot(leftNode.x - down.position.x, leftNode.y - down.position.y)
                                val rightDist = hypot(rightNode.x - down.position.x, rightNode.y - down.position.y)
                                val nearest = minOf(leftDist, rightDist)
                                if (nearest > latestHitRadiusPx) return@awaitEachGesture
                                kind = StageDragKind.HEADPHONE
                                lastHpAngle = latestHpAngle
                                lastHpDistance = latestDistance
                                lastTickAngle = lastHpAngle
                                lastTickDistance = lastHpDistance
                            } else {
                                val frontR = maxRadius * 0.96f
                                val surroundR = maxRadius * 0.68f
                                val heightR = maxRadius * 0.40f
                                val frontVisual = speakerVisualAngle(latestFrontAngle)
                                val heightVisual = speakerVisualAngle(latestHeightAngle)
                                val surroundVisual = speakerVisualAngle(latestSurroundAngle)
                                val frontL = polarPoint(centerX, centerY, frontVisual, frontR, -1f)
                                val frontRgt = polarPoint(centerX, centerY, frontVisual, frontR, 1f)
                                val heightL = polarPoint(centerX, centerY, heightVisual, heightR, -1f)
                                val heightRgt = polarPoint(centerX, centerY, heightVisual, heightR, 1f)
                                val surroundL = polarPoint(centerX, centerY, surroundVisual, surroundR, -1f)
                                val surroundRgt = polarPoint(centerX, centerY, surroundVisual, surroundR, 1f)

                                val candidates = listOf(
                                    StageDragKind.FRONT to minOf(
                                        hypot(frontL.x - down.position.x, frontL.y - down.position.y),
                                        hypot(frontRgt.x - down.position.x, frontRgt.y - down.position.y)
                                    ),
                                    StageDragKind.HEIGHT to minOf(
                                        hypot(heightL.x - down.position.x, heightL.y - down.position.y),
                                        hypot(heightRgt.x - down.position.x, heightRgt.y - down.position.y)
                                    ),
                                    StageDragKind.SURROUND to minOf(
                                        hypot(surroundL.x - down.position.x, surroundL.y - down.position.y),
                                        hypot(surroundRgt.x - down.position.x, surroundRgt.y - down.position.y)
                                    )
                                )
                                val best = candidates.minByOrNull { it.second } ?: return@awaitEachGesture
                                if (best.second > latestHitRadiusPx) return@awaitEachGesture
                                kind = best.first
                                lastAngle = when (kind) {
                                    StageDragKind.FRONT -> latestFrontAngle
                                    StageDragKind.HEIGHT -> latestHeightAngle
                                    StageDragKind.SURROUND -> latestSurroundAngle
                                    StageDragKind.HEADPHONE -> 0
                                }
                                lastTickAngle = lastAngle
                            }

                            down.consume()
                            dragKind = kind
                            if (kind == StageDragKind.HEADPHONE) {
                                liveHpAngle = lastHpAngle
                                liveHpDistance = lastHpDistance
                            } else {
                                when (kind) {
                                    StageDragKind.FRONT -> liveFrontAngle = lastAngle
                                    StageDragKind.HEIGHT -> liveHeightAngle = lastAngle
                                    StageDragKind.SURROUND -> liveSurroundAngle = lastAngle
                                    StageDragKind.HEADPHONE -> Unit
                                }
                            }
                            latestHaptics.click()

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    change.consume()
                                    if (kind == StageDragKind.HEADPHONE) {
                                        val sampled = headphoneRaysAngleFromPosition(centerX, centerY, change.position, maxRadius)
                                        val newAngle = sampled.first
                                        val newDistance = sampled.second
                                        liveHpAngle = newAngle
                                        liveHpDistance = newDistance
                                        if (newAngle != lastHpAngle || newDistance != lastHpDistance) {
                                            if (newAngle != lastTickAngle) {
                                                lastTickAngle = newAngle
                                                latestHaptics.tick()
                                            }
                                            if (newDistance != lastTickDistance) {
                                                lastTickDistance = newDistance
                                                if (newAngle == lastHpAngle) {
                                                    latestHaptics.tick()
                                                }
                                            }
                                            lastHpAngle = newAngle
                                            lastHpDistance = newDistance
                                            latestOnHeadphone(newAngle, newDistance)
                                        }
                                    } else {
                                        val newAngle = speakerAngleFromPosition(centerX, centerY, change.position)
                                        liveFrontAngle = if (kind == StageDragKind.FRONT) newAngle else liveFrontAngle
                                        liveHeightAngle = if (kind == StageDragKind.HEIGHT) newAngle else liveHeightAngle
                                        liveSurroundAngle = if (kind == StageDragKind.SURROUND) newAngle else liveSurroundAngle
                                        if (newAngle != lastAngle) {
                                            if (newAngle != lastTickAngle) {
                                                lastTickAngle = newAngle
                                                latestHaptics.tick()
                                            }
                                            lastAngle = newAngle
                                            when (kind) {
                                                StageDragKind.FRONT -> latestOnFront(newAngle)
                                                StageDragKind.HEIGHT -> latestOnHeight(newAngle)
                                                StageDragKind.SURROUND -> latestOnSurround(newAngle)
                                                StageDragKind.HEADPHONE -> Unit
                                            }
                                        }
                                    }
                                }
                            } finally {
                                dragKind = null
                            }
                        }
                    }
            ) {
                // activeMixState is read in the draw phase so disabled-virtualizer
                // drawings fade/gray without the HUD text inheriting the low alpha
                // (the unused suppressed placeholder from the old layout is gone).
                val activeMix = activeMixState.value
                val overallAlpha = 0.45f + 0.55f * activeMix
                val grayPrimary = lerp(onSurfaceVariant, primary, activeMix)
                val grayTertiary = lerp(onSurfaceVariant, tertiary, activeMix)
                val graySurround = lerp(onSurfaceVariant, surroundColor, activeMix)
                val w = size.width
                val h = size.height
                if (w <= 1f || h <= 1f) return@Canvas
                val centerX = w / 2f
                val centerY = h - bottomReservedPx
                val maxRadius = maxRadiusPx(w, h)
                val plotBottom = h
                // Live angles resolved OUTSIDE the clip: sectors (inside) and the
                // mirrored nodes (outside) must agree, especially mid-drag.
                val speakerFrontAngle = if (dragKind == StageDragKind.FRONT) liveFrontAngle else clampedFront
                val speakerHeightAngle = if (dragKind == StageDragKind.HEIGHT) liveHeightAngle else clampedHeight
                val speakerSurroundAngle = if (dragKind == StageDragKind.SURROUND) liveSurroundAngle else clampedSurround

                clipRect(left = 0f, top = plotTopPx, right = w, bottom = plotBottom) {
                    val gridColor = outlineVariant.copy(alpha = 0.42f * overallAlpha)
                    val trackStroke = 1.dp.toPx()
                    val visualHalfSpan = if (isHeadphoneRoute) {
                        STAGE_HP_VISUAL_MAX_DEG
                    } else {
                        STAGE_SP_VISUAL_MAX_DEG
                    }
                    val startAngle = -90f - visualHalfSpan
                    val sweepAngle = visualHalfSpan * 2f

                    if (isHeadphoneRoute) {
                        hpRingFractions.forEach { fraction ->
                            val radius = maxRadius * fraction
                            drawArc(
                                color = gridColor,
                                startAngle = startAngle,
                                sweepAngle = sweepAngle,
                                useCenter = false,
                                topLeft = Offset(centerX - radius, centerY - radius),
                                size = Size(radius * 2f, radius * 2f),
                                style = Stroke(width = trackStroke)
                            )
                        }
                    } else {
                        // Direct index loop over the cached fractions (no per-frame
                        // listOf pairs): ring 0=front/primary, 1=surround, 2=height/tertiary.
                        for (ringIdx in spRingFractions.indices) {
                            val fraction = spRingFractions[ringIdx]
                            val color = when (ringIdx) {
                                0 -> grayPrimary
                                1 -> graySurround
                                else -> grayTertiary
                            }
                            val radius = maxRadius * fraction
                            drawArc(
                                color = color.copy(alpha = 0.42f * overallAlpha),
                                startAngle = startAngle,
                                sweepAngle = sweepAngle,
                                useCenter = false,
                                topLeft = Offset(centerX - radius, centerY - radius),
                                size = Size(radius * 2f, radius * 2f),
                                style = Stroke(width = trackStroke)
                            )
                        }
                    }

                    val rayAngles = if (isHeadphoneRoute) hpRayAnglesDeg else spRayAnglesDeg
                    val middleSpeakerRay = STAGE_SP_VISUAL_MAX_DEG / 2f
                    rayAngles.forEach { angleDeg ->
                        val sides = if (angleDeg == 0f) rightSideOnly else bothSides
                        sides.forEach { sign ->
                            val end = polarPoint(centerX, centerY, angleDeg, maxRadius, sign)
                            drawLine(
                                color = gridColor,
                                start = Offset(centerX, centerY),
                                end = end,
                                strokeWidth = trackStroke,
                                pathEffect = if (!isHeadphoneRoute && angleDeg == middleSpeakerRay) rayDash else null
                            )
                        }
                    }

                    fun drawPairSector(angleDeg: Float, radius: Float, color: Color) {
                        if (angleDeg > 0f) {
                            drawArc(
                                color = color.copy(alpha = 0.22f * overallAlpha),
                                startAngle = -90f - angleDeg,
                                sweepAngle = angleDeg * 2f,
                                useCenter = true,
                                topLeft = Offset(centerX - radius, centerY - radius),
                                size = Size(radius * 2f, radius * 2f),
                                style = Fill
                            )
                        }
                        val sectorColor = color.copy(alpha = 0.22f * overallAlpha)
                        bothSides.forEach { sign ->
                            drawLine(
                                color = sectorColor,
                                start = Offset(centerX, centerY),
                                end = polarPoint(centerX, centerY, angleDeg, radius, sign),
                                strokeWidth = 1.dp.toPx()
                            )
                        }
                    }

                    if (isHeadphoneRoute) {
                        val distance = if (dragKind == StageDragKind.HEADPHONE) liveHpDistance else clampedDistance
                        drawPairSector(
                            headphoneVisualAngle(if (dragKind == StageDragKind.HEADPHONE) liveHpAngle else clampedHpAngle),
                            headphoneRadiusPx(distance, maxRadius),
                            grayPrimary
                        )
                    } else {
                        drawPairSector(speakerVisualAngle(speakerFrontAngle), maxRadius * 0.96f, grayPrimary)
                        drawPairSector(speakerVisualAngle(speakerSurroundAngle), maxRadius * 0.68f, graySurround)
                        drawPairSector(speakerVisualAngle(speakerHeightAngle), maxRadius * 0.40f, grayTertiary)
                    }

                    // Listener marker: head, ears, and shoulders, all just above the lower edge.
                    val lineColor = onSurfaceVariant.copy(alpha = 0.72f * overallAlpha)
                    val headRadius = 7.dp.toPx()
                    val headCenter = Offset(centerX, centerY - headHeightPx * 0.68f)
                    drawCircle(lineColor, radius = headRadius, center = headCenter, style = Stroke(width = 1.5.dp.toPx()))
                    bothSides.forEach { side ->
                        drawCircle(
                            lineColor,
                            radius = 2.dp.toPx(),
                            center = Offset(headCenter.x + side * (headRadius + 1.dp.toPx()), headCenter.y),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                    drawArc(
                        color = lineColor,
                        startAngle = 200f,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = Offset(centerX - headWidthPx / 2f, centerY - 2.dp.toPx()),
                        size = Size(headWidthPx, 22.dp.toPx()),
                        style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                    )

                }

                // Outer angle labels and every node draw AFTER the plot clip so
                // they (and the selected-node halos) are never cut at the edges.
                fun drawOuterAngleLabels(labels: List<Pair<Int, androidx.compose.ui.text.TextLayoutResult>>, visualFor: (Int) -> Float) {
                    labels.forEach { (actualAngle, layout) ->
                        val visual = visualFor(actualAngle)
                        val sides = if (actualAngle == 0) rightSideOnly else bothSides
                        sides.forEach { sign ->
                            val point = polarPoint(
                                centerX,
                                centerY,
                                visual,
                                maxRadius + angleLabelRadiusOffsetPx,
                                sign
                            )
                            // Clamp the label's horizontal bounds within the
                            // 10.dp canvas margins; vertical centre stays on
                            // the outer ring so extreme nodes cannot cover it.
                            val minX = angleLabelMarginPx
                            val maxX = (w - angleLabelMarginPx - layout.size.width.toFloat())
                                .coerceAtLeast(minX)
                            val left = (point.x - layout.size.width / 2f).coerceIn(minX, maxX)
                            drawText(
                                layout,
                                topLeft = Offset(
                                    x = left,
                                    y = point.y - layout.size.height / 2f
                                )
                            )
                        }
                    }
                }

                if (isHeadphoneRoute) {
                    val displayDistance =
                        if (dragKind == StageDragKind.HEADPHONE) liveHpDistance else clampedDistance
                    val radius = headphoneRadiusPx(displayDistance, maxRadius)
                    val displayAngle = if (dragKind == StageDragKind.HEADPHONE) liveHpAngle else clampedHpAngle
                    val visualAngle = headphoneVisualAngle(displayAngle)
                    val leftNode = polarPoint(centerX, centerY, visualAngle, radius, -1f)
                    val rightNode = polarPoint(centerX, centerY, visualAngle, radius, 1f)
                    val hpDrag = dragKind == StageDragKind.HEADPHONE
                    drawDaxChartNode(
                        center = leftNode,
                        fillColor = grayPrimary,
                        surfaceBg = chartBackground,
                        contentColor = lerp(chartBackground, onPrimary, activeMix),
                        radiusPx = if (hpDrag) activeNodeRadiusPx else nodeRadiusPx,
                        isSelected = hpDrag,
                        isDragging = hpDrag,
                        alpha = overallAlpha,
                        labelLayout = labelLLayout
                    )
                    drawDaxChartNode(
                        center = rightNode,
                        fillColor = grayPrimary,
                        surfaceBg = chartBackground,
                        contentColor = lerp(chartBackground, onPrimary, activeMix),
                        radiusPx = if (hpDrag) activeNodeRadiusPx else nodeRadiusPx,
                        isSelected = hpDrag,
                        isDragging = hpDrag,
                        alpha = overallAlpha,
                        labelLayout = labelRLayout
                    )
                    drawOuterAngleLabels(headphoneAngleLayouts, ::headphoneVisualAngle)
                } else {
                    val frontDrag = dragKind == StageDragKind.FRONT
                    val heightDrag = dragKind == StageDragKind.HEIGHT
                    val surroundDrag = dragKind == StageDragKind.SURROUND
                    val frontAngle = speakerVisualAngle(speakerFrontAngle)
                    val heightAngle = speakerVisualAngle(speakerHeightAngle)
                    val surroundAngleValue = speakerVisualAngle(speakerSurroundAngle)
                    val frontR = maxRadius * 0.96f
                    val surroundR = maxRadius * 0.68f
                    val heightR = maxRadius * 0.40f
                    drawDaxChartNode(
                        center = polarPoint(centerX, centerY, frontAngle, frontR, -1f),
                        fillColor = grayPrimary, surfaceBg = chartBackground,
                        contentColor = lerp(chartBackground, onPrimary, activeMix),
                        radiusPx = if (frontDrag) activeNodeRadiusPx else nodeRadiusPx,
                        isSelected = frontDrag, isDragging = frontDrag,
                        alpha = overallAlpha, labelLayout = frontNodeLayout
                    )
                    drawDaxChartNode(
                        center = polarPoint(centerX, centerY, frontAngle, frontR, 1f),
                        fillColor = grayPrimary, surfaceBg = chartBackground,
                        contentColor = lerp(chartBackground, onPrimary, activeMix),
                        radiusPx = if (frontDrag) activeNodeRadiusPx else nodeRadiusPx,
                        isSelected = frontDrag, isDragging = frontDrag,
                        alpha = overallAlpha, labelLayout = frontNodeLayout
                    )
                    drawDaxChartNode(
                        center = polarPoint(centerX, centerY, heightAngle, heightR, -1f),
                        fillColor = grayTertiary, surfaceBg = chartBackground,
                        contentColor = lerp(chartBackground, onTertiary, activeMix),
                        radiusPx = if (heightDrag) activeNodeRadiusPx else nodeRadiusPx,
                        isSelected = heightDrag, isDragging = heightDrag,
                        alpha = overallAlpha, labelLayout = heightNodeLayout
                    )
                    drawDaxChartNode(
                        center = polarPoint(centerX, centerY, heightAngle, heightR, 1f),
                        fillColor = grayTertiary, surfaceBg = chartBackground,
                        contentColor = lerp(chartBackground, onTertiary, activeMix),
                        radiusPx = if (heightDrag) activeNodeRadiusPx else nodeRadiusPx,
                        isSelected = heightDrag, isDragging = heightDrag,
                        alpha = overallAlpha, labelLayout = heightNodeLayout
                    )
                    drawDaxChartNode(
                        center = polarPoint(centerX, centerY, surroundAngleValue, surroundR, -1f),
                        fillColor = graySurround, surfaceBg = chartBackground,
                        contentColor = lerp(chartBackground, surroundNodeText, activeMix),
                        radiusPx = if (surroundDrag) activeNodeRadiusPx else nodeRadiusPx,
                        isSelected = surroundDrag, isDragging = surroundDrag,
                        alpha = overallAlpha, labelLayout = surroundNodeLayout
                    )
                    drawDaxChartNode(
                        center = polarPoint(centerX, centerY, surroundAngleValue, surroundR, 1f),
                        fillColor = graySurround, surfaceBg = chartBackground,
                        contentColor = lerp(chartBackground, surroundNodeText, activeMix),
                        radiusPx = if (surroundDrag) activeNodeRadiusPx else nodeRadiusPx,
                        isSelected = surroundDrag, isDragging = surroundDrag,
                        alpha = overallAlpha, labelLayout = surroundNodeLayout
                    )
                    drawOuterAngleLabels(speakerAngleLayouts, ::speakerVisualAngle)
                }
            }

            // HUD stays legible: do not apply overallAlpha here.
            DaxChartHud(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = DaxChartTokens.HudTopPadding, end = DaxChartTokens.HudEndPadding)
            ) {
                // hudMix is read INSIDE the HUD's non-inline content lambda (restart
                // scope): only this badge recomposes on the fade, never the card.
                val hudMix = activeMixState.value
                if (isHeadphoneRoute) {
                    DaxChartHudDot(color = lerp(onSurfaceVariant, primary, hudMix))
                    DaxChartHudText(text = hudText)
                } else if (dragKind == null) {
                    DaxChartHudDot(color = lerp(onSurfaceVariant, primary, hudMix))
                    DaxChartHudText(text = "$frontShort $clampedFront°")
                    DaxChartHudDot(color = lerp(onSurfaceVariant, tertiary, hudMix))
                    DaxChartHudText(text = "$heightShort $clampedHeight°")
                    DaxChartHudDot(color = lerp(onSurfaceVariant, surroundColor, hudMix))
                    DaxChartHudText(text = "$surroundShort $clampedSurround°")
                } else {
                    val selectedAccent = when (dragKind) {
                        StageDragKind.FRONT -> primary
                        StageDragKind.HEIGHT -> tertiary
                        StageDragKind.SURROUND -> surroundColor
                        else -> primary
                    }
                    DaxChartHudDot(color = lerp(onSurfaceVariant, selectedAccent, hudMix))
                    DaxChartHudText(text = hudText)
                }
            }
        }
    }
}
