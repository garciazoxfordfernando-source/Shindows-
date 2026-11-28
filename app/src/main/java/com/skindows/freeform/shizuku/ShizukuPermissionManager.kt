package com.skindows.freeform.shizuku

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import rikka.sui.Sui

class ShizukuPermissionManager {
    fun isSuiProvider(): Boolean {
        return try {
            Sui.isSui()
        } catch (_: Throwable) {
            false
        }
    }

    fun isBinderAlive(): Boolean {
        return try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }
    }

    fun isPreV11(): Boolean {
        return try {
            Shizuku.isPreV11()
        } catch (_: Throwable) {
            false
        }
    }

    fun hasPermission(): Boolean {
        return try {
            if (!isBinderAlive() || isPreV11()) return false
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
    }

    fun shouldShowRationale(): Boolean {
        return try {
            if (!isBinderAlive() || isPreV11()) return false
            Shizuku.shouldShowRequestPermissionRationale()
        } catch (_: Throwable) {
            false
        }
    }

    fun requestPermission(requestCode: Int = REQUEST_CODE_SHIZUKU): Boolean {
        return try {
            if (!isBinderAlive() || isPreV11()) return false
            if (hasPermission()) return true
            Shizuku.requestPermission(requestCode)
            true
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        const val REQUEST_CODE_SHIZUKU = 1001
    }
}
