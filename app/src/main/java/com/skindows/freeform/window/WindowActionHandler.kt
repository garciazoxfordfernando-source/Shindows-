package com.skindows.freeform.window

class WindowActionHandler(
    private val repository: WindowRepository
) {
    fun bringToFront(windowId: String) {
        repository.getController(windowId)?.bringToFront()
    }

    fun minimize(windowId: String) {
        repository.getController(windowId)?.minimizeToBubble()
    }

    fun restore(windowId: String) {
        repository.getController(windowId)?.restoreFromBubble()
    }

    fun detachOverlay(windowId: String) {
        repository.getController(windowId)?.detachBarAndUntrack()
    }

    fun minimizeAll() {
        repository.getAllControllers().forEach { controller ->
            if (!controller.currentState().isMinimized) {
                controller.minimizeToBubble()
            }
        }
    }

    fun restoreAll() {
        repository.getAllControllers().forEach { controller ->
            if (controller.currentState().isMinimized) {
                controller.restoreFromBubble()
            }
        }
    }

    fun detachAllOverlays() {
        repository.getAllControllers().toList().forEach { it.detachBarAndUntrack() }
    }
}

class WindowLifecycleManager(
    private val repository: WindowRepository
) {
    fun onScreenConfigurationChanged() {
        repository.getAllControllers().forEach { it.onScreenConfigurationChanged() }
    }

    fun setFullscreenHidden(hidden: Boolean) {
        repository.getAllControllers().forEach { it.setTemporarilyHidden(hidden) }
    }

    fun onServiceStopping() {
        repository.getAllControllers().toList().forEach { it.detachBarAndUntrack() }
    }
}
