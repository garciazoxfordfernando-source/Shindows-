package com.skindows.freeform.shizuku

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.view.Display
import com.skindows.freeform.IControlService
import com.skindows.freeform.bean.FreeformTaskInfo
import java.io.ByteArrayOutputStream
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
class ControlService : IControlService.Stub() {

    @Volatile
    private var activityManagerObj: Any? = null
    @Volatile
    private var activityTaskManagerObj: Any? = null

    @Volatile
    private var cachedAtmResizeThree: Method? = null
    @Volatile
    private var cachedAtmResizeTwo: Method? = null
    @Volatile
    private var cachedAtmGetTasksOne: Method? = null
    @Volatile
    private var cachedAtmGetTasksFour: Method? = null
    @Volatile
    private var cachedAmGetTasksOne: Method? = null
    @Volatile
    private var cachedAtmStartFromRecents: Method? = null
    @Volatile
    private var cachedAmStartFromRecents: Method? = null
    @Volatile
    private var cachedAmMoveTaskToFront: Method? = null
    @Volatile
    private var cachedAtmMoveToBack: Method? = null
    @Volatile
    private var cachedAmMoveToBack: Method? = null
    @Volatile
    private var cachedSetLaunchWindowingMode: Method? = null

    @Volatile
    private var cachedTaskDisplayIdField: Field? = null
    @Volatile
    private var cachedTaskUserIdField: Field? = null
    @Volatile
    private var cachedTaskIsVisibleField: Field? = null
    @Volatile
    private var cachedTaskConfigField: Field? = null
    @Volatile
    private var cachedWinConfigField: Field? = null
    @Volatile
    private var cachedGetWindowingMode: Method? = null
    @Volatile
    private var cachedGetBounds: Method? = null

    @Volatile
    private var canGetTasks = false
    @Volatile
    private var canResizeTask = false
    @Volatile
    private var canStartFromRecents = false
    @Volatile
    private var canMoveTaskToBack = false

    override fun init(): Boolean {
        return try {
            val smClass = Class.forName("android.os.ServiceManager")
            val getService = smClass.getDeclaredMethod("getService", String::class.java)

            val amBinder = getService.invoke(null, "activity") as? IBinder
            if (amBinder != null) {
                val iAmStub = Class.forName("android.app.IActivityManager\$Stub")
                activityManagerObj = iAmStub.getMethod("asInterface", IBinder::class.java).invoke(null, amBinder)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val atmBinder = getService.invoke(null, "activity_task") as? IBinder
                if (atmBinder != null) {
                    val iAtmStub = Class.forName("android.app.IActivityTaskManager\$Stub")
                    activityTaskManagerObj = iAtmStub.getMethod("asInterface", IBinder::class.java).invoke(null, atmBinder)
                }
            }

            cacheReflectionHandles()

            val taskTarget = activityTaskManagerObj ?: activityManagerObj
            canGetTasks = cachedAtmGetTasksOne != null || cachedAtmGetTasksFour != null || cachedAmGetTasksOne != null
            canResizeTask = cachedAtmResizeThree != null || cachedAtmResizeTwo != null
            canStartFromRecents = cachedAtmStartFromRecents != null ||
                cachedAmStartFromRecents != null ||
                cachedAmMoveTaskToFront != null
            canMoveTaskToBack = cachedAtmMoveToBack != null || cachedAmMoveToBack != null

            taskTarget != null
        } catch (_: Throwable) {
            false
        }
    }

