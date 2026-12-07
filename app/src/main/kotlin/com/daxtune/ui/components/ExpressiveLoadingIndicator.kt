package com.daxtune.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Material 3 Expressive morphing shape loading indicator (Google Play / Android 16 style).
 * Smoothly rotates and morphs between expressive geometric silhouettes (clover -> scalloped star ->
 * soft squircle -> 6-lobe flower -> rounded triangle) using pure Compose Canvas (zero extra deps).
 */
@Composable
fun ExpressiveLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    contained: Boolean = true,
    color: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
) {
    val transition = rememberInfiniteTransition(label = "m3_expressive_loader")
    val morphPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "morph_phase"
    )
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    // Smooth polar silhouettes defined by (lobeCount, amplitude, secondaryLobe, secondaryAmp)
    data class ShapeSpec(val n1: Float, val a1: Float, val n2: Float, val a2: Float)
    val shapes = listOf(
        ShapeSpec(4f, 0.20f, 8f, 0.03f),   // Soft 4-leaf clover
        ShapeSpec(7f, 0.14f, 14f, 0.02f),  // Play-style scalloped cookie
        ShapeSpec(4f, 0.08f, 0f, 0.00f),   // Expressive squircle / pillow
        ShapeSpec(6f, 0.18f, 12f, 0.02f)   // 6-lobe flower
    )

    fun smoothStep(t: Float): Float = t * t * (3f - 2f * t)

    val drawBlock: @Composable () -> Unit = {
        Canvas(modifier = Modifier.size(if (contained) size * 0.62f else size)) {
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val baseR = (this.size.minDimension / 2f) * 0.78f

            val idxA = morphPhase.toInt().coerceIn(0, shapes.lastIndex)
            val idxB = (idxA + 1) % shapes.size
            val frac = smoothStep(morphPhase - idxA)
            val sA = shapes[idxA]
            val sB = shapes[idxB]

            val steps = 96
            val path = Path()
            for (i in 0..steps) {
                val theta = (i.toFloat() / steps.toFloat()) * (2.0 * PI).toFloat()
                val rA = 1f + sA.a1 * cos(sA.n1 * theta) + sA.a2 * cos(sA.n2 * theta)
                val rB = 1f + sB.a1 * cos(sB.n1 * theta) + sB.a2 * cos(sB.n2 * theta)
                val r = baseR * (rA * (1f - frac) + rB * frac)
                val ang = theta + rotation
                val x = cx + r * cos(ang)
                val y = cy + r * sin(ang)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path = path, color = color)
        }
    }

    if (contained) {
        Surface(
            modifier = modifier.size(size),
            shape = CircleShape,
            color = containerColor
        ) {
            Box(contentAlignment = Alignment.Center) {
                drawBlock()
            }
        }
    } else {
        Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
            drawBlock()
        }
    }
}
