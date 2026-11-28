package com.skindows.freeform.shizuku

import android.graphics.Rect
import android.net.Uri
import com.skindows.freeform.bean.FreeformTaskInfo
import com.skindows.freeform.diagnostics.LocalLogRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class MinimizeTaskOutcome {
    MINIMIZED_DIRECTLY,
    MINIMIZED_HOME_FALLBACK,
    UNAVAILABLE_OR_REJECTED
}

data class ShizukuFreeformCapabilities(
    val isBound: Boolean = false,
    val hasActivityTaskManager: Boolean = false,
    val canReadTasks: Boolean = false,
    val canMoveOrResizeTask: Boolean = false,
    val canRestoreFromRecents: Boolean = false,
    val hasDirectMoveToBackApi: Boolean = false,
    val rawSummary: String = ""
)

class ShizukuWindowBridge(
    private val shizukuManager: ShizukuManager,
    private val executor: ShizukuCommandExecutor,
    private val logs: LocalLogRepository
) {
    private val componentNameRegex = Regex("^[A-Za-z0-9._/\$]+$")

    private fun shellEscape(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    fun buildNativeFreeformCommand(
        packageName: String,
        activityName: String,
        userId: Int,
        initialBounds: Rect? = null,
        deepLinkUri: Uri? = null,
        action: String? = null
    ): String? {
        if (!componentNameRegex.matches(packageName) || !componentNameRegex.matches(activityName)) {
            logs.logWarn(TAG, "Componente inválido bloqueado: $packageName/$activityName")
            return null
        }

        val sb = StringBuilder()
        sb.append("am start")
        if (!action.isNullOrBlank() && Regex("^[A-Za-z0-9._]+$").matches(action)) {
            sb.append(" -a ").append(action)
        }
        if (deepLinkUri != null && (deepLinkUri.scheme == "http" || deepLinkUri.scheme == "https" || deepLinkUri.scheme == "skindows")) {
            sb.append(" -d ").append(shellEscape(deepLinkUri.toString()))
        }
        sb.append(" -n ").append(packageName).append('/').append(activityName)
        sb.append(" --user ").append(userId.coerceAtLeast(0))
        sb.append(" --windowingMode 5")
        if (initialBounds != null && initialBounds.width() > 0 && initialBounds.height() > 0) {
            sb.append(" --bounds ")
                .append(initialBounds.left).append(',')
                .append(initialBounds.top).append(',')
                .append(initialBounds.right).append(',')
                .append(initialBounds.bottom)
        }
        return sb.toString()
    }

    suspend fun launchNativeFreeformViaShizuku(
        packageName: String,
        activityName: String,
        userId: Int,
        initialBounds: Rect? = null,
        deepLinkUri: Uri? = null,
        action: String? = null
    ): ShizukuResult<Boolean> {
        val cmd = buildNativeFreeformCommand(
            packageName = packageName,
            activityName = activityName,
            userId = userId,
            initialBounds = initialBounds,
            deepLinkUri = deepLinkUri,
            action = action
        ) ?: return ShizukuResult.Failure("Componente de actividad inválido.")

        val res = executor.exec(cmd)
        if (res is ShizukuResult.Success && res.data) {
            logs.logInfo(TAG, "Freeform nativo lanzado vía Shizuku: $packageName")
        } else if (res is ShizukuResult.Failure) {
            logs.logError(TAG, "Error lanzando Freeform vía Shizuku para $packageName", res.reason)
        }
        return res
    }

    suspend fun getFreeformTasks(): List<FreeformTaskInfo> {
        return withContext(Dispatchers.IO) {
            val service = shizukuManager.getControlService() ?: return@withContext emptyList()
            try {
                service.freeformTasks.orEmpty()
            } catch (t: Throwable) {
                shizukuManager.handleBinderException("getFreeformTasks", t)
                emptyList()
            }
        }
    }

    suspend fun findFreeformTask(packageName: String, userId: Int): FreeformTaskInfo? {
        return withContext(Dispatchers.IO) {
            val service = shizukuManager.getControlService() ?: return@withContext null
            try {
                service.findFreeformTask(packageName, userId)
            } catch (t: Throwable) {
                shizukuManager.handleBinderException("findFreeformTask", t)
                null
            }
        }
    }

    suspend fun moveFreeformTask(taskId: Int, bounds: Rect): ShizukuResult<Boolean> {
        if (taskId <= 0 || bounds.right <= bounds.left || bounds.bottom <= bounds.top) {
            return ShizukuResult.Failure("Coordenadas o taskId inválidos.")
        }
        return withContext(Dispatchers.IO) {
            val service = shizukuManager.getControlService()
                ?: return@withContext ShizukuResult.Failure("ControlService de Shizuku no está conectado.")
            try {
                val ok = service.moveOrResizeFreeformTask(
                    taskId,
                    bounds.left,
                    bounds.top,
                    bounds.right,
                    bounds.bottom
                )
                if (ok) {
                    ShizukuResult.Success(true)
                } else {
                    ShizukuResult.Failure("Android o el fabricante rechazó mover la tarea #$taskId.")
                }
            } catch (t: Throwable) {
                shizukuManager.handleBinderException("moveFreeformTask", t)
                ShizukuResult.Failure(t.message ?: "Error moviendo tarea Freeform #$taskId.")
            }
        }
    }

    suspend fun minimizeFreeformTask(taskId: Int): MinimizeTaskOutcome {
        if (taskId <= 0) return MinimizeTaskOutcome.UNAVAILABLE_OR_REJECTED
        return withContext(Dispatchers.IO) {
            val service = shizukuManager.getControlService() ?: return@withContext MinimizeTaskOutcome.UNAVAILABLE_OR_REJECTED
            try {
                when (service.minimizeFreeformTask(taskId)) {
                    ControlService.MINIMIZE_DIRECT -> MinimizeTaskOutcome.MINIMIZED_DIRECTLY
                    ControlService.MINIMIZE_HOME_FALLBACK -> MinimizeTaskOutcome.MINIMIZED_HOME_FALLBACK
                    else -> MinimizeTaskOutcome.UNAVAILABLE_OR_REJECTED
                }
            } catch (t: Throwable) {
                shizukuManager.handleBinderException("minimizeFreeformTask", t)
                MinimizeTaskOutcome.UNAVAILABLE_OR_REJECTED
            }
        }
    }

    suspend fun restoreTaskToFreeform(taskId: Int, savedBounds: Rect?): ShizukuResult<Boolean> {
        if (taskId <= 0) return ShizukuResult.Failure("No hay taskId válido para recuperar.")
        return withContext(Dispatchers.IO) {
            val service = shizukuManager.getControlService()
                ?: return@withContext ShizukuResult.Failure("ControlService de Shizuku no está conectado.")
            try {
                val useBounds = savedBounds != null && savedBounds.width() > 0 && savedBounds.height() > 0
                val ok = service.restoreTaskToFreeform(
                    taskId,
                    savedBounds?.left ?: 0,
                    savedBounds?.top ?: 0,
                    savedBounds?.right ?: 0,
                    savedBounds?.bottom ?: 0,
                    useBounds
                )
                if (ok) {
                    logs.logInfo(TAG, "Tarea original #$taskId recuperada en Freeform.")
                    ShizukuResult.Success(true)
                } else {
                    ShizukuResult.Failure("El sistema no permitió recuperar la tarea #$taskId desde Recents.")
                }
            } catch (t: Throwable) {
                shizukuManager.handleBinderException("restoreTaskToFreeform", t)
                ShizukuResult.Failure(t.message ?: "Error al recuperar tarea #$taskId.")
            }
        }
    }

    suspend fun probeCapabilities(): ShizukuFreeformCapabilities {
        return withContext(Dispatchers.IO) {
            val service = shizukuManager.getControlService() ?: return@withContext ShizukuFreeformCapabilities()
            try {
                val raw = service.capabilitiesSummary.orEmpty()
                val tokens = raw.split(',').mapNotNull { part ->
                    val kv = part.split('=')
                    if (kv.size == 2) kv[0].trim() to kv[1].trim() else null
                }.toMap()
                ShizukuFreeformCapabilities(
                    isBound = true,
                    hasActivityTaskManager = tokens["atm"] == "true",
                    canReadTasks = tokens["tasks"] == "true",
                    canMoveOrResizeTask = tokens["resize"] == "true",
                    canRestoreFromRecents = tokens["recents"] == "true",
                    hasDirectMoveToBackApi = tokens["moveToBack"] == "true",
                    rawSummary = raw
                )
            } catch (t: Throwable) {
                shizukuManager.handleBinderException("probeCapabilities", t)
                ShizukuFreeformCapabilities()
            }
        }
    }

    suspend fun collapseStatusBar() {
        executor.exec("cmd statusbar collapse")
    }

    companion object {
        private const val TAG = "ShizukuWindowBridge"
    }
}
