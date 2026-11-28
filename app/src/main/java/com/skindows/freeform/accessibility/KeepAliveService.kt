package com.skindows.freeform.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.skindows.freeform.core.SkindowsApplication
import com.skindows.freeform.core.SkindowsSettings
import com.skindows.freeform.service.FloatingServiceHelper
import com.skindows.freeform.service.ForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class KeepAliveService : AccessibilityService() {

    private var helper: FloatingServiceHelper? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var hideInFullscreenEnabled = true

    private val observer = AccessibilityWindowObserver(FullscreenDetector()) { pkg, isFullscreen ->
        _currentForegroundPackage.value = pkg
        val shouldHide = hideInFullscreenEnabled && isFullscreen
        _isFullscreenHidden.value = shouldHide
        helper?.setFullscreenHidden(shouldHide)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        _isConnected.value = true
        val app = application as SkindowsApplication
        app.logs.logInfo(TAG, "AccessibilityService conectado.")

        stopService(Intent(this, ForegroundService::class.java))

        serviceScope.launch {
            app.preferences.setServiceType(SkindowsSettings.SERVICE_ACCESSIBILITY)
            app.preferences.settingsFlow.collectLatest { settings ->
                hideInFullscreenEnabled = settings.hideControlsInFullscreen
                if (!hideInFullscreenEnabled && _isFullscreenHidden.value) {
                    _isFullscreenHidden.value = false
                    helper?.setFullscreenHidden(false)
                }
            }
        }

        helper = FloatingServiceHelper(this).also { it.start() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            observer.onWindowStateChanged(
                packageName = event.packageName?.toString(),
                className = event.className?.toString(),
                ownPackageName = packageName
            )
        }
    }

    override fun onInterrupt() {
        (application as? SkindowsApplication)?.logs?.logWarn(TAG, "AccessibilityService interrumpido.")
    }

    override fun onDestroy() {
        super.onDestroy()
        _isConnected.value = false
        _isFullscreenHidden.value = false
        helper?.stop()
        helper = null
        serviceScope.cancel()
        (application as? SkindowsApplication)?.logs?.logInfo(TAG, "AccessibilityService destruido.")
    }

    companion object {
        private const val TAG = "KeepAliveService"

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _isFullscreenHidden = MutableStateFlow(false)
        val isFullscreenHidden: StateFlow<Boolean> = _isFullscreenHidden.asStateFlow()

        private val _currentForegroundPackage = MutableStateFlow<String?>(null)
        val currentForegroundPackage: StateFlow<String?> = _currentForegroundPackage.asStateFlow()
    }
}
