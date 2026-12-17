package io.github.rmiles7721.bluemail.packet

import java.io.ByteArrayOutputStream

/*
 * QWK / QWKE, following blueMail's qwk.cc:
 *  - CONTROL.DAT: BBS info, user name, conference list, bulletin names
 *  - MESSAGES.DAT: 128-byte records; record 0 is a copyright block,
 *    each message is a header record followed by (chunks-1) text records
 *  - TOREADER.EXT (QWKE): area flags and alias
 *  - Replies: <BBSID>.MSG inside <BBSID>.REP, same record layout,
 *    first record is the BBSID, msgnum field carries the conference number.
 */

internal object QwkLayout {
    const val REC = 128
    const val STATUS = 0
    const val MSGNUM = 1      // 7
    const val DATE = 8        // 8  MM-DD-YY
    const val TIME = 16       // 5  HH:MM
    const val TO = 21         // 25
    const val FROM = 46       // 25
    const val SUBJECT = 71    // 25
    const val PASSWORD = 96   // 12
    const val REFNUM = 108    // 8
    const val CHUNKS = 116    // 6
    const val ALIVE = 122     // 1
    const val CONF = 123      // 2, little endian
    const val FIELD = 25
    const val QWKE_FROMTO = 60
    const val QWKE_SUBJECT = 80
}

/** One message record parsed from MESSAGES.DAT or a reply .MSG. */
internal class QwkRecord(
    val isPrivate: Boolean,
    val msgNumField: String,
    val date: String,
    val to: String,
    val from: String,
    val subject: String,
    val refNum: Int,
    val conference: Int,
    val bodyBytes: ByteArray,
)

/** "AREAFIX@705:1/1" -> ("AREAFIX", "705:1/1"); anything else -> (text, null). */
internal fun splitFidoName(text: String): Pair<String, String?> {
    val m = Regex("^(.*?)@(\\d+:\\d+/\\d+(?:\\.\\d+)?(?:@[\\w.]+)?)\\s*$").find(text.trim()) ?: return text to null
    return m.groupValues[1].trim() to m.groupValues[2]
}

internal object QwkRecords {
    /** Parse all message records after the first (copyright / BBSID) record. */
    fun parse(data: ByteArray): List<QwkRecord> {
        val out = ArrayList<QwkRecord>()
        var off = QwkLayout.REC
        while (off + QwkLayout.REC <= data.size) {
            val status = data[off + QwkLayout.STATUS].toInt() and 0xFF
            val chunks = BbsText.field(data, off + QwkLayout.CHUNKS, 6).trim().toIntOrNull() ?: 0
            if (chunks < 1) { off += QwkLayout.REC; continue } // damaged record: resync on next block
            val bodyLen = (chunks - 1) * QwkLayout.REC
            val bodyEnd = minOf(data.size, off + QwkLayout.REC + bodyLen)
            if (status != 0 && status != 0xFF) {
                val conf = (data[off + QwkLayout.CONF].toInt() and 0xFF) or
                    ((data[off + QwkLayout.CONF + 1].toInt() and 0xFF) shl 8)
                out += QwkRecord(
                    isPrivate = status == '*'.code || status == '+'.code,
                    msgNumField = BbsText.field(data, off + QwkLayout.MSGNUM, 7).trim(),
                    date = BbsText.field(data, off + QwkLayout.DATE, 8) + " " +
                        BbsText.field(data, off + QwkLayout.TIME, 5),
                    to = BbsText.field(data, off + QwkLayout.TO, QwkLayout.FIELD),
                    from = BbsText.field(data, off + QwkLayout.FROM, QwkLayout.FIELD),
                    subject = BbsText.field(data, off + QwkLayout.SUBJECT, QwkLayout.FIELD),
                    refNum = BbsText.field(data, off + QwkLayout.REFNUM, 8).trim().toIntOrNull() ?: 0,
                    conference = conf,
                    bodyBytes = data.copyOfRange(off + QwkLayout.REC, bodyEnd),
                )
            }
            off += QwkLayout.REC * chunks
        }
        return out
    }