    private fun cacheReflectionHandles() {
        val atm = activityTaskManagerObj
        val am = activityManagerObj

        if (atm != null) {
            val atmMethods = atm.javaClass.methods
            cachedAtmResizeThree = atmMethods.firstOrNull { it.name == "resizeTask" && it.parameterTypes.size == 3 }
            cachedAtmResizeTwo = atmMethods.firstOrNull { it.name == "resizeTask" && it.parameterTypes.size == 2 }
            cachedAtmGetTasksOne = atmMethods.firstOrNull { it.name == "getTasks" && it.parameterTypes.size == 1 }
            cachedAtmGetTasksFour = atmMethods.firstOrNull { it.name == "getTasks" && it.parameterTypes.size == 4 }
            cachedAtmStartFromRecents = atmMethods.firstOrNull {
                it.name == "startActivityFromRecents" && it.parameterTypes.size == 2
            }
            cachedAtmMoveToBack = findMoveTaskToBackMethod(atm)
        } else {
            cachedAtmResizeThree = null
            cachedAtmResizeTwo = null
            cachedAtmGetTasksOne = null
            cachedAtmGetTasksFour = null
            cachedAtmStartFromRecents = null
            cachedAtmMoveToBack = null
        }

        if (am != null) {
            val amMethods = am.javaClass.methods
            cachedAmGetTasksOne = amMethods.firstOrNull { it.name == "getTasks" && it.parameterTypes.size == 1 }
            cachedAmStartFromRecents = amMethods.firstOrNull {
                it.name == "startActivityFromRecents" && it.parameterTypes.size == 2
            }
            cachedAmMoveTaskToFront = amMethods.firstOrNull {
                it.name == "moveTaskToFront" && it.parameterTypes.size in 3..5
            }
            cachedAmMoveToBack = findMoveTaskToBackMethod(am)
        } else {
            cachedAmGetTasksOne = null
            cachedAmStartFromRecents = null
            cachedAmMoveTaskToFront = null
            cachedAmMoveToBack = null
        }

        cachedSetLaunchWindowingMode = try {
            ActivityOptions::class.java.getMethod("setLaunchWindowingMode", Int::class.javaPrimitiveType)
        } catch (_: Throwable) {
            null
        }

        val taskClass = ActivityManager.RunningTaskInfo::class.java
        cachedTaskDisplayIdField = findFieldOrNull(taskClass, "displayId")
        cachedTaskUserIdField = findFieldOrNull(taskClass, "userId")
        cachedTaskIsVisibleField = findFieldOrNull(taskClass, "isVisible")
        cachedTaskConfigField = findFieldOrNull(taskClass, "configuration")
        cachedWinConfigField = findFieldOrNull(Configuration::class.java, "windowConfiguration")
    }

    private fun findFieldOrNull(clazz: Class<*>, name: String): Field? {
        return try {
            clazz.getField(name)
        } catch (_: Throwable) {
            null
        }
    }

    override fun execShell(command: String?): Boolean {
        if (command.isNullOrBlank()) return false
        return runShellProcess(command).first == 0
    }

    override fun execShellWithOutput(command: String?): String {
        if (command.isNullOrBlank()) return ""
        val (code, output) = runShellProcess(command)
        return "exit=$code\n$output"
    }

