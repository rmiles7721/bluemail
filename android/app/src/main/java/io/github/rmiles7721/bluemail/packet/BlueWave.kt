package io.github.rmiles7721.bluemail.packet

import java.io.ByteArrayOutputStream

/*
 * Blue Wave v3, following blueMail's bwave.cc / bluewave.h.
 * Download: <ID>.INF (header + area records), <ID>.MIX (area index),
 *           <ID>.FTI (message headers), <ID>.DAT (message text).
 * Upload:   <ID>.NEW = zip of <ID>.UPL (header + records) and one text file per reply
 *           (plus <ID>.UPI for doors that predate .UPL).
 * All integers are little endian; strings are NUL terminated.
 */

private fun ByteArray.u16(off: Int) =
    (this[off].toInt() and 0xFF) or ((this[off + 1].toInt() and 0xFF) shl 8)

private fun ByteArray.u32(off: Int): Long =
    (u16(off).toLong()) or (u16(off + 2).toLong() shl 16)

internal object BwLayout {
    // INF header (original length 1230)
    const val INF_VER = 0
    const val INF_READERFILES = 1      // 5 x 13
    const val INF_LOGINNAME = 76       // 43
    const val INF_ALIASNAME = 119      // 43
    const val INF_ZONE = 184
    const val INF_NET = 186
    const val INF_NODE = 188
    const val INF_POINT = 190
    const val INF_SYSOP = 192          // 41
    const val INF_CTRL_FLAGS = 233
    const val INF_SYSTEMNAME = 235     // 65
    const val INF_HEADER_LEN = 976
    const val INF_AREAINFO_LEN = 978
    const val INF_MIX_LEN = 980
    const val INF_FTI_LEN = 982
    const val INF_USES_UPL = 984
    const val INF_FROMTO_LEN = 985
    const val INF_SUBJECT_LEN = 986
    const val INF_PACKET_ID = 987      // 9
    const val ORIG_INF_HEADER = 1230
    const val ORIG_INF_AREA = 80
    const val ORIG_MIX = 14
    const val ORIG_FTI = 186

    // INF area record
    const val A_AREANUM = 0            // 6
    const val A_ECHOTAG = 6            // 21
    const val A_TITLE = 27             // 50
    const val A_FLAGS = 77
    const val A_NETTYPE = 79

    const val INF_SCANNING = 0x0001
    const val INF_ALIAS_NAME = 0x0002
    const val INF_NETMAIL = 0x0010
    const val INF_POST = 0x0020
    const val NET_INTERNET = 1

    // FTI record
    const val F_FROM = 0               // 36
    const val F_TO = 36                // 36
    const val F_SUBJECT = 72           // 72
    const val F_DATE = 144             // 20
    const val F_MSGNUM = 164
    const val F_REPLYTO = 166
    const val F_MSGPTR = 170
    const val F_MSGLEN = 174
    const val F_FLAGS = 178
    const val F_ORIG_ZONE = 180
    const val F_ORIG_NET = 182
    const val F_ORIG_NODE = 184
    const val FTI_PRIVATE = 0x0001

    // UPL
    const val UPL_HEADER_LEN = 256
    const val UPL_REC_LEN = 320
    const val UPL_PRIVATE = 0x0002
    const val UPL_NETMAIL = 0x0010
    const val UPL_IS_REPLY = 0x0020
    const val UPI_HEADER_LEN = 55
    const val UPI_REC_LEN = 184
    const val UPI_PRIVATE = 0x40
}

