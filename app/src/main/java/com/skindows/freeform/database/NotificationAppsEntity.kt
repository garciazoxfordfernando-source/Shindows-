package com.skindows.freeform.database

import androidx.room.ColumnInfo
import androidx.room.Entity

@Entity(
    tableName = "notification_apps",
    primaryKeys = ["package_name", "user_id"]
)
data class NotificationAppsEntity(
    @ColumnInfo(name = "package_name")
    val packageName: String,
    @ColumnInfo(name = "user_id")
    val userId: Int = 0
)
