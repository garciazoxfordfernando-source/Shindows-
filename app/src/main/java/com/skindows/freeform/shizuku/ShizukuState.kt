package com.skindows.freeform.shizuku

data class ShizukuState(
    val isShizukuAvailable: Boolean = false,
    val isSui: Boolean = false,
    val isBinderAlive: Boolean = false,
    val isPermissionGranted: Boolean = false,
    val isBindingControlService: Boolean = false,
    val isControlServiceReady: Boolean = false,
    val lastError: String? = null
)

sealed interface ShizukuResult<out T> {
    data class Success<T>(val data: T) : ShizukuResult<T>
    data class Failure(val reason: String, val throwable: Throwable? = null) : ShizukuResult<Nothing>
}
