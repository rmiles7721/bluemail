package io.github.rmiles7721.bluemail.packet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

class BlueWaveTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun str(b: ByteArray, off: Int, s: String) = s.toByteArray(Charsets.ISO_8859_1).copyInto(b, off)
    private fun le16(b: ByteArray, off: Int, v: Int) { b[off] = v.toByte(); b[off + 1] = (v shr 8).toByte() }
    private fun le32(b: ByteArray, off: Int, v: Int) { le16(b, off, v and 0xFFFF); le16(b, off + 2, v ushr 16) }

    private fun makePacket(usesUpl: Boolean = true): File {
        val dir = tmp.newFolder()
        val inf = ByteArray(1230 + 2 * 80)
        inf[0] = if (usesUpl) 3 else 2
        str(inf, 1, "BULLETIN.1")
        str(inf, 76, "Ray Miles")
        str(inf, 119, "Shadow")
        le16(inf, 184, 1); le16(inf, 186, 2); le16(inf, 188, 3)
        str(inf, 192, "The Sysop")
        str(inf, 235, "Shadowscope BBS")
        le16(inf, 976, 1230); le16(inf, 978, 80); le16(inf, 980, 14); le16(inf, 982, 186)
        inf[984] = if (usesUpl) 1 else 0
        str(inf, 987, "SHADOW")
        // area 1: local echo, scanning + post
        str(inf, 1230, "1"); str(inf, 1236, "GENERAL"); str(inf, 1257, "General Chat")
        le16(inf, 1230 + 77, 0x0001 or 0x0020)
        // area 2: read-only internet netmail
        str(inf, 1310, "2"); str(inf, 1316, "EMAIL"); str(inf, 1337, "Internet E-mail")
        le16(inf, 1310 + 77, 0x0001 or 0x0010); inf[1310 + 79] = 1
        File(dir, "SHADOW.INF").writeBytes(inf)
        File(dir, "BULLETIN.1").writeText("Bulletin text")

        val dat = ByteArrayOutputStream()
        val fti = ByteArrayOutputStream()
        fun msg(from: String, to: String, subj: String, num: Int, text: String, flags: Int = 0, reply: Int = 0) {
            val body = (" " + text.replace("\n", "\r\n")).toByteArray(Charsets.ISO_8859_1)
            val rec = ByteArray(186)
            str(rec, 0, from); str(rec, 36, to); str(rec, 72, subj); str(rec, 144, "15 Dec 26  21:30:00")
            le16(rec, 164, num); le16(rec, 166, reply); le32(rec, 170, dat.size()); le32(rec, 174, body.size)
            le16(rec, 178, flags); le16(rec, 180, 1); le16(rec, 182, 2); le16(rec, 184, 3)
            dat.write(body); fti.write(rec)
        }
        msg("Bob", "All", "Hello", 10, "Hello all\n\u0001MSGID: 1:2/3 abc\nSEEN-BY: 1/2\n")
        msg("Sysop", "RAY MILES", "Private", 11, "Just for you", flags = 1, reply = 10)
        File(dir, "SHADOW.DAT").writeBytes(dat.toByteArray())
        File(dir, "SHADOW.FTI").writeBytes(fti.toByteArray())
        val mix = ByteArray(14)
        str(mix, 0, "1"); le16(mix, 6, 2); le16(mix, 8, 1); le32(mix, 10, 0)
        File(dir, "SHADOW.MIX").writeBytes(mix)
        return dir
    }

    @Test fun readsBlueWave() {
        val p = PacketLoader.load(makePacket())
        assertEquals(PacketFormat.BLUE_WAVE, p.format)
        assertEquals("SHADOW", p.packetId)
        assertEquals("Shadowscope BBS", p.bbsName)
        assertEquals("Ray Miles", p.userName)
        assertEquals(2, p.areas.size)
        val gen = p.area("1")!!
        assertEquals("GENERAL", gen.tag)
        assertTrue(gen.canPost)
        assertEquals(2, gen.messages.size)
        val m0 = gen.messages[0]
        assertEquals("Hello all\n\u0001MSGID: 1:2/3 abc\nSEEN-BY: 1/2", m0.body)
        assertEquals("Hello all", BbsText.stripKludges(m0.body))
        assertEquals("1:2/3", m0.netAddress)
        assertTrue(m0.epochMillis != null)
        val m1 = gen.messages[1]
        assertTrue(m1.isPrivate)
        assertTrue(m1.isPersonal)
        assertEquals(10, m1.replyTo)
        val mail = p.area("2")!!
        assertFalse(mail.canPost)
        assertTrue(mail.isInternet && mail.isNetmail)
        assertEquals(listOf("BULLETIN.1"), p.bulletins.map { it.name })
    }

    @Test fun uplRoundTrip() {
        val p = PacketLoader.load(makePacket())
        val replies = listOf(
            OutgoingReply("a", "1", "GENERAL", "Ray Miles", "Bob", "Re: Hello", "Hi Bob\nSecond", false, 10,
                null, false, false, 1_797_000_000_000L),
            OutgoingReply("b", "2", "EMAIL", "Ray Miles", "Someone", "Mail", "Hi", true, 0,
                "someone@example.com", true, true, 1_797_000_000_000L),
        )
        val files = unzip(BlueWaveReplyWriter.write(p, replies))
        assertEquals(setOf("BM00001.MSG", "BM00002.MSG", "SHADOW.UPL"), files.keys)
        assertEquals("Hi Bob\r\nSecond\r\n", String(files.getValue("BM00001.MSG"), Charsets.ISO_8859_1))
        val upl = files.getValue("SHADOW.UPL")
        assertEquals(256 + 2 * 320, upl.size)
        val recs = UplReader.read(upl)
        assertEquals("Re: Hello", recs[0].subject)
        assertEquals("GENERAL", recs[0].echoTag)
        assertEquals("BM00001.MSG", recs[0].fileName)
        assertEquals(0x20, recs[0].attr)
        assertEquals(10L, recs[0].replyTo)
        assertEquals(0x02 or 0x10, recs[1].attr)
        assertEquals("someone@example.com", recs[1].netDest)
    }

    @Test fun olderDoorsAlsoGetUpi() {
        val p = PacketLoader.load(makePacket(usesUpl = false))
        val r = OutgoingReply("a", "1", "GENERAL", "Ray Miles", "Bob", "Re", "x", false, 0, null, false, false, 0L)
        val files = unzip(BlueWaveReplyWriter.write(p, listOf(r)))
        assertEquals(55 + 184, files.getValue("SHADOW.UPI").size)
    }

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val m = LinkedHashMap<String, ByteArray>()
        ZipInputStream(bytes.inputStream()).use { z ->
            var e = z.nextEntry
            while (e != null) { m[e.name] = z.readBytes(); e = z.nextEntry }
        }
        return m
    }
}
