package com.daxtune.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import com.daxtune.state.QuickToggleId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/**
 * Hand-authored 24x24 vector icons for DaxTune.
 *
 * Keeping these as [ImageVector]s lets Compose cache a single vector tree per icon instead of
 * re-running Canvas drawing lambdas on every recomposition/frame. Icons are tinted by `Icon`, so
 * only geometry and per-path alpha are encoded here.
 */
object DaxIcons {
    val Power: ImageVector by lazy {
        icon("Power") {
            arcStroke(cx = 12f, cy = 12f, radius = 8.4f, startDegrees = -52f, endDegrees = 232f, strokeWidth = 2.88f)
            line(12f, 1.92f, 12f, 11.52f, strokeWidth = 2.88f)
        }
    }

    val Bluetooth: ImageVector by lazy {
        icon("Bluetooth") {
            strokePath(2.64f) {
                moveTo(7.2f, 6.72f)
                lineTo(17.28f, 16.8f)
                lineTo(12f, 21.12f)
                lineTo(12f, 2.88f)
                lineTo(17.28f, 7.2f)
                lineTo(7.2f, 17.28f)
            }
        }
    }

    val Headphones: ImageVector by lazy {
        icon("Headphones") {
            arcStroke(cx = 12f, cy = 12f, radius = 8.16f, startDegrees = 180f, endDegrees = 360f, strokeWidth = 2.64f)
            roundRect(x = 2.88f, y = 12.48f, width = 4.8f, height = 8.16f, corner = 1.92f)
            roundRect(x = 16.32f, y = 12.48f, width = 4.8f, height = 8.16f, corner = 1.92f)
        }
    }

    val Speaker: ImageVector by lazy {
        icon("Speaker") {
            fillPath {
                moveTo(3.36f, 9.12f)
                lineTo(8.16f, 9.12f)
                lineTo(13.44f, 4.32f)
                lineTo(13.44f, 19.68f)
                lineTo(8.16f, 14.88f)
                lineTo(3.36f, 14.88f)
                close()
            }
            arcStroke(
                cx = 15.6f,
                cy = 12f,
                radiusX = 5.04f,
                radiusY = 5.76f,
                startDegrees = -42f,
                endDegrees = 42f,
                strokeWidth = 2.64f
            )
        }
    }

    val Reset: ImageVector by lazy {
        icon("Reset") {
            arcStroke(cx = 12f, cy = 12f, radius = 8.64f, startDegrees = -140f, endDegrees = 135f, strokeWidth = 3.36f)
            strokePath(3.36f) {
                moveTo(2.88f, 3.36f)
                lineTo(4.32f, 9.6f)
                lineTo(10.08f, 7.2f)
            }
        }
    }

    val Warning: ImageVector by lazy {
        icon("Warning") {
            strokePath(2.4f) {
                moveTo(12f, 2.88f)
                lineTo(21.6f, 20.64f)
                lineTo(2.4f, 20.64f)
                close()
            }
            line(12f, 9.12f, 12f, 14.4f, strokeWidth = 2.4f)
            filledCircle(12f, 17.52f, 1.44f)
        }
    }

