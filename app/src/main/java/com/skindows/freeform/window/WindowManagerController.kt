package com.skindows.freeform.window

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import com.skindows.freeform.diagnostics.LocalLogRepository

class WindowManagerController(
    context: Context,
    private val logs: LocalLogRepository
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    fun overlayType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    fun addOverlayView(view: View, params: WindowManager.LayoutParams): Boolean {
        if (!Settings.canDrawOverlays(view.context)) {
            logs.logWarn(TAG, "Permiso SYSTEM_ALERT_WINDOW denegado; no se puede añadir overlay.")
            return false
        }
        if (view.isAttachedToWindow) return true
        return try {
            windowManager.addView(view, params)
            true
        } catch (t: Throwable) {
            logs.logError(TAG, "Error en WindowManager.addView", t)
            false
        }
    }

    fun updateOverlayView(view: View, params: WindowManager.LayoutParams): Boolean {
        if (!view.isAttachedToWindow) return false
        return try {
            windowManager.updateViewLayout(view, params)
            true
        } catch (t: Throwable) {
            logs.logError(TAG, "Error en WindowManager.updateViewLayout", t)
            false
        }
    }

    fun removeOverlayView(view: View): Boolean {
        if (!view.isAttachedToWindow) return false
        return try {
            windowManager.removeViewImmediate(view)
            true
        } catch (t: Throwable) {
            logs.logWarn(TAG, "No se pudo retirar overlay", t.message)
            false
        }
    }
}
private const val TAG = "WindowManagerController"