object BlueWaveReader {
    fun read(dir: PacketDir): Packet {
        val infFile = dir.findByExtension("inf").first()
        val baseId = infFile.name.substringBeforeLast('.')
        val inf = infFile.readBytes()
        if (inf.size < BwLayout.ORIG_INF_HEADER) throw PacketException("${infFile.name} is too short")

        val headerLen = maxOf(inf.u16(BwLayout.INF_HEADER_LEN), BwLayout.ORIG_INF_HEADER)
        val areaLen = maxOf(inf.u16(BwLayout.INF_AREAINFO_LEN), BwLayout.ORIG_INF_AREA)
        val mixLen = maxOf(inf.u16(BwLayout.INF_MIX_LEN), BwLayout.ORIG_MIX)
        val ftiLen = maxOf(inf.u16(BwLayout.INF_FTI_LEN), BwLayout.ORIG_FTI)
        val ver = inf[BwLayout.INF_VER].toInt() and 0xFF
        val usesUpl = inf[BwLayout.INF_USES_UPL].toInt() != 0 || ver >= 3
        val maxFromTo = (inf[BwLayout.INF_FROMTO_LEN].toInt() and 0xFF).let { if (it == 0 || it > 35) 35 else it }
        val maxSubject = (inf[BwLayout.INF_SUBJECT_LEN].toInt() and 0xFF).let { if (it == 0 || it > 71) 71 else it }
        val packetId = BbsText.cString(inf, BwLayout.INF_PACKET_ID, 9).ifBlank { baseId }
        val login = BbsText.cString(inf, BwLayout.INF_LOGINNAME, 43)
        val alias = BbsText.cString(inf, BwLayout.INF_ALIASNAME, 43)

        fun sibling(ext: String) = dir.find("$baseId.$ext") ?: dir.findByExtension(ext).firstOrNull()
        val mix = sibling("mix")?.readBytes() ?: throw PacketException("$baseId.MIX missing")
        val fti = sibling("fti")?.readBytes() ?: throw PacketException("$baseId.FTI missing")
        val dat = sibling("dat")?.readBytes() ?: throw PacketException("$baseId.DAT missing")

        // MIX: areanum -> (count, offset into FTI)
        data class Mix(val total: Int, val ptr: Long)
        val mixes = HashMap<String, Mix>()
        var m = 0
        while (m + BwLayout.ORIG_MIX <= mix.size) {
            val num = BbsText.cString(mix, m, 6).trim()
            mixes[num.lowercase()] = Mix(mix.u16(m + 6), mix.u32(m + 10))
            m += mixLen
        }

        val areas = ArrayList<Area>()
        var a = headerLen
        while (a + BwLayout.ORIG_INF_AREA <= inf.size) {
            val number = BbsText.cString(inf, a + BwLayout.A_AREANUM, 6).trim()
            val tag = BbsText.cString(inf, a + BwLayout.A_ECHOTAG, 21)
            val title = BbsText.cString(inf, a + BwLayout.A_TITLE, 50)
            val bw = inf.u16(a + BwLayout.A_FLAGS)
            val internet = (inf[a + BwLayout.A_NETTYPE].toInt() and 0xFF) == BwLayout.NET_INTERNET
            val flags = buildSet {
                if (bw and BwLayout.INF_SCANNING != 0) add(AreaFlag.SUBSCRIBED)
                if (bw and BwLayout.INF_NETMAIL != 0) add(AreaFlag.NETMAIL)
                if (internet) add(AreaFlag.INTERNET)
                if (bw and BwLayout.INF_POST == 0) add(AreaFlag.READ_ONLY)
                if (bw and BwLayout.INF_ALIAS_NAME != 0) add(AreaFlag.ALIAS)
            }
            val msgs = ArrayList<Message>()
            mixes[number.lowercase()]?.let { mx ->
                for (k in 0 until mx.total) {
                    val o = (mx.ptr + k.toLong() * ftiLen).toInt()
                    if (o < 0 || o + BwLayout.ORIG_FTI > fti.size) break
                    val to = BbsText.cString(fti, o + BwLayout.F_TO, 36)
                    val date = BbsText.cString(fti, o + BwLayout.F_DATE, 20)
                    val zone = fti.u16(o + BwLayout.F_ORIG_ZONE)
                    val body = bwBody(dat, fti.u32(o + BwLayout.F_MSGPTR), fti.u32(o + BwLayout.F_MSGLEN))
                    val addr = when {
                        zone != 0 -> "$zone:${fti.u16(o + BwLayout.F_ORIG_NET)}/${fti.u16(o + BwLayout.F_ORIG_NODE)}"
                        else -> null
                    }
                    msgs += Message(
                        areaNumber = number,
                        index = msgs.size,
                        number = fti.u16(o + BwLayout.F_MSGNUM),
                        from = BbsText.cString(fti, o + BwLayout.F_FROM, 36),
                        to = to,
                        subject = BbsText.cString(fti, o + BwLayout.F_SUBJECT, 72),
                        date = date,
                        epochMillis = BbsText.parseDate(date),
                        replyTo = fti.u16(o + BwLayout.F_REPLYTO),
                        isPrivate = fti.u16(o + BwLayout.F_FLAGS) and BwLayout.FTI_PRIVATE != 0,
                        isPersonal = to.equals(login, true) || (alias.isNotBlank() && to.equals(alias, true)),
                        netAddress = addr,
                        body = body,
                    )
                }
            }
            areas += Area(number, tag, title, flags, msgs)
            a += areaLen
        }

        val bulletins = (0 until 5).map { BbsText.cString(inf, BwLayout.INF_READERFILES + it * 13, 13) }
            .filter { it.isNotBlank() }
            .mapNotNull { n -> dir.find(n)?.let { Bulletin(it.name, BbsText.decodeBody(it.readBytes())) } }

        return Packet(
            format = PacketFormat.BLUE_WAVE,
            packetId = packetId,
            bbsName = BbsText.cString(inf, BwLayout.INF_SYSTEMNAME, 65),
            sysop = BbsText.cString(inf, BwLayout.INF_SYSOP, 41),
            userName = login,
            aliasName = alias,
            areas = areas,
            bulletins = bulletins,
            maxFromTo = maxFromTo,
            maxSubject = maxSubject,
            usesUpl = usesUpl,
        )
    }

