package com.skindows.freeform.utils

import android.os.Process
import android.os.UserHandle

object UserHandleCompat {
    fun getUserId(handle: UserHandle?): Int {
        if (handle == null) return 0
        return try {
            val method = UserHandle::class.java.getMethod("getIdentifier")
            (method.invoke(handle) as? Int) ?: 0
        } catch (_: Exception) {
            try {
                handle.hashCode()
            } catch (_: Exception) {
                0
            }
        }
    }

    fun getUserId(handle: UserHandle?, uid: Int): Int {
        val fromHandle = getUserId(handle)
        return if (fromHandle != 0) fromHandle else uid / 100000
    }

    fun myUserId(): Int = Process.myUid() / 100000
}
