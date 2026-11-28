package com.skindows.freeform.diagnostics

import com.skindows.freeform.core.DeviceCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class DiagnosticManager(
    private val capabilities: DeviceCapabilities,
    val logs: LocalLogRepository
) {
    private val _status = MutableStateFlow(capabilities.inspect())
    val status: StateFlow<DeviceStatus> = _status.asStateFlow()

    fun refresh(): DeviceStatus {
        val latest = capabilities.inspect()
        _status.value = latest
        return latest
    }
}
