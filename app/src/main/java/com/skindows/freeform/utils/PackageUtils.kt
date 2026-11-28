package com.skindows.freeform.utils

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Build
import android.os.UserManager
import com.skindows.freeform.model.InstalledAppInfo

object PackageUtils {

    private const val RESIZE_MODE_UNRESIZEABLE = 0

    fun isAppInstalled(context: Context, packageName: String, userId: Int = 0): Boolean {
        return try {
            val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
            val targetHandle = userManager?.userProfiles?.firstOrNull {
                UserHandleCompat.getUserId(it) == userId
            }
            if (launcherApps != null && targetHandle != null) {
                launcherApps.getApplicationInfo(packageName, 0, targetHandle)
                true
            } else {
                context.packageManager.getPackageInfo(packageName, 0)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    fun resolveLaunchActivity(context: Context, packageName: String, userId: Int = 0): String? {
        try {
            val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
            val handle = userManager?.userProfiles?.firstOrNull {
                UserHandleCompat.getUserId(it) == userId
            } ?: userManager?.userProfiles?.firstOrNull()
            if (launcherApps != null && handle != null) {
                val act = launcherApps.getActivityList(packageName, handle).firstOrNull()?.name
                if (!act.isNullOrBlank()) return act
            }
        } catch (_: Exception) {}

        return try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                setPackage(packageName)
            }
            context.packageManager.queryIntentActivities(intent, 0)
                .firstOrNull()?.activityInfo?.name
        } catch (_: Exception) {
            null
        }
    }

    fun isActivityResizable(
        context: Context,
        packageName: String,
        activityName: String
    ): Boolean {
        return try {
            val ai = context.packageManager.getActivityInfo(
                ComponentName(packageName, activityName),
                0
            )
            inspectActivityInfoResizable(ai)
        } catch (_: Throwable) {
            true
        }
    }

    internal fun inspectActivityInfoResizable(activityInfo: ActivityInfo): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return true
        return try {
            val field = ActivityInfo::class.java.getField("resizeMode")
            val mode = field.getInt(activityInfo)
            mode != RESIZE_MODE_UNRESIZEABLE
        } catch (_: Throwable) {
            true
        }
    }

    fun loadInstalledApps(context: Context): List<InstalledAppInfo> {
        val pm = context.packageManager
        val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
        val result = ArrayList<InstalledAppInfo>()
        val seenKeys = HashSet<String>()

        if (launcherApps != null && userManager != null) {
            userManager.userProfiles.forEach { profile ->
                val userId = UserHandleCompat.getUserId(profile)
                val list = try {
                    launcherApps.getActivityList(null, profile)
                } catch (_: Exception) {
                    emptyList()
                }
                list.forEach { info ->
                    val pkg = info.applicationInfo.packageName
                    val key = "$pkg:$userId"
                    if (pkg != context.packageName && seenKeys.add(key)) {
                        val isSystem = (info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                        val baseLabel = info.label?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                        val displayLabel = if (userId == 0) baseLabel else "$baseLabel (Perfil $userId)"
                        val icon = try {
                            info.getBadgedIcon(0)
                        } catch (_: Exception) {
                            try {
                                info.applicationInfo.loadIcon(pm)
                            } catch (_: Exception) {
                                null
                            }
                        }
                        val resizable = isActivityResizable(context, pkg, info.name)
                        result.add(
                            InstalledAppInfo(
                                packageName = pkg,
                                activityName = info.name,
                                label = displayLabel,
                                userId = userId,
                                isSystemApp = isSystem,
                                icon = icon,
                                supportsFreeformResizing = resizable
                            )
                        )
                    }
                }
            }
        }

        if (result.isEmpty()) {
            val mainIntent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
            val resolved = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
            resolved.forEach { ri ->
                val pkg = ri.activityInfo.packageName
                val key = "$pkg:0"
                if (pkg != context.packageName && seenKeys.add(key)) {
                    val isSystem = (ri.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    val label = ri.loadLabel(pm).toString().ifBlank { pkg }
                    val icon = try {
                        ri.loadIcon(pm)
                    } catch (_: Exception) {
                        null
                    }
                    result.add(
                        InstalledAppInfo(
                            packageName = pkg,
                            activityName = ri.activityInfo.name,
                            label = label,
                            userId = 0,
                            isSystemApp = isSystem,
                            icon = icon,
                            supportsFreeformResizing = inspectActivityInfoResizable(ri.activityInfo)
                        )
                    )
                }
            }
        }

        return result.sortedBy { it.label.lowercase() }
    }
}
