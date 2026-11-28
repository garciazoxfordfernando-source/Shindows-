package com.skindows.freeform.ui.recent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.Minimize
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.SkindowsTheme
import com.skindows.freeform.core.SkindowsApplication
import com.skindows.freeform.ui.components.StatusPill
import com.skindows.freeform.window.WindowActionHandler
import com.skindows.freeform.window.WindowState

class RecentActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as SkindowsApplication

        setContent {
            val windows by app.windowRepository.windows.collectAsStateWithLifecycle()
            SkindowsTheme {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    RecentWindowsDialogContent(
                        windows = windows,
                        actionHandler = app.windowActionHandler,
                        onCloseDialog = { finish() }
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentWindowsDialogContent(
    windows: List<WindowState>,
    actionHandler: WindowActionHandler,
    onCloseDialog: () -> Unit
) {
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Centro Freeform",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = "${windows.count { !it.isMinimized }} activas · ${windows.count { it.isMinimized }} burbujas",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onCloseDialog,
                modifier = Modifier.testTag("recent_close_dialog_button")
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Cerrar diálogo")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (windows.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "No hay ventanas Freeform o burbujas activas en este momento.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
            ) {
                items(windows, key = { it.windowId }) { win ->
                    RecentWindowCard(win = win, actionHandler = actionHandler, onDone = onCloseDialog)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = { actionHandler.minimizeAll() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("recent_minimize_all_button")
                ) {
                    Icon(Icons.Rounded.Minimize, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Minimizar todo")
                }
                Button(
                    onClick = { actionHandler.restoreAll() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("recent_restore_all_button")
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Restaurar todo")
                }
            }
        }
    }
}

@Composable
private fun RecentWindowCard(
    win: WindowState,
    actionHandler: WindowActionHandler,
    onDone: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = win.appName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val taskText = if (win.taskId > 0) "Task #${win.taskId}" else "Sin taskId"
                    Text(
                        text = "${win.packageName} · $taskText · ${win.width}×${win.height}px",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                StatusPill(
                    label = if (win.isMinimized) "Burbuja" else "Freeform",
                    active = !win.isMinimized,
                    warning = win.isMinimized
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = {
                        if (win.isMinimized) actionHandler.restore(win.windowId)
                        else actionHandler.bringToFront(win.windowId)
                        onDone()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("recent_focus_restore_${win.windowId}")
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (win.isMinimized) "Recuperar" else "Al frente")
                }

                if (!win.isMinimized) {
                    FilledTonalIconButton(
                        onClick = { actionHandler.minimize(win.windowId) },
                        modifier = Modifier.testTag("recent_minimize_${win.windowId}")
                    ) {
                        Icon(Icons.Rounded.Minimize, contentDescription = "Minimizar a burbuja")
                    }
                }

                IconButton(
                    onClick = { actionHandler.detachOverlay(win.windowId) },
                    modifier = Modifier.testTag("recent_detach_${win.windowId}")
                ) {
                    Icon(Icons.Rounded.LayersClear, contentDescription = "Quitar superposición de Skindows")
                }
            }
        }
    }
}
