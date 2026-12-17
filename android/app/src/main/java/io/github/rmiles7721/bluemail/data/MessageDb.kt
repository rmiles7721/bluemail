package io.github.rmiles7721.bluemail.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.github.rmiles7721.bluemail.packet.Message
import io.github.rmiles7721.bluemail.packet.Packet
import java.io.File
import java.security.MessageDigest

/**
 * Every message downloaded from one BBS, kept until the retention limit deletes it.
 * Read messages are deleted once they are older than the limit (counted from download);
 * unread messages are never deleted automatically.
 */
class MessageDb(context: Context, dir: File) :
    SQLiteOpenHelper(context, File(dir, "messages.db").absolutePath, null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                area TEXT NOT NULL,
                num INTEGER NOT NULL,
                from_name TEXT NOT NULL,
                to_name TEXT NOT NULL,
                subject TEXT NOT NULL,
                date TEXT NOT NULL,
                epoch INTEGER,
                reply_to INTEGER NOT NULL,
                private INTEGER NOT NULL,
                personal INTEGER NOT NULL,
                net_addr TEXT,
                to_addr TEXT,
                body TEXT NOT NULL,
                received INTEGER NOT NULL,
                read INTEGER NOT NULL DEFAULT 0,
                packet TEXT NOT NULL,
                fp TEXT NOT NULL UNIQUE
            )"""
        )
        db.execSQL("CREATE INDEX messages_area ON messages(area, epoch, num)")
        db.execSQL("CREATE INDEX messages_received ON messages(received)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    class Imported(val added: Int, val personal: Int)

    /**
     * Add a packet's messages. A message already stored (same area, number, date, people,
     * subject and text) is skipped, so repeats keep their existing read state.
     * [readKeys] are "area:index" keys from the old per-packet read state (migration only).
     */
    fun import(packetName: String, packet: Packet, received: Long, readKeys: Set<String> = emptySet()): Imported {
        var added = 0
        var personal = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (a in packet.areas) for (m in a.messages) {
                val cv = ContentValues().apply {
                    put("area", a.number); put("num", m.number); put("from_name", m.from); put("to_name", m.to)
                    put("subject", m.subject); put("date", m.date); put("epoch", m.epochMillis)
                    put("reply_to", m.replyTo); put("private", if (m.isPrivate) 1 else 0)
                    put("personal", if (m.isPersonal) 1 else 0); put("net_addr", m.netAddress); put("to_addr", m.toAddress)
                    put("body", m.body); put("received", received)
                    put("read", if ("${a.number}:${m.index}" in readKeys) 1 else 0)
                    put("packet", packetName); put("fp", fingerprint(a.number, m))
                }
                if (db.insertWithOnConflict("messages", null, cv, SQLiteDatabase.CONFLICT_IGNORE) != -1L) {
                    added++
                    if (m.isPersonal) personal++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return Imported(added, personal)
    }

    /** All stored messages, by area, oldest first; and the ids that have been read. */
    fun load(): Pair<Map<String, List<Message>>, Set<String>> {
        val byArea = LinkedHashMap<String, MutableList<Message>>()
        val read = HashSet<String>()
        readableDatabase.rawQuery(
            "SELECT id, area, num, from_name, to_name, subject, date, epoch, reply_to, private, personal, " +
                "net_addr, to_addr, body, read FROM messages ORDER BY area, COALESCE(epoch, 0), num, id",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val area = c.getString(1)
                val list = byArea.getOrPut(area) { mutableListOf() }
                val m = Message(
                    areaNumber = area, index = list.size, number = c.getInt(2), from = c.getString(3), to = c.getString(4),
                    subject = c.getString(5), date = c.getString(6), epochMillis = if (c.isNull(7)) null else c.getLong(7),
                    replyTo = c.getInt(8), isPrivate = c.getInt(9) != 0, isPersonal = c.getInt(10) != 0,
                    netAddress = c.getString(11), body = c.getString(13), toAddress = c.getString(12), dbId = c.getLong(0),
                )
                list += m
                if (c.getInt(14) != 0) read += m.key
            }
        }
        return byArea to read
    }

    fun setRead(ids: Collection<Long>, read: Boolean) {
        if (ids.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val cv = ContentValues().apply { put("read", if (read) 1 else 0) }
            ids.forEach { db.update("messages", cv, "id = ?", arrayOf(it.toString())) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Delete read messages downloaded before [cutoff]. Returns how many. */
    fun purgeRead(cutoff: Long): Int = writableDatabase.delete("messages", "read = 1 AND received < ?", arrayOf(cutoff.toString()))

    fun count(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM messages", null).use { it.moveToFirst(); it.getInt(0) }

    private fun fingerprint(area: String, m: Message): String {
        val md = MessageDigest.getInstance("SHA-1")
        listOf(area, m.number.toString(), m.date, m.from, m.to, m.subject, m.body).forEach {
            md.update(it.toByteArray()); md.update(0)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
