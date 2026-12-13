package com.daxtune.ui.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Keeps a sheet composed until its programmatic slide-down has finished. */
@OptIn(ExperimentalMaterial3Api::class)
internal class DaxSheetDismissController(
    private val sheetState: SheetState,
    private val scope: CoroutineScope
) {
    private var dismissJob: Job? = null

    fun dismiss(onHidden: () -> Unit) {
        if (dismissJob?.isActive == true) return

        dismissJob = scope.launch {
            sheetState.hide()
            if (!sheetState.isVisible) onHidden()
        }
    }
}

/**
 * Use for buttons and item selection. ModalBottomSheet already hides itself before calling its
 * onDismissRequest for back, scrim and drag dismissal, so those callbacks stay direct.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberDaxSheetDismiss(sheetState: SheetState): DaxSheetDismissController {
    val scope = rememberCoroutineScope()
    return remember(sheetState, scope) { DaxSheetDismissController(sheetState, scope) }
}
