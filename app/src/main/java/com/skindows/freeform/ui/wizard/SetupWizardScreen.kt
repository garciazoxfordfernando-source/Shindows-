package com.skindows.freeform.ui.wizard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.skindows.freeform.diagnostics.DeviceStatus
import com.skindows.freeform.shizuku.ShizukuState
import com.skindows.freeform.ui.components.StatusPill

@Composable
fun SetupWizardScreen(
    shizukuState: ShizukuState,
    deviceStatus: DeviceStatus,
    onRefreshStatus: () -> Unit,
    onOpenShizuku: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onRequestNotificationsPermission: () -> Unit,
    onStartService: () -> Unit,
    onOpenPracticeWindow: () -> Unit,
    onFinishWizard: () -> Unit,
    modifier: Modifier = Modifier
) {
    var step by remember { mutableIntStateOf(0) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Asistente de Skindows",
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Text(
                                text = "Paso ${step + 1} de 3 · Freeform nativo sin root ni Xposed",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    LinearProgressIndicator(
                        progress = { (step + 1) / 3f },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            when (step) {
                0 -> WizardStepShizuku(
                    shizukuState = shizukuState,
                    onRefreshStatus = onRefreshStatus,
                    onOpenShizuku = onOpenShizuku,
                    onRequestPermission = onRequestShizukuPermission
                )
                1 -> WizardStepOverlay(
                    canDrawOverlays = deviceStatus.overlay.canDrawOverlays,
                    onOpenOverlaySettings = onOpenOverlaySettings,
                    onRefreshStatus = onRefreshStatus
                )
                else -> WizardStepServiceAndPractice(
                    deviceStatus = deviceStatus,
                    onRequestNotifications = onRequestNotificationsPermission,
                    onStartService = onStartService,
                    onOpenPracticeWindow = onOpenPracticeWindow,
                    onRefreshStatus = onRefreshStatus
                )
            }

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (step > 0) {
                    OutlinedButton(
                        onClick = { step -= 1 },
                        modifier = Modifier.testTag("wizard_back_button")
                    ) {
                        Text("Anterior")
                    }
                } else {
                    TextButton(
                        onClick = onFinishWizard,
                        modifier = Modifier.testTag("wizard_skip_button")
                    ) {
                        Text("Omitir ahora")
                    }
                }

                if (step < 2) {
                    Button(
                        onClick = { step += 1 },
                        modifier = Modifier.testTag("wizard_next_button")
                    ) {
                        Text("Siguiente")
                    }
                } else {
                    Button(
                        onClick = onFinishWizard,
                        modifier = Modifier.testTag("wizard_finish_button")
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ir a Skindows")
                    }
                }
            }
        }
    }
}

@Composable
private fun WizardStepShizuku(
    shizukuState: ShizukuState,
    onRefreshStatus: () -> Unit,
    onOpenShizuku: () -> Unit,
    onRequestPermission: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("1. Puente Shizuku / Sui", style = MaterialTheme.typography.titleLarge)
            }
            Text(
                text = "Skindows usa Shizuku/Sui (sin acceso root) para abrir aplicaciones en el modo Freeform nativo del fabricante, sincronizar la barra superior de arrastre con la ventana real y recuperar tareas minimizadas desde Recents.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(
                    label = if (shizukuState.isBinderAlive) "Servicio activo" else "Sin servicio",
                    active = shizukuState.isBinderAlive,
                    warning = shizukuState.isShizukuAvailable && !shizukuState.isBinderAlive
                )
                StatusPill(
                    label = if (shizukuState.isControlServiceReady) "ControlService listo" else "ControlService inactivo",
                    active = shizukuState.isControlServiceReady,
                    warning = shizukuState.isPermissionGranted
                )
            }

            if (!shizukuState.lastError.isNullOrBlank()) {
                Text(
                    text = shizukuState.lastError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onOpenShizuku,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("wizard_open_shizuku_button")
                ) {
                    Text(if (shizukuState.isShizukuAvailable) "Abrir Shizuku" else "Obtener Shizuku")
                }
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("wizard_authorize_shizuku_button")
                ) {
                    Text("Autorizar")
                }
            }

            TextButton(
                onClick = onRefreshStatus,
                modifier = Modifier
                    .align(Alignment.End)
                    .testTag("wizard_refresh_shizuku_button")
            ) {
                Text("Comprobar estado")
            }
        }
    }
}

@Composable
private fun WizardStepOverlay(
    canDrawOverlays: Boolean,
    onOpenOverlaySettings: () -> Unit,
    onRefreshStatus: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Layers, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("2. Mostrar sobre otras aplicaciones", style = MaterialTheme.typography.titleLarge)
            }
            Text(
                text = "Permite a Skindows dibujar la barra superior vinculada sobre cada ventana Freeform, las burbujas minimizadas, los gestos laterales y el selector rápido.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            StatusPill(
                label = if (canDrawOverlays) "Permiso concedido" else "Permiso pendiente",
                active = canDrawOverlays
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onOpenOverlaySettings,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("wizard_overlay_permission_button")
                ) {
                    Text("Conceder superposición")
                }
                OutlinedButton(
                    onClick = onRefreshStatus,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("wizard_refresh_overlay_button")
                ) {
                    Text("Verificar")
                }
            }
        }
    }
}

@Composable
private fun WizardStepServiceAndPractice(
    deviceStatus: DeviceStatus,
    onRequestNotifications: () -> Unit,
    onStartService: () -> Unit,
    onOpenPracticeWindow: () -> Unit,
    onRefreshStatus: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("3. Servicio y barra de práctica", style = MaterialTheme.typography.titleLarge)
            }
            Text(
                text = "Activa el servicio persistente para mantener activas tus burbujas, barras vinculadas y gestos. El cierre, maximización y redimensionamiento quedan siempre en manos de Android y del fabricante.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(
                    label = if (deviceStatus.overlay.isForegroundServiceRunning) "Servicio activo" else "Servicio detenido",
                    active = deviceStatus.overlay.isForegroundServiceRunning,
                    warning = !deviceStatus.overlay.isForegroundServiceRunning
                )
                StatusPill(
                    label = if (deviceStatus.overlay.isNotificationPermissionGranted) "Notif. OK" else "Sin permiso notif.",
                    active = deviceStatus.overlay.isNotificationPermissionGranted,
                    warning = !deviceStatus.overlay.isNotificationPermissionGranted
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onRequestNotifications,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("wizard_notif_permission_button")
                ) {
                    Text("Notificaciones")
                }
                Button(
                    onClick = onStartService,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("wizard_start_service_button")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Iniciar servicio")
                }
            }

            OutlinedButton(
                onClick = onOpenPracticeWindow,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("wizard_open_practice_button")
            ) {
                Icon(Icons.Rounded.TouchApp, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Probar barra superior de arrastre")
            }

            TextButton(
                onClick = onRefreshStatus,
                modifier = Modifier
                    .align(Alignment.End)
                    .testTag("wizard_refresh_final_button")
            ) {
                Text("Actualizar estado")
            }
        }
    }
}
