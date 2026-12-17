package io.github.rmiles7721.bluemail.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val portNum = port.toIntOrNull()
    val portOk = portNum != null && portNum in 1..65535
    val valid = host.isNotBlank() && portOk && user.isNotBlank()

    fun current() = original.copy(
        name = name.trim().ifEmpty { host.trim() }, host = host.trim(), port = portNum ?: 21,
        username = user.trim(), password = pass, security = security, passive = passive,
        remoteDir = dir.trim(), downloadName = download.trim().ifEmpty { "*.qwk" }, uploadName = upload.trim(),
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Passive mode", style = MaterialTheme.typography.bodyLarge)
                        Text("Leave on unless your BBS needs active FTP", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(passive, { passive = it })
                }
            }
            Section("Packets") {
                Field(dir, { dir = it }, "Folder", "Optional; blank = the folder you land in after login")
                Field(download, { download = it }, "Packet to download",
                    "Wildcards allowed (*.qwk, *.su?). If the BBS builds the packet on request and doesn't list it, use its exact name, e.g. MYBBS.QWK")
                Field(upload, { upload = it }, "Reply packet name",
                    "Blank = automatic (BBSID.REP for QWK, PACKETID.NEW for Blue Wave)")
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
