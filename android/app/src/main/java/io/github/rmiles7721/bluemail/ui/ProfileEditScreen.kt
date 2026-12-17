package io.github.rmiles7721.bluemail.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.content.Intent
import android.net.Uri
import io.github.rmiles7721.bluemail.data.PhoneFolder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.rmiles7721.bluemail.data.BbsProfile
import io.github.rmiles7721.bluemail.data.FtpSecurity
import kotlinx.coroutines.launch

@Composable
fun ProfileEditScreen(vm: AppViewModel, id: String?, onDone: () -> Unit) {
    val original = remember(id) { id?.let(vm::profile) ?: BbsProfile() }
    var name by rememberSaveable { mutableStateOf(original.name) }
    var host by rememberSaveable { mutableStateOf(original.host) }
    var port by rememberSaveable { mutableStateOf(original.port.toString()) }
    var user by rememberSaveable { mutableStateOf(original.username) }
    var pass by rememberSaveable { mutableStateOf(original.password) }
    var showPass by rememberSaveable { mutableStateOf(false) }
    var security by rememberSaveable { mutableStateOf(original.security) }
    var passive by rememberSaveable { mutableStateOf(original.passive) }
    var dir by rememberSaveable { mutableStateOf(original.remoteDir) }
    var download by rememberSaveable { mutableStateOf(original.downloadName) }
    var upload by rememberSaveable { mutableStateOf(original.uploadName) }
    var autoSync by rememberSaveable { mutableStateOf(original.autoSync) }
    val (initAmount, initUnit) = remember(original) { splitInterval(original.autoSyncMinutes) }
    var amount by rememberSaveable { mutableStateOf(initAmount.toString()) }
    var unit by rememberSaveable { mutableStateOf(initUnit) }
    var notify by rememberSaveable { mutableStateOf(original.notifyNewMail) }
    var saveFolder by rememberSaveable { mutableStateOf(original.saveFolderUri) }
    var nodelists by rememberSaveable { mutableStateOf(original.nodelists) }
    var keepDays by rememberSaveable { mutableStateOf(original.keepDays) }
    var nodelistStatus by remember { mutableStateOf(id?.let(vm::nodelistStatus)) }
    var updatingNodelists by remember { mutableStateOf(false) }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val ctx = LocalContext.current
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, flags) }
            saveFolder = uri.toString()
        }
    }
    fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val portNum = port.toIntOrNull()
    val portOk = portNum != null && portNum in 1..65535
    val intervalMinutes = (amount.toIntOrNull() ?: 0) * unit.minutes
    val intervalOk = !autoSync || intervalMinutes >= 15
    val valid = host.isNotBlank() && portOk && user.isNotBlank() && intervalOk

    fun current() = original.copy(
        name = name.trim().ifEmpty { host.trim() }, host = host.trim(), port = portNum ?: 21,
        username = user.trim(), password = pass, security = security, passive = passive,
        remoteDir = dir.trim(), downloadName = download.trim().ifEmpty { "*.qwk" }, uploadName = upload.trim(),
        autoSync = autoSync, autoSyncMinutes = if (intervalMinutes >= 15) intervalMinutes else original.autoSyncMinutes,
        notifyNewMail = notify, saveFolderUri = saveFolder, nodelists = nodelists.trim(), keepDays = keepDays,
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (id == null) "Add BBS" else "Edit BBS") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (id != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Delete") }
                    Button(onClick = { vm.saveProfile(current()); onDone() }, enabled = valid,
                        modifier = Modifier.padding(end = 8.dp)) { Text("Save") }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp)
                .widthIn(max = 640.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section("BBS") {
                Field(name, { name = it }, "Name", "Shown in your BBS list")
                Field(host, { host = it }, "FTP host", "Host name or IP address", KeyboardType.Uri)
                Field(
                    port, { v -> port = v.filter(Char::isDigit).take(5) }, "Port",
                    if (portOk) "Use your BBS's FTP port, e.g. a high non-standard one" else "1 – 65535",
                    KeyboardType.Number, isError = !portOk,
                )
            }
            Section("Login") {
                Field(user, { user = it }, "User name", null)
                OutlinedTextField(
                    pass, { pass = it }, label = { Text("Password") }, singleLine = true,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(if (showPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                if (showPass) "Hide password" else "Show password")
                        }
                    },
                    supportingText = { Text("Stored encrypted with a key kept in Android Keystore") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Connection", style = MaterialTheme.typography.labelLarge)
                // Expressive connected button group
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                    val opts = FtpSecurity.entries
                    opts.forEachIndexed { i, opt ->
                        ToggleButton(
                            checked = security == opt,
                            onCheckedChange = { security = opt },
                            shapes = when (i) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                opts.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                            modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                        ) { Text(opt.label, maxLines = 1) }
                    }
                }
                SwitchRow("Passive mode", "Leave on unless your BBS needs active FTP", passive) { passive = it }
            }
            Section("Packets") {
                Field(dir, { dir = it }, "Folder on the BBS (FTP)", "Optional; blank = the folder you land in after logging in")
                Field(download, { download = it }, "Packet to download",
                    "Wildcards allowed (*.qwk, *.su?). If the BBS builds the packet on request and doesn't list it, use its exact name, e.g. MYBBS.QWK")
                Field(upload, { upload = it }, "Reply packet name",
                    "Blank = automatic (BBSID.REP for QWK, PACKETID.NEW for Blue Wave)")
                Text("Save packets to phone", style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (saveFolder.isBlank()) "Off: packets are only kept inside the app"
                    else "Each downloaded packet is also copied to: " + (PhoneFolder.displayName(ctx, saveFolder) ?: "(folder no longer available)"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { folderPicker.launch(saveFolder.takeIf { it.isNotBlank() }?.let(Uri::parse)) }) {
                        Text(if (saveFolder.isBlank()) "Choose folder" else "Change folder")
                    }
                    if (saveFolder.isNotBlank()) TextButton(onClick = { saveFolder = "" }) { Text("Turn off") }
                }
            }
            Section("Nodelists") {
                OutlinedTextField(
                    nodelists, { nodelists = it },
                    label = { Text("Nodelists on the BBS (FTP)") },
                    placeholder = { Text("Example: FSX_NODE/FSXNET.Z*", fontStyle = androidx.compose.ui.text.font.FontStyle.Italic) },
                    supportingText = {
                        Text("One per line: folder/file. Wildcards allowed, so the weekly day number can change (NODELIST.Z*). " +
                            "ZIPped or plain nodelists both work. Fetched on a sync once a week, for looking up netmail addresses.")
                    },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                nodelistStatus?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        enabled = valid && nodelists.isNotBlank() && !updatingNodelists,
                        onClick = {
                            val p = current()
                            vm.saveProfile(p)
                            updatingNodelists = true
                            scope.launch {
                                vm.refreshNodelists(p)
                                nodelistStatus = vm.nodelistStatus(p.id)
                                updatingNodelists = false
                            }
                        },
                    ) { Text("Update nodelists now") }
                    if (updatingNodelists) LoadingIndicator(Modifier.size(32.dp))
                }
                if (nodelists.isBlank()) {
                    Text("Type at least one nodelist line above to turn on the button.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Section("Keep messages") {
                val global = io.github.rmiles7721.bluemail.data.AppSettings(androidx.compose.ui.platform.LocalContext.current).keepDays
                KeepDaysPicker(
                    label = "Keep read messages for", value = keepDays, globalDays = global, onChange = { keepDays = it },
                )
                Text("Counted from when a message was downloaded. Unread messages are never deleted. " +
                    "Packet files are deleted on the same schedule.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Section("Auto-sync") {
                SwitchRow("Sync automatically", "Sends waiting replies and fetches new mail in the background", autoSync) {
                    autoSync = it
                    if (it) askNotifications()
                }
                if (autoSync) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Every", style = MaterialTheme.typography.bodyLarge)
                        OutlinedTextField(
                            amount, { v -> amount = v.filter(Char::isDigit).take(4) }, singleLine = true,
                            isError = !intervalOk,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(96.dp),
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                        val units = IntervalUnit.entries
                        units.forEachIndexed { i, u ->
                            ToggleButton(
                                checked = unit == u,
                                onCheckedChange = { unit = u },
                                shapes = when (i) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    units.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                            ) { Text(u.label) }
                        }
                    }
                    Text(
                        if (intervalOk) "Android may run it a little later to save battery, and only when you're online."
                        else "Android allows background syncs at most every 15 minutes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (intervalOk) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    )
                }
                SwitchRow("Notify about new mail", "After auto-sync or a Tasker sync brings new messages", notify) {
                    notify = it
                    if (it) askNotifications()
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    enabled = valid && !testing,
                    onClick = {
                        testing = true; testResult = null
                        scope.launch { testResult = vm.testConnection(current()); testing = false }
                    },
                ) { Text("Test connection") }
                if (testing) LoadingIndicator()
            }
            testResult?.let { Card(Modifier.fillMaxWidth()) { Text(it, Modifier.padding(16.dp)) } }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${original.name}?") },
            text = { Text("This removes the BBS, its downloaded packets and any unsent replies from this device.") },
            confirmButton = { TextButton(onClick = { vm.deleteProfile(original.id); confirmDelete = false; onDone() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun Field(
    value: String, onChange: (String) -> Unit, label: String, help: String?,
    type: KeyboardType = KeyboardType.Text, isError: Boolean = false,
) = OutlinedTextField(
    value, onChange, label = { Text(label) }, singleLine = true, isError = isError,
    supportingText = help?.let { { Text(it) } },
    keyboardOptions = KeyboardOptions(keyboardType = type),
    modifier = Modifier.fillMaxWidth(),
)

enum class IntervalUnit(val label: String, val minutes: Int) { MINUTES("Minutes", 1), HOURS("Hours", 60), DAYS("Days", 1440) }

/** 90 -> (90, MINUTES), 120 -> (2, HOURS), 2880 -> (2, DAYS) */
internal fun splitInterval(minutes: Int): Pair<Int, IntervalUnit> = when {
    minutes >= 1440 && minutes % 1440 == 0 -> minutes / 1440 to IntervalUnit.DAYS
    minutes >= 60 && minutes % 60 == 0 -> minutes / 60 to IntervalUnit.HOURS
    else -> minutes to IntervalUnit.MINUTES
}

@Composable
private fun SwitchRow(title: String, help: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange)
    }
}