    internal fun runShellProcess(command: String): Pair<Int, String> {
        var process: Process? = null
        return try {
            process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            val outputStream = ByteArrayOutputStream()
            val readerThread = thread(start = true, isDaemon = true, name = "skindows-sh-reader") {
                try {
                    process.inputStream.use { input ->
                        val buffer = ByteArray(4096)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            val remaining = MAX_SHELL_OUTPUT_BYTES - outputStream.size()
                            if (remaining > 0) {
                                outputStream.write(buffer, 0, minOf(read, remaining))
                            }
                        }
                    }
                } catch (_: Throwable) {
                }
            }
            val finished = process.waitFor(8, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                readerThread.join(500L)
                return -1 to "Timeout ejecutando comando"
            }
            readerThread.join(1_000L)
            process.exitValue() to outputStream.toString(Charsets.UTF_8.name())
        } catch (t: Throwable) {
            -1 to (t.message ?: "Error de shell")
        } finally {
            try {
                process?.destroy()
            } catch (_: Throwable) {}
        }
    }

    @Suppress("UNCHECKED_CAST")
    override fun getFreeformTasks(): List<FreeformTaskInfo> {
        val rawTasks = fetchRunningTasks() ?: return emptyList()
        val result = ArrayList<FreeformTaskInfo>()
        for (task in rawTasks) {
            val info = extractFreeformTaskInfo(task) ?: continue
            if (info.windowingMode == FreeformTaskInfo.WINDOWING_MODE_FREEFORM) {
                result.add(info)
            }
        }
        return result
    }

    override fun findFreeformTask(packageName: String?, userId: Int): FreeformTaskInfo? {
        if (packageName.isNullOrBlank()) return null
        val tasks = getFreeformTasks()
        return tasks.firstOrNull { it.packageName == packageName && it.userId == userId }
            ?: tasks.firstOrNull { it.packageName == packageName }
    }

    override fun moveOrResizeFreeformTask(taskId: Int, left: Int, top: Int, right: Int, bottom: Int): Boolean {
        if (taskId <= 0 || right <= left || bottom <= top) return false
        val atm = activityTaskManagerObj
        if (atm != null) {
            try {
                val rect = Rect(left, top, right, bottom)
                val resizeThree = cachedAtmResizeThree
                if (resizeThree != null) {
                    resizeThree.invoke(atm, taskId, rect, 0)
                    return true
                }
                val resizeTwo = cachedAtmResizeTwo
                if (resizeTwo != null) {
                    resizeTwo.invoke(atm, taskId, rect)
                    return true
                }
            } catch (_: Throwable) {
            }
        }
        val (exitCode, _) = runShellProcess("am task resize $taskId $left $top $right $bottom")
        return exitCode == 0
    }

    /**
     * Minimizes a Freeform task without closing or killing its process.
     * Return codes:
     *   1 = hidden directly via system moveTaskToBack / moveRootTaskToBack API
     *   2 = minimized via Android Home fallback (task kept alive in Recents; OEMs that pin freeform over Home may require native minimize)
     *   0 = operation rejected or unsupported
     */
    override fun minimizeFreeformTask(taskId: Int): Int {
        if (taskId <= 0) return MINIMIZE_FAILED

        val atm = activityTaskManagerObj
        val atmMethod = cachedAtmMoveToBack
        if (atm != null && atmMethod != null && invokeMoveTaskToBack(atm, atmMethod, taskId)) {
            return MINIMIZE_DIRECT
        }
        val am = activityManagerObj
        val amMethod = cachedAmMoveToBack
        if (am != null && amMethod != null && invokeMoveTaskToBack(am, amMethod, taskId)) {
            return MINIMIZE_DIRECT
        }

        // Honest non-destructive fallback: send Home intent without closing or killing the task.
        val (exitCode, _) = runShellProcess(
            "am start -a android.intent.action.MAIN -c android.intent.category.HOME"
        )
        return if (exitCode == 0) MINIMIZE_HOME_FALLBACK else MINIMIZE_FAILED
    }

    override fun restoreTaskToFreeform(
        taskId: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        useBounds: Boolean
    ): Boolean {
        if (taskId <= 0) return false
        val options = ActivityOptions.makeBasic()
        try {
            cachedSetLaunchWindowingMode?.invoke(options, FreeformTaskInfo.WINDOWING_MODE_FREEFORM)
        } catch (_: Throwable) {
        }
        if (useBounds && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && right > left && bottom > top) {
            options.setLaunchBounds(Rect(left, top, right, bottom))
        }
        val bundle = options.toBundle()

        val atm = activityTaskManagerObj
        val atmRecents = cachedAtmStartFromRecents
        if (atm != null && atmRecents != null) {
            try {
                val res = atmRecents.invoke(atm, taskId, bundle)
                if (res is Int && res >= 0) return true
                if (res == null) return true
            } catch (_: Throwable) {
            }
        }

        val am = activityManagerObj
        if (am != null) {
            val amRecents = cachedAmStartFromRecents
            if (amRecents != null) {
                try {
                    val res = amRecents.invoke(am, taskId, bundle)
                    if (res is Int && res >= 0) return true
                } catch (_: Throwable) {
                }
            }
            val moveToFront = cachedAmMoveTaskToFront
            if (moveToFront != null) {
                try {
                    when (moveToFront.parameterTypes.size) {
                        3 -> moveToFront.invoke(am, taskId, 0, bundle)
                        4 -> moveToFront.invoke(am, taskId, 0, bundle, "com.android.shell")
                        5 -> moveToFront.invoke(am, null, "com.android.shell", taskId, 0, bundle)
                        else -> return false
                    }
                    return true
                } catch (_: Throwable) {
                }
            }
        }

        return false
    }

    override fun getCapabilitiesSummary(): String {
        val atmOk = activityTaskManagerObj != null
        val amOk = activityManagerObj != null
        return "atm=$atmOk,am=$amOk,tasks=$canGetTasks,resize=$canResizeTask,recents=$canStartFromRecents,moveToBack=$canMoveTaskToBack,api=${Build.VERSION.SDK_INT}"
    }

    @Suppress("UNCHECKED_CAST")
    private fun fetchRunningTasks(): List<ActivityManager.RunningTaskInfo>? {
        try {
            val atm = activityTaskManagerObj
            if (atm != null) {
                val m1 = cachedAtmGetTasksOne
                if (m1 != null) {
                    return m1.invoke(atm, 40) as? List<ActivityManager.RunningTaskInfo>
                }
                val m4 = cachedAtmGetTasksFour
                if (m4 != null) {
                    return m4.invoke(atm, 40, false, false, Display.DEFAULT_DISPLAY) as? List<ActivityManager.RunningTaskInfo>
                }
            }
            val am = activityManagerObj
            val amGet = cachedAmGetTasksOne
            if (am != null && amGet != null) {
                return amGet.invoke(am, 40) as? List<ActivityManager.RunningTaskInfo>
            }
        } catch (_: Throwable) {
        }
        return null
    }

    private fun extractFreeformTaskInfo(task: ActivityManager.RunningTaskInfo): FreeformTaskInfo? {
        return try {
            val taskId = task.taskId
            val pkg = task.topActivity?.packageName
                ?: task.baseActivity?.packageName
                ?: return null
            val act = task.topActivity?.className
                ?: task.baseActivity?.className
                ?: ""

            val displayId = try {
                cachedTaskDisplayIdField?.getInt(task) ?: Display.DEFAULT_DISPLAY
            } catch (_: Throwable) {
                Display.DEFAULT_DISPLAY
            }

            val userId = try {
                cachedTaskUserIdField?.getInt(task) ?: 0
            } catch (_: Throwable) {
                0
            }

            val isVisible = try {
                cachedTaskIsVisibleField?.getBoolean(task) ?: true
            } catch (_: Throwable) {
                true
            }

            val config = try {
                cachedTaskConfigField?.get(task) as? Configuration
            } catch (_: Throwable) {
                null
            } ?: return null

            val winConfig = cachedWinConfigField?.get(config) ?: return null
            val getWinMode = cachedGetWindowingMode ?: winConfig.javaClass.getMethod("getWindowingMode").also {
                cachedGetWindowingMode = it
            }
            val getBounds = cachedGetBounds ?: winConfig.javaClass.getMethod("getBounds").also {
                cachedGetBounds = it
            }
            val windowingMode = getWinMode.invoke(winConfig) as? Int ?: 0
            val bounds = getBounds.invoke(winConfig) as? Rect ?: Rect()

            FreeformTaskInfo(
                taskId = taskId,
                displayId = displayId,
                userId = userId,
                packageName = pkg,
                activityName = act,
                left = bounds.left,
                top = bounds.top,
                right = bounds.right,
                bottom = bounds.bottom,
                windowingMode = windowingMode,
                isVisible = isVisible
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun findMoveTaskToBackMethod(target: Any?): Method? {
        if (target == null) return null
        return target.javaClass.methods.firstOrNull { m ->
            (m.name == "moveTaskToBack" || m.name == "moveRootTaskToBack") &&
                m.parameterTypes.isNotEmpty() &&
                m.parameterTypes[0] == Int::class.javaPrimitiveType
        }
    }

    private fun invokeMoveTaskToBack(target: Any, method: Method, taskId: Int): Boolean {
        return try {
            val res = when (method.parameterTypes.size) {
                1 -> method.invoke(target, taskId)
                2 -> method.invoke(target, taskId, true)
                else -> return false
            }
            res as? Boolean ?: true
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        const val MINIMIZE_FAILED = 0
        const val MINIMIZE_DIRECT = 1
        const val MINIMIZE_HOME_FALLBACK = 2
        private const val MAX_SHELL_OUTPUT_BYTES = 64 * 1024
    }
}
