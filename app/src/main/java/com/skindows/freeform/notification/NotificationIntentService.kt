package com.skindows.freeform.notification

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import com.skindows.freeform.core.SkindowsApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class NotificationIntentService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val targetPackage = intent?.getStringExtra("packageName")?.trim()
        val targetUserId = (intent?.getIntExtra("userId", 0) ?: 0).coerceAtLeast(0)
        if (targetPackage.isNullOrBlank() || !PACKAGE_REGEX.matches(targetPackage)) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val app = application as SkindowsApplication
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(targetPackage.hashCode())

        scope.launch {
            app.shizukuWindowBridge.collapseStatusBar()
            app.freeformLauncher.launchApp(packageName = targetPackage, userId = targetUserId)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    companion object {
        private val PACKAGE_REGEX = Regex("^[A-Za-z0-9._]+$")
    }
}
