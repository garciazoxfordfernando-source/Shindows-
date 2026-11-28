package com.skindows.freeform

import android.content.Context
import android.graphics.Rect
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.skindows.freeform.bean.FreeformTaskInfo
import com.skindows.freeform.core.SkindowsPreferences
import com.skindows.freeform.core.WindowLaunchMode
import com.skindows.freeform.diagnostics.LocalLogRepository
import com.skindows.freeform.overlay.BubbleManager
import com.skindows.freeform.overlay.FreeformDragBarView
import com.skindows.freeform.shizuku.MinimizeTaskOutcome
import com.skindows.freeform.shizuku.ShizukuResult
import com.skindows.freeform.window.FreeformTaskGateway
import com.skindows.freeform.window.FreeformWindowCoordinator
import com.skindows.freeform.window.WindowManagerController
import com.skindows.freeform.window.WindowRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w800dp-h1280dp-xhdpi")
class WindowIntegrationTest {

    @Test
    fun `drag bar contains icon app name drag region and isolated Min button with zero duplicate controls`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val logs = LocalLogRepository()
        val wmController = WindowManagerController(context, logs)
        var minClicks = 0
        var lastMoveDelta: Pair<Int, Int>? = null
        var lastEndDelta: Pair<Int, Int>? = null

        val bar = FreeformDragBarView(
            context = context,
            windowId = "ff-bar-1",
            appName = "Galería",
            appIcon = null,
            initialWindowBounds = Rect(120, 260, 820, 1260),
            wmController = wmController,
            onDragStart = {},
            onDragBy = { dx, dy -> lastMoveDelta = dx to dy },
            onDragEnd = { dx, dy -> lastEndDelta = dx to dy },
            onMinimizeClick = { minClicks += 1 }
        )

        val wSpec = View.MeasureSpec.makeMeasureSpec(bar.layoutParams.width, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(bar.layoutParams.height, View.MeasureSpec.EXACTLY)
        bar.rootContainer.measure(wSpec, hSpec)
        bar.rootContainer.layout(0, 0, bar.layoutParams.width, bar.layoutParams.height)

        // Anchored directly above the real Freeform window bounds
        assertEquals(120, bar.layoutParams.x)
        assertEquals(260 - bar.barHeightPx, bar.layoutParams.y)
        assertEquals(700, bar.layoutParams.width)

        // Ensure zero duplicate native controls (no X, Max, Rest, SK, or resize corner)
        val allTextLabels = collectAllTextLabels(bar.rootContainer)
        assertEquals(listOf("Galería", "Min"), allTextLabels)

        // Drag region and Min button must never overlap
        val dragRect = rectInRoot(bar.rootContainer, bar.dragHandleRegion)
        val minRect = rectInRoot(bar.rootContainer, bar.minimizeButton)
        assertFalse(Rect.intersects(dragRect, minRect))

        // Dragging the drag region moves the bar without clamping (even into negative/off-edge coordinates)
        dispatchDrag(bar.dragHandleRegion, deltaX = -300f, deltaY = -400f)
        assertEquals(-300 to -400, lastMoveDelta)
        assertEquals(-300 to -400, lastEndDelta)
        assertEquals(120 - 300, bar.layoutParams.x)
        assertEquals(260 - bar.barHeightPx - 400, bar.layoutParams.y)
        assertEquals(0, minClicks)

        // Sliding finger off Min cancels without minimizing
        dispatchTouchDownAndMoveOutCancel(bar.minimizeButton)
        assertEquals(0, minClicks)

        // Tapping Min triggers minimize callback cleanly
        dispatchTap(bar.minimizeButton)
        assertEquals(1, minClicks)
    }

    @Test
    fun `coordinator synchronizes unclamped drag to real taskId tracks OEM updates and restores exact taskId from bubbles`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ShadowSettings.setCanDrawOverlays(true)
        val logs = LocalLogRepository()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val wmController = WindowManagerController(context, logs)
        val repo = WindowRepository()
        val bubbleManager = BubbleManager(context, wmController, logs)
        val gateway = FakeFreeformTaskGateway()
        val prefs = SkindowsPreferences(context)
        var clock = 10_000L
        var fallbackCalls = 0

