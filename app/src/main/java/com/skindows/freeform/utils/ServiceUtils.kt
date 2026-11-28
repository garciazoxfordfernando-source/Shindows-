package com.skindows.freeform.utils

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build

object ServiceUtils {
    @Volatile
    var isForegroundServiceActive: Boolean = false

    @Suppress("DEPRECATION")
    fun isServiceRunning(context: Context, serviceClass: Class<*>): Boolean {
        if (serviceClass.simpleName == "ForegroundService" && isForegroundServiceActive) {
            return true
        }
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        return try {
            am.getRunningServices(100).any {
                it.service.className == serviceClass.name
            }
        } catch (_: Exception) {
            false
        }
    }

    fun startForegroundServiceCompat(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }
}
