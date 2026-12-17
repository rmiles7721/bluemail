package io.github.rmiles7721.bluemail.tasker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.joaomgcd.taskerpluginlibrary.config.TaskerPluginConfig
import com.joaomgcd.taskerpluginlibrary.input.TaskerInput
import io.github.rmiles7721.bluemail.data.ProfileStore
import io.github.rmiles7721.bluemail.sync.SyncMode
import io.github.rmiles7721.bluemail.ui.BlueMailTheme

/** Opened by Tasker when you add or edit the "blueMail Sync" action. */
class TaskerConfigActivity : ComponentActivity(), TaskerPluginConfig<SyncInput> {
    override val context get() = applicationContext
    private val helper by lazy { SyncActionHelper(this) }

    private var bbs by mutableStateOf("")
    private var mode by mutableStateOf(SyncMode.BOTH.name)

    override fun assignFromInput(input: TaskerInput<SyncInput>) {
        bbs = input.regular.bbs
        mode = input.regular.mode
    }

    override val inputForTasker get() = TaskerInput(SyncInput(bbs, mode))

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        helper.onCreate() // fills the fields from the existing action, if any
        val names = ProfileStore(this).load().map { it.name.ifBlank { it.host } }
        setContent {
            BlueMailTheme {
                Scaffold(topBar = {
                    TopAppBar(
                        title = { Text("blueMail Sync") },
                        navigationIcon = { IconButton(onClick = { finish() }) { Icon(Icons.Outlined.Close, "Cancel") } },
                        actions = {
                            Button(onClick = { helper.finishForTasker() }, modifier = Modifier.padding(end = 8.dp)) { Text("Done") }
                        },
                    )
                }) { pad ->
                    Column(
                        Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text("What to do", style = MaterialTheme.typography.titleMediumEmphasized)
                        val modes = listOf(SyncMode.BOTH to "Sync", SyncMode.DOWNLOAD to "Download", SyncMode.UPLOAD to "Send replies")
                        Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                            modes.forEachIndexed { i, (m, label) ->
                                ToggleButton(
                                    checked = mode == m.name,
                                    onCheckedChange = { mode = m.name },
                                    shapes = when (i) {
                                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                        modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                    },
                                    modifier = Modifier.weight(1f),
                                ) { Text(label, maxLines = 1) }
                            }
                        }
                        Text("Which BBS", style = MaterialTheme.typography.titleMediumEmphasized)
                        val options = listOf("" to "All BBSes") + names.map { it to it }
                        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                            options.forEachIndexed { i, (value, label) ->
                                SegmentedListItem(
                                    selected = bbs.equals(value, true),
                                    onClick = { bbs = value },
                                    shapes = ListItemDefaults.segmentedShapes(i, options.size),
                                    leadingContent = { RadioButton(selected = bbs.equals(value, true), onClick = null) },
                                ) { Text(label) }
                            }
                        }
                        Card(Modifier.fillMaxWidth()) {
                            Text(
                                "Tasker waits until the sync finishes (up to 5 minutes) and then sets:\n" +
                                    "%bm_new — messages downloaded\n%bm_personal — of those, addressed to you\n" +
                                    "%bm_sent — replies sent\n%bm_result — what happened, one line per BBS\n\n" +
                                    "If a sync fails, the action reports an error (%err / %errmsg) unless you tick " +
                                    "\"Continue Task After Error\".",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
