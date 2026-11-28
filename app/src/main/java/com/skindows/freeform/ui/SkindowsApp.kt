package com.skindows.freeform.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.skindows.freeform.ui.screens.AppsScreen
import com.skindows.freeform.ui.screens.DiagnosticsScreen
import com.skindows.freeform.ui.screens.HomeScreen
import com.skindows.freeform.ui.screens.ProfilesScreen
import com.skindows.freeform.ui.screens.SettingsScreen
import com.skindows.freeform.ui.screens.WindowsScreen
import com.skindows.freeform.ui.wizard.SetupWizardScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
sealed interface SkindowsRoute {
    @Serializable data object Home : SkindowsRoute
    @Serializable data object Apps : SkindowsRoute
    @Serializable data object Windows : SkindowsRoute
    @Serializable data object Profiles : SkindowsRoute
    @Serializable data object Diagnostics : SkindowsRoute
    @Serializable data object Settings : SkindowsRoute
}

private data class NavDestinationItem(
    val route: SkindowsRoute,
    val label: String,
    val icon: ImageVector,
    val tag: String
)

private val NAV_ITEMS = listOf(
    NavDestinationItem(SkindowsRoute.Home, "Inicio", Icons.Rounded.Home, "nav_home"),
    NavDestinationItem(SkindowsRoute.Apps, "Apps", Icons.Rounded.Apps, "nav_apps"),
    NavDestinationItem(SkindowsRoute.Windows, "Ventanas", Icons.Rounded.Layers, "nav_windows"),
    NavDestinationItem(SkindowsRoute.Profiles, "Tamaños", Icons.Rounded.Tune, "nav_profiles"),
    NavDestinationItem(SkindowsRoute.Diagnostics, "Diagnóst.", Icons.Rounded.Build, "nav_diagnostics"),
    NavDestinationItem(SkindowsRoute.Settings, "Ajustes", Icons.Rounded.Settings, "nav_settings")
)

