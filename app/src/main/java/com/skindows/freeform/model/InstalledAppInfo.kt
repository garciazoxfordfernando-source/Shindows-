package com.skindows.freeform.model

import android.graphics.drawable.Drawable

data class InstalledAppInfo(
    val packageName: String,
    val activityName: String,
    val label: String,
    val userId: Int,
    val isSystemApp: Boolean,
    val icon: Drawable? = null,
    val isFavorite: Boolean = false,
    val isNotificationForwarding: Boolean = false,
    val supportsFreeformResizing: Boolean = true
)
