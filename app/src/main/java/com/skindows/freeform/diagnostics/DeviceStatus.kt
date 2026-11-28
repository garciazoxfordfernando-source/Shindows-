package com.skindows.freeform.diagnostics

import com.skindows.freeform.core.WindowLaunchMode
import com.skindows.freeform.shizuku.ShizukuFreeformCapabilities

enum class CapabilityLevel {
    AVAILABLE,
    PARTIAL,
    UNAVAILABLE
}

data class ShizukuDiagnostic(
    val isInstalledOrAvailable: Boolean,
    val isSuiProvider: Boolean,
    val isBinderAlive: Boolean,
    val isPermissionGranted: Boolean,
    val isControlServiceBound: Boolean,
    val lastError: String? = null
)

data class AccessibilityDiagnostic(
    val isEnabledInSettings: Boolean,
    val isServiceConnected: Boolean,
    val isFullscreenHidingActive: Boolean,
    val currentForegroundPackage: String? = null
)

data class OverlayDiagnostic(
    val canDrawOverlays: Boolean,
    val isForegroundServiceRunning: Boolean,
    val isNotificationPermissionGranted: Boolean,
    val isNotificationListenerEnabled: Boolean
)

data class DeviceStatus(
    val androidVersionName: String,
    val apiLevel: Int,
    val manufacturer: String,
    val model: String,
    val skindowsVersionName: String,
    val skindowsVersionCode: Int,
    val hasSystemFreeformFeature: Boolean,
    val hasFreeformSettingsFlag: Boolean,
    val forceResizableActivitiesEnabled: Boolean,
    val recommendedLaunchMode: WindowLaunchMode,
    val shizuku: ShizukuDiagnostic,
    val shizukuCapabilities: ShizukuFreeformCapabilities,
    val accessibility: AccessibilityDiagnostic,
    val overlay: OverlayDiagnostic,
    val nativeFreeformLevel: CapabilityLevel,
    val dragBarSyncLevel: CapabilityLevel,
    val windowEngineSummary: String,
    val oemNotes: String,
    val checkedAtMillis: Long = System.currentTimeMillis()
)
