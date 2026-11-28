package com.skindows.freeform.window

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

class WindowRepository {

    private val controllers = ConcurrentHashMap<String, WindowController>()
    private val zOrder = ArrayList<String>()
    private val lock = Any()

    private val _windows = MutableStateFlow<List<WindowState>>(emptyList())
    val windows: StateFlow<List<WindowState>> = _windows.asStateFlow()

    fun register(controller: WindowController) {
        synchronized(lock) {
            controllers[controller.windowId] = controller
            zOrder.remove(controller.windowId)
            zOrder.add(controller.windowId)
        }
        publish()
    }

    fun updateState(state: WindowState) {
        publish()
    }

    fun markBroughtToFront(windowId: String) {
        synchronized(lock) {
            if (controllers.containsKey(windowId)) {
                zOrder.remove(windowId)
                zOrder.add(windowId)
            }
        }
        publish()
    }

    fun unregister(windowId: String) {
        synchronized(lock) {
            controllers.remove(windowId)
            zOrder.remove(windowId)
        }
        publish()
    }

    fun getController(windowId: String): WindowController? = controllers[windowId]

    fun getAllControllers(): List<WindowController> {
        val orderedIds = synchronized(lock) { zOrder.toList() }
        return orderedIds.mapNotNull { controllers[it] }
    }

    fun findByTaskId(taskId: Int): WindowController? {
        if (taskId <= 0) return null
        return getAllControllers().firstOrNull { it.currentState().taskId == taskId }
    }

    fun isTopWindow(windowId: String): Boolean {
        return synchronized(lock) {
            val activeIds = zOrder.filter { controllers[it]?.currentState()?.isMinimized == false }
            activeIds.lastOrNull() == windowId
        }
    }

    fun publish() {
        val snapshot = synchronized(lock) {
            zOrder.asReversed().mapNotNull { controllers[it]?.currentState() }
        }
        _windows.value = snapshot
    }
}
