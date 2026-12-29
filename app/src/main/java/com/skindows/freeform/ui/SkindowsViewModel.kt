package com.skindows.freeform.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.skindows.freeform.accessibility.KeepAliveService
import com.skindows.freeform.core.EdgeSide
import com.skindows.freeform.core.SkindowsApplication
import com.skindows.freeform.core.SkindowsSettings
import com.skindows.freeform.database.WindowProfileEntity
import com.skindows.freeform.diagnostics.DeviceStatus
import com.skindows.freeform.diagnostics.DiagnosticEntry
import com.skindows.freeform.launcher.LinkRouterActivity
import com.skindows.freeform.memory.ResourceSnapshot
import com.skindows.freeform.model.InstalledAppInfo
import com.skindows.freeform.overlay.FreeformStudyViewNew
import com.skindows.freeform.service.ForegroundService
import com.skindows.freeform.shizuku.ShizukuFreeformCapabilities
import com.skindows.freeform.shizuku.ShizukuState
import com.skindows.freeform.utils.PackageUtils
import com.skindows.freeform.utils.ServiceUtils
import com.skindows.freeform.window.LaunchOutcome
import com.skindows.freeform.window.WindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SkindowsViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as SkindowsApplication

    val settings: StateFlow<SkindowsSettings> = app.preferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SkindowsSettings())

    val shizukuState: StateFlow<ShizukuState> = app.shizukuManager.state
    val deviceStatus: StateFlow<DeviceStatus> = app.diagnosticManager.status
    val logEntries: StateFlow<List<DiagnosticEntry>> = app.diagnosticManager.logs.entries
    val windows: StateFlow<List<WindowState>> = app.windowRepository.windows
    val profiles: StateFlow<List<WindowProfileEntity>> = app.profileRepository.allProfiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _rawInstalledApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    private val _isLoadingApps = MutableStateFlow(true)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    val installedApps: StateFlow<List<InstalledAppInfo>> = combine(
        _rawInstalledApps,
        app.profileRepository.favoriteApps,
        app.profileRepository.notificationApps
    ) { apps, favs, notifs ->
        val favKeys = favs.map { "${it.packageName}:${it.userId}" }.toSet()
        val notifKeys = notifs.map { "${it.packageName}:${it.userId}" }.toSet()
        apps.map { item ->
            val key = "${item.packageName}:${item.userId}"
            item.copy(
                isFavorite = favKeys.contains(key),
                isNotificationForwarding = notifKeys.contains(key)
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _resources = MutableStateFlow(app.resourceMonitor.capture())
    val resources: StateFlow<ResourceSnapshot> = _resources.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var activePracticeWindow: FreeformStudyViewNew? = null

    init {
        loadApps()
        viewModelScope.launch {
            while (isActive) {
                _resources.value = app.resourceMonitor.capture()
                delay(2_500L)
            }
        }
    }

    fun loadApps() {
        viewModelScope.launch {
            _isLoadingApps.value = true
            val list = withContext(Dispatchers.IO) { PackageUtils.loadInstalledApps(app) }
            _rawInstalledApps.value = list
            _isLoadingApps.value = false
        }
    }

    fun refreshDiagnostics() {
        app.shizukuManager.refreshState()
        viewModelScope.launch {
            if (app.shizukuManager.state.value.isControlServiceReady) {
                val caps = app.shizukuWindowBridge.probeCapabilities()
                app.deviceCapabilities.updateShizukuCapabilities(caps)
            } else {
                app.deviceCapabilities.updateShizukuCapabilities(ShizukuFreeformCapabilities())
            }
            app.diagnosticManager.refresh()
            _resources.value = app.resourceMonitor.capture()
        }
    }

    fun requestShizukuPermission() {
        val ok = app.shizukuManager.requestPermission()
        if (!ok) {
            emitMessage("Inicia Shizuku o Sui en tu dispositivo y vuelve a intentarlo.")
        }
        refreshDiagnostics()
    }

    fun reconnectShizuku() {
        app.shizukuManager.reconnect()
        refreshDiagnostics()
    }

    fun launchApp(appInfo: InstalledAppInfo) {
        viewModelScope.launch {
            when (val outcome = app.freeformLauncher.launchApp(
                packageName = appInfo.packageName,
                activityName = appInfo.activityName,
                userId = appInfo.userId
            )) {
                is LaunchOutcome.WindowOpened -> {
                    val note = if (outcome.taskId > 0) {
                        "Freeform abierto (tarea #${outcome.taskId}): ${appInfo.label}"
                    } else {
                        "Freeform abierto: ${appInfo.label}"
                    }
                    emitMessage(note)
                }
                is LaunchOutcome.LaunchedExternally -> {
                    emitMessage(outcome.note ?: "Iniciado en Freeform nativo: ${appInfo.label}")
                }
                is LaunchOutcome.Failed -> {
                    emitMessage(outcome.reason)
                }
            }
            refreshDiagnostics()
        }
    }

    fun toggleFavorite(appInfo: InstalledAppInfo) {
        viewModelScope.launch(Dispatchers.IO) {
            app.profileRepository.toggleFavorite(
                packageName = appInfo.packageName,
                userId = appInfo.userId,
                isFavorite = !appInfo.isFavorite
            )
        }
    }

    fun toggleNotificationForwarding(appInfo: InstalledAppInfo) {
        viewModelScope.launch(Dispatchers.IO) {
            app.profileRepository.setNotificationForwarding(
                packageName = appInfo.packageName,
                userId = appInfo.userId,
                enabled = !appInfo.isNotificationForwarding
            )
        }
    }

    fun saveProfile(profile: WindowProfileEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            app.profileRepository.saveProfile(profile)
            emitMessage("Tamaño inicial guardado para ${profile.packageName}")
        }
    }

    fun deleteProfile(packageName: String, userId: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            app.profileRepository.deleteProfile(packageName, userId)
            emitMessage("Perfil eliminado")
        }
    }

    fun pinAppShortcut(appInfo: InstalledAppInfo) {
        val ok = app.appShortcutManager.pinAppShortcut(
            packageName = appInfo.packageName,
            activityName = appInfo.activityName,
            label = appInfo.label,
            userId = appInfo.userId,
            iconDrawable = appInfo.icon
        )
        emitMessage(
            if (ok) "Solicitud de acceso directo enviada al launcher."
            else "Tu launcher actual no admite accesos directos fijados."
        )
    }

    fun bringWindowToFront(windowId: String) = app.windowActionHandler.bringToFront(windowId)
    fun minimizeWindow(windowId: String) = app.windowActionHandler.minimize(windowId)
    fun restoreWindow(windowId: String) = app.windowActionHandler.restore(windowId)
    fun detachOverlay(windowId: String) = app.windowActionHandler.detachOverlay(windowId)
    fun minimizeAllWindows() = app.windowActionHandler.minimizeAll()
    fun restoreAllWindows() = app.windowActionHandler.restoreAll()

    fun startForegroundEngine() {
        ServiceUtils.startForegroundServiceCompat(app, Intent(app, ForegroundService::class.java))
        refreshDiagnostics()
        emitMessage("Servicio en primer plano iniciado.")
    }

    fun stopForegroundEngine() {
        app.stopService(Intent(app, ForegroundService::class.java))
        refreshDiagnostics()
        emitMessage("Servicio en primer plano detenido.")
    }

    fun openFloatingControlCenter(tabKey: String? = null) {
        if (!Settings.canDrawOverlays(app)) {
            emitMessage("Concede primero el permiso de superposición para usar el menú flotante.")
            openOverlaySettings()
            return
        }
        if (KeepAliveService.isConnected.value || ServiceUtils.isForegroundServiceActive) {
            app.requestOpenControlCenter(tabKey)
        } else {
            val intent = Intent(app, ForegroundService::class.java).apply {
                action = ForegroundService.ACTION_OPEN_CONTROL_CENTER
                if (!tabKey.isNullOrBlank()) {
                    putExtra(ForegroundService.EXTRA_TAB, tabKey)
                }
            }
            ServiceUtils.startForegroundServiceCompat(app, intent)
        }
        refreshDiagnostics()
        emitMessage("Centro de control flotante abierto.")
    }

    fun openPracticeWindow() {
        if (!Settings.canDrawOverlays(app)) {
            emitMessage("Concede primero el permiso de superposición.")
            openOverlaySettings()
            return
        }
        activePracticeWindow?.destroy()
        activePracticeWindow = FreeformStudyViewNew(
            context = app,
            wmController = app.wmController,
            boundsHelper = app.boundsHelper,
            onCompleted = {
                emitMessage("¡Práctica completada! Ya dominas la barra de arrastre y las burbujas.")
            }
        ).also { it.showWindow() }
    }

    fun setWizardCompleted(completed: Boolean) {
        viewModelScope.launch {
            app.preferences.setWizardCompleted(completed)
        }
    }

    fun updateServiceType(type: Int) {
        viewModelScope.launch { app.preferences.setServiceType(type) }
    }

    fun updateShowFloatingButton(show: Boolean) {
        viewModelScope.launch { app.preferences.setShowFloatingButton(show) }
    }

    fun updateShowTopDragBar(show: Boolean) {
        viewModelScope.launch { app.preferences.setShowTopDragBar(show) }
    }

    fun updateBubbleEnabled(enabled: Boolean) {
        viewModelScope.launch { app.preferences.setBubbleEnabled(enabled) }
    }

    fun updateBubbleSizeDp(sizeDp: Int) {
        viewModelScope.launch { app.preferences.setBubbleSizeDp(sizeDp) }
    }

    fun updateEdgeGestureEnabled(enabled: Boolean) {
        viewModelScope.launch { app.preferences.setEdgeGestureEnabled(enabled) }
    }

    fun updateEdgeGestureSide(side: EdgeSide) {
        viewModelScope.launch { app.preferences.setEdgeGestureSide(side) }
    }

    fun updateEdgeGestureThicknessDp(dp: Int) {
        viewModelScope.launch { app.preferences.setEdgeGestureThicknessDp(dp) }
    }

    fun updateEdgeGestureHeightPercent(pct: Int) {
        viewModelScope.launch { app.preferences.setEdgeGestureHeightPercent(pct) }
    }

    fun updateEdgeGestureSensitivity(value: Float) {
        viewModelScope.launch { app.preferences.setEdgeGestureSensitivity(value) }
    }

    fun updateHideControlsInFullscreen(hide: Boolean) {
        viewModelScope.launch { app.preferences.setHideControlsInFullscreen(hide) }
    }

    fun updateNotifyFreeformEnabled(enabled: Boolean) {
        viewModelScope.launch { app.preferences.setNotifyFreeformEnabled(enabled) }
    }

    fun updateLinkRouterEnabled(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setLinkRouterEnabled(enabled)
            LinkRouterActivity.setComponentEnabled(app, enabled)
            emitMessage(
                if (enabled) "Enrutador de enlaces activado para HTTP/HTTPS."
                else "Enrutador de enlaces desactivado."
            )
        }
    }

    fun updateExperimentalTeleportDragEnabled(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setExperimentalTeleportDragEnabled(enabled)
            emitMessage(
                if (enabled) "Movimiento experimental por teletransportación activado."
                else "Movimiento convencional de ventana activado."
            )
        }
    }

    fun clearLogs() {
        app.logs.clear()
        emitMessage("Registros locales limpiados.")
    }

    fun exportLogsText(): String = app.logs.exportText()

    fun openOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${app.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        safeStartActivity(intent)
    }

    fun openAccessibilitySettings() {
        safeStartActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openNotificationListenerSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        } else {
            Intent(Settings.ACTION_SETTINGS)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        safeStartActivity(intent)
    }

    fun openShizukuAppOrStore() {
        val launchIntent = app.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        if (launchIntent != null) {
            safeStartActivity(launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else {
            val web = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://shizuku.rikka.app/")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            safeStartActivity(web)
        }
    }

    fun openAppInfoSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${app.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        safeStartActivity(intent)
    }

    private fun safeStartActivity(intent: Intent) {
        try {
            app.startActivity(intent)
        } catch (t: Throwable) {
            app.logs.logError("SkindowsViewModel", "No se pudo abrir pantalla del sistema", t)
            emitMessage("No se pudo abrir la pantalla de ajustes del sistema.")
        }
    }

    private fun emitMessage(message: String) {
        _messages.tryEmit(message)
    }

    override fun onCleared() {
        activePracticeWindow?.destroy()
        activePracticeWindow = null
        super.onCleared()
    }
}