        val coordinator = FreeformWindowCoordinator(
            context = context,
            wmController = wmController,
            taskGateway = gateway,
            windowRepository = repo,
            bubbleManager = bubbleManager,
            preferences = prefs,
            logs = logs,
            scope = scope,
            timeMsProvider = { clock },
            fallbackLauncher = { _, _, _, _ ->
                fallbackCalls += 1
                true
            }
        )

        // Launch 2 apps into real Freeform tasks
        val task1 = FreeformTaskInfo(
            taskId = 41,
            displayId = 0,
            userId = 0,
            packageName = "com.android.gallery3d",
            activityName = "com.android.gallery3d.app.GalleryActivity",
            left = 100,
            top = 240,
            right = 800,
            bottom = 1240,
            windowingMode = FreeformTaskInfo.WINDOWING_MODE_FREEFORM,
            isVisible = true
        )
        val task2 = FreeformTaskInfo(
            taskId = 42,
            displayId = 0,
            userId = 0,
            packageName = "com.android.calculator2",
            activityName = "com.android.calculator2.Calculator",
            left = 200,
            top = 340,
            right = 760,
            bottom = 1140,
            windowingMode = FreeformTaskInfo.WINDOWING_MODE_FREEFORM,
            isVisible = true
        )
        gateway.tasks[41] = task1
        gateway.tasks[42] = task2

        val win1 = coordinator.registerLaunchedWindow(
            taskId = 41,
            displayId = 0,
            packageName = task1.packageName,
            activityName = task1.activityName,
            appName = "Galería",
            userId = 0,
            appIcon = null,
            initialBounds = Rect(task1.left, task1.top, task1.right, task1.bottom),
            supportsResizing = true,
            launchMode = WindowLaunchMode.SHIZUKU_FREEFORM,
            showDragBar = true,
            bubbleSizeDp = 56
        )
        val win2 = coordinator.registerLaunchedWindow(
            taskId = 42,
            displayId = 0,
            packageName = task2.packageName,
            activityName = task2.activityName,
            appName = "Calculadora",
            userId = 0,
            appIcon = null,
            initialBounds = Rect(task2.left, task2.top, task2.right, task2.bottom),
            supportsResizing = true,
            launchMode = WindowLaunchMode.SHIZUKU_FREEFORM,
            showDragBar = true,
            bubbleSizeDp = 56
        )

        // 1. OEM native move/resize updates WindowState automatically
        gateway.tasks[41] = task1.copy(left = 300, top = 400, right = 1150, bottom = 1500)
        coordinator.syncWithSystemTasksOnce()
        shadowOf(Looper.getMainLooper()).idle()

        val syncedWin1 = repo.getController(win1.windowId)!!.currentState()
        assertEquals(Rect(300, 400, 1150, 1500), syncedWin1.bounds)

        // 2. Minimize BOTH windows simultaneously -> multiple bubbles without closing or killing apps
        repo.getController(win1.windowId)!!.minimizeToBubble()
        repo.getController(win2.windowId)!!.minimizeToBubble()
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(repo.getController(win1.windowId)!!.currentState().isMinimized)
        assertTrue(repo.getController(win2.windowId)!!.currentState().isMinimized)
        assertEquals(2, bubbleManager.activeBubbleCount())
        assertEquals(listOf(41, 42), gateway.minimizedTaskIds)
        assertTrue("Tasks must remain alive in system tasks", gateway.tasks.containsKey(41) && gateway.tasks.containsKey(42))

        // 3. Restore win1 from bubble -> must recover exact original taskId #41 with saved bounds
        repo.getController(win1.windowId)!!.restoreFromBubble()
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse(repo.getController(win1.windowId)!!.currentState().isMinimized)
        assertTrue(repo.getController(win2.windowId)!!.currentState().isMinimized)
        assertEquals(1, bubbleManager.activeBubbleCount())
        assertEquals(listOf(41 to Rect(300, 400, 1150, 1500)), gateway.restoredCalls)
        assertEquals(0, fallbackCalls)

        // 4. OEM closes task1 via system X -> polling detects absence across 2 cycles and cleans up bar/tracking
        gateway.tasks.remove(41)
        coordinator.syncWithSystemTasksOnce()
        shadowOf(Looper.getMainLooper()).idle()
        // Not dropped on single transient poll
        assertTrue(repo.getController(win1.windowId) != null)

        coordinator.syncWithSystemTasksOnce()
        shadowOf(Looper.getMainLooper()).idle()
        // Detached cleanly after missing threshold
        assertNull(repo.getController(win1.windowId))
        // Bubble for win2 remains untouched
        assertEquals(1, bubbleManager.activeBubbleCount())

