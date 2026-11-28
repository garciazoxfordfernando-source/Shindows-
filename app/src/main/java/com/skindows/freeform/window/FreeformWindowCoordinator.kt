package com.skindows.freeform.window

import android.content.Context
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.provider.Settings
import com.skindows.freeform.bean.FreeformTaskInfo
import com.skindows.freeform.core.SkindowsPreferences
import com.skindows.freeform.core.WindowLaunchMode
import com.skindows.freeform.diagnostics.LocalLogRepository
import com.skindows.freeform.overlay.BubbleManager
import com.skindows.freeform.overlay.FreeformDragBarView
import com.skindows.freeform.shizuku.MinimizeTaskOutcome
import com.skindows.freeform.shizuku.ShizukuResult
import com.skindows.freeform.shizuku.ShizukuWindowBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runBlocking
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

interface FreeformTaskGateway {
    suspend fun findFreeformTask(packageName: String, userId: Int): FreeformTaskInfo?
    suspend fun getFreeformTasks(): List<FreeformTaskInfo>
    suspend fun moveFreeformTask(taskId: Int, bounds: Rect): ShizukuResult<Boolean>
    suspend fun minimizeFreeformTask(taskId: Int): MinimizeTaskOutcome
    suspend fun restoreTaskToFreeform(taskId: Int, savedBounds: Rect?): ShizukuResult<Boolean>
}

class ShizukuTaskGateway(
    private val bridge: ShizukuWindowBridge
) : FreeformTaskGateway {
    override suspend fun findFreeformTask(packageName: String, userId: Int): FreeformTaskInfo? =
        bridge.findFreeformTask(packageName, userId)

    override suspend fun getFreeformTasks(): List<FreeformTaskInfo> =
        bridge.getFreeformTasks()

    override suspend fun moveFreeformTask(taskId: Int, bounds: Rect): ShizukuResult<Boolean> =
        bridge.moveFreeformTask(taskId, bounds)

    override suspend fun minimizeFreeformTask(taskId: Int): MinimizeTaskOutcome =
        bridge.minimizeFreeformTask(taskId)

    override suspend fun restoreTaskToFreeform(taskId: Int, savedBounds: Rect?): ShizukuResult<Boolean> =
        bridge.restoreTaskToFreeform(taskId, savedBounds)
}

/**
 * Coordina las ventanas Freeform reales de Android/OEM con los únicos dos mecanismos
 * propios de Skindows:
 * 1) Barra superior de arrastre vinculada (`FreeformDragBarView`) que mueve la ventana real sin clamping.
 * 2) Minimización a burbujas múltiples (`BubbleManager`) y recuperación por `taskId` original.
 */