    /** QWK text: 0xE3 = newline, CR dropped, NUL -> space, soft CR stripped, trailing blanks trimmed. */
    fun bodyText(raw: ByteArray): String {
        val bos = ByteArrayOutputStream(raw.size)
        for (b in raw) {
            when (val c = b.toInt() and 0xFF) {
                BbsText.QWK_NEWLINE -> bos.write('\n'.code)
                '\r'.code, BbsText.SOFT_CR -> {}
                0 -> bos.write(' '.code)
                else -> bos.write(c)
            }
        }
        return BbsText.decodeBody(bos.toByteArray()).trimEnd(' ', '\n', '\t')
    }

    /** QWKE extended header lines ("To:", "From:", "Subject:") at the start of the body. */
    fun splitKludges(body: String): Pair<Map<String, String>, String> {
        val found = HashMap<String, String>()
        var rest = body
        while (true) {
            val nl = rest.indexOf('\n').let { if (it < 0) rest.length else it }
            val line = rest.substring(0, nl)
            val key = listOf("To:", "From:", "Subject:").firstOrNull { line.startsWith(it) } ?: break
            found[key.dropLast(1)] = line.substring(key.length).trim()
            rest = if (nl < rest.length) rest.substring(nl + 1) else ""
        }
        // Writers put one blank line after the extended header lines.
        if (found.isNotEmpty() && rest.startsWith("\n")) rest = rest.substring(1)
        return found to rest
    }
}

