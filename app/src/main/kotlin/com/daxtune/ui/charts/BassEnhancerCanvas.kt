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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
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
import java.util.Locale
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

private const val BE_FREQ_MIN_HZ = 20f
private const val BE_FREQ_MAX_HZ = 600f
private const val BE_CUTOFF_MIN_HZ = 20
private const val BE_CUTOFF_MAX_HZ = 500
private const val BE_EX_MIN_HZ = 45
private const val BE_EX_MAX_HZ = 500
private const val BE_WIDTH_MIN_RAW = 2
private const val BE_WIDTH_MAX_RAW = 64
private const val BE_BOOST_STEP_RAW = 8
private const val BE_FREQ_STEP_HZ = 5

private enum class BassDragKind { APEX, EXTRACTION }

/** Signed one-decimal dB number without unit (unit lives in the string resource). */
private fun beFormatSignedDb(db: Float): String {
    val clean = if (db <= 0f) 0f else db
    val text = String.format(Locale.US, "%.1f", clean)
    return if (clean > 0f) "+$text" else text
}

/**
 * Gaussian bell preview of the bass enhancer: [boostRaw] (1/16 dB) peaking at [cutoffHz]
 * with width [widthRaw] (1/16 octave), plus the optional bass-extraction cutoff marker.
 * The apex node drags cutoff (X, log) and boost (Y); the extraction capsule drags its
 * cutoff (X) only. Positive-only Y axis (0 dB at the bottom) whose bound adapts through
 * the shared [rememberAdaptiveAxisBound] helper: geometry and pointer mapping follow the
 * animated bound, labels follow the target bound.
 */
