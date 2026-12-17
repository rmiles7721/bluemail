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

/** Share from the packets menu, in its own class so no other test's files are around. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ShareTest {
    @get:Rule(order = 0) val seedRule = object : org.junit.rules.ExternalResource() { override fun before() = ScreenshotTest.seed() }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) = compose.onRoot().captureRoboImage("build/shots/$name.png")

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun sharePacket() {
        // FileProvider caches its root folders statically; Robolectric gives each test a new data folder.
        androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
            .apply { isAccessible = true }.let { (it.get(null) as java.util.HashMap<*, *>).clear() }
        compose.waitUntil(5000) { compose.onAllNodesWithText("Shadowscope").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("Shadowscope").onFirst().performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("General Chat").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Downloaded packets").performClick()
        compose.waitForIdle()
        shot("11-packets-menu")
        compose.onAllNodesWithContentDescription("Share this packet").onFirst().performClick()
        compose.waitForIdle()
        val chooser = org.robolectric.Shadows.shadowOf(compose.activity).nextStartedActivity
        org.junit.Assert.assertEquals(android.content.Intent.ACTION_CHOOSER, chooser.action)
        val send = chooser.getParcelableExtra(android.content.Intent.EXTRA_INTENT, android.content.Intent::class.java)!!
        val uri = send.getParcelableExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java)!!
        org.junit.Assert.assertEquals("io.github.rmiles7721.bluemail.files", uri.authority)
        org.junit.Assert.assertEquals("SHADOW.QWK", send.getStringExtra(android.content.Intent.EXTRA_TITLE))
        // The provider really serves the stored packet
        val bytes = compose.activity.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        org.junit.Assert.assertEquals(0x50, bytes[0].toInt()) // "PK" zip
        org.junit.Assert.assertEquals("SHADOW9-20261217-073012.QWK",
            io.github.rmiles7721.bluemail.data.PhoneFolder.copyName("20261217-073012-SHADOW9.QWK"))
    }

}
