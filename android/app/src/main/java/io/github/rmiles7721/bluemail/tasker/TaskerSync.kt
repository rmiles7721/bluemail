package io.github.rmiles7721.bluemail.tasker

import android.content.Context
import com.joaomgcd.taskerpluginlibrary.action.TaskerPluginRunnerAction
import com.joaomgcd.taskerpluginlibrary.config.TaskerPluginConfig
import com.joaomgcd.taskerpluginlibrary.config.TaskerPluginConfigHelper
import com.joaomgcd.taskerpluginlibrary.input.TaskerInput
import com.joaomgcd.taskerpluginlibrary.input.TaskerInputField
import com.joaomgcd.taskerpluginlibrary.input.TaskerInputRoot
import com.joaomgcd.taskerpluginlibrary.output.TaskerOutputObject
import com.joaomgcd.taskerpluginlibrary.output.TaskerOutputVariable
import com.joaomgcd.taskerpluginlibrary.runner.TaskerPluginResult
import com.joaomgcd.taskerpluginlibrary.runner.TaskerPluginResultErrorWithOutput
import com.joaomgcd.taskerpluginlibrary.runner.TaskerPluginResultSucess
import io.github.rmiles7721.bluemail.R
import io.github.rmiles7721.bluemail.data.ProfileStore
import io.github.rmiles7721.bluemail.sync.Notifications
import io.github.rmiles7721.bluemail.sync.SyncEngine
import io.github.rmiles7721.bluemail.sync.SyncMode
import kotlinx.coroutines.runBlocking

/** What the Tasker action is set up with. Blank [bbs] means every BBS. */
@TaskerInputRoot
class SyncInput @JvmOverloads constructor(
    @field:TaskerInputField("bbs", labelResIdName = "tasker_input_bbs") var bbs: String = "",
    @field:TaskerInputField("mode", labelResIdName = "tasker_input_mode") var mode: String = SyncMode.BOTH.name,
)

/** Variables handed back to Tasker after the sync. */
@TaskerOutputObject
class SyncOutput(
    @get:TaskerOutputVariable("bm_new", labelResIdName = "tasker_out_new", htmlLabelResIdName = "tasker_out_new_desc")
    val newMessages: Int,
    @get:TaskerOutputVariable("bm_personal", labelResIdName = "tasker_out_personal", htmlLabelResIdName = "tasker_out_personal_desc")
    val personal: Int,
    @get:TaskerOutputVariable("bm_sent", labelResIdName = "tasker_out_sent", htmlLabelResIdName = "tasker_out_sent_desc")
    val sent: Int,
    @get:TaskerOutputVariable("bm_result", labelResIdName = "tasker_out_result", htmlLabelResIdName = "tasker_out_result_desc")
    val result: String,
)

class SyncActionHelper(config: TaskerPluginConfig<SyncInput>) :
    TaskerPluginConfigHelper<SyncInput, SyncOutput, SyncActionRunner>(config) {
    override val runnerClass = SyncActionRunner::class.java
    override val inputClass = SyncInput::class.java
    override val outputClass = SyncOutput::class.java
    /** A slow BBS plus a large packet can take a while; Tasker waits this long. */
    override val timeoutSeconds = 300
    override val addDefaultStringBlurb = false

    override fun addToStringBlurb(input: TaskerInput<SyncInput>, blurbBuilder: StringBuilder) {
        val i = input.regular
        val what = when (i.mode) {
            SyncMode.DOWNLOAD.name -> "Download new packet"
            SyncMode.UPLOAD.name -> "Send replies"
            else -> "Sync (send + download)"
        }
        blurbBuilder.append(what).append(" · ").append(i.bbs.ifBlank { "all BBSes" })
    }
}

/** Runs in Tasker's plugin service: does the sync and returns the counts. */
class SyncActionRunner : TaskerPluginRunnerAction<SyncInput, SyncOutput>() {
    override fun run(context: Context, input: TaskerInput<SyncInput>): TaskerPluginResult<SyncOutput> {
        val want = input.regular.bbs.trim()
        val mode = runCatching { SyncMode.valueOf(input.regular.mode) }.getOrDefault(SyncMode.BOTH)
        val profiles = ProfileStore(context).load()
            .filter { want.isEmpty() || it.name.equals(want, true) || it.id == want }
        if (profiles.isEmpty()) {
            return TaskerPluginResultErrorWithOutput(1, "No BBS named '$want' in blueMail")
        }
        val results = runBlocking { profiles.map { SyncEngine.sync(context, it.id, mode) } }
        results.forEach { Notifications.afterSync(context, it, background = true) }
        val summary = results.joinToString("\n") { r ->
            (profiles.first { it.id == r.profileId }.name) + ": " + r.summary
        }
        val out = SyncOutput(results.sumOf { it.newMessages }, results.sumOf { it.personal }, results.sumOf { it.sent }, summary)
        return if (results.all { it.ok }) TaskerPluginResultSucess(out)
        else TaskerPluginResultErrorWithOutput(2, summary)
    }
}
