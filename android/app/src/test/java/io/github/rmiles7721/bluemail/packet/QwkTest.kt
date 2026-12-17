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

class QwkTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun header(
        status: Char, num: Int, date: String, time: String, to: String, from: String, subj: String,
        ref: Int, chunks: Int, conf: Int,
    ): ByteArray {
        val h = ByteArray(128) { ' '.code.toByte() }
        fun put(off: Int, s: String) = s.toByteArray(Charsets.ISO_8859_1).copyInto(h, off)
        h[0] = status.code.toByte()
        put(1, num.toString().padEnd(7))
        put(8, date); put(16, time)
        put(21, to.take(25)); put(46, from.take(25)); put(71, subj.take(25))
        if (ref > 0) put(108, ref.toString().padEnd(8))
        put(116, chunks.toString().padEnd(6))
        h[122] = 0xE1.toByte()
        h[123] = (conf and 0xFF).toByte(); h[124] = (conf shr 8).toByte()
        return h
    }

    private fun message(out: ByteArrayOutputStream, status: Char, num: Int, conf: Int, to: String, from: String,
                        subj: String, text: String, ref: Int = 0) {
        val body = text.replace("\n", "\u00E3").toByteArray(Charsets.ISO_8859_1)
        val chunks = (body.size + 127) / 128 + 1
        out.write(header(status, num, "12-15-26", "21:30", to, from, subj, ref, chunks, conf))
        val padded = ByteArray((chunks - 1) * 128) { ' '.code.toByte() }
        body.copyInto(padded)
        out.write(padded)
    }

    private fun makePacket(qwke: Boolean): File {
        val dir = tmp.newFolder()
        File(dir, "CONTROL.DAT").writeText(
            listOf(
                "Shadowscope BBS", "Somewhere, GA", "000-000-0000", "Ray, Sysop", "00000,SHADOW",
                "12-15-2026,21:30:00", "RAY MILES", "", "0", "3", "1",
                "0", "Local Mail", "2", "FidoNet Netmail", "WELCOME", "NEWS", "GOODBYE",
            ).joinToString("\r\n") + "\r\n",
            Charsets.ISO_8859_1,
        )
        File(dir, "NEWS").writeText("Hello from the sysop\r\n")
        val dat = ByteArrayOutputStream()
        dat.write(ByteArray(128) { ' '.code.toByte() }) // copyright record
        message(dat, ' ', 101, 0, "ALL", "SOMEONE", "Welcome", "Line one\nLine two\n\n")
        val longSubject = "A subject that is much longer than twenty five chars"
        val body = (if (qwke) "Subject: $longSubject\nTo: Ray Miles The Long Name Person\n\n" else "") +
            "Hi Ray,\nCP437 box: \u00C4\u00C4\u00C4\n"
        message(dat, '*', 102, 0, "RAY MILES", "SYSOP", longSubject, body, ref = 101)
        message(dat, ' ', 7, 2, "RAY MILES", "BOB", "@1:2/3", "Netmail body")
        File(dir, "MESSAGES.DAT").writeBytes(dat.toByteArray())
        if (qwke) File(dir, "TOREADER.EXT").writeText("ALIAS Shadow\r\nAREA 0 aP\r\nAREA 2 pNP\r\n")
        return dir
    }

    @Test fun readsPlainQwk() {
        val p = PacketLoader.load(makePacket(qwke = false))
        assertEquals(PacketFormat.QWK, p.format)
        assertEquals("SHADOW", p.packetId)
        assertEquals("Ray", p.sysop)
        assertEquals("RAY MILES", p.userName)
        assertEquals(listOf("0", "2"), p.areas.map { it.number })
        val local = p.area("0")!!
        assertEquals("Local Mail", local.title)
        assertEquals(2, local.messages.size)
        val first = local.messages[0]
        assertEquals(101, first.number)
        assertEquals("Line one\nLine two", first.body)
        assertEquals("12-15-26 21:30", first.date)
        assertTrue(first.epochMillis != null)
        val second = local.messages[1]
        assertTrue(second.isPrivate)
        assertTrue(second.isPersonal)
        assertEquals(101, second.replyTo)
        assertEquals("A subject that is much lo", second.subject)
        assertTrue(second.body.contains("───"))
        assertEquals(listOf("NEWS"), p.bulletins.map { it.name })
    }

    @Test fun readsQwkeExtensions() {
        val p = PacketLoader.load(makePacket(qwke = true))
        assertEquals(PacketFormat.QWKE, p.format)
        assertEquals("Shadow", p.aliasName)
        val msg = p.area("0")!!.messages[1]
        assertEquals("A subject that is much longer than twenty five chars", msg.subject)
        assertEquals("Ray Miles The Long Name Person", msg.to)
        assertTrue(msg.body.startsWith("Hi Ray,"))
        val net = p.area("2")!!
        assertTrue(net.isNetmail)
        assertTrue(AreaFlag.SUBSCRIBED in net.flags)
        assertEquals("1:2/3", net.messages[0].netAddress)
    }

    private fun reply(conf: String, subject: String, body: String, private: Boolean = false, to: String = "SYSOP") =
        OutgoingReply("x", conf, conf, "RAY MILES", to, subject, body, private, 102, null, false, false,
            createdMillis = 1_797_000_000_000L)

    @Test fun repRoundTrip() {
        val packet = PacketLoader.load(makePacket(qwke = false))
        val body = "First line\n" + "x".repeat(300) + "\nLast"
        val zip = QwkReplyWriter.write(packet, listOf(reply("0", "Re: Welcome", body, private = true)))
        val entries = unzip(zip)
        assertEquals(setOf("SHADOW.MSG"), entries.keys)
        val msg = entries.getValue("SHADOW.MSG")
        assertEquals(0, msg.size % 128)
        assertEquals("SHADOW", String(msg, 0, 128, Charsets.ISO_8859_1).trim())
        val recs = QwkRecords.parse(msg)
        assertEquals(1, recs.size)
        val r = recs[0]
        assertTrue(r.isPrivate)
        assertEquals("0", r.msgNumField) // conference number in replies
        assertEquals(0, r.conference)
        assertEquals(102, r.refNum)
        assertEquals("Re: Welcome", r.subject)
        assertEquals(body, QwkRecords.bodyText(r.bodyBytes))
        // header + 3 text blocks (317 bytes incl. terminator)
        assertEquals(128 * 4, msg.size - 128)
        assertEquals(0xE1, msg[128 + 122].toInt() and 0xFF)
    }

    @Test fun qwkeReplyAddsLongFieldKludges() {
        val packet = PacketLoader.load(makePacket(qwke = true))
        val longSubj = "This subject is definitely over twenty-five characters"
        val zip = QwkReplyWriter.write(packet, listOf(reply("0", longSubj, "Body")))
        val r = QwkRecords.parse(unzip(zip).getValue("SHADOW.MSG")).single()
        val text = QwkRecords.bodyText(r.bodyBytes)
        val (k, rest) = QwkRecords.splitKludges(text)
        assertEquals(longSubj, k["Subject"])
        assertFalse(k.containsKey("To"))
        assertEquals("Body", rest)
    }

    @Test fun quoting() {
        val q = BbsText.quote("John Smith", "Hello there\n\n JD> older")
        assertEquals(" JS> Hello there\n\n JS> JD> older", q)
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

class IntervalTest {
    @org.junit.Test fun split() {
        org.junit.Assert.assertEquals(90 to io.github.rmiles7721.bluemail.ui.IntervalUnit.MINUTES, io.github.rmiles7721.bluemail.ui.splitInterval(90))
        org.junit.Assert.assertEquals(2 to io.github.rmiles7721.bluemail.ui.IntervalUnit.HOURS, io.github.rmiles7721.bluemail.ui.splitInterval(120))
        org.junit.Assert.assertEquals(3 to io.github.rmiles7721.bluemail.ui.IntervalUnit.DAYS, io.github.rmiles7721.bluemail.ui.splitInterval(4320))
    }
}