@Composable
fun BassEnhancerCanvas(
    boostRaw: Int,
    cutoffHz: Int,
    widthRaw: Int,
    maxBoostRaw: Int,
    extractionEnabled: Boolean,
    extractionCutoffHz: Int,
    enabled: Boolean,
    isLocked: Boolean,
    onBoostChanged: (Int) -> Unit,
    onCutoffChanged: (Int) -> Unit,
    onExtractionCutoffChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberDaxHaptics()
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val onTertiary = MaterialTheme.colorScheme.onTertiary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val chartBackground = MaterialTheme.colorScheme.surfaceContainerLowest
    val zeroAxisColor = onSurfaceVariant.copy(alpha = 0.5f)

    val boostDb = boostRaw.coerceIn(0, maxBoostRaw.coerceAtLeast(0)) / 16f
    val widthOct = (widthRaw.coerceIn(BE_WIDTH_MIN_RAW, BE_WIDTH_MAX_RAW) / 16f).coerceAtLeast(0.125f)

    var isGestureActive by remember { mutableStateOf(false) }
    var dragKind by remember { mutableStateOf<BassDragKind?>(null) }
    var liveBoostRaw by remember { mutableStateOf<Int?>(null) }
    var liveCutoffHz by remember { mutableStateOf<Int?>(null) }
    var liveExCutoffHz by remember { mutableStateOf<Int?>(null) }

    // Steps restricted to the tier max so the bound never expands past it
    // (standard max is 12 dB, which stays bound 12 even at full boost).
    val axisSteps = remember(maxBoostRaw) {
        val maxDb = maxBoostRaw.coerceAtLeast(0) / 16f
        listOf(12f, 18f, 24f).filter { it <= maxDb }.ifEmpty { listOf(12f) }
    }
    val axisState = rememberAdaptiveAxisBound(
        peakValue = boostDb,
        steps = axisSteps,
        isGestureActive = isGestureActive,
        expandMargin = 0.5f,
        shrinkMargin = 2f,
        label = "bassEnhancerAxisBound"
    )
    val targetBound = axisState.targetBound
    // Direct State from the helper (no SideEffect mirror): reading .value happens
    // only in Canvas draw / pointer handling, so bound animation redraws without
    // recomposing the whole card.
    val animatedBoundState = axisState.animatedBoundState

    val axisTextStyle = rememberChartAxisLabelStyle()
    val tickLayouts = remember(textMeasurer, axisTextStyle) {
        listOf(
            20 to "20", 50 to "50", 100 to "100", 200 to "200", 500 to "500"
        ).map { (hz, label) -> hz to textMeasurer.measure(label, axisTextStyle) }
    }
    // Label content keyed to the target bound only: labels swap once, discretely,
    // with no per-frame re-measure while the animated bound catches up.
    val dbLabelLayouts = remember(textMeasurer, axisTextStyle, targetBound) {
        listOf(0f, targetBound / 2f, targetBound).map { db ->
            val label = if (db <= 0f) "0" else "+${db.roundToInt()}"
            db to textMeasurer.measure(label, axisTextStyle)
        }
    }

    val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }
    val bellPath = remember { Path() }
    val bellFillPath = remember { Path() }
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    // Cached draw styles/geometry: no per-frame Stroke/dp-toPx allocation in Canvas.
    val bellStroke = remember(density) {
        Stroke(width = with(density) { 2.5.dp.toPx() }, cap = StrokeCap.Round)
    }
    val exLineWidthPx = with(density) { 2.dp.toPx() }
    val nodeRadiusPx = with(density) { 7.5.dp.toPx() }

    // Enabled mixes stay State objects: Canvas (and the HUD dots) read .value,
    // so the fade animation redraws without recomposing the whole card.
    val activeMixState: State<Float> = rememberChartEnabledMixState(enabled, "bassEnhancerActiveMix")
    // Both the master and extraction must be enabled for its accent to show.
    val extractionMixState: State<Float> = rememberChartEnabledMixState(
        enabled && extractionEnabled,
        "bassExtractionActiveMix"
    )

    val latestBoostRaw by rememberUpdatedState(boostRaw)
    val latestCutoffHz by rememberUpdatedState(cutoffHz)
    val latestMaxBoostRaw by rememberUpdatedState(maxBoostRaw)
    val latestExEnabled by rememberUpdatedState(extractionEnabled)
    val latestExCutoffHz by rememberUpdatedState(extractionCutoffHz)
    val latestLocked by rememberUpdatedState(isLocked)
    val latestOnBoostChanged by rememberUpdatedState(onBoostChanged)
    val latestOnCutoffChanged by rememberUpdatedState(onCutoffChanged)
    val latestOnExCutoffChanged by rememberUpdatedState(onExtractionCutoffChanged)
    val latestHaptics by rememberUpdatedState(haptics)
    // Gesture reads the latest animated bound on every event so the node tracks
    // the on-screen (animating) scale instead of snapping to the target bound.
    val latestAnimatedBound by rememberUpdatedState(animatedBoundState)

    val plotLeftPx = with(density) { DaxChartTokens.PlotLeftWithYAxis.toPx() }
    val plotRightPadPx = with(density) { DaxChartTokens.PlotRightPad.toPx() }
    val padTopPx = with(density) { DaxChartTokens.PlotTopWithHud.toPx() }
    // Inner plot inset used by both Y mappings; clipping still starts at padTopPx.
    val plotTopPx = padTopPx + with(density) { 10.dp.toPx() }
    val bottomPadPx = with(density) { DaxChartTokens.PlotBottomWithXAxis.toPx() }
    val hitRadiusPx = with(density) { 28.dp.toPx() }
    val lnMin = ln(BE_FREQ_MIN_HZ)
    val lnMax = ln(BE_FREQ_MAX_HZ)
    val lnSpan = lnMax - lnMin

    fun xForHz(hz: Float, width: Float): Float {
        val frac = ((ln(hz.coerceIn(BE_FREQ_MIN_HZ, BE_FREQ_MAX_HZ)) - lnMin) / lnSpan).coerceIn(0f, 1f)
        return plotLeftPx + frac * (width - plotLeftPx - plotRightPadPx).coerceAtLeast(1f)
    }

    // Positive Y only: 0 dB at bottom, bound animated; labels use the target bound.
    fun yForDb(db: Float, height: Float, bound: Float): Float {
        val bottom = height - bottomPadPx
        val norm = (db / bound.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
        return bottom - norm * (bottom - plotTopPx).coerceAtLeast(1f)
    }

    // Read live values so the curve/apex follow the gesture without waiting on the
    // parent write-back landing in boostRaw/cutoffHz.
    fun bellGainDb(freqHz: Float, peakDb: Float, peakHz: Int): Float {
        val sigma = (widthOct * 0.5f).coerceAtLeast(0.08f)
        val octaves = log2((freqHz / peakHz.coerceAtLeast(1).toFloat()).coerceAtLeast(1e-6f))
        return peakDb * exp(-0.5f * (octaves / sigma).pow(2))
    }

    val hudBoostRaw = if (dragKind == BassDragKind.APEX) (liveBoostRaw ?: boostRaw) else boostRaw
    val hudCutoffHz = if (dragKind == BassDragKind.APEX) (liveCutoffHz ?: cutoffHz) else cutoffHz
    val hudExCutoffHz =
        if (dragKind == BassDragKind.EXTRACTION) (liveExCutoffHz ?: extractionCutoffHz) else extractionCutoffHz
    val hudMainText = stringResource(
        R.string.bass_enhancer_hud,
        beFormatSignedDb(hudBoostRaw.coerceIn(0, maxBoostRaw.coerceAtLeast(0)) / 16f),
        hudCutoffHz
    )
    val hudExText = stringResource(R.string.bass_extraction_hud, hudExCutoffHz)
    val summaryText = stringResource(
        R.string.bass_enhancer_hud,
        beFormatSignedDb(boostDb),
        cutoffHz
    )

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
                    .height(192.dp)
                    .clip(RoundedCornerShape(DaxChartTokens.CornerRadius))
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (latestLocked) return@awaitEachGesture
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            val plotW = (w - plotLeftPx - plotRightPadPx).coerceAtLeast(1f)
                            val boundAtDown = latestAnimatedBound.value

                            fun boostDbOf(raw: Int): Float =
                                raw.coerceIn(0, latestMaxBoostRaw.coerceAtLeast(0)) / 16f

                            val apex = Offset(
                                xForHz(latestCutoffHz.toFloat(), w),
                                yForDb(boostDbOf(latestBoostRaw), h, boundAtDown)
                            )
                            val apexDist = hypot(apex.x - down.position.x, apex.y - down.position.y)

                            val zeroY = h - bottomPadPx
                            val exX = xForHz(latestExCutoffHz.toFloat(), w)
                            val exCenter = Offset(exX, (plotTopPx + zeroY) / 2f)
                            val exDist = if (latestExEnabled) {
                                hypot(exCenter.x - down.position.x, exCenter.y - down.position.y)
                            } else {
                                Float.MAX_VALUE
                            }

                            val dragApex = apexDist <= hitRadiusPx &&
                                (apexDist <= exDist || exDist > hitRadiusPx)
                            val dragEx = !dragApex && exDist <= hitRadiusPx
                            if (!dragApex && !dragEx) return@awaitEachGesture

                            down.consume()
                            dragKind = if (dragApex) BassDragKind.APEX else BassDragKind.EXTRACTION
                            isGestureActive = true
                            latestHaptics.click()

                            val startBoostRaw = latestBoostRaw
                            val startCutoffHz = latestCutoffHz
                            val startExHz = latestExCutoffHz
                            // Incremental float accumulators (master pattern in Mbdrc):
                            // each event adds only stepDy since the previous event,
                            // scaled by the *latest* animated bound, so a stationary
                            // pointer cannot move the value when the axis animates.
                            // Initialized to the gesture-start values; X uses the same
                            // incremental log-delta for the cutoff.
                            var boostAccum = startBoostRaw.toFloat()
                            var cutoffAccum = startCutoffHz.toFloat()
                            var exAccum = startExHz.toFloat()
                            var prevX = down.position.x
                            var prevY = down.position.y
                            var lastSentBoost = startBoostRaw
                            var lastSentCutoff = startCutoffHz
                            var lastSentEx = startExHz
                            var lastBoostBucket = startBoostRaw / BE_BOOST_STEP_RAW
                            var lastFreqBucket = startCutoffHz / BE_FREQ_STEP_HZ
                            var lastExBucket = startExHz / BE_FREQ_STEP_HZ

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    change.consume()

                                    if (dragApex) {
                                        val stepDy = change.position.y - prevY
                                        val stepsDx = change.position.x - prevX
                                        prevY = change.position.y
                                        prevX = change.position.x
                                        // Scale via the latest animated bound through the
                                        // shared yToDb delta: only the just-moved pixels
                                        // count, so axis animation with a still pointer
                                        // adds nothing.
                                        val curBound = latestAnimatedBound.value
                                        val dyDb = -(stepDy * curBound) /
                                            (h - bottomPadPx - plotTopPx).coerceAtLeast(1f)
                                        boostAccum = (boostAccum + dyDb * 16f)
                                            .coerceIn(0f, latestMaxBoostRaw.toFloat().coerceAtLeast(0f))
                                        val dLog = stepsDx * lnSpan / plotW
                                        if (dLog != 0f) {
                                            cutoffAccum = (cutoffAccum * exp(dLog))
                                                .coerceIn(BE_CUTOFF_MIN_HZ.toFloat(), BE_CUTOFF_MAX_HZ.toFloat())
                                        }
                                        val newBoost = ((boostAccum / BE_BOOST_STEP_RAW)
                                            .roundToInt() * BE_BOOST_STEP_RAW)
                                            .coerceIn(0, latestMaxBoostRaw.coerceAtLeast(0))
                                        val newCutoff = ((cutoffAccum
                                            / BE_FREQ_STEP_HZ).roundToInt() * BE_FREQ_STEP_HZ)
                                            .coerceIn(BE_CUTOFF_MIN_HZ, BE_CUTOFF_MAX_HZ)
                                        liveBoostRaw = newBoost
                                        liveCutoffHz = newCutoff
                                        if (newBoost != lastSentBoost) {
                                            lastSentBoost = newBoost
                                            val bucket = newBoost / BE_BOOST_STEP_RAW
                                            if (bucket != lastBoostBucket) {
                                                lastBoostBucket = bucket
                                                latestHaptics.tick()
                                            }
                                            latestOnBoostChanged(newBoost)
                                        }
                                        if (newCutoff != lastSentCutoff) {
                                            lastSentCutoff = newCutoff
                                            val bucket = newCutoff / BE_FREQ_STEP_HZ
                                            if (bucket != lastFreqBucket) {
                                                lastFreqBucket = bucket
                                                latestHaptics.tick()
                                            }
                                            latestOnCutoffChanged(newCutoff)
                                        }
                                    } else {
                                        val stepsDx = change.position.x - prevX
                                        prevX = change.position.x
                                        prevY = change.position.y
                                        val dLog = stepsDx * lnSpan / plotW
                                        if (dLog != 0f) {
                                            exAccum = (exAccum * exp(dLog))
                                                .coerceIn(BE_EX_MIN_HZ.toFloat(), BE_EX_MAX_HZ.toFloat())
                                        }
                                        val newEx = ((exAccum
                                            / BE_FREQ_STEP_HZ).roundToInt() * BE_FREQ_STEP_HZ)
                                            .coerceIn(BE_EX_MIN_HZ, BE_EX_MAX_HZ)
                                        liveExCutoffHz = newEx
                                        if (newEx != lastSentEx) {
                                            lastSentEx = newEx
                                            val bucket = newEx / BE_FREQ_STEP_HZ
                                            if (bucket != lastExBucket) {
                                                lastExBucket = bucket
                                                latestHaptics.tick()
                                            }
                                            latestOnExCutoffChanged(newEx)
                                        }
                                    }
                                }
                            } finally {
                                dragKind = null
                                liveBoostRaw = null
                                liveCutoffHz = null
                                liveExCutoffHz = null
                                isGestureActive = false
                            }
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                val left = plotLeftPx
                val right = w - plotRightPadPx
                // Mappings use plotTopPx (inset); the plot clip below keeps the outer padTopPx top.
                val top = plotTopPx
                val bottom = h - bottomPadPx
                val bound = animatedBoundState.value
                val activeMix = activeMixState.value
                val extractionMix = extractionMixState.value
                // Enabled interpolation + alpha live here, not in composition: the
                // fade redraws the plot without recomposing the card. Both the
                // master and extraction must be enabled for its accent to show.
                val accentPrimary = lerp(onSurfaceVariant, primary, activeMix)
                val accentTertiary = lerp(onSurfaceVariant, tertiary, extractionMix)
                val contentAlpha = 0.45f + 0.55f * activeMix
                val extractionContentAlpha = 0.45f + 0.55f * extractionMix
                val zeroY = bottom
                // While dragging the apex, draw the curve/apex from the live values
                // (same values as the HUD) so the preview never lags the write-back.
                val drawBoostRaw = if (dragKind == BassDragKind.APEX) (liveBoostRaw ?: boostRaw) else boostRaw
                val drawCutoffHz = if (dragKind == BassDragKind.APEX) (liveCutoffHz ?: cutoffHz) else cutoffHz
                val drawBoostDb = drawBoostRaw.coerceIn(0, maxBoostRaw.coerceAtLeast(0)) / 16f
                val drawExHz = if (dragKind == BassDragKind.EXTRACTION) {
                    (liveExCutoffHz ?: extractionCutoffHz)
                } else {
                    extractionCutoffHz
                }

                // All plot geometry stays below the HUD strip (clip top = PlotTopWithHud;
                // Y mappings are inset to plotTopPx = padTopPx + 10.dp).
                clipRect(left = left, top = padTopPx, right = right, bottom = bottom) {
                    tickLayouts.forEach { (hz, _) ->
                        val x = xForHz(hz.toFloat(), w)
                        drawLine(
                            color = outlineVariant.copy(alpha = 0.22f * contentAlpha),
                            start = Offset(x, top),
                            end = Offset(x, bottom),
                            strokeWidth = 1f
                        )
                    }
                    dbLabelLayouts.forEach { (db, _) ->
                        val y = yForDb(db, h, bound)
                        if (db <= 0f) {
                            drawLine(
                                color = zeroAxisColor.copy(alpha = 0.5f * contentAlpha),
                                start = Offset(left, y),
                                end = Offset(right, y),
                                strokeWidth = 1.dp.toPx()
                            )
                        } else {
                            drawLine(
                                color = outlineVariant.copy(alpha = 0.25f * contentAlpha),
                                start = Offset(left, y),
                                end = Offset(right, y),
                                strokeWidth = 1f,
                                pathEffect = gridDash
                            )
                        }
                    }

                    bellPath.rewind()
                    bellFillPath.rewind()
                    val samples = 64
                    for (i in 0..samples) {
                        val fHz = exp(lnMin + lnSpan * i.toFloat() / samples)
                        val x = xForHz(fHz, w)
                        val y = yForDb(bellGainDb(fHz, drawBoostDb, drawCutoffHz), h, bound)
                        if (i == 0) {
                            bellPath.moveTo(x, y)
                            bellFillPath.moveTo(x, zeroY)
                            bellFillPath.lineTo(x, y)
                        } else {
                            bellPath.lineTo(x, y)
                            bellFillPath.lineTo(x, y)
                        }
                        if (i == samples) {
                            bellFillPath.lineTo(x, zeroY)
                            bellFillPath.close()
                        }
                    }
                    drawPath(bellFillPath, color = accentPrimary.copy(alpha = 0.16f * contentAlpha))
                    drawPath(
                        bellPath,
                        color = accentPrimary.copy(alpha = contentAlpha),
                        style = bellStroke
                    )

                    val exX = xForHz(
                        drawExHz.coerceIn(BE_EX_MIN_HZ, BE_FREQ_MAX_HZ.toInt()).toFloat(), w
                    )
                    drawLine(
                        color = accentTertiary.copy(alpha = 0.9f * extractionContentAlpha),
                        start = Offset(exX, top),
                        end = Offset(exX, zeroY),
                        strokeWidth = exLineWidthPx,
                        pathEffect = gridDash
                    )
                }

                // Extraction handle and the apex node draw AFTER the plot clip so
                // halos/selection outlines are never cut at the plot edges.
                val drawExX = xForHz(
                    drawExHz.coerceIn(BE_EX_MIN_HZ, BE_FREQ_MAX_HZ.toInt()).toFloat(), w
                )
                drawCouiVerticalHandle(
                    centerX = drawExX,
                    centerY = (top + zeroY) / 2f,
                    fillColor = accentTertiary,
                    dotColor = lerp(chartBackground, onTertiary, extractionMix),
                    isDragging = dragKind == BassDragKind.EXTRACTION,
                    alpha = extractionContentAlpha
                )
                drawDaxChartNode(
                    center = Offset(
                        xForHz(drawCutoffHz.coerceIn(BE_CUTOFF_MIN_HZ, BE_FREQ_MAX_HZ.toInt()).toFloat(), w),
                        yForDb(drawBoostDb, h, bound)
                    ),
                    fillColor = accentPrimary,
                    surfaceBg = chartBackground,
                    contentColor = onPrimary,
                    radiusPx = nodeRadiusPx,
                    isSelected = dragKind == BassDragKind.APEX,
                    isDragging = dragKind == BassDragKind.APEX,
                    alpha = contentAlpha
                )

                // Axis labels are drawn last and are not dimmed with the graph.
                tickLayouts.forEach { (hz, layout) ->
                    val x = xForHz(hz.toFloat(), w)
                    val labelX = (x - layout.size.width / 2f).coerceIn(
                        plotLeftPx,
                        (w - plotRightPadPx - layout.size.width).coerceAtLeast(plotLeftPx)
                    )
                    drawText(layout, topLeft = Offset(labelX, bottom + 5.dp.toPx()))
                }
                dbLabelLayouts.forEach { (db, layout) ->
                    val y = yForDb(db, h, bound)
                    val labelY = if (db > 0f) {
                        y + 3.dp.toPx()
                    } else {
                        y - layout.size.height / 2f
                    }.coerceIn(0f, (h - layout.size.height).coerceAtLeast(0f))
                    drawText(layout, topLeft = Offset(8.dp.toPx(), labelY))
                }
            }

            DaxChartHud(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = DaxChartTokens.HudTopPadding, end = DaxChartTokens.HudEndPadding)
            ) {
                DaxChartHudDot(color = lerp(onSurfaceVariant, primary, activeMixState.value))
                DaxChartHudText(text = hudMainText)
                if (extractionEnabled) {
                    DaxChartHudDot(color = lerp(onSurfaceVariant, tertiary, extractionMixState.value))
                    DaxChartHudText(text = hudExText)
                }
            }
        }
    }
}
