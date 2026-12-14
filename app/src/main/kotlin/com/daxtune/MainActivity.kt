package com.daxtune

import android.app.Application
import android.os.Bundle
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.ExperimentalMaterial3AdaptiveNavigationSuiteApi
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.daxtune.state.DaxTuneController
import com.daxtune.state.PredictiveBackStyle
import com.daxtune.ui.components.ExpressiveLoadingIndicator
import com.daxtune.ui.components.DaxSectionCard
import com.daxtune.ui.components.LocalHapticEnabled
import com.daxtune.ui.components.rememberDaxHaptics
import com.daxtune.ui.screens.DashboardScreen
import com.daxtune.ui.screens.PresetsScreen
import com.daxtune.ui.screens.SettingsScreen
import com.daxtune.ui.screens.TunerScreen
import com.daxtune.ui.theme.DaxDimens
import com.daxtune.ui.theme.DaxTuneTheme
import com.daxtune.ui.theme.LocalDaxAdaptiveLayout
import com.daxtune.ui.theme.ThemeMode
import com.daxtune.ui.theme.toDaxAdaptiveLayout
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal enum class MainTab(val labelRes: Int) {
    OVERVIEW(R.string.nav_dashboard),
    TUNING(R.string.nav_tuning),
    PRESETS(R.string.nav_presets),
    SETTINGS(R.string.nav_settings)
}

/**
 * ViewModel-scoped navigation + controller owner. The [controller] is created once per
 * ViewModel (survives rotation, released only in [onCleared]) and [currentTab] is retained
 * across configuration changes, without persisting across launches. Overview is the fixed
 * root: selecting Overview is the only back target, and any direct tab selection just sets
 * [currentTab] (no back-stack).
 */
internal class MainNavigationState(application: Application) : AndroidViewModel(application) {

    val controller = DaxTuneController(application)

    var currentTab by mutableStateOf(MainTab.OVERVIEW)
        private set

    fun selectTab(tab: MainTab) {
        currentTab = tab
    }

    override fun onCleared() {
        controller.release()
        super.onCleared()
    }
}

/** Adjacent-tab swipe progress: abs(dx) / content width, clamped to [0, 1]. */
private fun swipeProgressForFinger(dx: Float, contentWidthPx: Int): Float =
    (abs(dx) / contentWidthPx.coerceAtLeast(1)).coerceIn(0f, 1f)

private fun MainTab.neighbor(step: Int): MainTab? =
    MainTab.entries.getOrNull(ordinal + step)

/** Which kind of gesture currently owns the layer preview. */
private enum class TabGestureMode { NONE, SYSTEM_BACK, PAGER }

/** How a tab layer participates in the current transition. */
private enum class TabLayerRole {
    HIDDEN,
    IDLE,
    TAP_OUTGOING,
    TAP_INCOMING,
    BACK_TARGET,
    BACK_SOURCE,
    PAGER_TARGET,
    PAGER_SOURCE
}

private class BackTouchTracker(
    var startX: Float = 0f,
    var startY: Float = 0f,
    var useTouchX: Boolean = false
)

class MainActivity : ComponentActivity() {

