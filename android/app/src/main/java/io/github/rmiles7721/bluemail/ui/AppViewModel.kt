package io.github.rmiles7721.bluemail.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.rmiles7721.bluemail.data.BbsProfile
import io.github.rmiles7721.bluemail.data.Mailbox
import io.github.rmiles7721.bluemail.data.ProfileStore
import io.github.rmiles7721.bluemail.net.FtpTransfer
import io.github.rmiles7721.bluemail.packet.OutgoingReply
import io.github.rmiles7721.bluemail.packet.Packet
import io.github.rmiles7721.bluemail.packet.PacketLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SyncMode { BOTH, DOWNLOAD, UPLOAD }

data class MailboxState(
    val profileId: String? = null,
    val packetName: String? = null,
    val packet: Packet? = null,
    val read: Set<String> = emptySet(),
    val outbox: List<OutgoingReply> = emptyList(),
    val packets: List<String> = emptyList(),
    val loading: Boolean = false,
    /** Non-null while a sync runs: the current step. */
    val syncStep: String? = null,
    /** One-shot message for a snackbar. */
    val message: String? = null,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ProfileStore(app)
    private val _profiles = MutableStateFlow<List<BbsProfile>>(emptyList())
    val profiles: StateFlow<List<BbsProfile>> = _profiles.asStateFlow()

    private val _mailbox = MutableStateFlow(MailboxState())
    val mailbox: StateFlow<MailboxState> = _mailbox.asStateFlow()
    private var box: Mailbox? = null

    init {
        viewModelScope.launch { _profiles.value = withContext(Dispatchers.IO) { store.load() } }
    }

    fun profile(id: String) = _profiles.value.firstOrNull { it.id == id }

    fun saveProfile(p: BbsProfile) {
        val list = _profiles.value.filterNot { it.id == p.id } + p
        _profiles.value = list.sortedBy { it.name.lowercase() }
        viewModelScope.launch(Dispatchers.IO) { store.save(_profiles.value) }
    }

    fun deleteProfile(id: String) {
        _profiles.value = _profiles.value.filterNot { it.id == id }
        viewModelScope.launch(Dispatchers.IO) {
            store.save(_profiles.value)
            Mailbox(getApplication(), id).deleteAll()
        }
        if (_mailbox.value.profileId == id) { box = null; _mailbox.value = MailboxState() }
    }

    /** Connect, log in and list the folder; returns a human readable result. */
    suspend fun testConnection(p: BbsProfile): String = withContext(Dispatchers.IO) {
        try {
            FtpTransfer(p).use { ftp ->
                ftp.connect()
                val names = ftp.list()
                "Connected. " + if (names.isEmpty()) "The folder listing is empty." else "Files: " + names.take(12).joinToString()
            }
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        }
    }

    // ---- mailbox ----

    fun openMailbox(profileId: String) {
        if (_mailbox.value.profileId == profileId && _mailbox.value.packet != null) return
        val b = Mailbox(getApplication(), profileId)
        box = b
        _mailbox.value = MailboxState(profileId = profileId, loading = true)
        viewModelScope.launch { reload(null) }
    }

    private suspend fun reload(packetName: String?) {
        val b = box ?: return
        _mailbox.update { it.copy(loading = true) }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val opened = b.open(packetName)
                val st = b.state()
                Snapshot(opened, st.read[opened?.first].orEmpty().toSet(), b.outbox(), b.packets().map { it.name })
            }
        }
        result.onSuccess { s ->
            _mailbox.update {
                it.copy(
                    packetName = s.opened?.first, packet = s.opened?.second, read = s.read,
                    outbox = s.outbox, packets = s.packets, loading = false,
                )
            }
        }.onFailure { e ->
            _mailbox.update { it.copy(loading = false, message = "Couldn't open packet: ${e.message}") }
        }
    }

    private class Snapshot(val opened: Pair<String, Packet>?, val read: Set<String>, val outbox: List<OutgoingReply>,
                           val packets: List<String>)

    fun switchPacket(name: String) = viewModelScope.launch { reload(name) }

    fun deletePacket(name: String) {
        val b = box ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { b.deletePacket(name) }
            reload(null)
        }
    }

    fun importPacket(uri: Uri) {
        val b = box ?: return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val ctx = getApplication<Application>()
                    val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                    val name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "imported"
                    b.addPacket(name, bytes).name
                }
            }
            ok.onSuccess { reload(it) }
                .onFailure { e -> _mailbox.update { it.copy(message = "Import failed: ${e.message}") } }
        }
    }

    fun setRead(keys: Collection<String>, read: Boolean) {
        val b = box ?: return
        val name = _mailbox.value.packetName ?: return
        _mailbox.update { it.copy(read = if (read) it.read + keys else it.read - keys.toSet()) }
        viewModelScope.launch(Dispatchers.IO) { b.setRead(name, keys, read) }
    }

    fun saveReply(r: OutgoingReply) {
        val b = box ?: return
        _mailbox.update { s -> s.copy(outbox = (s.outbox.filterNot { it.id == r.id } + r).sortedBy { it.createdMillis }) }
        viewModelScope.launch(Dispatchers.IO) { b.saveReply(r) }
    }

    fun deleteReply(id: String) {
        val b = box ?: return
        _mailbox.update { s -> s.copy(outbox = s.outbox.filterNot { it.id == id }) }
        viewModelScope.launch(Dispatchers.IO) { b.deleteReply(id) }
    }

    fun consumeMessage() = _mailbox.update { it.copy(message = null) }

    fun sync(mode: SyncMode) {
        val b = box ?: return
        val state = _mailbox.value
        val profile = state.profileId?.let(::profile) ?: return
        if (state.syncStep != null) return
        viewModelScope.launch {
            _mailbox.update { it.copy(syncStep = "Connecting…") }
            val step: (String) -> Unit = { s -> _mailbox.update { it.copy(syncStep = s) } }
            var newPacket: String? = null
            val summary = withContext(Dispatchers.IO) {
                runCatching {
                    val parts = mutableListOf<String>()
                    FtpTransfer(profile).use { ftp ->
                        ftp.connect(step)
                        val outbox = b.outbox()
                        if (mode != SyncMode.DOWNLOAD && outbox.isNotEmpty()) {
                            val packet = state.packet
                                ?: error("Download a packet first: replies are built for the BBS's packet format.")
                            val (autoName, bytes) = PacketLoader.buildReplies(packet, outbox)
                            val name = profile.uploadName.trim().ifEmpty { autoName }
                            step("Sending $name (${outbox.size} ${if (outbox.size == 1) "reply" else "replies"})…")
                            ftp.upload(name, bytes)
                            b.markSent(outbox.map { it.id }.toSet())
                            parts += "Sent ${outbox.size} ${if (outbox.size == 1) "reply" else "replies"}"
                        } else if (mode == SyncMode.UPLOAD) {
                            parts += "Nothing to send"
                        }
                        if (mode != SyncMode.UPLOAD) {
                            step("Downloading ${profile.downloadName}…")
                            val (name, bytes) = ftp.download(profile.downloadName)
                            newPacket = b.addPacket(name, bytes).name
                            parts += "Got $name (${bytes.size / 1024} KB)"
                        }
                    }
                    parts.joinToString(" · ")
                }
            }
            _mailbox.update {
                it.copy(syncStep = null, message = summary.getOrElse { e -> e.message ?: e.javaClass.simpleName })
            }
            if (newPacket != null || summary.isSuccess) reload(newPacket)
        }
    }
}