class FreeformWindowCoordinator(
    private val context: Context,
    private val wmController: WindowManagerController,
    private val taskGateway: FreeformTaskGateway,
    private val windowRepository: WindowRepository,
    private val bubbleManager: BubbleManager,
    private val preferences: SkindowsPreferences,
    private val logs: LocalLogRepository,
    private val scope: CoroutineScope,
    private val timeMsProvider: () -> Long = { SystemClock.elapsedRealtime() },
    private val fallbackLauncher: suspend (packageName: String, activityName: String, userId: Int, bounds: Rect) -> Boolean =
        { _, _, _, _ -> false }
) {
    private val managedWindows = ConcurrentHashMap<String, ManagedFreeformWindow>()
    private var syncJob: Job? = null

    fun registerLaunchedWindow(
        taskId: Int,
        displayId: Int,
        packageName: String,
        activityName: String,
        appName: String,
        userId: Int,
        appIcon: Drawable?,
        initialBounds: Rect,
        supportsResizing: Boolean,
        launchMode: WindowLaunchMode,
        showDragBar: Boolean,
        bubbleSizeDp: Int
    ): WindowState {
        if (taskId > 0) {
            windowRepository.findByTaskId(taskId)?.let { existing ->
                if (existing.currentState().isMinimized) {
                    bubbleManager.removeBubble(existing.windowId)
                }
                existing.detachBarAndUntrack()
            }
        }

        val windowId = "ff_${packageName}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}"
        val initialState = WindowState(
            windowId = windowId,
            taskId = taskId,
            displayId = displayId,
            packageName = packageName,
            activityName = activityName,
            appName = appName,
            userId = userId,
            boundsLeft = initialBounds.left,
            boundsTop = initialBounds.top,
            boundsRight = initialBounds.right,
            boundsBottom = initialBounds.bottom,
            isMinimized = false,
            isBarAttached = false,
            supportsResizing = supportsResizing,
            systemSynced = taskId > 0,
            launchMode = launchMode
        )

        val managed = ManagedFreeformWindow(
            initialState = initialState,
            appIcon = appIcon,
            bubbleSizeDp = bubbleSizeDp,
            showDragBar = showDragBar
        )
        managedWindows[windowId] = managed
        windowRepository.register(managed)

        if (showDragBar && Settings.canDrawOverlays(context)) {
            managed.attachDragBar()
        }
        ensureSyncLoopRunning()
        return managed.currentState()
    }

    suspend fun syncWithSystemTasksOnce() {
        val activeWithTasks = managedWindows.values.filter {
            val st = it.currentState()
            !st.isMinimized && st.taskId > 0 && !it.isDragging
        }
        if (activeWithTasks.isEmpty()) return

        val systemTasks = taskGateway.getFreeformTasks()
        if (systemTasks.isEmpty()) {
            // If no freeform tasks are visible at all, increment miss counters gently so transient transitions don't drop bars prematurely.
            activeWithTasks.forEach { it.recordMissingTaskPoll() }
            return
        }

        val taskMap = systemTasks.associateBy { it.taskId }
        activeWithTasks.forEach { managed ->
            val st = managed.currentState()
            val realTask = taskMap[st.taskId]
            if (realTask != null) {
                managed.applySystemTaskUpdate(realTask)
            } else {
                managed.recordMissingTaskPoll()
            }
        }
    }

    private fun ensureSyncLoopRunning() {
        if (syncJob?.isActive == true) return
        val hasTrackableTask = managedWindows.values.any { !it.currentState().isMinimized && it.currentState().taskId > 0 }
        if (!hasTrackableTask) return

        syncJob = scope.launch {
            while (isActive) {
                val active = managedWindows.values.any { !it.currentState().isMinimized && it.currentState().taskId > 0 }
                if (!active) break
                syncWithSystemTasksOnce()
                delay(TASK_SYNC_INTERVAL_MS)
            }
        }
    }

    internal fun onWindowDetached(windowId: String) {
        managedWindows.remove(windowId)
        windowRepository.unregister(windowId)
        if (managedWindows.isEmpty()) {
            syncJob?.cancel()
            syncJob = null
        }
    }

    private inner class ManagedFreeformWindow(
        initialState: WindowState,
        private val appIcon: Drawable?,
        private val bubbleSizeDp: Int,
        private val showDragBar: Boolean
    ) : WindowController {
        @Volatile
        private var state: WindowState = initialState
        private var dragBar: FreeformDragBarView? = null
        private var dragStartBounds: Rect = initialState.bounds
        @Volatile
        var isDragging: Boolean = false
            private set
        private var lastMoveDispatchMs = 0L
        @Volatile
        private var moveInFlight = false
        private var missingPollCount = 0

        override val windowId: String = initialState.windowId

        override fun currentState(): WindowState = state

        fun attachDragBar() {
            if (state.isMinimized) return
            if (dragBar == null) {
                dragBar = FreeformDragBarView(
                    context = context,
                    windowId = windowId,
                    appName = state.appName,
                    appIcon = appIcon,
                    initialWindowBounds = state.bounds,
                    wmController = wmController,
                    isTeleportMode = { runBlocking(Dispatchers.IO) { preferences.current().experimentalTeleportDragEnabled } },
                    onDragStart = {
                        dragStartBounds = state.bounds
                        isDragging = true
                    },
                    onDragBy = { dx, dy ->
                        handleDragMove(dx, dy)
                    },
                    onDragEnd = { dx, dy ->
                        handleDragRelease(dx, dy)
                    },
                    onMinimizeClick = {
                        minimizeToBubble()
                    }
                )
            }
            val attached = dragBar?.attach() == true
            state = state.copy(isBarAttached = attached)
            windowRepository.updateState(state)
        }

        private fun handleDragMove(dx: Int, dy: Int) {
            val targetRect = Rect(
                dragStartBounds.left + dx,
                dragStartBounds.top + dy,
                dragStartBounds.right + dx,
                dragStartBounds.bottom + dy
            )
            state = state.copy(
                boundsLeft = targetRect.left,
                boundsTop = targetRect.top,
                boundsRight = targetRect.right,
                boundsBottom = targetRect.bottom
            )
            windowRepository.updateState(state)

            val taskId = state.taskId
            val now = timeMsProvider()
            if (taskId > 0 && !moveInFlight && now - lastMoveDispatchMs >= DRAG_DISPATCH_THROTTLE_MS) {
                lastMoveDispatchMs = now
                moveInFlight = true
                scope.launch {
                    try {
                        taskGateway.moveFreeformTask(taskId, targetRect)
                    } finally {
                        moveInFlight = false
                    }
                }
            }
        }

        private fun handleDragRelease(dx: Int, dy: Int) {
            val targetRect = Rect(
                dragStartBounds.left + dx,
                dragStartBounds.top + dy,
                dragStartBounds.right + dx,
                dragStartBounds.bottom + dy
            )
            state = state.copy(
                boundsLeft = targetRect.left,
                boundsTop = targetRect.top,
                boundsRight = targetRect.right,
                boundsBottom = targetRect.bottom
            )
            dragBar?.syncToWindowBounds(targetRect)
            windowRepository.updateState(state)

            val taskId = state.taskId
            if (taskId > 0) {
                scope.launch {
                    taskGateway.moveFreeformTask(taskId, targetRect)
                    isDragging = false
                }
            } else {
                isDragging = false
            }
        }

        fun applySystemTaskUpdate(task: FreeformTaskInfo) {
            missingPollCount = 0
            val realRect = Rect(task.left, task.top, task.right, task.bottom)
            if (realRect.width() <= 0 || realRect.height() <= 0) return

            if (realRect != state.bounds || state.displayId != task.displayId || !state.systemSynced) {
                state = state.copy(
                    displayId = task.displayId,
                    boundsLeft = realRect.left,
                    boundsTop = realRect.top,
                    boundsRight = realRect.right,
                    boundsBottom = realRect.bottom,
                    systemSynced = true
                )
                scope.launch(Dispatchers.Main.immediate) {
                    dragBar?.syncToWindowBounds(realRect)
                }
                windowRepository.updateState(state)
            }
        }

        fun recordMissingTaskPoll() {
            missingPollCount += 1
            if (missingPollCount >= MAX_MISSING_POLLS) {
                logs.logInfo(TAG, "La tarea Freeform #${state.taskId} (${state.appName}) fue cerrada o movida por el sistema; retirando barra.")
                scope.launch(Dispatchers.Main.immediate) {
                    detachBarAndUntrack()
                }
            }
        }

        override fun bringToFront() {
            if (state.isMinimized) {
                restoreFromBubble()
                return
            }
            windowRepository.markBroughtToFront(windowId)
            val taskId = state.taskId
            val savedBounds = state.bounds
            if (taskId > 0) {
                scope.launch {
                    taskGateway.restoreTaskToFreeform(taskId, savedBounds)
                }
            }
        }

        override fun minimizeToBubble() {
            if (state.isMinimized) return
            dragBar?.detach()
            dragBar = null
            state = state.copy(isMinimized = true, isBarAttached = false)

            val currentBubbleSize = bubbleSizeDp
            if (Settings.canDrawOverlays(context)) {
                bubbleManager.showBubble(
                    windowId = windowId,
                    appIcon = appIcon,
                    bubbleSizeDp = currentBubbleSize,
                    onRestore = { restoreFromBubble() },
                    onDismissBubbleOnly = { detachBarAndUntrack() }
                )
            }
            windowRepository.updateState(state)

            val taskId = state.taskId
            if (taskId > 0) {
                scope.launch {
                    val outcome = taskGateway.minimizeFreeformTask(taskId)
                    val note = when (outcome) {
                        MinimizeTaskOutcome.MINIMIZED_DIRECTLY ->
                            "Minimizada en segundo plano (tarea #$taskId conservada sin cerrarla)."
                        MinimizeTaskOutcome.MINIMIZED_HOME_FALLBACK ->
                            "Minimizada mediante pantalla de Inicio sin cerrar la app (algunos fabricantes mantienen Freeform fijado encima)."
                        MinimizeTaskOutcome.UNAVAILABLE_OR_REJECTED ->
                            "Burbuja activa; el dispositivo no permitió ocultar la tarea #$taskId directamente."
                    }
                    state = state.copy(minimizeNote = note)
                    windowRepository.updateState(state)
                    logs.logInfo(TAG, "$windowId: $note")
                }
            } else {
                state = state.copy(
                    minimizeNote = "Burbuja activa (sin Shizuku no hay taskId externo para ocultar automáticamente)."
                )
                windowRepository.updateState(state)
            }
        }

        override fun restoreFromBubble() {
            bubbleManager.removeBubble(windowId)
            state = state.copy(isMinimized = false, minimizeNote = null)
            windowRepository.markBroughtToFront(windowId)

            val taskId = state.taskId
            val savedBounds = state.bounds
            scope.launch {
                var restored = false
                if (taskId > 0) {
                    val res = taskGateway.restoreTaskToFreeform(taskId, savedBounds)
                    restored = res is ShizukuResult.Success && res.data
                }
                if (!restored) {
                    fallbackLauncher(state.packageName, state.activityName, state.userId, savedBounds)
                    delay(260L)
                    val found = taskGateway.findFreeformTask(state.packageName, state.userId)
                    if (found != null) {
                        state = state.copy(
                            taskId = found.taskId,
                            displayId = found.displayId,
                            systemSynced = true
                        )
                    }
                }

                val latestPrefs = withContext(Dispatchers.IO) { preferences.current() }
                if ((showDragBar || latestPrefs.showTopDragBar) && Settings.canDrawOverlays(context)) {
                    withContext(Dispatchers.Main.immediate) {
                        attachDragBar()
                    }
                }
                ensureSyncLoopRunning()
                windowRepository.updateState(state)
            }
        }

        override fun setTemporarilyHidden(hidden: Boolean) {
            dragBar?.setTemporarilyHidden(hidden)
        }

        override fun onScreenConfigurationChanged() {
            scope.launch {
                syncWithSystemTasksOnce()
            }
        }

        override fun detachBarAndUntrack() {
            dragBar?.detach()
            dragBar = null
            bubbleManager.removeBubble(windowId)
            onWindowDetached(windowId)
        }
    }

    companion object {
        private const val TAG = "FreeformCoordinator"
        private const val TASK_SYNC_INTERVAL_MS = 450L
        private const val DRAG_DISPATCH_THROTTLE_MS = 20L
        private const val MAX_MISSING_POLLS = 2
    }
}
