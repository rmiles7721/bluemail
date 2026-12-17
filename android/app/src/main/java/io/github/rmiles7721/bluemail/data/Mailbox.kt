package io.github.rmiles7721.bluemail.data

import android.content.Context
import io.github.rmiles7721.bluemail.packet.Archive
import io.github.rmiles7721.bluemail.packet.Area
import io.github.rmiles7721.bluemail.packet.AreaFlag
import io.github.rmiles7721.bluemail.packet.Bulletin
import io.github.rmiles7721.bluemail.packet.PacketFormat
import io.github.rmiles7721.bluemail.packet.Message
import io.github.rmiles7721.bluemail.packet.PacketLoader
import io.github.rmiles7721.bluemail.packet.OutgoingReply
import io.github.rmiles7721.bluemail.packet.Packet
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Everything kept on the device for one BBS:
 *   messages.db  every downloaded message, with its read state (see [MessageDb])
 *   meta.json    the latest packet's header, areas and bulletins (replies are built from it)
 *   packets/     downloaded packet files, kept until the retention limit
 *   outbox.json / sent.json   replies waiting for upload / already uploaded
 * state.json is the read state from before the database (0.5.x and earlier); it is
 * imported once and then left alone.
 */
class Mailbox(context: Context, val profileId: String) {
    private val root = File(context.filesDir, "bbs/$profileId").apply { mkdirs() }
    private val packetsDir = File(root, "packets").apply { mkdirs() }
    private val workDir = File(root, "current")
    private val stateFile = File(root, "state.json")
    private val metaFile = File(root, "meta.json")
    private val migratedFile = File(root, "db-imported")
    private val outboxFile = File(root, "outbox.json")
    private val sentFile = File(root, "sent.json")
    private val db = dbFor(context, profileId, root)

    fun packets(): List<File> =
        (packetsDir.listFiles() ?: emptyArray()).filter { it.isFile }.sortedByDescending { it.lastModified() }

    /** Store a freshly downloaded packet file. Call [import] to add its messages. */
    fun addPacket(remoteName: String, bytes: ByteArray): File {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val base = remoteName.substringAfterLast('/')
        // Two downloads in the same second get "-2", "-3"… instead of overwriting each other.
        var f = File(packetsDir, "$stamp-$base")
        var n = 2
        while (f.exists()) f = File(packetsDir, "$stamp-${n++}-$base")
        f.writeBytes(bytes)
        return f
    }

    fun packetFile(name: String): File? = File(packetsDir, name).takeIf { it.isFile }

    /** Delete a packet file. Its messages stay in the database. */
    fun deletePacket(name: String) {
        File(packetsDir, name).delete()
    }

    /** Parse a stored packet file. */
    @Synchronized
    fun parse(file: File): Packet {
        workDir.deleteRecursively()
        file.inputStream().use { Archive.unzip(it, workDir) }
        return PacketLoader.load(workDir).also { workDir.deleteRecursively() }
    }

    /** Add a downloaded packet's messages to the database and make its header the current one. */
    @Synchronized
    fun import(file: File, readKeys: Set<String> = emptySet()): MessageDb.Imported {
        val p = parse(file)
        val result = db.import(file.name, p, file.lastModified(), readKeys)
        saveMeta(p)
        return result
    }

    /**
     * Everything stored for this BBS as one packet: the latest packet's header, areas and
     * bulletins, with every message in the database. Returns null before the first download.
     * Read keys for it are in [openedRead].
     */
    @Synchronized
    fun open(): Pair<String, Packet>? {
        migrateIfNeeded()
        val meta = loadMeta() ?: return null
        val (byArea, read) = db.load()
        val known = meta.areas.map { it.number }.toSet()
        val areas = meta.areas.map { it.copy(messages = byArea[it.number].orEmpty()) } +
            byArea.keys.filter { it !in known }.map { Area(it, "", "", emptySet(), byArea.getValue(it)) }
        openedRead = read
        return "messages" to meta.copy(areas = areas)
    }

    /** Read keys for the last [open]. */
    var openedRead: Set<String> = emptySet()
        private set

    /** Keys are message keys ("area:#id"). */
    fun setRead(keys: Collection<String>, read: Boolean) {
        db.setRead(keys.mapNotNull { it.substringAfter(":#", "").toLongOrNull() }, read)
    }

