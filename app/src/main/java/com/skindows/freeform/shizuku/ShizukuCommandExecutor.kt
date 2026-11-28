package com.skindows.freeform.shizuku

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class ShizukuCommandExecutor(
    private val shizukuManager: ShizukuManager
) {
    suspend fun exec(command: String, timeoutMs: Long = 5000L): ShizukuResult<Boolean> =
        withContext(Dispatchers.IO) {
            val service = shizukuManager.getControlService()
                ?: return@withContext ShizukuResult.Failure("ControlService no está conectado.")

            val result = withTimeoutOrNull(timeoutMs) {
                try {
                    ShizukuResult.Success(service.execShell(command))
                } catch (t: Throwable) {
                    shizukuManager.handleBinderException("execShell", t)
                    ShizukuResult.Failure(t.message ?: "Error ejecutando comando", t)
                }
            }
            result ?: ShizukuResult.Failure("Tiempo de espera agotado ($timeoutMs ms).")
        }

    suspend fun execWithOutput(command: String, timeoutMs: Long = 5000L): ShizukuResult<String> =
        withContext(Dispatchers.IO) {
            val service = shizukuManager.getControlService()
                ?: return@withContext ShizukuResult.Failure("ControlService no está conectado.")

            val result = withTimeoutOrNull(timeoutMs) {
                try {
                    ShizukuResult.Success(service.execShellWithOutput(command).orEmpty())
                } catch (t: Throwable) {
                    shizukuManager.handleBinderException("execShellWithOutput", t)
                    ShizukuResult.Failure(t.message ?: "Error ejecutando comando", t)
                }
            }
            result ?: ShizukuResult.Failure("Tiempo de espera agotado ($timeoutMs ms).")
        }
}
