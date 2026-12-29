package com.skindows.freeform.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.skindowsDataStore: DataStore<Preferences> by preferencesDataStore(name = "skindows_settings")

enum class EdgeSide(val value: Int) {
    LEFT(0),
    RIGHT(1),
    BOTH(2);

    companion object {
        fun fromInt(value: Int): EdgeSide = entries.firstOrNull { it.value == value } ?: LEFT
    }
}

data class SkindowsSettings(
    val wizardCompleted: Boolean = false,
    val serviceType: Int = SERVICE_FOREGROUND,
    val showFloatingButton: Boolean = true,
    val showTopDragBar: Boolean = true,
    val floatingPositionSide: Int = -1,
    val floatingButtonAlpha: Float = 0.9f,
    val defaultWindowWidthDp: Int = 340,
    val defaultWindowHeightDp: Int = 520,
    val bubbleEnabled: Boolean = true,
    val bubbleSizeDp: Int = 56,
    val edgeGestureEnabled: Boolean = true,
    val edgeGestureSide: EdgeSide = EdgeSide.LEFT,
    val edgeGestureThicknessDp: Int = 18,
    val edgeGestureHeightPercent: Int = 45,
    val edgeGestureSensitivity: Float = 1.0f,
    val hideControlsInFullscreen: Boolean = true,
    val notifyFreeformEnabled: Boolean = false,
    val linkRouterEnabled: Boolean = false,
    val experimentalTeleportDragEnabled: Boolean = false,
    val controlCenterActive: Boolean = false,
    val lastControlTab: String = "APPS",
    val lastLaunchedPackage: String = "",
    val lastLaunchedActivity: String = "",
    val lastLaunchedUserId: Int = 0
) {
    companion object {
        const val SERVICE_ACCESSIBILITY = 0
        const val SERVICE_FOREGROUND = 1
    }
}

class SkindowsPreferences(private val context: Context) {

    private object Keys {
        val WIZARD_COMPLETED = booleanPreferencesKey("wizard_completed")
        val SERVICE_TYPE = intPreferencesKey("service_type")
        val SHOW_FLOATING_BUTTON = booleanPreferencesKey("show_floating_button")
        val SHOW_TOP_DRAG_BAR = booleanPreferencesKey("show_top_drag_bar")
        val FLOATING_SIDE = intPreferencesKey("floating_side")
        val FLOATING_ALPHA = floatPreferencesKey("floating_alpha")
        val DEFAULT_WIDTH_DP = intPreferencesKey("default_width_dp")
        val DEFAULT_HEIGHT_DP = intPreferencesKey("default_height_dp")
        val BUBBLE_ENABLED = booleanPreferencesKey("bubble_enabled")
        val BUBBLE_SIZE_DP = intPreferencesKey("bubble_size_dp")
        val EDGE_GESTURE_ENABLED = booleanPreferencesKey("edge_gesture_enabled")
        val EDGE_GESTURE_SIDE = intPreferencesKey("edge_gesture_side")
        val EDGE_GESTURE_THICKNESS = intPreferencesKey("edge_gesture_thickness")
        val EDGE_GESTURE_HEIGHT_PCT = intPreferencesKey("edge_gesture_height_pct")
        val EDGE_GESTURE_SENSITIVITY = floatPreferencesKey("edge_gesture_sensitivity")
        val HIDE_IN_FULLSCREEN = booleanPreferencesKey("hide_in_fullscreen")
        val NOTIFY_FREEFORM = booleanPreferencesKey("notify_freeform")
        val LINK_ROUTER = booleanPreferencesKey("link_router")
        val EXPERIMENTAL_TELEPORT = booleanPreferencesKey("experimental_teleport")
        val CONTROL_CENTER_ACTIVE = booleanPreferencesKey("control_center_active")
        val LAST_CONTROL_TAB = stringPreferencesKey("last_control_tab")
        val LAST_PKG = stringPreferencesKey("last_pkg")
        val LAST_ACTIVITY = stringPreferencesKey("last_activity")
        val LAST_USER_ID = intPreferencesKey("last_user_id")
    }

