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
                    val imported = box.import(box.packetFile(stored)!!)
                    newPacket = stored
                    // Only messages not already stored count as new.
                    newMessages = imported.added
                    personal = imported.personal
                    parts += "Got $name: ${plural(newMessages, "message", "messages")}" +
                        if (personal > 0) " ($personal to you)" else ""
                } catch (e: NoNewMailException) {
                    parts += "No new mail"
                }
                // Retention: drop read messages and packet files past the keep limit.
                box.purge(io.github.rmiles7721.bluemail.data.AppSettings(app).keepDaysFor(profile))
                // Nodelists change weekly; refresh them on a sync when they're over 6 days old.
                if (profile.nodelists.isNotBlank() && box.nodelistAgeMillis() > NODELIST_MAX_AGE) {
                    step("Updating nodelists…")
                    parts += updateNodelists(box, profile, ftp)
                }
            }
        }
        return SyncResult(profile.id, true, sent, newPacket, newMessages, personal, parts.joinToString(" · "))
    }

    private const val NODELIST_MAX_AGE = 6L * 24 * 3600 * 1000

    /** Fetch every configured nodelist, merge them and store the index. Returns a short summary. */
    internal fun updateNodelists(box: Mailbox, profile: BbsProfile, ftp: FtpTransfer): String {
        val all = ArrayList<io.github.rmiles7721.bluemail.nodelist.Node>()
        val problems = mutableListOf<String>()
        var lists = 0
        for (line in profile.nodelists.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }) {
            try {
                val (name, bytes) = ftp.download(line)
                val nodes = io.github.rmiles7721.bluemail.nodelist.NodelistParser.parseFile(
                    bytes, io.github.rmiles7721.bluemail.nodelist.NodelistParser.networkName(name))
                if (nodes.isEmpty()) problems += "$name: no nodes found" else { all += nodes; lists++ }
            } catch (e: Exception) {
                problems += "$line: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        // Keep the old index if nothing could be fetched.
        if (all.isNotEmpty()) io.github.rmiles7721.bluemail.nodelist.NodelistStore.save(box.nodelistFile, all)
        val stamp = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date())
        val summary = if (all.isNotEmpty()) "Nodelists: ${all.size} systems from ${plural(lists, "list", "lists")}"
        else "Nodelists not updated"
        box.nodelistStatus = "$stamp · $summary" + if (problems.isNotEmpty()) "\n" + problems.joinToString("\n") else ""
        return summary + if (problems.isNotEmpty()) " (${plural(problems.size, "problem", "problems")})" else ""
    }

    /** "Update now" from settings: its own connection, nodelists only. */
    suspend fun refreshNodelists(context: Context, profile: BbsProfile): String {
        val app = context.applicationContext
        val lock = locks.getOrPut(profile.id) { Mutex() }
        return lock.withLock {
            runCatching {
                FtpTransfer(profile).use { ftp ->
                    ftp.connect()
                    updateNodelists(Mailbox(app, profile.id), profile, ftp)
                }
            }.getOrElse { e -> "Nodelists not updated: ${e.message ?: e.javaClass.simpleName}" }
        }
    }

    private fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"
}
