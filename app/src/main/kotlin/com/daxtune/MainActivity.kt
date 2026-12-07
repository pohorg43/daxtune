package com.daxtune

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.screens.DashboardScreen
import com.daxtune.ui.screens.InspectorScreen
import com.daxtune.ui.screens.PresetsScreen
import com.daxtune.ui.screens.TunerScreen
import com.daxtune.ui.theme.DaxTuneTheme

private enum class MainTab(val labelRes: Int) {
    DASHBOARD(R.string.nav_dashboard),
    TUNER(R.string.nav_tuner),
    PRESETS(R.string.nav_presets),
    INSPECTOR(R.string.nav_inspector)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DaxTuneTheme {
                DaxTuneRoot()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DaxTuneRoot() {
    val context = LocalContext.current
    val controller = remember(context) { DaxTuneController(context) }
    val snackbarHost = remember { SnackbarHostState() }
    var currentTab by remember { mutableStateOf(MainTab.DASHBOARD) }

    LaunchedEffect(controller) { controller.refreshAll() }
    DisposableEffect(controller) { onDispose { controller.release() } }

    LaunchedEffect(controller.statusBanner) {
        val msg = controller.statusBanner ?: return@LaunchedEffect
        snackbarHost.showSnackbar(msg)
        controller.clearBanner()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
        bottomBar = {
            NavigationBar {
                MainTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = { currentTab = tab },
                        icon = { NavVectorIcon(tab) },
                        label = { Text(stringResource(tab.labelRes)) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                controller.isLoading && controller.env == null -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator()
                        Text(stringResource(R.string.status_probing))
                    }
                }
                controller.errorMessage != null && controller.env == null -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = stringResource(R.string.status_root_error),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = controller.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Button(onClick = { controller.refreshAll() }) {
                            Text(stringResource(R.string.action_refresh))
                        }
                    }
                }
                else -> {
                    when (currentTab) {
                        MainTab.DASHBOARD -> DashboardScreen(controller)
                        MainTab.TUNER -> TunerScreen(controller)
                        MainTab.PRESETS -> PresetsScreen(controller)
                        MainTab.INSPECTOR -> InspectorScreen(controller)
                    }
                }
            }
        }
    }
}

/**
 * Lightweight geometric Compose Canvas navigation icons (zero icon-pack APK bloat).
 */
@Composable
private fun NavVectorIcon(tab: MainTab) {
    val color = LocalContentColor.current
    Canvas(modifier = Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round)
        when (tab) {
            MainTab.DASHBOARD -> {
                val gap = w * 0.14f
                val cell = (w - gap) / 2f
                val cr = CornerRadius(w * 0.08f, w * 0.08f)
                drawRoundRect(color, Offset(0f, 0f), Size(cell, cell), cr, style = stroke)
                drawRoundRect(color, Offset(cell + gap, 0f), Size(cell, cell), cr, style = stroke)
                drawRoundRect(color, Offset(0f, cell + gap), Size(cell, cell), cr, style = stroke)
                drawRoundRect(color, Offset(cell + gap, cell + gap), Size(cell, cell), cr, style = stroke)
            }
            MainTab.TUNER -> {
                val xs = listOf(w * 0.2f, w * 0.5f, w * 0.8f)
                val ys = listOf(h * 0.35f, h * 0.7f, h * 0.45f)
                xs.forEachIndexed { idx, x ->
                    drawLine(color, Offset(x, h * 0.12f), Offset(x, h * 0.88f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                    drawCircle(color, radius = w * 0.12f, center = Offset(x, ys[idx]))
                }
            }
            MainTab.PRESETS -> {
                listOf(0.25f, 0.5f, 0.75f).forEach { y ->
                    drawLine(color, Offset(w * 0.15f, h * y), Offset(w * 0.85f, h * y), strokeWidth = w * 0.1f, cap = StrokeCap.Round)
                }
            }
            MainTab.INSPECTOR -> {
                drawCircle(color, radius = w * 0.32f, center = Offset(w * 0.44f, h * 0.44f), style = stroke)
                drawLine(color, Offset(w * 0.68f, h * 0.68f), Offset(w * 0.9f, h * 0.9f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
            }
        }
    }
}
