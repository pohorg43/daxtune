package com.daxtune.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import com.daxtune.ui.theme.DaxDimens
import com.daxtune.ui.theme.DaxShapeTokens

/**
 * Slot-based card shell for the shared DaxTune surface language.
 *
 * Callers can override shape, colors, border and padding without recreating the common Material 3
 * Expressive surface recipe at every screen.
 */
@Composable
fun DaxSectionCard(
    modifier: Modifier = Modifier,
    shape: Shape = DaxShapeTokens.card,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = Color.Unspecified,
    borderColor: Color? = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
    borderWidth: Dp = DaxDimens.borderWidth,
    contentPadding: PaddingValues = PaddingValues(DaxDimens.cardPadding),
    content: @Composable ColumnScope.() -> Unit
) {
    val resolvedContentColor = if (contentColor == Color.Unspecified) {
        contentColorFor(containerColor)
    } else {
        contentColor
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = resolvedContentColor
        ),
        border = borderColor?.let { BorderStroke(borderWidth, it) }
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}
