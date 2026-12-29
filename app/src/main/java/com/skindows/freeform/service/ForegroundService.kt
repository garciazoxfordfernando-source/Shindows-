package com.skindows.freeform.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.R
import com.skindows.freeform.core.SkindowsApplication
import com.skindows.freeform.utils.ServiceUtils

class ForegroundService : Service() {

    private var helper: FloatingServiceHelper? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ServiceUtils.isForegroundServiceActive = true
        helper = FloatingServiceHelper(this).also { it.start() }
        (application as? SkindowsApplication)?.logs?.logInfo(TAG, "ForegroundService iniciado.")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.fgs_channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }

        val pickerIntent = Intent(this, ForegroundService::class.java).apply {
            action = ACTION_OPEN_CONTROL_CENTER
        }
        val pickerPending = PendingIntent.getService(
            this,
            101,
            pickerIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val windowsIntent = Intent(this, ForegroundService::class.java).apply {
            action = ACTION_OPEN_CONTROL_CENTER
            putExtra(EXTRA_TAB, "WINDOWS")
        }
        val windowsPending = PendingIntent.getService(
            this,
            102,
            windowsIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_skindows_tile)
            .setContentTitle(getString(R.string.fgs_notification_title))
            .setContentText(getString(R.string.fgs_notification_text))
            .setContentIntent(pickerPending)
            .setOngoing(true)
            .addAction(R.drawable.ic_skindows_tile, getString(R.string.fgs_action_open_picker), pickerPending)
            .addAction(R.drawable.ic_skindows_tile, getString(R.string.fgs_action_recent_windows), windowsPending)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (intent?.action == ACTION_OPEN_CONTROL_CENTER) {
            helper?.openQuickPicker(tabKey = intent.getStringExtra(EXTRA_TAB))
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        ServiceUtils.isForegroundServiceActive = false
        helper?.stop()
        helper = null
        (application as? SkindowsApplication)?.logs?.logInfo(TAG, "ForegroundService detenido.")
    }

    companion object {
        private const val TAG = "ForegroundService"
        private const val CHANNEL_ID = "CHANNEL_ID_SKINDOWS_FOREGROUND"
        private const val NOTIFICATION_ID = 3101
        const val ACTION_OPEN_CONTROL_CENTER = "com.skindows.freeform.action.OPEN_CONTROL_CENTER"
        const val EXTRA_TAB = "extra_tab"
    }
}
