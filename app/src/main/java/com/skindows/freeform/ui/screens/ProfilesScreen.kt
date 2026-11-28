package com.skindows.freeform.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusError
import com.skindows.freeform.database.WindowProfileEntity
import com.skindows.freeform.model.InstalledAppInfo
import com.skindows.freeform.ui.components.AppDrawableIcon
import com.skindows.freeform.ui.components.ProfileEditorDialog
import com.skindows.freeform.ui.components.SectionHeader

@Composable
fun ProfilesScreen(
    profiles: List<WindowProfileEntity>,
    installedApps: List<InstalledAppInfo>,
    onSaveProfile: (WindowProfileEntity) -> Unit,
    onDeleteProfile: (String, Int) -> Unit,
    onLaunchApp: (InstalledAppInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    val appMap = remember(installedApps) {
        installedApps.associateBy { "${it.packageName}:${it.userId}" }
    }
    var editingProfile by remember { mutableStateOf<WindowProfileEntity?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
            ) {
                SectionHeader(
                    title = "Tamaños iniciales",
                    subtitle = "Sugerencia de dimensiones iniciales al abrir cada app en Freeform nativo, sin restringir ni forzar su comportamiento posterior."
                )
            }
        }

        if (profiles.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                ) {
                    Text(
                        text = "No tienes tamaños iniciales personalizados. Ve a Aplicaciones y toca el icono de ajustes de cualquier app para sugerir un tamaño inicial de apertura.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            items(profiles, key = { "${it.packageName}:${it.userId}" }) { profile ->
                val appInfo = appMap["${profile.packageName}:${profile.userId}"]
                val label = appInfo?.label ?: profile.packageName
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(14.dp)
                    ) {
                        AppDrawableIcon(
                            drawable = appInfo?.icon,
                            contentDescription = label,
                            size = 42.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Apertura inicial: ${profile.widthDp}×${profile.heightDp}dp",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (appInfo != null) {
                            FilledTonalIconButton(
                                onClick = { onLaunchApp(appInfo) },
                                modifier = Modifier.testTag("profiles_launch_${profile.packageName}_${profile.userId}")
                            ) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = "Abrir en Freeform")
                            }
                        }
                        IconButton(
                            onClick = { editingProfile = profile },
                            modifier = Modifier.testTag("profiles_edit_${profile.packageName}_${profile.userId}")
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Editar tamaño")
                        }
                        IconButton(
                            onClick = { onDeleteProfile(profile.packageName, profile.userId) },
                            modifier = Modifier.testTag("profiles_delete_${profile.packageName}_${profile.userId}")
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Eliminar perfil", tint = StatusError)
                        }
                    }
                }
            }
        }
    }

    editingProfile?.let { current ->
        val label = appMap["${current.packageName}:${current.userId}"]?.label ?: current.packageName
        ProfileEditorDialog(
            appLabel = label,
            packageName = current.packageName,
            userId = current.userId,
            initialProfile = current,
            onSave = {
                onSaveProfile(it)
                editingProfile = null
            },
            onDelete = {
                onDeleteProfile(current.packageName, current.userId)
                editingProfile = null
            },
            onDismiss = { editingProfile = null }
        )
    }
}
