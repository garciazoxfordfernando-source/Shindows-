package com.skindows.freeform.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.skindows.freeform.core.SkindowsApplication

class WindowActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext as? SkindowsApplication ?: return
        when (intent?.action) {
            ACTION_MINIMIZE_ALL -> app.windowActionHandler.minimizeAll()
            ACTION_RESTORE_ALL -> app.windowActionHandler.restoreAll()
        }
    }

    companion object {
        const val ACTION_MINIMIZE_ALL = "com.skindows.freeform.action.MINIMIZE_ALL"
        const val ACTION_RESTORE_ALL = "com.skindows.freeform.action.RESTORE_ALL"
    }
}
