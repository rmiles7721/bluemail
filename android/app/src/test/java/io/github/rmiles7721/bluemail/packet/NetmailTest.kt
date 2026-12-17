package io.github.rmiles7721.bluemail.packet

import io.github.rmiles7721.bluemail.nodelist.NodelistParser
import io.github.rmiles7721.bluemail.nodelist.NodelistSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Mystic QWKE netmail, laid out like the user's real SHADOW9 packet. */
class NetmailTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun rec(status: Char, num: Int, conf: Int, to: String, from: String, subj: String, text: String): ByteArray {
        val h = ByteArray(128) { ' '.code.toByte() }
        fun put(off: Int, s: String) = s.toByteArray(Charsets.ISO_8859_1).copyInto(h, off)
        h[0] = status.code.toByte()
        put(1, num.toString().padEnd(7)); put(8, "12-17-26"); put(16, "08:04")
        put(21, to.take(25)); put(46, from.take(25)); put(71, subj.take(25))
        val body = text.replace("\n", "\u00E3").toByteArray(Charsets.ISO_8859_1)
        val chunks = (body.size + 127) / 128 + 1
        put(116, chunks.toString().padEnd(6))
        h[122] = 0xE1.toByte(); h[123] = (conf and 0xFF).toByte(); h[124] = (conf shr 8).toByte()
        val padded = ByteArray((chunks - 1) * 128) { ' '.code.toByte() }
        body.copyInto(padded)
        return h + padded
    }

    private fun mysticPacket(door: String = "Mystic BBS"): File {
        val dir = tmp.newFolder()
        File(dir, "CONTROL.DAT").writeText(
            listOf("Shadowscope", "GA", "000", "Sysop", "00000,SHADOW9", "12-17-2026,08:04:23", "Captain Obvious",
                "", "0", "0", "1", "74", "Netmail").joinToString("\r\n") + "\r\n", Charsets.ISO_8859_1)
        File(dir, "DOOR.ID").writeText("DOOR = $door\r\nVERSION = 1.12 A49\r\nCONTROLNAME = MYSTICQWK\r\n")
        File(dir, "TOREADER.EXT").writeText("AREA 74 pPN\r\n")
        val dat = ByteArrayOutputStream()
        dat.write(ByteArray(128) { ' '.code.toByte() })
        dat.write(rec('*', 590, 74, "Captain Obvious@705:1/4", "AREAFIX@705:1/1", "AREAFIX response", "Password invalid\n"))
        File(dir, "MESSAGES.DAT").writeBytes(dat.toByteArray())
        return dir
    }

    @Test fun splitsNameAndAddress() {
        assertEquals("AREAFIX" to "705:1/1", splitFidoName("AREAFIX@705:1/1"))
        assertEquals("Bob" to "1:2/3.4", splitFidoName("Bob@1:2/3.4"))
        assertEquals("bob@example.com" to null, splitFidoName("bob@example.com"))
        assertEquals("All" to null, splitFidoName("All"))
    }

    @Test fun readsMysticNetmail() {
        val p = PacketLoader.load(mysticPacket())
        assertTrue(p.mysticNetmail)
        val m = p.areas.single { it.number == "74" }.messages.single()
        assertEquals("AREAFIX", m.from)
        assertEquals("705:1/1", m.netAddress)
        assertEquals("Captain Obvious", m.to)
        assertEquals("705:1/4", m.toAddress)
        assertTrue(m.isPersonal)
        assertEquals("AREAFIX response", m.subject)
    }

    private fun netReply(to: String, addr: String) = OutgoingReply(
        "x", "74", "74", "Captain Obvious", to, "Hello", "Body", true, 0, addr, true, false,
        createdMillis = 1_797_000_000_000L)

    private fun firstReply(zip: ByteArray): QwkRecord {
        ZipInputStream(zip.inputStream()).use { z ->
            while (true) {
                val e = z.nextEntry ?: error("no MSG")
                if (e.name.endsWith(".MSG", true)) return QwkRecords.parse(z.readBytes()).single()
            }
        }
    }

    @Test fun mysticReplyPutsAddressInTo() {
        val p = PacketLoader.load(mysticPacket())
        val r = firstReply(QwkReplyWriter.write(p, listOf(netReply("AREAFIX", "705:1/1"))))
        assertEquals("AREAFIX@705:1/1", r.to)
        assertEquals("Hello", r.subject)
        // A long name@address goes in a QWKE To: kludge
        val r2 = firstReply(QwkReplyWriter.write(p, listOf(netReply("Captain Obvious", "1:3634/120"))))
        val (k, body) = QwkRecords.splitKludges(QwkRecords.bodyText(r2.bodyBytes))
        assertEquals("Captain Obvious@1:3634/120", k["To"])
        assertNull(k["Subject"])
        assertEquals("Body", body)
    }

    @Test fun otherDoorsKeepSubjectAddress() {
        val p = PacketLoader.load(mysticPacket(door = "Synchronet"))
        val r = firstReply(QwkReplyWriter.write(p, listOf(netReply("AREAFIX", "705:1/1"))))
        assertEquals("AREAFIX", r.to)
        assertEquals("@705:1/1", r.subject)
    }

    private val sample = """
        ;A sample nodelist
        Zone,21,fsxNet_ZC,Dunedin_NZL,Paul_Hayton,-Unpublished-,300,ICM
        Region,21,fsxNet_RC,Dunedin_NZL,Paul_Hayton,-Unpublished-,300,ICM
        Host,1,fsxNet_(NET_1),Dunedin_NZL,Paul_Hayton,-Unpublished-,300,CM
        Hub,100,Risa_HUB,Dunedin_NZL,Paul_Hayton,-Unpublished-,300,CM
        ,101,Agency_BBS,Dunedin_NZL,Paul_Hayton,-Unpublished-,300,CM
        Down,102,Error_404_BBS,Perrysburg_USA,Todd_Zieman,-Unpublished-,300,CM
        Host,4,Net_4,Somewhere,Someone_Else,-Unpublished-,300
        ,7,Shadowscope,Georgia_USA,Captain_Obvious,-Unpublished-,300
    """.trimIndent().replace("\n", "\r\n") + "\r\n\u001A"

    @Test fun parsesNodelist() {
        val nodes = NodelistParser.parse(sample, "FSXNET")
        assertEquals(listOf("21:21/0", "21:21/0", "21:1/0", "21:1/100", "21:1/101", "21:1/102", "21:4/0", "21:4/7"),
            nodes.map { it.address })
        val cap = NodelistSearch.search(nodes, "captain").single()
        assertEquals("Captain Obvious", cap.sysopName)
        assertEquals("21:4/7", cap.address)
        assertEquals("Georgia USA", cap.locationName)
        assertEquals(listOf("21:1/0", "21:1/100", "21:1/101", "21:1/102"),
            NodelistSearch.search(nodes, "21:1/").map { it.address })
        assertEquals(listOf("21:1/102"), NodelistSearch.search(nodes, "404 perrysburg").map { it.address })
    }

    @Test fun parsesZippedNodelist() {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { it.putNextEntry(ZipEntry("FSXNET.345")); it.write(sample.toByteArray(Charsets.ISO_8859_1)) }
        assertEquals(8, NodelistParser.parseFile(bos.toByteArray(), "FSXNET").size)
        assertEquals("FSXNET", NodelistParser.networkName("FSX_NODE/FSXNET.Z45"))
    }

    /** The real weekly nodelists, when they've been staged locally. */
    @Test fun parsesRealNodelists() {
        val dir = File(System.getenv("BLUEMAIL_NODELISTS") ?: "/nonexistent")
        assumeTrue(dir.isDirectory)
        val all = dir.listFiles()!!.filter { it.isFile }.flatMap {
            NodelistParser.parseFile(it.readBytes(), NodelistParser.networkName(it.name)).also { n ->
                println("${it.name}: ${n.size} nodes")
                assertTrue(n.size > 10)
            }
        }
        println("total ${all.size}")
        println(NodelistSearch.search(all, "1:3634/12").joinToString("\n") { "${it.address} ${it.sysopName} / ${it.systemName}" })
        println(NodelistSearch.search(all, "mark lewis").take(5).joinToString("\n") { "${it.address} ${it.network} ${it.systemName}" })
        assertTrue(NodelistSearch.search(all, "1:3634/12").any { it.address == "1:3634/12" })
    }
}

class ControlCountTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun readsConferencesPastTheStatedCount() {
        val dir = tmp.newFolder()
        // Count line says 2 conferences (value 1), but 4 are listed, like Mystic's 162 vs 179.
        File(dir, "CONTROL.DAT").writeText(listOf("BBS", "", "", "Sysop", "0,SHADOW9", "", "RAY", "", "0", "0", "1",
            "0", "Local", "1", "General", "178", "League 705 Scores", "189", "Zone 1 Coordinator Contact Conference",
            "WELCOME", "NEWS", "GOODBYE").joinToString("\r\n"))
        File(dir, "MESSAGES.DAT").writeBytes(ByteArray(128) { 32 })
        val p = PacketLoader.load(dir)
        assertEquals("Zone 1 Coordinator Contact Conference", p.area("189")?.title)
        assertEquals(4, p.areas.size)
    }

    /** The user's real Mystic packet, when unpacked locally. */
    @Test fun realMysticControlDat() {
        val dir = File(System.getenv("BLUEMAIL_REAL_QWK") ?: "/nonexistent")
        assumeTrue(dir.isDirectory)
        val p = PacketLoader.load(dir)
        println("areas ${p.areas.size}; 189 = ${p.area("189")?.title}")
        assertEquals("Zone 1 Coordinator Contact Conference", p.area("189")?.title)
        assertTrue(p.areas.none { it.title.startsWith("Conference ") })
    }
}
