package com.skindows.freeform.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.skindows.freeform.accessibility.EdgeGestureController
import com.skindows.freeform.accessibility.GestureConfiguration
import com.skindows.freeform.core.EdgeSide
import com.skindows.freeform.core.SkindowsApplication
import com.skindows.freeform.core.SkindowsSettings
import com.skindows.freeform.overlay.ChooseAppFloatingView
import com.skindows.freeform.receiver.StartFreeformReceiver
import com.skindows.freeform.ui.floating.FloatingActivity
import com.skindows.freeform.utils.PackageUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

class FloatingServiceHelper(
    private val service: Service
) {
    private val app = service.application as SkindowsApplication
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var isStarted = false
    private var settingsJob: Job? = null
    private var controlCenterJob: Job? = null
    private var receiverRegistered = false
    private var displayListenerRegistered = false

    private val startFreeformReceiver = StartFreeformReceiver()
    private val displayManager = service.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private var lastOrientation = service.resources.configuration.orientation

    private var floatingTriggerView: TextView? = null
    private var floatingTriggerParams: WindowManager.LayoutParams? = null
    private var currentSettings = SkindowsSettings()
    private var isTemporarilyHidden = false

    private val chooseAppFloatingView = ChooseAppFloatingView(
        context = service,
        wmController = app.wmController,
        profileRepository = app.profileRepository,
        windowRepository = app.windowRepository,
        windowActionHandler = app.windowActionHandler,
        freeformLauncher = app.freeformLauncher,
        preferences = app.preferences,
        windowCoordinator = app.windowCoordinator,
        deviceCapabilities = app.deviceCapabilities,
        shizukuManager = app.shizukuManager,
        logs = app.logs,
        onDismissed = { syncTriggerVisibility() }
    )

    private val edgeGestureController = EdgeGestureController(
        context = service,
        wmController = app.wmController,
        scope = scope,
        onQuickSwipe = { fromLeft ->
            if (Settings.canDrawOverlays(service)) {
                chooseAppFloatingView.show(sideLeft = fromLeft)
            }
        },
        onSwipeAndHold = {
            scope.launch {
                val pkg = currentSettings.lastLaunchedPackage
                val act = currentSettings.lastLaunchedActivity
                val userId = currentSettings.lastLaunchedUserId
                if (pkg.isNotBlank() && PackageUtils.isAppInstalled(service, pkg, userId)) {
                    app.freeformLauncher.launchApp(pkg, act.ifBlank { null }, userId)
                } else {
                    service.startActivity(
                        Intent(service, FloatingActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
            }
        }
    )

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            val newOrientation = service.resources.configuration.orientation
            if (newOrientation != lastOrientation) {
                lastOrientation = newOrientation
                app.windowLifecycleManager.onScreenConfigurationChanged()
                syncTriggerVisibility()
            }
        }
    }

    fun start() {
        if (isStarted) return
        isStarted = true

        val filter = IntentFilter(StartFreeformReceiver.ACTION_START_FREEFORM)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.RECEIVER_EXPORTED
        } else {
            0
        }
        ContextCompat.registerReceiver(service, startFreeformReceiver, filter, flags)
        receiverRegistered = true

        displayManager.registerDisplayListener(displayListener, null)
        displayListenerRegistered = true

        var restoredInitialOverlay = false
        settingsJob = scope.launch {
            app.preferences.settingsFlow.collectLatest { settings ->
                currentSettings = settings
                val canDraw = Settings.canDrawOverlays(service)
                edgeGestureController.applyConfiguration(
                    GestureConfiguration(
                        enabled = settings.edgeGestureEnabled && canDraw,
                        side = settings.edgeGestureSide,
                        thicknessDp = settings.edgeGestureThicknessDp,
                        heightPercent = settings.edgeGestureHeightPercent,
                        sensitivity = settings.edgeGestureSensitivity
                    )
                )
                if (!canDraw && chooseAppFloatingView.isShowing) {
                    chooseAppFloatingView.dismiss(userRequested = true)
                } else if (!restoredInitialOverlay) {
                    restoredInitialOverlay = true
                    if (settings.controlCenterActive && canDraw && !isTemporarilyHidden) {
                        chooseAppFloatingView.show(
                            sideLeft = settings.edgeGestureSide != EdgeSide.RIGHT,
                            initialTabKey = settings.lastControlTab
                        )
                    }
                }
                syncTriggerVisibility()
            }
        }
        controlCenterJob = scope.launch {
            app.controlCenterRequests.collect { tabKey ->
                openQuickPicker(tabKey = tabKey)
            }
        }
        app.logs.logInfo(TAG, "FloatingServiceHelper iniciado.")
    }

    fun setFullscreenHidden(hidden: Boolean) {
        if (isTemporarilyHidden == hidden) return
        isTemporarilyHidden = hidden
        floatingTriggerView?.visibility = if (hidden) View.GONE else View.VISIBLE
        edgeGestureController.setTemporarilyHidden(hidden)
        chooseAppFloatingView.setTemporarilyHidden(hidden)
        app.bubbleManager.setTemporarilyHidden(hidden)
        app.windowLifecycleManager.setFullscreenHidden(hidden)
    }

    fun openQuickPicker(
        sideLeft: Boolean = currentSettings.edgeGestureSide != EdgeSide.RIGHT,
        tabKey: String? = null
    ) {
        if (Settings.canDrawOverlays(service)) {
            chooseAppFloatingView.show(sideLeft = sideLeft, initialTabKey = tabKey)
        }
    }

    private fun syncTriggerVisibility() {
        val shouldShow = currentSettings.showFloatingButton && Settings.canDrawOverlays(service) && !isTemporarilyHidden
        if (shouldShow) {
            showFloatingTrigger()
        } else {
            removeFloatingTrigger()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showFloatingTrigger() {
        if (floatingTriggerView?.isAttachedToWindow == true) {
            floatingTriggerView?.alpha = currentSettings.floatingButtonAlpha
            return
        }
        val density = service.resources.displayMetrics.density
        val touchSlop = ViewConfiguration.get(service).scaledTouchSlop

        val button = TextView(service).apply {
            text = "SK"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            gravity = Gravity.CENTER
            alpha = currentSettings.floatingButtonAlpha
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E61E3A8A"))
                setStroke((1.5f * density).roundToInt(), Color.parseColor("#38BDF8"))
            }
            elevation = 8 * density
            contentDescription = "Botón flotante de Skindows"
        }

        val sizePx = (44 * density).roundToInt()
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            app.wmController.overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER_VERTICAL or if (currentSettings.floatingPositionSide <= 0) Gravity.START else Gravity.END
            x = (6 * density).roundToInt()
            y = 0
        }

        var downY = 0f
        var startY = 0
        var dragged = false

        button.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    startY = params.y
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.rawY - downY
                    if (abs(dy) > touchSlop) {
                        dragged = true
                        val maxY = service.resources.displayMetrics.heightPixels / 2 - sizePx
                        params.y = (startY + dy).roundToInt().coerceIn(-maxY, maxY)
                        app.wmController.updateOverlayView(button, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragged) {
                        openQuickPicker()
                    }
                    true
                }
                else -> false
            }
        }

        if (app.wmController.addOverlayView(button, params)) {
            floatingTriggerView = button
            floatingTriggerParams = params
        }
    }

    private fun removeFloatingTrigger() {
        floatingTriggerView?.let { app.wmController.removeOverlayView(it) }
        floatingTriggerView = null
        floatingTriggerParams = null
    }

    fun stop() {
        if (!isStarted) return
        isStarted = false

        settingsJob?.cancel()
        controlCenterJob?.cancel()
        controlCenterJob = null
        if (receiverRegistered) {
            try {
                service.unregisterReceiver(startFreeformReceiver)
            } catch (_: Exception) {}
            receiverRegistered = false
        }
        if (displayListenerRegistered) {
            try {
                displayManager.unregisterDisplayListener(displayListener)
            } catch (_: Exception) {}
            displayListenerRegistered = false
        }
        removeFloatingTrigger()
        edgeGestureController.destroy()
        chooseAppFloatingView.destroy()
        app.bubbleManager.removeAll()
        app.windowLifecycleManager.onServiceStopping()
        scope.cancel()
        app.logs.logInfo(TAG, "FloatingServiceHelper detenido y overlays limpiados.")
    }

    companion object {
        private const val TAG = "FloatingServiceHelper"
    }
}