    /**
     * Retention: delete read messages and packet files downloaded more than [days] days
     * ago. Unread messages are never deleted. 0 keeps everything.
     */
    @Synchronized
    fun purge(days: Int): Int {
        if (days <= 0) return 0
        val cutoff = System.currentTimeMillis() - days * 86_400_000L
        val removed = db.purgeRead(cutoff)
        packets().filter { it.lastModified() < cutoff }.forEach { it.delete() }
        return removed
    }

    fun messageCount() = db.count()

    /** First open after updating: import every packet already on the phone, keeping its read marks. */
    private fun migrateIfNeeded() {
        if (migratedFile.exists()) return
        val read = readOldState()
        for (f in packets().reversed()) { // oldest first, so the newest packet's header wins
            runCatching { import(f, read[f.name].orEmpty()) }
        }
        migratedFile.writeText("1")
    }

    private fun readOldState(): Map<String, Set<String>> {
        if (!stateFile.exists()) return emptyMap()
        return runCatching {
            val r = JSONObject(stateFile.readText()).optJSONObject("read") ?: return emptyMap()
            r.keys().asSequence().associateWith { k ->
                val a = r.getJSONArray(k)
                (0 until a.length()).map { a.getString(it) }.toSet()
            }
        }.getOrDefault(emptyMap())
    }

    // ---- packet header (meta.json) ----

    private fun saveMeta(p: Packet) {
        // Keep areas the old header had that the new packet doesn't list, so their stored mail keeps its name.
        val old = loadMeta()?.areas.orEmpty()
        val areas = p.areas.map { it.copy(messages = emptyList()) } +
            old.filter { o -> p.areas.none { it.number == o.number } }
        val o = JSONObject()
            .put("format", p.format.name).put("packetId", p.packetId).put("bbsName", p.bbsName)
            .put("sysop", p.sysop).put("userName", p.userName).put("aliasName", p.aliasName)
            .put("maxFromTo", p.maxFromTo).put("maxSubject", p.maxSubject).put("usesUpl", p.usesUpl).put("door", p.door)
            .put("areas", JSONArray(areas.map { a ->
                JSONObject().put("number", a.number).put("tag", a.tag).put("title", a.title)
                    .put("flags", JSONArray(a.flags.map { it.name }))
            }))
            .put("bulletins", JSONArray(p.bulletins.map { JSONObject().put("name", it.name).put("text", it.text) }))
        val tmp = File(root, "meta.json.tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(metaFile)
    }

    private fun loadMeta(): Packet? {
        if (!metaFile.exists()) return null
        val o = JSONObject(metaFile.readText())
        fun arr(k: String) = o.optJSONArray(k) ?: JSONArray()
        val areas = arr("areas").let { a ->
            (0 until a.length()).map { i ->
                val x = a.getJSONObject(i)
                val f = x.optJSONArray("flags") ?: JSONArray()
                Area(x.getString("number"), x.optString("tag"), x.optString("title"),
                    (0 until f.length()).mapNotNull { runCatching { AreaFlag.valueOf(f.getString(it)) }.getOrNull() }.toSet(),
                    emptyList())
            }
        }
        val bulletins = arr("bulletins").let { a ->
            (0 until a.length()).map { a.getJSONObject(it).let { b -> Bulletin(b.optString("name"), b.optString("text")) } }
        }
        return Packet(
            format = PacketFormat.valueOf(o.getString("format")), packetId = o.optString("packetId"),
            bbsName = o.optString("bbsName"), sysop = o.optString("sysop"), userName = o.optString("userName"),
            aliasName = o.optString("aliasName"), areas = areas, bulletins = bulletins,
            maxFromTo = o.optInt("maxFromTo", 25), maxSubject = o.optInt("maxSubject", 25),
            usesUpl = o.optBoolean("usesUpl", true), door = o.optString("door"),
        )
    }

    companion object {
        // One open database per BBS for the whole app (app, sync worker and Tasker share it).
        private val dbs = java.util.concurrent.ConcurrentHashMap<String, MessageDb>()
        private fun dbFor(context: Context, id: String, dir: File) =
            dbs.getOrPut(dir.absolutePath) { MessageDb(context.applicationContext, dir) }
        /** Tests: forget open databases between runs. */
        internal fun closeAll() { dbs.values.forEach { it.close() }; dbs.clear() }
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

    fun deleteAll() { dbs.remove(root.absolutePath)?.close(); root.deleteRecursively() }
}
