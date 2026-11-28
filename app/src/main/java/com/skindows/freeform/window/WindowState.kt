package com.skindows.freeform.window

import android.graphics.Rect
import com.skindows.freeform.core.WindowLaunchMode

data class WindowState(
    val windowId: String,
    val taskId: Int,
    val displayId: Int,
    val packageName: String,
    val activityName: String,
    val appName: String,
    val userId: Int,
    val boundsLeft: Int,
    val boundsTop: Int,
    val boundsRight: Int,
    val boundsBottom: Int,
    val isMinimized: Boolean = false,
    val isBarAttached: Boolean = false,
    val supportsResizing: Boolean = true,
    val systemSynced: Boolean = false,
    val launchMode: WindowLaunchMode = WindowLaunchMode.SHIZUKU_FREEFORM,
    val minimizeNote: String? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    val bounds: Rect
        get() = Rect(boundsLeft, boundsTop, boundsRight, boundsBottom)

    val width: Int
        get() = (boundsRight - boundsLeft).coerceAtLeast(0)

    val height: Int
        get() = (boundsBottom - boundsTop).coerceAtLeast(0)
}
