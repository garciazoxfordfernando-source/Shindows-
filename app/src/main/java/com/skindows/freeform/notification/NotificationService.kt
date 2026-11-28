package com.skindows.freeform.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.R
import com.skindows.freeform.core.SkindowsApplication
import com.skindows.freeform.utils.UserHandleCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class NotificationService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var notificationManager: NotificationManager

    @Volatile
    private var enabled = false

    @Volatile
    private var allowedPackages: Set<String> = emptySet()

    private var lastPostTime = 0L

    override fun onListenerConnected() {
        super.onListenerConnected()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val app = application as SkindowsApplication

        scope.launch {
            app.preferences.settingsFlow.collectLatest { settings ->
                enabled = settings.notifyFreeformEnabled
            }
        }
        scope.launch {
            app.profileRepository.notificationApps.collectLatest { list ->
                allowedPackages = list.map { it.packageName }.toSet()
            }
        }
        app.logs.logInfo(TAG, "NotificationListenerService conectado.")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (!enabled || sbn == null || sbn.packageName == packageName) return
        if (!allowedPackages.contains(sbn.packageName)) return
        if (!sbn.isClearable || sbn.postTime == lastPostTime) return

        forwardWithSkindowsAction(sbn)
        try {
            cancelNotification(sbn.key)
        } catch (_: Exception) {}
        lastPostTime = sbn.postTime
    }

    private fun forwardWithSkindowsAction(sbn: StatusBarNotification) {
        val notif = sbn.notification ?: return
        val extras = notif.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_freeform_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            )
            notificationManager.createNotificationChannel(channel)
        }

        val actionIntent = Intent(this, NotificationIntentService::class.java).apply {
            putExtra("packageName", sbn.packageName)
            putExtra("userId", UserHandleCompat.getUserId(sbn.user))
        }
        val pendingAction = PendingIntent.getService(
            this,
            sbn.packageName.hashCode(),
            actionIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val smallIcon: Icon = notif.smallIcon ?: Icon.createWithResource(this, R.drawable.ic_skindows_tile)
        val action = Notification.Action.Builder(
            smallIcon,
            getString(R.string.notif_open_in_skindows),
            pendingAction
        ).build()

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
            .setContentTitle(title)
            .setContentText(text)
            .setWhen(System.currentTimeMillis())
            .setSmallIcon(smallIcon)
            .setAutoCancel(true)
            .setContentIntent(notif.contentIntent)
            .addAction(action)

        try {
            notif.getLargeIcon()?.let { builder.setLargeIcon(it) }
        } catch (_: Exception) {}

        try {
            notificationManager.notify(sbn.packageName.hashCode(), builder.build())
        } catch (_: SecurityException) {}
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        scope.cancel()
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    companion object {
        private const val TAG = "NotificationService"
        private const val CHANNEL_ID = "CHANNEL_ID_SKINDOWS_NOTIFICATION"
    }
}
