package com.skindows.freeform.ui.floating

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.skindows.freeform.accessibility.KeepAliveService
import com.skindows.freeform.service.ForegroundService
import com.skindows.freeform.utils.ServiceUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.SkindowsTheme
import com.skindows.freeform.core.SkindowsApplication
import com.skindows.freeform.model.InstalledAppInfo
import com.skindows.freeform.ui.components.AppDrawableIcon
import com.skindows.freeform.utils.PackageUtils
import com.skindows.freeform.window.LaunchOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FloatingActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as SkindowsApplication
        val requestedTab = intent?.getStringExtra(ForegroundService.EXTRA_TAB)

        if (Settings.canDrawOverlays(this)) {
            if (KeepAliveService.isConnected.value || ServiceUtils.isForegroundServiceActive) {
                app.requestOpenControlCenter(requestedTab)
            } else {
                val svcIntent = Intent(this, ForegroundService::class.java).apply {
                    action = ForegroundService.ACTION_OPEN_CONTROL_CENTER
                    if (!requestedTab.isNullOrBlank()) {
                        putExtra(ForegroundService.EXTRA_TAB, requestedTab)
                    }
                }
                ServiceUtils.startForegroundServiceCompat(this, svcIntent)
            }
            finish()
            return
        }

        setContent {
            val favoriteEntities by app.profileRepository.favoriteApps.collectAsStateWithLifecycle(initialValue = emptyList())
            val windows by app.windowRepository.windows.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()

            var installedApps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
            LaunchedEffect(Unit) {
                installedApps = withContext(Dispatchers.IO) {
                    PackageUtils.loadInstalledApps(this@FloatingActivity)
                }
            }

            SkindowsTheme {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    QuickPickerDialogContent(
                        installedApps = installedApps,
                        favoriteKeys = favoriteEntities.map { "${it.packageName}:${it.userId}" }.toSet(),
                        minimizedWindows = windows.filter { it.isMinimized },
                        onRestoreWindow = { windowId ->
                            app.windowActionHandler.restore(windowId)
                            finish()
                        },
                        onLaunchApp = { appInfo ->
                            scope.launch {
                                when (val out = app.freeformLauncher.launchApp(
                                    packageName = appInfo.packageName,
                                    activityName = appInfo.activityName,
                                    userId = appInfo.userId
                                )) {
                                    is LaunchOutcome.Failed -> {
                                        Toast.makeText(this@FloatingActivity, out.reason, Toast.LENGTH_LONG).show()
                                    }
                                    else -> finish()
                                }
                            }
                        },
                        onClose = { finish() }
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickPickerDialogContent(
    installedApps: List<InstalledAppInfo>,
    favoriteKeys: Set<String>,
    minimizedWindows: List<com.skindows.freeform.window.WindowState>,
    onRestoreWindow: (String) -> Unit,
    onLaunchApp: (InstalledAppInfo) -> Unit,
    onClose: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var favoritesOnly by remember { mutableStateOf(false) }

    val filtered = remember(installedApps, favoriteKeys, query, favoritesOnly) {
        installedApps.filter { app ->
            val favMatch = !favoritesOnly || favoriteKeys.contains("${app.packageName}:${app.userId}")
            val queryMatch = query.isBlank() ||
                app.label.contains(query, ignoreCase = true) ||
                app.packageName.contains(query, ignoreCase = true)
            favMatch && queryMatch
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Abrir en ventana Skindows",
                style = MaterialTheme.typography.titleLarge
            )
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag("floating_picker_close")
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Cerrar selector")
            }
        }

        if (minimizedWindows.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Minimizadas (${minimizedWindows.size})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(minimizedWindows, key = { it.windowId }) { win ->
                    FilterChip(
                        selected = true,
                        onClick = { onRestoreWindow(win.windowId) },
                        label = { Text(win.appName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("floating_restore_${win.windowId}")
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            placeholder = { Text("Buscar aplicación...") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("floating_picker_search")
        )

        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !favoritesOnly,
                onClick = { favoritesOnly = false },
                label = { Text("Todas") },
                modifier = Modifier.testTag("floating_filter_all")
            )
            FilterChip(
                selected = favoritesOnly,
                onClick = { favoritesOnly = true },
                label = { Text("Favoritas") },
                modifier = Modifier.testTag("floating_filter_favorites")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
        ) {
            items(filtered, key = { "${it.packageName}:${it.userId}" }) { appInfo ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onLaunchApp(appInfo) }
                        .testTag("floating_launch_${appInfo.packageName}_${appInfo.userId}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(10.dp)
                    ) {
                        AppDrawableIcon(
                            drawable = appInfo.icon,
                            contentDescription = appInfo.label,
                            size = 40.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = appInfo.label,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = appInfo.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
