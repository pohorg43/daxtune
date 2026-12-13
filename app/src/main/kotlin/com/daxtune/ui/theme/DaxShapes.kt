package com.daxtune.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Application shape scale, kept aligned with the current Material 3 Expressive defaults.
 *
 * Keeping the scale explicit gives DaxTune one place to evolve its shape language while
 * preserving the upstream defaults during the first migration step.
 */
val DaxShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    largeIncreased = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
    extraLargeIncreased = RoundedCornerShape(32.dp),
    extraExtraLarge = RoundedCornerShape(48.dp)
)

/** App-specific shapes that sit between the Material 3 shape slots. */
object DaxShapeTokens {
    val card = RoundedCornerShape(26.dp)
    val compactCard = RoundedCornerShape(24.dp)
    val tile = RoundedCornerShape(22.dp)
    val field = RoundedCornerShape(18.dp)
    val pill = RoundedCornerShape(50)
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
}
