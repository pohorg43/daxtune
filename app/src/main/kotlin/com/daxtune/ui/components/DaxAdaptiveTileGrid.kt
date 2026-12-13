package com.daxtune.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.daxtune.ui.theme.DaxDimens
import kotlin.math.floor

/**
 * Non-scroll, width-aware tile grid for small fixed collections (profile tiles,
 * quick-action tiles). The parent screen is expected to provide vertical scrolling;
 * this composable never embeds an unbounded scroll container.
 *
 * Implementation: a single [Layout] whose measure policy computes the column count
 * from the available width, measures every item at a fixed equal width, sizes each
 * row to its tallest item, and places items with [androidx.compose.ui.layout.Placeable]
 * `placeRelative` (so RTL flips placement automatically). All items stay direct
 * children of this one Layout under `key(key(item))`, so a column-count change only
 * re-measures and re-places the same child compositions of the same parent — items
 * are never reparented between row groups. A short final row simply has no children
 * in the trailing cells; no spacer placeholders are composed.
 */
@Composable
fun <T> DaxAdaptiveTileGrid(
    items: List<T>,
    key: (T) -> Any,
    modifier: Modifier = Modifier,
    minTileWidth: Dp = 160.dp,
    minColumns: Int = 2,
    maxColumns: Int = 4,
    content: @Composable (T) -> Unit
) {
    if (items.isEmpty()) return

    val measurePolicy = remember(minTileWidth, minColumns, maxColumns) {
        AdaptiveTileGridMeasurePolicy(
            minTileWidth = minTileWidth,
            minColumns = minColumns,
            maxColumns = maxColumns
        )
    }

    Layout(
        content = {
            items.forEach { item ->
                androidx.compose.runtime.key(key(item)) {
                    Box(propagateMinConstraints = true) {
                        content(item)
                    }
                }
            }
        },
        modifier = modifier,
        measurePolicy = measurePolicy
    )
}

/**
 * Measures [measurables] into equal-width columns: the largest count in
 * [minColumns]..[maxColumns] whose tile width (after [DaxDimens.gridGap] gaps on both
 * axes) is at least [minTileWidth], clamped so narrow widths keep [minColumns].
 * Unbounded width falls back to [minColumns]; a zero/negative tile width (degenerate
 * constraints) also falls back to [minColumns] with a 0px tile width.
 */
private class AdaptiveTileGridMeasurePolicy(
    private val minTileWidth: Dp,
    private val minColumns: Int,
    private val maxColumns: Int
) : MeasurePolicy {

    override fun MeasureScope.measure(
        measurables: List<Measurable>,
        constraints: Constraints
    ): androidx.compose.ui.layout.MeasureResult {
        if (measurables.isEmpty()) {
            return layout(
                width = constraints.minWidth,
                height = constraints.minHeight
            ) {}
        }

        val gapPx = DaxDimens.gridGap.roundToPx()
        val minTilePx = minTileWidth.roundToPx()
        val safeMin = minColumns.coerceAtLeast(1)
        val safeMax = maxColumns.coerceAtLeast(safeMin)

        val columns = if (constraints.hasBoundedWidth) {
            val fit = floor(
                (constraints.maxWidth + gapPx).toFloat() / (minTilePx + gapPx).toFloat()
            ).toInt()
            fit.coerceIn(safeMin, safeMax)
        } else {
            safeMin
        }

        val tileWidthPx = if (constraints.hasBoundedWidth) {
            val available = (constraints.maxWidth - gapPx * (columns - 1)).coerceAtLeast(0)
            available / columns
        } else {
            minTilePx.coerceAtLeast(0)
        }

        val rowConstraints = Constraints.fixedWidth(tileWidthPx)
        val placeables = measurables.map { it.measure(rowConstraints) }

        // Row heights: max height within each row of [columns] items.
        val rowCount = (placeables.size + columns - 1) / columns
        val rowHeights = IntArray(rowCount)
        placeables.forEachIndexed { index, placeable ->
            val row = index / columns
            if (placeable.height > rowHeights[row]) rowHeights[row] = placeable.height
        }

        // Prefix offsets: x = col * (tileWidth + gap), y = sum of previous row heights + gaps.
        val rowY = IntArray(rowCount)
        var accumulatedY = 0
        for (row in 0 until rowCount) {
            rowY[row] = accumulatedY
            accumulatedY += rowHeights[row] + gapPx
        }
        val totalHeight = if (rowCount > 0) accumulatedY - gapPx else 0
        val totalWidth = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            columns * tileWidthPx + gapPx * (columns - 1)
        }

        return layout(
            width = totalWidth.coerceIn(constraints.minWidth, constraints.maxWidth),
            height = totalHeight.coerceIn(constraints.minHeight, constraints.maxHeight)
        ) {
            placeables.forEachIndexed { index, placeable ->
                val col = index % columns
                val row = index / columns
                placeable.placeRelative(
                    x = col * (tileWidthPx + gapPx),
                    y = rowY[row]
                )
            }
        }
    }
}
