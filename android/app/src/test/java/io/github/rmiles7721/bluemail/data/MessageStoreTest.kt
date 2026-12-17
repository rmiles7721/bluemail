package io.github.rmiles7721.bluemail.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.rmiles7721.bluemail.packet.Archive
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MessageStoreTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @After fun close() = Mailbox.closeAll()

    private fun qwk(vararg msgs: Triple<Int, Int, String>): ByteArray {
        val control = listOf("BBS", "", "", "Sysop", "0,SHADOW9", "", "RAY", "", "0", "1", "1", "1", "General", "2", "Data")
            .joinToString("\r\n")
        val dat = ByteArrayOutputStream()
        dat.write(ByteArray(128) { 32 })
        for ((conf, num, subj) in msgs) {
            val h = ByteArray(128) { 32 }
            fun put(o: Int, s: String) = s.toByteArray().copyInto(h, o)
            put(1, num.toString()); put(8, "12-17-26"); put(16, "08:00"); put(21, "ALL"); put(46, "BOB"); put(71, subj)
            put(116, "2"); h[122] = 0xE1.toByte(); h[123] = conf.toByte(); h[124] = 0
            dat.write(h); dat.write(ByteArray(128) { 32 }.also { "Body $num".toByteArray().copyInto(it) })
        }
        return Archive.zip(listOf("CONTROL.DAT" to control.toByteArray(), "MESSAGES.DAT" to dat.toByteArray()))
    }

    private fun Mailbox.subjects(area: String) = open()!!.second.area(area)!!.messages.map { it.subject }

    @Test fun migratesOldPacketsWithReadMarks() {
        val box = Mailbox(app, "mig")
        val first = box.addPacket("SHADOW9.QWK", qwk(Triple(1, 10, "One"), Triple(1, 11, "Two"), Triple(2, 50, "Data A")))
        first.setLastModified(System.currentTimeMillis() - 3_600_000)
        val second = File(first.parentFile, "20991231-000000-SHADOW9.QWK").apply {
            writeBytes(qwk(Triple(1, 11, "Two"), Triple(1, 12, "Three")))
        }
        // Old (0.5.x) read state: "One" read in the first packet.
        File(app.filesDir, "bbs/mig/state.json").writeText(
            JSONObject().put("current", second.name).put("read", JSONObject().put(first.name, JSONArray(listOf("1:0")))).toString())

        val (_, p) = box.open()!!
        assertEquals(listOf("One", "Two", "Three"), p.area("1")!!.messages.map { it.subject }) // #11 stored once
        assertEquals(listOf("Data A"), p.area("2")!!.messages.map { it.subject })
        val one = p.area("1")!!.messages.first()
        assertEquals(setOf(one.key), box.openedRead)
        assertEquals(4, box.messageCount())
    }

    @Test fun keepsReadMessagesAndSkipsRepeats() {
        val box = Mailbox(app, "keep")
        box.import(box.addPacket("SHADOW9.QWK", qwk(Triple(1, 10, "One"))))
        val one = box.open()!!.second.area("1")!!.messages.single()
        box.setRead(listOf(one.key), true)
        // A second sync brings a new message and the same one again.
        val again = box.import(box.addPacket("SHADOW9.QWK", qwk(Triple(1, 10, "One"), Triple(1, 11, "Two"))))
        assertEquals(1, again.added)
        assertEquals(listOf("One", "Two"), box.subjects("1"))   // read message is still there
        assertTrue(one.key in box.openedRead)                     // and still read
    }

    @Test fun retentionDeletesOnlyOldReadMail() {
        val box = Mailbox(app, "ret")
        val old = box.addPacket("SHADOW9.QWK", qwk(Triple(1, 10, "Old read"), Triple(1, 11, "Old unread")))
        old.setLastModified(System.currentTimeMillis() - 40L * 86_400_000) // downloaded 40 days ago
        box.import(old)
        box.import(box.addPacket("SHADOW9.QWK", qwk(Triple(1, 12, "New read"))))
        val msgs = box.open()!!.second.area("1")!!.messages
        box.setRead(msgs.filter { it.subject != "Old unread" }.map { it.key }, true)

        assertEquals(1, box.purge(30))
        assertEquals(listOf("Old unread", "New read"), box.subjects("1"))
        assertFalse(old.exists())                 // old packet file deleted on the same schedule
        assertEquals(1, box.packets().size)

        assertEquals(0, box.purge(0))             // "Forever" deletes nothing
    }

    /** The user's real packet, when unpacked locally: everything imports and reads back. */
    @Test fun realMysticPacket() {
        val dir = File(System.getenv("BLUEMAIL_REAL_QWK") ?: "/nonexistent")
        assumeTrue(dir.isDirectory)
        val box = Mailbox(app, "real")
        val zip = Archive.zip(dir.listFiles()!!.filter { it.isFile }.map { it.name to it.readBytes() })
        val r = box.import(box.addPacket("SHADOW9.QWK", zip))
        val p = box.open()!!.second
        println("imported ${r.added}, personal ${r.personal}, areas ${p.areas.size}")
        assertEquals(r.added, p.areas.sumOf { it.messages.size })
        assertEquals("Zone 1 Coordinator Contact Conference", p.area("189")?.title)
        assertTrue(p.area("74")!!.messages.any { it.netAddress == "705:1/1" })
    }
}