    val settingsFlow: Flow<SkindowsSettings> = context.skindowsDataStore.data.map { prefs ->
        SkindowsSettings(
            wizardCompleted = prefs[Keys.WIZARD_COMPLETED] ?: false,
            serviceType = prefs[Keys.SERVICE_TYPE] ?: SkindowsSettings.SERVICE_FOREGROUND,
            showFloatingButton = prefs[Keys.SHOW_FLOATING_BUTTON] ?: true,
            showTopDragBar = prefs[Keys.SHOW_TOP_DRAG_BAR] ?: true,
            floatingPositionSide = prefs[Keys.FLOATING_SIDE] ?: -1,
            floatingButtonAlpha = prefs[Keys.FLOATING_ALPHA] ?: 0.9f,
            defaultWindowWidthDp = prefs[Keys.DEFAULT_WIDTH_DP] ?: 340,
            defaultWindowHeightDp = prefs[Keys.DEFAULT_HEIGHT_DP] ?: 520,
            bubbleEnabled = prefs[Keys.BUBBLE_ENABLED] ?: true,
            bubbleSizeDp = prefs[Keys.BUBBLE_SIZE_DP] ?: 56,
            edgeGestureEnabled = prefs[Keys.EDGE_GESTURE_ENABLED] ?: true,
            edgeGestureSide = EdgeSide.fromInt(prefs[Keys.EDGE_GESTURE_SIDE] ?: 0),
            edgeGestureThicknessDp = prefs[Keys.EDGE_GESTURE_THICKNESS] ?: 18,
            edgeGestureHeightPercent = prefs[Keys.EDGE_GESTURE_HEIGHT_PCT] ?: 45,
            edgeGestureSensitivity = prefs[Keys.EDGE_GESTURE_SENSITIVITY] ?: 1.0f,
            hideControlsInFullscreen = prefs[Keys.HIDE_IN_FULLSCREEN] ?: true,
            notifyFreeformEnabled = prefs[Keys.NOTIFY_FREEFORM] ?: false,
            linkRouterEnabled = prefs[Keys.LINK_ROUTER] ?: false,
            experimentalTeleportDragEnabled = prefs[Keys.EXPERIMENTAL_TELEPORT] ?: false,
            controlCenterActive = prefs[Keys.CONTROL_CENTER_ACTIVE] ?: false,
            lastControlTab = prefs[Keys.LAST_CONTROL_TAB] ?: "APPS",
            lastLaunchedPackage = prefs[Keys.LAST_PKG] ?: "",
            lastLaunchedActivity = prefs[Keys.LAST_ACTIVITY] ?: "",
            lastLaunchedUserId = prefs[Keys.LAST_USER_ID] ?: 0
        )
    }

    suspend fun current(): SkindowsSettings = settingsFlow.first()

    suspend fun setWizardCompleted(completed: Boolean) {
        context.skindowsDataStore.edit { it[Keys.WIZARD_COMPLETED] = completed }
    }

    suspend fun setServiceType(type: Int) {
        context.skindowsDataStore.edit { it[Keys.SERVICE_TYPE] = type }
    }

    suspend fun setShowFloatingButton(show: Boolean) {
        context.skindowsDataStore.edit { it[Keys.SHOW_FLOATING_BUTTON] = show }
    }

    suspend fun setShowTopDragBar(show: Boolean) {
        context.skindowsDataStore.edit { it[Keys.SHOW_TOP_DRAG_BAR] = show }
    }

    suspend fun setBubbleEnabled(enabled: Boolean) {
        context.skindowsDataStore.edit { it[Keys.BUBBLE_ENABLED] = enabled }
    }

    suspend fun setBubbleSizeDp(sizeDp: Int) {
        context.skindowsDataStore.edit { it[Keys.BUBBLE_SIZE_DP] = sizeDp.coerceIn(44, 80) }
    }

    suspend fun setDefaultWindowSizeDp(widthDp: Int, heightDp: Int) {
        context.skindowsDataStore.edit {
            it[Keys.DEFAULT_WIDTH_DP] = widthDp.coerceIn(140, 1600)
            it[Keys.DEFAULT_HEIGHT_DP] = heightDp.coerceIn(180, 1800)
        }
    }

    suspend fun setEdgeGestureEnabled(enabled: Boolean) {
        context.skindowsDataStore.edit { it[Keys.EDGE_GESTURE_ENABLED] = enabled }
    }

    suspend fun setEdgeGestureSide(side: EdgeSide) {
        context.skindowsDataStore.edit { it[Keys.EDGE_GESTURE_SIDE] = side.value }
    }

    suspend fun setEdgeGestureThicknessDp(thicknessDp: Int) {
        context.skindowsDataStore.edit { it[Keys.EDGE_GESTURE_THICKNESS] = thicknessDp.coerceIn(8, 42) }
    }

    suspend fun setEdgeGestureHeightPercent(heightPct: Int) {
        context.skindowsDataStore.edit { it[Keys.EDGE_GESTURE_HEIGHT_PCT] = heightPct.coerceIn(20, 85) }
    }

    suspend fun setEdgeGestureSensitivity(sensitivity: Float) {
        context.skindowsDataStore.edit { it[Keys.EDGE_GESTURE_SENSITIVITY] = sensitivity.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setHideControlsInFullscreen(hide: Boolean) {
        context.skindowsDataStore.edit { it[Keys.HIDE_IN_FULLSCREEN] = hide }
    }

    suspend fun setNotifyFreeformEnabled(enabled: Boolean) {
        context.skindowsDataStore.edit { it[Keys.NOTIFY_FREEFORM] = enabled }
    }

    suspend fun setLinkRouterEnabled(enabled: Boolean) {
        context.skindowsDataStore.edit { it[Keys.LINK_ROUTER] = enabled }
    }

    suspend fun setExperimentalTeleportDragEnabled(enabled: Boolean) {
        context.skindowsDataStore.edit { it[Keys.EXPERIMENTAL_TELEPORT] = enabled }
    }

    suspend fun setControlCenterActive(active: Boolean) {
        context.skindowsDataStore.edit { it[Keys.CONTROL_CENTER_ACTIVE] = active }
    }

    suspend fun setLastControlTab(tab: String) {
        context.skindowsDataStore.edit { it[Keys.LAST_CONTROL_TAB] = tab }
    }

    suspend fun setLastLaunchedApp(packageName: String, activityName: String, userId: Int) {
        context.skindowsDataStore.edit {
            it[Keys.LAST_PKG] = packageName
            it[Keys.LAST_ACTIVITY] = activityName
            it[Keys.LAST_USER_ID] = userId
        }
    }
}
