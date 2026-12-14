package com.daxtune.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.model.DaxProfile
import com.daxtune.core.model.DaxTuning
import com.daxtune.ui.theme.DaxDimens
import com.daxtune.ui.theme.DaxShapeTokens
import com.daxtune.ui.theme.DaxTextStyles
import java.util.concurrent.ConcurrentHashMap

private class OptionalBitmap(val bitmap: ImageBitmap?)

private val nativeDolbyTileBitmaps = ConcurrentHashMap<String, OptionalBitmap>()

/**
 * Dynamically loads native OEM Dolby profile tile artwork from `com.android.settings`
 * on ColorOS / OxygenOS / RealmeUI (zero bundled proprietary assets), gracefully returning
 * `null` on other OEMs so the universal Material 3 Expressive fallback artwork renders.
 */
private fun loadNativeDolbyTileBitmap(context: Context, profileName: String): ImageBitmap? {
    val key = profileName.lowercase()
    val resName = when {
        key.contains("dynamic") || key.contains("smart") || key.contains("intel") -> "dolby_mode_intelligence"
        key.contains("movie") || key.contains("cinema") || key.contains("video") -> "dolby_mode_movie"
        key.contains("music") -> "dolby_mode_music"
        key.contains("game") -> "dolby_mode_game"
        key.contains("room") -> "dolby_mode_room"
        key.contains("commute") -> "dolby_mode_commute"
        key.contains("plane") -> "dolby_mode_plane"
        key.contains("street") -> "dolby_mode_street"
        else -> return null
    }
    return nativeDolbyTileBitmaps.computeIfAbsent(resName) { name ->
        OptionalBitmap(decodeNativeDolbyTileBitmap(context, name))
    }.bitmap
}

private fun decodeNativeDolbyTileBitmap(context: Context, resName: String): ImageBitmap? {
    return runCatching {
        val pm = context.packageManager
        val res = pm.getResourcesForApplication("com.android.settings")
        val id = res.getIdentifier(resName, "drawable", "com.android.settings")
        if (id == 0) return null
        val drawable = res.getDrawable(id, null) ?: return null
        val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: 420
        val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: 240
        // Cap decode resolution for minimal RAM usage
        val scale = minOf(1f, 480f / maxOf(w, h).toFloat())
        val bw = (w * scale).toInt().coerceAtLeast(64)
        val bh = (h * scale).toInt().coerceAtLeast(64)
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bmp)
        drawable.setBounds(0, 0, bw, bh)
        drawable.draw(canvas)
        bmp.asImageBitmap()
    }.getOrNull()
}

@Composable
fun localizedProfileName(rawName: String): String {
    val key = rawName.lowercase()
    return when {
        key.contains("dynamic") || key.contains("smart") -> stringResource(R.string.profile_dynamic)
        key.contains("movie") -> stringResource(R.string.profile_movie)
        key.contains("music") -> stringResource(R.string.profile_music)
        key == "game2" || key.contains("game 2") -> "${stringResource(R.string.profile_game)} 2"
        key.contains("game") -> stringResource(R.string.profile_game)
        key.contains("voice") -> stringResource(R.string.profile_voice)
        key.startsWith("mobility_") -> rawName.removePrefix("Mobility_").replace('_', ' ')
            .replaceFirstChar { it.uppercase() }
        key == "bcap" -> "Capture"
        else -> rawName.replace('_', ' ')
    }
}

private fun formatTuningDisplayName(tuning: DaxTuning): String =
    formatRawTuningName(tuning.name)