    /** Message text: leading space skipped, CR = newline, LF dropped, NUL -> space, soft CR stripped. */
    internal fun bwBody(dat: ByteArray, ptr: Long, len: Long): String {
        val start = ptr.toInt()
        if (start < 0 || start >= dat.size) return ""
        val end = minOf(dat.size.toLong(), ptr + len).toInt()
        val bos = ByteArrayOutputStream(end - start)
        for (i in start until end) {
            val c = dat[i].toInt() and 0xFF
            if (i == start && c == ' '.code) continue
            when (c) {
                '\r'.code -> bos.write('\n'.code)
                '\n'.code, BbsText.SOFT_CR -> {}
                0 -> bos.write(' '.code)
                else -> bos.write(c)
            }
        }
        return BbsText.decodeBody(bos.toByteArray()).trimEnd(' ', '\n')
    }
}

object BlueWaveReplyWriter {
    const val READER_NAME = "blueMail for Android"

    fun write(packet: Packet, replies: List<OutgoingReply>): ByteArray {
        val id = packet.packetId.uppercase().take(8)
        val files = ArrayList<Pair<String, ByteArray>>()
        val upl = ByteArrayOutputStream()
        upl.write(uplHeader(packet))
        val upi = ByteArrayOutputStream()
        upi.write(ByteArray(BwLayout.UPI_HEADER_LEN))

        replies.forEachIndexed { n, r ->
            val fname = "BM%05d.MSG".format(n + 1)
            // DOS line endings, as blueMail writes them for interchangeability.
            files += fname to BbsText.encodeCp437(r.body.replace("\r\n", "\n").trimEnd('\n').replace("\n", "\r\n") + "\r\n")
            upl.write(uplRecord(r, fname))
            if (!r.netmail) upi.write(upiRecord(r, fname))
        }
        files += "$id.UPL" to upl.toByteArray()
        if (!packet.usesUpl) files += "$id.UPI" to upi.toByteArray()
        return Archive.zip(files)
    }

    private fun uplHeader(p: Packet): ByteArray {
        val h = ByteArray(BwLayout.UPL_HEADER_LEN)
        // vernum: version text with every byte shifted down by 10 (Blue Wave "encryption")
        val ver = "0.1".toByteArray(Charsets.US_ASCII).map { (it - 10).toByte() }
        ver.forEachIndexed { i, b -> h[10 + i] = b }
        h[30] = 0 // reader_major
        h[31] = 1 // reader_minor
        str(h, 32, READER_NAME, 80)
        le16(h, 112, BwLayout.UPL_HEADER_LEN)
        le16(h, 114, BwLayout.UPL_REC_LEN)
        str(h, 116, p.userName, 44)
        str(h, 160, p.aliasName, 44)
        str(h, 204, "blueMail", 16)
        return h
    }

