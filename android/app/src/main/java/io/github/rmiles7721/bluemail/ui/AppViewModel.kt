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
import io.github.rmiles7721.bluemail.sync.SyncEngine
import io.github.rmiles7721.bluemail.sync.SyncMode
import io.github.rmiles7721.bluemail.sync.SyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    /** Time and result of the last sync (app, auto-sync or Tasker). */
    val lastSync: String? = null,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ProfileStore(app)
    private val _profiles = MutableStateFlow<List<BbsProfile>>(emptyList())
    val profiles: StateFlow<List<BbsProfile>> = _profiles.asStateFlow()

    private val _mailbox = MutableStateFlow(MailboxState())
    val mailbox: StateFlow<MailboxState> = _mailbox.asStateFlow()
    private var box: Mailbox? = null

    /** Unsent replies per BBS, for the "send before leaving?" prompt. */
    private val _outboxCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val outboxCounts: StateFlow<Map<String, Int>> = _outboxCounts.asStateFlow()

    init {
        viewModelScope.launch { _profiles.value = withContext(Dispatchers.IO) { store.load() } }
        // Reload whatever is open when any sync finishes (in-app, auto-sync, Tasker).
        viewModelScope.launch {
            SyncEngine.finished.collect { r ->
                nodeCache.remove(r.profileId)
                if (r.profileId == _mailbox.value.profileId) reload(null)
                refreshOutboxCounts()
            }
        }
    }

    fun refreshOutboxCounts() {
        viewModelScope.launch {
            _outboxCounts.value = withContext(Dispatchers.IO) {
                _profiles.value.associate { it.id to Mailbox(getApplication(), it.id).outbox().size }.filterValues { it > 0 }
            }
        }
    }

    /** Send waiting replies in the background (survives leaving the app). */
    fun sendInBackground(ids: Collection<String>) {
        ids.forEach { SyncWorker.runNow(getApplication(), it, SyncMode.UPLOAD) }
    }

    fun profile(id: String) = _profiles.value.firstOrNull { it.id == id }

    fun saveProfile(p: BbsProfile) {
        val list = _profiles.value.filterNot { it.id == p.id } + p
        _profiles.value = list.sortedBy { it.name.lowercase() }
        viewModelScope.launch(Dispatchers.IO) {
            store.save(_profiles.value)
            SyncWorker.schedule(getApplication(), p)
        }
    }

    fun deleteProfile(id: String) {
        _profiles.value = _profiles.value.filterNot { it.id == id }
        viewModelScope.launch(Dispatchers.IO) {
            store.save(_profiles.value)
            SyncWorker.cancel(getApplication(), id)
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

    /** Open (or refresh) a BBS even if it is already the open one. */
    fun reopenMailbox(profileId: String) {
        if (_mailbox.value.profileId == profileId) viewModelScope.launch { reload(null) } else openMailbox(profileId)
    }

    private suspend fun reload(packetName: String?) {
        val b = box ?: return
        _mailbox.update { it.copy(loading = true) }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                _profiles.value.firstOrNull { it.id == b.profileId }?.let { p ->
                    b.purge(io.github.rmiles7721.bluemail.data.AppSettings(getApplication()).keepDaysFor(p))
                }
                val opened = b.open()
                Snapshot(opened, b.openedRead, b.outbox(), b.packets().map { it.name }, b.lastSync)
            }
        }
        result.onSuccess { s ->
            _mailbox.update {
                it.copy(
                    packetName = s.opened?.first, packet = s.opened?.second, read = s.read,
                    outbox = s.outbox, packets = s.packets, loading = false, lastSync = s.lastSync,
                    syncStep = if (it.profileId != null && it.profileId in SyncEngine.running) it.syncStep ?: "Syncing…" else null,
                )
            }
        }.onFailure { e ->
            _mailbox.update { it.copy(loading = false, message = "Couldn't open packet: ${e.message}") }
        }
    }

    private class Snapshot(val opened: Pair<String, Packet>?, val read: Set<String>, val outbox: List<OutgoingReply>,
                           val packets: List<String>, val lastSync: String?)

    /** Update nodelists now (from settings); returns the result line. */
    suspend fun refreshNodelists(p: BbsProfile): String = withContext(Dispatchers.IO) {
        SyncEngine.refreshNodelists(getApplication(), p).also { nodeCache.remove(p.id) }
    }

    fun nodelistStatus(profileId: String): String? = Mailbox(getApplication(), profileId).nodelistStatus

    private val nodeCache = java.util.concurrent.ConcurrentHashMap<String, List<io.github.rmiles7721.bluemail.nodelist.Node>>()

    /** Search this BBS's merged nodelist (loaded once, then cached). */
    suspend fun searchNodes(profileId: String, query: String): List<io.github.rmiles7721.bluemail.nodelist.Node> =
        withContext(Dispatchers.Default) {
            val nodes = nodeCache.getOrPut(profileId) {
                io.github.rmiles7721.bluemail.nodelist.NodelistStore.load(Mailbox(getApplication(), profileId).nodelistFile)
            }
            io.github.rmiles7721.bluemail.nodelist.NodelistSearch.search(nodes, query)
        }

    fun hasNodelist(profileId: String) = Mailbox(getApplication(), profileId).nodelistFile.exists()

    fun packetFile(name: String): java.io.File? = box?.packetFile(name)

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
                    b.import(b.addPacket(name, bytes)).added
                }
            }
            ok.onSuccess { n -> _mailbox.update { it.copy(message = "Imported $n new messages") }; reload(null) }
                .onFailure { e -> _mailbox.update { it.copy(message = "Import failed: ${e.message}") } }
        }
    }

    fun setRead(keys: Collection<String>, read: Boolean) {
        val b = box ?: return
        _mailbox.update { it.copy(read = if (read) it.read + keys else it.read - keys.toSet()) }
        viewModelScope.launch(Dispatchers.IO) { b.setRead(keys, read) }
    }

    fun saveReply(r: OutgoingReply) {
        val b = box ?: return
        _mailbox.update { s -> s.copy(outbox = (s.outbox.filterNot { it.id == r.id } + r).sortedBy { it.createdMillis }) }
        viewModelScope.launch(Dispatchers.IO) { b.saveReply(r); refreshOutboxCounts() }
    }

    fun deleteReply(id: String) {
        val b = box ?: return
        _mailbox.update { s -> s.copy(outbox = s.outbox.filterNot { it.id == id }) }
        viewModelScope.launch(Dispatchers.IO) { b.deleteReply(id); refreshOutboxCounts() }
    }

    fun consumeMessage() = _mailbox.update { it.copy(message = null) }

    fun sync(mode: SyncMode) {
        val id = _mailbox.value.profileId ?: return
        if (_mailbox.value.syncStep != null || id in SyncEngine.running) return
        viewModelScope.launch {
            _mailbox.update { it.copy(syncStep = "Connecting…") }
            val r = withContext(Dispatchers.IO) {
                SyncEngine.sync(getApplication(), id, mode) { step -> _mailbox.update { it.copy(syncStep = step) } }
            }
            _mailbox.update { it.copy(syncStep = null, message = r.summary) }
            // SyncEngine.finished triggers the reload.
        }
    }
}
