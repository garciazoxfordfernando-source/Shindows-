package com.skindows.freeform.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Window
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.skindows.freeform.diagnostics.DeviceStatus
import com.skindows.freeform.memory.ResourceSnapshot
import com.skindows.freeform.model.InstalledAppInfo
import com.skindows.freeform.shizuku.ShizukuState
import com.skindows.freeform.ui.components.AppDrawableIcon
import com.skindows.freeform.ui.components.CapabilityBadge
import com.skindows.freeform.ui.components.SectionHeader
import com.skindows.freeform.ui.components.StatusPill
import com.skindows.freeform.window.WindowState
import java.util.Locale

@Composable
fun HomeScreen(
    shizukuState: ShizukuState,
    deviceStatus: DeviceStatus,
    resources: ResourceSnapshot,
    windows: List<WindowState>,
    favoriteApps: List<InstalledAppInfo>,
    onRefresh: () -> Unit,
    onRequestShizuku: () -> Unit,
    onStartService: () -> Unit,
    onStopService: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenWizard: () -> Unit,
    onOpenPractice: () -> Unit,
    onLaunchApp: (InstalledAppInfo) -> Unit,
    onNavigateToApps: () -> Unit,
    onNavigateToWindows: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Skindows",
                                    style = MaterialTheme.typography.headlineMedium
                                )
                                Text(
                                    text = "Freeform nativo (${deviceStatus.manufacturer}) · Android ${deviceStatus.androidVersionName} (API ${deviceStatus.apiLevel})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            IconButton(
                                onClick = onRefresh,
                                modifier = Modifier.testTag("home_refresh_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Actualizar estado")
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            StatusPill(
                                label = when {
                                    shizukuState.isControlServiceReady ->
                                        if (shizukuState.isSui) "Sui conectado" else "Shizuku conectado"
                                    shizukuState.isBinderAlive -> "Permiso Shizuku"
                                    else -> "Sin Shizuku"
                                },
                                active = shizukuState.isControlServiceReady,
                                warning = shizukuState.isBinderAlive && !shizukuState.isControlServiceReady
                            )
                            StatusPill(
                                label = if (deviceStatus.overlay.canDrawOverlays) "Superposición OK" else "Sin superposición",
                                active = deviceStatus.overlay.canDrawOverlays
                            )
                        }

                        Spacer(Modifier.height(12.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (!shizukuState.isControlServiceReady) {
                                Button(
                                    onClick = onRequestShizuku,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("home_connect_shizuku_button")
                                ) {
                                    Text("Conectar Shizuku")
                                }
                            } else {
                                FilledTonalButton(
                                    onClick = onNavigateToApps,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("home_open_apps_button")
                                ) {
                                    Icon(Icons.Rounded.Window, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Abrir app")
                                }
                            }

                            if (!deviceStatus.overlay.canDrawOverlays) {
                                OutlinedButton(
                                    onClick = onOpenOverlaySettings,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("home_grant_overlay_button")
                                ) {
                                    Text("Superposición")
                                }
                            } else {
                                OutlinedButton(
                                    onClick = if (resources.isForegroundServiceRunning) onStopService else onStartService,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("home_toggle_service_button")
                                ) {
                                    Icon(
                                        imageVector = if (resources.isForegroundServiceRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (resources.isForegroundServiceRunning) "Detener servicio" else "Iniciar servicio")
                                }
                            }
                        }
                    }
                }

                // Native Freeform & Drag Bar Sync summary
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Layers, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text("Freeform nativo y barra", style = MaterialTheme.typography.titleMedium)
                            }
                            CapabilityBadge(level = deviceStatus.dragBarSyncLevel)
                        }
                        Text(
                            text = deviceStatus.windowEngineSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "${windows.count { !it.isMinimized }} activas · ${resources.attachedBarCount} barras · ${resources.activeBubbleCount} burbujas",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = JetBrainsMonoFontFamily
                            )
                            FilledTonalButton(
                                onClick = onNavigateToWindows,
                                modifier = Modifier.testTag("home_manage_windows_button")
                            ) {
                                Text("Gestionar")
                            }
                        }
                    }
                }

                // Real Resource Monitor card
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(8.dp))
                            Text("Monitor de recursos (real)", style = MaterialTheme.typography.titleMedium)
                        }
                        val usedRam = (resources.totalDeviceRamMb - resources.availableDeviceRamMb).coerceAtLeast(0L)
                        val ramFraction = if (resources.totalDeviceRamMb > 0L) {
                            (usedRam.toFloat() / resources.totalDeviceRamMb.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        LinearProgressIndicator(
                            progress = { ramFraction },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "RAM libre: %d / %d MB · Skindows PSS: %.1f MB · Heap: %.1f MB",
                                resources.availableDeviceRamMb,
                                resources.totalDeviceRamMb,
                                resources.skindowsPssMb,
                                resources.skindowsHeapUsedMb
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Quick launch favorites
                SectionHeader(
                    title = "Favoritas rápidas",
                    subtitle = if (favoriteApps.isEmpty()) "Marca apps con estrella en la pestaña Aplicaciones." else "Toca para abrir directamente en Freeform nativo."
                )
                if (favoriteApps.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(favoriteApps, key = { "${it.packageName}:${it.userId}" }) { app ->
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                modifier = Modifier
                                    .width(98.dp)
                                    .clickable { onLaunchApp(app) }
                                    .testTag("home_fav_${app.packageName}_${app.userId}")
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                ) {
                                    AppDrawableIcon(drawable = app.icon, contentDescription = app.label, size = 44.dp)
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onOpenWizard,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_open_wizard_button")
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Asistente")
                    }
                    OutlinedButton(
                        onClick = onOpenPractice,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_open_practice_button")
                    ) {
                        Icon(Icons.Rounded.TouchApp, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Práctica")
                    }
                }
            }
        }
    }
}
