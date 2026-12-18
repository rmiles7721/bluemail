package io.github.rmiles7721.bluemail.ui

import android.app.Application
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.rmiles7721.bluemail.MainActivity
import io.github.rmiles7721.bluemail.data.BbsProfile
import io.github.rmiles7721.bluemail.data.Mailbox
import io.github.rmiles7721.bluemail.data.ProfileStore
import io.github.rmiles7721.bluemail.packet.Archive
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextClearance
import io.github.rmiles7721.bluemail.nodelist.NodelistParser
import io.github.rmiles7721.bluemail.nodelist.NodelistStore
import java.io.File

/** Opening messages from two packets that are both stored in the database. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MergeReaderTest {
    @get:Rule(order = 0) val seedRule = object : org.junit.rules.ExternalResource() { override fun before() = seed() }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    private fun qwk(vararg msgs: Triple<Int, String, String>): ByteArray {
        val control = listOf("BBS", "", "", "Sysop", "0,SHADOW9", "", "RAY", "", "0", "1", "0", "1", "General")
            .joinToString("\r\n")
        val dat = ByteArrayOutputStream()
        dat.write(ByteArray(128) { 32 })
        for ((num, subj, body) in msgs) {
            val h = ByteArray(128) { 32 }
            fun put(o: Int, s: String) = s.toByteArray().copyInto(h, o)
            put(1, num.toString()); put(8, "12-17-26"); put(16, "08:00"); put(21, "ALL"); put(46, "BOB"); put(71, subj)
            put(116, "2"); h[122] = 0xE1.toByte(); h[123] = 1; h[124] = 0
            dat.write(h); dat.write(ByteArray(128) { 32 }.also { body.toByteArray().copyInto(it) })
        }
        return Archive.zip(listOf("CONTROL.DAT" to control.toByteArray(), "MESSAGES.DAT" to dat.toByteArray()))
    }

    private fun seed() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        ProfileStore(app).save(listOf(BbsProfile(id = "m2", name = "Shadowscope", host = "bbs.example.com", username = "ray")))
        val box = Mailbox(app, "m2")
        if (box.packets().isNotEmpty()) return
        val old = box.addPacket("SHADOW9.QWK", qwk(Triple(10, "Older one", "Body of the older message")))
        old.setLastModified(System.currentTimeMillis() - 3_600_000)
        val newer = File(old.parentFile, "20991231-000000-SHADOW9.QWK")
        newer.writeBytes(qwk(Triple(11, "Newer one", "Body of the newer message")))
        box.import(old)
        box.import(newer)
    }

    private fun openGeneral() {
        compose.waitUntil(5000) { compose.onAllNodesWithText("Shadowscope").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("Shadowscope").onFirst().performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("General").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("General").onFirst().performClick()
        compose.waitForIdle()
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun opensCarriedOverAndNewMessages() {
        openGeneral()
        compose.onAllNodesWithText("Older one").onFirst().performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Body of the older message", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Message not in this packet").assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/shots/m1-carried-over.png")
        // Lists are newest first: swipe back to the previous one, the message from the newest packet
        compose.onRoot().performTouchInput { swipeRight(startX = left + right * 0.1f, endX = right * 0.9f) }
        compose.waitUntil(5000) { compose.onAllNodesWithText("Body of the newer message", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onRoot().captureRoboImage("build/shots/m2-newer.png")
    }
}
