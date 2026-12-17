package io.github.rmiles7721.bluemail.sync

import android.content.Context
import io.github.rmiles7721.bluemail.data.BbsProfile
import io.github.rmiles7721.bluemail.data.Mailbox
import io.github.rmiles7721.bluemail.data.ProfileStore
import io.github.rmiles7721.bluemail.net.FtpTransfer
import io.github.rmiles7721.bluemail.net.NoNewMailException
import io.github.rmiles7721.bluemail.packet.PacketLoader
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

enum class SyncMode { BOTH, DOWNLOAD, UPLOAD }

data class SyncResult(
    val profileId: String,
    val ok: Boolean,
    val sent: Int = 0,
    /** Name of the packet that was downloaded, if any. */
    val newPacket: String? = null,
    val newMessages: Int = 0,
    val personal: Int = 0,
    val summary: String,
)

/**
 * The one place a sync happens, used by the app, background auto-sync and Tasker.
 * Order: upload waiting replies (so the BBS imports them first), then download.
 * Syncs of the same BBS never overlap.
 */
object SyncEngine {
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val _finished = MutableSharedFlow<SyncResult>(extraBufferCapacity = 16)

    /** Emitted after every sync so open screens can reload. */
    val finished: SharedFlow<SyncResult> = _finished

    /** Profile ids with a sync in progress. */
    val running: MutableSet<String> = ConcurrentHashMap.newKeySet()

    suspend fun sync(
        context: Context,
        profileId: String,
        mode: SyncMode,
        step: (String) -> Unit = {},
    ): SyncResult {
        val app = context.applicationContext
        val profile = ProfileStore(app).load().firstOrNull { it.id == profileId }
            ?: return SyncResult(profileId, false, summary = "BBS not found")
        val lock = locks.getOrPut(profileId) { Mutex() }
        val result = lock.withLock {
            running += profileId
            try {
                val r = runCatching { doSync(app, profile, mode, step) }.getOrElse { e ->
                    SyncResult(profileId, false, summary = e.message ?: e.javaClass.simpleName)
                }
                Mailbox(app, profileId).lastSync =
                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date()) + " · " + r.summary
                r
            } finally {
                running -= profileId
            }
        }
        _finished.tryEmit(result)
        return result
    }

    private fun doSync(app: Context, profile: BbsProfile, mode: SyncMode, step: (String) -> Unit): SyncResult {
        val box = Mailbox(app, profile.id)
        val parts = mutableListOf<String>()
        var sent = 0
        var newPacket: String? = null
        var newMessages = 0
        var personal = 0
        step("Connecting…")
        FtpTransfer(profile).use { ftp ->
            ftp.connect(step)
            val outbox = box.outbox()
            if (mode != SyncMode.DOWNLOAD && outbox.isNotEmpty()) {
                // Replies are written for the BBS's packet (format, BBS id, user name).
                val packet = box.open()?.second
                    ?: error("Download a packet first: replies are built for the BBS's packet format.")
                val (autoName, bytes) = PacketLoader.buildReplies(packet, outbox)
                val name = profile.uploadName.trim().ifEmpty { autoName }
                step("Sending $name (${plural(outbox.size, "reply", "replies")})…")
                ftp.upload(name, bytes)
                box.markSent(outbox.map { it.id }.toSet())
                sent = outbox.size
                parts += "Sent ${plural(sent, "reply", "replies")}"
            } else if (mode == SyncMode.UPLOAD) {
                parts += "Nothing to send"
            }
            if (mode != SyncMode.UPLOAD) {
                step("Downloading ${profile.downloadName}…")
                try {
                    val (name, bytes) = ftp.download(profile.downloadName)
                    val stored = box.addPacket(name, bytes).name
                    if (profile.saveFolderUri.isNotBlank()) {
                        runCatching { io.github.rmiles7721.bluemail.data.PhoneFolder.savePacket(app, profile.saveFolderUri, stored, bytes) }
                            .onFailure { e -> parts += "Not saved to phone folder: ${e.message}" }
                    }
                    val packet = box.open(stored)!!.second // also makes it the open packet
                    newPacket = stored
                    newMessages = packet.areas.sumOf { it.messages.size }
                    personal = packet.areas.sumOf { a -> a.messages.count { it.isPersonal } }
                    parts += "Got $name: ${plural(newMessages, "message", "messages")}" +
                        if (personal > 0) " ($personal to you)" else ""
                } catch (e: NoNewMailException) {
                    parts += "No new mail"
                }
            }
        }
        return SyncResult(profile.id, true, sent, newPacket, newMessages, personal, parts.joinToString(" · "))
    }

    private fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"
}
