package com.daxtune.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.model.DaxScale
import com.daxtune.ui.components.rememberDaxHaptics
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.roundToInt

private const val VB_FREQ_MIN_HZ = 20f
private const val VB_FREQ_MAX_HZ = 1500f
private const val VB_GAIN_MAX_DB = 0f

private enum class VbSpectrumHandle { SRC_LOW, SRC_HIGH, MIX_LOW, MIX_HIGH }

/** Signed one-decimal dB number without unit (unit lives in the string resource). */
private fun vbFormatSignedDb(raw: Int, locale: Locale = Locale.getDefault()): String {
    val db = raw / 16f
    val text = String.format(locale, "%.1f", db)
    return if (db > 0f) "+$text" else text
}

private fun vbFormatRatioNumber(ratioRaw: Int, locale: Locale = Locale.getDefault()): String {
    val ratio = (ratioRaw / 16f).coerceAtLeast(1f)
    return String.format(locale, "%.1f", ratio)
}

/**
 * Classic soft-knee compressor transfer in dB.
 * Below the knee the signal passes 1:1, above it the slope is 1/ratio, inside the knee a
 * quadratic bend keeps the curve continuous. Makeup gain shifts the whole curve up.
 */
private fun vbTransferDb(
    inputDb: Float,
    thresholdDb: Float,
    ratio: Float,
    kneeDb: Float,
    makeupDb: Float
): Float {
    val safeRatio = ratio.coerceAtLeast(1f)
    val safeKnee = kneeDb.coerceAtLeast(0f)
    val base = when {
        safeKnee <= 0f ->
            if (inputDb <= thresholdDb) inputDb else thresholdDb + (inputDb - thresholdDb) / safeRatio
        inputDb < thresholdDb - safeKnee / 2f -> inputDb
        inputDb > thresholdDb + safeKnee / 2f -> thresholdDb + (inputDb - thresholdDb) / safeRatio
        else -> {
            val d = inputDb - thresholdDb + safeKnee / 2f
            inputDb + (1f / safeRatio - 1f) * d * d / (2f * safeKnee)
        }
    }
    return base + makeupDb
}

/** Exact additive spectrum envelope (shared by HUD peak and drawing); <= 0 dB by construction. */
private fun vbEnvelopeDb(
    fHz: Float,
    mixLow: Float,
    mixHigh: Float,
    overallGainRaw: Int,
    slopeGain: Int,
    rolloffGainRaw: Int
): Float {
    val octaves = log2((fHz / mixLow.coerceAtLeast(20f)).coerceAtLeast(1f))
    val t = ((fHz - mixLow) / (mixHigh - mixLow).coerceAtLeast(1f)).coerceIn(0f, 1f)
    val db = overallGainRaw / 16f + slopeGain.toFloat() * octaves + (rolloffGainRaw / 16f) * t * t
    return db.coerceIn(-36f, 0f)
}

@Composable
private fun VbHud(
    text: String,
    activeMixState: State<Float>,
    baseColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    // State read isolated here so parent Box/Canvas composition does not
    // recompose each fade frame; only this HUD subtree updates.
    val dotColor = lerp(baseColor, accentColor, activeMixState.value)
    DaxChartHud(modifier = modifier) {
        DaxChartHudDot(color = dotColor)
        DaxChartHudText(text = text)
    }
}

@Composable
private fun VbSpectrumLegendHud(
    srcLow: Int,
    srcHigh: Int,
    mixLow: Int,
    mixHigh: Int,
    selectedHandle: VbSpectrumHandle?,
    selectedValue: Int,
    activeMixState: State<Float>,
    modifier: Modifier = Modifier
) {
    val srcLabel = stringResource(R.string.vb_src_short)
    val mixLabel = stringResource(R.string.vb_mix_short)
    val srcRangeText = stringResource(R.string.vb_frequency_range, srcLow, srcHigh)
    val mixRangeText = stringResource(R.string.vb_frequency_range, mixLow, mixHigh)
    val activeMix = activeMixState.value
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val accentPrimary = lerp(onSurfaceVariant, MaterialTheme.colorScheme.primary, activeMix)
    val accentTertiary = lerp(onSurfaceVariant, MaterialTheme.colorScheme.tertiary, activeMix)
    val selectedDotColor = when (selectedHandle) {
        VbSpectrumHandle.SRC_LOW, VbSpectrumHandle.SRC_HIGH -> accentPrimary
        VbSpectrumHandle.MIX_LOW, VbSpectrumHandle.MIX_HIGH -> accentTertiary
        null -> null
    }
    val selectedText = when (selectedHandle) {
        VbSpectrumHandle.SRC_LOW -> stringResource(
            R.string.vb_frequency_hud, stringResource(R.string.vb_src_low), selectedValue
        )
        VbSpectrumHandle.SRC_HIGH -> stringResource(
            R.string.vb_frequency_hud, stringResource(R.string.vb_src_high), selectedValue
        )
        VbSpectrumHandle.MIX_LOW -> stringResource(
            R.string.vb_frequency_hud, stringResource(R.string.vb_mix_low), selectedValue
        )
        VbSpectrumHandle.MIX_HIGH -> stringResource(
            R.string.vb_frequency_hud, stringResource(R.string.vb_mix_high), selectedValue
        )
        null -> null
    }
    DaxChartHud(modifier = modifier) {
        if (selectedHandle != null && selectedDotColor != null && selectedText != null) {
            DaxChartHudDot(color = selectedDotColor)
            DaxChartHudText(text = selectedText)
        } else {
            DaxChartHudDot(color = accentPrimary)
            DaxChartHudText(text = "$srcLabel $srcRangeText")
            DaxChartHudDot(color = accentTertiary)
            DaxChartHudText(text = "$mixLabel $mixRangeText")
        }
    }
}

/**
 * Virtual Bass source/mix frequency zones plus a purely visual gain envelope inside the mix zone.
 *
 * The envelope starts at overall gain, tilts by the slope gain (dB/octave), and adds the
 * rolloff gain as a quadratic term across the mix zone. It is a UI illustration of those three
 * parameters inside the mix range, not a claim about the exact DSP transfer function.
 */
