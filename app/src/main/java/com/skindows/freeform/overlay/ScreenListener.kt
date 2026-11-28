package com.skindows.freeform.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.content.ContextCompat

class ScreenListener(private val context: Context) {

    interface ScreenStateListener {
        fun onScreenOn()
        fun onScreenOff()
        fun onUserPresent()
    }

    private var listener: ScreenStateListener? = null
    private var isRegistered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> listener?.onScreenOn()
                Intent.ACTION_SCREEN_OFF -> listener?.onScreenOff()
                Intent.ACTION_USER_PRESENT -> listener?.onUserPresent()
            }
        }
    }

    fun begin(stateListener: ScreenStateListener) {
        listener = stateListener
        if (isRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.RECEIVER_EXPORTED
        } else {
            0
        }
        ContextCompat.registerReceiver(context, receiver, filter, flags)
        isRegistered = true
    }

    fun unregister() {
        listener = null
        if (!isRegistered) return
        try {
            context.unregisterReceiver(receiver)
        } catch (_: Exception) {}
        isRegistered = false
    }
}
