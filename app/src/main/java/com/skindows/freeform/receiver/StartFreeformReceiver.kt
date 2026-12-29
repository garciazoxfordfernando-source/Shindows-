package com.skindows.freeform.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.skindows.freeform.core.SkindowsApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class StartFreeformReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null || intent.action != ACTION_START_FREEFORM) return
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME)?.trim()
        val rawActivityName = intent.getStringExtra(EXTRA_ACTIVITY_NAME)?.trim()
        val userId = intent.getIntExtra(EXTRA_USER_ID, 0).coerceAtLeast(0)
        val rawUri = intent.getStringExtra(EXTRA_URI) ?: intent.getStringExtra(EXTRA_DEEPLINK)
        val action = intent.getStringExtra(EXTRA_ACTION)?.trim()

        if (packageName.isNullOrBlank() || !PACKAGE_REGEX.matches(packageName)) {
            return
        }
        val activityName = when {
            rawActivityName.isNullOrEmpty() -> null
            ACTIVITY_REGEX.matches(rawActivityName) -> rawActivityName
            else -> return
        }

        val parsedUri = rawUri?.trim()?.takeIf { it.isNotEmpty() }?.let { candidate ->
            try {
                val u = Uri.parse(candidate)
                if (u.scheme == "http" || u.scheme == "https" || u.scheme == "skindows") u else null
            } catch (_: Exception) {
                null
            }
        }

        val app = context.applicationContext as? SkindowsApplication ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            try {
                app.freeformLauncher.launchApp(
                    packageName = packageName,
                    activityName = activityName,
                    userId = userId,
                    deepLinkUri = parsedUri,
                    intentAction = action?.takeIf { ACTION_REGEX.matches(it) }
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_START_FREEFORM = "com.skindows.freeform.start_freeform"
        const val EXTRA_PACKAGE_NAME = "packageName"
        const val EXTRA_ACTIVITY_NAME = "activityName"
        const val EXTRA_USER_ID = "userId"
        const val EXTRA_URI = "uri"
        const val EXTRA_DEEPLINK = "deeplink"
        const val EXTRA_ACTION = "action"

        private val PACKAGE_REGEX = Regex("^[A-Za-z0-9._]+$")
        private val ACTIVITY_REGEX = Regex("^[A-Za-z0-9._/\$]+$")
        private val ACTION_REGEX = Regex("^[A-Za-z0-9._]+$")
    }
}
