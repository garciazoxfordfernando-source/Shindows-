package com.skindows.freeform.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.skindows.freeform.database.WindowProfileEntity
import com.skindows.freeform.diagnostics.CapabilityLevel
import com.skindows.freeform.model.InitialWindowSize
import kotlin.math.roundToInt

@Composable
fun AppDrawableIcon(
    drawable: Drawable?,
    contentDescription: String?,
    size: Dp = 42.dp,
    modifier: Modifier = Modifier
) {
    val imageBitmap = remember(drawable) {
        drawable?.let { d ->
            try {
                if (d is BitmapDrawable && d.bitmap != null) {
                    d.bitmap.asImageBitmap()
                } else {
                    val w = d.intrinsicWidth.coerceIn(48, 128)
                    val h = d.intrinsicHeight.coerceIn(48, 128)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    d.setBounds(0, 0, canvas.width, canvas.height)
                    d.draw(canvas)
                    bmp.asImageBitmap()
                }
            } catch (_: Throwable) {
                null
            }
        }
    }

    if (imageBitmap != null) {
        Image(
            bitmap = imageBitmap,
            contentDescription = contentDescription,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(12.dp))
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primaryContainer)
        ) {
            Icon(
                imageVector = Icons.Rounded.Apps,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
fun StatusPill(
    label: String,
    active: Boolean,
    warning: Boolean = false,
    modifier: Modifier = Modifier
) {
    val dotColor = when {
        active -> StatusSuccess
        warning -> StatusWarning
        else -> StatusError
    }
    val containerColor = when {
        active -> StatusSuccess.copy(alpha = 0.14f)
        warning -> StatusWarning.copy(alpha = 0.14f)
        else -> StatusError.copy(alpha = 0.14f)
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = containerColor,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun CapabilityBadge(level: CapabilityLevel, modifier: Modifier = Modifier) {
    val (label, color) = when (level) {
        CapabilityLevel.AVAILABLE -> "DISPONIBLE" to StatusSuccess
        CapabilityLevel.PARTIAL -> "PARCIAL" to StatusWarning
        CapabilityLevel.UNAVAILABLE -> "NO DISP." to StatusError
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.16f),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold
            ),
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ProfileEditorDialog(
    appLabel: String,
    packageName: String,
    userId: Int,
    initialProfile: WindowProfileEntity?,
    onSave: (WindowProfileEntity) -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var initialSize by remember(initialProfile) {
        mutableStateOf(InitialWindowSize.fromKey(initialProfile?.initialSize))
    }
    var widthDp by remember(initialProfile) {
        mutableIntStateOf((initialProfile?.widthDp ?: 340).coerceIn(220, 760))
    }
    var heightDp by remember(initialProfile) {
        mutableIntStateOf((initialProfile?.heightDp ?: 520).coerceIn(260, 960))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(text = "Tamaño inicial: $appLabel", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "$packageName (u$userId)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Define únicamente las dimensiones sugeridas al abrir la app en Freeform. Después de abrirla, Android y el fabricante controlan libremente el redimensionamiento y la adaptación.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text("Tamaño inicial", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        InitialWindowSize.COMPACT,
                        InitialWindowSize.MEDIUM,
                        InitialWindowSize.LARGE
                    ).forEach { preset ->
                        FilterChip(
                            selected = initialSize == preset,
                            onClick = {
                                initialSize = preset
                                when (preset) {
                                    InitialWindowSize.COMPACT -> { widthDp = 280; heightDp = 400 }
                                    InitialWindowSize.MEDIUM -> { widthDp = 340; heightDp = 520 }
                                    InitialWindowSize.LARGE -> { widthDp = 420; heightDp = 640 }
                                    InitialWindowSize.CUSTOM -> Unit
                                }
                            },
                            label = { Text(preset.label) },
                            modifier = Modifier.testTag("profile_size_${preset.key}")
                        )
                    }
                }

                Text(
                    text = "Dimensiones iniciales: ${widthDp}dp × ${heightDp}dp",
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = widthDp.toFloat(),
                    onValueChange = {
                        initialSize = InitialWindowSize.CUSTOM
                        widthDp = it.roundToInt()
                    },
                    valueRange = 220f..760f,
                    modifier = Modifier.testTag("profile_width_slider")
                )
                Slider(
                    value = heightDp.toFloat(),
                    onValueChange = {
                        initialSize = InitialWindowSize.CUSTOM
                        heightDp = it.roundToInt()
                    },
                    valueRange = 260f..960f,
                    modifier = Modifier.testTag("profile_height_slider")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        WindowProfileEntity(
                            packageName = packageName,
                            userId = userId,
                            aspectRatio = "free",
                            initialSize = initialSize.key,
                            widthDp = widthDp,
                            heightDp = heightDp,
                            customDpi = 0,
                            opacity = 1.0f,
                            antiFullscreen = false,
                            preferredOrientation = "auto"
                        )
                    )
                },
                modifier = Modifier.testTag("profile_save_button")
            ) {
                Text("Guardar tamaño")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("profile_delete_button")
                    ) {
                        Text("Eliminar", color = StatusError)
                    }
                }
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("profile_cancel_button")
                ) {
                    Text("Cancelar")
                }
            }
        }
    )
}