    val ChevronUp: ImageVector by lazy {
        icon("ChevronUp") {
            strokePath(3.6f) {
                moveTo(5.28f, 15.36f)
                lineTo(12f, 8.16f)
                lineTo(18.72f, 15.36f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy {
        icon("ChevronDown") {
            strokePath(3.6f) {
                moveTo(5.28f, 8.64f)
                lineTo(12f, 15.84f)
                lineTo(18.72f, 8.64f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        icon("Plus") {
            line(5.28f, 12f, 18.72f, 12f, strokeWidth = 3.6f)
            line(12f, 5.28f, 12f, 18.72f, strokeWidth = 3.6f)
        }
    }

    val Minus: ImageVector by lazy {
        icon("Minus") {
            line(5.28f, 12f, 18.72f, 12f, strokeWidth = 3.6f)
        }
    }

    val Delete: ImageVector by lazy {
        icon("Delete") {
            fillPath {
                moveTo(6f, 19f)
                curveTo(6f, 20.1f, 6.9f, 21f, 8f, 21f)
                lineTo(16f, 21f)
                curveTo(17.1f, 21f, 18f, 20.1f, 18f, 19f)
                lineTo(18f, 7f)
                lineTo(6f, 7f)
                close()
                moveTo(19f, 4f)
                lineTo(15.5f, 4f)
                lineTo(14.5f, 3f)
                lineTo(9.5f, 3f)
                lineTo(8.5f, 4f)
                lineTo(5f, 4f)
                lineTo(5f, 6f)
                lineTo(19f, 6f)
                close()
            }
        }
    }

    val Bass: ImageVector by lazy {
        icon("Bass") {
            circleStroke(12f, 12f, 9.84f, 2.52f)
            filledCircle(12f, 12f, 4.08f)
        }
    }

    val Surround: ImageVector by lazy {
        icon("Surround") {
            filledCircle(12f, 12f, 2.88f)
            arcStroke(12f, 12f, 9.12f, startDegrees = -55f, endDegrees = 55f, strokeWidth = 2.52f)
            arcStroke(12f, 12f, 9.12f, startDegrees = 125f, endDegrees = 235f, strokeWidth = 2.52f)
        }
    }

    val Dialogue: ImageVector by lazy {
        icon("Dialogue") {
            line(4.32f, 9.6f, 4.32f, 14.4f, 2.52f)
            line(9.36f, 4.32f, 9.36f, 19.68f, 2.52f)
            line(14.64f, 6.72f, 14.64f, 17.28f, 2.52f)
            line(19.68f, 9.12f, 19.68f, 14.88f, 2.52f)
        }
    }

    val Leveler: ImageVector by lazy {
        icon("Leveler") {
            line(2.88f, 5.76f, 21.12f, 5.76f, strokeWidth = 2.142f, alpha = 0.55f)
            line(2.88f, 18.24f, 21.12f, 18.24f, strokeWidth = 2.142f, alpha = 0.55f)
            line(3.84f, 12f, 20.16f, 12f, strokeWidth = 2.898f)
            filledCircle(12f, 12f, 2.64f)
        }
    }

    val Geq: ImageVector by lazy {
        icon("GEQ") {
            line(5.28f, 3.84f, 5.28f, 20.16f, strokeWidth = 2.268f, alpha = 0.45f)
            line(12f, 3.84f, 12f, 20.16f, strokeWidth = 2.268f, alpha = 0.45f)
            line(18.72f, 3.84f, 18.72f, 20.16f, strokeWidth = 2.268f, alpha = 0.45f)
            filledCircle(5.28f, 14.88f, 2.4f)
            filledCircle(12f, 7.68f, 2.4f)
            filledCircle(18.72f, 12f, 2.4f)
        }
    }

    val Peq: ImageVector by lazy {
        icon("PEQ") {
            strokePath(2.52f) {
                moveTo(2.4f, 15.84f)
                curveTo(7.68f, 15.84f, 8.64f, 5.28f, 12.48f, 6.24f)
                curveTo(16.32f, 7.2f, 17.28f, 17.28f, 21.6f, 13.44f)
            }
            filledCircle(12.48f, 6.24f, 2.16f)
        }
    }

    val Ieq: ImageVector by lazy {
        icon("IEQ") {
            strokePath(2.52f) {
                moveTo(12f, 2.88f)
                lineTo(14.4f, 9.6f)
                lineTo(21.12f, 12f)
                lineTo(14.4f, 14.4f)
                lineTo(12f, 21.12f)
                lineTo(9.6f, 14.4f)
                lineTo(2.88f, 12f)
                lineTo(9.6f, 9.6f)
                close()
            }
        }
    }

    val Optimizer: ImageVector by lazy {
        icon("Optimizer") {
            line(2.88f, 12f, 21.12f, 12f, strokeWidth = 2.016f, alpha = 0.45f)
            strokePath(2.52f) {
                moveTo(3.36f, 17.28f)
                lineTo(10.08f, 7.68f)
                lineTo(15.36f, 13.92f)
                lineTo(20.64f, 5.76f)
            }
        }
    }

    val VirtualBass: ImageVector by lazy {
        icon("VirtualBass") {
            filledCircle(12f, 12f, 3.6f)
            circleStroke(12f, 12f, 7.2f, 2.52f, alpha = 0.65f)
            circleStroke(12f, 12f, 10.56f, 2.52f, alpha = 0.35f)
        }
    }

    val SurroundDecoder: ImageVector by lazy {
        icon("SurroundDecoder") {
            roundRect(x = 3.36f, y = 3.36f, width = 5.76f, height = 5.76f, corner = 1.44f)
            roundRect(x = 14.88f, y = 3.36f, width = 5.76f, height = 5.76f, corner = 1.44f)
            roundRect(x = 3.36f, y = 14.88f, width = 5.76f, height = 5.76f, corner = 1.44f)
            roundRect(x = 14.88f, y = 14.88f, width = 5.76f, height = 5.76f, corner = 1.44f)
            filledCircle(12f, 12f, 2.4f)
        }
    }

    val BassMbdrc: ImageVector by lazy {
        icon("BassMbdrc") {
            line(4.8f, 18.72f, 4.8f, 6.72f, strokeWidth = 3.15f)
            line(12f, 18.72f, 12f, 10.56f, strokeWidth = 3.15f)
            line(19.2f, 18.72f, 19.2f, 13.92f, strokeWidth = 3.15f)
        }
    }

    val VolumeModeler: ImageVector by lazy {
        icon("VolumeModeler") {
            arcStroke(12f, 12f, 8.64f, startDegrees = 140f, endDegrees = 400f, strokeWidth = 2.52f)
            line(12f, 12.48f, 17.28f, 7.2f, strokeWidth = 2.52f)
            filledCircle(12f, 12.48f, 2.16f)
        }
    }

    val ThemeSystem: ImageVector by lazy {
        icon("ThemeSystem") {
            fillPath {
                moveTo(12f, 2.88f)
                arcTo(9.12f, 9.12f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 12f, y1 = 21.12f)
                lineTo(12f, 12f)
                close()
            }
            circleStroke(12f, 12f, 9.12f, 2.88f)
        }
    }

    val ThemeLight: ImageVector by lazy {
        icon("ThemeLight") {
            filledCircle(12f, 12f, 5.28f)
            strokePath(2.88f) {
                repeat(8) { index ->
                    val angle = index * 45f
                    moveTo(
                        12f + 8.16f * cosDegrees(angle),
                        12f + 8.16f * sinDegrees(angle)
                    )
                    lineTo(
                        12f + 11.04f * cosDegrees(angle),
                        12f + 11.04f * sinDegrees(angle)
                    )
                }
            }
        }
    }

    val ThemeDark: ImageVector by lazy {
        icon("ThemeDark") {
            fillPath {
                moveTo(14.28f, 3.6096f)
                curveTo(4.248f, 5.4336f, 4.248f, 19.4784f, 15.4656f, 20.0256f)
                curveTo(18.9312f, 20.0256f, 20.7552f, 17.1072f, 20.3904f, 14.736f)
                curveTo(13.4592f, 15.8304f, 9.9936f, 9.6288f, 14.28f, 3.6096f)
                close()
            }
        }
    }

    fun forQuickToggle(kind: QuickToggleId): ImageVector = when (kind) {
        QuickToggleId.BASS -> Bass
        QuickToggleId.SURROUND -> Surround
        QuickToggleId.DIALOGUE -> Dialogue
        QuickToggleId.LEVELER -> Leveler
        QuickToggleId.GEQ -> Geq
        QuickToggleId.PEQ -> Peq
        QuickToggleId.IEQ -> Ieq
        QuickToggleId.OPTIMIZER -> Optimizer
        QuickToggleId.VIRTUAL_BASS -> VirtualBass
        QuickToggleId.SURROUND_DECODER -> SurroundDecoder
        QuickToggleId.BASS_MBDRC -> BassMbdrc
        QuickToggleId.VOLUME_MODELER -> VolumeModeler
    }
}

private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply(block).build()

private fun ImageVector.Builder.strokePath(
    strokeWidth: Float,
    alpha: Float = 1f,
    block: PathBuilder.() -> Unit
) {
    path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeAlpha = alpha,
        strokeLineWidth = strokeWidth,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round
    ) {
        block()
    }
}

private fun ImageVector.Builder.fillPath(
    alpha: Float = 1f,
    block: PathBuilder.() -> Unit
) {
    path(
        fill = SolidColor(Color.Black),
        fillAlpha = alpha
    ) {
        block()
    }
}

private fun ImageVector.Builder.line(
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    strokeWidth: Float,
    alpha: Float = 1f
) {
    strokePath(strokeWidth, alpha) {
        moveTo(x1, y1)
        lineTo(x2, y2)
    }
}

private fun ImageVector.Builder.filledCircle(
    cx: Float,
    cy: Float,
    radius: Float,
    alpha: Float = 1f
) {
    fillPath(alpha) {
        moveTo(cx, cy - radius)
        arcTo(radius, radius, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = cx, y1 = cy + radius)
        arcTo(radius, radius, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = cx, y1 = cy - radius)
        close()
    }
}

private fun ImageVector.Builder.circleStroke(
    cx: Float,
    cy: Float,
    radius: Float,
    strokeWidth: Float,
    alpha: Float = 1f
) {
    strokePath(strokeWidth, alpha) {
        moveTo(cx, cy - radius)
        arcTo(radius, radius, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = cx, y1 = cy + radius)
        arcTo(radius, radius, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = cx, y1 = cy - radius)
        close()
    }
}

private fun ImageVector.Builder.roundRect(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    corner: Float,
    alpha: Float = 1f
) {
    fillPath(alpha) {
        moveTo(x + corner, y)
        lineTo(x + width - corner, y)
        quadTo(x + width, y, x + width, y + corner)
        lineTo(x + width, y + height - corner)
        quadTo(x + width, y + height, x + width - corner, y + height)
        lineTo(x + corner, y + height)
        quadTo(x, y + height, x, y + height - corner)
        lineTo(x, y + corner)
        quadTo(x, y, x + corner, y)
        close()
    }
}

/**
 * Draws a circular/elliptical arc as short SVG arc segments. Splitting long sweeps into <=90°
 * pieces keeps [arcTo] unambiguous and avoids incorrectly flipping the arc with the large-arc flag.
 */
private fun ImageVector.Builder.arcStroke(
    cx: Float,
    cy: Float,
    radius: Float,
    startDegrees: Float,
    endDegrees: Float,
    strokeWidth: Float,
    alpha: Float = 1f
) {
    arcStroke(
        cx = cx,
        cy = cy,
        radiusX = radius,
        radiusY = radius,
        startDegrees = startDegrees,
        endDegrees = endDegrees,
        strokeWidth = strokeWidth,
        alpha = alpha
    )
}

private fun ImageVector.Builder.arcStroke(
    cx: Float,
    cy: Float,
    radiusX: Float,
    radiusY: Float,
    startDegrees: Float,
    endDegrees: Float,
    strokeWidth: Float,
    alpha: Float = 1f
) {
    strokePath(strokeWidth, alpha) {
        val sweep = endDegrees - startDegrees
        val segments = ceil(abs(sweep) / 90f).toInt().coerceAtLeast(1)
        val step = sweep / segments
        var angle = startDegrees
        moveTo(
            cx + radiusX * cosDegrees(angle),
            cy + radiusY * sinDegrees(angle)
        )
        repeat(segments) {
            angle += step
            arcTo(
                horizontalEllipseRadius = radiusX,
                verticalEllipseRadius = radiusY,
                theta = 0f,
                isMoreThanHalf = false,
                isPositiveArc = step > 0f,
                x1 = cx + radiusX * cosDegrees(angle),
                y1 = cy + radiusY * sinDegrees(angle)
            )
        }
    }
}

private fun cosDegrees(degrees: Float): Float = cos(degrees * PI / 180.0).toFloat()

private fun sinDegrees(degrees: Float): Float = sin(degrees * PI / 180.0).toFloat()
