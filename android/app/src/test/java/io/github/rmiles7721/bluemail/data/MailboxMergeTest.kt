package io.github.rmiles7721.bluemail.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.rmiles7721.bluemail.packet.Archive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MailboxMergeTest {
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

    @Test fun unreadFromOlderPacketsStayVisible() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val box = Mailbox(app, "m1")
        val first = box.addPacket("SHADOW9.QWK", qwk(Triple(1, 10, "One"), Triple(1, 11, "Two"), Triple(2, 50, "Data A")))
        val (n1, p1) = box.open(first.name)!!
        box.setRead(n1, listOf(p1.areas.first { it.number == "1" }.messages.first().key), true) // read "One"
        first.setLastModified(System.currentTimeMillis() - 60_000)
        Thread.sleep(1100) // packet names are stamped to the second

        // Second sync: one repeat of #11 plus a new message
        val second = box.addPacket("SHADOW9.QWK", qwk(Triple(1, 11, "Two"), Triple(1, 12, "Three")))
        val (n2, p2) = box.open(second.name)!!
        val general = p2.areas.first { it.number == "1" }.messages
        assertEquals(listOf("Two", "Three"), general.map { it.subject }) // "One" was read; #11 not shown twice
        val data = p2.areas.first { it.number == "2" }.messages
        assertEquals(listOf("Data A"), data.map { it.subject })
        assertEquals(first.name, data.single().source)

        // Reading the carried message is stored under the first packet, and it drops off next time
        box.setRead(n2, listOf(data.single().key), true)
        assertTrue(box.state().read[first.name]!!.contains("2:0"))
        val again = box.open()!!.second
        assertTrue(again.areas.first { it.number == "2" }.messages.isEmpty())
        assertEquals(listOf("Two", "Three"), again.areas.first { it.number == "1" }.messages.map { it.subject })

        // Opening the old packet from the packet list still shows just that packet
        val old = box.open(first.name)!!.second
        assertEquals(listOf("One", "Two"), old.areas.first { it.number == "1" }.messages.map { it.subject })
        assertTrue(old.areas.flatMap { it.messages }.all { it.source == null })
    }
}
