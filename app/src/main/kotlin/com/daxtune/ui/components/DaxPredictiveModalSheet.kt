package com.daxtune.ui.components

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import com.daxtune.ui.theme.DaxShapeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * [ModalBottomSheet] with a uniform predictive-back dismissal that slides the whole
 * sheet surface downward with the finger in every predictive-back style.
 *
 * The built-in M3 predictive-back path is disabled
 * ([ModalBottomSheetProperties.shouldDismissOnBackPress] = false), so no M3
 * shrink-to-center animation is registered on the sheet dialog. Instead, a
 * [PredictiveBackHandler] inside the sheet content resolves against the sheet
 * dialog's own back dispatcher and translates the sheet by the gesture progress
 * while fading the scrim in sync. No root/Activity handler is added, so the
 * tab-level handler in MainActivity and the sheet handler never compete.
 *
 * On commit one critically damped effects animation finishes the visual travel
 * and then calls [onDismissRequest]. Cancellation settles the translation back to
 * zero without dismissing the sheet and without overshoot.
 *
 * Everything else stays native M3: scrim tap and drag settle through the sheet
 * state and call [onDismissRequest] directly, and button-driven closes should use
 * [rememberDaxSheetDismiss] so the sheet stays composed until its slide-down
 * finishes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DaxPredictiveModalSheet(
    sheetState: SheetState,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = DaxShapeTokens.sheet,
    content: @Composable ColumnScope.() -> Unit
) {
    val predictiveOffset = remember(sheetState) { Animatable(0f) }
    var sheetHeightPx by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    var backGeneration by remember { mutableIntStateOf(0) }
    var backCommitted by remember { mutableStateOf(false) }
    var backTracking by remember { mutableStateOf(false) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var dismissRequested by remember { mutableStateOf(false) }
    val currentOnDismiss = rememberUpdatedState(onDismissRequest)
    // Effects specs are critically damped, so settling never overshoots.
    val settleSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val dismissOnce: () -> Unit = {
        if (!dismissRequested) {
            dismissRequested = true
            backGeneration += 1
            settleJob?.cancel()
            settleJob = null
            currentOnDismiss.value()
        }
    }

    // The sheet scrim always fades with the custom downward travel:
    // alpha = baseAlpha * (1 - dismissalProgress). At rest the native M3 scrim
    // alpha/visibility is untouched.
    val dismissalProgress = if (sheetHeightPx > 0) {
        (predictiveOffset.value / sheetHeightPx.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val baseScrimColor = BottomSheetDefaults.ScrimColor
    val scrimColor = baseScrimColor.copy(
        alpha = baseScrimColor.alpha * (1f - dismissalProgress)
    )

    ModalBottomSheet(
        onDismissRequest = dismissOnce,
        sheetState = sheetState,
        sheetGesturesEnabled = !backTracking && !backCommitted,
        modifier = modifier
            .onSizeChanged { sheetHeightPx = it.height }
            .graphicsLayer {
                translationY = predictiveOffset.value
                clip = false
            },
        shape = shape,
        scrimColor = scrimColor,
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = false
        )
    ) {
        PredictiveBackHandler(
            enabled = sheetState.isVisible &&
                sheetState.targetValue != SheetValue.Hidden &&
                !backCommitted && !dismissRequested
        ) { progressFlow ->
            // A committed exit is terminal. A stale enabled callback must still collect
            // the progress flow, but cannot cancel the owner that is closing the dialog.
            if (backCommitted || dismissRequested) {
                progressFlow.collect { }
                return@PredictiveBackHandler
            }
            val generation = ++backGeneration
            settleJob?.cancel()
            backTracking = true
            val startingOffset = predictiveOffset.value
            try {
                progressFlow.collect { backEvent ->
                    if (generation == backGeneration) {
                        val progress = backEvent.progress.coerceIn(0f, 1f)
                        val travel = sheetHeightPx.toFloat().coerceAtLeast(startingOffset)
                        predictiveOffset.snapTo(startingOffset + progress * (travel - startingOffset))
                    }
                }
                if (generation == backGeneration) {
                    backCommitted = true
                    settleJob = scope.launch {
                        try {
                            val travel = sheetHeightPx.toFloat().coerceAtLeast(predictiveOffset.value)
                            // The surface (including its drag handle) is fully offscreen at H.
                            // Native hide is unnecessary here: every caller removes the dialog
                            // on dismissal, while scrim/drag/button closes keep their native hide.
                            predictiveOffset.animateTo(travel, settleSpec)
                            if (generation == backGeneration) {
                                settleJob = null
                                dismissOnce()
                            }
                        } finally {
                            if (generation == backGeneration) {
                                settleJob = null
                                backTracking = false
                                if (scope.isActive) backCommitted = false
                            }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                if (generation == backGeneration && !backCommitted) {
                    settleJob?.cancel()
                    settleJob = scope.launch {
                        try {
                            predictiveOffset.animateTo(0f, settleSpec)
                        } finally {
                            if (generation == backGeneration) {
                                settleJob = null
                                backTracking = false
                            }
                        }
                    }
                }
                throw cancelled
            }
        }
        content()
    }
}
