package io.github.rmiles7721.bluemail.data

import android.content.Context
import io.github.rmiles7721.bluemail.packet.Archive
import io.github.rmiles7721.bluemail.packet.OutgoingReply
import io.github.rmiles7721.bluemail.packet.Packet
import io.github.rmiles7721.bluemail.packet.PacketLoader
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Everything kept on the device for one BBS:
 *   packets/   downloaded packets, kept as downloaded (newest first in the UI)
 *   current/   the open packet, unpacked
 *   state.json which packet is open and which messages have been read
 *   outbox.json / sent.json   replies waiting for upload / already uploaded
 */
class Mailbox(context: Context, val profileId: String) {
    private val root = File(context.filesDir, "bbs/$profileId").apply { mkdirs() }
    private val packetsDir = File(root, "packets").apply { mkdirs() }
    private val currentDir = File(root, "current")
    private val stateFile = File(root, "state.json")
    private val outboxFile = File(root, "outbox.json")
    private val sentFile = File(root, "sent.json")

    fun packets(): List<File> =
        (packetsDir.listFiles() ?: emptyArray()).filter { it.isFile }.sortedByDescending { it.lastModified() }

    /** Store a freshly downloaded/imported packet and make it the open one. */
    fun addPacket(remoteName: String, bytes: ByteArray): File {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val f = File(packetsDir, "$stamp-${remoteName.substringAfterLast('/')}")
        f.writeBytes(bytes)
        return f
    }

    fun packetFile(name: String): File? = File(packetsDir, name).takeIf { it.isFile }

    fun deletePacket(name: String) {
        File(packetsDir, name).delete()
        val st = state()
        st.read.remove(name)
        if (st.current == name) st.current = null
        saveState(st)
    }

    /** Unpack and parse [name] (or the current/newest packet). */
    fun open(name: String? = null): Pair<String, Packet>? {
        val st = state()
        val target = name ?: st.current ?: packets().firstOrNull()?.name ?: return null
        val file = File(packetsDir, target)
        if (!file.exists()) return null
        currentDir.deleteRecursively()
        file.inputStream().use { Archive.unzip(it, currentDir) }
        val packet = PacketLoader.load(currentDir)
        if (st.current != target) { st.current = target; saveState(st) }
        return target to packet
    }

    // ---- read state ----

    class State(var current: String?, val read: MutableMap<String, MutableSet<String>>)

    @Synchronized
    fun state(): State {
        if (!stateFile.exists()) return State(null, mutableMapOf())
        val o = JSONObject(stateFile.readText())
        val read = mutableMapOf<String, MutableSet<String>>()
        o.optJSONObject("read")?.let { r ->
            r.keys().forEach { k ->
                val a = r.getJSONArray(k)
                read[k] = (0 until a.length()).map { a.getString(it) }.toMutableSet()
            }
        }
        return State(o.optString("current").ifEmpty { null }, read)
    }

    @Synchronized
    fun saveState(s: State) {
        val r = JSONObject()
        s.read.forEach { (k, v) -> r.put(k, JSONArray(v.toList())) }
        stateFile.writeText(JSONObject().put("current", s.current ?: "").put("read", r).toString())
    }

    fun setRead(packetName: String, keys: Collection<String>, read: Boolean) {
        val s = state()
        val set = s.read.getOrPut(packetName) { mutableSetOf() }
        if (read) set.addAll(keys) else set.removeAll(keys.toSet())
        saveState(s)
    }

    // ---- outbox ----

    fun outbox(): List<OutgoingReply> = readReplies(outboxFile)
    fun sent(): List<OutgoingReply> = readReplies(sentFile)

    fun saveReply(r: OutgoingReply) {
        val list = outbox().filterNot { it.id == r.id } + r
        writeReplies(outboxFile, list.sortedBy { it.createdMillis })
    }

    fun deleteReply(id: String) = writeReplies(outboxFile, outbox().filterNot { it.id == id })

    /** After a successful upload: move from outbox to sent (keep the last 200). */
    fun markSent(ids: Set<String>) {
        val (gone, keep) = outbox().partition { it.id in ids }
        writeReplies(outboxFile, keep)
        writeReplies(sentFile, (sent() + gone).takeLast(200))
    }

    @Synchronized
    private fun readReplies(f: File): List<OutgoingReply> {
        if (!f.exists()) return emptyList()
        val a = JSONArray(f.readText())
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            OutgoingReply(
                id = o.getString("id"), areaNumber = o.getString("area"), areaTag = o.optString("tag"),
                from = o.optString("from"), to = o.optString("to"), subject = o.optString("subject"),
                body = o.optString("body"), isPrivate = o.optBoolean("private"), replyTo = o.optInt("replyTo"),
                netAddress = o.optString("addr").ifEmpty { null }, netmail = o.optBoolean("netmail"),
                internet = o.optBoolean("internet"), createdMillis = o.optLong("created"),
            )
        }
    }

    @Synchronized
    private fun writeReplies(f: File, list: List<OutgoingReply>) {
        val a = JSONArray()
        list.forEach { r ->
            a.put(
                JSONObject().put("id", r.id).put("area", r.areaNumber).put("tag", r.areaTag).put("from", r.from)
                    .put("to", r.to).put("subject", r.subject).put("body", r.body).put("private", r.isPrivate)
                    .put("replyTo", r.replyTo).put("addr", r.netAddress ?: "").put("netmail", r.netmail)
                    .put("internet", r.internet).put("created", r.createdMillis)
            )
        }
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(a.toString())
        tmp.renameTo(f)
    }

    private val lastSyncFile = File(root, "lastsync.txt")

    /** One line describing the last sync (time and result), shown under the BBS name. */
    var lastSync: String?
        get() = lastSyncFile.takeIf { it.exists() }?.readText()
        set(v) { if (v == null) lastSyncFile.delete() else lastSyncFile.writeText(v) }

    /** Merged nodelist index and a one-line status of the last nodelist update. */
    val nodelistFile get() = File(root, "nodelist.tsv")
    private val nodelistStatusFile = File(root, "nodelist-status.txt")
    var nodelistStatus: String?
        get() = nodelistStatusFile.takeIf { it.exists() }?.readText()
        set(v) { if (v == null) nodelistStatusFile.delete() else nodelistStatusFile.writeText(v) }
    fun nodelistAgeMillis(): Long =
        if (nodelistFile.exists()) System.currentTimeMillis() - nodelistFile.lastModified() else Long.MAX_VALUE

    fun deleteAll() = root.deleteRecursively()
}
