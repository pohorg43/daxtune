package com.daxtune.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

/** Explicit application typography baseline for Material 3 Expressive. */
val DaxTypography = Typography()

/**
 * Reusable styles for technical values and diagnostics.
 *
 * These styles intentionally derive from Material 3 slots so future typography changes remain
 * centralized instead of being repeated at every numeric label.
 */
object DaxTextStyles {
    val monoLabelLarge = DaxTypography.labelLarge.copy(
        fontFamily = FontFamily.Monospace,
        fontFeatureSettings = "tnum"
    )

    val monoLabelLargeSemiBold = DaxTypography.labelLarge.copy(
        fontFamily = FontFamily.Monospace,
        fontFeatureSettings = "tnum",
        fontWeight = FontWeight.SemiBold
    )

    val monoLabelMedium = DaxTypography.labelMedium.copy(
        fontFamily = FontFamily.Monospace,
        fontFeatureSettings = "tnum"
    )

    val monoLabelSmall = DaxTypography.labelSmall.copy(
        fontFamily = FontFamily.Monospace,
        fontFeatureSettings = "tnum"
    )

    val monoBodySmall = DaxTypography.bodySmall.copy(
        fontFamily = FontFamily.Monospace,
        fontFeatureSettings = "tnum"
    )

    val numericLabelMedium = DaxTypography.labelMedium.copy(
        fontFamily = FontFamily.Monospace,
        fontFeatureSettings = "tnum"
    )

    val numericLabelLargeBold = DaxTypography.labelLarge.copy(
        fontFamily = FontFamily.Monospace,
        fontFeatureSettings = "tnum",
        fontWeight = FontWeight.Bold
    )
}
