package com.skindows.freeform.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.example.ui.theme.SkindowsTheme
import com.skindows.freeform.core.SkindowsApplication
import kotlinx.coroutines.launch

class LinkRouterActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = extractValidatedUri(intent)
        if (uri == null) {
            finish()
            return
        }

        val candidates = resolveBrowserOrAppTargets(uri)

        setContent {
            SkindowsTheme {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    tonalElevation = 6.dp,
                    modifier = Modifier.padding(16.dp)
                ) {
                    LinkChooserContent(
                        uriString = uri.toString(),
                        targets = candidates,
                        onOpenNormal = { pkg, act ->
                            openNormally(uri, pkg, act)
                            finish()
                        },
                        onOpenInSkindows = { pkg, act ->
                            val app = application as SkindowsApplication
                            lifecycleScope.launch {
                                app.freeformLauncher.launchApp(
                                    packageName = pkg,
                                    activityName = act,
                                    userId = 0,
                                    deepLinkUri = uri,
                                    intentAction = Intent.ACTION_VIEW
                                )
                                finish()
                            }
                        },
                        onDismiss = { finish() }
                    )
                }
            }
        }
    }

    private fun extractValidatedUri(incoming: Intent?): Uri? {
        if (incoming?.action != Intent.ACTION_VIEW) return null
        val data = incoming.data ?: return null
        val scheme = data.scheme?.lowercase() ?: return null
        return if (scheme == "http" || scheme == "https") data else null
    }

    private fun resolveBrowserOrAppTargets(uri: Uri): List<LinkTarget> {
        val queryIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val list = packageManager.queryIntentActivities(queryIntent, PackageManager.MATCH_DEFAULT_ONLY)
        return list
            .filter { it.activityInfo.packageName != packageName }
            .distinctBy { it.activityInfo.packageName }
            .map {
                LinkTarget(
                    packageName = it.activityInfo.packageName,
                    activityName = it.activityInfo.name,
                    label = it.loadLabel(packageManager).toString()
                )
            }
    }

    private fun openNormally(uri: Uri, packageName: String, activityName: String) {
        try {
            val viewIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                setClassName(packageName, activityName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(viewIntent)
        } catch (t: Throwable) {
            Toast.makeText(this, "No se pudo abrir el enlace: ${t.message}", Toast.LENGTH_SHORT).show()
        }
    }

    data class LinkTarget(
        val packageName: String,
        val activityName: String,
        val label: String
    )

    companion object {
        fun setComponentEnabled(context: Context, enabled: Boolean) {
            val component = ComponentName(context, LinkRouterActivity::class.java)
            val state = if (enabled) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            context.packageManager.setComponentEnabledSetting(
                component,
                state,
                PackageManager.DONT_KILL_APP
            )
        }
    }
}

@Composable
private fun LinkChooserContent(
    uriString: String,
    targets: List<LinkRouterActivity.LinkTarget>,
    onOpenNormal: (String, String) -> Unit,
    onOpenInSkindows: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp)
    ) {
        Text(
            text = "Abrir enlace",
            style = MaterialTheme.typography.titleLarge
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = uriString,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(16.dp))

        if (targets.isEmpty()) {
            Text(
                text = "No hay aplicaciones compatibles instaladas para este enlace.",
                style = MaterialTheme.typography.bodyMedium
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(targets, key = { it.packageName }) { target ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = target.label,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = target.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = { onOpenNormal(target.packageName, target.activityName) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("link_open_normal_${target.packageName}")
                                ) {
                                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Normal")
                                }
                                Button(
                                    onClick = { onOpenInSkindows(target.packageName, target.activityName) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("link_open_skindows_${target.packageName}")
                                ) {
                                    Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Skindows")
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = onDismiss,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onDismiss() }
                .testTag("link_chooser_cancel")
        ) {
            Text("Cancelar")
        }
    }
}
