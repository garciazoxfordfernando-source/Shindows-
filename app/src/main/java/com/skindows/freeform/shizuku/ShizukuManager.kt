package com.skindows.freeform.shizuku

import android.content.Context
import android.content.pm.PackageManager
import android.os.DeadObjectException
import android.os.RemoteException
import android.os.SystemClock
import com.example.BuildConfig
import com.skindows.freeform.IControlService
import com.skindows.freeform.diagnostics.LocalLogRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import rikka.sui.Sui
import java.util.concurrent.atomic.AtomicBoolean

class ShizukuManager(
    private val context: Context,
    private val logs: LocalLogRepository,
    private val scope: CoroutineScope
) {
    private val permissionManager = ShizukuPermissionManager()
    private val _state = MutableStateFlow(ShizukuState())
    val state: StateFlow<ShizukuState> = _state.asStateFlow()

    @Volatile
    private var controlService: IControlService? = null

    @Volatile
    private var isInitialized = false

    private val isBindingInFlight = AtomicBoolean(false)

    @Volatile
    private var cachedInstalledResult: Boolean = false
    @Volatile
    private var cachedInstalledTimestampMs: Long = 0L

    private val serviceConnection = ShizukuServiceConnection(
        onConnected = { service, initOk ->
            isBindingInFlight.set(false)
            controlService = service
            if (initOk) {
                logs.logInfo(TAG, "ControlService conectado e inicializado.")
            } else {
                logs.logWarn(TAG, "ControlService conectado pero init() devolvió false.")
            }
            refreshState(
                isBinding = false,
                lastError = if (initOk) null else "ControlService init() incompleto."
            )
        },
        onDisconnected = { reason ->
            isBindingInFlight.set(false)
            controlService = null
            logs.logWarn(TAG, "ControlService desconectado", reason)
            refreshState(isBinding = false, lastError = reason)
        }
    )

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        logs.logInfo(TAG, "Binder Shizuku recibido (Sui=${permissionManager.isSuiProvider()}).")
        refreshState()
        if (permissionManager.hasPermission()) {
            bindControlService()
        }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        isBindingInFlight.set(false)
        controlService = null
        logs.logWarn(TAG, "Binder Shizuku finalizado.")
        refreshState(isBinding = false, lastError = "El servicio Shizuku se detuvo.")
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == ShizukuPermissionManager.REQUEST_CODE_SHIZUKU) {
                val granted = grantResult == PackageManager.PERMISSION_GRANTED
                logs.logInfo(TAG, "Permiso Shizuku: ${if (granted) "concedido" else "denegado"}")
                refreshState(
                    lastError = if (granted) null else "Permiso Shizuku denegado por el usuario."
                )
                if (granted) {
                    bindControlService()
                }
            }
        }

    fun initialize() {
        if (isInitialized) return
        isInitialized = true
        try {
            Sui.init(BuildConfig.APPLICATION_ID)
        } catch (t: Throwable) {
            logs.logWarn(TAG, "Sui.init no disponible en este dispositivo", t.message)
        }
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        } catch (t: Throwable) {
            logs.logError(TAG, "Error registrando listeners de Shizuku", t)
        }
        refreshState()
    }

    fun isShizukuAppInstalled(forceRefresh: Boolean = false): Boolean {
        if (permissionManager.isSuiProvider() || permissionManager.isBinderAlive()) return true
        val now = SystemClock.elapsedRealtime()
        if (!forceRefresh && cachedInstalledTimestampMs > 0L && now - cachedInstalledTimestampMs < SHIZUKU_INSTALLED_CACHE_MS) {
            return cachedInstalledResult
        }
        val installed = try {
            context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
            true
        } catch (_: Exception) {
            false
        }
        cachedInstalledResult = installed
        cachedInstalledTimestampMs = now
        return installed
    }

    fun refreshState(
        isBinding: Boolean = _state.value.isBindingControlService,
        lastError: String? = _state.value.lastError
    ) {
        val binderAlive = permissionManager.isBinderAlive()
        val hasPerm = permissionManager.hasPermission()
        val serviceAlive = try {
            controlService?.asBinder()?.pingBinder() == true
        } catch (_: Throwable) {
            false
        }
        if (!serviceAlive) {
            controlService = null
        }

        _state.update {
            ShizukuState(
                isShizukuAvailable = isShizukuAppInstalled() || binderAlive,
                isSui = permissionManager.isSuiProvider(),
                isBinderAlive = binderAlive,
                isPermissionGranted = hasPerm,
                isBindingControlService = (isBinding || isBindingInFlight.get()) && !serviceAlive,
                isControlServiceReady = binderAlive && hasPerm && serviceAlive,
                lastError = lastError
            )
        }
    }

    fun requestPermission(): Boolean {
        if (!permissionManager.isBinderAlive()) {
            val msg = "Shizuku/Sui no está en ejecución."
            logs.logWarn(TAG, msg)
            refreshState(lastError = msg)
            return false
        }
        if (permissionManager.hasPermission()) {
            bindControlService()
            return true
        }
        val requested = permissionManager.requestPermission()
        if (!requested) {
            refreshState(lastError = "No se pudo solicitar permiso a Shizuku.")
        }
        return requested
    }

    fun bindControlService() {
        if (!isBindingInFlight.compareAndSet(false, true)) {
            return
        }
        scope.launch(Dispatchers.IO) {
            if (!permissionManager.isBinderAlive()) {
                isBindingInFlight.set(false)
                refreshState(isBinding = false, lastError = "Shizuku no iniciado.")
                return@launch
            }
            if (!permissionManager.hasPermission()) {
                isBindingInFlight.set(false)
                refreshState(isBinding = false, lastError = "Falta autorización de Shizuku.")
                return@launch
            }
            val alreadyAlive = try {
                controlService?.asBinder()?.pingBinder() == true
            } catch (_: Throwable) {
                false
            }
            if (alreadyAlive) {
                isBindingInFlight.set(false)
                refreshState(isBinding = false, lastError = null)
                return@launch
            }

            refreshState(isBinding = true, lastError = null)
            try {
                Shizuku.bindUserService(serviceConnection.createUserServiceArgs(), serviceConnection)
            } catch (t: Throwable) {
                isBindingInFlight.set(false)
                logs.logError(TAG, "Fallo al enlazar ControlService", t)
                refreshState(isBinding = false, lastError = t.message ?: "Error al enlazar ControlService")
            }
        }
    }

    fun reconnect() {
        try {
            Shizuku.unbindUserService(serviceConnection.createUserServiceArgs(), serviceConnection, true)
        } catch (_: Throwable) {
        }
        isBindingInFlight.set(false)
        controlService = null
        cachedInstalledTimestampMs = 0L
        refreshState(isBinding = false, lastError = null)
        if (permissionManager.isBinderAlive() && permissionManager.hasPermission()) {
            bindControlService()
        }
    }

    fun getControlService(): IControlService? {
        val current = controlService ?: return null
        return try {
            if (current.asBinder().pingBinder()) current else null
        } catch (_: Throwable) {
            controlService = null
            refreshState(lastError = "Conexión Binder perdida.")
            null
        }
    }

    fun handleBinderException(operation: String, throwable: Throwable) {
        when (throwable) {
            is DeadObjectException -> {
                isBindingInFlight.set(false)
                controlService = null
                logs.logError(TAG, "DeadObjectException en $operation", throwable)
                refreshState(lastError = "El proceso ControlService se cerró inesperadamente.")
            }
            is RemoteException -> {
                logs.logError(TAG, "RemoteException en $operation", throwable)
                refreshState(lastError = "Error IPC en $operation: ${throwable.message}")
            }
            is SecurityException -> {
                logs.logError(TAG, "Permiso denegado en $operation", throwable)
                refreshState(lastError = "Operación bloqueada por seguridad del sistema.")
            }
            else -> {
                logs.logError(TAG, "Error Shizuku en $operation", throwable)
                refreshState(lastError = throwable.message)
            }
        }
    }

    fun shutdown() {
        try {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        } catch (_: Throwable) {}
        try {
            Shizuku.unbindUserService(serviceConnection.createUserServiceArgs(), serviceConnection, true)
        } catch (_: Throwable) {}
        isBindingInFlight.set(false)
        controlService = null
        isInitialized = false
    }

    companion object {
        private const val TAG = "ShizukuManager"
        private const val SHIZUKU_INSTALLED_CACHE_MS = 15_000L
    }
}
