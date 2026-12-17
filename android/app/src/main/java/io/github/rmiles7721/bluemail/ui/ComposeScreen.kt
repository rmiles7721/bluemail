package io.github.rmiles7721.bluemail.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ListItem
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rmiles7721.bluemail.packet.AreaFlag
import io.github.rmiles7721.bluemail.packet.OutgoingReply
import java.util.UUID

/** What the composer starts from: a new message, a reply, or an outbox item being edited. */
data class Draft(
    val profileId: String,
    val areaNumber: String? = null,
    val to: String = "All",
    val subject: String = "",
    val body: String = "",
    val replyTo: Int = 0,
    val isPrivate: Boolean = false,
    val netAddress: String? = null,
    val editId: String? = null,
    val createdMillis: Long? = null,
) {
    companion object {
        fun edit(profileId: String, r: OutgoingReply) = Draft(
            profileId, r.areaNumber, r.to, r.subject, r.body, r.replyTo, r.isPrivate, r.netAddress, r.id, r.createdMillis,
        )
    }
}

@Composable
fun ComposeScreen(vm: AppViewModel, draft: Draft, onDone: () -> Unit) {
    val state by vm.mailbox.collectAsStateWithLifecycle()
    val packet = state.packet
    val postable = packet?.areas?.filter { it.canPost }.orEmpty()

    var areaNum by rememberSaveable { mutableStateOf(draft.areaNumber ?: postable.firstOrNull()?.number.orEmpty()) }
    var to by rememberSaveable { mutableStateOf(draft.to) }
    var subject by rememberSaveable { mutableStateOf(draft.subject) }
    var body by rememberSaveable { mutableStateOf(draft.body) }
    var private by rememberSaveable { mutableStateOf(draft.isPrivate) }
    var address by rememberSaveable { mutableStateOf(draft.netAddress.orEmpty()) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var lookup by remember { mutableStateOf(false) }

    val area = packet?.area(areaNum)
    val maxSubject = packet?.maxSubject ?: 25
    val maxTo = packet?.maxFromTo ?: 25
    val from = when {
        area != null && AreaFlag.ALIAS in area.flags && packet.aliasName.isNotBlank() -> packet.aliasName
        else -> packet?.userName.orEmpty()
    }
    val dirty = to != draft.to || subject != draft.subject || body != draft.body || private != draft.isPrivate
    val canSave = packet != null && area != null && to.isNotBlank() && body.isNotBlank() &&
        (area.isNetmail.not() || address.isNotBlank())

    BackHandler(enabled = dirty) { confirmDiscard = true }

    fun save() {
        val a = area ?: return
        vm.saveReply(
            OutgoingReply(
                id = draft.editId ?: UUID.randomUUID().toString(),
                areaNumber = a.number,
                areaTag = a.tag,
                from = from,
                to = to.trim(),
                subject = subject.trim(),
                body = body.trimEnd(),
                isPrivate = private,
                replyTo = draft.replyTo,
                netAddress = address.trim().ifEmpty { null },
                netmail = a.isNetmail,
                internet = a.isInternet,
                createdMillis = draft.createdMillis ?: System.currentTimeMillis(),
            )
        )
        onDone()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (draft.editId != null) "Edit reply" else if (draft.replyTo > 0) "Reply" else "New message") },
                navigationIcon = {
                    IconButton(onClick = { if (dirty) confirmDiscard = true else onDone() }) { Icon(Icons.Outlined.Close, "Close") }
                },
                actions = {
                    Button(onClick = ::save, enabled = canSave, modifier = Modifier.padding(end = 8.dp)) { Text("Save to outbox") }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).imePadding().fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = 840.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (packet == null) {
                Text("Download a packet first; replies are written for that BBS's packet.",
                    color = MaterialTheme.colorScheme.error)
            }
            AreaPicker(postable.map { it.number to it.displayName }, areaNum) { areaNum = it }
            Text("From: $from", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                to, { to = it.take(maxTo) }, label = { Text("To") }, singleLine = true,
                supportingText = { Text("${to.length}/$maxTo") }, modifier = Modifier.fillMaxWidth(),
            )
            if (area?.isNetmail == true) {
                OutlinedTextField(
                    address, { address = it }, singleLine = true,
                    label = { Text(if (area.isInternet) "E-mail address" else "Fido address (zone:net/node)") },
                    trailingIcon = if (area.isInternet) null else {
                        { TipIconButton(Icons.Outlined.Search, "Find in nodelist", onClick = { lookup = true }) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedTextField(
                subject, { subject = it.take(maxSubject) }, label = { Text("Subject") }, singleLine = true,
                supportingText = { Text("${subject.length}/$maxSubject") }, modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Private", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(private, { private = it })
            }
            OutlinedTextField(
                body, { body = it }, label = { Text("Message") },
                textStyle = TextStyle(fontFamily = FontFamily.Monospace),
                modifier = Modifier.fillMaxWidth().heightIn(min = 280.dp),
            )
        }
    }

    if (lookup) {
        NodelistLookup(vm, draft.profileId, initial = to.takeIf { it != "All" }.orEmpty(),
            onDismiss = { lookup = false }) { node ->
            to = node.sysopName.take(maxTo)
            address = node.address
            lookup = false
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard this message?") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; onDone() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } },
        )
    }
}

@Composable
private fun AreaPicker(areas: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = areas.firstOrNull { it.first == selected }?.second ?: "Choose an area"
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = label, onValueChange = {}, readOnly = true, label = { Text("Area") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        androidx.compose.material3.DropdownMenu(
            expanded = open, onDismissRequest = { open = false }, modifier = Modifier.exposedDropdownSize(),
        ) {
            areas.forEach { (num, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { onSelect(num); open = false })
            }
        }
    }
}

/** Full-screen search of this BBS's nodelists; picking a system fills the To name and address. */
@Composable
private fun NodelistLookup(
    vm: AppViewModel, profileId: String, initial: String,
    onDismiss: () -> Unit, onPick: (io.github.rmiles7721.bluemail.nodelist.Node) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf(initial) }
    var results by remember { mutableStateOf<List<io.github.rmiles7721.bluemail.nodelist.Node>>(emptyList()) }
    val have = remember(profileId) { vm.hasNodelist(profileId) }
    var searched by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query) {
        kotlinx.coroutines.delay(150)
        results = vm.searchNodes(profileId, query)
        searched = query
    }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.imePadding()) {
                TopAppBar(
                    title = { Text("Find in nodelist") },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "Close") } },
                )
                OutlinedTextField(
                    query, { query = it }, singleLine = true,
                    label = { Text("Sysop, BBS, place or address") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
                if (!have) {
                    Text(
                        "No nodelists downloaded for this BBS yet. Add them under Edit BBS → Nodelists, then tap Update nodelists now.",
                        Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error,
                    )
                } else if (searched == query && query.trim().length >= 2 && results.isEmpty()) {
                    Text("No matches", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(results.size) { i ->
                        val n = results[i]
                        ListItem(
                            headlineContent = { Text(n.sysopName) },
                            supportingContent = {
                                Text(listOf(n.systemName, n.locationName).filter { it.isNotBlank() }.joinToString(" · "))
                            },
                            trailingContent = {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(n.address, style = MaterialTheme.typography.labelLarge)
                                    Text(listOf(n.network, n.kind).filter { it.isNotBlank() }.joinToString(" "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (n.kind.equals("Down", true) || n.kind.equals("Hold", true))
                                            MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            },
                            modifier = Modifier.clickable { onPick(n) },
                        )
                    }
                }
            }
        }
    }
}
