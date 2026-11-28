package com.skindows.freeform.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.skindows.freeform.database.WindowProfileEntity
import com.skindows.freeform.model.InstalledAppInfo
import com.skindows.freeform.ui.components.AppDrawableIcon
import com.skindows.freeform.ui.components.ProfileEditorDialog
import com.skindows.freeform.ui.components.SectionHeader

private enum class AppsFilter(val label: String) {
    USER("Usuario"),
    ALL("Todas"),
    FAVORITES("Favoritas"),
    SYSTEM("Sistema")
}

@Composable
fun AppsScreen(
    apps: List<InstalledAppInfo>,
    profiles: List<WindowProfileEntity>,
    isLoading: Boolean,
    onLaunchApp: (InstalledAppInfo) -> Unit,
    onToggleFavorite: (InstalledAppInfo) -> Unit,
    onToggleNotificationForwarding: (InstalledAppInfo) -> Unit,
    onPinShortcut: (InstalledAppInfo) -> Unit,
    onSaveProfile: (WindowProfileEntity) -> Unit,
    onDeleteProfile: (String, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(AppsFilter.USER) }
    var editingApp by remember { mutableStateOf<InstalledAppInfo?>(null) }

    val profileMap = remember(profiles) {
        profiles.associateBy { "${it.packageName}:${it.userId}" }
    }

    val filtered = remember(apps, query, filter) {
        apps.filter { app ->
            val filterOk = when (filter) {
                AppsFilter.ALL -> true
                AppsFilter.USER -> !app.isSystemApp
                AppsFilter.SYSTEM -> app.isSystemApp
                AppsFilter.FAVORITES -> app.isFavorite
            }
            val queryOk = query.isBlank() ||
                app.label.contains(query, ignoreCase = true) ||
                app.packageName.contains(query, ignoreCase = true)
            filterOk && queryOk
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 840.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            SectionHeader(
                title = "Aplicaciones instaladas",
                subtitle = "${filtered.size} visibles · Abre en Freeform nativo o configura su tamaño inicial"
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = { Text("Buscar por nombre o paquete...") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("apps_search_input")
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AppsFilter.entries) { item ->
                    FilterChip(
                        selected = filter == item,
                        onClick = { filter = item },
                        label = { Text(item.label) },
                        modifier = Modifier.testTag("apps_filter_${item.name.lowercase()}")
                    )
                }
            }
        }

        if (isLoading) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { "${it.packageName}:${it.userId}" }) { app ->
                    val hasProfile = profileMap.containsKey("${app.packageName}:${app.userId}")
                    val compatNote = if (!app.supportsFreeformResizing) " · No redimensionable por manifiesto" else ""
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 840.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                AppDrawableIcon(
                                    drawable = app.icon,
                                    contentDescription = app.label,
                                    size = 44.dp
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = app.packageName + (if (hasProfile) " · Tamaño personalizado" else "") + compatNote,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when {
                                            !app.supportsFreeformResizing -> MaterialTheme.colorScheme.error
                                            hasProfile -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                FilledTonalIconButton(
                                    onClick = { onLaunchApp(app) },
                                    modifier = Modifier.testTag("apps_launch_${app.packageName}_${app.userId}")
                                ) {
                                    Icon(Icons.Rounded.OpenInNew, contentDescription = "Abrir ${app.label} en Freeform")
                                }
                            }

                            Spacer(Modifier.height(6.dp))
                            Row(
                                horizontalArrangement = Arrangement.End,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                IconButton(
                                    onClick = { onToggleFavorite(app) },
                                    modifier = Modifier.testTag("apps_fav_${app.packageName}_${app.userId}")
                                ) {
                                    Icon(
                                        imageVector = if (app.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                        contentDescription = if (app.isFavorite) "Quitar favorita" else "Marcar favorita",
                                        tint = if (app.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { editingApp = app },
                                    modifier = Modifier.testTag("apps_profile_${app.packageName}_${app.userId}")
                                ) {
                                    Icon(Icons.Rounded.Tune, contentDescription = "Definir tamaño inicial")
                                }
                                IconButton(
                                    onClick = { onToggleNotificationForwarding(app) },
                                    modifier = Modifier.testTag("apps_notif_${app.packageName}_${app.userId}")
                                ) {
                                    Icon(
                                        imageVector = if (app.isNotificationForwarding) Icons.Rounded.Notifications else Icons.Rounded.NotificationsOff,
                                        contentDescription = "Notificaciones en Freeform",
                                        tint = if (app.isNotificationForwarding) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { onPinShortcut(app) },
                                    modifier = Modifier.testTag("apps_shortcut_${app.packageName}_${app.userId}")
                                ) {
                                    Icon(Icons.Rounded.AddToHomeScreen, contentDescription = "Crear acceso directo en Freeform")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingApp?.let { target ->
        val existing = profileMap["${target.packageName}:${target.userId}"]
        ProfileEditorDialog(
            appLabel = target.label,
            packageName = target.packageName,
            userId = target.userId,
            initialProfile = existing,
            onSave = {
                onSaveProfile(it)
                editingApp = null
            },
            onDelete = if (existing != null) {
                {
                    onDeleteProfile(target.packageName, target.userId)
                    editingApp = null
                }
            } else null,
            onDismiss = { editingApp = null }
        )
    }
}
