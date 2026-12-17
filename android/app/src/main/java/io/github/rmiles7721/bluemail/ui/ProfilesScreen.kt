package io.github.rmiles7721.bluemail.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.outlined.Outbox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun ProfilesScreen(
    vm: AppViewModel, onOpen: (String) -> Unit, onAdd: () -> Unit, onEdit: (String) -> Unit,
    onSettings: () -> Unit = {}, onAbout: () -> Unit = {},
) {
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val outbox by vm.outboxCounts.collectAsStateWithLifecycle()
    LaunchedEffect(profiles) { vm.refreshOutboxCounts() }

    // Exiting the app with unsent replies anywhere: offer to send them first.
    val activity = LocalActivity.current
    var askSend by remember { mutableStateOf(false) }
    BackHandler(enabled = outbox.isNotEmpty()) { askSend = true }
    if (askSend) {
        val total = outbox.values.sum()
        val where = outbox.keys.mapNotNull { id -> profiles.firstOrNull { it.id == id }?.name }.joinToString()
        AlertDialog(
            onDismissRequest = { askSend = false },
            icon = { Icon(Icons.Outlined.Outbox, null) },
            title = { Text("Send $total unsent ${if (total == 1) "reply" else "replies"}?") },
            text = { Text("Waiting in the Outbox for $where. Sending runs in the background, so the app can close right away.") },
            confirmButton = {
                Button(onClick = { askSend = false; vm.sendInBackground(outbox.keys); activity?.finish() }) { Text("Send now") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { askSend = false }) { Text("Cancel") }
                    TextButton(onClick = { askSend = false; activity?.finish() }) { Text("Exit unsent") }
                }
            },
        )
    }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("blueMail") },
                subtitle = { Text("Offline BBS mail") },
                actions = { MainMenu(onSettings, onAbout) },
                scrollBehavior = scroll,
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Add BBS") },
            )
        },
    ) { pad ->
        if (profiles.isEmpty()) {
            Empty(Modifier.padding(pad))
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 8.dp,
                    bottom = pad.calculateBottomPadding() + 96.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(profiles, key = { _, p -> p.id }) { i, p ->
                    SegmentedListItem(
                        onClick = { onOpen(p.id) },
                        shapes = ListItemDefaults.segmentedShapes(i, profiles.size),
                        leadingContent = {
                            Surface(
                                shape = MaterialShapes.Cookie9Sided.toShape(),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        p.name.take(1).uppercase().ifEmpty { "?" },
                                        style = MaterialTheme.typography.titleLargeEmphasized,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                            }
                        },
                        supportingContent = {
                            Text(
                                "${p.username} @ ${p.host}:${p.port}" +
                                    (if (p.autoSync) " · auto" else "") +
                                    (outbox[p.id]?.let { " · $it unsent" } ?: ""),
                            )
                        },
                        trailingContent = {
                            IconButton(onClick = { onEdit(p.id) }) { Icon(Icons.Outlined.Edit, "Edit ${p.name}") }
                        },
                    ) { Text(p.name.ifBlank { p.host }, style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
    }
}

@Composable
private fun Empty(modifier: Modifier) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = MaterialShapes.Sunny.toShape(),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            modifier = Modifier.size(120.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Dns, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer)
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("No BBSes yet", style = MaterialTheme.typography.headlineSmallEmphasized)
        Spacer(Modifier.height(8.dp))
        Text(
            "Add your BBS's FTP details to fetch QWK or Blue Wave mail packets and send your replies.",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
        )
    }
}