object QwkReader {
    fun read(dir: PacketDir): Packet {
        val control = dir.find("control.dat")?.readBytes()?.let { BbsText.cp437(it) }
            ?: throw PacketException("CONTROL.DAT missing")
        val lines = control.split("\r\n", "\n", "\r").map { it.trimEnd() }
        fun line(i: Int) = lines.getOrNull(i) ?: ""

        val bbsName = line(0)
        val sysop = line(3).replace(Regex(",?\\s*Sysop\\s*$", RegexOption.IGNORE_CASE), "")
        val bbsId = line(4).substringAfter(',', "").trim().take(8).ifBlank { "QWK" }
        val userName = line(6).trim()

        // Conference list
        data class Conf(val number: Int, val name: String)
        val confs = LinkedHashMap<Int, Conf>()
        // The count line isn't trusted: Mystic can list more conferences than it says
        // (seen: "162" followed by 179 entries). Read the stated number, then keep going
        // while the next line is still a conference number; the bulletin file names follow.
        val count = (line(10).trim().toIntOrNull() ?: -1) + 1
        var i = 11
        var n = 0
        while (i < lines.size) {
            val num = line(i).trim().toIntOrNull()
            if (n >= count && num == null) break
            val name = line(i + 1).trim()
            if (num != null) confs[num] = Conf(num, name)
            i += 2
            n++
        }
        val bulletinNames = listOf(line(i), line(i + 1), line(i + 2)).map { it.trim() }.filter { it.isNotEmpty() }

        // QWKE extension file
        val ext = dir.find("toreader.ext")
        val qwke = ext != null
        val flags = HashMap<Int, MutableSet<AreaFlag>>()
        var alias = ""
        ext?.readBytes()?.let { BbsText.cp437(it) }?.lines()?.forEach { raw ->
            val l = raw.trim()
            val parts = l.split(Regex("\\s+"))
            when {
                parts.size >= 2 && parts[0].equals("AREA", true) -> {
                    val n = parts[1].toIntOrNull() ?: return@forEach
                    val f = parts.getOrNull(2) ?: ""
                    val set = mutableSetOf<AreaFlag>()
                    if (f.any { it in "apg" }) set += AreaFlag.SUBSCRIBED
                    if ('F' in f) set += AreaFlag.FORCED
                    if (f.any { it in "NI" }) set += AreaFlag.NETMAIL
                    if (f.any { it in "IU" }) set += AreaFlag.INTERNET
                    if ('R' in f) set += AreaFlag.READ_ONLY
                    if ('H' in f) set += AreaFlag.ALIAS
                    flags[n] = set
                }
                parts.size >= 2 && parts[0].equals("ALIAS", true) -> alias = l.substring(5).trim()
            }
        }

        val door = dir.find("door.id")?.readBytes()?.let { BbsText.cp437(it) }?.lines()
            ?.firstOrNull { it.trim().startsWith("DOOR", true) && it.contains('=') }
            ?.substringAfter('=')?.trim().orEmpty()

        val data = dir.find("messages.dat")?.readBytes() ?: throw PacketException("MESSAGES.DAT missing")
        val records = QwkRecords.parse(data)
        val byConf = LinkedHashMap<Int, MutableList<Message>>()
        for (c in confs.keys) byConf[c] = mutableListOf()

        for (r in records) {
            val areaFlags = flags[r.conference].orEmpty()
            var body = QwkRecords.bodyText(r.bodyBytes)
            var to = r.to
            var from = r.from
            var subject = r.subject
            var address: String? = null
            var toAddress: String? = null
            if (qwke) {
                val (k, rest) = QwkRecords.splitKludges(body)
                if (k.isNotEmpty()) {
                    body = rest
                    k["To"]?.let { to = it }
                    k["From"]?.let { from = it }
                    k["Subject"]?.let { subject = it }
                }
            }
            if (AreaFlag.NETMAIL in areaFlags) {
                // Mystic QWKE: "Name@zone:net/node" in From and To
                val (fName, fAddr) = splitFidoName(from)
                val (tName, tAddr) = splitFidoName(to)
                if (fAddr != null) { from = fName; address = fAddr }
                if (tAddr != null) { to = tName; toAddress = tAddr }
                if (AreaFlag.INTERNET in areaFlags) {
                    address = to // QWKE puts the e-mail address in the To kludge
                } else if (address == null && subject.startsWith("@")) {
                    address = subject.substring(1).substringBefore(' ')
                }
            }
            val list = byConf.getOrPut(r.conference) { mutableListOf() }
            list += Message(
                areaNumber = r.conference.toString(),
                index = list.size,
                number = r.msgNumField.toIntOrNull() ?: 0,
                from = from,
                to = to,
                subject = subject,
                date = r.date,
                epochMillis = BbsText.parseDate(r.date),
                replyTo = r.refNum,
                isPrivate = r.isPrivate,
                isPersonal = to.equals(userName, true) || (alias.isNotEmpty() && to.equals(alias, true)),
                netAddress = address,
                body = body,
                toAddress = toAddress,
            )
        }

        val areas = byConf.map { (num, msgs) ->
            val name = confs[num]?.name ?: "Conference $num"
            val f = flags[num] ?: if (qwke) emptySet() else setOf(AreaFlag.SUBSCRIBED)
            Area(num.toString(), name, name, f, msgs)
        }.sortedBy { it.number.toIntOrNull() ?: Int.MAX_VALUE }

        val bulletins = (bulletinNames + dir.names().filter { it.lowercase().startsWith("blt-") })
            .distinctBy { it.lowercase() }
            .mapNotNull { n -> dir.find(n)?.let { Bulletin(it.name, BbsText.decodeBody(it.readBytes())) } }

        return Packet(
            format = if (qwke) PacketFormat.QWKE else PacketFormat.QWK,
            packetId = bbsId,
            bbsName = bbsName,
            sysop = sysop,
            userName = userName,
            aliasName = alias,
            areas = areas,
            bulletins = bulletins,
            maxFromTo = if (qwke) QwkLayout.QWKE_FROMTO else QwkLayout.FIELD,
            maxSubject = if (qwke) QwkLayout.QWKE_SUBJECT else QwkLayout.FIELD,
            door = door,
        )
    }
}

object QwkReplyWriter {
    /** Build the zipped <BBSID>.REP containing <BBSID>.MSG. */
    fun write(packet: Packet, replies: List<OutgoingReply>): ByteArray {
        val id = packet.packetId.uppercase()
        val msg = msgFile(id, packet.format == PacketFormat.QWKE, replies, packet.mysticNetmail)
        return Archive.zip(listOf("$id.MSG" to msg))
    }

