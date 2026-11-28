package com.skindows.freeform.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.skindows.freeform.core.SkindowsApplication
import com.skindows.freeform.core.SkindowsSettings
import com.skindows.freeform.service.ForegroundService
import com.skindows.freeform.utils.ServiceUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BootBroadcastReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val app = context.applicationContext as? SkindowsApplication ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val settings = app.preferences.current()
                if (settings.serviceType == SkindowsSettings.SERVICE_FOREGROUND &&
                    Settings.canDrawOverlays(context)
                ) {
                    ServiceUtils.startForegroundServiceCompat(
                        context,
                        Intent(context, ForegroundService::class.java)
                    )
                    app.logs.logInfo("BootReceiver", "ForegroundService restaurado tras reinicio.")
                }
            } catch (t: Throwable) {
                app.logs.logError("BootReceiver", "No se pudo restaurar servicio tras boot", t)
            } finally {
                pending.finish()
            }
        }
    }
}
