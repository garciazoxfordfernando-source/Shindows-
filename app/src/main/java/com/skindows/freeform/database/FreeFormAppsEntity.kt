package com.skindows.freeform.database

import androidx.room.ColumnInfo
import androidx.room.Entity

@Entity(
    tableName = "freeform_apps",
    primaryKeys = ["package_name", "user_id"]
)
data class FreeFormAppsEntity(
    @ColumnInfo(name = "package_name")
    val packageName: String,
    @ColumnInfo(name = "user_id")
    val userId: Int = 0,
    @ColumnInfo(name = "sort_num")
    val sortNum: Int = 0,
    @ColumnInfo(name = "is_favorite")
    val isFavorite: Boolean = true,
    @ColumnInfo(name = "aspect_ratio")
    val aspectRatio: String = "free",
    @ColumnInfo(name = "initial_size")
    val initialSize: String = "medium",
    @ColumnInfo(name = "width_dp")
    val widthDp: Int = 300,
    @ColumnInfo(name = "height_dp")
    val heightDp: Int = 460,
    @ColumnInfo(name = "custom_dpi")
    val customDpi: Int = 0,
    @ColumnInfo(name = "opacity")
    val opacity: Float = 1.0f,
    @ColumnInfo(name = "anti_fullscreen")
    val antiFullscreen: Boolean = true,
    @ColumnInfo(name = "preferred_orientation")
    val preferredOrientation: String = "portrait"
)
