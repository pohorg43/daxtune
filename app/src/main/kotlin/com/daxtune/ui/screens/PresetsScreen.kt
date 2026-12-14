package com.daxtune.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.model.SemanticPatch
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.components.DaxPredictiveModalSheet
import com.daxtune.ui.components.DaxSectionCard
import com.daxtune.ui.components.ExpressiveActionButtonGroup
import com.daxtune.ui.components.ExpressiveActionItem
import com.daxtune.ui.components.ExpressiveButtonStyle
import com.daxtune.ui.components.rememberDaxHaptics
import com.daxtune.ui.components.rememberDaxSheetDismiss
import com.daxtune.ui.theme.DaxDimens
import com.daxtune.ui.theme.LocalDaxAdaptiveLayout
import com.daxtune.ui.theme.DaxShapeTokens
import com.daxtune.ui.theme.DaxTextStyles

private const val DIFF_PREVIEW_LIMIT = 40

@Composable
fun PresetsScreen(controller: DaxTuneController) {
    val context = LocalContext.current
    val haptics = rememberDaxHaptics()
    val diff = controller.currentDiff
    val currentDevice = controller.currentDeviceLabel
    val currentDax = controller.env?.daxVersion.orEmpty()

    var showSaveDialog by rememberSaveable { mutableStateOf(false) }
    var showImportDialog by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteName by rememberSaveable { mutableStateOf<String?>(null) }
    val presetNameState = rememberTextFieldState(initialText = "")
    val importJsonState = rememberTextFieldState(initialText = "")

    var exportCandidate by remember { mutableStateOf<SemanticPatch?>(null) }
    var importPreview by remember { mutableStateOf<SemanticPatch?>(null) }
    var pendingFileExportPatch by remember { mutableStateOf<SemanticPatch?>(null) }

    val exportedSavedMsg = stringResource(R.string.preset_exported_file)
    val copiedMsg = stringResource(R.string.preset_copied_json)
    val invalidJsonMsg = stringResource(R.string.preset_invalid_json)

    val createFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val patch = pendingFileExportPatch
        pendingFileExportPatch = null
        if (uri != null && patch != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(patch.toJson().toByteArray(Charsets.UTF_8))
                }
            }.isSuccess
            if (ok) {
                controller.showStatus(exportedSavedMsg)
            }
        }
    }

    val openFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull()
            val parsed = raw?.let { controller.parsePresetJson(it) }
            if (parsed != null) {
                importPreview = parsed
            } else {
                controller.showStatus(invalidJsonMsg)
            }
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        controller.showStatus(copiedMsg)
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            shape = MaterialTheme.shapes.extraLarge,
            title = { Text(stringResource(R.string.preset_save_title), fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    state = presetNameState,
                    label = { Text(stringResource(R.string.preset_name_hint)) },
                    shape = RoundedCornerShape(16.dp),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptics.click()
                        controller.saveCurrentAsPreset(presetNameState.text.toString())
                        presetNameState.setTextAndPlaceCursorAtEnd("")
                        showSaveDialog = false
                    },
                    shape = CircleShape
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    haptics.click()
                    showSaveDialog = false
                }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    val toDelete = pendingDeleteName?.let { name -> controller.savedPresets.firstOrNull { it.name == name } }
    if (toDelete != null) {
        val cancelDelete = {
            haptics.click()
            pendingDeleteName = null
        }
        AlertDialog(
            onDismissRequest = cancelDelete,
            shape = MaterialTheme.shapes.extraLarge,
            title = {
                Text(stringResource(R.string.preset_delete_title, toDelete.name), fontWeight = FontWeight.Bold)
            },
            confirmButton = {
                Button(onClick = {
                    haptics.reset()
                    pendingDeleteName = null
                    controller.deletePreset(toDelete)
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = cancelDelete) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showImportDialog) {
        PresetImportSheet(
            textState = importJsonState,
            onDismiss = { showImportDialog = false },
            onPickFile = {
                showImportDialog = false
                openFileLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
            },
            onConfirmJson = {
                val parsed = controller.parsePresetJson(importJsonState.text.toString())
                importJsonState.setTextAndPlaceCursorAtEnd("")
                showImportDialog = false
                if (parsed != null) {
                    importPreview = parsed
                } else {
                    controller.showStatus(invalidJsonMsg)
                }
            }
        )
    }

    // Export Bottom Sheet (clean spacious layout + Predictive Back)
    val toExport = exportCandidate
    if (toExport != null) {
        PresetExportSheet(
            patch = toExport,
            currentDevice = currentDevice,
            currentDax = currentDax,
            onDismiss = { exportCandidate = null },
            onCopyJson = {
                copyToClipboard(toExport.name, toExport.toJson())
                exportCandidate = null
            },
            onSaveFile = {
                val safeName = toExport.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "daxtune_preset" }
                pendingFileExportPatch = toExport
                exportCandidate = null
                createFileLauncher.launch("$safeName.daxtune.json")
            }
        )
    }

    // Import Compatibility Preview Sheet (checks hidden schema version + Device & DAX match)
    val toImport = importPreview
    if (toImport != null) {
        PresetImportCompatSheet(
            patch = toImport,
            currentDevice = currentDevice,
            currentDax = currentDax,
            onDismiss = { importPreview = null },
            onConfirmImport = {
                importPreview = null
                controller.saveAndApplyImportedPreset(toImport)
            }
        )
    }

    val exportCurrentDiff = {
        haptics.click()
        exportCandidate = diff
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = DaxDimens.screenHorizontal, vertical = DaxDimens.screenVertical),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (LocalDaxAdaptiveLayout.current.isExpandedWidth) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(0.46f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    PresetActionsAndDiff(
                        diff = diff,
                        onSave = { showSaveDialog = true },
                        onImport = { showImportDialog = true },
                        onExport = exportCurrentDiff
                    )
                }
                Column(modifier = Modifier.weight(0.54f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SavedPresetsCard(
                        controller = controller,
                        currentDevice = currentDevice,
                        currentDax = currentDax,
                        onImportPreview = { importPreview = it },
                        onExport = { exportCandidate = it },
                        onDelete = { pendingDeleteName = it }
                    )
                }
            }
        } else {
            PresetActionsAndDiff(
                diff = diff,
                onSave = { showSaveDialog = true },
                onImport = { showImportDialog = true },
                onExport = exportCurrentDiff
            )
            SavedPresetsCard(
                controller = controller,
                currentDevice = currentDevice,
                currentDax = currentDax,
                onImportPreview = { importPreview = it },
                onExport = { exportCandidate = it },
                onDelete = { pendingDeleteName = it }
            )
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun PresetActionsAndDiff(
    diff: SemanticPatch,
    onSave: () -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit
) {
    ExpressiveActionButtonGroup(
        items = listOf(
            ExpressiveActionItem(
                label = stringResource(R.string.preset_save_title),
                style = ExpressiveButtonStyle.FILLED,
                enabled = diff.entries.isNotEmpty(),
                onClick = onSave
            ),
            ExpressiveActionItem(
                label = stringResource(R.string.action_import),
                style = ExpressiveButtonStyle.OUTLINED,
                onClick = onImport
            )
        ),
        height = 46.dp
    )

    DaxSectionCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.diff_section_title, diff.entries.size),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (diff.entries.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = onExport,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(stringResource(R.string.action_export))
                    }
                }
            }
            if (diff.entries.isEmpty()) {
                Text(
                    text = stringResource(R.string.diff_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                diff.entries.take(DIFF_PREVIEW_LIMIT).forEach { e ->
                    Text(
                        text = "${e.containerId}${if (e.subKey.isNotEmpty()) "/${e.subKey}" else ""}.${e.field}: ${e.oldValue ?: "?"} → ${e.newValue}",
                        style = DaxTextStyles.monoLabelSmall
                    )
                }
                val hiddenCount = diff.entries.size - DIFF_PREVIEW_LIMIT
                if (hiddenCount > 0) {
                    Text(
                        text = stringResource(R.string.diff_more_count, hiddenCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedPresetsCard(
    controller: DaxTuneController,
    currentDevice: String,
    currentDax: String,
    onImportPreview: (SemanticPatch) -> Unit,
    onExport: (SemanticPatch) -> Unit,
    onDelete: (String) -> Unit
) {
    DaxSectionCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.saved_presets_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            if (controller.savedPresets.isEmpty()) {
                Text(
                    text = stringResource(R.string.saved_presets_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                controller.savedPresets.forEachIndexed { i, p ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = p.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val metaParts = listOfNotNull(
                                    stringResource(R.string.preset_params_count, p.entries.size),
                                    p.deviceModel.takeIf { it.isNotBlank() },
                                    p.daxVersion.takeIf { it.isNotBlank() }
                                ).joinToString(" • ")
                                Text(
                                    text = metaParts,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        ExpressiveActionButtonGroup(
                            items = listOf(
                                ExpressiveActionItem(
                                    label = stringResource(R.string.action_apply),
                                    style = ExpressiveButtonStyle.TONAL,
                                    onClick = {
                                        val mismatch = !p.isSchemaCompatible() ||
                                            (p.deviceModel.isNotBlank() && currentDevice.isNotBlank() && !p.deviceModel.equals(currentDevice, true)) ||
                                            (p.daxVersion.isNotBlank() && currentDax.isNotBlank() && !p.daxVersion.equals(currentDax, true))
                                        if (mismatch) {
                                            onImportPreview(p)
                                        } else {
                                            controller.applyPreset(p)
                                        }
                                    }
                                ),
                                ExpressiveActionItem(
                                    label = stringResource(R.string.action_export),
                                    style = ExpressiveButtonStyle.OUTLINED,
                                    onClick = { onExport(p) }
                                ),
                                ExpressiveActionItem(
                                    label = stringResource(R.string.action_delete),
                                    style = ExpressiveButtonStyle.OUTLINED_ERROR,
                                    onClick = { onDelete(p.name) }
                                )
                            ),
                            height = 38.dp,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PresetImportSheet(
    textState: TextFieldState,
    onDismiss: () -> Unit,
    onPickFile: () -> Unit,
    onConfirmJson: () -> Unit
) {
    val haptics = rememberDaxHaptics()
    val jsonInput = textState.text.toString()
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val dismissController = rememberDaxSheetDismiss(sheetState)
    DaxPredictiveModalSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = DaxShapeTokens.sheet
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = stringResource(R.string.preset_import_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            FilledTonalButton(
                onClick = {
                    haptics.click()
                    dismissController.dismiss(onPickFile)
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text(stringResource(R.string.preset_import_from_file), fontWeight = FontWeight.SemiBold)
            }
            OutlinedTextField(
                state = textState,
                label = { Text(stringResource(R.string.preset_paste_json_hint)) },
                shape = RoundedCornerShape(20.dp),
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    haptics.click()
                    dismissController.dismiss(onConfirmJson)
                },
                enabled = jsonInput.isNotBlank(),
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text(stringResource(R.string.action_import), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PresetExportSheet(
    patch: SemanticPatch,
    currentDevice: String,
    currentDax: String,
    onDismiss: () -> Unit,
    onCopyJson: () -> Unit,
    onSaveFile: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val dismissController = rememberDaxSheetDismiss(sheetState)
    DaxPredictiveModalSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = DaxShapeTokens.sheet
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.preset_export_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (patch.name.isNotBlank() && !patch.name.equals("Diff", ignoreCase = true)) {
                    Text(
                        text = patch.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            PresetCompatibilitySummaryCard(
                patch = patch,
                currentDevice = currentDevice,
                currentDax = currentDax,
                showPositiveMatchBanner = false
            )
            ExpressiveActionButtonGroup(
                items = listOf(
                    ExpressiveActionItem(
                        label = stringResource(R.string.action_copy_json),
                        style = ExpressiveButtonStyle.TONAL,
                        onClick = { dismissController.dismiss(onCopyJson) }
                    ),
                    ExpressiveActionItem(
                        label = stringResource(R.string.preset_save_file),
                        style = ExpressiveButtonStyle.FILLED,
                        onClick = { dismissController.dismiss(onSaveFile) }
                    )
                ),
                height = 48.dp,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PresetImportCompatSheet(
    patch: SemanticPatch,
    currentDevice: String,
    currentDax: String,
    onDismiss: () -> Unit,
    onConfirmImport: () -> Unit
) {
    val compatible = patch.isSchemaCompatible()
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val dismissController = rememberDaxSheetDismiss(sheetState)
    DaxPredictiveModalSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = DaxShapeTokens.sheet
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = patch.name.ifBlank { stringResource(R.string.preset_import_title) },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            PresetCompatibilitySummaryCard(
                patch = patch,
                currentDevice = currentDevice,
                currentDax = currentDax,
                showPositiveMatchBanner = true
            )
            ExpressiveActionButtonGroup(
                items = listOf(
                    ExpressiveActionItem(
                        label = stringResource(R.string.action_cancel),
                        style = ExpressiveButtonStyle.OUTLINED,
                        onClick = { dismissController.dismiss(onDismiss) }
                    ),
                    ExpressiveActionItem(
                        label = stringResource(R.string.action_apply),
                        style = ExpressiveButtonStyle.FILLED,
                        enabled = compatible,
                        onClick = { dismissController.dismiss(onConfirmImport) }
                    )
                ),
                height = 48.dp,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun PresetCompatibilitySummaryCard(
    patch: SemanticPatch,
    currentDevice: String,
    currentDax: String,
    showPositiveMatchBanner: Boolean
) {
    val schemaOk = patch.isSchemaCompatible()
    val deviceKnown = patch.deviceModel.isNotBlank() && currentDevice.isNotBlank()
    val deviceMatch = !deviceKnown || patch.deviceModel.equals(currentDevice, ignoreCase = true)
    val daxKnown = patch.daxVersion.isNotBlank() && currentDax.isNotBlank()
    val daxMatch = !daxKnown || patch.daxVersion.equals(currentDax, ignoreCase = true)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CompatInfoRow(
                    label = stringResource(R.string.preset_meta_params),
                    value = patch.entries.size.toString(),
                    highlightMismatch = false
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f))
                CompatInfoRow(
                    label = stringResource(R.string.preset_meta_device),
                    value = patch.deviceModel.ifBlank { currentDevice.ifBlank { "—" } },
                    highlightMismatch = !deviceMatch
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f))
                CompatInfoStackedRow(
                    label = stringResource(R.string.preset_meta_dax),
                    value = patch.daxVersion.ifBlank { currentDax.ifBlank { "—" } },
                    highlightMismatch = !daxMatch
                )
            }
        }

        if (!schemaOk) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.preset_compat_schema_error),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        } else if (!deviceMatch || !daxMatch) {
            val warningRes = when {
                !deviceMatch && !daxMatch -> R.string.preset_compat_warn_both
                !deviceMatch -> R.string.preset_compat_warn_device
                else -> R.string.preset_compat_warn_dax
            }
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(warningRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        } else if (showPositiveMatchBanner) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.preset_compat_ok),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun CompatInfoRow(
    label: String,
    value: String,
    highlightMismatch: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (highlightMismatch) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun CompatInfoStackedRow(
    label: String,
    value: String,
    highlightMismatch: Boolean
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = if (highlightMismatch) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}