@Composable
fun VirtualBassSpectrumCanvas(
    srcLow: Int,
    srcHigh: Int,
    mixLow: Int,
    mixHigh: Int,
    overallGainRaw: Int,
    slopeGain: Int,
    rolloffGainRaw: Int,
    enabled: Boolean,
    isLocked: Boolean,
    onSourceChanged: (Int, Int) -> Unit,
    onMixChanged: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberDaxHaptics()
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val onTertiary = MaterialTheme.colorScheme.onTertiary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val chartBackground = MaterialTheme.colorScheme.surfaceContainerLowest
    val zeroAxisColor = onSurfaceVariant.copy(alpha = 0.5f)
    val activeMixState: State<Float> = rememberChartEnabledMixState(enabled, "vbSpectrumActiveMix")
    val axisTextStyle = rememberChartAxisLabelStyle()
    val tickLayouts = remember(textMeasurer, axisTextStyle) {
        listOf(
            30 to "30", 50 to "50", 100 to "100",
            200 to "200", 500 to "500", 1000 to "1k"
        ).map { (hz, label) -> hz to textMeasurer.measure(label, axisTextStyle) }
    }
    val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }
    val envelopePath = remember { Path() }
    val envelopeFillPath = remember { Path() }
    val envelopeStroke = remember(density) {
        Stroke(width = with(density) { 2.5.dp.toPx() }, cap = StrokeCap.Round)
    }
    val boundaryWidthPx = with(density) { 1.5.dp.toPx() }
    val zeroLineWidthPx = with(density) { 1.dp.toPx() }

    var selectedHandle by remember { mutableStateOf<VbSpectrumHandle?>(null) }
    var selectedValue by remember { mutableIntStateOf(0) }
    var isGestureActive by remember { mutableStateOf(false) }

    // Max attenuation over the mix envelope, exact same formula/sampling as the draw pass.
    val peakAttenuation = remember(srcLow, srcHigh, mixLow, mixHigh, overallGainRaw, slopeGain, rolloffGainRaw) {
        val loDraw = mixLow.toFloat().coerceIn(VB_FREQ_MIN_HZ, VB_FREQ_MAX_HZ)
        val hiDraw = mixHigh.toFloat().coerceIn(VB_FREQ_MIN_HZ, VB_FREQ_MAX_HZ)
        if (hiDraw <= loDraw) {
            0f
        } else {
            var maxAtt = 0f
            val samples = 28
            for (i in 0..samples) {
                val sampleT = i.toFloat() / samples
                val logF = ln(loDraw) + (ln(hiDraw) - ln(loDraw)) * sampleT
                val fHz = exp(logF)
                val att = -vbEnvelopeDb(fHz, loDraw, hiDraw, overallGainRaw, slopeGain, rolloffGainRaw)
                if (att > maxAtt) maxAtt = att
            }
            maxAtt
        }
    }
    val lowerState = rememberAdaptiveAxisBound(
        peakValue = peakAttenuation,
        steps = remember { listOf(18f, 36f) },
        isGestureActive = isGestureActive,
        expandMargin = 0.5f,
        shrinkMargin = 2f,
        label = "chartAxis"
    )
    val targetBound = lowerState.targetBound
    val yAxisTicks = remember(targetBound) {
        if (targetBound == 18f) {
            listOf(0f to "0", -9f to "-9", -18f to "-18")
        } else {
            listOf(0f to "0", -12f to "-12", -24f to "-24", -36f to "-36")
        }
    }
    val yAxisLayouts = remember(textMeasurer, axisTextStyle, yAxisTicks) {
        yAxisTicks.map { (db, label) -> db to textMeasurer.measure(label, axisTextStyle) }
    }
    // Interpolated grid lines (interior ticks only), cached with their layouts so
    // the draw pass never allocates per frame.
    val yGridDbs = remember(yAxisTicks, targetBound) {
        yAxisTicks.map { it.first }.filter { it > -targetBound && it < VB_GAIN_MAX_DB }
    }
    val chartShape = RoundedCornerShape(DaxChartTokens.CornerRadius)
    val hudTopPad = DaxChartTokens.HudTopPadding
    val hudEndPad = DaxChartTokens.HudEndPadding
    val plotTopPad = DaxChartTokens.PlotTopWithHud

    val latestSrcLow by rememberUpdatedState(srcLow)
    val latestSrcHigh by rememberUpdatedState(srcHigh)
    val latestMixLow by rememberUpdatedState(mixLow)
    val latestMixHigh by rememberUpdatedState(mixHigh)
    val latestLocked by rememberUpdatedState(isLocked)
    val latestOnSourceChanged by rememberUpdatedState(onSourceChanged)
    val latestOnMixChanged by rememberUpdatedState(onMixChanged)
    val latestHaptics by rememberUpdatedState(haptics)

    val sidePadPx = with(density) { DaxChartTokens.PlotLeftWithYAxis.toPx() }
    val rightPadPx = with(density) { DaxChartTokens.PlotRightPad.toPx() }
    val topPadPx = with(density) { plotTopPad.toPx() }
    val bottomPadPx = with(density) { DaxChartTokens.PlotBottomWithXAxis.toPx() }
    val hitRadiusPx = with(density) { 28.dp.toPx() }
    val lnMin = ln(VB_FREQ_MIN_HZ)
    val lnMax = ln(VB_FREQ_MAX_HZ)
    val lnSpan = lnMax - lnMin

    fun xForHz(hz: Float, width: Float): Float {
        val frac = ((ln(hz.coerceIn(VB_FREQ_MIN_HZ, VB_FREQ_MAX_HZ)) - lnMin) / lnSpan).coerceIn(0f, 1f)
        return sidePadPx + frac * (width - sidePadPx - rightPadPx)
    }

    fun hzForX(x: Float, width: Float): Float {
        val frac = ((x - sidePadPx) / (width - sidePadPx - rightPadPx).coerceAtLeast(1f)).coerceIn(0f, 1f)
        return exp(lnMin + frac * lnSpan)
    }

    fun yForDb(db: Float, height: Float, bound: Float): Float {
        val top = topPadPx
        val bottom = height - bottomPadPx
        val lo = -bound.coerceAtLeast(0.01f)
        val hi = VB_GAIN_MAX_DB
        val span = (hi - lo).takeIf { it > 0f } ?: 1f
        val norm = ((db - lo) / span).coerceIn(0f, 1f)
        return bottom - norm * (bottom - top).coerceAtLeast(1f)
    }

    fun srcHandleY(height: Float): Float {
        val top = topPadPx
        val bottom = height - bottomPadPx
        return top + (bottom - top) * 0.30f
    }

    fun mixHandleY(height: Float): Float {
        val top = topPadPx
        val bottom = height - bottomPadPx
        return top + (bottom - top) * 0.66f
    }

    val label8Px = with(density) { 8.dp.toPx() }

    val summaryText = stringResource(R.string.vb_spectrum_summary, srcLow, srcHigh, mixLow, mixHigh)

    DaxChartSurface(
        isLocked = isLocked,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .padding(0.dp)
                .semantics { contentDescription = summaryText }
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(204.dp)
                    .clip(chartShape)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()

                            var nearest: VbSpectrumHandle? = null
                            var nearestDist = Float.MAX_VALUE
                            VbSpectrumHandle.entries.forEach { handle ->
                                // Same center math as the draw pass, so hit targets match the handles.
                                val center = when (handle) {
                                    VbSpectrumHandle.SRC_LOW -> Offset(xForHz(latestSrcLow.toFloat(), w), srcHandleY(h))
                                    VbSpectrumHandle.SRC_HIGH -> Offset(xForHz(latestSrcHigh.toFloat(), w), srcHandleY(h))
                                    VbSpectrumHandle.MIX_LOW -> Offset(xForHz(latestMixLow.toFloat(), w), mixHandleY(h))
                                    VbSpectrumHandle.MIX_HIGH -> Offset(xForHz(latestMixHigh.toFloat(), w), mixHandleY(h))
                                }
                                val dist = hypot(center.x - down.position.x, center.y - down.position.y)
                                if (dist < nearestDist) {
                                    nearestDist = dist
                                    nearest = handle
                                }
                            }
                            val handle = nearest ?: return@awaitEachGesture
                            if (nearestDist > hitRadiusPx) return@awaitEachGesture

                            if (latestLocked) {
                                // Locked tap only selects; never writes a gain.
                                selectedHandle = handle
                                selectedValue = when (handle) {
                                    VbSpectrumHandle.SRC_LOW -> latestSrcLow
                                    VbSpectrumHandle.SRC_HIGH -> latestSrcHigh
                                    VbSpectrumHandle.MIX_LOW -> latestMixLow
                                    VbSpectrumHandle.MIX_HIGH -> latestMixHigh
                                }
                                return@awaitEachGesture
                            }

                            down.consume()
                            isGestureActive = true
                            selectedHandle = handle
                            selectedValue = when (handle) {
                                VbSpectrumHandle.SRC_LOW -> latestSrcLow
                                VbSpectrumHandle.SRC_HIGH -> latestSrcHigh
                                VbSpectrumHandle.MIX_LOW -> latestMixLow
                                VbSpectrumHandle.MIX_HIGH -> latestMixHigh
                            }
                            latestHaptics.click()
                            var lastSentLow = selectedValue
                            var lastSentHigh = selectedValue
                            var lastTickBucket = selectedValue / 5
                            when (handle) {
                                VbSpectrumHandle.SRC_LOW -> { lastSentLow = latestSrcLow; lastSentHigh = latestSrcHigh }
                                VbSpectrumHandle.SRC_HIGH -> { lastSentLow = latestSrcLow; lastSentHigh = latestSrcHigh }
                                VbSpectrumHandle.MIX_LOW -> { lastSentLow = latestMixLow; lastSentHigh = latestMixHigh }
                                VbSpectrumHandle.MIX_HIGH -> { lastSentLow = latestMixLow; lastSentHigh = latestMixHigh }
                            }

                              try {
                                 while (true) {
                                     val event = awaitPointerEvent()
                                     val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                     if (!change.pressed) break
                                     change.consume()
                                     val hzFloat = hzForX(change.position.x, w)
                                     val pair: Pair<Int, Int>? = when (handle) {
                                         VbSpectrumHandle.SRC_LOW -> {
                                             val newLow = hzFloat.roundToInt().coerceIn(30, 90)
                                                 .coerceAtMost(latestSrcHigh.coerceAtLeast(30))
                                             newLow to latestSrcHigh
                                         }
                                         VbSpectrumHandle.SRC_HIGH -> {
                                             val newHigh = hzFloat.roundToInt().coerceIn(90, 270)
                                                 .coerceAtLeast(latestSrcLow)
                                             latestSrcLow to newHigh
                                         }
                                         VbSpectrumHandle.MIX_LOW -> {
                                             val newLow = hzFloat.roundToInt().coerceIn(0, 375)
                                                 .coerceAtMost(latestMixHigh)
                                             newLow to latestMixHigh
                                         }
                                         VbSpectrumHandle.MIX_HIGH -> {
                                             val newHigh = hzFloat.roundToInt().coerceIn(281, 938)
                                                 .coerceAtLeast(latestMixLow)
                                             latestMixLow to newHigh
                                         }
                                     }
                                     if (pair != null && (pair.first != lastSentLow || pair.second != lastSentHigh)) {
                                         lastSentLow = pair.first
                                         lastSentHigh = pair.second
                                         val movedValue = if (handle == VbSpectrumHandle.SRC_LOW ||
                                             handle == VbSpectrumHandle.MIX_LOW
                                         ) pair.first else pair.second
                                         selectedValue = movedValue
                                         val bucket = movedValue / 5
                                         if (bucket != lastTickBucket) {
                                             lastTickBucket = bucket
                                             latestHaptics.tick()
                                         }
                                         when (handle) {
                                             VbSpectrumHandle.SRC_LOW, VbSpectrumHandle.SRC_HIGH ->
                                                 latestOnSourceChanged(pair.first, pair.second)
                                             VbSpectrumHandle.MIX_LOW, VbSpectrumHandle.MIX_HIGH ->
                                                 latestOnMixChanged(pair.first, pair.second)
                                         }
                                     }
                                 }
                              } finally {
                                  selectedHandle = null
                                  isGestureActive = false
                              }
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                val left = sidePadPx
                val right = w - rightPadPx
                val top = topPadPx
                val bottom = h - bottomPadPx
                val plotH = (bottom - top).coerceAtLeast(1f)
                val bound = lowerState.animatedBoundState.value
                val activeMix = activeMixState.value
                val accentPrimary = lerp(onSurfaceVariant, primary, activeMix)
                val accentTertiary = lerp(onSurfaceVariant, tertiary, activeMix)
                val contentAlpha = 0.45f + 0.55f * activeMix
                val dotPrimary = lerp(chartBackground, onPrimary, activeMix)
                val dotTertiary = lerp(chartBackground, onTertiary, activeMix)
                val zeroY = yForDb(0f, h, bound)
                // Hoisted before the clip: handles draw after it (below).
                val srcLowX = xForHz(srcLow.toFloat(), w)
                val srcHighX = xForHz(srcHigh.toFloat(), w)
                val mixLowX = xForHz(mixLow.toFloat(), w)
                val mixHighX = xForHz(mixHigh.toFloat(), w)

                clipRect(left, top, right, bottom) {

                // Faint log grid + tick lines.
                tickLayouts.forEach { (hz, _) ->
                    val x = xForHz(hz.toFloat(), w)
                    drawLine(
                        color = outlineVariant.copy(alpha = 0.22f * contentAlpha),
                        start = Offset(x, top),
                        end = Offset(x, bottom),
                        strokeWidth = 1f
                    )
                }
                yGridDbs.forEach { db ->
                    val y = yForDb(db, h, bound)
                    drawLine(
                        color = outlineVariant.copy(alpha = 0.25f * contentAlpha),
                        start = Offset(left, y),
                        end = Offset(right, y),
                        strokeWidth = 1f,
                        pathEffect = gridDash
                    )
                }

                // Zones (raw values are only clamped for drawing; mix low 0 draws at the 20 Hz edge).
                if (srcHighX > srcLowX) {
                    drawRect(
                        color = accentPrimary.copy(alpha = 0.08f * contentAlpha),
                        topLeft = Offset(srcLowX, top),
                        size = Size(srcHighX - srcLowX, plotH)
                    )
                }
                if (mixHighX > mixLowX) {
                    drawRect(
                        color = accentTertiary.copy(alpha = 0.12f * contentAlpha),
                        topLeft = Offset(mixLowX, top),
                        size = Size(mixHighX - mixLowX, plotH)
                    )
                }

                // Visual envelope inside the mix zone only.
                val mixLowDraw = mixLow.toFloat().coerceIn(VB_FREQ_MIN_HZ, VB_FREQ_MAX_HZ)
                val mixHighDraw = mixHigh.toFloat().coerceIn(VB_FREQ_MIN_HZ, VB_FREQ_MAX_HZ)
                if (mixHighDraw > mixLowDraw) {
                    val mixLow = mixLowDraw
                    val mixHigh = mixHighDraw
                    envelopePath.rewind()
                    envelopeFillPath.rewind()
                    val samples = 28
                    for (i in 0..samples) {
                        val sampleT = i.toFloat() / samples
                        val logF = ln(mixLowDraw) + (ln(mixHighDraw) - ln(mixLowDraw)) * sampleT
                        val fHz = exp(logF)
                        val db = vbEnvelopeDb(fHz, mixLow, mixHigh, overallGainRaw, slopeGain, rolloffGainRaw)
                        val x = xForHz(fHz, w)
                        val y = yForDb(db, h, bound)
                        if (i == 0) {
                            envelopePath.moveTo(x, y)
                            envelopeFillPath.moveTo(x, zeroY)
                            envelopeFillPath.lineTo(x, y)
                        } else {
                            envelopePath.lineTo(x, y)
                            envelopeFillPath.lineTo(x, y)
                        }
                        if (i == samples) {
                            envelopeFillPath.lineTo(x, zeroY)
                            envelopeFillPath.close()
                        }
                    }
                    drawPath(
                        envelopeFillPath,
                        color = accentTertiary.copy(alpha = 0.16f * contentAlpha)
                    )
                    drawPath(
                        envelopePath,
                        color = accentTertiary.copy(alpha = contentAlpha),
                        style = envelopeStroke
                    )
                }

                // Zone boundaries.
                drawLine(accentPrimary.copy(alpha = 0.85f * contentAlpha), Offset(srcLowX, top), Offset(srcLowX, bottom), boundaryWidthPx)
                drawLine(accentPrimary.copy(alpha = 0.85f * contentAlpha), Offset(srcHighX, top), Offset(srcHighX, bottom), boundaryWidthPx)
                drawLine(accentTertiary.copy(alpha = 0.85f * contentAlpha), Offset(mixLowX, top), Offset(mixLowX, bottom), boundaryWidthPx)
                drawLine(accentTertiary.copy(alpha = 0.85f * contentAlpha), Offset(mixHighX, top), Offset(mixHighX, bottom), boundaryWidthPx)

                // Zero axis stays a subtle solid gray line.
                drawLine(zeroAxisColor.copy(alpha = 0.5f * contentAlpha), Offset(left, zeroY), Offset(right, zeroY), zeroLineWidthPx)

                }

                // Handles draw after the clip so their halos/outlines are never cut
                // at the plot edges. Src sits higher than mix so coincident
                // frequencies remain selectable.
                fun drawHandle(center: Offset, color: Color, dotColor: Color, selected: Boolean) {
                    drawCouiVerticalHandle(
                        centerX = center.x,
                        centerY = center.y,
                        fillColor = color,
                        dotColor = dotColor,
                        isDragging = selected,
                        alpha = contentAlpha
                    )
                }
                drawHandle(
                    Offset(srcLowX, srcHandleY(h)), accentPrimary, dotPrimary,
                    selectedHandle == VbSpectrumHandle.SRC_LOW
                )
                drawHandle(
                    Offset(srcHighX, srcHandleY(h)), accentPrimary, dotPrimary,
                    selectedHandle == VbSpectrumHandle.SRC_HIGH
                )
                drawHandle(
                    Offset(mixLowX, mixHandleY(h)), accentTertiary, dotTertiary,
                    selectedHandle == VbSpectrumHandle.MIX_LOW
                )
                drawHandle(
                    Offset(mixHighX, mixHandleY(h)), accentTertiary, dotTertiary,
                    selectedHandle == VbSpectrumHandle.MIX_HIGH
                )

                yAxisLayouts.forEach { (db, layout) ->
                    val tickY = yForDb(db, h, bound)
                    val labelY = when {
                        db == 0f -> tickY + 3.dp.toPx()
                        db == yAxisTicks.last().first -> tickY - layout.size.height - 3.dp.toPx()
                        else -> tickY - layout.size.height / 2f
                    }
                    drawText(
                        layout,
                        topLeft = Offset(label8Px, labelY)
                    )
                }

                // Axis labels are drawn last and are not dimmed with the graph.
                tickLayouts.forEach { (hz, layout) ->
                    val x = xForHz(hz.toFloat(), w)
                    val labelX = (x - layout.size.width / 2f).coerceIn(
                        sidePadPx,
                        (w - rightPadPx - layout.size.width).coerceAtLeast(sidePadPx)
                    )
                    drawText(
                        layout,
                        topLeft = Offset(labelX, bottom + 5.dp.toPx())
                    )
                }
            }
            VbSpectrumLegendHud(
                srcLow = srcLow,
                srcHigh = srcHigh,
                mixLow = mixLow,
                mixHigh = mixHigh,
                selectedHandle = selectedHandle,
                selectedValue = selectedValue,
                activeMixState = activeMixState,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = hudTopPad, end = hudEndPad)
            )
        }
    }
}

