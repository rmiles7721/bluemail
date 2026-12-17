package io.github.rmiles7721.bluemail.tasker

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.joaomgcd.taskerpluginlibrary.input.TaskerInput
import com.joaomgcd.taskerpluginlibrary.runner.TaskerPluginResultSucess
import io.github.rmiles7721.bluemail.data.BbsProfile
import io.github.rmiles7721.bluemail.data.Mailbox
import io.github.rmiles7721.bluemail.data.ProfileStore
import io.github.rmiles7721.bluemail.packet.Archive
import io.github.rmiles7721.bluemail.packet.OutgoingReply
import io.github.rmiles7721.bluemail.packet.QwkRecords
import io.github.rmiles7721.bluemail.ui.ScreenshotTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipInputStream

/**
 * The Tasker action end to end against a real FTP server (anonymous login).
 * Skipped unless BLUEMAIL_FTP_ANON_PORT and BLUEMAIL_FTP_ANON_ROOT are set.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TaskerSyncIT {
    @Test fun taskerActionSyncs() {
        val port = System.getenv("BLUEMAIL_FTP_ANON_PORT")?.toIntOrNull()
        val root = System.getenv("BLUEMAIL_FTP_ANON_ROOT")?.let(::File)
        assumeTrue(port != null && root != null)
        val app = ApplicationProvider.getApplicationContext<Application>()
        root!!.listFiles()?.forEach { it.delete() }

        // A packet on the "BBS": reuse the screenshot test's QWK (5 messages, 2 to RAY MILES).
        ScreenshotTest.seed()
        val seeded = Mailbox(app, "p1").packets().first().readBytes()
        File(root, "SHADOW.QWK").writeBytes(seeded)
        ProfileStore(app).save(listOf(BbsProfile(id = "t1", name = "TestBBS", host = "127.0.0.1", port = port!!,
            username = "anonymous", password = "", downloadName = "*.qwk")))

        val runner = SyncActionRunner()
        val first = runner.run(app, TaskerInput(SyncInput("testbbs", "BOTH")))
        assertTrue(first.success)
        val out1 = (first as TaskerPluginResultSucess<SyncOutput>).regular!!
        assertEquals(6, out1.newMessages)
        assertEquals(2, out1.personal)
        assertEquals(0, out1.sent)

        // Queue a reply and send only.
        Mailbox(app, "t1").saveReply(OutgoingReply("r1", "1", "General Chat", "RAY MILES", "BOB JONES", "Re: Welcome",
            "Thanks Bob", false, 101, null, false, false, System.currentTimeMillis()))
        val second = runner.run(app, TaskerInput(SyncInput("", "UPLOAD")))
        val out2 = (second as TaskerPluginResultSucess<SyncOutput>).regular!!
        assertEquals(1, out2.sent)
        assertEquals(0, out2.newMessages)
        assertTrue(Mailbox(app, "t1").outbox().isEmpty())
        val rep = File(root, "SHADOW.REP").readBytes()
        val msg = ZipInputStream(rep.inputStream()).use { z -> z.nextEntry; z.readBytes() }
        assertEquals("Re: Welcome", QwkRecords.parse(msg).single().subject)

        // No packet on the server any more -> "No new mail" is still a success.
        File(root, "SHADOW.QWK").delete()
        val third = runner.run(app, TaskerInput(SyncInput("TestBBS", "DOWNLOAD")))
        assertTrue(third.success)
        assertTrue((third as TaskerPluginResultSucess<SyncOutput>).regular!!.result.contains("No new mail"))
    }
}