    private lateinit var navigationState: MainNavigationState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        navigationState = ViewModelProvider(this).get(MainNavigationState::class.java)
        val controller = navigationState.controller
        setContent {
            DaxTuneTheme(
                themeMode = controller.themeMode,
                useDynamicColor = controller.useDynamicColor
            ) {
                DaxTuneRoot(controller, navigationState)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val ctrl = navigationState.controller
        if (ctrl.env != null) {
            ctrl.detectActiveAudioRoute(autoSelect = ctrl.autoFollowRoute)
        }
    }

    override fun onStop() {
        super.onStop()
        navigationState.controller.flushPendingAutoPersist()
    }
}

@OptIn(ExperimentalMaterial3AdaptiveNavigationSuiteApi::class)
@Composable
private fun DaxTuneRoot(controller: DaxTuneController, navigationState: MainNavigationState) {
    val adaptiveInfo = currentWindowAdaptiveInfoV2()
    val navigationSuiteType = NavigationSuiteScaffoldDefaults.navigationSuiteType(adaptiveInfo)
    CompositionLocalProvider(
        LocalDaxAdaptiveLayout provides adaptiveInfo.toDaxAdaptiveLayout(),
        LocalHapticEnabled provides controller.hapticFeedbackEnabled
    ) {
        DaxTuneScaffold(controller, navigationState, navigationSuiteType)
    }
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3AdaptiveNavigationSuiteApi::class
)
@Composable
private fun DaxTuneScaffold(
    controller: DaxTuneController,
    navigationState: MainNavigationState,
    navigationSuiteType: NavigationSuiteType
) {
    val snackbarHost = remember { SnackbarHostState() }
    val haptics = rememberDaxHaptics()
    val currentTab = navigationState.currentTab
    val saveableStateHolder = rememberSaveableStateHolder()
    var showRootPermissionHint by remember { mutableStateOf(false) }
    var rootRetryGeneration by remember { mutableIntStateOf(0) }
    val isConnecting = controller.isLoading && controller.env == null && controller.errorMessage == null
    val lifecycleOwner = LocalLifecycleOwner.current
    var tabContentWidthPx by remember { mutableIntStateOf(0) }
    val navigationScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val warmTabsState = remember { mutableStateOf(setOf(MainTab.OVERVIEW)) }
    LaunchedEffect(currentTab) {
        warmTabsState.value = warmTabsState.value + currentTab
    }
    // Effects springs are critically damped: full-screen settles never overshoot.
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    // Tap transitions keep the incoming tab composed at the same slot while the
    // outgoing tab fades away, so returning to a tab never replays its content
    // entry animations.
    val outgoingTabState = remember { mutableStateOf<MainTab?>(null) }
    var outgoingTab by outgoingTabState
    val tapAlpha = remember { Animatable(0f) }
    var tapJob by remember { mutableStateOf<Job?>(null) }
    var tapGeneration by remember { mutableIntStateOf(0) }

    // Gesture previews: system-edge back always targets Overview; the full-screen
    // swipe pages between adjacent tabs. [gestureProgress] is 0..1 in both cases.
    val gestureModeState = remember { mutableStateOf(TabGestureMode.NONE) }
    var gestureMode by gestureModeState
    val gestureSourceTabState = remember { mutableStateOf(MainTab.OVERVIEW) }
    var gestureSourceTab by gestureSourceTabState
    val gestureTargetTabState = remember { mutableStateOf(MainTab.OVERVIEW) }
    var gestureTargetTab by gestureTargetTabState
    val gestureSwipeEdgeState = remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    var gestureSwipeEdge by gestureSwipeEdgeState
    val gesturePagerForwardState = remember { mutableStateOf(true) }
    var gesturePagerForward by gesturePagerForwardState
    val gestureProgress = remember { Animatable(0f) }
    val backTouchTracker = remember { BackTouchTracker() }
    val backTouchDeltaYState = remember { mutableFloatStateOf(0f) }
    var backTouchDeltaY by backTouchDeltaYState
    var backDragJob by remember { mutableStateOf<Job?>(null) }
    var lastBackTarget by remember { mutableFloatStateOf(-1f) }
    // Material 3-only post-commit exit: the source card glides away while the
    // Overview layer is already composed underneath.
    val backCommitProgress = remember { Animatable(0f) }
    var gestureJob by remember { mutableStateOf<Job?>(null) }
    var gestureGeneration by remember { mutableIntStateOf(0) }

    fun cancelTapImmediately() {
        tapJob?.cancel()
        tapJob = null
        tapGeneration += 1
        outgoingTab = null
        navigationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            tapAlpha.snapTo(1f)
        }
    }

