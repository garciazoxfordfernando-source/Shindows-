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
import java.io.BufferedReader
import java.io.InputStreamReader
import java.lang.reflect.Method
import java.util.concurrent.TimeUnit

@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
class ControlService : IControlService.Stub() {

    private var activityManagerObj: Any? = null
    private var activityTaskManagerObj: Any? = null

    private var canGetTasks = false
    private var canResizeTask = false
    private var canStartFromRecents = false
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

            val taskTarget = activityTaskManagerObj ?: activityManagerObj
            canGetTasks = taskTarget?.javaClass?.methods?.any { it.name == "getTasks" } == true
            canResizeTask = activityTaskManagerObj?.javaClass?.methods?.any {
                it.name == "resizeTask" && it.parameterTypes.size >= 2
            } == true
            canStartFromRecents = (activityTaskManagerObj?.javaClass?.methods?.any {
                it.name == "startActivityFromRecents"
            } == true) || (activityManagerObj?.javaClass?.methods?.any {
                it.name == "startActivityFromRecents" || it.name == "moveTaskToFront"
            } == true)
            canMoveTaskToBack = findMoveTaskToBackMethod(activityTaskManagerObj) != null ||
                findMoveTaskToBackMethod(activityManagerObj) != null

            taskTarget != null
        } catch (_: Throwable) {
            false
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

    private fun runShellProcess(command: String): Pair<Int, String> {
        var process: Process? = null
        return try {
            process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(8, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return -1 to "Timeout ejecutando comando"
            }
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val out = reader.use { it.readText() }
            process.exitValue() to out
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
                val resizeThree = atm.javaClass.methods.firstOrNull {
                    it.name == "resizeTask" && it.parameterTypes.size == 3
                }
                if (resizeThree != null) {
                    resizeThree.invoke(atm, taskId, rect, 0)
                    return true
                }
                val resizeTwo = atm.javaClass.methods.firstOrNull {
                    it.name == "resizeTask" && it.parameterTypes.size == 2
                }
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

        val atmMethod = findMoveTaskToBackMethod(activityTaskManagerObj)
        if (atmMethod != null && invokeMoveTaskToBack(activityTaskManagerObj!!, atmMethod, taskId)) {
            return MINIMIZE_DIRECT
        }
        val amMethod = findMoveTaskToBackMethod(activityManagerObj)
        if (amMethod != null && invokeMoveTaskToBack(activityManagerObj!!, amMethod, taskId)) {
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
            val setMode = ActivityOptions::class.java.getMethod(
                "setLaunchWindowingMode",
                Int::class.javaPrimitiveType
            )
            setMode.invoke(options, FreeformTaskInfo.WINDOWING_MODE_FREEFORM)
        } catch (_: Throwable) {
        }
        if (useBounds && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && right > left && bottom > top) {
            options.setLaunchBounds(Rect(left, top, right, bottom))
        }
        val bundle = options.toBundle()

        val atm = activityTaskManagerObj
        if (atm != null) {
            try {
                val m = atm.javaClass.methods.firstOrNull {
                    it.name == "startActivityFromRecents" && it.parameterTypes.size == 2
                }
                if (m != null) {
                    val res = m.invoke(atm, taskId, bundle)
                    if (res is Int && res >= 0) return true
                    if (res == null) return true
                }
            } catch (_: Throwable) {
            }
        }

        val am = activityManagerObj
        if (am != null) {
            try {
                val m = am.javaClass.methods.firstOrNull {
                    it.name == "startActivityFromRecents" && it.parameterTypes.size == 2
                }
                if (m != null) {
                    val res = m.invoke(am, taskId, bundle)
                    if (res is Int && res >= 0) return true
                }
            } catch (_: Throwable) {
            }
            try {
                val m = am.javaClass.methods.firstOrNull {
                    it.name == "moveTaskToFront" && it.parameterTypes.size >= 4
                }
                if (m != null) {
                    when (m.parameterTypes.size) {
                        4 -> m.invoke(am, taskId, 0, bundle, "com.android.shell")
                        5 -> m.invoke(am, null, "com.android.shell", taskId, 0, bundle)
                        else -> m.invoke(am, taskId, 0, bundle)
                    }
                    return true
                }
            } catch (_: Throwable) {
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
                val m1 = atm.javaClass.methods.firstOrNull {
                    it.name == "getTasks" && it.parameterTypes.size == 1
                }
                if (m1 != null) {
                    return m1.invoke(atm, 40) as? List<ActivityManager.RunningTaskInfo>
                }
                val m4 = atm.javaClass.methods.firstOrNull {
                    it.name == "getTasks" && it.parameterTypes.size == 4
                }
                if (m4 != null) {
                    return m4.invoke(atm, 40, false, false, Display.DEFAULT_DISPLAY) as? List<ActivityManager.RunningTaskInfo>
                }
            }
            val am = activityManagerObj
            if (am != null) {
                val m = am.javaClass.methods.firstOrNull {
                    it.name == "getTasks" && it.parameterTypes.size == 1
                }
                if (m != null) {
                    return m.invoke(am, 40) as? List<ActivityManager.RunningTaskInfo>
                }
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
                task.javaClass.getField("displayId").getInt(task)
            } catch (_: Throwable) {
                Display.DEFAULT_DISPLAY
            }

            val userId = try {
                task.javaClass.getField("userId").getInt(task)
            } catch (_: Throwable) {
                0
            }

            val isVisible = try {
                task.javaClass.getField("isVisible").getBoolean(task)
            } catch (_: Throwable) {
                true
            }

            val config = try {
                task.javaClass.getField("configuration").get(task) as? Configuration
            } catch (_: Throwable) {
                null
            } ?: return null

            val winConfig = config.javaClass.getField("windowConfiguration").get(config) ?: return null
            val windowingMode = winConfig.javaClass.getMethod("getWindowingMode").invoke(winConfig) as? Int ?: 0
            val bounds = winConfig.javaClass.getMethod("getBounds").invoke(winConfig) as? Rect ?: Rect()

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
    }
}
