package com.skindows.freeform.core

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.skindows.freeform.accessibility.KeepAliveService
import com.skindows.freeform.diagnostics.AccessibilityDiagnostic
import com.skindows.freeform.diagnostics.CapabilityLevel
import com.skindows.freeform.diagnostics.DeviceStatus
import com.skindows.freeform.diagnostics.OverlayDiagnostic
import com.skindows.freeform.diagnostics.ShizukuDiagnostic
import com.skindows.freeform.notification.NotificationService
import com.skindows.freeform.service.ForegroundService
import com.skindows.freeform.shizuku.ShizukuFreeformCapabilities
import com.skindows.freeform.shizuku.ShizukuManager
import com.skindows.freeform.utils.ServiceUtils

enum class WindowLaunchMode {
    SHIZUKU_FREEFORM,
    NATIVE_FREEFORM,
    UNAVAILABLE
}

class DeviceCapabilities(
    private val context: Context,
    private val shizukuManager: ShizukuManager
) {
    @Volatile
    private var lastShizukuCapabilities: ShizukuFreeformCapabilities = ShizukuFreeformCapabilities()

    fun updateShizukuCapabilities(capabilities: ShizukuFreeformCapabilities) {
        lastShizukuCapabilities = capabilities
    }

    fun hasSystemFreeformFeature(): Boolean {
        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)
    }

    fun hasFreeformSettingsFlag(): Boolean {
        return try {
            Settings.Global.getInt(context.contentResolver, "enable_freeform_support", 0) == 1
        } catch (_: Exception) {
            false
        }
    }

    fun isForceResizableActivitiesEnabled(): Boolean {
        return try {
            Settings.Global.getInt(context.contentResolver, "force_resizable_activities", 0) == 1
        } catch (_: Exception) {
            false
        }
    }

    fun hasNativeFreeformFeature(): Boolean {
        return hasSystemFreeformFeature() || hasFreeformSettingsFlag()
    }

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun isAccessibilityEnabledInSettings(): Boolean {
        val expected = ComponentName(context, KeepAliveService::class.java).flattenToString()
        val enabled = try {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
        } catch (_: Exception) {
            ""
        }
        return enabled.split(':').any {
            it.equals(expected, ignoreCase = true) ||
                it.endsWith("/${KeepAliveService::class.java.name}", ignoreCase = true)
        }
    }

    fun isNotificationListenerEnabled(): Boolean {
        val expected = ComponentName(context, NotificationService::class.java).flattenToString()
        val enabled = try {
            Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ).orEmpty()
        } catch (_: Exception) {
            ""
        }
        return enabled.split(':').any {
            it.equals(expected, ignoreCase = true) ||
                it.endsWith("/${NotificationService::class.java.name}", ignoreCase = true)
        }
    }

    fun determineRecommendedLaunchMode(): WindowLaunchMode {
        val shizukuState = shizukuManager.state.value
        return when {
            shizukuState.isControlServiceReady -> WindowLaunchMode.SHIZUKU_FREEFORM
            hasNativeFreeformFeature() || Build.VERSION.SDK_INT >= Build.VERSION_CODES.N ->
                WindowLaunchMode.NATIVE_FREEFORM
            else -> WindowLaunchMode.UNAVAILABLE
        }
    }

    fun inspect(): DeviceStatus {
        val shizukuState = shizukuManager.state.value
        val canOverlay = canDrawOverlays()
        val systemFreeform = hasSystemFreeformFeature()
        val flagFreeform = hasFreeformSettingsFlag()
        val forceResizable = isForceResizableActivitiesEnabled()
        val launchMode = determineRecommendedLaunchMode()
        val shizukuCaps = if (shizukuState.isControlServiceReady) {
            lastShizukuCapabilities.copy(isBound = true)
        } else {
            ShizukuFreeformCapabilities()
        }

        val nativeFreeformLevel = when {
            shizukuState.isControlServiceReady && (systemFreeform || flagFreeform) -> CapabilityLevel.AVAILABLE
            shizukuState.isControlServiceReady || systemFreeform || flagFreeform -> CapabilityLevel.PARTIAL
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.N -> CapabilityLevel.PARTIAL
            else -> CapabilityLevel.UNAVAILABLE
        }

        val dragBarSyncLevel = when {
            shizukuState.isControlServiceReady && canOverlay &&
                (!shizukuCaps.isBound || (shizukuCaps.canReadTasks && shizukuCaps.canMoveOrResizeTask)) ->
                CapabilityLevel.AVAILABLE
            canOverlay && shizukuState.isControlServiceReady -> CapabilityLevel.PARTIAL
            canOverlay && (systemFreeform || flagFreeform) -> CapabilityLevel.PARTIAL
            else -> CapabilityLevel.UNAVAILABLE
        }

        val summary = when (launchMode) {
            WindowLaunchMode.SHIZUKU_FREEFORM -> {
                if (canOverlay) {
                    "Modo completo: Freeform nativo de Android/OEM + Shizuku para barra superior vinculada y recuperación de tareas."
                } else {
                    "Freeform vía Shizuku activo; concede superposición para usar la barra de arrastre y burbujas."
                }
            }
            WindowLaunchMode.NATIVE_FREEFORM -> {
                if (systemFreeform || flagFreeform) {
                    "Freeform nativo detectado sin Shizuku: Android gestiona ventanas, pero la barra vinculada y la recuperación por taskId requieren Shizuku."
                } else {
                    "Intent de Freeform nativo disponible, aunque el sistema no reporta Freeform habilitado (activa 'Habilitar ventanas libres' en Opciones de desarrollador o conecta Shizuku)."
                }
            }
            WindowLaunchMode.UNAVAILABLE ->
                "Este dispositivo no soporta ventanas Freeform en esta versión de Android."
        }

        val manufacturer = Build.MANUFACTURER.orEmpty()
        val oemNotes = buildOemCompatibilityNote(
            manufacturer = manufacturer,
            apiLevel = Build.VERSION.SDK_INT,
            systemFreeform = systemFreeform,
            flagFreeform = flagFreeform,
            forceResizable = forceResizable
        )

        return DeviceStatus(
            androidVersionName = Build.VERSION.RELEASE ?: "Desconocida",
            apiLevel = Build.VERSION.SDK_INT,
            manufacturer = manufacturer.ifBlank { "Desconocido" },
            model = Build.MODEL ?: "Desconocido",
            skindowsVersionName = BuildConfig.VERSION_NAME,
            skindowsVersionCode = BuildConfig.VERSION_CODE,
            hasSystemFreeformFeature = systemFreeform,
            hasFreeformSettingsFlag = flagFreeform,
            forceResizableActivitiesEnabled = forceResizable,
            recommendedLaunchMode = launchMode,
            shizuku = ShizukuDiagnostic(
                isInstalledOrAvailable = shizukuState.isShizukuAvailable,
                isSuiProvider = shizukuState.isSui,
                isBinderAlive = shizukuState.isBinderAlive,
                isPermissionGranted = shizukuState.isPermissionGranted,
                isControlServiceBound = shizukuState.isControlServiceReady,
                lastError = shizukuState.lastError
            ),
            shizukuCapabilities = shizukuCaps,
            accessibility = AccessibilityDiagnostic(
                isEnabledInSettings = isAccessibilityEnabledInSettings(),
                isServiceConnected = KeepAliveService.isConnected.value,
                isFullscreenHidingActive = KeepAliveService.isFullscreenHidden.value,
                currentForegroundPackage = KeepAliveService.currentForegroundPackage.value
            ),
            overlay = OverlayDiagnostic(
                canDrawOverlays = canOverlay,
                isForegroundServiceRunning = ServiceUtils.isServiceRunning(context, ForegroundService::class.java),
                isNotificationPermissionGranted = hasNotificationPermission(),
                isNotificationListenerEnabled = isNotificationListenerEnabled()
            ),
            nativeFreeformLevel = nativeFreeformLevel,
            dragBarSyncLevel = dragBarSyncLevel,
            windowEngineSummary = summary,
            oemNotes = oemNotes
        )
    }

    internal fun buildOemCompatibilityNote(
        manufacturer: String,
        apiLevel: Int,
        systemFreeform: Boolean,
        flagFreeform: Boolean,
        forceResizable: Boolean
    ): String {
        val m = manufacturer.lowercase()
        val baseNote = when {
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") ->
                "MIUI / HyperOS: conserva los controles nativos del sistema. Activa 'Mostrar ventanas emergentes' y 'Depuración USB (Ajustes de seguridad)' para mover tareas Freeform con Shizuku."
            m.contains("samsung") ->
                "Samsung OneUI: compatible con Multi-Window y Freeform nativo. OneUI añade su propio encabezado nativo y puede fijar ventanas emergentes sobre Inicio si no existe moveTaskToBack."
            m.contains("oppo") || m.contains("realme") || m.contains("oneplus") ->
                "ColorOS / OxygenOS: usa ventanas flexibles nativas del fabricante; habilita 'Desactivar supervisión de permisos' en desarrollador si Shizuku restringe resizeTask."
            apiLevel >= 34 ->
                "Android 14–16 (API $apiLevel): el sistema aplica desktop/freeform windowing nativo con controles propios del sistema y restricciones en moveTaskToBack directo desde shell."
            else ->
                "Android ${Build.VERSION.RELEASE} (API $apiLevel): Freeform nativo de AOSP."
        }
        val devFlags = buildString {
            append(" Freeform sistema=")
            append(if (systemFreeform) "Sí" else "No")
            append(", flag developer=")
            append(if (flagFreeform) "Activado" else "Desactivado")
            append(", forzar redimensionables=")
            append(if (forceResizable) "Activado" else "No")
            append(".")
        }
        return baseNote + devFlags
    }
}
