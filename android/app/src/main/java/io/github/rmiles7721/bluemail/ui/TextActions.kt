package io.github.rmiles7721.bluemail.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Opens a link in the phone's web browser (or whatever app handles it). */
fun openLink(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Links.forBrowser(url))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        Toast.makeText(context, "No app on this phone can open that link", Toast.LENGTH_SHORT).show()
    }
}

fun copyText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    // Android 13+ shows its own "copied" bubble
    if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}

/** What to do with a link: open it in the browser or copy it. */
@Composable
fun LinkMenu(url: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Link") },
        text = { Text(url, fontFamily = FontFamily.Monospace) },
        confirmButton = {
            TextButton(onClick = { openLink(context, url); onDismiss() }) { Text("Open in browser") }
        },
        dismissButton = {
            TextButton(onClick = { copyText(context, "Link", url); onDismiss() }) { Text("Copy link") }
        },
    )
}

/**
 * Long-press menu for an ANSI message (drawn as a picture, so it can't be selected
 * directly): the link under the finger if there is one, copy all, or pick some text.
 */
@Composable
fun AnsiTextMenu(plain: String, url: String?, onSelect: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (url != null) "Link" else "Message text") },
        text = {
            Column {
                if (url != null) {
                    Text(url, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(bottom = 8.dp))
                    TextButton(onClick = { openLink(context, url); onDismiss() }) { Text("Open in browser") }
                    TextButton(onClick = { copyText(context, "Link", url); onDismiss() }) { Text("Copy link") }
                }
                TextButton(onClick = { copyText(context, "Message", plain); onDismiss() }) { Text("Copy all text") }
                TextButton(onClick = { onSelect() }) { Text("Select text to copy…") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** The message's plain text, full screen, where any part can be selected and copied. */
@Composable
fun SelectTextDialog(text: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Text("Long-press to select, then Copy", style = MaterialTheme.typography.titleMedium)
                SelectionContainer(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp)) {
                    Text(text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.verticalScroll(rememberScrollState()))
                }
                TextButton(onClick = onDismiss, modifier = Modifier.padding(top = 4.dp)) { Text("Done") }
            }
        }
    }
}