    fun cancelGestureImmediately() {
        if (gestureMode == TabGestureMode.NONE && gestureJob == null && backDragJob == null) return
        backDragJob?.cancel()
        backDragJob = null
        lastBackTarget = -1f
        gestureJob?.cancel()
        gestureJob = null
        gestureGeneration += 1
        gestureMode = TabGestureMode.NONE
        backTouchDeltaY = 0f
        navigationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            gestureProgress.snapTo(0f)
            backCommitProgress.snapTo(0f)
        }
    }

    fun requestTab(tab: MainTab) {
        if (tab == navigationState.currentTab && gestureMode == TabGestureMode.NONE) return
        cancelGestureImmediately()
        if (tab == navigationState.currentTab) {
            cancelTapImmediately()
            return
        }
        val from = navigationState.currentTab
        warmTabsState.value = warmTabsState.value + setOf(from, tab)
        tapJob?.cancel()
        val generation = ++tapGeneration
        outgoingTab = from
        navigationState.selectTab(tab)
        tapJob = navigationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            tapAlpha.snapTo(0f)
            try {
                tapAlpha.animateTo(1f, effectsSpec)
            } finally {
                if (generation == tapGeneration) {
                    outgoingTab = null
                    tapJob = null
                }
            }
        }
    }

    fun beginSystemBack(edge: Int): Boolean {
        val source = navigationState.currentTab
        if (source == MainTab.OVERVIEW) return false
        if (gestureMode != TabGestureMode.NONE) return false
        cancelTapImmediately()
        gestureJob?.cancel()
        gestureJob = null
        gestureGeneration += 1
        gestureMode = TabGestureMode.SYSTEM_BACK
        gestureSourceTab = source
        gestureTargetTab = MainTab.OVERVIEW
        gestureSwipeEdge = edge
        warmTabsState.value = warmTabsState.value + setOf(source, MainTab.OVERVIEW)
        backDragJob?.cancel()
        backDragJob = null
        lastBackTarget = -1f
        backTouchTracker.startX = 0f
        backTouchTracker.startY = 0f
        backTouchTracker.useTouchX = false
        backTouchDeltaY = 0f
        return true
    }

    fun beginPager(step: Int): Boolean {
        if (gestureMode != TabGestureMode.NONE) return false
        val source = navigationState.currentTab
        val target = source.neighbor(step) ?: return false
        cancelTapImmediately()
        gestureJob?.cancel()
        gestureJob = null
        gestureGeneration += 1
        gestureMode = TabGestureMode.PAGER
        gestureSourceTab = source
        gestureTargetTab = target
        warmTabsState.value = warmTabsState.value + setOf(source, target)
        gesturePagerForward = step > 0
        gestureSwipeEdge = if (step > 0) {
            BackEventCompat.EDGE_LEFT
        } else {
            BackEventCompat.EDGE_RIGHT
        }
        navigationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            gestureProgress.snapTo(0f)
        }
        return true
    }

    suspend fun updateGestureProgress(progress: Float) {
        if (gestureMode == TabGestureMode.NONE) return
        gestureProgress.snapTo(progress.coerceIn(0f, 1f))
    }

    fun animateSystemBackProgress(target: Float) {
        if (gestureMode != TabGestureMode.SYSTEM_BACK) return
        val clamped = target.coerceIn(0f, 1f)
        if (lastBackTarget >= 0f && abs(clamped - lastBackTarget) < 0.0005f) return
        lastBackTarget = clamped
        val dragStiffness = if (controller.predictiveBackStyle == PredictiveBackStyle.COLOR_OS) {
            5000f
        } else {
            1500f
        }
        backDragJob = navigationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            gestureProgress.animateTo(
                targetValue = clamped,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = dragStiffness,
                    visibilityThreshold = 0.0005f
                )
            )
        }
    }

    fun finishGesture(commit: Boolean, progressVelocity: Float = 0f) {
        if (gestureMode == TabGestureMode.NONE) return
        backDragJob?.cancel()
        backDragJob = null
        lastBackTarget = -1f
        val generation = gestureGeneration
        val material3SystemBack = gestureMode == TabGestureMode.SYSTEM_BACK &&
            controller.predictiveBackStyle == PredictiveBackStyle.MATERIAL_3
        val colorOsSystemBack = gestureMode == TabGestureMode.SYSTEM_BACK &&
            controller.predictiveBackStyle == PredictiveBackStyle.COLOR_OS
        gestureJob?.cancel()
        gestureJob = navigationScope.launch {
            try {
                if (commit) {
                    haptics.click()
                    if (material3SystemBack) {
                        // Keep backProgress at the release value. The whole source card
                        // glides out while Overview, already composed underneath, scales up.
                        backCommitProgress.animateTo(1f, animationSpec = effectsSpec)
                        if (generation == gestureGeneration) {
                            navigationState.selectTab(MainTab.OVERVIEW)
                            gestureMode = TabGestureMode.NONE
                            gestureProgress.snapTo(0f)
                            backCommitProgress.snapTo(0f)
                            backTouchDeltaY = 0f
                            backTouchTracker.startX = 0f
                            backTouchTracker.startY = 0f
                            backTouchTracker.useTouchX = false
                        }
                    } else if (colorOsSystemBack) {
                        val width = tabContentWidthPx.coerceAtLeast(1).toFloat()
                        val minVelocity = 120f / width
                        val maxVelocity = 10000f / width
                        gestureProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = 400f,
                                visibilityThreshold = 0.0005f
                            ),
                            initialVelocity = maxOf(progressVelocity, minVelocity)
                                .coerceAtMost(maxVelocity)
                        )
                        if (generation == gestureGeneration) {
                            val target = gestureTargetTab
                            navigationState.selectTab(target)
                            gestureMode = TabGestureMode.NONE
                            gestureProgress.snapTo(0f)
                        }
                    } else {
                        gestureProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = effectsSpec,
                            initialVelocity = progressVelocity.coerceIn(0f, 8f)
                        )
                        if (generation == gestureGeneration) {
                            val target = gestureTargetTab
                            navigationState.selectTab(target)
                            gestureMode = TabGestureMode.NONE
                            gestureProgress.snapTo(0f)
                        }
                    }
                } else {
                    if (material3SystemBack) {
                        backCommitProgress.snapTo(0f)
                    }
                    if (colorOsSystemBack) {
                        val width = tabContentWidthPx.coerceAtLeast(1).toFloat()
                        gestureProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = 450f,
                                visibilityThreshold = 0.0005f
                            ),
                            initialVelocity = progressVelocity.coerceIn(-10000f / width, 0f)
                        )
                    } else {
                        gestureProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = effectsSpec,
                            initialVelocity = progressVelocity.coerceIn(-8f, 0f)
                        )
                    }
                    if (generation == gestureGeneration) {
                        gestureMode = TabGestureMode.NONE
                        gestureProgress.snapTo(0f)
                        backCommitProgress.snapTo(0f)
                        backTouchDeltaY = 0f
                        backTouchTracker.startX = 0f
                        backTouchTracker.startY = 0f
                        backTouchTracker.useTouchX = false
                    }
                }
            } catch (cancelled: CancellationException) {
                if (generation == gestureGeneration) {
                    gestureJob = null
                    gestureMode = TabGestureMode.NONE
                    backTouchDeltaY = 0f
                    backTouchTracker.startX = 0f
                    backTouchTracker.startY = 0f
                    backTouchTracker.useTouchX = false
                    navigationScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        gestureProgress.snapTo(0f)
                        backCommitProgress.snapTo(0f)
                    }
                }
                throw cancelled
            } finally {
                if (generation == gestureGeneration) {
                    gestureJob = null
                    if (gestureMode == TabGestureMode.NONE) {
                        backTouchDeltaY = 0f
                        backTouchTracker.startX = 0f
                        backTouchTracker.startY = 0f
                        backTouchTracker.useTouchX = false
                        navigationScope.launch(start = CoroutineStart.UNDISPATCHED) {
                            backCommitProgress.snapTo(0f)
                        }
                    }
                }
            }
        }
    }

    fun cancelGesture(progressVelocity: Float = 0f) = finishGesture(
        commit = false,
        progressVelocity = progressVelocity
    )

    val canNavigateBack = currentTab != MainTab.OVERVIEW && controller.env != null

    // System-edge predictive back always targets Overview; disabled on Overview so
    // platform back-to-home keeps working. A zero-event back (3-button) selects Overview
    // with the normal tap transition.
    PredictiveBackHandler(enabled = canNavigateBack) { progressFlow ->
        var started = false
        try {
            progressFlow.collect { backEvent ->
                if (!started) {
                    if (!beginSystemBack(backEvent.swipeEdge)) return@collect
                    backTouchTracker.startX = backEvent.touchX
                    backTouchTracker.startY = backEvent.touchY
                    backTouchTracker.useTouchX = backEvent.touchX > 0f || backEvent.touchY > 0f
                    started = true
                }
                backTouchDeltaY = backEvent.touchY - backTouchTracker.startY
                if (controller.predictiveBackStyle == PredictiveBackStyle.MATERIAL_3) {
                    animateSystemBackProgress(backEvent.progress)
                } else {
                    val dx = if (gestureSwipeEdge == BackEventCompat.EDGE_LEFT) {
                        backEvent.touchX - backTouchTracker.startX
                    } else {
                        backTouchTracker.startX - backEvent.touchX
                    }
                    if (backTouchTracker.useTouchX && tabContentWidthPx > 0) {
                        animateSystemBackProgress(
                            (dx / tabContentWidthPx.toFloat()).coerceIn(0f, 1f)
                        )
                    } else {
                        animateSystemBackProgress(backEvent.progress)
                    }
                }
            }
            if (started) {
                val releaseVelocity = gestureProgress.velocity
                finishGesture(commit = true, progressVelocity = releaseVelocity)
            } else {
                haptics.click()
                requestTab(MainTab.OVERVIEW)
            }
        } catch (cancelled: CancellationException) {
            if (started) cancelGesture(progressVelocity = gestureProgress.velocity)
            throw cancelled
        }
    }

    LaunchedEffect(controller) { controller.refreshAll() }

    fun retryRootConnection() {
        showRootPermissionHint = false
        rootRetryGeneration += 1
        controller.refreshAll()
    }

    LaunchedEffect(isConnecting, rootRetryGeneration) {
        if (!isConnecting) {
            showRootPermissionHint = false
        } else {
            showRootPermissionHint = false
            delay(4500L)
            if (controller.isLoading && controller.env == null && controller.errorMessage == null) {
                showRootPermissionHint = true
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (controller.env == null && (showRootPermissionHint || controller.errorMessage != null)) {
                    retryRootConnection()
                } else if (controller.env != null) {
                    controller.onAppResumed()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(controller.statusBanner) {
        val msg = controller.statusBanner ?: return@LaunchedEffect
        snackbarHost.showSnackbar(msg)
        controller.clearBanner()
    }

    if (controller.showFirstAutoApplyDialog) {
        val installedMsg = stringResource(R.string.auto_apply_installed_banner)
        AlertDialog(
            onDismissRequest = { controller.dismissFirstAutoApply() },
            shape = MaterialTheme.shapes.extraLarge,
            title = {
                Text(
                    text = stringResource(R.string.commit_module_dialog_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.commit_module_dialog_body),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptics.click()
                        controller.confirmFirstAutoApply(installedMsg)
                    },
                    shape = CircleShape
                ) {
                    Text(stringResource(R.string.commit_module_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        haptics.click()
                        controller.dismissFirstAutoApply()
                    }
                ) {
                    Text(stringResource(R.string.commit_module_dialog_live_only))
                }
            }
        )
    }

    NavigationSuiteScaffold(
        modifier = Modifier.pointerInput(
            controller.env != null,
            controller.predictiveBackFullScreenSwipe,
            tabContentWidthPx,
            density
        ) {
            if (controller.env != null && controller.predictiveBackFullScreenSwipe) {
                awaitEachGesture {
                    // Observe down before descendants, but never consume it. Delay arbitration
                    // until movement so child drags can retain ownership in the Main pass.
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial
                    )
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)

                    var active = false
                    var swipeForward = true
                    var seekJob: Job? = null
                    fun dispatchProgress(progress: Float) {
                        seekJob?.cancel()
                        seekJob = navigationScope.launch(start = CoroutineStart.UNDISPATCHED) {
                            updateGestureProgress(progress)
                        }
                    }
                    fun cancelOwnedGesture() {
                        seekJob?.cancel()
                        seekJob = null
                        if (active) cancelGesture()
                        active = false
                    }
                    try {
                        val touchSlop = viewConfiguration.touchSlop
                        val flingThresholdPx = with(density) { 400.dp.toPx() }
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            if (event.changes.any { it.id != down.id && it.pressed }) {
                                cancelOwnedGesture()
                                break
                            }
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null) {
                                cancelOwnedGesture()
                                break
                            }
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y
                            velocityTracker.addPosition(change.uptimeMillis, change.position)

                            if (!change.pressed) {
                                if (active) {
                                    if (change.changedToUp()) {
                                        change.consume()
                                        val progress = swipeProgressForFinger(
                                            dx,
                                            tabContentWidthPx
                                        )
                                        val velocityX = velocityTracker.calculateVelocity().x
                                        // Positive speed points toward the target tab:
                                        // swiping left goes to the next tab, right to the previous.
                                        val towardTargetVelocity = if (swipeForward) {
                                            -velocityX
                                        } else {
                                            velocityX
                                        }
                                        val shouldCommit = towardTargetVelocity >= flingThresholdPx ||
                                            (progress >= 0.30f &&
                                                towardTargetVelocity > -flingThresholdPx)
                                        val progressVelocity = towardTargetVelocity /
                                            tabContentWidthPx.coerceAtLeast(1)
                                        seekJob?.cancel()
                                        seekJob = null
                                        finishGesture(
                                            commit = shouldCommit,
                                            progressVelocity = progressVelocity
                                        )
                                        active = false
                                    } else {
                                        // Compose synthesizes a consumed Release-like event for
                                        // Android ACTION_CANCEL. It must restore, never commit.
                                        seekJob?.cancel()
                                        seekJob = null
                                        cancelGesture()
                                        active = false
                                    }
                                }
                                break
                            }

                            // Some tap recognizers consume down, so wait for movement. A
                            // slider, chart drag, chip scroller, switch, or vertical scroller
                            // consumes its own move and is never claimed by this parent.
                            if (dx == 0f && dy == 0f) continue
                            if (change.isConsumed) {
                                cancelOwnedGesture()
                                break
                            }

                            val horizontalDominant = abs(dx) > abs(dy) * 1.5f
                            val verticalDominant = abs(dy) > touchSlop &&
                                abs(dy) > abs(dx) * 1.15f
                            if (!active) {
                                if (verticalDominant) break
                                // Swipe left -> next adjacent tab; swipe right -> previous.
                                // No neighbor in that direction means the gesture is not claimed.
                                val step = when {
                                    dx < -touchSlop && horizontalDominant -> 1
                                    dx > touchSlop && horizontalDominant -> -1
                                    else -> 0
                                }
                                if (step != 0) {
                                    if (!beginPager(step)) break
                                    active = true
                                    swipeForward = step > 0
                                    change.consume()
                                    dispatchProgress(
                                        swipeProgressForFinger(dx, tabContentWidthPx)
                                    )
                                }
                            } else {
                                change.consume()
                                dispatchProgress(
                                    swipeProgressForFinger(dx, tabContentWidthPx)
                                )
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        cancelOwnedGesture()
                        throw cancelled
                    }
                }
            }
        },
        navigationSuiteType = navigationSuiteType,
        containerColor = MaterialTheme.colorScheme.surface,
        navigationItems = {
            MainTab.entries.forEach { tab ->
                val selected = currentTab == tab
                NavigationSuiteItem(
                    selected = selected,
                    onClick = {
                        if (!selected) {
                            haptics.click()
                            requestTab(tab)
                        }
                    },
                    icon = { NavExpressiveIcon(tab, selected) },
                    label = {
                        Text(
                            text = stringResource(tab.labelRes),
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    },
                    navigationSuiteType = navigationSuiteType
                )
            }
        }
    ) {
        Scaffold(
            topBar = {
                val adaptiveLayout = LocalDaxAdaptiveLayout.current
                // Host TopAppBar on a Surface with Transparent bar colors so theme switches
                // snap instantaneously on the exact same frame (no internal animateColorAsState lag).
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    TopAppBar(
                        expandedHeight = if (adaptiveLayout.isCompactHeight) 48.dp else TopAppBarDefaults.TopAppBarExpandedHeight,
                        title = {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                            scrolledContainerColor = Color.Transparent,
                            titleContentColor = MaterialTheme.colorScheme.onSurface
                        )
                    )
                }
            },
            snackbarHost = { SnackbarHost(snackbarHost) }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                when {
                    controller.isLoading && controller.env == null -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            ExpressiveLoadingIndicator(size = 64.dp)
                            Text(
                                text = stringResource(R.string.status_probing),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            AnimatedVisibility(
                                visible = showRootPermissionHint,
                                enter = expandVertically(
                                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
                                ) + fadeIn(
                                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()
                                ),
                                exit = shrinkVertically(
                                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
                                ) + fadeOut(
                                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()
                                )
                            ) {
                                DaxSectionCard(
                                    modifier = Modifier
                                        .widthIn(max = 520.dp)
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = stringResource(R.string.root_permission_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = stringResource(R.string.root_permission_hint),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        FilledTonalButton(
                                            onClick = {
                                                haptics.click()
                                                retryRootConnection()
                                            },
                                            shape = CircleShape
                                        ) {
                                            Text(stringResource(R.string.action_retry))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    controller.errorMessage != null && controller.env == null -> {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            DaxSectionCard(modifier = Modifier.widthIn(max = 520.dp)) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = stringResource(R.string.root_access_error_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Text(
                                        text = stringResource(R.string.root_access_error_hint),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        text = controller.errorMessage.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FilledTonalButton(
                                        onClick = {
                                            haptics.click()
                                            retryRootConnection()
                                        },
                                        shape = CircleShape
                                    ) {
                                        Text(stringResource(R.string.action_retry))
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        val isMaterial3Back = controller.predictiveBackStyle ==
                            PredictiveBackStyle.MATERIAL_3
                        val dark = when (controller.themeMode) {
                            ThemeMode.DARK -> true
                            ThemeMode.LIGHT -> false
                            ThemeMode.SYSTEM -> isSystemInDarkTheme()
                        }
                        val scrimBaseAlpha = if (controller.predictiveBackScrim) {
                            if (dark) 0.32f else 0.16f
                        } else {
                            0f
                        }
                        TabLayerHost(
                            currentTab = currentTab,
                            warmTabsState = warmTabsState,
                            outgoingTabState = outgoingTabState,
                            gestureModeState = gestureModeState,
                            gestureSourceTabState = gestureSourceTabState,
                            gestureTargetTabState = gestureTargetTabState,
                            gestureSwipeEdgeState = gestureSwipeEdgeState,
                            gesturePagerForwardState = gesturePagerForwardState,
                            tapAlpha = tapAlpha.asState(),
                            gestureProgress = gestureProgress.asState(),
                            backCommitProgress = backCommitProgress.asState(),
                            backTouchDeltaY = backTouchDeltaYState,
                            isMaterial3Back = isMaterial3Back,
                            scrimBaseAlpha = scrimBaseAlpha,
                            controller = controller,
                            saveableStateHolder = saveableStateHolder,
                            onRequestTab = { requestTab(it) },
                            onContentWidthChanged = { tabContentWidthPx = it }
                        )
                    }
                }
            }
        }
    }
}

/** Retain each visited tab's composition and graphics layer, even when it is offscreen.
 * Gesture state is observed here (and progress only in layer blocks), not by the Scaffold. */
@Composable
private fun TabLayerHost(
    currentTab: MainTab,
    warmTabsState: State<Set<MainTab>>,
    outgoingTabState: State<MainTab?>,
    gestureModeState: State<TabGestureMode>,
    gestureSourceTabState: State<MainTab>,
    gestureTargetTabState: State<MainTab>,
    gestureSwipeEdgeState: State<Int>,
    gesturePagerForwardState: State<Boolean>,
    tapAlpha: State<Float>,
    gestureProgress: State<Float>,
    backCommitProgress: State<Float>,
    backTouchDeltaY: State<Float>,
    isMaterial3Back: Boolean,
    scrimBaseAlpha: Float,
    controller: DaxTuneController,
    saveableStateHolder: SaveableStateHolder,
    onRequestTab: (MainTab) -> Unit,
    onContentWidthChanged: (Int) -> Unit
) {
    val density = LocalDensity.current
    val warmTabs by warmTabsState
    val outgoingTab by outgoingTabState
    val gestureMode by gestureModeState
    val gestureSourceTab by gestureSourceTabState
    val gestureTargetTab by gestureTargetTabState
    val gestureSwipeEdge by gestureSwipeEdgeState
    val gesturePagerForward by gesturePagerForwardState
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { onContentWidthChanged(it.width) },
        contentAlignment = Alignment.TopCenter
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        MainTab.entries.filter { it in warmTabs }.forEach { tab ->
            key(tab) {
                val role = when {
                    gestureMode == TabGestureMode.SYSTEM_BACK &&
                        tab == gestureTargetTab -> TabLayerRole.BACK_TARGET
                    gestureMode == TabGestureMode.SYSTEM_BACK &&
                        tab == gestureSourceTab -> TabLayerRole.BACK_SOURCE
                    gestureMode == TabGestureMode.PAGER &&
                        tab == gestureTargetTab -> TabLayerRole.PAGER_TARGET
                    gestureMode == TabGestureMode.PAGER &&
                        tab == gestureSourceTab -> TabLayerRole.PAGER_SOURCE
                    outgoingTab == tab && tab != currentTab -> TabLayerRole.TAP_OUTGOING
                    tab == currentTab && outgoingTab != null -> TabLayerRole.TAP_INCOMING
                    tab == currentTab -> TabLayerRole.IDLE
                    else -> TabLayerRole.HIDDEN
                }
                val isVisible = role != TabLayerRole.HIDDEN
                val layerZ = when (role) {
                    TabLayerRole.HIDDEN -> -1f
                    TabLayerRole.TAP_OUTGOING,
                    TabLayerRole.BACK_TARGET,
                    TabLayerRole.PAGER_TARGET -> 0f
                    else -> 1f
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(layerZ)
                        .graphicsLayer {
                            when (role) {
                                TabLayerRole.HIDDEN -> {
                                    alpha = 0f
                                    translationX = widthPx * 2f
                                }
                                TabLayerRole.IDLE -> Unit
                                TabLayerRole.TAP_OUTGOING -> {
                                    alpha = 1f - tapAlpha.value
                                    scaleX = 1f
                                    scaleY = 1f
                                }
                                TabLayerRole.TAP_INCOMING -> {
                                    alpha = tapAlpha.value
                                    scaleX = 1f
                                    scaleY = 1f
                                }
                                TabLayerRole.BACK_TARGET -> {
                                    val progress = gestureProgress.value.coerceIn(0f, 1f)
                                    if (isMaterial3Back) {
                                        val eased = 1f - (1f - progress) * (1f - progress)
                                        val commit = backCommitProgress.value.coerceIn(0f, 1f)
                                        val reveal = (eased + (1f - eased) * commit)
                                            .coerceIn(0f, 1f)
                                        val scale = 0.95f + 0.05f * reveal
                                        scaleX = scale
                                        scaleY = scale
                                    } else {
                                        translationX = -0.25f * widthPx * (1f - progress)
                                    }
                                }
                                TabLayerRole.BACK_SOURCE -> {
                                    val progress = gestureProgress.value.coerceIn(0f, 1f)
                                    if (isMaterial3Back) {
                                        val eased = 1f - (1f - progress) * (1f - progress)
                                        val commit = backCommitProgress.value.coerceIn(0f, 1f)
                                        val swipeDir = if (gestureSwipeEdge == BackEventCompat.EDGE_LEFT) {
                                            1f
                                        } else {
                                            -1f
                                        }
                                        val maxShiftY = minOf(
                                            with(density) { 28.dp.toPx() },
                                            (heightPx * 0.05f - with(density) { 8.dp.toPx() })
                                                .coerceAtLeast(0f)
                                        )
                                        val normalizedY = (backTouchDeltaY.value /
                                            with(density) { 180.dp.toPx() }).coerceIn(-1f, 1f)
                                        val dragTranslationY = normalizedY * maxShiftY * eased
                                        val dragTranslationX = swipeDir *
                                            with(density) { 16.dp.toPx() } * eased
                                        val finalScale = (1f - 0.10f * eased) - 0.08f * commit
                                        scaleX = finalScale
                                        scaleY = finalScale
                                        translationX = dragTranslationX
                                        translationY = dragTranslationY
                                        alpha = (1f - commit * 1.15f).coerceIn(0f, 1f)
                                        shape = RoundedCornerShape(
                                            (28.dp * maxOf(eased, commit)).toPx()
                                        )
                                        clip = eased > 0f || commit > 0f
                                 } else {
                                     translationX = progress * widthPx
                                     shape = RectangleShape
                                     clip = false
                                 }
                                }
                                TabLayerRole.PAGER_TARGET -> {
                                    val progress = gestureProgress.value.coerceIn(0f, 1f)
                                    translationX = if (gesturePagerForward) {
                                        (1f - progress) * widthPx
                                    } else {
                                        -(1f - progress) * widthPx
                                    }
                                }
                                TabLayerRole.PAGER_SOURCE -> {
                                    val progress = gestureProgress.value.coerceIn(0f, 1f)
                                    translationX = if (gesturePagerForward) {
                                        -progress * widthPx
                                    } else {
                                        progress * widthPx
                                    }
                                }
                            }
                        }
                        .then(
                            if (isVisible) Modifier else Modifier
                                .focusProperties { canFocus = false }
                                .clearAndSetSemantics { }
                        )
                        // The opaque page belongs to its retained layer, so it follows
                        // the same transform and rounded clipping as the tab content.
                        .background(
                            if (role == TabLayerRole.BACK_SOURCE) {
                                MaterialTheme.colorScheme.background
                            } else {
                                MaterialTheme.colorScheme.surface
                            }
                        ),
                    contentAlignment = Alignment.TopCenter
                ) {
                    MainTabContent(
                        tab = tab,
                        controller = controller,
                        onRequestTab = onRequestTab,
                        saveableStateHolder = saveableStateHolder,
                        isVisible = isVisible
                    )
                }
            }
        }
        // Scrim between the system-back target and source layers.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(0.5f)
                .graphicsLayer {
                    alpha = if (gestureMode == TabGestureMode.SYSTEM_BACK) {
                        val progress = gestureProgress.value.coerceIn(0f, 1f)
                        if (isMaterial3Back) {
                            val eased = 1f - (1f - progress) * (1f - progress)
                            val commit = backCommitProgress.value.coerceIn(0f, 1f)
                            val reveal = (eased + (1f - eased) * commit).coerceIn(0f, 1f)
                            scrimBaseAlpha * (1f - reveal)
                        } else {
                            scrimBaseAlpha * (1f - progress)
                        }
                    } else {
                        0f
                    }
                }
                .background(Color.Black)
        )
        // ColorOS outward shadow just left of the moving source page.
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .width(24.dp)
                .fillMaxHeight()
                .zIndex(0.6f)
                .graphicsLayer {
                    val colorOsBack = gestureMode == TabGestureMode.SYSTEM_BACK && !isMaterial3Back
                    val progress = if (colorOsBack) {
                        gestureProgress.value.coerceIn(0f, 1f)
                    } else {
                        1f
                    }
                    translationX = progress * widthPx - 24.dp.toPx()
                    alpha = if (colorOsBack) 0.18f * (1f - progress) else 0f
                }
                .background(
                    Brush.horizontalGradient(listOf(Color.Transparent, Color.Black))
                )
        )
    }
}

/** One tab page with its width cap and SaveableStateHolder key. The page surface stays
 * full-width (only the inner content is capped), so the two predictive-back layers align. */
@Composable
private fun MainTabContent(
    tab: MainTab,
    controller: DaxTuneController,
    onRequestTab: (MainTab) -> Unit,
    saveableStateHolder: SaveableStateHolder,
    isVisible: Boolean = true
) {
    val maxContentWidth = if (LocalDaxAdaptiveLayout.current.isExpandedWidth) {
        DaxDimens.wideContentMaxWidth
    } else {
        DaxDimens.contentMaxWidth
    }
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = maxContentWidth)
                .fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            saveableStateHolder.SaveableStateProvider(tab.name) {
                when (tab) {
                    MainTab.OVERVIEW -> DashboardScreen(
                        controller = controller,
                        isVisible = isVisible,
                        onOpenSettings = {
                            onRequestTab(MainTab.SETTINGS)
                        }
                    )
                    MainTab.TUNING -> TunerScreen(controller)
                    MainTab.PRESETS -> PresetsScreen(controller)
                    MainTab.SETTINGS -> SettingsScreen(controller)
                }
            }
        }
    }
}

/** Selection changes the glyph in the draw phase and opacity on the layer. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NavExpressiveIcon(tab: MainTab, selected: Boolean) {
    val color = LocalContentColor.current
    val selectProgress = animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "navIconSelect"
    )
    Canvas(
        modifier = Modifier
            .size(24.dp)
            .graphicsLayer { alpha = 0.78f + 0.22f * selectProgress.value.coerceIn(0f, 1f) }
    ) {
        val p = selectProgress.value
        val w = size.width
        val h = size.height
        when (tab) {
            MainTab.OVERVIEW -> {
                val gap = w * (0.14f - 0.04f * p)
                val cell = w * 0.43f
                val inset = (w - cell * 2f - gap) * 0.5f
                val cr = CornerRadius(cell * (0.34f + 0.12f * p))
                repeat(4) { i ->
                    val x = inset + (i % 2) * (cell + gap)
                    val y = inset + (i / 2) * (cell + gap)
                    drawRoundRect(color, Offset(x, y), Size(cell, cell), cr)
                }
            }
            MainTab.TUNING -> {
                repeat(3) { i ->
                    val x = w * (0.20f + i * 0.30f)
                    val y = h * when (i) {
                        0 -> lerp(0.46f, 0.30f, p)
                        1 -> lerp(0.56f, 0.72f, p)
                        else -> lerp(0.44f, 0.42f, p)
                    }
                    drawLine(
                        color,
                        Offset(x, h * 0.12f),
                        Offset(x, h * 0.88f),
                        strokeWidth = w * 0.10f,
                        cap = StrokeCap.Round
                    )
                    drawCircle(color, radius = w * 0.14f, center = Offset(x, y))
                }
            }
            MainTab.PRESETS -> {
                val cr = CornerRadius(h * 0.12f)
                val outer = Size(w * lerp(0.76f, 0.80f, p), h * 0.16f)
                val middle = Size(w * lerp(0.60f, 0.52f, p), h * 0.16f)
                drawRoundRect(color, Offset(w * 0.12f, h * 0.16f), outer, cr)
                drawRoundRect(color, Offset(w * 0.12f, h * 0.42f), middle, cr)
                drawRoundRect(color, Offset(w * 0.12f, h * 0.68f), outer, cr)
            }
            MainTab.SETTINGS -> rotate(45f * p) {
                val outerR = w * 0.40f
                repeat(6) { i ->
                    val angle = (i * PI / 3.0).toFloat()
                    drawCircle(
                        color,
                        radius = w * 0.11f,
                        center = center + Offset(outerR * cos(angle), outerR * sin(angle))
                    )
                }
                drawCircle(
                    color,
                    radius = w * 0.31f,
                    style = Stroke(width = w * 0.14f, cap = StrokeCap.Round)
                )
                if (p > 0.01f) {
                    drawCircle(color, radius = w * 0.10f * p.coerceIn(0f, 1.2f))
                }
            }
        }
    }
}