/**
 * Signed harmonic gain bars. Out-of-range OEM values draw clamped; a tap only selects
 * (stored raw untouched, incl. out-of-range), and only an actual drag writes a gain.
 */
@Composable
fun VirtualBassHarmonicsCanvas(
    labels: List<String>,
    gainsRaw: List<Int>,
    minRaw: Int,
    maxRaw: Int,
    enabled: Boolean,
    isLocked: Boolean,
    onGainChanged: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberDaxHaptics()
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val chartBackground = MaterialTheme.colorScheme.surfaceContainerLowest
    val zeroAxisColor = onSurfaceVariant.copy(alpha = 0.5f)
    val activeMixState: State<Float> = rememberChartEnabledMixState(enabled, "vbHarmonicsActiveMix")
    val axisTextStyle = rememberChartAxisLabelStyle()
    val selectedLabelStyle = remember(axisTextStyle) {
        axisTextStyle.copy(fontWeight = FontWeight.SemiBold)
    }

    val isSubBank = minRaw == -480 && maxRaw == 96
    // Clamped plotted values drive the axis; raw out-of-range values stay untouched until edited.
    val clampedDb = remember(gainsRaw, minRaw, maxRaw) {
        gainsRaw.map { (it / 16f).coerceIn(minRaw / 16f, maxRaw / 16f) }
    }
    val peakAbs = clampedDb.maxOfOrNull { abs(it) } ?: 0f
    val minClampedDb = clampedDb.minOrNull() ?: 0f

    var isGestureActive by remember { mutableStateOf(false) }

    // Sub: fixed +6 upper, adaptive lower only. Harm/Hyb: symmetric. Helpers always called.
    val subAxisState = rememberAdaptiveAxisBound(
        peakValue = abs(minClampedDb),
        steps = remember { listOf(15f, 30f) },
        isGestureActive = isGestureActive,
        label = "chartAxis"
    )
    val symAxisState = rememberAdaptiveAxisBound(
        peakValue = peakAbs,
        steps = remember { listOf(12f, 24f, 30f) },
        isGestureActive = isGestureActive,
        label = "chartAxis"
    )

    val targetLower = if (isSubBank) subAxisState.targetBound else symAxisState.targetBound
    val targetUpper = if (isSubBank) 6f else symAxisState.targetBound
    val yAxisTicks: List<Pair<Float, String>> = remember(targetLower, targetUpper) {
        if (isSubBank) {
            val t = subAxisState.targetBound
            buildList {
                add(96f / 16f to "+6")
                add(0f to "0")
                if (t >= 30f) {
                    add(-15f to "-15")
                    add(-30f to "-30")
                } else {
                    add(-15f to "-15")
                }
            }
        } else {
            val t = symAxisState.targetBound
            buildList {
                add(t to "+${t.toInt()}")
                add(0f to "0")
                add(-t to "-${t.toInt()}")
            }
        }
    }
    val yAxisLayouts = remember(textMeasurer, axisTextStyle, yAxisTicks) {
        yAxisTicks.map { (db, label) -> db to textMeasurer.measure(label, axisTextStyle) }
    }

    var selectedIndex by remember { mutableIntStateOf(0) }
    val safeIndex = if (gainsRaw.isEmpty()) 0 else selectedIndex.coerceIn(0, gainsRaw.lastIndex)
    val dotScaleState: State<Float> = rememberCouiFaderDotScaleState(isDragging = isGestureActive)

    val latestGains by rememberUpdatedState(gainsRaw)
    val latestMinRaw by rememberUpdatedState(minRaw)
    val latestMaxRaw by rememberUpdatedState(maxRaw)
    val latestLocked by rememberUpdatedState(isLocked)
    val latestOnGainChanged by rememberUpdatedState(onGainChanged)
    val latestHaptics by rememberUpdatedState(haptics)
    // Pointer reads the latest animated bounds each event (State wrappers, no
    // Float snapshot recomposed per frame).
    val latestLowerState by rememberUpdatedState(subAxisState.animatedBoundState)
    val latestUpperState by rememberUpdatedState(symAxisState.animatedBoundState)
    val chartShape = RoundedCornerShape(DaxChartTokens.CornerRadius)
    val hudTopPad = DaxChartTokens.HudTopPadding
    val hudEndPad = DaxChartTokens.HudEndPadding
    val plotTopPad = DaxChartTokens.PlotTopWithHud

    val sidePadPx = with(density) { DaxChartTokens.PlotLeftWithYAxis.toPx() }
    val rightPadPx = with(density) { DaxChartTokens.PlotRightPad.toPx() }
    val topPadPx = with(density) { plotTopPad.toPx() }
    val bottomPadPx = with(density) { DaxChartTokens.PlotBottomWithXAxis.toPx() }
    val hitRadiusPx = with(density) { 28.dp.toPx() }
    val faderRadiusPx = with(density) { CouiChartFaderTokens.TrackWidth.toPx() / 2f }

    fun yForDb(db: Float, height: Float, lowerBoundDb: Float, upperBoundDb: Float): Float {
        val top = topPadPx
        val bottom = height - bottomPadPx
        val lo = lowerBoundDb.coerceAtMost(-1f)
        val hi = upperBoundDb.coerceAtLeast(1f)
        val norm = ((db - lo) / (hi - lo)).coerceIn(0f, 1f)
        return bottom - norm * (bottom - top).coerceAtLeast(1f)
    }

    fun valueYForRaw(raw: Float, height: Float, minVal: Float, maxVal: Float): Float {
        val top = topPadPx
        val bottom = height - bottomPadPx
        return valueToFaderY(
            value = raw,
            minVal = minVal,
            maxVal = maxVal,
            plotTop = top,
            plotBottom = bottom,
            r = faderRadiusPx
        )
    }

    fun yForRaw(raw: Float, height: Float, lowerBoundDb: Float, upperBoundDb: Float): Float {
        val loRaw = lowerBoundDb * 16f
        val hiRaw = upperBoundDb * 16f
        return valueYForRaw(raw, height, loRaw, hiRaw)
    }

    val zeroLineWidthPx = with(density) { 1.dp.toPx() }
    // Unselected labels reuse the shared axis style; selected labels are cached
    // separately (SemiBold, same size) so selection changes never re-measure.
    val labelLayouts = remember(textMeasurer, axisTextStyle, labels) {
        labels.map { textMeasurer.measure(it, axisTextStyle) }
    }
    val selectedLabelLayouts = remember(textMeasurer, selectedLabelStyle, labels) {
        labels.map { textMeasurer.measure(it, selectedLabelStyle) }
    }

    val selectedLabel = labels.getOrNull(safeIndex) ?: (safeIndex + 1).toString()
    val hudText = if (gainsRaw.isEmpty()) {
        ""
    } else {
        stringResource(R.string.vb_gain_hud, selectedLabel, DaxScale.formatDb(gainsRaw[safeIndex]))
    }

    DaxChartSurface(
        isLocked = isLocked,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier.semantics { contentDescription = hudText }
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(188.dp)
                    .clip(chartShape)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val gains = latestGains
                            if (gains.isEmpty()) return@awaitEachGesture
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            val count = gains.size
                            val colW = (w - sidePadPx - rightPadPx).coerceAtLeast(1f) / count
                            val top = topPadPx
                            val bottom = h - bottomPadPx

                            var nearestIndex = 0
                            var nearestDx = Float.MAX_VALUE
                            for (i in 0 until count) {
                                val cx = sidePadPx + colW * (i + 0.5f)
                                val dx = abs(cx - down.position.x)
                                if (dx < nearestDx) {
                                    nearestDx = dx
                                    nearestIndex = i
                                }
                            }
                            val hitX = maxOf(hitRadiusPx, colW * 0.5f)
                            if (nearestDx > hitX) return@awaitEachGesture
                            if (down.position.y < top - hitRadiusPx || down.position.y > bottom + hitRadiusPx) {
                                return@awaitEachGesture
                            }

                            if (latestLocked) {
                                // Locked tap only selects; never writes a gain.
                                selectedIndex = nearestIndex
                                return@awaitEachGesture
                            }

                            down.consume()
                            isGestureActive = true
                            selectedIndex = nearestIndex
                            latestHaptics.click()
                            val startRaw = gains[nearestIndex]
                            // Incremental accumulator: each event adds only stepDy
                            // since the previous event, scaled by the CURRENT latest
                            // animated bound, so axis animation with a stationary
                            // finger cannot move the value. accumRaw starts at the
                            // true (possibly out-of-range OEM) raw so a real drag has
                            // no snap jump; lastSentRaw is clamped ONLY as the
                            // comparison baseline, so a plain tap (zero dy) never
                            // callbacks the clamped draw value.
                            var accumRaw = startRaw.toFloat()
                            var prevY = down.position.y
                            var lastSentRaw = startRaw.coerceIn(latestMinRaw, latestMaxRaw)
                            var lastTickBucket = lastSentRaw / 8
                            var dragMoved = false
                            val trackSpan = (bottom - top - faderRadiusPx * 2f).coerceAtLeast(1f)
                            fun boundsNow(): Pair<Float, Float> {
                                val loDb = if (latestMinRaw == -480 && latestMaxRaw == 96) {
                                    -latestLowerState.value
                                } else {
                                    -latestUpperState.value
                                }
                                val hiDb = if (latestMinRaw == -480 && latestMaxRaw == 96) 6f else latestUpperState.value
                                return loDb to hiDb
                            }

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    change.consume()
                                    val stepDy = change.position.y - prevY
                                    prevY = change.position.y
                                    if (stepDy != 0f) dragMoved = true
                                    val (loDb, hiDb) = boundsNow()
                                    val spanDb = (hiDb - loDb).coerceAtLeast(0.01f)
                                    val dyRaw = -(stepDy / trackSpan) * spanDb * 16f
                                    accumRaw = (accumRaw + dyRaw)
                                        .coerceIn(latestMinRaw.toFloat(), latestMaxRaw.toFloat())
                                    val newRaw = accumRaw.roundToInt()
                                        .coerceIn(latestMinRaw, latestMaxRaw)
                                    // Gated on actual drag: a tap/up with zero dy
                                    // (incl. out-of-range OEM) only selects.
                                    if (dragMoved && newRaw != lastSentRaw) {
                                        lastSentRaw = newRaw
                                        val bucket = newRaw / 8
                                        if (bucket != lastTickBucket) {
                                            lastTickBucket = bucket
                                            latestHaptics.tick()
                                        }
                                        latestOnGainChanged(nearestIndex, newRaw)
                                    }
                                }
                            } finally {
                                isGestureActive = false
                            }
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                val count = gainsRaw.size
                if (count > 0) {
                    val top = topPadPx
                    val bottom = h - bottomPadPx
                    val colW = (w - sidePadPx - rightPadPx).coerceAtLeast(1f) / count
                    val animatedLowerDb = -if (isSubBank) subAxisState.animatedBoundState.value else symAxisState.animatedBoundState.value
                    val animatedUpperDb = if (isSubBank) 6f else symAxisState.animatedBoundState.value
                    val activeMix = activeMixState.value
                    val accentPrimary = lerp(onSurfaceVariant, primary, activeMix)
                    val contentAlpha = 0.45f + 0.55f * activeMix
                    val dotColor = lerp(chartBackground, onPrimary, activeMix)
                    val zeroY = yForRaw(0f, h, animatedLowerDb, animatedUpperDb)
                    val loRaw = animatedLowerDb * 16f
                    val hiRaw = animatedUpperDb * 16f

                    clipRect(sidePadPx, top, w - rightPadPx, bottom) {
                    // Grid / zero axis first so it never cuts over fader dots.
                    drawLine(zeroAxisColor.copy(alpha = 0.5f * contentAlpha), Offset(sidePadPx, zeroY), Offset(w - rightPadPx, zeroY), zeroLineWidthPx)
                    }
                    // Faders (incl. COUI outlines/halos) draw AFTER the clip.
                    gainsRaw.forEachIndexed { index, raw ->
                        val cx = sidePadPx + colW * (index + 0.5f)
                        // Draw position clamps out-of-range values; the stored raw is left alone.
                        val valueY = valueYForRaw(raw.toFloat(), h, loRaw, hiRaw)
                        val isSelected = index == safeIndex
                        drawCouiVerticalFader(
                            centerX = cx,
                            plotTop = top,
                            plotBottom = bottom,
                            zeroY = zeroY,
                            valueY = valueY,
                            isUnipolarDown = false,
                            trackColor = onSurface,
                            fillColor = accentPrimary.copy(alpha = if (isSelected) 1f else 0.72f),
                            dotColor = dotColor,
                            isSelected = isSelected,
                            isDragging = isGestureActive && isSelected,
                            alpha = contentAlpha,
                            dotScale = if (isSelected) dotScaleState.value else 1f
                        )
                    }
                    // Column labels (not dimmed, below the plot): unselected uses the
                    // shared axis style; selected uses the cached SemiBold layout with
                    // a draw-time accentPrimary override (keyed off activeMix, not cached).
                    gainsRaw.forEachIndexed { index, _ ->
                        val cx = sidePadPx + colW * (index + 0.5f)
                        val isSelected = index == safeIndex
                        val layout = if (isSelected) {
                            selectedLabelLayouts.getOrNull(index) ?: labelLayouts.getOrNull(index)
                        } else {
                            labelLayouts.getOrNull(index)
                        }
                        if (layout != null) {
                            if (isSelected) {
                                drawText(
                                    layout,
                                    topLeft = Offset(
                                        cx - layout.size.width / 2f,
                                        h - layout.size.height - 6.dp.toPx()
                                    ),
                                    color = accentPrimary
                                )
                            } else {
                                drawText(
                                    layout,
                                    topLeft = Offset(
                                        cx - layout.size.width / 2f,
                                        h - layout.size.height - 6.dp.toPx()
                                    )
                                )
                            }
                        }
                    }
                    // Y-axis labels at their actual coordinates (outside the plot clip).
                    yAxisLayouts.forEach { (db, layout) ->
                        val tickY = yForDb(db, h, animatedLowerDb, animatedUpperDb)
                        val labelY = (tickY - layout.size.height / 2f).coerceIn(
                            top, (bottom - layout.size.height).coerceAtLeast(top)
                        )
                        drawText(layout, topLeft = Offset(8.dp.toPx(), labelY))
                    }
                }
            }
            if (hudText.isNotEmpty()) {
                VbHud(
                    text = hudText,
                    activeMixState = activeMixState,
                    baseColor = onSurfaceVariant,
                    accentColor = primary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = hudTopPad, end = hudEndPad)
                )
            }
        }
    }
}

