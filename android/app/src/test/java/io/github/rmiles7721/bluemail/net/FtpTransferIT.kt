package io.github.rmiles7721.bluemail.net

import io.github.rmiles7721.bluemail.data.BbsProfile
import io.github.rmiles7721.bluemail.packet.Archive
import io.github.rmiles7721.bluemail.packet.OutgoingReply
import io.github.rmiles7721.bluemail.packet.PacketLoader
import io.github.rmiles7721.bluemail.packet.QwkRecords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

/**
 * End-to-end against a real FTP server. Skipped unless BLUEMAIL_FTP_PORT and
 * BLUEMAIL_FTP_ROOT are set (e.g. a local pyftpdlib with user ray/secret).
 */
class FtpTransferIT {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun syncRoundTrip() {
        val port = System.getenv("BLUEMAIL_FTP_PORT")?.toIntOrNull()
        val root = System.getenv("BLUEMAIL_FTP_ROOT")?.let(::File)
        assumeTrue(port != null && root != null)

        // A one-message QWK packet sitting on the "BBS".
        val dir = tmp.newFolder()
        File(dir, "CONTROL.DAT").writeText(listOf("Test BBS", "", "", "Sysop", "0,SHADOW", "", "RAY", "", "0", "1", "0",
            "1", "General").joinToString("\r\n"))
        val dat = ByteArrayOutputStream()
        dat.write(ByteArray(128) { 32 })
        val h = ByteArray(128) { 32 }
        "12-16-26".toByteArray().copyInto(h, 8); "21:00".toByteArray().copyInto(h, 16)
        "RAY".toByteArray().copyInto(h, 21); "SYSOP".toByteArray().copyInto(h, 46); "Hi".toByteArray().copyInto(h, 71)
        "1".toByteArray().copyInto(h, 1); "2".toByteArray().copyInto(h, 116); h[122] = 0xE1.toByte(); h[123] = 1; h[124] = 0
        dat.write(h)
        dat.write(ByteArray(128) { 32 }.also { "Hello Ray".toByteArray().copyInto(it) })
        File(dir, "MESSAGES.DAT").writeBytes(dat.toByteArray())
        File(root!!, "SHADOW.QWK").writeBytes(Archive.zip(dir.listFiles()!!.map { it.name to it.readBytes() }))

        val profile = BbsProfile(host = "127.0.0.1", port = port!!, username = "ray", password = "secret",
            downloadName = "*.qwk")
        val log = mutableListOf<String>()
        FtpTransfer(profile).use { ftp ->
            ftp.connect { log += it }
            val (name, bytes) = ftp.download(profile.downloadName)
            assertEquals("SHADOW.QWK", name)
            val unpacked = tmp.newFolder()
            Archive.unzip(bytes.inputStream(), unpacked)
            val packet = PacketLoader.load(unpacked)
            assertEquals("Hello Ray", packet.area("1")!!.messages.single().body)

            val reply = OutgoingReply("1", "1", "General", "RAY", "SYSOP", "Re: Hi", "Thanks!", false, 1, null,
                false, false, System.currentTimeMillis())
            val (repName, rep) = PacketLoader.buildReplies(packet, listOf(reply))
            ftp.upload(repName, rep)
        }
        val uploaded = File(root, "SHADOW.REP").readBytes()
        val msg = ZipInputStream(uploaded.inputStream()).use { z -> z.nextEntry; z.readBytes() }
        val rec = QwkRecords.parse(msg).single()
        assertEquals("Re: Hi", rec.subject)
        assertEquals(1, rec.conference)
        assertEquals("Thanks!", QwkRecords.bodyText(rec.bodyBytes))
        println("FTP log: $log")
    }
}

/** Nodelist fetch from a file-area folder with a wildcard; newest match wins; folder names with spaces/colons. */
class NodelistFtpIT {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun fetchesNewestFromFolder() {
        val port = System.getenv("BLUEMAIL_FTP_PORT")?.toIntOrNull()
        val root = System.getenv("BLUEMAIL_FTP_ROOT")?.let(::File)
        assumeTrue(port != null && root != null)
        val area = File(root, "FDN: NODELIST").apply { mkdirs() }
        fun zip(entry: String, text: String) = ByteArrayOutputStream().also { b ->
            java.util.zip.ZipOutputStream(b).use { it.putNextEntry(java.util.zip.ZipEntry(entry)); it.write(text.toByteArray()) }
        }.toByteArray()
        File(area, "NODELIST.Z38").apply { writeBytes(zip("NODELIST.338", "Zone,1,Old,X,Old_Sysop,-,300\r\n")); setLastModified(1_000_000_000_000) }
        File(area, "NODELIST.Z45").writeBytes(zip("NODELIST.345", "Zone,1,ZC,Toronto,Nick_Andre,-,300\r\n,19,FTSC,Groton_CT,Andrew_Leary,-,300\r\n"))
        val profile = io.github.rmiles7721.bluemail.data.BbsProfile(host = "127.0.0.1", port = port!!, username = "ray", password = "secret")
        FtpTransfer(profile).use { ftp ->
            ftp.connect()
            val (name, bytes) = ftp.download("FDN: NODELIST/nodelist.z*")
            assertEquals("NODELIST.Z45", name)
            val nodes = io.github.rmiles7721.bluemail.nodelist.NodelistParser.parseFile(bytes, "NODELIST")
            assertEquals(listOf("1:1/0", "1:1/19"), nodes.map { it.address })
            // back in the start folder afterwards
            assertTrue(ftp.list().any { it.contains("FDN") })
            val missing = runCatching { ftp.download("NOPE/X.Z*") }.exceptionOrNull()
            assertTrue(missing?.message.orEmpty().contains("Folder 'NOPE' not found"))
        }
        area.deleteRecursively()
    }
}