    fun msgFile(bbsId: String, qwke: Boolean, replies: List<OutgoingReply>, mysticNetmail: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(pad(bbsId, QwkLayout.REC))
        for (r in replies) writeOne(out, qwke, r, mysticNetmail)
        return out.toByteArray()
    }

    private fun writeOne(out: ByteArrayOutputStream, qwke: Boolean, r: OutgoingReply, mysticNetmail: Boolean) {
        var to = r.to
        var subject = r.subject
        val from = r.from
        val kludge = StringBuilder()
        var fido = r.netmail && !r.internet && !r.netAddress.isNullOrBlank()
        if (fido && mysticNetmail) {
            // Mystic routes netmail from "Name@zone:net/node" in the To field.
            to = "${r.to.trim()}@${r.netAddress!!.trim()}"
            fido = false
        }
        val email = r.netmail && r.internet && !r.netAddress.isNullOrBlank()
        if (qwke) {
            if (email) to = r.netAddress!!.take(QwkLayout.QWKE_FROMTO)
            if (to.length > 25 || email) kludge.append("To: ").append(to).append('\n')
            if (from.length > 25) kludge.append("From: ").append(from).append('\n')
            if (subject.length > 25 || fido) kludge.append("Subject: ").append(subject).append('\n')
            if (kludge.isNotEmpty()) kludge.append('\n')
        }
        if (fido) subject = "@" + r.netAddress
        if (email) to = "INTERNET"

        // Body: newline -> 0xE3, terminated by 0xE3, padded with spaces to whole records.
        val text = (kludge.toString() + r.body.replace("\r\n", "\n").trimEnd('\n'))
        val bytes = BbsText.encodeCp437(text).map { if (it == '\n'.code.toByte()) BbsText.QWK_NEWLINE.toByte() else it }
            .toMutableList()
        if (bytes.isEmpty() || (bytes.last().toInt() and 0xFF) != BbsText.QWK_NEWLINE) bytes += BbsText.QWK_NEWLINE.toByte()
        val chunks = (bytes.size + QwkLayout.REC - 1) / QwkLayout.REC + 1

        val h = ByteArray(QwkLayout.REC) { ' '.code.toByte() }
        h[QwkLayout.STATUS] = (if (r.isPrivate) '*' else ' ').code.toByte()
        put(h, QwkLayout.MSGNUM, String.format(java.util.Locale.US, " %-6d", r.areaNumber.toIntOrNull() ?: 0), 7)
        val date = BbsText.qwkDate(r.createdMillis)
        put(h, QwkLayout.DATE, date.substring(0, 8), 8)
        put(h, QwkLayout.TIME, date.substring(9, 14), 5)
        put(h, QwkLayout.TO, to, 25)
        put(h, QwkLayout.FROM, from, 25)
        put(h, QwkLayout.SUBJECT, subject, 25)
        if (r.replyTo > 0) put(h, QwkLayout.REFNUM, String.format(java.util.Locale.US, " %-7d", r.replyTo), 8)
        put(h, QwkLayout.CHUNKS, String.format(java.util.Locale.US, "%-6d", chunks), 6)
        h[QwkLayout.ALIVE] = 0xE1.toByte()
        val conf = r.areaNumber.toIntOrNull() ?: 0
        h[QwkLayout.CONF] = (conf and 0xFF).toByte()
        h[QwkLayout.CONF + 1] = ((conf shr 8) and 0xFF).toByte()
        out.write(h)

        val body = ByteArray((chunks - 1) * QwkLayout.REC) { ' '.code.toByte() }
        for (k in bytes.indices) body[k] = bytes[k]
        out.write(body)
    }

    private fun put(dst: ByteArray, off: Int, value: String, len: Int) {
        val b = BbsText.encodeCp437(value)
        for (k in 0 until minOf(len, b.size)) dst[off + k] = b[k]
    }

    private fun pad(s: String, len: Int): ByteArray {
        val b = ByteArray(len) { ' '.code.toByte() }
        put(b, 0, s, len)
        return b
    }
}
