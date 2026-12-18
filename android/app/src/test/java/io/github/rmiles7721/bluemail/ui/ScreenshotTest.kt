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
                username = "ray", autoSync = true, autoSyncMinutes = 120)))
            val box = Mailbox(app, "p1")
            if (box.packets().isNotEmpty()) return
            val control = listOf("Shadowscope BBS", "GA", "", "Ray, Sysop", "0,SHADOW", "", "RAY MILES", "", "0", "6", "2",
                "1", "General Chat", "2", "Retro Computing", "3", "Empty Area").joinToString("\r\n")
            val dat = ByteArrayOutputStream()
            dat.write(ByteArray(128) { 32 })
            var n = 100
            fun msg(conf: Int, from: String, to: String, subj: String, body: String, priv: Boolean = false) {
                val text = io.github.rmiles7721.bluemail.packet.BbsText.encodeCp437(body)
                    .map { if (it == '\n'.code.toByte()) 0xE3.toByte() else it }.toByteArray()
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
            val e = "\u001B["
            val art = buildString {
                append("${e}0;1;36m╔" + "═".repeat(40) + "╗${e}0m\n")
                append("${e}1;36m║${e}0;44;1;33m   S H A D O W S C O P E   B B S        ${e}0;1;36m║${e}0m\n")
                append("${e}1;36m╚" + "═".repeat(40) + "╝${e}0m\n")
                append("${e}31m▄▄▄${e}32m▄▄▄${e}33m▄▄▄${e}34m▄▄▄${e}35m▄▄▄${e}36m▄▄▄${e}37m▄▄▄${e}0m\n")
                append("${e}1;31m███${e}1;32m███${e}1;33m███${e}1;34m███${e}1;35m███${e}1;36m███${e}1;37m███${e}0m\n\n")
                append("${e}0;37mNew ${e}1;37mANSI${e}0;37m art pack is up in the ${e}1;32mfile area${e}0;37m.\n")
                append("${e}5C${e}1;35m-${e}0;35m- ${e}1;30msysop${e}0m")
            }
            msg(1, "ALICE", "ALL", "ANSI colour test", art)
            val files = listOf("CONTROL.DAT" to control.toByteArray(Charsets.ISO_8859_1), "MESSAGES.DAT" to dat.toByteArray(),
                "NEWS" to "System news: QWK over FTP is live.".toByteArray())
            box.addPacket("SHADOW.QWK", Archive.zip(files))
            box.saveReply(io.github.rmiles7721.bluemail.packet.OutgoingReply("seed", "1", "General Chat", "RAY MILES",
                "BOB JONES", "Re: Welcome", "Thanks!", false, 101, null, false, false, 1_797_000_000_000L))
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
        // Lists are newest first: swipe right -> the newer message above it in the list
        compose.onRoot().performTouchInput { swipeRight(startX = left + right * 0.1f, endX = right * 0.9f) }
        compose.waitForIdle()
        compose.waitUntil(5000) { compose.onAllNodesWithText("New art pack is in the file area.").fetchSemanticsNodes().isNotEmpty() }
        shot("4b-phone-reader-swiped-next")
        compose.onRoot().performTouchInput { swipeLeft(startX = right * 0.9f, endX = left + right * 0.1f) }
        compose.waitForIdle()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Nice! Glad to see it running again.", substring = true).fetchSemanticsNodes().isNotEmpty() }
        // Long-press shows the button's label
        compose.onNodeWithContentDescription("Mark unread").performTouchInput { longClick() }
        compose.waitUntil(5000) { compose.onAllNodesWithText("Mark unread").fetchSemanticsNodes().isNotEmpty() }
        shot("4c-phone-tooltip")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun menuAndAbout() {
        compose.waitUntil(5000) { compose.onAllNodesWithText("Shadowscope").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("More options").performClick()
        compose.waitForIdle()
        shot("a1-main-menu")
        compose.onNodeWithText("About").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Version ${io.github.rmiles7721.bluemail.BuildConfig.VERSION_NAME}").assertExists()
        shot("a2-about")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("More options").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Settings").performClick()
        compose.waitForIdle()
        shot("a3-settings")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun ansi() {
        compose.waitUntil(5000) { compose.onAllNodesWithText("Shadowscope").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("Shadowscope").onFirst().performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("General Chat").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("General Chat").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("ANSI colour test").onFirst().performClick()
        compose.waitForIdle()
        shot("7-phone-ansi")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun settingsAndExitPrompt() {
        compose.waitUntil(5000) { compose.onAllNodesWithText("Shadowscope").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Edit Shadowscope").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Sync automatically").performScrollTo()
        compose.waitForIdle()
        shot("8-phone-autosync-settings")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Shadowscope").onFirst().performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("General Chat").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Send 1 unsent reply?").assertExists()
        shot("9-phone-unsent-prompt")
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
