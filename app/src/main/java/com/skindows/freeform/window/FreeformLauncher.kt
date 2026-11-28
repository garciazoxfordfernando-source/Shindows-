package com.skindows.freeform.window

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Display
import com.skindows.freeform.bean.FreeformTaskInfo
import com.skindows.freeform.core.DeviceCapabilities
import com.skindows.freeform.core.SkindowsPreferences
import com.skindows.freeform.core.WindowLaunchMode
import com.skindows.freeform.diagnostics.LocalLogRepository
import com.skindows.freeform.repository.AppProfileRepository
import com.skindows.freeform.shizuku.ShizukuResult
import com.skindows.freeform.shizuku.ShizukuWindowBridge
import com.skindows.freeform.utils.PackageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

sealed interface LaunchOutcome {
    data class WindowOpened(val windowId: String, val mode: WindowLaunchMode, val taskId: Int) : LaunchOutcome
    data class LaunchedExternally(val mode: WindowLaunchMode, val note: String? = null) : LaunchOutcome
    data class Failed(val reason: String) : LaunchOutcome
}

class FreeformLauncher(
    private val context: Context,
    private val capabilities: DeviceCapabilities,
    private val preferences: SkindowsPreferences,
    private val profileRepository: AppProfileRepository,
    private val boundsHelper: FreeformLaunchBoundsHelper,
    private val shizukuBridge: ShizukuWindowBridge,
    private val windowRepository: WindowRepository,
    private val coordinator: FreeformWindowCoordinator,
    private val logs: LocalLogRepository
) {
    suspend fun launchApp(
        packageName: String,
        activityName: String? = null,
        userId: Int = 0,
        deepLinkUri: Uri? = null,
        intentAction: String? = null
    ): LaunchOutcome {
        val resolvedActivity = activityName?.takeIf { it.isNotBlank() }
            ?: withContext(Dispatchers.IO) { PackageUtils.resolveLaunchActivity(context, packageName, userId) }
            ?: return LaunchOutcome.Failed("No se encontró una actividad lanzable para $packageName.")

        // Si ya está minimizada como burbuja, recuperar exactamente su tarea original sin duplicar.
        val existingMinimized = windowRepository.windows.value.firstOrNull {
            it.packageName == packageName && it.userId == userId && it.isMinimized
        }
        if (existingMinimized != null) {
            windowRepository.getController(existingMinimized.windowId)?.restoreFromBubble()
            return LaunchOutcome.WindowOpened(
                windowId = existingMinimized.windowId,
                mode = existingMinimized.launchMode,
                taskId = existingMinimized.taskId
            )
        }

        val settings = preferences.current()
        val profile = withContext(Dispatchers.IO) { profileRepository.resolveProfile(packageName, userId) }
        val mode = capabilities.determineRecommendedLaunchMode()
        if (mode == WindowLaunchMode.UNAVAILABLE) {
            return LaunchOutcome.Failed("Esta versión de Android no admite ventanas Freeform.")
        }

        val widthDp = profile?.widthDp ?: settings.defaultWindowWidthDp
        val heightDp = profile?.heightDp ?: settings.defaultWindowHeightDp
        val initialBounds = boundsHelper.computeSuggestedLaunchBounds(
            widthDp = widthDp,
            heightDp = heightDp,
            cascadeOffsetIndex = windowRepository.windows.value.count { !it.isMinimized }
        )

        val appLabel = withContext(Dispatchers.IO) {
            try {
                val ai = context.packageManager.getApplicationInfo(packageName, 0)
                context.packageManager.getApplicationLabel(ai).toString()
            } catch (_: Exception) {
                packageName
            }
        }
        val appIcon = withContext(Dispatchers.IO) {
            try {
                context.packageManager.getApplicationIcon(packageName)
            } catch (_: Exception) {
                null
            }
        }
        val supportsResizing = withContext(Dispatchers.IO) {
            PackageUtils.isActivityResizable(context, packageName, resolvedActivity)
        }

        preferences.setLastLaunchedApp(packageName, resolvedActivity, userId)

        if (mode == WindowLaunchMode.SHIZUKU_FREEFORM) {
            val launchResult = shizukuBridge.launchNativeFreeformViaShizuku(
                packageName = packageName,
                activityName = resolvedActivity,
                userId = userId,
                initialBounds = initialBounds,
                deepLinkUri = deepLinkUri,
                action = intentAction
            )
            val shizukuSucceeded = launchResult is ShizukuResult.Success && launchResult.data
            if (!shizukuSucceeded) {
                // Intentar fallback nativo con ActivityOptions antes de fallar.
                val fallbackOk = launchNativeViaActivityOptions(packageName, resolvedActivity, initialBounds, deepLinkUri, intentAction)
                if (!fallbackOk) {
                    val reason = (launchResult as? ShizukuResult.Failure)?.reason
                        ?: "No se pudo lanzar $appLabel en ventana Freeform."
                    return LaunchOutcome.Failed(reason)
                }
            }

            // Buscar la tarea Freeform real creada por Android/OEM para vincular la barra y el taskId.
            val discoveredTask = awaitFreeformTask(packageName, userId)
            val realBounds = discoveredTask?.let { Rect(it.left, it.top, it.right, it.bottom) }
                ?.takeIf { it.width() > 0 && it.height() > 0 }
                ?: initialBounds

            val windowState = withContext(Dispatchers.Main.immediate) {
                coordinator.registerLaunchedWindow(
                    taskId = discoveredTask?.taskId ?: -1,
                    displayId = discoveredTask?.displayId ?: Display.DEFAULT_DISPLAY,
                    packageName = packageName,
                    activityName = resolvedActivity,
                    appName = appLabel,
                    userId = userId,
                    appIcon = appIcon,
                    initialBounds = realBounds,
                    supportsResizing = supportsResizing,
                    launchMode = WindowLaunchMode.SHIZUKU_FREEFORM,
                    showDragBar = settings.showTopDragBar,
                    bubbleSizeDp = settings.bubbleSizeDp
                )
            }
            return LaunchOutcome.WindowOpened(
                windowId = windowState.windowId,
                mode = WindowLaunchMode.SHIZUKU_FREEFORM,
                taskId = windowState.taskId
            )
        }

        // Sin Shizuku: usar ActivityOptions nativo directamente.
        val nativeOk = launchNativeViaActivityOptions(packageName, resolvedActivity, initialBounds, deepLinkUri, intentAction)
        if (!nativeOk) {
            return LaunchOutcome.Failed("Android rechazó abrir $appLabel en Freeform sin Shizuku.")
        }

        val note = if (Settings.canDrawOverlays(context)) {
            "Abierta con Freeform nativo del sistema. Conecta Shizuku para vincular la barra de arrastre y recuperar tareas."
        } else {
            "Abierta con Freeform nativo del sistema."
        }
        return LaunchOutcome.LaunchedExternally(WindowLaunchMode.NATIVE_FREEFORM, note)
    }

    fun launchNativeViaActivityOptions(
        packageName: String,
        activityName: String,
        bounds: Rect,
        deepLinkUri: Uri? = null,
        intentAction: String? = null
    ): Boolean {
        return try {
            val intent = Intent().apply {
                setClassName(packageName, activityName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (deepLinkUri != null) {
                    action = intentAction ?: Intent.ACTION_VIEW
                    data = deepLinkUri
                } else {
                    action = Intent.ACTION_MAIN
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
            }
            val options = ActivityOptions.makeBasic()
            try {
                val setMode = ActivityOptions::class.java.getMethod(
                    "setLaunchWindowingMode",
                    Int::class.javaPrimitiveType
                )
                setMode.invoke(options, FreeformTaskInfo.WINDOWING_MODE_FREEFORM)
            } catch (_: Throwable) {
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                options.setLaunchBounds(bounds)
            }
            context.startActivity(intent, options.toBundle())
            true
        } catch (t: Throwable) {
            logs.logError("FreeformLauncher", "Fallo lanzando Freeform vía ActivityOptions", t)
            false
        }
    }

    private suspend fun awaitFreeformTask(packageName: String, userId: Int): FreeformTaskInfo? {
        repeat(6) { attempt ->
            val task = shizukuBridge.findFreeformTask(packageName, userId)
            if (task != null && task.taskId > 0) return task
            if (attempt < 5) delay(150L)
        }
        return null
    }
}
