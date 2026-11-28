package com.skindows.freeform.launcher

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.skindows.freeform.core.SkindowsApplication
import com.skindows.freeform.window.LaunchOutcome
import kotlinx.coroutines.launch

class ShortcutLaunchActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent?.getStringExtra(EXTRA_PACKAGE)?.trim()
        val act = intent?.getStringExtra(EXTRA_ACTIVITY)?.trim()
        val userId = intent?.getIntExtra(EXTRA_USER_ID, 0) ?: 0

        if (pkg.isNullOrBlank()) {
            finish()
            return
        }

        val app = application as SkindowsApplication
        lifecycleScope.launch {
            val outcome = app.freeformLauncher.launchApp(pkg, act, userId)
            if (outcome is LaunchOutcome.Failed) {
                Toast.makeText(this@ShortcutLaunchActivity, outcome.reason, Toast.LENGTH_LONG).show()
            }
            finish()
        }
    }

    companion object {
        const val EXTRA_PACKAGE = "skindows_pkg"
        const val EXTRA_ACTIVITY = "skindows_act"
        const val EXTRA_USER_ID = "skindows_user"
    }
}
