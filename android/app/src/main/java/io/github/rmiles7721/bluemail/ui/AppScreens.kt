package io.github.rmiles7721.bluemail.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.rmiles7721.bluemail.BuildConfig
import io.github.rmiles7721.bluemail.data.AppSettings
import androidx.compose.material3.OutlinedButton

/** The main screen's overflow menu. */
@Composable
fun MainMenu(onSettings: () -> Unit, onAbout: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TipIconButton(Icons.Outlined.MoreVert, "More options", onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Settings") },
                leadingIcon = { Icon(Icons.Outlined.Settings, null) },
                onClick = { open = false; onSettings() },
            )
            DropdownMenuItem(
                text = { Text("About") },
                leadingIcon = { Icon(Icons.Outlined.Info, null) },
                onClick = { open = false; onAbout() },
            )
        }
    }
}

@Composable
private fun SimpleScreen(title: String, onBack: () -> Unit, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad -> Box(Modifier.padding(pad).fillMaxSize()) { content() } }
}

/** Global settings. */
@Composable
fun SettingsScreen(onBack: () -> Unit) = SimpleScreen("Settings", onBack) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val settings = remember { AppSettings(ctx) }
    var keep by remember { mutableStateOf(settings.keepDays) }
    Column(
        Modifier.align(Alignment.TopStart).fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Messages", style = MaterialTheme.typography.titleMediumEmphasized, color = MaterialTheme.colorScheme.primary)
        KeepDaysPicker("Keep read messages for", keep, globalDays = null, onChange = { v ->
            keep = v ?: AppSettings.DEFAULT_KEEP_DAYS
            settings.keepDays = keep
        })
        Text("Counted from when a message was downloaded. Unread messages are never deleted. " +
            "Each BBS can override this in Edit BBS.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Pick how long to keep read messages. With [globalDays] set (per-BBS use), the first
 * choice is "Use global setting" and stands for null.
 */
@Composable
fun KeepDaysPicker(label: String, value: Int?, globalDays: Int?, onChange: (Int?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val text = when {
        value == null && globalDays != null -> "Use global setting (${AppSettings.label(globalDays)})"
        value == null -> AppSettings.label(AppSettings.DEFAULT_KEEP_DAYS)
        else -> AppSettings.label(value)
    }
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(onClick = { open = true }) { Text(text) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                if (globalDays != null) DropdownMenuItem(
                    text = { Text("Use global setting (${AppSettings.label(globalDays)})") },
                    onClick = { open = false; onChange(null) },
                )
                AppSettings.KEEP_CHOICES.forEach { d ->
                    DropdownMenuItem(text = { Text(AppSettings.label(d)) }, onClick = { open = false; onChange(d) })
                }
            }
        }
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) = SimpleScreen("About", onBack) {
    Column(
        Modifier.align(Alignment.Center).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            shape = MaterialShapes.Cookie9Sided.toShape(),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(96.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text("bM", style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Text("blueMail", style = MaterialTheme.typography.displaySmall)
        Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
        Text(BuildConfig.BUILD_DATE, style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