/**
 * Virtual Bass compressor transfer curve (input dBFS vs output dBFS) with the threshold/makeup
 * node. Dragging is delta-based from the gesture start, so grabbing the node never jumps it.
 */
@Composable
fun VirtualBassCompressorCanvas(
    compressor: List<Int>,
    enabled: Boolean,
    isLocked: Boolean,
    onNodeChanged: (thresholdRaw: Int, makeupRaw: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberDaxHaptics()
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val chartBackground = MaterialTheme.colorScheme.surfaceContainerLowest
    val activeMixState: State<Float> = rememberChartEnabledMixState(enabled, "vbCompressorActiveMix")
    val axisTextStyle = rememberChartAxisLabelStyle()
    val axisDbs60 = remember { floatArrayOf(-60f, -40f, -20f, 0f) }
    val axisDbs100 = remember { floatArrayOf(-100f, -75f, -50f, -25f, 0f) }
    val xAxisLayouts60 = remember(textMeasurer, axisTextStyle) {
        axisDbs60.map { textMeasurer.measure(it.toInt().toString(), axisTextStyle) }
    }
    val xAxisLayouts100 = remember(textMeasurer, axisTextStyle) {
        axisDbs100.map { textMeasurer.measure(it.toInt().toString(), axisTextStyle) }
    }
    val yAxisLayouts60 = remember(textMeasurer, axisTextStyle) {
        axisDbs60.mapIndexed { idx, db ->
            val label = if (db == 0f) "0" else db.toInt().toString()
            idx to (db to textMeasurer.measure(label, axisTextStyle))
        }
    }
    val yAxisLayouts100 = remember(textMeasurer, axisTextStyle) {
        axisDbs100.mapIndexed { idx, db ->
            val label = if (db == 0f) "0" else db.toInt().toString()
            idx to (db to textMeasurer.measure(label, axisTextStyle))
        }
    }
    val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }
    val curvePath = remember { Path() }
    val curveStroke = remember(density) {
        Stroke(width = with(density) { 2.5.dp.toPx() }, cap = StrokeCap.Round)
    }
    val diagWidthPx = with(density) { 1.dp.toPx() }
    val nodeRadiusPx = with(density) { 7.5.dp.toPx() }

    var nodeActive by remember { mutableStateOf(false) }
    var isGestureActive by remember { mutableStateOf(false) }

    val makeupRaw = compressor.getOrElse(1) { 0 }
    val thresholdRaw = compressor.getOrElse(2) { 0 }
    val ratioRaw = compressor.getOrElse(3) { 16 }
    val kneeRaw = compressor.getOrElse(4) { 0 }

    // Synchronized square X/Y range driven by |threshold| (clamped display values only).
    val compAxisState = rememberAdaptiveAxisBound(
        peakValue = abs((thresholdRaw / 16f).coerceIn(-100f, 0f)),
        steps = remember { listOf(60f, 100f) },
        isGestureActive = isGestureActive,
        expandMargin = 8f,
        shrinkMargin = 12f,
        label = "chartAxis"
    )
    val isBound100 = compAxisState.targetBound >= 100f

    val latestCompressor by rememberUpdatedState(compressor)
    val latestLocked by rememberUpdatedState(isLocked)
    val latestOnNodeChanged by rememberUpdatedState(onNodeChanged)
    val latestHaptics by rememberUpdatedState(haptics)
    val latestBoundState by rememberUpdatedState(compAxisState.animatedBoundState)
    val chartShape = RoundedCornerShape(DaxChartTokens.CornerRadius)
    val hudTopPad = DaxChartTokens.HudTopPadding
    val hudEndPad = DaxChartTokens.HudEndPadding
    val plotTopPad = DaxChartTokens.PlotTopWithHud

    val leftPadPx = with(density) { DaxChartTokens.PlotLeftWithYAxis.toPx() }
    val rightPadPx = with(density) { DaxChartTokens.PlotRightPad.toPx() }
    val topPadPx = with(density) { plotTopPad.toPx() }
    val bottomPadPx = with(density) { DaxChartTokens.PlotBottomWithXAxis.toPx() }
    val hitRadiusPx = with(density) { 28.dp.toPx() }

    fun thresholdDbOf(raw: Int): Float = (raw / 16f).coerceIn(-100f, 0f)
    fun makeupDbOf(raw: Int): Float = raw / 16f
    fun ratioOf(raw: Int): Float = (raw / 16f).coerceAtLeast(1f)
    fun kneeDbOf(raw: Int): Float = (raw / 16f).coerceAtLeast(0f)

    // Single bound-parametric mappings shared by draw and gestures: callers
    // pass the current animated bound explicitly (no Latest duplicates).
    fun xForDb(db: Float, width: Float, bound: Float): Float {
        val left = leftPadPx
        val right = width - rightPadPx
        val lo = -bound.coerceAtLeast(1f)
        val norm = ((db.coerceIn(lo, 0f) - lo) / (0f - lo)).coerceIn(0f, 1f)
        return left + norm * (right - left).coerceAtLeast(1f)
    }

    fun yForDb(db: Float, height: Float, bound: Float): Float {
        val top = topPadPx
        val bottom = height - bottomPadPx
        val lo = -bound.coerceAtLeast(1f)
        val norm = ((db.coerceIn(lo, 0f) - lo) / (0f - lo)).coerceIn(0f, 1f)
        return bottom - norm * (bottom - top).coerceAtLeast(1f)
    }

    fun nodePoint(width: Float, height: Float, bound: Float, source: List<Int>): Offset {
        val tDb = thresholdDbOf(source.getOrElse(2) { 0 })
        val outDb = vbTransferDb(
            inputDb = tDb,
            thresholdDb = tDb,
            ratio = ratioOf(source.getOrElse(3) { 16 }),
            kneeDb = kneeDbOf(source.getOrElse(4) { 0 }),
            makeupDb = makeupDbOf(source.getOrElse(1) { 0 })
        )
        return Offset(xForDb(tDb, width, bound), yForDb(outDb, height, bound))
    }

    val hudText = stringResource(
        R.string.vb_compressor_hud,
        vbFormatSignedDb(thresholdRaw, Locale.US),
        "${vbFormatRatioNumber(ratioRaw, Locale.US)}:1"
    )
    val summaryText = stringResource(
        R.string.vb_compressor_summary,
        vbFormatSignedDb(thresholdRaw, Locale.US),
        vbFormatRatioNumber(ratioRaw, Locale.US)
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
                    .clip(chartShape)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (latestCompressor.isEmpty()) return@awaitEachGesture
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            val node = nodePoint(w, h, latestBoundState.value, latestCompressor)
                            val dist = hypot(node.x - down.position.x, node.y - down.position.y)
                            if (dist > hitRadiusPx) return@awaitEachGesture

                            if (latestLocked) {
                                // Locked tap only selects; never writes values.
                                nodeActive = true
                                return@awaitEachGesture
                            }

                            down.consume()
                            nodeActive = true
                            isGestureActive = true
                            latestHaptics.click()

                            val startThresholdRaw = latestCompressor.getOrElse(2) { 0 }
                            val startMakeupRaw = latestCompressor.getOrElse(1) { 0 }
                            var lastSentThreshold = startThresholdRaw
                            var lastSentMakeup = startMakeupRaw
                            var lastTickKey = (startThresholdRaw / 8) * 100000 + (startMakeupRaw / 8)
                            var prevX = down.position.x
                            var prevY = down.position.y
                            // Incremental float accumulators: each event adds only
                            // stepDx/stepDy since the previous event, scaled by the
                            // CURRENT animated bound (60 or 100), so axis animation
                            // with a stationary finger cannot move the node.
                            var accumThreshold = startThresholdRaw.toFloat()
                            var accumMakeup = startMakeupRaw.toFloat()
                            val plotW = (w - leftPadPx - rightPadPx).coerceAtLeast(1f)
                            val plotH = (h - topPadPx - bottomPadPx).coerceAtLeast(1f)
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    change.consume()
                                    val stepDx = change.position.x - prevX
                                    val stepDy = change.position.y - prevY
                                    prevX = change.position.x
                                    prevY = change.position.y
                                    val curBound = latestBoundState.value.coerceAtLeast(1f)
                                    val dThresholdRawStep = (stepDx / plotW) * curBound * 16f
                                    val dMakeupRawStep = (-stepDy / plotH) * curBound * 16f
                                    accumThreshold = (accumThreshold + dThresholdRawStep)
                                        .coerceIn(-1600f, 0f)
                                    accumMakeup = (accumMakeup + dMakeupRawStep)
                                        .coerceIn(-384f, 384f)
                                    val newThreshold = accumThreshold.roundToInt().coerceIn(-1600, 0)
                                    val newMakeup = accumMakeup.roundToInt().coerceIn(-384, 384)
                                    if (newThreshold != lastSentThreshold || newMakeup != lastSentMakeup) {
                                        lastSentThreshold = newThreshold
                                        lastSentMakeup = newMakeup
                                        val key = (newThreshold / 8) * 100000 + (newMakeup / 8)
                                        if (key != lastTickKey) {
                                            lastTickKey = key
                                            latestHaptics.tick()
                                        }
                                        latestOnNodeChanged(newThreshold, newMakeup)
                                    }
                                }
                            } finally {
                                nodeActive = false
                                isGestureActive = false
                            }
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                val left = leftPadPx
                val right = w - rightPadPx
                val top = topPadPx
                val bottom = h - bottomPadPx
                val bound = compAxisState.animatedBoundState.value
                val axisLo = -bound.coerceAtLeast(1f)
                val activeMix = activeMixState.value
                val accentPrimary = lerp(onSurfaceVariant, primary, activeMix)
                val contentAlpha = 0.45f + 0.55f * activeMix
                val dotColor = lerp(chartBackground, onPrimary, activeMix)
                val axisDbs = if (isBound100) axisDbs100 else axisDbs60
                val xLayouts = if (isBound100) xAxisLayouts100 else xAxisLayouts60
                val yLayouts = if (isBound100) yAxisLayouts100 else yAxisLayouts60

                clipRect(left, top, right, bottom) {
                // Faint grid at the discrete ticks inside the adaptive range.
                axisDbs.forEach { db ->
                    if (db >= axisLo && db <= 0f) {
                        val x = xForDb(db, w, bound)
                        drawLine(
                            color = outlineVariant.copy(alpha = 0.3f * contentAlpha),
                            start = Offset(x, top),
                            end = Offset(x, bottom),
                            strokeWidth = 1f,
                            pathEffect = gridDash
                        )
                        val y = yForDb(db, h, bound)
                        drawLine(
                            color = outlineVariant.copy(alpha = 0.3f * contentAlpha),
                            start = Offset(left, y),
                            end = Offset(right, y),
                            strokeWidth = 1f,
                            pathEffect = gridDash
                        )
                    }
                }

                // 1:1 reference diagonal.
                drawLine(
                    color = onSurfaceVariant.copy(alpha = 0.4f * contentAlpha),
                    start = Offset(xForDb(-100f, w, bound), yForDb(-100f, h, bound)),
                    end = Offset(xForDb(0f, w, bound), yForDb(0f, h, bound)),
                    strokeWidth = diagWidthPx,
                    pathEffect = gridDash
                )

                // Transfer curve (clamped to the plot for drawing only).
                val tDb = thresholdDbOf(thresholdRaw)
                val ratio = ratioOf(ratioRaw)
                val kneeDb = kneeDbOf(kneeRaw)
                val makeupDb = makeupDbOf(makeupRaw)
                curvePath.rewind()
                val samples = 72
                for (i in 0..samples) {
                    val inDb = axisLo + (0f - axisLo) * i.toFloat() / samples
                    val outDb = vbTransferDb(inDb, tDb, ratio, kneeDb, makeupDb).coerceIn(axisLo, 0f)
                    val x = xForDb(inDb, w, bound)
                    val y = yForDb(outDb, h, bound)
                    if (i == 0) curvePath.moveTo(x, y) else curvePath.lineTo(x, y)
                }
                drawPath(
                    curvePath,
                    color = accentPrimary.copy(alpha = contentAlpha),
                    style = curveStroke
                )
                }

                // Threshold node draws after the clip (halo/outlines never cut).
                val node = nodePoint(w, h, bound, compressor)
                drawDaxChartNode(
                    center = node,
                    fillColor = accentPrimary,
                    surfaceBg = chartBackground,
                    contentColor = dotColor,
                    radiusPx = nodeRadiusPx,
                    isSelected = nodeActive,
                    isDragging = nodeActive,
                    alpha = contentAlpha
                )

                // Axis labels (not dimmed).
                axisDbs.forEachIndexed { index, db ->
                    if (db >= axisLo && db <= 0f) {
                        val xLayout = xLayouts[index]
                        val x = xForDb(db, w, bound)
                        val labelX = (x - xLayout.size.width / 2f).coerceIn(
                            leftPadPx,
                            (w - rightPadPx - xLayout.size.width).coerceAtLeast(leftPadPx)
                        )
                        drawText(xLayout, topLeft = Offset(labelX, bottom + 5.dp.toPx()))
                    }
                }
                yLayouts.forEach { (_, pair) ->
                    val (db, yLayout) = pair
                    if (db >= axisLo && db <= 0f) {
                        val y = yForDb(db, h, bound)
                        drawText(
                            yLayout,
                            topLeft = Offset(
                                8.dp.toPx(),
                                (y - yLayout.size.height / 2f).coerceIn(top, (bottom - yLayout.size.height).coerceAtLeast(top))
                            )
                        )
                    }
                }
            }
            VbHud(
                text = hudText,
                activeMixState = activeMixState,
                baseColor = onSurfaceVariant,
                accentColor = primary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = hudTopPad, end = hudEndPad)
            )
        }
    }
}
