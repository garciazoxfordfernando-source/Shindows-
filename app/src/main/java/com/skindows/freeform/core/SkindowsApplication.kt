package com.skindows.freeform.core

import android.app.Application
import android.content.Context
import android.os.Build
import com.skindows.freeform.database.MyDatabase
import com.skindows.freeform.diagnostics.DiagnosticManager
import com.skindows.freeform.diagnostics.LocalLogRepository
import com.skindows.freeform.launcher.AppShortcutManager
import com.skindows.freeform.memory.ResourceMonitor
import com.skindows.freeform.overlay.BubbleManager
import com.skindows.freeform.repository.AppProfileRepository
import com.skindows.freeform.shizuku.ShizukuCommandExecutor
import com.skindows.freeform.shizuku.ShizukuFreeformCapabilities
import com.skindows.freeform.shizuku.ShizukuManager
import com.skindows.freeform.shizuku.ShizukuWindowBridge
import com.skindows.freeform.window.FreeformLaunchBoundsHelper
import com.skindows.freeform.window.FreeformLauncher
import com.skindows.freeform.window.FreeformWindowCoordinator
import com.skindows.freeform.window.ShizukuTaskGateway
import com.skindows.freeform.window.WindowActionHandler
import com.skindows.freeform.window.WindowLifecycleManager
import com.skindows.freeform.window.WindowManagerController
import com.skindows.freeform.window.WindowRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.lsposed.hiddenapibypass.HiddenApiBypass

class SkindowsApplication : Application() {

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var logs: LocalLogRepository
        private set
    lateinit var preferences: SkindowsPreferences
        private set
    lateinit var database: MyDatabase
        private set
    lateinit var profileRepository: AppProfileRepository
        private set
    lateinit var shizukuManager: ShizukuManager
        private set
    lateinit var shizukuExecutor: ShizukuCommandExecutor
        private set
    lateinit var shizukuWindowBridge: ShizukuWindowBridge
        private set
    lateinit var deviceCapabilities: DeviceCapabilities
        private set
    lateinit var diagnosticManager: DiagnosticManager
        private set
    lateinit var boundsHelper: FreeformLaunchBoundsHelper
        private set
    lateinit var wmController: WindowManagerController
        private set
    lateinit var windowRepository: WindowRepository
        private set
    lateinit var windowActionHandler: WindowActionHandler
        private set
    lateinit var windowLifecycleManager: WindowLifecycleManager
        private set
    lateinit var bubbleManager: BubbleManager
        private set
    lateinit var windowCoordinator: FreeformWindowCoordinator
        private set
    lateinit var freeformLauncher: FreeformLauncher
        private set
    lateinit var resourceMonitor: ResourceMonitor
        private set
    lateinit var appShortcutManager: AppShortcutManager
        private set

    private val _controlCenterRequests = MutableSharedFlow<String?>(extraBufferCapacity = 8)
    val controlCenterRequests: SharedFlow<String?> = _controlCenterRequests.asSharedFlow()

    fun requestOpenControlCenter(tabKey: String? = null) {
        _controlCenterRequests.tryEmit(tabKey)
    }

    override fun attachBaseContext(base: Context?) {
        super.attachBaseContext(base)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                HiddenApiBypass.addHiddenApiExemptions("")
            } catch (_: Throwable) {}
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this

        logs = LocalLogRepository(maxEntries = 200)
        preferences = SkindowsPreferences(this)
        database = MyDatabase.getInstance(this)
        profileRepository = AppProfileRepository(
            freeFormDao = database.freeFormAppsDao(),
            profileDao = database.windowProfileDao(),
            notificationDao = database.notificationAppsDao()
        )

        shizukuManager = ShizukuManager(this, logs, applicationScope)
        shizukuExecutor = ShizukuCommandExecutor(shizukuManager)
        shizukuWindowBridge = ShizukuWindowBridge(shizukuManager, shizukuExecutor, logs)
        deviceCapabilities = DeviceCapabilities(this, shizukuManager)
        diagnosticManager = DiagnosticManager(deviceCapabilities, logs)

        boundsHelper = FreeformLaunchBoundsHelper(this)
        wmController = WindowManagerController(this, logs)
        windowRepository = WindowRepository()
        windowActionHandler = WindowActionHandler(windowRepository)
        windowLifecycleManager = WindowLifecycleManager(windowRepository)
        bubbleManager = BubbleManager(this, wmController, logs)

        lateinit var launcherRef: FreeformLauncher
        windowCoordinator = FreeformWindowCoordinator(
            context = this,
            wmController = wmController,
            taskGateway = ShizukuTaskGateway(shizukuWindowBridge),
            windowRepository = windowRepository,
            bubbleManager = bubbleManager,
            preferences = preferences,
            logs = logs,
            scope = applicationScope,
            shizukuExecutor = shizukuExecutor,
            fallbackLauncher = { pkg, act, _, bounds ->
                launcherRef.launchNativeViaActivityOptions(pkg, act, bounds)
            }
        )

        freeformLauncher = FreeformLauncher(
            context = this,
            capabilities = deviceCapabilities,
            preferences = preferences,
            profileRepository = profileRepository,
            boundsHelper = boundsHelper,
            shizukuBridge = shizukuWindowBridge,
            windowRepository = windowRepository,
            coordinator = windowCoordinator,
            logs = logs
        ).also { launcherRef = it }

        resourceMonitor = ResourceMonitor(this, windowRepository, bubbleManager, shizukuManager)
        appShortcutManager = AppShortcutManager(this)

        shizukuManager.initialize()
        applicationScope.launch {
            shizukuManager.state.collectLatest { state ->
                if (state.isControlServiceReady) {
                    val caps = shizukuWindowBridge.probeCapabilities()
                    deviceCapabilities.updateShizukuCapabilities(caps)
                } else {
                    deviceCapabilities.updateShizukuCapabilities(ShizukuFreeformCapabilities())
                }
                diagnosticManager.refresh()
            }
        }
        logs.logInfo("SkindowsApp", "Skindows inicializado para Freeform nativo (API ${Build.VERSION.SDK_INT}).")
    }

    companion object {
        @Volatile
        var instance: SkindowsApplication? = null
            private set
    }
}