    private fun uplRecord(r: OutgoingReply, fname: String): ByteArray {
        val b = ByteArray(BwLayout.UPL_REC_LEN)
        str(b, 0, r.from, 36)
        str(b, 36, r.to, 36)
        str(b, 72, r.subject, 72)
        var attr = 0
        if (r.isPrivate) attr = attr or BwLayout.UPL_PRIVATE
        if (r.replyTo > 0) attr = attr or BwLayout.UPL_IS_REPLY
        if (r.netmail) {
            attr = attr or BwLayout.UPL_NETMAIL
            val a = r.netAddress.orEmpty()
            if (r.internet) str(b, 220, a, 100)
            else parseFido(a)?.let { (z, n, nd, pt) ->
                le16(b, 144, z); le16(b, 146, n); le16(b, 148, nd); le16(b, 150, pt)
            }
        }
        le16(b, 152, attr)
        le32(b, 156, r.createdMillis / 1000)
        le32(b, 160, r.replyTo.toLong())
        str(b, 164, fname, 13)
        str(b, 177, r.areaTag, 21)
        b[219] = if (r.internet) BwLayout.NET_INTERNET.toByte() else 0
        return b
    }

    private fun upiRecord(r: OutgoingReply, fname: String): ByteArray {
        val b = ByteArray(BwLayout.UPI_REC_LEN)
        str(b, 0, r.from, 36)
        str(b, 36, r.to, 36)
        str(b, 72, r.subject, 72)
        le32(b, 144, r.createdMillis / 1000)
        str(b, 148, fname, 13)
        str(b, 161, r.areaTag, 21)
        if (r.isPrivate) b[182] = BwLayout.UPI_PRIVATE.toByte()
        return b
    }

    /** "zone:net/node[.point]" */
    internal fun parseFido(a: String): List<Int>? {
        val m = Regex("^(\\d+):(\\d+)/(\\d+)(?:\\.(\\d+))?").find(a.trim()) ?: return null
        return listOf(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt(),
            m.groupValues[4].toIntOrNull() ?: 0)
    }

    /** Writes at most len-1 bytes so the field stays NUL terminated. */
    private fun str(dst: ByteArray, off: Int, s: String, len: Int) {
        val e = BbsText.encodeCp437(s)
        for (i in 0 until minOf(e.size, len - 1)) dst[off + i] = e[i]
    }

    private fun le16(dst: ByteArray, off: Int, v: Int) {
        dst[off] = (v and 0xFF).toByte(); dst[off + 1] = ((v shr 8) and 0xFF).toByte()
    }

    private fun le32(dst: ByteArray, off: Int, v: Long) {
        le16(dst, off, (v and 0xFFFF).toInt()); le16(dst, off + 2, ((v shr 16) and 0xFFFF).toInt())
    }
}

/** Reads a .UPL back; used by tests and to sanity-check what we upload. */
internal object UplReader {
    class Rec(val from: String, val to: String, val subject: String, val attr: Int, val replyTo: Long,
              val fileName: String, val echoTag: String, val netDest: String)

    fun read(upl: ByteArray): List<Rec> {
        val hLen = upl.u16(112); val rLen = upl.u16(114)
        val out = ArrayList<Rec>()
        var o = hLen
        while (o + rLen <= upl.size) {
            out += Rec(
                BbsText.cString(upl, o, 36), BbsText.cString(upl, o + 36, 36), BbsText.cString(upl, o + 72, 72),
                upl.u16(o + 152), upl.u32(o + 160), BbsText.cString(upl, o + 164, 13),
                BbsText.cString(upl, o + 177, 21), BbsText.cString(upl, o + 220, 100),
            )
            o += rLen
        }
        return out
    }
}
