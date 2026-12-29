package com.skindows.freeform.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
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
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.skindows.freeform.diagnostics.DeviceStatus
import com.skindows.freeform.memory.ResourceSnapshot
import com.skindows.freeform.shizuku.ShizukuState
import com.skindows.freeform.ui.components.CapabilityBadge
import com.skindows.freeform.ui.components.StatusPill
import com.skindows.freeform.window.WindowState
import java.util.Locale

@Composable
fun HomeScreen(
    shizukuState: ShizukuState,
    deviceStatus: DeviceStatus,
    resources: ResourceSnapshot,
    windows: List<WindowState>,
    onRefresh: () -> Unit,
    onRequestShizuku: () -> Unit,
    onReconnectShizuku: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onOpenControlCenter: () -> Unit,
    onStartService: () -> Unit,
    onStopService: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onNavigateToDiagnostics: () -> Unit,
    onOpenWizard: () -> Unit,
    onOpenPractice: () -> Unit,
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
                // 1. Shizuku activation, connection, and status hero card
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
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
                                    text = "Motor Shizuku / Freeform nativo · ${deviceStatus.manufacturer} · Android ${deviceStatus.androidVersionName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            IconButton(
                                onClick = onRefresh,
                                modifier = Modifier.testTag("home_refresh_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Actualizar estado de Shizuku")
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
                                    shizukuState.isBinderAlive -> "Permiso Shizuku pendiente"
                                    shizukuState.isShizukuAvailable -> "Shizuku inactivo"
                                    else -> "Sin Shizuku"
                                },
                                active = shizukuState.isControlServiceReady,
                                warning = shizukuState.isBinderAlive && !shizukuState.isControlServiceReady
                            )
                            StatusPill(
                                label = if (shizukuState.isControlServiceReady) "UserService listo" else "Modo básico",
                                active = shizukuState.isControlServiceReady,
                                warning = !shizukuState.isControlServiceReady
                            )
                        }

                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = when {
                                shizukuState.isControlServiceReady ->
                                    "Puente privilegiado operativo sin root. Tareas Freeform, barras vinculadas y tamaños se controlan desde el menú flotante."
                                shizukuState.isBinderAlive ->
                                    "Servicio Shizuku en ejecución. Concede el permiso para habilitar tareas Freeform, redimensionamiento y recuperación de burbujas."
                                else ->
                                    "Inicia Shizuku o Sui en este dispositivo para desbloquear seguimiento por taskId, barras sincronizadas y ajuste de tamaños."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )

                        if (!shizukuState.lastError.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = shizukuState.lastError,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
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
                                    Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Conectar Shizuku")
                                }
                            } else {
                                FilledTonalButton(
                                    onClick = onReconnectShizuku,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("home_reconnect_shizuku_button")
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reconectar")
                                }
                            }

                            OutlinedButton(
                                onClick = onOpenShizukuApp,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_open_shizuku_button")
                            ) {
                                Text(if (shizukuState.isShizukuAvailable) "Abrir Shizuku" else "Obtener Shizuku")
                            }
                        }
                    }
                }

                // 2. Unified Floating Control Center & Overlay Service Card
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
                                Icon(Icons.Rounded.DashboardCustomize, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text("Centro de control flotante", style = MaterialTheme.typography.titleMedium)
                            }
                            CapabilityBadge(level = deviceStatus.dragBarSyncLevel)
                        }

                        Text(
                            text = "Apps instaladas, ventanas Freeform activas/burbujas y redimensionado están integrados en un único panel flotante sobre otras aplicaciones.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Text(
                            text = "${windows.count { !it.isMinimized }} activas · ${resources.attachedBarCount} barras · ${resources.activeBubbleCount} burbujas",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.primary
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = onOpenControlCenter,
                                modifier = Modifier
                                    .weight(1.2f)
                                    .testTag("home_open_control_center_button")
                            ) {
                                Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Abrir centro flotante")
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
                                    Text(if (resources.isForegroundServiceRunning) "Detener" else "Iniciar")
                                }
                            }
                        }
                    }
                }

                // 3. Required Permissions & Quick Diagnostics Summary Card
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
                                Icon(Icons.Rounded.Build, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Spacer(Modifier.width(8.dp))
                                Text("Permisos y motor del sistema", style = MaterialTheme.typography.titleMedium)
                            }
                            StatusPill(
                                label = if (deviceStatus.overlay.canDrawOverlays) "Superposición OK" else "Falta superposición",
                                active = deviceStatus.overlay.canDrawOverlays
                            )
                        }

                        Text(
                            text = deviceStatus.windowEngineSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(
                                label = if (deviceStatus.overlay.isForegroundServiceRunning) "Servicio activo" else "Servicio detenido",
                                active = deviceStatus.overlay.isForegroundServiceRunning,
                                warning = !deviceStatus.overlay.isForegroundServiceRunning
                            )
                            StatusPill(
                                label = if (deviceStatus.hasFreeformSettingsFlag) "Freeform habilitado" else "Freeform estándar",
                                active = deviceStatus.hasFreeformSettingsFlag,
                                warning = !deviceStatus.hasFreeformSettingsFlag
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (!deviceStatus.overlay.canDrawOverlays) {
                                FilledTonalButton(
                                    onClick = onOpenOverlaySettings,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("home_perm_overlay_btn")
                                ) {
                                    Text("Permitir superposición")
                                }
                            }
                            OutlinedButton(
                                onClick = onNavigateToDiagnostics,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_open_diagnostics_button")
                            ) {
                                Text("Diagnóstico completo")
                            }
                        }
                    }
                }

                // 4. Real Resource Monitor Card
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

                // 5. Application Info & Onboarding Helpers Card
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
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Información de Skindows", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = "Versión ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · ${BuildConfig.APPLICATION_ID}\n" +
                                "Arquitectura nativa Android/OEM Freeform con Shizuku/Sui, barra sincronizada al tamaño real de ventana y burbujas por taskId.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
    }
}
