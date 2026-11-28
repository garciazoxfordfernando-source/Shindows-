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
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.Minimize
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.skindows.freeform.ui.components.SectionHeader
import com.skindows.freeform.ui.components.StatusPill
import com.skindows.freeform.window.WindowState

@Composable
fun WindowsScreen(
    windows: List<WindowState>,
    onBringToFront: (String) -> Unit,
    onMinimize: (String) -> Unit,
    onRestore: (String) -> Unit,
    onDetachOverlay: (String) -> Unit,
    onMinimizeAll: () -> Unit,
    onRestoreAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
            ) {
                SectionHeader(
                    title = "Ventanas Freeform",
                    subtitle = "${windows.count { !it.isMinimized }} activas · ${windows.count { it.isMinimized }} burbujas minimizadas · Cerrar/Max/Redimensionar lo gestiona Android"
                )

                if (windows.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = onMinimizeAll,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("windows_minimize_all")
                        ) {
                            Text("Minimizar todas")
                        }
                        Button(
                            onClick = onRestoreAll,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("windows_restore_all")
                        ) {
                            Text("Restaurar burbujas")
                        }
                    }
                }
            }
        }

        if (windows.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                ) {
                    Text(
                        text = "No hay ventanas Freeform sincronizadas con Skindows en este momento. Abre una app desde Aplicaciones o desde la barra rápida.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            items(windows, key = { it.windowId }) { win ->
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = win.appName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val taskLabel = if (win.taskId > 0) "Task #${win.taskId}" else "Sin taskId"
                                Text(
                                    text = "${win.packageName} · $taskLabel · ${win.width}×${win.height}px",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            StatusPill(
                                label = when {
                                    win.isMinimized -> "Burbuja"
                                    win.isBarAttached -> "Barra activa"
                                    else -> "Freeform"
                                },
                                active = !win.isMinimized,
                                warning = win.isMinimized
                            )
                        }

                        Text(
                            text = "Posición: (${win.boundsLeft}, ${win.boundsTop}) → (${win.boundsRight}, ${win.boundsBottom})",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (!win.minimizeNote.isNullOrBlank()) {
                            Text(
                                text = win.minimizeNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = {
                                    if (win.isMinimized) onRestore(win.windowId) else onBringToFront(win.windowId)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("windows_primary_action_${win.windowId}")
                            ) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (win.isMinimized) "Recuperar tarea" else "Traer al frente")
                            }

                            if (!win.isMinimized) {
                                FilledTonalIconButton(
                                    onClick = { onMinimize(win.windowId) },
                                    modifier = Modifier.testTag("windows_minimize_${win.windowId}")
                                ) {
                                    Icon(Icons.Rounded.Minimize, contentDescription = "Minimizar a burbuja")
                                }
                            }

                            IconButton(
                                onClick = { onDetachOverlay(win.windowId) },
                                modifier = Modifier.testTag("windows_detach_${win.windowId}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LayersClear,
                                    contentDescription = "Quitar barra/burbuja de Skindows sin cerrar la app"
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
