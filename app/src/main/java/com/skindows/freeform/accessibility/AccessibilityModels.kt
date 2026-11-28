package com.skindows.freeform.accessibility

import com.skindows.freeform.core.EdgeSide

data class GestureConfiguration(
    val enabled: Boolean = true,
    val side: EdgeSide = EdgeSide.LEFT,
    val thicknessDp: Int = 18,
    val heightPercent: Int = 45,
    val sensitivity: Float = 1.0f
)

class FullscreenDetector {
    private val fullscreenHints = listOf(
        "fullscreen",
        "game",
        "player",
        "video",
        "camera"
    )

    fun isLikelyFullscreen(packageName: String?, className: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        val combined = "${packageName.lowercase()} ${className.orEmpty().lowercase()}"
        return fullscreenHints.any { combined.contains(it) }
    }
}

class AccessibilityWindowObserver(
    private val fullscreenDetector: FullscreenDetector,
    private val onForegroundPackageChanged: (packageName: String, isLikelyFullscreen: Boolean) -> Unit
) {
    private var lastPackage: String? = null
    private var lastFullscreen: Boolean = false

    fun onWindowStateChanged(packageName: String?, className: String?, ownPackageName: String) {
        if (packageName.isNullOrBlank() || packageName == ownPackageName || packageName == "com.android.systemui") {
            return
        }
        val isFs = fullscreenDetector.isLikelyFullscreen(packageName, className)
        if (packageName != lastPackage || isFs != lastFullscreen) {
            lastPackage = packageName
            lastFullscreen = isFs
            onForegroundPackageChanged(packageName, isFs)
        }
    }
}