private fun formatRawTuningName(rawName: String): String {
    val clean = rawName
        .replace("_", " ")
        .split(" ")
        .filter { it.isNotBlank() }
        .joinToString(" ") { word ->
            word.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
    return clean.ifBlank { rawName }
}

fun filterVisibleDolbyProfiles(
    profiles: List<DaxProfile>,
    selectedProfileId: Int,
    showUnusedProfiles: Boolean
): List<DaxProfile> {
    return if (showUnusedProfiles) {
        profiles
    } else {
        val core = profiles.filter { it.group == "default" && it.id in 0..3 }
        val activeExtra = profiles.firstOrNull { it.id == selectedProfileId && core.none { c -> c.id == it.id } }
        val combined = if (activeExtra != null) core + activeExtra else core
        combined.ifEmpty { profiles.take(4) }
    }
}

@Composable
fun DolbyProfileTilesGrid(
    profiles: List<DaxProfile>,
    selectedProfileId: Int,
    showUnusedProfiles: Boolean = false,
    onSelectProfile: (DaxProfile) -> Unit,
    dolbyEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val haptics = rememberDaxHaptics()
    val visibleProfiles = remember(profiles, selectedProfileId, showUnusedProfiles) {
        filterVisibleDolbyProfiles(profiles, selectedProfileId, showUnusedProfiles)
    }
    DaxAdaptiveTileGrid(
        items = visibleProfiles,
        key = { profile -> profile.id },
        modifier = modifier,
        minColumns = 2,
        maxColumns = 4
    ) { profile ->
        DolbyProfileTileCard(
            profile = profile,
            selected = profile.id == selectedProfileId,
            dolbyEnabled = dolbyEnabled,
            onClick = {
                haptics.click()
                onSelectProfile(profile)
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Compact ColorOS-inspired + Material 3 Expressive Route, Tuning & 2x2 Native Dolby Profile Tile selector.
 * Profile tiles start collapsed in Tuning so they don't duplicate the Overview switcher, while still
 * showing the active profile name and expanding on demand.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DolbyRouteAndProfileSelector(
    selectedEndpoint: String,
    detectedRouteLabel: String,
    selectedProfileId: Int,
    selectedTuningName: String,
    systemActiveTuningName: String = "",
    profiles: List<DaxProfile>,
    matchingTunings: List<DaxTuning>,
    showUnusedProfiles: Boolean = false,
    defaultProfilesExpanded: Boolean = false,
    onSelectEndpoint: (String) -> Unit,
    onSelectProfile: (DaxProfile) -> Unit,
    onSelectTuning: (String) -> Unit,
    onRefreshLiveState: () -> Unit = {}
) {
    val haptics = rememberDaxHaptics()
    var showProfileTiles by rememberSaveable { mutableStateOf(defaultProfilesExpanded) }
    var showTuningSheet by rememberSaveable { mutableStateOf(false) }

    val visibleProfiles = remember(profiles, selectedProfileId, showUnusedProfiles) {
        filterVisibleDolbyProfiles(profiles, selectedProfileId, showUnusedProfiles)
    }
    val activeProfile = visibleProfiles.firstOrNull { it.id == selectedProfileId } ?: visibleProfiles.firstOrNull()
    val selectedTuning = matchingTunings.firstOrNull { it.name == selectedTuningName } ?: matchingTunings.firstOrNull()
    val selectedMatchesSystem = systemActiveTuningName.isNotBlank() &&
        (selectedTuning?.name ?: selectedTuningName) == systemActiveTuningName

    Column(verticalArrangement = Arrangement.spacedBy(DaxDimens.gridGap)) {
        // Compact 2-Row Route & Tuning Card (matching clean settings-style layout)
        DaxSectionCard(
            contentPadding = PaddingValues(horizontal = DaxDimens.cardPadding, vertical = 12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Row 1: Output Device (M3 Expressive Connected Toggle Button Group)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.tuner_output_device),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (detectedRouteLabel.equals("Speaker", ignoreCase = true)) {
                                stringResource(R.string.endpoint_speaker)
                            } else detectedRouteLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ExpressiveConnectedToggleGroup(
                        options = listOf(
                            stringResource(R.string.endpoint_speaker),
                            stringResource(R.string.endpoint_headphone)
                        ),
                        selectedIndex = if (selectedEndpoint == "headphone") 1 else 0,
                        onSelected = { idx ->
                            onSelectEndpoint(if (idx == 1) "headphone" else "speaker")
                        },
                        height = 38.dp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                // Row 2: Tuning selector row (opens sleek ModalBottomSheet with Predictive Back)
                if (matchingTunings.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = matchingTunings.size > 1) {
                                haptics.click()
                                onRefreshLiveState()
                                showTuningSheet = true
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.tuner_selected_tuning),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (selectedMatchesSystem) {
                                    Surface(
                                        shape = DaxShapeTokens.pill,
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = stringResource(R.string.tuning_badge_active),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = selectedTuning?.let(::formatTuningDisplayName) ?: selectedTuningName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (matchingTunings.size > 1) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "${matchingTunings.size} ▾",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Section Header + Collapsible 2x2 Native Dolby Profile Tiles (collapsed by default in Tuning)
        Surface(
            onClick = {
                haptics.click()
                showProfileTiles = !showProfileTiles
            },
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(R.string.tuner_profile_tiles_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!showProfileTiles && activeProfile != null) {
                        Text(
                            text = localizedProfileName(activeProfile.name),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                val rotation = animateFloatAsState(
                    targetValue = if (showProfileTiles) 180f else 0f,
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                    label = "profileChevron"
                )
                Icon(
                    imageVector = DaxIcons.ChevronDown,
                    contentDescription = stringResource(if (showProfileTiles) R.string.action_collapse else R.string.action_expand),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = rotation.value }
                )
            }
        }

        AnimatedVisibility(
            visible = showProfileTiles,
            enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
            exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut()
        ) {
            DolbyProfileTilesGrid(
                profiles = profiles,
                selectedProfileId = selectedProfileId,
                showUnusedProfiles = showUnusedProfiles,
                onSelectProfile = onSelectProfile
            )
        }
    }

    // Modal Bottom Sheet with bottom-following predictive back & accented "Active" badge
    if (showTuningSheet) {
        val sheetState = rememberBottomSheetState(
            SheetValue.Hidden,
            setOf(SheetValue.Hidden, SheetValue.Expanded)
        )
        val sheetDismiss = rememberDaxSheetDismiss(sheetState)
        DaxPredictiveModalSheet(
            onDismissRequest = { showTuningSheet = false },
            sheetState = sheetState,
            shape = DaxShapeTokens.sheet
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.tuner_pick_tuning_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                matchingTunings.forEach { tuning ->
                    val isSelected = tuning.name == selectedTuningName
                    val isSystemActive = systemActiveTuningName.isNotBlank() && tuning.name == systemActiveTuningName
                    Surface(
                        onClick = {
                            haptics.click()
                            sheetDismiss.dismiss {
                                onSelectTuning(tuning.name)
                                showTuningSheet = false
                            }
                        },
                        shape = MaterialTheme.shapes.largeIncreased,
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                        else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    text = formatTuningDisplayName(tuning),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurface
                                )
                                val ports = tuning.deviceRefs.map { it.endpointPort }.distinct().joinToString(", ")
                                Text(
                                    text = if (ports.isNotBlank()) "${tuning.name}  •  $ports" else tuning.name,
                                    style = DaxTextStyles.monoLabelSmall,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isSystemActive) {
                                Surface(
                                    shape = DaxShapeTokens.pill,
                                    color = MaterialTheme.colorScheme.primary
                                ) {
                                    Text(
                                        text = stringResource(R.string.tuning_badge_active),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DolbyProfileTileCard(
    profile: DaxProfile,
    selected: Boolean,
    onClick: () -> Unit,
    dolbyEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val nativeBitmap = remember(profile.name) { loadNativeDolbyTileBitmap(context, profile.name) }
    val displayTitle = localizedProfileName(profile.name)
    val interactionSource = remember { MutableInteractionSource() }
    val pressScaleState = rememberTapScaleState(interactionSource, pressedScale = 0.96f)
    val motion = MaterialTheme.motionScheme
    val borderWidth = animateDpAsState(
        targetValue = if (selected) 2.5.dp else 1.dp,
        animationSpec = motion.fastSpatialSpec(),
        label = "profileTileBorderWidth"
    )
    val borderColor = animateColorAsState(
        targetValue = when {
            !selected -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            dolbyEnabled -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = motion.fastEffectsSpec(),
        label = "profileTileBorderColor"
    )
    val selectionBadgeColor = if (dolbyEnabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }

    val key = profile.name.lowercase()
    val fallbackGradient = when {
        key.contains("dynamic") || key.contains("smart") -> listOf(Color(0xFF6B85EA), Color(0xFF9EB4FF))
        key.contains("movie") -> listOf(Color(0xFFE9707B), Color(0xFFF6A5AE))
        key.contains("game") -> listOf(Color(0xFFE6A84C), Color(0xFFF5D08A))
        key.contains("music") -> listOf(Color(0xFFE58AA4), Color(0xFFF5C0CE))
        else -> listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
    }

    Card(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .height(DaxDimens.profileTileHeight)
            .graphicsLayer {
                val s = pressScaleState.value
                scaleX = s
                scaleY = s
            }
            .daxTileBorder(DaxShapeTokens.tile, borderWidth, borderColor),
        shape = DaxShapeTokens.tile
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (nativeBitmap != null) {
                Image(
                    bitmap = nativeBitmap,
                    contentDescription = displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Universal Material 3 Expressive tonal gradient + vector glyph fallback (non-OPLUS OEMs)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.linearGradient(fallbackGradient))
                ) {
                    FallbackProfileGlyph(
                        profileKey = key,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                            .size(34.dp)
                    )
                }
            }

            // Bottom contrast scrim so tile label stays crisp on any artwork
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.58f))
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                AnimatedVisibility(
                    visible = selected,
                    enter = scaleIn(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
                    exit = scaleOut(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec())
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = selectionBadgeColor
                    ) {
                        Box(modifier = Modifier.size(10.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun FallbackProfileGlyph(profileKey: String, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val c = Color.White.copy(alpha = 0.85f)
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.10f, cap = StrokeCap.Round)
        when {
            profileKey.contains("movie") -> {
                drawRoundRect(c, Offset(w * 0.1f, h * 0.2f), Size(w * 0.8f, h * 0.62f), CornerRadius(w * 0.16f), style = stroke)
                drawLine(c, Offset(w * 0.1f, h * 0.4f), Offset(w * 0.9f, h * 0.4f), strokeWidth = w * 0.09f)
            }
            profileKey.contains("music") -> {
                drawCircle(c, radius = w * 0.15f, center = Offset(w * 0.3f, h * 0.72f))
                drawCircle(c, radius = w * 0.15f, center = Offset(w * 0.72f, h * 0.64f))
                drawLine(c, Offset(w * 0.42f, h * 0.72f), Offset(w * 0.42f, h * 0.22f), strokeWidth = w * 0.10f, cap = StrokeCap.Round)
                drawLine(c, Offset(w * 0.84f, h * 0.64f), Offset(w * 0.84f, h * 0.16f), strokeWidth = w * 0.10f, cap = StrokeCap.Round)
                drawLine(c, Offset(w * 0.42f, h * 0.22f), Offset(w * 0.84f, h * 0.16f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
            }
            profileKey.contains("game") -> {
                drawRoundRect(c, Offset(w * 0.08f, h * 0.28f), Size(w * 0.84f, h * 0.46f), CornerRadius(w * 0.23f), style = stroke)
                drawLine(c, Offset(w * 0.28f, h * 0.42f), Offset(w * 0.28f, h * 0.60f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                drawLine(c, Offset(w * 0.19f, h * 0.51f), Offset(w * 0.37f, h * 0.51f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                drawCircle(c, radius = w * 0.06f, center = Offset(w * 0.66f, h * 0.46f))
                drawCircle(c, radius = w * 0.06f, center = Offset(w * 0.76f, h * 0.56f))
            }
            else -> {
                // Dynamic sparkle / adaptive wave
                drawCircle(c, radius = w * 0.18f, center = Offset(w * 0.5f, h * 0.5f))
                drawCircle(c, radius = w * 0.38f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
            }
        }
    }
}