@Composable
fun SkindowsApp(
    viewModel: SkindowsViewModel,
    onRequestNotificationPermission: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val shizukuState by viewModel.shizukuState.collectAsStateWithLifecycle()
    val deviceStatus by viewModel.deviceStatus.collectAsStateWithLifecycle()
    val logEntries by viewModel.logEntries.collectAsStateWithLifecycle()
    val windows by viewModel.windows.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
    val resources by viewModel.resources.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()
    var showWizardManually by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = showWizardManually && settings.wizardCompleted) {
        showWizardManually = false
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val showingWizard = !settings.wizardCompleted || showWizardManually
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    fun navigateTo(route: SkindowsRoute) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!showingWizard && !useRail) {
                    NavigationBar {
                        NAV_ITEMS.forEach { item ->
                            val selected = currentDestination?.hasRoute(item.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(item.route) },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = {
                                    Text(
                                        text = item.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                alwaysShowLabel = false,
                                modifier = Modifier.testTag(item.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            if (showingWizard) {
                SetupWizardScreen(
                    shizukuState = shizukuState,
                    deviceStatus = deviceStatus,
                    onRefreshStatus = viewModel::refreshDiagnostics,
                    onOpenShizuku = viewModel::openShizukuAppOrStore,
                    onRequestShizukuPermission = viewModel::requestShizukuPermission,
                    onOpenOverlaySettings = viewModel::openOverlaySettings,
                    onRequestNotificationsPermission = onRequestNotificationPermission,
                    onStartService = viewModel::startForegroundEngine,
                    onOpenPracticeWindow = viewModel::openPracticeWindow,
                    onFinishWizard = {
                        viewModel.setWizardCompleted(true)
                        showWizardManually = false
                    },
                    modifier = Modifier.padding(innerPadding)
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail {
                            NAV_ITEMS.forEach { item ->
                                val selected = currentDestination?.hasRoute(item.route::class) == true
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTo(item.route) },
                                    icon = { Icon(item.icon, contentDescription = item.label) },
                                    label = { Text(item.label, maxLines = 1) },
                                    modifier = Modifier.testTag("${item.tag}_rail")
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = SkindowsRoute.Home,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable<SkindowsRoute.Home> {
                            HomeScreen(
                                shizukuState = shizukuState,
                                deviceStatus = deviceStatus,
                                resources = resources,
                                windows = windows,
                                favoriteApps = installedApps.filter { it.isFavorite },
                                onRefresh = viewModel::refreshDiagnostics,
                                onRequestShizuku = viewModel::requestShizukuPermission,
                                onStartService = viewModel::startForegroundEngine,
                                onStopService = viewModel::stopForegroundEngine,
                                onOpenOverlaySettings = viewModel::openOverlaySettings,
                                onOpenWizard = { showWizardManually = true },
                                onOpenPractice = viewModel::openPracticeWindow,
                                onLaunchApp = viewModel::launchApp,
                                onNavigateToApps = { navigateTo(SkindowsRoute.Apps) },
                                onNavigateToWindows = { navigateTo(SkindowsRoute.Windows) }
                            )
                        }
                        composable<SkindowsRoute.Apps> {
                            AppsScreen(
                                apps = installedApps,
                                profiles = profiles,
                                isLoading = isLoadingApps,
                                onLaunchApp = viewModel::launchApp,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onToggleNotificationForwarding = viewModel::toggleNotificationForwarding,
                                onPinShortcut = viewModel::pinAppShortcut,
                                onSaveProfile = viewModel::saveProfile,
                                onDeleteProfile = viewModel::deleteProfile
                            )
                        }
                        composable<SkindowsRoute.Windows> {
                            WindowsScreen(
                                windows = windows,
                                onBringToFront = viewModel::bringWindowToFront,
                                onMinimize = viewModel::minimizeWindow,
                                onRestore = viewModel::restoreWindow,
                                onDetachOverlay = viewModel::detachOverlay,
                                onMinimizeAll = viewModel::minimizeAllWindows,
                                onRestoreAll = viewModel::restoreAllWindows
                            )
                        }
                        composable<SkindowsRoute.Profiles> {
                            ProfilesScreen(
                                profiles = profiles,
                                installedApps = installedApps,
                                onSaveProfile = viewModel::saveProfile,
                                onDeleteProfile = viewModel::deleteProfile,
                                onLaunchApp = viewModel::launchApp
                            )
                        }
                        composable<SkindowsRoute.Diagnostics> {
                            DiagnosticsScreen(
                                deviceStatus = deviceStatus,
                                logEntries = logEntries,
                                onRefresh = viewModel::refreshDiagnostics,
                                onReconnectShizuku = viewModel::reconnectShizuku,
                                onClearLogs = viewModel::clearLogs,
                                onExportLogsText = viewModel::exportLogsText,
                                onCopiedMessage = {
                                    uiScope.launch {
                                        snackbarHostState.showSnackbar("Registros copiados al portapapeles.")
                                    }
                                }
                            )
                        }
                        composable<SkindowsRoute.Settings> {
                            SettingsScreen(
                                settings = settings,
                                deviceStatus = deviceStatus,
                                onUpdateShowFloatingButton = viewModel::updateShowFloatingButton,
                                onUpdateShowTopDragBar = viewModel::updateShowTopDragBar,
                                onUpdateBubbleEnabled = viewModel::updateBubbleEnabled,
                                onUpdateBubbleSizeDp = viewModel::updateBubbleSizeDp,
                                onUpdateEdgeGestureEnabled = viewModel::updateEdgeGestureEnabled,
                                onUpdateEdgeGestureSide = viewModel::updateEdgeGestureSide,
                                onUpdateEdgeGestureThicknessDp = viewModel::updateEdgeGestureThicknessDp,
                                onUpdateEdgeGestureHeightPercent = viewModel::updateEdgeGestureHeightPercent,
                                onUpdateEdgeGestureSensitivity = viewModel::updateEdgeGestureSensitivity,
                                onUpdateHideInFullscreen = viewModel::updateHideControlsInFullscreen,
                                onUpdateNotifyFreeform = viewModel::updateNotifyFreeformEnabled,
                                onUpdateLinkRouter = viewModel::updateLinkRouterEnabled,
                                onUpdateExperimentalTeleportDrag = viewModel::updateExperimentalTeleportDragEnabled,
                                onUpdateServiceType = viewModel::updateServiceType,
                                onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                                onOpenNotificationSettings = viewModel::openNotificationListenerSettings,
                                onOpenOverlaySettings = viewModel::openOverlaySettings,
                                onOpenAppInfo = viewModel::openAppInfoSettings,
                                onOpenWizard = { showWizardManually = true },
                                onOpenPractice = viewModel::openPracticeWindow
                            )
                        }
                    }
                }
            }
        }
    }
}
