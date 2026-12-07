package com.daxtune.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.state.DaxTuneController

@Composable
fun InspectorScreen(controller: DaxTuneController) {
    val env = controller.env
    val workDoc = controller.workingDocument

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // System / Files / SQLite Diagnostics
        if (env != null) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.inspector_env_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    DiagLine("RootService", "UID=${env.rootUid}, PID=${env.rootPid} (${env.selinuxContext})")
                    HorizontalDivider()
                    DiagLine("Active XML", env.activeXmlPath.ifBlank { "not found" })
                    if (env.spatializerXmlPath.isNotBlank()) {
                        HorizontalDivider()
                        DiagLine("Spatializer XML", env.spatializerXmlPath)
                    }
                    HorizontalDivider()
                    DiagLine("Active SHA-256", env.externalMod.activeSha256.take(24))
                    if (env.externalMod.oemStockSha256.isNotBlank()) {
                        DiagLine("OEM Stock SHA-256", env.externalMod.oemStockSha256.take(24))
                    }
                    HorizontalDivider()
                    DiagLine(
                        "SQLite Cache",
                        if (env.sqliteDbPath.isNotBlank()) "${env.sqliteDbPath} (${env.sqliteDbSizeKb} KB, MD5=${env.sqliteSignatureMd5.take(16)})"
                        else "not found"
                    )
                }
            }
        }

        // Live dap.param.tee Monitor
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.inspector_tee_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.inspector_tee_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { controller.runTeeVerification() },
                    enabled = !controller.isTeeRunning,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (controller.isTeeRunning) stringResource(R.string.inspector_tee_running)
                        else stringResource(R.string.inspector_tee_capture)
                    )
                }
                val tee = controller.teeResult
                if (tee != null) {
                    if (tee.parsedParams.isNotEmpty()) {
                        HorizontalDivider()
                        tee.parsedParams.entries.take(30).forEach { (k, v) ->
                            Text(
                                text = "$k = ${v.take(64)}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    } else if (tee.lines.isNotEmpty()) {
                        HorizontalDivider()
                        tee.lines.take(20).forEach { line ->
                            Text(line, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                        }
                    } else {
                        Text(
                            text = tee.error.ifBlank { stringResource(R.string.inspector_tee_empty) },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Raw XML Parameter Inspector (Expert Mode)
        if (controller.expertModeUnlocked && workDoc != null) {
            val tuning = workDoc.tunings.firstOrNull { it.name == controller.selectedTuningName }
            if (tuning != null) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Raw Tuning Inspector (${tuning.name})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        tuning.params.values.forEach { entry ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(entry.tag, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                                Text(
                                    entry.value.take(32),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun DiagLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
    }
}
