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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.skindows.freeform.core.EdgeSide
import com.skindows.freeform.core.SkindowsSettings
import com.skindows.freeform.diagnostics.DeviceStatus
import com.skindows.freeform.ui.components.SectionHeader
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: SkindowsSettings,
    deviceStatus: DeviceStatus,
    onUpdateShowFloatingButton: (Boolean) -> Unit,
    onUpdateShowTopDragBar: (Boolean) -> Unit,
    onUpdateBubbleEnabled: (Boolean) -> Unit,
    onUpdateBubbleSizeDp: (Int) -> Unit,
    onUpdateEdgeGestureEnabled: (Boolean) -> Unit,
    onUpdateEdgeGestureSide: (EdgeSide) -> Unit,
    onUpdateEdgeGestureThicknessDp: (Int) -> Unit,
    onUpdateEdgeGestureHeightPercent: (Int) -> Unit,
    onUpdateEdgeGestureSensitivity: (Float) -> Unit,
    onUpdateHideInFullscreen: (Boolean) -> Unit,
    onUpdateNotifyFreeform: (Boolean) -> Unit,
    onUpdateLinkRouter: (Boolean) -> Unit,
    onUpdateExperimentalTeleportDrag: (Boolean) -> Unit,
    onUpdateServiceType: (Int) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenWizard: () -> Unit,
    onOpenPractice: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showTeleportWarningDialog by remember { mutableStateOf(false) }
    var showCompatibilityDisclaimerDialog by remember { mutableStateOf(false) }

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
                SectionHeader(
                    title = "Configuración",
                    subtitle = "Barra superior vinculada, movimiento, burbujas y compatibilidad Freeform"
                )

                SettingsCard(title = "Método de movimiento de ventanas") {
                    SettingSwitchRow(
                        title = "Movimiento experimental por teletransportación",
                        subtitle = "La ventana permanece fija durante el arrastre y salta a la posición final al soltar. Bloqueado por defecto.",
                        checked = settings.experimentalTeleportDragEnabled,
                        onCheckedChange = { checked ->
                            if (checked) {
                                showTeleportWarningDialog = true
                            } else {
                                onUpdateExperimentalTeleportDrag(false)
                            }
                        },
                        testTag = "settings_experimental_teleport_switch"
                    )
                    Text(
                        text = "Método actual: ${if (settings.experimentalTeleportDragEnabled) "Experimental (Teletransporte)" else "Convencional (Fluido al arrastrar)"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                SettingsCard(title = "Barra superior y burbujas") {
                    SettingSwitchRow(
                        title = "Botón flotante de acceso rápido",
                        subtitle = "Muestra un acceso discreto en el lateral para abrir apps en Freeform.",
                        checked = settings.showFloatingButton,
                        onCheckedChange = onUpdateShowFloatingButton,
                        testTag = "settings_floating_button_switch"
                    )
                    SettingSwitchRow(
                        title = "Barra superior de arrastre vinculada",
                        subtitle = "Muestra la barra con icono, título y botón Min sobre ventanas Freeform lanzadas con Shizuku.",
                        checked = settings.showTopDragBar,
                        onCheckedChange = onUpdateShowTopDragBar,
                        testTag = "settings_top_drag_bar_switch"
                    )
                    SettingSwitchRow(
                        title = "Burbujas flotantes al minimizar",
                        subtitle = "Convierte ventanas minimizadas en burbujas recuperando la tarea original al tocar.",
                        checked = settings.bubbleEnabled,
                        onCheckedChange = onUpdateBubbleEnabled,
                        testTag = "settings_bubble_enabled_switch"
                    )

                    Text("Tamaño de burbuja: ${settings.bubbleSizeDp} dp", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = settings.bubbleSizeDp.toFloat(),
                        onValueChange = { onUpdateBubbleSizeDp(it.roundToInt()) },
                        valueRange = 44f..76f,
                        modifier = Modifier.testTag("settings_bubble_size_slider")
                    )
                }

                SettingsCard(title = "Gestos laterales invisibles") {
                    SettingSwitchRow(
                        title = "Habilitar zona táctil lateral",
                        subtitle = "Desliza desde el borde para abrir el selector rápido; mantén pulsado para relanzar la última app.",
                        checked = settings.edgeGestureEnabled,
                        onCheckedChange = onUpdateEdgeGestureEnabled,
                        testTag = "settings_edge_enabled_switch"
                    )
                    Text("Borde activo", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            EdgeSide.LEFT to "Izquierdo",
                            EdgeSide.RIGHT to "Derecho",
                            EdgeSide.BOTH to "Ambos"
                        ).forEach { (side, label) ->
                            FilterChip(
                                selected = settings.edgeGestureSide == side,
                                onClick = { onUpdateEdgeGestureSide(side) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("settings_edge_side_${side.name.lowercase()}")
                            )
                        }
                    }

                    Text("Grosor de zona: ${settings.edgeGestureThicknessDp} dp", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = settings.edgeGestureThicknessDp.toFloat(),
                        onValueChange = { onUpdateEdgeGestureThicknessDp(it.roundToInt()) },
                        valueRange = 10f..36f,
                        modifier = Modifier.testTag("settings_edge_thickness_slider")
                    )

                    Text("Altura de zona: ${settings.edgeGestureHeightPercent}%", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = settings.edgeGestureHeightPercent.toFloat(),
                        onValueChange = { onUpdateEdgeGestureHeightPercent(it.roundToInt()) },
                        valueRange = 25f..80f,
                        modifier = Modifier.testTag("settings_edge_height_slider")
                    )

                    Text("Sensibilidad: ${"%.1f".format(settings.edgeGestureSensitivity)}×", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = settings.edgeGestureSensitivity,
                        onValueChange = onUpdateEdgeGestureSensitivity,
                        valueRange = 0.6f..1.8f,
                        modifier = Modifier.testTag("settings_edge_sensitivity_slider")
                    )
                }

                SettingsCard(title = "Servicios, enlaces y notificaciones") {
                    Text("Modo de servicio principal", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.serviceType == SkindowsSettings.SERVICE_FOREGROUND,
                            onClick = { onUpdateServiceType(SkindowsSettings.SERVICE_FOREGROUND) },
                            label = { Text("Primer plano") },
                            modifier = Modifier.testTag("settings_service_foreground_chip")
                        )
                        FilterChip(
                            selected = settings.serviceType == SkindowsSettings.SERVICE_ACCESSIBILITY,
                            onClick = { onUpdateServiceType(SkindowsSettings.SERVICE_ACCESSIBILITY) },
                            label = { Text("Accesibilidad") },
                            modifier = Modifier.testTag("settings_service_accessibility_chip")
                        )
                    }

                    SettingSwitchRow(
                        title = "Ocultar superposiciones en pantalla completa",
                        subtitle = "Oculta temporalmente burbujas, barras y botón lateral durante juegos o vídeo (requiere Accesibilidad).",
                        checked = settings.hideControlsInFullscreen,
                        onCheckedChange = onUpdateHideInFullscreen,
                        testTag = "settings_hide_fullscreen_switch"
                    )

                    SettingSwitchRow(
                        title = "Reenviar notificaciones a Freeform",
                        subtitle = "Crea una acción rápida para abrir notificaciones de apps seleccionadas en Freeform.",
                        checked = settings.notifyFreeformEnabled,
                        onCheckedChange = onUpdateNotifyFreeform,
                        testTag = "settings_notify_freeform_switch"
                    )

                    SettingSwitchRow(
                        title = "Enrutador de enlaces HTTP/HTTPS",
                        subtitle = "Permite elegir abrir enlaces web normalmente o en ventana Freeform.",
                        checked = settings.linkRouterEnabled,
                        onCheckedChange = onUpdateLinkRouter,
                        testTag = "settings_link_router_switch"
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onOpenAccessibilitySettings,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_open_accessibility_button")
                        ) {
                            Text(if (deviceStatus.accessibility.isServiceConnected) "Accesibilidad OK" else "Accesibilidad")
                        }
                        OutlinedButton(
                            onClick = onOpenNotificationSettings,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_open_notif_listener_button")
                        ) {
                            Text(if (deviceStatus.overlay.isNotificationListenerEnabled) "Notif. Listener OK" else "Notif. Listener")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onOpenOverlaySettings,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_open_overlay_button")
                        ) {
                            Text("Superposición")
                        }
                        OutlinedButton(
                            onClick = onOpenAppInfo,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_open_app_info_button")
                        ) {
                            Text("Ajustes de la app")
                        }
                    }
                }

                SettingsCard(title = "Guía y compatibilidad Freeform") {
                    Text(
                        text = "Skindows respeta el sistema Freeform nativo de Android y del fabricante, sin Xposed y sin root.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = { showCompatibilityDisclaimerDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_open_compatibility_disclaimer_button")
                    ) {
                        Text("⚠️ Advertencia importante de compatibilidad Freeform")
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onOpenWizard,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_open_wizard_button")
                        ) {
                            Text("Repetir asistente")
                        }
                        Button(
                            onClick = onOpenPractice,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_open_practice_button")
                        ) {
                            Text("Ventana práctica")
                        }
                    }
                }
            }
        }
    }

    if (showTeleportWarningDialog) {
        AlertDialog(
            onDismissRequest = { showTeleportWarningDialog = false },
            title = { Text("⚠️ Advertencia experimental") },
            text = {
                Text(
                    "El movimiento por teletransportación es una característica experimental.\n\n" +
                        "• Puede presentar incompatibilidades en ciertos fabricantes.\n" +
                        "• La ventana no se moverá continuamente hasta soltar.\n" +
                        "• Depende de la implementación del fabricante.\n\n" +
                        "¿Deseas activar esta función experimental bajo tu responsabilidad?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTeleportWarningDialog = false
                        onUpdateExperimentalTeleportDrag(true)
                    },
                    modifier = Modifier.testTag("dialog_confirm_teleport")
                ) {
                    Text("Sí, activar")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showTeleportWarningDialog = false },
                    modifier = Modifier.testTag("dialog_dismiss_teleport")
                ) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showCompatibilityDisclaimerDialog) {
        AlertDialog(
            onDismissRequest = { showCompatibilityDisclaimerDialog = false },
            title = { Text("⚠️ Advertencia de compatibilidad") },
            text = {
                Text(
                    "Algunos fabricantes limitan, restringen o deshabilitan oficialmente el funcionamiento de las ventanas Freeform.\n\n" +
                        "Riesgos potenciales:\n" +
                        "• Fallos al cerrar, minimizar o redimensionar.\n" +
                        "• Controles que dejan de responder.\n" +
                        "• Inestabilidad temporal de System UI en dispositivos no compatibles.\n\n" +
                        "Utiliza estas funciones bajo tu propia responsabilidad."
                )
            },
            confirmButton = {
                Button(
                    onClick = { showCompatibilityDisclaimerDialog = false },
                    modifier = Modifier.testTag("dialog_confirm_compatibility")
                ) {
                    Text("Entendido")
                }
            }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
