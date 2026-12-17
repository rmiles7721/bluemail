package io.github.rmiles7721.bluemail.tasker

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.rmiles7721.bluemail.ui.ScreenshotTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class TaskerConfigShotTest {
    @get:Rule(order = 0) val seedRule = object : org.junit.rules.ExternalResource() { override fun before() = ScreenshotTest.seed() }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<TaskerConfigActivity>()

    @Test fun config() {
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/shots/10-tasker-config.png")
    }
}
