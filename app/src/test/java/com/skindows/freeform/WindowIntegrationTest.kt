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
import com.skindows.freeform.core.DeviceCapabilities
import com.skindows.freeform.core.SkindowsPreferences
import com.skindows.freeform.core.WindowLaunchMode
import com.skindows.freeform.database.MyDatabase
import com.skindows.freeform.diagnostics.LocalLogRepository
import com.skindows.freeform.overlay.BubbleManager
import com.skindows.freeform.overlay.ChooseAppFloatingView
import com.skindows.freeform.overlay.FreeformDragBarView
import com.skindows.freeform.overlay.FreeformWindowControlsView
import com.skindows.freeform.repository.AppProfileRepository
import com.skindows.freeform.shizuku.MinimizeTaskOutcome
import com.skindows.freeform.shizuku.ShizukuCommandExecutor
import com.skindows.freeform.shizuku.ShizukuManager
import com.skindows.freeform.shizuku.ShizukuResult
import com.skindows.freeform.shizuku.ShizukuWindowBridge
import com.skindows.freeform.ui.MAIN_NAV_ROUTES
import com.skindows.freeform.ui.SkindowsRoute
import com.skindows.freeform.window.FreeformLaunchBoundsHelper
import com.skindows.freeform.window.FreeformLauncher
import com.skindows.freeform.window.FreeformTaskGateway
import com.skindows.freeform.window.FreeformWindowCoordinator
import com.skindows.freeform.window.WindowActionHandler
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
    fun `drag bar contains icon and app name with zero duplicate or embedded controls`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val logs = LocalLogRepository()
        val wmController = WindowManagerController(context, logs)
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
            onDragEnd = { dx, dy -> lastEndDelta = dx to dy }
        )

        val wSpec = View.MeasureSpec.makeMeasureSpec(bar.layoutParams.width, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(bar.layoutParams.height, View.MeasureSpec.EXACTLY)
        bar.rootContainer.measure(wSpec, hSpec)
        bar.rootContainer.layout(0, 0, bar.layoutParams.width, bar.layoutParams.height)

        // Anchored directly above the real Freeform window bounds
        assertEquals(120, bar.layoutParams.x)
        assertEquals(260 - bar.barHeightPx, bar.layoutParams.y)
        assertEquals(700, bar.layoutParams.width)

        // Ensure title bar contains only app name (no embedded Min button)
        val allTextLabels = collectAllTextLabels(bar.rootContainer)
        assertEquals(listOf("Galería"), allTextLabels)

        // Dragging the drag region moves the bar without clamping
        dispatchDrag(bar.dragHandleRegion, deltaX = -300f, deltaY = -400f)
        assertEquals(-300 to -400, lastMoveDelta)
        assertEquals(-300 to -400, lastEndDelta)
        assertEquals(120 - 300, bar.layoutParams.x)
        assertEquals(260 - bar.barHeightPx - 400, bar.layoutParams.y)
    }

    @Test
    fun `drag bar adapts width and internal distribution cleanly across ultra compact compact standard and wide windows`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val logs = LocalLogRepository()
        val wmController = WindowManagerController(context, logs)

        fun measureAndLayout(bar: FreeformDragBarView) {
            val wSpec = View.MeasureSpec.makeMeasureSpec(bar.layoutParams.width, View.MeasureSpec.EXACTLY)
            val hSpec = View.MeasureSpec.makeMeasureSpec(bar.layoutParams.height, View.MeasureSpec.EXACTLY)
            bar.rootContainer.measure(wSpec, hSpec)
            bar.rootContainer.layout(0, 0, bar.layoutParams.width, bar.layoutParams.height)
        }

        // Start with a narrow window below legacy 180dp (xhdpi density=2 -> 130dp = 260px)
        val narrowBounds = Rect(50, 180, 50 + 260, 780)
        val bar = FreeformDragBarView(
            context = context,
            windowId = "ff-adaptive-1",
            appName = "Navegador Muy Largo De Prueba",
            appIcon = null,
            initialWindowBounds = narrowBounds,
            wmController = wmController,
            onDragStart = {},
            onDragBy = { _, _ -> },
            onDragEnd = { _, _ -> }
        )

        // 1. Compact width: bar width must match exact window width (never protrude to 180dp)
        assertEquals(260, bar.layoutParams.width)
        measureAndLayout(bar)
        assertEquals(View.VISIBLE, bar.iconView.visibility)
        assertEquals(View.VISIBLE, bar.titleView.visibility)
        var iconRect = rectInRoot(bar.rootContainer, bar.iconView)
        var titleRect = rectInRoot(bar.rootContainer, bar.titleView)
        assertTrue(titleRect.right <= 260)
        assertTrue(iconRect.right <= titleRect.left)

        // 2. Resized in real time to ultra-compact (80dp = 160px)
        val ultraCompactBounds = Rect(50, 180, 50 + 160, 780)
        bar.syncToWindowBounds(ultraCompactBounds)
        assertEquals(160, bar.layoutParams.width)
        measureAndLayout(bar)
        assertEquals(View.VISIBLE, bar.iconView.visibility)
        assertEquals(View.GONE, bar.titleView.visibility)
        iconRect = rectInRoot(bar.rootContainer, bar.iconView)
        assertTrue("Icon must stay inside bar bounds", iconRect.left >= 0 && iconRect.right <= 160)

        // 3. Resized in real time to large/wide window (450dp = 900px)
        val wideBounds = Rect(100, 220, 100 + 900, 1220)
        bar.syncToWindowBounds(wideBounds)
        assertEquals(900, bar.layoutParams.width)
        assertEquals(100, bar.layoutParams.x)
        assertEquals(220 - bar.barHeightPx, bar.layoutParams.y)
        measureAndLayout(bar)
        assertEquals(View.VISIBLE, bar.iconView.visibility)
        assertEquals(View.VISIBLE, bar.titleView.visibility)
        iconRect = rectInRoot(bar.rootContainer, bar.iconView)
        titleRect = rectInRoot(bar.rootContainer, bar.titleView)
        assertTrue(titleRect.right <= 900)
        assertTrue(iconRect.right <= titleRect.left)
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

    @Test
    fun `main navigation exposes only Home Diagnostics and Settings`() {
        assertEquals(
            listOf(SkindowsRoute.Home, SkindowsRoute.Diagnostics, SkindowsRoute.Settings),
            MAIN_NAV_ROUTES
        )
    }

    @Test
    fun `coordinator resizeWindow and applyGlobalSize update task bounds sync bars and skip fixed windows`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ShadowSettings.setCanDrawOverlays(true)
        val logs = LocalLogRepository()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val wmController = WindowManagerController(context, logs)
        val repo = WindowRepository()
        val bubbleManager = BubbleManager(context, wmController, logs)
        val gateway = FakeFreeformTaskGateway()
        val prefs = SkindowsPreferences(context)

        val coordinator = FreeformWindowCoordinator(
            context = context,
            wmController = wmController,
            taskGateway = gateway,
            windowRepository = repo,
            bubbleManager = bubbleManager,
            preferences = prefs,
            logs = logs,
            scope = scope
        )

        val resizableTask = FreeformTaskInfo(
            taskId = 71,
            displayId = 0,
            userId = 0,
            packageName = "com.android.calculator2",
            activityName = "com.android.calculator2.Calculator",
            left = 60,
            top = 180,
            right = 660,
            bottom = 980,
            windowingMode = FreeformTaskInfo.WINDOWING_MODE_FREEFORM,
            isVisible = true
        )
        val fixedTask = FreeformTaskInfo(
            taskId = 72,
            displayId = 0,
            userId = 0,
            packageName = "com.example.fixed",
            activityName = "com.example.fixed.MainActivity",
            left = 100,
            top = 220,
            right = 600,
            bottom = 820,
            windowingMode = FreeformTaskInfo.WINDOWING_MODE_FREEFORM,
            isVisible = true
        )
        gateway.tasks[71] = resizableTask
        gateway.tasks[72] = fixedTask

        val winResizable = coordinator.registerLaunchedWindow(
            taskId = 71,
            displayId = 0,
            packageName = resizableTask.packageName,
            activityName = resizableTask.activityName,
            appName = "Calculadora",
            userId = 0,
            appIcon = null,
            initialBounds = Rect(resizableTask.left, resizableTask.top, resizableTask.right, resizableTask.bottom),
            supportsResizing = true,
            launchMode = WindowLaunchMode.SHIZUKU_FREEFORM,
            showDragBar = true,
            bubbleSizeDp = 56
        )
        val winFixed = coordinator.registerLaunchedWindow(
            taskId = 72,
            displayId = 0,
            packageName = fixedTask.packageName,
            activityName = fixedTask.activityName,
            appName = "Fija",
            userId = 0,
            appIcon = null,
            initialBounds = Rect(fixedTask.left, fixedTask.top, fixedTask.right, fixedTask.bottom),
            supportsResizing = false,
            launchMode = WindowLaunchMode.SHIZUKU_FREEFORM,
            showDragBar = true,
            bubbleSizeDp = 56
        )

        // Resize single compatible window (xhdpi density = 2f -> 280x420 dp = 560x840 px)
        val singleResult = coordinator.resizeWindow(winResizable.windowId, widthDp = 280, heightDp = 420)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(singleResult is ShizukuResult.Success)
        val updatedResizable = repo.getController(winResizable.windowId)!!.currentState()
        assertEquals(560, updatedResizable.width)
        assertEquals(840, updatedResizable.height)

        // Global resize applies to compatible window and skips fixed window cleanly
        val globalResult = coordinator.applyGlobalSizeToOpenWindows(widthDp = 320, heightDp = 460)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(2, globalResult.totalOpenWindows)
        assertEquals(1, globalResult.resizedCount)
        assertEquals(1, globalResult.skippedUnsupportedCount)
        assertEquals(0, globalResult.failedCount)

        val postGlobalResizable = repo.getController(winResizable.windowId)!!.currentState()
        val postGlobalFixed = repo.getController(winFixed.windowId)!!.currentState()
        assertEquals(640, postGlobalResizable.width)
        assertEquals(920, postGlobalResizable.height)
        assertEquals(500, postGlobalFixed.width)
        assertEquals(600, postGlobalFixed.height)

        coordinator.onWindowDetached(winResizable.windowId)
        coordinator.onWindowDetached(winFixed.windowId)
    }

    @Test
    fun `unified floating control center persists across tab switches collapse expand and window actions`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ShadowSettings.setCanDrawOverlays(true)
        val logs = LocalLogRepository()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val wmController = WindowManagerController(context, logs)
        val repo = WindowRepository()
        val actionHandler = WindowActionHandler(repo)
        val bubbleManager = BubbleManager(context, wmController, logs)
        val gateway = FakeFreeformTaskGateway()
        val prefs = SkindowsPreferences(context)
        val db = MyDatabase.getInstance(context)
        val profileRepo = AppProfileRepository(
            freeFormDao = db.freeFormAppsDao(),
            profileDao = db.windowProfileDao(),
            notificationDao = db.notificationAppsDao()
        )
        val shizukuManager = ShizukuManager(context, logs, scope)
        val bridge = ShizukuWindowBridge(shizukuManager, ShizukuCommandExecutor(shizukuManager), logs)
        val capabilities = DeviceCapabilities(context, shizukuManager)
        val coordinator = FreeformWindowCoordinator(
            context = context,
            wmController = wmController,
            taskGateway = gateway,
            windowRepository = repo,
            bubbleManager = bubbleManager,
            preferences = prefs,
            logs = logs,
            scope = scope
        )
        val launcher = FreeformLauncher(
            context = context,
            capabilities = capabilities,
            preferences = prefs,
            profileRepository = profileRepo,
            boundsHelper = FreeformLaunchBoundsHelper(context),
            shizukuBridge = bridge,
            windowRepository = repo,
            coordinator = coordinator,
            logs = logs
        )

        val task = FreeformTaskInfo(
            taskId = 88,
            displayId = 0,
            userId = 0,
            packageName = "com.android.settings",
            activityName = "com.android.settings.Settings",
            left = 80,
            top = 180,
            right = 680,
            bottom = 980,
            windowingMode = FreeformTaskInfo.WINDOWING_MODE_FREEFORM,
            isVisible = true
        )
        gateway.tasks[88] = task
        val activeWin = coordinator.registerLaunchedWindow(
            taskId = 88,
            displayId = 0,
            packageName = task.packageName,
            activityName = task.activityName,
            appName = "Ajustes",
            userId = 0,
            appIcon = null,
            initialBounds = Rect(task.left, task.top, task.right, task.bottom),
            supportsResizing = true,
            launchMode = WindowLaunchMode.SHIZUKU_FREEFORM,
            showDragBar = true,
            bubbleSizeDp = 56
        )

        var dismissCount = 0
        val controlCenter = ChooseAppFloatingView(
            context = context,
            wmController = wmController,
            profileRepository = profileRepo,
            windowRepository = repo,
            windowActionHandler = actionHandler,
            freeformLauncher = launcher,
            preferences = prefs,
            windowCoordinator = coordinator,
            deviceCapabilities = capabilities,
            shizukuManager = shizukuManager,
            logs = logs,
            onDismissed = { dismissCount += 1 }
        )

        controlCenter.show(sideLeft = true, initialTabKey = "APPS")
        waitUntilMainIdle { controlCenter.isShowing }

        val root = controlCenter.rootViewForTest!!
        assertTrue(controlCenter.isShowing)
        assertEquals(ChooseAppFloatingView.ControlTab.APPS, controlCenter.currentTab)

        // Switching tabs keeps overlay open and attached
        root.findViewWithTag<View>("cc_tab_windows").performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(controlCenter.isShowing)
        assertEquals(ChooseAppFloatingView.ControlTab.WINDOWS, controlCenter.currentTab)

        // Minimizing a window from the overlay keeps overlay open and preserves taskId in bubble
        val minBtn = root.findViewWithTag<View>("cc_win_minimize_${activeWin.windowId}")
        assertTrue("Minimize button must exist in Ventanas tab", minBtn != null)
        minBtn.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(controlCenter.isShowing)
        assertTrue(repo.getController(activeWin.windowId)!!.currentState().isMinimized)
        assertEquals(1, bubbleManager.activeBubbleCount())

        // Restoring from Ventanas tab keeps overlay open and restores taskId #88
        val restoreBtn = root.findViewWithTag<View>("cc_win_focus_or_restore_${activeWin.windowId}")
        restoreBtn.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(controlCenter.isShowing)
        assertFalse(repo.getController(activeWin.windowId)!!.currentState().isMinimized)
        assertEquals(listOf(88 to Rect(80, 180, 680, 980)), gateway.restoredCalls)

        // Switch to Sizes tab -> still open
        root.findViewWithTag<View>("cc_tab_sizes").performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(controlCenter.isShowing)
        assertEquals(ChooseAppFloatingView.ControlTab.SIZES, controlCenter.currentTab)

        // Collapse -> stays attached, hides expanded panel, shows draggable pill
        root.findViewWithTag<View>("cc_collapse_btn").performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(controlCenter.isShowing)
        assertTrue(controlCenter.isCollapsed)
        assertEquals(View.GONE, root.findViewWithTag<View>("cc_expanded_panel").visibility)
        val pill = root.findViewWithTag<View>("cc_collapsed_pill")
        assertEquals(View.VISIBLE, pill.visibility)

        // Tap pill -> expands back to exact active tab (SIZES)
        dispatchTap(pill)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(controlCenter.isShowing)
        assertFalse(controlCenter.isCollapsed)
        assertEquals(ChooseAppFloatingView.ControlTab.SIZES, controlCenter.currentTab)
        assertEquals(0, dismissCount)

        // Explicit close -> dismisses overlay cleanly
        root.findViewWithTag<View>("cc_close_btn").performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(controlCenter.isShowing)
        assertEquals(1, dismissCount)

        controlCenter.destroy()
        coordinator.onWindowDetached(activeWin.windowId)
    }

    @Test
    fun `drag bar samples teleport mode once per gesture instead of per move event`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val logs = LocalLogRepository()
        val wmController = WindowManagerController(context, logs)
        var teleportQueryCount = 0
        var moveCallbacks = 0
        var endCallbacks = 0

        val bar = FreeformDragBarView(
            context = context,
            windowId = "ff-teleport-1",
            appName = "Notas",
            appIcon = null,
            initialWindowBounds = Rect(100, 260, 700, 960),
            wmController = wmController,
            isTeleportMode = {
                teleportQueryCount += 1
                true
            },
            onDragStart = {},
            onDragBy = { _, _ -> moveCallbacks += 1 },
            onDragEnd = { _, _ -> endCallbacks += 1 }
        )

        val down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 120f, 120f, 0)
        val move1 = MotionEvent.obtain(0L, 16L, MotionEvent.ACTION_MOVE, 160f, 150f, 0)
        val move2 = MotionEvent.obtain(0L, 32L, MotionEvent.ACTION_MOVE, 220f, 200f, 0)
        val move3 = MotionEvent.obtain(0L, 48L, MotionEvent.ACTION_MOVE, 300f, 260f, 0)
        val up = MotionEvent.obtain(0L, 64L, MotionEvent.ACTION_UP, 300f, 260f, 0)
        bar.dragHandleRegion.dispatchTouchEvent(down)
        bar.dragHandleRegion.dispatchTouchEvent(move1)
        bar.dragHandleRegion.dispatchTouchEvent(move2)
        bar.dragHandleRegion.dispatchTouchEvent(move3)
        bar.dragHandleRegion.dispatchTouchEvent(up)
        listOf(down, move1, move2, move3, up).forEach { it.recycle() }

        assertEquals("isTeleportMode must be read exactly once on ACTION_DOWN", 1, teleportQueryCount)
        assertEquals("Teleport mode must skip onDragBy during ACTION_MOVE", 0, moveCallbacks)
        assertEquals(1, endCallbacks)
    }

    @Test
    fun `floating controls sit cleanly outside drag bar and await onPrepareBack using live taskId`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val logs = LocalLogRepository()
        val wmController = WindowManagerController(context, logs)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val shizukuManager = ShizukuManager(context, logs, scope)
        val executor = ShizukuCommandExecutor(shizukuManager)

        var currentTaskId = 0
        var prepareBackCalls = 0
        var minimizeCalls = 0
        val dragBarHeightPx = 76 // 38dp @ xhdpi

        val windowBounds = Rect(120, 260, 820, 1260)
        val controls = FreeformWindowControlsView(
            context = context,
            windowId = "ff-controls-1",
            taskIdProvider = { currentTaskId },
            dragBarHeightPx = dragBarHeightPx,
            initialWindowBounds = windowBounds,
            wmController = wmController,
            shizukuExecutor = executor,
            scope = scope,
            onMinimizeClick = { minimizeCalls += 1 },
            onPrepareBack = {
                prepareBackCalls += 1
                false
            }
        )

        val barTop = windowBounds.top - dragBarHeightPx
        val controlsBottom = controls.layoutParams.y + controls.controlsHeightPx
        assertTrue(
            "Controls must sit above the drag bar without overlapping when headroom exists",
            controlsBottom <= barTop
        )

        // When window moves near top edge, controls relocate beside right edge instead of overlapping bar
        val nearTopBounds = Rect(120, 20, 820, 920)
        controls.syncToWindowBounds(nearTopBounds)
        assertTrue(
            "Controls must avoid overlapping bar when placed near top screen edge",
            controls.layoutParams.x >= nearTopBounds.right
        )

        // Back button does nothing when live taskId <= 0
        controls.backButton.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, prepareBackCalls)

        // Back button picks up updated live taskId dynamically and waits for onPrepareBack
        currentTaskId = 55
        controls.backButton.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, prepareBackCalls)

        // Minimize button routes directly to callback
        controls.minimizeButton.performClick()
        assertEquals(1, minimizeCalls)
    }

    @Test
    fun `coordinator handles three simultaneous windows minimize restore and detach cleanly`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ShadowSettings.setCanDrawOverlays(true)
        val logs = LocalLogRepository()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val wmController = WindowManagerController(context, logs)
        val repo = WindowRepository()
        val bubbleManager = BubbleManager(context, wmController, logs)
        val gateway = FakeFreeformTaskGateway()
        val prefs = SkindowsPreferences(context)
        val coordinator = FreeformWindowCoordinator(
            context = context,
            wmController = wmController,
            taskGateway = gateway,
            windowRepository = repo,
            bubbleManager = bubbleManager,
            preferences = prefs,
            logs = logs,
            scope = scope
        )

        val launchedIds = (1..3).map { idx ->
            val taskId = 200 + idx
            val task = FreeformTaskInfo(
                taskId = taskId,
                displayId = 0,
                userId = 0,
                packageName = "com.example.app$idx",
                activityName = "com.example.app$idx.MainActivity",
                left = 40 * idx,
                top = 200 + 20 * idx,
                right = 540 + 40 * idx,
                bottom = 900 + 20 * idx,
                windowingMode = FreeformTaskInfo.WINDOWING_MODE_FREEFORM,
                isVisible = true
            )
            gateway.tasks[taskId] = task
            coordinator.registerLaunchedWindow(
                taskId = taskId,
                displayId = 0,
                packageName = task.packageName,
                activityName = task.activityName,
                appName = "App $idx",
                userId = 0,
                appIcon = null,
                initialBounds = Rect(task.left, task.top, task.right, task.bottom),
                supportsResizing = true,
                launchMode = WindowLaunchMode.SHIZUKU_FREEFORM,
                showDragBar = true,
                bubbleSizeDp = 56
            ).windowId
        }

        launchedIds.forEach { repo.getController(it)!!.minimizeToBubble() }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(3, bubbleManager.activeBubbleCount())

        repo.getController(launchedIds[1])!!.restoreFromBubble()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(2, bubbleManager.activeBubbleCount())
        assertFalse(repo.getController(launchedIds[1])!!.currentState().isMinimized)

        launchedIds.forEach { repo.getController(it)!!.detachBarAndUntrack() }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, bubbleManager.activeBubbleCount())
        assertTrue(repo.windows.value.isEmpty())
    }

    private fun waitUntilMainIdle(timeoutMs: Long = 2_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle()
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
