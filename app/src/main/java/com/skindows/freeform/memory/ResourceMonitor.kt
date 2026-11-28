package com.skindows.freeform.memory

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import com.skindows.freeform.accessibility.KeepAliveService
import com.skindows.freeform.overlay.BubbleManager
import com.skindows.freeform.service.ForegroundService
import com.skindows.freeform.shizuku.ShizukuManager
import com.skindows.freeform.utils.ServiceUtils
import com.skindows.freeform.window.WindowRepository

data class ResourceSnapshot(
    val totalDeviceRamMb: Long,
    val availableDeviceRamMb: Long,
    val isLowMemory: Boolean,
    val skindowsPssMb: Double,
    val skindowsHeapUsedMb: Double,
    val activeWindowCount: Int,
    val minimizedWindowCount: Int,
    val attachedBarCount: Int,
    val activeBubbleCount: Int,
    val isForegroundServiceRunning: Boolean,
    val isAccessibilityServiceRunning: Boolean,
    val isShizukuConnected: Boolean,
    val capturedAtMillis: Long = System.currentTimeMillis()
)

class ResourceMonitor(
    private val context: Context,
    private val windowRepository: WindowRepository,
    private val bubbleManager: BubbleManager,
    private val shizukuManager: ShizukuManager
) {
    fun capture(): ResourceSnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)

        val debugMem = Debug.MemoryInfo()
        Debug.getMemoryInfo(debugMem)
        val pssMb = debugMem.totalPss / 1024.0

        val rt = Runtime.getRuntime()
        val heapUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024.0 * 1024.0)

        val windows = windowRepository.windows.value
        val activeCount = windows.count { !it.isMinimized }
        val minimizedCount = windows.count { it.isMinimized }
        val attachedBars = windows.count { it.isBarAttached && !it.isMinimized }

        return ResourceSnapshot(
            totalDeviceRamMb = memInfo.totalMem / (1024L * 1024L),
            availableDeviceRamMb = memInfo.availMem / (1024L * 1024L),
            isLowMemory = memInfo.lowMemory,
            skindowsPssMb = pssMb,
            skindowsHeapUsedMb = heapUsedMb,
            activeWindowCount = activeCount,
            minimizedWindowCount = minimizedCount,
            attachedBarCount = attachedBars,
            activeBubbleCount = bubbleManager.activeBubbleCount(),
            isForegroundServiceRunning = ServiceUtils.isServiceRunning(context, ForegroundService::class.java),
            isAccessibilityServiceRunning = KeepAliveService.isConnected.value,
            isShizukuConnected = shizukuManager.state.value.isControlServiceReady
        )
    }
}
