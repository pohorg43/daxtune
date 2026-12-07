package com.daxtune

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.components.ExpressiveLoadingIndicator
import com.daxtune.ui.components.LocalHapticEnabled
import com.daxtune.ui.components.rememberDaxHaptics
import com.daxtune.ui.screens.DashboardScreen
import com.daxtune.ui.screens.PresetsScreen
import com.daxtune.ui.screens.SettingsScreen
import com.daxtune.ui.screens.TunerScreen
import com.daxtune.ui.theme.DaxTuneTheme
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class MainTab(val labelRes: Int) {
    OVERVIEW(R.string.nav_dashboard),
    TUNING(R.string.nav_tuning),
    PRESETS(R.string.nav_presets),
    SETTINGS(R.string.nav_settings)
}

class MainActivity : ComponentActivity() {
    private var activeController: DaxTuneController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.enableEdgeToEdge(window)
        setContent {
            val context = LocalContext.current
            val controller = remember(context) { DaxTuneController(context) }
            activeController = controller
            DisposableEffect(controller) {
                onDispose {
                    if (activeController === controller) activeController = null
                    controller.release()
                }
            }

            DaxTuneTheme(
                themeMode = controller.themeMode,
                useDynamicColor = controller.useDynamicColor
            ) {
                CompositionLocalProvider(LocalHapticEnabled provides controller.hapticFeedbackEnabled) {
                    DaxTuneRoot(controller)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val ctrl = activeController ?: return
        if (ctrl.env != null) {
            ctrl.detectActiveAudioRoute(autoSelect = ctrl.autoFollowRoute)
        }
    }

    override fun onStop() {
        super.onStop()
        activeController?.flushPendingAutoPersist()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DaxTuneRoot(controller: DaxTuneController) {
    val snackbarHost = remember { SnackbarHostState() }
    val haptics = rememberDaxHaptics()
    var currentTab by remember { mutableStateOf(MainTab.OVERVIEW) }
    val backProgress = remember { Animatable(0f) }
    val spatialSpring = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

    // Native Predictive Back gesture: smoothly scales current tab back to Overview
    PredictiveBackHandler(enabled = currentTab != MainTab.OVERVIEW) { progressFlow ->
        try {
            progressFlow.collect { backEvent ->
                backProgress.snapTo(backEvent.progress.coerceIn(0f, 1f))
            }
            haptics.click()
            currentTab = MainTab.OVERVIEW
            backProgress.snapTo(0f)
        } catch (_: CancellationException) {
            backProgress.animateTo(0f, animationSpec = spatialSpring)
        }
    }

    LaunchedEffect(controller) { controller.refreshAll() }

    LaunchedEffect(controller.statusBanner) {
        val msg = controller.statusBanner ?: return@LaunchedEffect
        snackbarHost.showSnackbar(msg)
        controller.clearBanner()
    }

    if (controller.showFirstAutoApplyDialog) {
        val installedMsg = stringResource(R.string.auto_apply_installed_banner)
        AlertDialog(
            onDismissRequest = { controller.dismissFirstAutoApply() },
            shape = RoundedCornerShape(28.dp),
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
                    shape = RoundedCornerShape(50)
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

    Scaffold(
        topBar = {
            // Host TopAppBar on a Surface with Transparent bar colors so theme switches
            // snap instantaneously on the exact same frame (no internal animateColorAsState lag).
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                TopAppBar(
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
        snackbarHost = { SnackbarHost(snackbarHost) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                MainTab.entries.forEach { tab ->
                    val selected = currentTab == tab
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            if (!selected) {
                                haptics.click()
                                currentTab = tab
                            }
                        },
                        icon = { NavExpressiveIcon(tab, selected) },
                        label = {
                            Text(
                                text = stringResource(tab.labelRes),
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        val p = backProgress.value
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .graphicsLayer {
                    val s = 1f - p * 0.065f
                    scaleX = s
                    scaleY = s
                    alpha = 1f - p * 0.14f
                }
                .then(if (p > 0.01f) Modifier.clip(RoundedCornerShape((p * 28f).dp)) else Modifier)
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
                    }
                }
                controller.errorMessage != null && controller.env == null -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = stringResource(R.string.status_root_error),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = controller.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Button(
                            onClick = { controller.refreshAll() },
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(stringResource(R.string.action_refresh))
                        }
                    }
                }
                else -> {
                    when (currentTab) {
                        MainTab.OVERVIEW -> DashboardScreen(
                            controller = controller,
                            onOpenSettings = { currentTab = MainTab.SETTINGS }
                        )
                        MainTab.TUNING -> TunerScreen(controller)
                        MainTab.PRESETS -> PresetsScreen(controller)
                        MainTab.SETTINGS -> SettingsScreen(controller)
                    }
                }
            }
        }
    }
}

/**
 * Material 3 Expressive custom Compose Canvas navigation icons (zero external icon-pack bloat).
 */
@Composable
private fun NavExpressiveIcon(tab: MainTab, selected: Boolean) {
    val color = LocalContentColor.current
    Canvas(modifier = Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.095f, cap = StrokeCap.Round)
        when (tab) {
            MainTab.OVERVIEW -> {
                // Super-rounded filled squircle 2x2 dashboard grid (M3 Expressive)
                val gap = w * 0.14f
                val cell = (w - gap) / 2f
                val cr = CornerRadius(cell * 0.36f, cell * 0.36f)
                val style = if (selected) Fill else Fill
                val alpha = if (selected) 1f else 0.78f
                val c = color.copy(alpha = alpha)
                drawRoundRect(c, Offset(0f, 0f), Size(cell, cell), cr, style = style)
                drawRoundRect(c, Offset(cell + gap, 0f), Size(cell, cell), cr, style = style)
                drawRoundRect(c, Offset(0f, cell + gap), Size(cell, cell), cr, style = style)
                drawRoundRect(c, Offset(cell + gap, cell + gap), Size(cell, cell), cr, style = style)
            }
            MainTab.TUNING -> {
                // Expressive 3-band EQ faders
                val xs = listOf(w * 0.2f, w * 0.5f, w * 0.8f)
                val ys = listOf(h * 0.34f, h * 0.68f, h * 0.44f)
                xs.forEachIndexed { idx, x ->
                    drawLine(color, Offset(x, h * 0.12f), Offset(x, h * 0.88f), strokeWidth = w * 0.10f, cap = StrokeCap.Round)
                    drawCircle(color, radius = w * 0.14f, center = Offset(x, ys[idx]))
                }
            }
            MainTab.PRESETS -> {
                // Stacked expressive pill bars (presets list)
                val cr = CornerRadius(h * 0.12f, h * 0.12f)
                val barH = h * 0.16f
                drawRoundRect(color, Offset(w * 0.12f, h * 0.16f), Size(w * 0.76f, barH), cr)
                drawRoundRect(color, Offset(w * 0.12f, h * 0.42f), Size(w * 0.60f, barH), cr)
                drawRoundRect(color, Offset(w * 0.12f, h * 0.68f), Size(w * 0.76f, barH), cr)
            }
            MainTab.SETTINGS -> {
                // Expressive gear / scalloped settings wheel
                val cx = w / 2f
                val cy = h / 2f
                val outerR = w * 0.40f
                val innerR = w * 0.22f
                val teeth = 6
                for (i in 0 until teeth) {
                    val ang = (i * 2.0 * PI / teeth).toFloat()
                    val tx = cx + outerR * cos(ang)
                    val ty = cy + outerR * sin(ang)
                    drawCircle(color, radius = w * 0.11f, center = Offset(tx, ty))
                }
                drawCircle(color, radius = w * 0.31f, center = Offset(cx, cy), style = Stroke(width = w * 0.14f))
                if (selected) {
                    drawCircle(color, radius = innerR * 0.45f, center = Offset(cx, cy))
                }
            }
        }
    }
}
