package io.github.rmiles7721.bluemail.ui

import android.app.Application
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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

/** Renders the main screens to PNGs (build/shots) so the UI can be checked without a device. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ScreenshotTest {
    /** Seed data before the activity (and its ViewModel) starts. */
    @get:Rule(order = 0) val seedRule = object : org.junit.rules.ExternalResource() { override fun before() = seed() }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    companion object {
        fun seed() {
            val app = ApplicationProvider.getApplicationContext<Application>()
            ProfileStore(app).save(listOf(BbsProfile(id = "p1", name = "Shadowscope", host = "bbs.example.com", port = 47123,
                username = "ray")))
            val box = Mailbox(app, "p1")
            if (box.packets().isNotEmpty()) return
            val control = listOf("Shadowscope BBS", "GA", "", "Ray, Sysop", "0,SHADOW", "", "RAY MILES", "", "0", "6", "2",
                "1", "General Chat", "2", "Retro Computing", "3", "Empty Area").joinToString("\r\n")
            val dat = ByteArrayOutputStream()
            dat.write(ByteArray(128) { 32 })
            var n = 100
            fun msg(conf: Int, from: String, to: String, subj: String, body: String, priv: Boolean = false) {
                val text = body.replace("\n", "\u00E3").toByteArray(Charsets.ISO_8859_1)
                val chunks = (text.size + 127) / 128 + 1
                val h = ByteArray(128) { 32 }
                fun put(o: Int, s: String) = s.toByteArray(Charsets.ISO_8859_1).copyInto(h, o)
                if (priv) h[0] = '*'.code.toByte()
                put(1, (n++).toString()); put(8, "12-15-26"); put(16, "21:30"); put(21, to); put(46, from); put(71, subj)
                put(116, chunks.toString()); h[122] = 0xE1.toByte(); h[123] = conf.toByte(); h[124] = 0
                dat.write(h)
                dat.write(ByteArray((chunks - 1) * 128) { 32 }.also { text.copyInto(it) })
            }
            msg(1, "SYSOP", "ALL", "Welcome to the new board", "Hey everyone,\n\nThe board is back up on Mystic.\n\n--- Mystic BBS v1.12\n * Origin: Shadowscope (21:1/100)")
            msg(1, "BOB JONES", "RAY MILES", "Re: Welcome", " SY> The board is back up on Mystic.\n\nNice! Glad to see it running again.", priv = false)
            msg(1, "ALICE", "ALL", "ANSI art pack", "New art pack is in the file area.")
            msg(2, "CHUCK", "RAY MILES", "C64 power supply", "Did you ever get that brick replaced?", priv = true)
            msg(2, "DAVE", "ALL", "Amiga 500 recap", "Recapped the board this weekend.\nWorks great.")
            val files = listOf("CONTROL.DAT" to control.toByteArray(Charsets.ISO_8859_1), "MESSAGES.DAT" to dat.toByteArray(),
                "NEWS" to "System news: QWK over FTP is live.".toByteArray())
            box.addPacket("SHADOW.QWK", Archive.zip(files))
        }
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage("build/shots/$name.png")

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun phone() {
        compose.waitUntil(5000) { compose.onAllNodesWithText("Shadowscope").fetchSemanticsNodes().isNotEmpty() }
        shot("1-phone-bbs-list")
        compose.onAllNodesWithText("Shadowscope").onFirst().performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("General Chat").fetchSemanticsNodes().isNotEmpty() }
        shot("2-phone-areas")
        compose.onAllNodesWithText("General Chat").onFirst().performClick()
        compose.waitForIdle()
        shot("3-phone-messages")
        compose.onAllNodesWithText("Re: Welcome").onFirst().performClick()
        compose.waitForIdle()
        shot("4-phone-reader")
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-xhdpi")
    fun tablet() {
        compose.waitUntil(5000) { compose.onAllNodesWithText("Shadowscope").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("Shadowscope").onFirst().performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("General Chat").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("General Chat").onFirst().performClick()
        compose.waitForIdle()
        shot("5-tablet-list-detail")
        compose.onAllNodesWithText("Welcome to the new board").onFirst().performClick()
        compose.waitForIdle()
        shot("6-tablet-detail-reader")
    }
}