        // 5. Fallback launch fires honestly if original taskId restoration fails (e.g. task evicted)
        gateway.failNextRestore = true
        repo.getController(win2.windowId)!!.restoreFromBubble()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, fallbackCalls)
        assertFalse(repo.getController(win2.windowId)!!.currentState().isMinimized)

        coordinator.onWindowDetached(win2.windowId)
    }

    private fun collectAllTextLabels(group: ViewGroup): List<String> {
        val out = ArrayList<String>()
        for (i in 0 until group.childCount) {
            when (val child = group.getChildAt(i)) {
                is TextView -> out.add(child.text.toString())
                is ViewGroup -> out.addAll(collectAllTextLabels(child))
            }
        }
        return out
    }

    private fun rectInRoot(root: ViewGroup, view: View): Rect {
        val rect = Rect(0, 0, view.width, view.height)
        root.offsetDescendantRectToMyCoords(view, rect)
        return rect
    }

    private fun dispatchTap(view: View) {
        val cx = view.width / 2f
        val cy = view.height / 2f
        val down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, cx, cy, 0)
        val up = MotionEvent.obtain(0L, 30L, MotionEvent.ACTION_UP, cx, cy, 0)
        view.dispatchTouchEvent(down)
        view.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }

    private fun dispatchDrag(view: View, deltaX: Float, deltaY: Float) {
        val sx = 100f
        val sy = 100f
        val down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, sx, sy, 0)
        val move = MotionEvent.obtain(0L, 20L, MotionEvent.ACTION_MOVE, sx + deltaX, sy + deltaY, 0)
        val up = MotionEvent.obtain(0L, 40L, MotionEvent.ACTION_UP, sx + deltaX, sy + deltaY, 0)
        view.dispatchTouchEvent(down)
        view.dispatchTouchEvent(move)
        view.dispatchTouchEvent(up)
        down.recycle()
        move.recycle()
        up.recycle()
    }

    private fun dispatchTouchDownAndMoveOutCancel(view: View) {
        val cx = view.width / 2f
        val cy = view.height / 2f
        val down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, cx, cy, 0)
        val moveOut = MotionEvent.obtain(0L, 20L, MotionEvent.ACTION_MOVE, -50f, -50f, 0)
        val up = MotionEvent.obtain(0L, 40L, MotionEvent.ACTION_UP, -50f, -50f, 0)
        view.dispatchTouchEvent(down)
        view.dispatchTouchEvent(moveOut)
        view.dispatchTouchEvent(up)
        down.recycle()
        moveOut.recycle()
        up.recycle()
    }

    private class FakeFreeformTaskGateway : FreeformTaskGateway {
        val tasks = LinkedHashMap<Int, FreeformTaskInfo>()
        val movedCalls = ArrayList<Pair<Int, Rect>>()
        val minimizedTaskIds = ArrayList<Int>()
        val restoredCalls = ArrayList<Pair<Int, Rect?>>()
        var failNextRestore = false

        override suspend fun findFreeformTask(packageName: String, userId: Int): FreeformTaskInfo? =
            tasks.values.firstOrNull { it.packageName == packageName && it.userId == userId }

        override suspend fun getFreeformTasks(): List<FreeformTaskInfo> =
            tasks.values.toList()

        override suspend fun moveFreeformTask(taskId: Int, bounds: Rect): ShizukuResult<Boolean> {
            movedCalls.add(taskId to Rect(bounds))
            tasks[taskId]?.let { existing ->
                tasks[taskId] = existing.copy(
                    left = bounds.left,
                    top = bounds.top,
                    right = bounds.right,
                    bottom = bounds.bottom
                )
            }
            return ShizukuResult.Success(true)
        }

        override suspend fun minimizeFreeformTask(taskId: Int): MinimizeTaskOutcome {
            minimizedTaskIds.add(taskId)
            return MinimizeTaskOutcome.MINIMIZED_DIRECTLY
        }

        override suspend fun restoreTaskToFreeform(taskId: Int, savedBounds: Rect?): ShizukuResult<Boolean> {
            if (failNextRestore) {
                failNextRestore = false
                return ShizukuResult.Failure("Task evicted")
            }
            restoredCalls.add(taskId to savedBounds?.let { Rect(it) })
            return ShizukuResult.Success(true)
        }
    }
}
