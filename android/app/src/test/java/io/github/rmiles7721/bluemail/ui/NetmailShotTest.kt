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
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class NetmailShotTest {
    @get:Rule(order = 0) val seedRule = object : org.junit.rules.ExternalResource() { override fun before() = seed() }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()
    private fun seed() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        ProfileStore(app).save(listOf(BbsProfile(id = "p9", name = "Shadowscope", host = "bbs.example.com", port = 47123,
            username = "Captain Obvious", nodelists = "FDN: NODELIST/NODELIST.Z*\nFSX_NODE/FSXNET.Z*\nAGN:_Nodelist/agoranet.z*\nTQW:_Weekly_Nodelists/tqwnet.z*")))
        val box = Mailbox(app, "p9")
        if (box.packets().isNotEmpty()) return
        val control = listOf("Shadowscope", "GA", "", "Sysop", "0,SHADOW9", "", "Captain Obvious", "", "0", "1", "1",
            "1", "General", "74", "Netmail").joinToString("\r\n")
        val dat = ByteArrayOutputStream()
        dat.write(ByteArray(128) { 32 })
        fun msg(num: Int, conf: Int, from: String, to: String, subj: String, body: String) {
            val text = body.replace('\n', '\u00E3').toByteArray(Charsets.ISO_8859_1)
            val chunks = (text.size + 127) / 128 + 1
            val h = ByteArray(128) { 32 }
            fun put(o: Int, s: String) = s.toByteArray(Charsets.ISO_8859_1).copyInto(h, o)
            h[0] = '*'.code.toByte()
            put(1, num.toString()); put(8, "12-17-26"); put(16, "08:04"); put(21, to); put(46, from); put(71, subj)
            put(116, chunks.toString()); h[122] = 0xE1.toByte(); h[123] = conf.toByte(); h[124] = 0
            dat.write(h)
            dat.write(ByteArray((chunks - 1) * 128) { 32 }.also { text.copyInto(it) })
        }
        msg(590, 74, "AREAFIX@705:1/1", "Captain Obvious@705:1/4", "AREAFIX response", "Your areafix password is invalid.")
        msg(591, 74, "SBBSecho@1:3634/12", "Captain Obvious@1:154/30", "Area Management Request", "Invalid password.")
        box.addPacket("SHADOW9.QWK", Archive.zip(listOf(
            "CONTROL.DAT" to control.toByteArray(Charsets.ISO_8859_1),
            "MESSAGES.DAT" to dat.toByteArray(),
            "DOOR.ID" to "DOOR = Mystic BBS\r\nVERSION = 1.12 A49\r\n".toByteArray(),
            "TOREADER.EXT" to "AREA 1 aP\r\nAREA 74 pPN\r\n".toByteArray(),
        )))
        val nl = File(System.getenv("BLUEMAIL_NODELISTS") ?: "/nonexistent")
        val nodes = nl.listFiles()?.filter { it.isFile }?.flatMap { NodelistParser.parseFile(it.readBytes(), NodelistParser.networkName(it.name)) }
            ?: NodelistParser.parse("Zone,1,ZC,Toronto,Nick_Andre,-,300\r\nHost,3634,North_Carolina,NC,mark_lewis,-,300\r\n,12,The_SouthEast_Star,NC,mark_lewis,-,300\r\n", "NODELIST")
        NodelistStore.save(box.nodelistFile, nodes)
        box.nodelistStatus = "12/17/26 8:15 AM · Nodelists: ${nodes.size} systems from 4 lists"
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage("build/shots/$name.png")

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun searchAreasAndNodes() {
        compose.waitUntil(5000) { compose.onAllNodesWithText("Shadowscope").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("Shadowscope").onFirst().performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Netmail").fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performClick()
        compose.waitForIdle()
        shot("s0-search-empty")
        compose.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).onFirst().performTextInput("3634")
        compose.waitUntil(5000) { compose.onAllNodesWithText("Area Management Request").fetchSemanticsNodes().isNotEmpty() }
        shot("s1-search-node")
        compose.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).onFirst().performTextClearance()
        compose.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).onFirst().performTextInput("netm")
        compose.waitUntil(5000) { compose.onAllNodesWithText("Areas").fetchSemanticsNodes().isNotEmpty() }
        shot("s2-search-area")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun keepSetting() {
        compose.waitUntil(5000) { compose.onAllNodesWithText("Shadowscope").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Edit Shadowscope").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Use global setting (30 days)").performScrollTo().performClick()
        compose.waitForIdle()
        shot("k1-keep-per-bbs")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun netmailAndLookup() {
        compose.waitUntil(5000) { compose.onAllNodesWithText("Shadowscope").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Edit Shadowscope").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Update nodelists now").performScrollTo()
        compose.waitForIdle()
        shot("n1-nodelist-settings")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Shadowscope").onFirst().performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Netmail").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("Netmail").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Area Management Request").onFirst().performClick()
        compose.waitForIdle()
        shot("n2-netmail-reader")
        compose.onNodeWithContentDescription("Reply with quote").performClick()
        compose.waitForIdle()
        shot("n3-netmail-reply")
        compose.onNodeWithContentDescription("Find in nodelist").performClick()
        compose.waitForIdle()
        val search = androidx.compose.ui.test.hasSetTextAction() and
            androidx.compose.ui.test.hasText("Sysop, BBS, place or address")
        compose.onNode(search).performTextClearance()
        compose.onNode(search).performTextInput("mark lewis")
        compose.waitUntil(10000) { compose.onAllNodesWithText("The SouthEast Star", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("n4-nodelist-lookup")
        compose.onAllNodesWithText("The SouthEast Star", substring = true).onFirst().performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Find in nodelist").fetchSemanticsNodes().isEmpty() }
        compose.waitForIdle()
        shot("n5-reply-filled")
    }
}
