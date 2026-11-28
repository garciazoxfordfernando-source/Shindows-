package com.skindows.freeform.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusWarning
import com.skindows.freeform.diagnostics.DeviceStatus
import com.skindows.freeform.diagnostics.DiagnosticEntry
import com.skindows.freeform.diagnostics.DiagnosticLevel
import com.skindows.freeform.ui.components.CapabilityBadge
import com.skindows.freeform.ui.components.SectionHeader
import com.skindows.freeform.ui.components.StatusPill

@Composable
fun DiagnosticsScreen(
    deviceStatus: DeviceStatus,
    logEntries: List<DiagnosticEntry>,
    onRefresh: () -> Unit,
    onReconnectShizuku: () -> Unit,
    onClearLogs: () -> Unit,
    onExportLogsText: () -> String,
    onCopiedMessage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
            ) {
                SectionHeader(
                    title = "Compatibilidad y diagnóstico",
                    subtitle = "Detección real de Android, Freeform del fabricante y permisos Shizuku · 100% local"
                )

                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = "${deviceStatus.manufacturer} ${deviceStatus.model} · Android ${deviceStatus.androidVersionName} (API ${deviceStatus.apiLevel})",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Skindows ${deviceStatus.skindowsVersionName} (${deviceStatus.skindowsVersionCode}) · Modo: ${deviceStatus.recommendedLaunchMode.name}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Freeform nativo Android/OEM", style = MaterialTheme.typography.bodyMedium)
                            CapabilityBadge(deviceStatus.nativeFreeformLevel)
                        }
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Barra vinculada + Shizuku", style = MaterialTheme.typography.bodyMedium)
                            CapabilityBadge(deviceStatus.dragBarSyncLevel)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(
                                label = if (deviceStatus.shizuku.isControlServiceBound) "ControlService OK" else "Sin ControlService",
                                active = deviceStatus.shizuku.isControlServiceBound,
                                warning = deviceStatus.shizuku.isPermissionGranted
                            )
                            StatusPill(
                                label = if (deviceStatus.accessibility.isServiceConnected) "Accesibilidad" else "Accesibilidad Off",
                                active = deviceStatus.accessibility.isServiceConnected,
                                warning = !deviceStatus.accessibility.isServiceConnected
                            )
                        }

                        val caps = deviceStatus.shizukuCapabilities
                        Text(
                            text = if (caps.isBound) {
                                "Capacidades reales Shizuku: leer tareas=${siNo(caps.canReadTasks)}, mover tarea=${siNo(caps.canMoveOrResizeTask)}, recuperar Recents=${siNo(caps.canRestoreFromRecents)}, moveTaskToBack directo=${siNo(caps.hasDirectMoveToBackApi)}."
                            } else {
                                "Capacidades Shizuku pendientes de conexión. Sin Shizuku, Android abre Freeform pero no expone bounds/resizeTask externos."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Text(
                            text = deviceStatus.oemNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = onRefresh,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("diag_refresh_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Actualizar")
                            }
                            Button(
                                onClick = onReconnectShizuku,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("diag_reconnect_shizuku_button")
                            ) {
                                Text("Reconectar Shizuku")
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Registros locales (${logEntries.size}/200)",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(onExportLogsText()))
                                onCopiedMessage()
                            },
                            modifier = Modifier.testTag("diag_copy_logs_button")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copiar")
                        }
                        OutlinedButton(
                            onClick = onClearLogs,
                            modifier = Modifier.testTag("diag_clear_logs_button")
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Limpiar")
                        }
                    }
                }
            }
        }

        if (logEntries.isEmpty()) {
            item {
                Text(
                    text = "No hay eventos registrados aún.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(logEntries, key = { it.id }) { entry ->
                val accent = when (entry.level) {
                    DiagnosticLevel.ERROR -> StatusError
                    DiagnosticLevel.WARN -> StatusWarning
                    DiagnosticLevel.INFO -> MaterialTheme.colorScheme.primary
                }
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "[${entry.level.name}] ${entry.tag}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = accent
                        )
                        Text(
                            text = entry.formatLine(),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = JetBrainsMonoFontFamily
                        )
                    }
                }
            }
        }
    }
}

private fun siNo(value: Boolean): String = if (value) "Sí" else "No"
