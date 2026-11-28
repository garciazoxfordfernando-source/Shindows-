package com.skindows.freeform.shizuku

import android.content.ComponentName
import android.content.ServiceConnection
import android.os.IBinder
import com.example.BuildConfig
import com.skindows.freeform.IControlService
import rikka.shizuku.Shizuku

class ShizukuServiceConnection(
    private val onConnected: (IControlService, Boolean) -> Unit,
    private val onDisconnected: (String?) -> Unit
) : ServiceConnection {

    fun createUserServiceArgs(): Shizuku.UserServiceArgs {
        return Shizuku.UserServiceArgs(
            ComponentName(BuildConfig.APPLICATION_ID, ControlService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("skindows_ctrl")
            .tag("skindows_control_service")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
        if (service == null) {
            onDisconnected("El Binder de ControlService llegó nulo.")
            return
        }
        val control = IControlService.Stub.asInterface(service)
        if (control == null) {
            onDisconnected("No se pudo obtener IControlService.")
            return
        }
        try {
            val initialized = control.init()
            onConnected(control, initialized)
        } catch (t: Throwable) {
            onDisconnected("Error al inicializar ControlService: ${t.message}")
        }
    }

    override fun onServiceDisconnected(name: ComponentName?) {
        onDisconnected("ControlService desconectado.")
    }
}
