package com.daxtune.ui.theme

import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass

@Immutable
data class DaxAdaptiveLayout(
    val isMediumWidth: Boolean = false,
    val isExpandedWidth: Boolean = false,
    val isLargeWidth: Boolean = false,
    val isCompactHeight: Boolean = false,
    val tunerPanelWidth: Dp = if (isLargeWidth) 312.dp else 280.dp
)

val LocalDaxAdaptiveLayout = compositionLocalOf { DaxAdaptiveLayout() }

fun WindowAdaptiveInfo.toDaxAdaptiveLayout(): DaxAdaptiveLayout = DaxAdaptiveLayout(
    isMediumWidth = windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND),
    isExpandedWidth = windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND),
    isLargeWidth = windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_LARGE_LOWER_BOUND),
    isCompactHeight = !windowSizeClass.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)
)
